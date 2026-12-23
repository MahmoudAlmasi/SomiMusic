import assert from "node:assert/strict";
import test from "node:test";
import worker, { DeviceLock } from "./worker.js";

const SECRET = "test-admin-secret";
const DAY = 86_400_000;
const PHONE = "a".repeat(64);
const TABLET = "b".repeat(64);

/** KV as the Worker sees it: JSON on request, a hundred keys per read, lists in pages. */
class MemoryKv {
  values = new Map();
  pageSize = 1_000;

  async get(key, type) {
    if (Array.isArray(key)) {
      assert.ok(key.length <= 100, "KV reads at most 100 keys at once");
      return new Map(await Promise.all(key.map(async (one) => [one, await this.get(one, type)])));
    }
    const value = this.values.get(key);
    if (value === undefined) return null;
    return type === "json" ? JSON.parse(value) : value;
  }

  async put(key, value) {
    this.values.set(key, value);
  }

  async delete(key) {
    this.values.delete(key);
  }

  async list({ prefix, cursor }) {
    const names = [...this.values.keys()].filter((name) => name.startsWith(prefix)).sort();
    const from = Number(cursor ?? 0);
    const keys = names.slice(from, from + this.pageSize).map((name) => ({ name }));
    const next = from + keys.length;
    return next < names.length ? { keys, list_complete: false, cursor: String(next) } : { keys, list_complete: true };
  }
}

/** Durable Object storage, whose transactions run one after another. */
class MemoryStorage {
  values = new Map();
  tail = Promise.resolve();

  async get(key) {
    return this.values.get(key);
  }

  async put(key, value) {
    this.values.set(key, value);
  }

  async delete(key) {
    return this.values.delete(key);
  }

  transaction(operation) {
    const result = this.tail.then(() => operation(this));
    this.tail = result.catch(() => {});
    return result;
  }
}

function deviceLocks() {
  const locks = new Map();
  return {
    idFromName: (name) => name,
    get(id) {
      if (!locks.has(id)) locks.set(id, new DeviceLock({ storage: new MemoryStorage() }));
      return { fetch: (url, init) => locks.get(id).fetch(new Request(url, init)) };
    },
  };
}

/** Wrangler connects everything; a Worker pasted into the dashboard has KV and the secret alone. */
const setups = {
  "with everything connected": () => ({ ADMIN_SECRET: SECRET, USERS_KV: new MemoryKv(), DEVICE_LOCKS: deviceLocks() }),
  "with KV alone": () => ({ ADMIN_SECRET: SECRET, USERS_KV: new MemoryKv() }),
};

function post(path, body, headers = {}) {
  return new Request(`https://worker.test${path}`, {
    method: "POST",
    headers: { "content-type": "application/json", ...headers },
    body: typeof body === "string" ? body : JSON.stringify(body),
  });
}

async function admin(env, body, secret = SECRET) {
  const response = await worker.fetch(post("/admin", body, { authorization: `Bearer ${secret}` }), env);
  return { status: response.status, ...(await response.json()) };
}

async function verify(env, username, password, deviceId = PHONE) {
  const response = await worker.fetch(post("/verify", { username, password, deviceId }), env);
  return { status: response.status, ...(await response.json()) };
}

const newUser = (env, username = "listener") =>
  admin(env, { action: "create", username, password: "a-strong-password", days: 30 });

