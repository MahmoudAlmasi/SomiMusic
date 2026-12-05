const PASSWORD_ITERATIONS = 120_000;
const PASSWORD_BYTES = 32;
const USERNAME_PATTERN = /^[a-z0-9._-]{3,48}$/;
const DEVICE_PATTERN = /^[a-f0-9]{32,64}$/;
const encoder = new TextEncoder();

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
    },
  });
}

function normalizeUsername(value) {
  if (typeof value !== "string") return null;
  const username = value.trim().toLowerCase();
  return USERNAME_PATTERN.test(username) ? username : null;
}

function toHex(bytes) {
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function fromHex(value) {
  if (typeof value !== "string" || value.length % 2 !== 0 || !/^[a-f0-9]+$/i.test(value)) {
    throw new Error("Invalid hex value");
  }
  return Uint8Array.from(value.match(/.{2}/g), (pair) => Number.parseInt(pair, 16));
}

async function passwordHash(password, salt, iterations = PASSWORD_ITERATIONS) {
  const key = await crypto.subtle.importKey(
    "raw",
    encoder.encode(password),
    "PBKDF2",
    false,
    ["deriveBits"],
  );
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", salt: fromHex(salt), iterations, hash: "SHA-256" },
    key,
    PASSWORD_BYTES * 8,
  );
  return toHex(new Uint8Array(bits));
}

function constantTimeEqual(left, right) {
  const a = encoder.encode(left);
  const b = encoder.encode(right);
  let mismatch = a.length ^ b.length;
  for (let index = 0; index < Math.max(a.length, b.length); index += 1) {
    mismatch |= (a[index] ?? 0) ^ (b[index] ?? 0);
  }
  return mismatch === 0;
}

async function readJson(request) {
  const length = Number(request.headers.get("content-length") ?? 0);
  if (length > 8_192) return null;
  try {
    const body = await request.json();
    return body && typeof body === "object" && !Array.isArray(body) ? body : null;
  } catch {
    return null;
  }
}

function denied(reason, expiresAt = 0) {
  return jsonResponse({
    valid: false,
    expiresAt,
    reason,
    serverTime: Date.now(),
  });
}

async function verify(request, env) {
  const body = await readJson(request);
  const username = normalizeUsername(body?.username);
  const password = typeof body?.password === "string" ? body.password : "";
  const deviceId = typeof body?.deviceId === "string" ? body.deviceId : "";
  if (!username || password.length < 1 || password.length > 256 || !DEVICE_PATTERN.test(deviceId)) {
    return denied("invalid_credentials");
  }

  const record = await env.USERS_KV.get(`user:${username}`, "json");
  const salt = record?.salt ?? "00000000000000000000000000000000";
  const storedHash = record?.passwordHash ?? "0".repeat(PASSWORD_BYTES * 2);
  const actualHash = await passwordHash(password, salt, record?.iterations ?? PASSWORD_ITERATIONS);
  if (!record || !constantTimeEqual(actualHash, storedHash)) {
    return denied("invalid_credentials");
  }

  const now = Date.now();
  const expiresAt = Number.isSafeInteger(record.expiresAt) ? record.expiresAt : 0;
  if (record.enabled !== true) return denied("disabled", expiresAt);
  if (expiresAt <= now) return denied("expired", expiresAt);

  const lockId = env.DEVICE_LOCKS.idFromName(username);
  const lock = env.DEVICE_LOCKS.get(lockId);
  const bindingResponse = await lock.fetch("https://device-lock/bind", {
    method: "POST",
    headers: { "content-type": "application/json" },
    body: JSON.stringify({ deviceId }),
  });
  const binding = await bindingResponse.json();
  if (!binding.valid) return denied("device_mismatch", expiresAt);

  return jsonResponse({ valid: true, expiresAt, reason: "ok", serverTime: now });
}

