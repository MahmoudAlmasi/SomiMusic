import assert from "node:assert/strict";
import { webcrypto } from "node:crypto";
import test from "node:test";
import worker, { DeviceLock } from "./worker.js";

globalThis.crypto ??= webcrypto;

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
    this.tail = result.then(() => undefined, () => undefined);
    return result;
  }
}

function environment() {
  const users = new Map();
  const locks = new Map();
  return {
    ADMIN_SECRET: "test-admin-secret",
    USERS_KV: {
      async get(key, type) {
        const value = users.get(key);
        if (type === "json" && value !== undefined) return JSON.parse(value);
        return value ?? null;
      },
      async put(key, value) {
        users.set(key, value);
      },
    },
    DEVICE_LOCKS: {
      idFromName: (name) => name,
      get(id) {
        if (!locks.has(id)) {
          const storage = new MemoryStorage();
          const instance = new DeviceLock({ storage });
          locks.set(id, {
            fetch: (url, init) => instance.fetch(new Request(url, init)),
          });
        }
        return locks.get(id);
      },
    },
  };
}

function post(path, body, headers = {}) {
  return new Request(`https://worker.test${path}`, {
    method: "POST",
    headers: { "content-type": "application/json", ...headers },
    body: JSON.stringify(body),
  });
}

const adminHeaders = { authorization: "Bearer test-admin-secret" };

test("validates credentials and binds an account to its first device", async () => {
  const env = environment();
  const expiresAt = Date.now() + 60_000;
  const created = await worker.fetch(post("/admin", {
    action: "create",
    username: "Listener01",
    password: "a-strong-access-key",
    expiresAt,
  }, adminHeaders), env);
  assert.equal(created.status, 201);

  const user = JSON.parse(await env.USERS_KV.get("user:listener01"));
  assert.equal("password" in user, false);
  assert.equal(typeof user.passwordHash, "string");

  const deviceIds = ["a".repeat(64), "b".repeat(64)];
  const results = await Promise.all(deviceIds.map(async (deviceId) => {
    const response = await worker.fetch(post("/verify", {
      username: "listener01",
      password: "a-strong-access-key",
      deviceId,
    }), env);
    return response.json();
  }));
  assert.equal(results.filter((result) => result.valid).length, 1, JSON.stringify(results));
  assert.equal(results.filter((result) => result.reason === "device_mismatch").length, 1);

  const boundDeviceId = deviceIds[results.findIndex((result) => result.valid)];
  const sameDevice = await worker.fetch(post("/verify", {
    username: "listener01",
    password: "a-strong-access-key",
    deviceId: boundDeviceId,
  }), env);
  assert.equal((await sameDevice.json()).valid, true);
});

test("rejects invalid credentials and revoked accounts", async () => {
  const env = environment();
  const expiresAt = Date.now() + 60_000;
  await worker.fetch(post("/admin", {
    action: "create",
    username: "listener02",
    password: "another-strong-key",
    expiresAt,
  }, adminHeaders), env);

  const wrongPassword = await worker.fetch(post("/verify", {
    username: "listener02",
    password: "wrong-key",
    deviceId: "c".repeat(64),
  }), env);
  assert.equal((await wrongPassword.json()).reason, "invalid_credentials");

  await worker.fetch(post("/admin", { action: "revoke", username: "listener02" }, adminHeaders), env);
  const revoked = await worker.fetch(post("/verify", {
    username: "listener02",
    password: "another-strong-key",
    deviceId: "c".repeat(64),
  }), env);
  assert.equal((await revoked.json()).reason, "disabled");
});

test("requires the admin secret and validates expiry updates", async () => {
  const env = environment();
  const unauthorized = await worker.fetch(post("/admin", {
    action: "create",
    username: "listener03",
    password: "another-strong-key",
    expiresAt: Date.now() + 60_000,
  }), env);
  assert.equal(unauthorized.status, 401);

  const badExpiry = await worker.fetch(post("/admin", {
    action: "create",
    username: "listener03",
    password: "another-strong-key",
    expiresAt: Date.now() - 1,
  }, adminHeaders), env);
  assert.equal(badExpiry.status, 400);
});

test("rejects subscriptions expired according to the Worker clock", async () => {
  const env = environment();
  await worker.fetch(post("/admin", {
    action: "create",
    username: "listener04",
    password: "another-strong-key",
    expiresAt: Date.now() + 60_000,
  }, adminHeaders), env);

  const user = JSON.parse(await env.USERS_KV.get("user:listener04"));
  user.expiresAt = Date.now() - 1;
  await env.USERS_KV.put("user:listener04", JSON.stringify(user));

  const response = await worker.fetch(post("/verify", {
    username: "listener04",
    password: "another-strong-key",
    deviceId: "d".repeat(64),
  }), env);
  const result = await response.json();
  assert.equal(result.valid, false);
  assert.equal(result.reason, "expired");
  assert.ok(result.serverTime >= result.expiresAt);
});