for (const [name, environment] of Object.entries(setups)) {
  test(`${name}, an account signs in on its first device and no other`, async () => {
    const env = environment();
    assert.equal((await newUser(env)).status, 201);

    const first = await verify(env, " Listener ", "a-strong-password");
    assert.equal(first.status, 200);
    assert.equal(first.valid, true);
    assert.equal(first.reason, "ok");
    assert.ok(first.expiresAt > first.serverTime + 29 * DAY);

    const other = await verify(env, "listener", "a-strong-password", TABLET);
    assert.deepEqual([other.status, other.valid, other.reason], [200, false, "device_mismatch"]);
    assert.equal((await verify(env, "listener", "a-strong-password")).valid, true);
  });

  test(`${name}, unlocking hands the account to the next device`, async () => {
    const env = environment();
    await newUser(env);
    await verify(env, "listener", "a-strong-password");
    const { user } = await admin(env, { action: "reset_device", username: "listener" });
    assert.equal(user.boundDeviceId, null);
    assert.equal((await verify(env, "listener", "a-strong-password", TABLET)).valid, true);
    assert.equal((await verify(env, "listener", "a-strong-password", PHONE)).reason, "device_mismatch");
  });

  test(`${name}, a name that is deleted and created again starts unlocked`, async () => {
    const env = environment();
    await newUser(env);
    await verify(env, "listener", "a-strong-password");
    assert.equal((await admin(env, { action: "delete", username: "listener" })).deleted, "listener");
    assert.equal((await verify(env, "listener", "a-strong-password")).reason, "invalid_credentials");
    await newUser(env);
    assert.equal((await verify(env, "listener", "a-strong-password", TABLET)).valid, true);
  });
}

test("two devices signing in at the same moment cannot both have the account", async () => {
  const env = setups["with everything connected"]();
  await newUser(env);
  const results = await Promise.all(
    [PHONE, TABLET].map((device) => verify(env, "listener", "a-strong-password", device)),
  );
  assert.deepEqual(results.map((result) => result.reason).sort(), ["device_mismatch", "ok"]);
});

test("accounts made by the version deployed before this one keep working", async () => {
  const env = setups["with everything connected"]();
  await newUser(env);
  const { salt, passwordHash } = await env.USERS_KV.get("user:listener", "json");
  const old = { username: "old", salt, passwordHash, expiresAt: Date.now() + DAY, active: true, boundDeviceId: PHONE };
  await env.USERS_KV.put("user:old", JSON.stringify(old));

  assert.equal((await verify(env, "old", "a-strong-password", PHONE)).valid, true);
  assert.equal((await verify(env, "old", "a-strong-password", TABLET)).reason, "device_mismatch");
  await env.USERS_KV.put("user:old", JSON.stringify({ ...old, active: false }));
  assert.equal((await verify(env, "old", "a-strong-password")).reason, "disabled");
  await env.USERS_KV.put("user:old", JSON.stringify({ ...old, active: undefined, enabled: false }));
  assert.equal((await verify(env, "old", "a-strong-password")).reason, "disabled");
  await admin(env, { action: "enable", username: "old" });
  assert.equal((await verify(env, "old", "a-strong-password")).valid, true);
});

test("a wrong password and a name nobody has look the same", async () => {
  const env = setups["with KV alone"]();
  await newUser(env);
  const wrong = await verify(env, "listener", "not-the-password");
  const unknown = await verify(env, "nobody", "not-the-password");
  for (const result of [wrong, unknown]) result.serverTime = 0;
  assert.deepEqual(wrong, unknown);
  assert.equal(wrong.reason, "invalid_credentials");
});

test("an account that is disabled or has run out is refused, and says which", async () => {
  const env = setups["with KV alone"]();
  await newUser(env);
  await admin(env, { action: "disable", username: "listener" });
  assert.equal((await verify(env, "listener", "a-strong-password")).reason, "disabled");
  await admin(env, { action: "enable", username: "listener" });

  const user = await env.USERS_KV.get("user:listener", "json");
  await env.USERS_KV.put("user:listener", JSON.stringify({ ...user, expiresAt: Date.now() - 1 }));
  const expired = await verify(env, "listener", "a-strong-password");
  assert.equal(expired.reason, "expired");
  assert.ok(expired.serverTime >= expired.expiresAt);
});