async function admin(request, env) {
  const supplied = request.headers.get("authorization")?.replace(/^Bearer\s+/i, "") ?? "";
  if (!env.ADMIN_SECRET || !constantTimeEqual(supplied, env.ADMIN_SECRET)) {
    return jsonResponse({ ok: false, error: "unauthorized" }, 401);
  }

  const body = await readJson(request);
  const action = body?.action;
  const username = normalizeUsername(body?.username);
  if (!body || !username) return jsonResponse({ ok: false, error: "invalid_request" }, 400);

  const key = `user:${username}`;
  if (action === "create") {
    if (typeof body.password !== "string" || body.password.length < 12 || body.password.length > 256) {
      return jsonResponse({ ok: false, error: "password_must_be_12_to_256_characters" }, 400);
    }
    if (!Number.isSafeInteger(body.expiresAt) || body.expiresAt <= Date.now()) {
      return jsonResponse({ ok: false, error: "expiresAt_must_be_a_future_epoch_millisecond_value" }, 400);
    }
    if (await env.USERS_KV.get(key)) return jsonResponse({ ok: false, error: "user_already_exists" }, 409);

    const saltBytes = crypto.getRandomValues(new Uint8Array(16));
    const salt = toHex(saltBytes);
    const passwordDigest = await passwordHash(body.password, salt);
    await env.USERS_KV.put(key, JSON.stringify({
      username,
      salt,
      passwordHash: passwordDigest,
      iterations: PASSWORD_ITERATIONS,
      expiresAt: body.expiresAt,
      enabled: true,
      createdAt: Date.now(),
    }));
    return jsonResponse({ ok: true, action, username, expiresAt: body.expiresAt }, 201);
  }

  const record = await env.USERS_KV.get(key, "json");
  if (!record) return jsonResponse({ ok: false, error: "user_not_found" }, 404);

  if (action === "extend") {
    if (!Number.isSafeInteger(body.expiresAt) || body.expiresAt <= Date.now()) {
      return jsonResponse({ ok: false, error: "expiresAt_must_be_a_future_epoch_millisecond_value" }, 400);
    }
    record.expiresAt = body.expiresAt;
    await env.USERS_KV.put(key, JSON.stringify(record));
    return jsonResponse({ ok: true, action, username, expiresAt: record.expiresAt });
  }

  if (action === "revoke") {
    record.enabled = false;
    record.revokedAt = Date.now();
    await env.USERS_KV.put(key, JSON.stringify(record));
    return jsonResponse({ ok: true, action, username });
  }

  if (action === "reset_device") {
    const lock = env.DEVICE_LOCKS.get(env.DEVICE_LOCKS.idFromName(username));
    const response = await lock.fetch("https://device-lock/reset", { method: "POST" });
    if (!response.ok) return jsonResponse({ ok: false, error: "device_reset_failed" }, 500);
    return jsonResponse({ ok: true, action, username });
  }

  return jsonResponse({ ok: false, error: "unsupported_action" }, 400);
}

export class DeviceLock {
  constructor(state) {
    this.state = state;
  }

  async fetch(request) {
    if (request.method !== "POST") return jsonResponse({ valid: false }, 405);
    const path = new URL(request.url).pathname;

    if (path === "/reset") {
      await this.state.storage.delete("deviceId");
      return jsonResponse({ ok: true });
    }

    if (path !== "/bind") return jsonResponse({ valid: false }, 404);
    const body = await readJson(request);
    const deviceId = typeof body?.deviceId === "string" ? body.deviceId : "";
    if (!DEVICE_PATTERN.test(deviceId)) return jsonResponse({ valid: false }, 400);

    return this.state.storage.transaction(async (transaction) => {
      const currentDeviceId = await transaction.get("deviceId");
      if (currentDeviceId === undefined) {
        await transaction.put("deviceId", deviceId);
        return jsonResponse({ valid: true });
      }
      return jsonResponse({ valid: constantTimeEqual(currentDeviceId, deviceId) });
    });
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname !== "/verify" && url.pathname !== "/admin") {
      return jsonResponse({ error: "not_found" }, 404);
    }
    if (request.method !== "POST") {
      return jsonResponse({ error: "method_not_allowed" }, 405);
    }
    return url.pathname === "/verify" ? verify(request, env) : admin(request, env);
  },
};