test("a device id that is not one gets no further", async () => {
  const env = setups["with KV alone"]();
  await newUser(env);
  for (const deviceId of ["", undefined, "a".repeat(63), "<img src=x onerror=alert(1)>", { a: 1 }]) {
    const result = await verify(env, "listener", "a-strong-password", deviceId ?? null);
    assert.deepEqual([result.status, result.valid, result.reason], [400, false, "invalid_request"]);
  }
  assert.equal((await env.USERS_KV.get("user:listener", "json")).boundDeviceId, null);
});

test("passwords are stored as a salted hash the Workers runtime can compute", async () => {
  const env = setups["with KV alone"]();
  await newUser(env);
  await newUser(env, "second");
  const [first, second] = await Promise.all(["listener", "second"].map((name) => env.USERS_KV.get(`user:${name}`, "json")));
  assert.equal(JSON.stringify(first).includes("a-strong-password"), false);
  assert.notEqual(first.passwordHash, second.passwordHash);
  assert.ok(first.iterations <= 100_000, "Workers refuse more than 100,000 iterations");
});

test("adding days keeps the days that are left", async () => {
  const env = setups["with KV alone"]();
  const { user } = await newUser(env);
  const longer = await admin(env, { action: "extend", username: "listener", days: 30 });
  assert.equal(longer.user.expiresAt, user.expiresAt + 30 * DAY);

  const record = await env.USERS_KV.get("user:listener", "json");
  await env.USERS_KV.put("user:listener", JSON.stringify({ ...record, expiresAt: Date.now() - 100 * DAY }));
  const renewed = await admin(env, { action: "extend", username: "listener", days: 1 });
  assert.ok(renewed.user.expiresAt > Date.now() && renewed.user.expiresAt <= Date.now() + DAY);

  const until = Date.now() + 5 * DAY;
  assert.equal((await admin(env, { action: "extend", username: "listener", expiresAt: until })).user.expiresAt, until);
});

test("a new password replaces the old one", async () => {
  const env = setups["with KV alone"]();
  await newUser(env);
  await admin(env, { action: "update", username: "listener", password: "another-password" });
  assert.equal((await verify(env, "listener", "a-strong-password")).reason, "invalid_credentials");
  assert.equal((await verify(env, "listener", "another-password")).valid, true);
});

test("the admin API turns nonsense away", async () => {
  const env = setups["with KV alone"]();
  const create = { action: "create", username: "listener", password: "a-strong-password", days: 30 };
  const cases = [
    [{ ...create, username: "no" }, 400, "invalid_username"],
    [{ ...create, username: "white space" }, 400, "invalid_username"],
    [{ ...create, password: "short" }, 400, "invalid_password"],
    [{ ...create, days: 0 }, 400, "invalid_expiry"],
    [{ ...create, days: undefined, expiresAt: Date.now() - 1 }, 400, "invalid_expiry"],
    [{ action: "extend", username: "nobody", days: 30 }, 404, "user_not_found"],
    [{ username: "listener" }, 400, "invalid_request"],
    ["[]", 400, "invalid_request"],
    ["not json", 400, "invalid_request"],
  ];
  for (const [body, status, error] of cases) {
    const result = await admin(env, body);
    assert.deepEqual([result.status, result.error], [status, error], JSON.stringify(body));
  }
  await newUser(env);
  assert.equal((await newUser(env)).error, "user_already_exists");
  assert.equal((await admin(env, { action: "explode", username: "listener" })).error, "unknown_action");
  assert.equal((await admin(env, { action: "update", username: "listener", password: "short" })).error, "invalid_password");
});

test("the list has every account and none of their hashes", async () => {
  const env = setups["with KV alone"]();
  await newUser(env);
  const record = await env.USERS_KV.get("user:listener", "json");
  for (let n = 0; n < 250; n += 1) await env.USERS_KV.put(`user:u${n}`, JSON.stringify({ ...record, username: `u${n}` }));
  env.USERS_KV.pageSize = 120;
  const { users } = await admin(env, { action: "list" });
  assert.equal(new Set(users.map((user) => user.username)).size, 251);
  assert.equal(JSON.stringify(users).includes(record.passwordHash), false);
  assert.equal(JSON.stringify(users).includes(record.salt), false);
});

test("the admin API opens for the secret alone", async () => {
  const env = setups["with KV alone"]();
  assert.equal((await admin(env, { action: "list" }, "wrong")).status, 401);
  assert.equal((await admin(env, { action: "list" }, "")).status, 401);
  assert.equal((await admin({ ...env, ADMIN_SECRET: `${SECRET}\n` }, { action: "list" })).status, 200);
  assert.equal((await admin({ ...env, ADMIN_SECRET: undefined }, { action: "list" }, "")).status, 503);
  assert.equal((await admin({ ...env, ADMIN_SECRET: " " }, { action: "list" }, "")).status, 503);
});

test("guessing is slowed down for each address and each account", async () => {
  const asked = [];
  const env = {
    ...setups["with KV alone"](),
    RATE_LIMITER: { limit: async ({ key }) => ({ success: asked.push(key) && !key.startsWith("user:busy") }) },
  };
  await newUser(env);
  assert.equal((await verify(env, "listener", "a-strong-password")).valid, true);
  const limited = await verify(env, "busy", "whatever");
  assert.deepEqual([limited.status, limited.valid, limited.reason], [429, false, "rate_limited"]);
  assert.deepEqual([...new Set(asked)], ["admin:unknown", "ip:unknown", "user:listener", "user:busy"]);
});

test("an oversized request is not read to its end", async () => {
  const env = setups["with KV alone"]();
  let sent = 0;
  const endless = new ReadableStream({
    pull(controller) {
      sent += 1;
      controller.enqueue(new Uint8Array(4_096).fill(32));
    },
  });
  const request = new Request("https://worker.test/verify", { method: "POST", body: endless, duplex: "half" });
  assert.equal((await worker.fetch(request, env)).status, 400);
  assert.ok(sent < 10, `read ${sent} chunks`);
});

test("a failure inside says nothing about the inside", async (t) => {
  t.mock.method(console, "error", () => {});
  const broken = { ADMIN_SECRET: SECRET, USERS_KV: { get: async () => { throw new Error("KV namespace 1234 is gone"); } } };
  const response = await worker.fetch(post("/verify", { username: "a", password: "b", deviceId: PHONE }), broken);
  assert.equal(response.status, 500);
  assert.equal((await response.text()).includes("1234"), false);
  assert.equal((await verify({ ADMIN_SECRET: SECRET }, "listener", "a-strong-password")).status, 503);
});

test("other addresses and methods lead nowhere, and no other site may ask", async () => {
  const env = setups["with KV alone"]();
  const ask = (path, method) => worker.fetch(new Request(`https://worker.test${path}`, { method }), env);
  assert.equal((await ask("/users", "GET")).status, 404);
  const wrongMethod = await ask("/verify", "GET");
  assert.deepEqual([wrongMethod.status, wrongMethod.headers.get("allow")], [405, "POST"]);
  const preflight = await ask("/admin", "OPTIONS");
  assert.equal(preflight.status, 405);
  assert.equal(preflight.headers.get("access-control-allow-origin"), null);
});

test("the admin page runs its own script and nothing else", async () => {
  const env = setups["with KV alone"]();
  const load = () => worker.fetch(new Request("https://worker.test/panel"), env);
  const page = await load();
  const html = await page.text();
  const policy = page.headers.get("content-security-policy");
  const [, nonce] = policy.match(/script-src 'nonce-([^']+)'/);
  assert.match(policy, /default-src 'none'/);
  assert.match(policy, /frame-ancestors 'none'/);
  assert.equal(policy.includes("unsafe-inline"), false);
  assert.equal(html.split(`nonce="${nonce}"`).length, 3, "one style and one script carry the nonce");
  assert.doesNotMatch(html, /__NONCE__|innerHTML|insertAdjacentHTML|document\.write|\son[a-z]+=/);
  assert.notEqual((await load()).headers.get("content-security-policy"), policy);
});
