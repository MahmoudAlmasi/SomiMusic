/*
 * SomiMusic's access service: who may open the app, until when, on which device.
 *
 *   POST /verify   asked by the app when it starts and every few hours after that
 *   POST /admin    manages the accounts, with ADMIN_SECRET as the bearer token
 *   GET  /         the same, as a page
 *
 * One file without dependencies, so it can be deployed with Wrangler or pasted
 * into the dashboard. What it is connected to:
 *
 *   USERS_KV       KV namespace     one record per account, under "user:<name>"
 *   ADMIN_SECRET   secret           opens /admin; without it /admin stays shut
 *   DEVICE_LOCKS   Durable Object   optional: settles two phones signing in at once
 *   RATE_LIMITER   rate limiter     optional: slows down password guessing
 *
 * See CLOUDFLARE_SETUP.md.
 */

/**
 * The most Cloudflare allows. Anything above makes every sign-in throw once it
 * is deployed, though not under `wrangler dev`, which has no such limit.
 */
const PASSWORD_ITERATIONS = 100_000;
const MIN_PASSWORD_LENGTH = 8;
const MAX_PASSWORD_LENGTH = 256;
const MAX_BODY_BYTES = 8_192;
const DAY_MS = 86_400_000;
const NEW_USERNAME = /^[a-z0-9._-]{3,48}$/;

/** SHA-256 in hex, which is what the app sends. */
const DEVICE_ID = /^[a-f0-9]{64}$/;

const encoder = new TextEncoder();

export default {
  async fetch(request, env) {
    try {
      return await route(request, env);
    } catch (error) {
      // The reason belongs in the Worker's log, not in a stranger's hands.
      console.error(error);
      return json({ ok: false, valid: false, error: "internal_error" }, 500);
    }
  },
};

function route(request, env) {
  const { pathname } = new URL(request.url);
  const page = pathname === "/" || pathname === "/panel";
  if (!page && pathname !== "/verify" && pathname !== "/admin") return json({ error: "not_found" }, 404);
  const method = page ? "GET" : "POST";
  if (request.method !== method) return json({ error: "method_not_allowed" }, 405, { allow: method });
  if (page) return panel();
  if (!env.USERS_KV) {
    console.error("The KV namespace USERS_KV is not connected to this Worker.");
    return json({ ok: false, valid: false, error: "not_configured" }, 503);
  }
  return pathname === "/verify" ? verify(request, env) : admin(request, env);
}

// ---- /verify ----------------------------------------------------------------

/**
 * A refusal is an answer, not an error, so it comes with a 200. The app signs a
 * listener out only on one of these reasons; any other status means it learned
 * nothing and may let a recently verified session carry on.
 */
function refused(reason, expiresAt = 0, status = 200) {
  return json({ valid: false, expiresAt, reason, serverTime: Date.now() }, status);
}

async function verify(request, env) {
  const body = await readJson(request);
  const username = normalizeUsername(body?.username);
  const password = typeof body?.password === "string" ? body.password : "";
  const deviceId = typeof body?.deviceId === "string" ? body.deviceId : "";
  if (!DEVICE_ID.test(deviceId)) return refused("invalid_request", 0, 400);
  if (!username || !password || password.length > MAX_PASSWORD_LENGTH) return refused("invalid_credentials");
  if (!(await allowed(env, `ip:${clientIp(request)}`)) || !(await allowed(env, `user:${username}`))) {
    return refused("rate_limited", 0, 429);
  }

  const user = await readUser(env, username);
  // Hashed even for a name nobody has, so the time taken doesn't tell which names exist.
  const { hash } = await hashPassword(password, user?.salt, user?.iterations);
  if (!user?.passwordHash || !sameText(hash, user.passwordHash)) return refused("invalid_credentials");

  const now = Date.now();
  const expiresAt = Number.isFinite(user.expiresAt) ? user.expiresAt : 0;
  if (!isEnabled(user)) return refused("disabled", expiresAt);
  if (expiresAt <= now) return refused("expired", expiresAt);
  if (user.boundDeviceId ? user.boundDeviceId !== deviceId : !(await bindDevice(env, user, deviceId))) {
    return refused("device_mismatch", expiresAt);
  }
  return json({ valid: true, expiresAt, reason: "ok", serverTime: now });
}

/** The first device to sign in is the one the account belongs to, until it is unlocked. */
async function bindDevice(env, user, deviceId) {
  if (env.DEVICE_LOCKS) {
    const owner = await deviceLock(env, user.username, "/claim", { deviceId });
    if (owner !== deviceId) return false;
  }
  await writeUser(env, { ...user, boundDeviceId: deviceId, lastLoginAt: Date.now() });
  return true;
}

// ---- /admin -----------------------------------------------------------------

async function admin(request, env) {
  const secret = env.ADMIN_SECRET?.trim();
  if (!secret) return json({ ok: false, error: "admin_secret_not_set" }, 503);
  if (!(await allowed(env, `admin:${clientIp(request)}`))) return json({ ok: false, error: "rate_limited" }, 429);
  const supplied = (request.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "").trim();
  if (!sameText(await digest(supplied), await digest(secret))) return json({ ok: false, error: "unauthorized" }, 401);

  const body = await readJson(request);
  if (typeof body?.action !== "string") return json({ ok: false, error: "invalid_request" }, 400);
  if (body.action === "list") return json({ ok: true, users: await listUsers(env) });
  if (body.action === "create") return createUser(env, body);

  const user = await readUser(env, normalizeUsername(body.username));
  if (!user) return json({ ok: false, error: "user_not_found" }, 404);
  switch (body.action) {
    case "extend":
    case "update":
      return updateUser(env, user, body);
    case "enable":
      return saved(env, { ...user, active: true, enabled: undefined });
    case "disable":
    case "revoke":
      return saved(env, { ...user, active: false, enabled: undefined });
    case "reset_device":
      await releaseDevice(env, user.username);
      return saved(env, { ...user, boundDeviceId: null });
    case "delete":
      await releaseDevice(env, user.username);
      await env.USERS_KV.delete(`user:${user.username}`);
      return json({ ok: true, deleted: user.username });
    default:
      return json({ ok: false, error: "unknown_action" }, 400);
  }
}

async function createUser(env, body) {
  const username = typeof body.username === "string" ? body.username.trim().toLowerCase() : "";
  if (!NEW_USERNAME.test(username)) return json({ ok: false, error: "invalid_username" }, 400);
  if (!isAcceptablePassword(body.password)) return json({ ok: false, error: "invalid_password" }, 400);
  const expiresAt = readExpiry(body, 0);
  if (!expiresAt) return json({ ok: false, error: "invalid_expiry" }, 400);
  if (await readUser(env, username)) return json({ ok: false, error: "user_already_exists" }, 409);
  await releaseDevice(env, username);
  return saved(env, {
    username,
    ...(await newPassword(body.password)),
    expiresAt,
    active: true,
    boundDeviceId: null,
    createdAt: Date.now(),
  }, 201);
}

/** Changes whatever [body] names: the expiry, the password, whether it is active, the device. */
async function updateUser(env, user, body) {
  const next = { ...user };
  if (body.expiresAt !== undefined || body.days !== undefined) {
    next.expiresAt = readExpiry(body, user.expiresAt);
    if (!next.expiresAt) return json({ ok: false, error: "invalid_expiry" }, 400);
  }
  if (body.password !== undefined) {
    if (!isAcceptablePassword(body.password)) return json({ ok: false, error: "invalid_password" }, 400);
    Object.assign(next, await newPassword(body.password));
  }
  if (typeof body.active === "boolean") Object.assign(next, { active: body.active, enabled: undefined });
  if (body.resetDevice === true) {
    await releaseDevice(env, user.username);
    next.boundDeviceId = null;
  }
  return saved(env, next);
}

/**
 * The new end of a subscription, or 0 for one that makes no sense: `expiresAt`
 * in epoch milliseconds, or `days` on top of whatever [current] still has left.
 */
function readExpiry(body, current) {
  const now = Date.now();
  if (body.days !== undefined) {
    const days = Number(body.days);
    if (!Number.isInteger(days) || days < 1 || days > 3_650) return 0;
    return Math.max(now, Number.isFinite(current) ? current : 0) + days * DAY_MS;
  }
  const expiresAt = Number(body.expiresAt);
  return Number.isSafeInteger(expiresAt) && expiresAt > now ? expiresAt : 0;
}

async function listUsers(env) {
  const names = [];
  let cursor;
  do {
    const page = await env.USERS_KV.list({ prefix: "user:", cursor });
    names.push(...page.keys.map((key) => key.name));
    cursor = page.list_complete ? undefined : page.cursor;
  } while (cursor);

  const users = [];
  // A hundred at a time is the most KV reads in one go.
  for (let from = 0; from < names.length; from += 100) {
    const records = await env.USERS_KV.get(names.slice(from, from + 100), "json");
    for (const [name, user] of records) {
      if (user) users.push(describeUser({ ...user, username: name.slice("user:".length) }));
    }
  }
  return users;
}

/** An account as the admin sees it, which leaves out the salt and the hash. */
function describeUser(user) {
  return {
    username: user.username,
    expiresAt: user.expiresAt ?? 0,
    active: isEnabled(user),
    boundDeviceId: user.boundDeviceId ?? null,
    createdAt: user.createdAt ?? null,
    lastLoginAt: user.lastLoginAt ?? null,
  };
}

// ---- Accounts ---------------------------------------------------------------

/** Forgiving about case and stray characters, as signing in has always been. */
function normalizeUsername(value) {
  if (typeof value !== "string") return "";
  const username = value.trim().toLowerCase().replace(/[^a-z0-9._-]/g, "");
  return username.length <= 128 ? username : "";
}

/** Earlier versions of this service wrote `enabled` where this one writes `active`. */
function isEnabled(user) {
  return user.active !== false && user.enabled !== false;
}

async function readUser(env, username) {
  const user = username ? await env.USERS_KV.get(`user:${username}`, "json") : null;
  return user && { ...user, username };
}

async function writeUser(env, user) {
  await env.USERS_KV.put(`user:${user.username}`, JSON.stringify(user));
}

async function saved(env, user, status = 200) {
  await writeUser(env, user);
  return json({ ok: true, user: describeUser(user) }, status);
}

function isAcceptablePassword(value) {
  return typeof value === "string" && value.length >= MIN_PASSWORD_LENGTH && value.length <= MAX_PASSWORD_LENGTH;
}

async function newPassword(password) {
  const { salt, hash } = await hashPassword(password);
  return { salt, passwordHash: hash, iterations: PASSWORD_ITERATIONS };
}

/** Records without an iteration count predate it, and used today's. */
async function hashPassword(password, salt = toHex(crypto.getRandomValues(new Uint8Array(16))), iterations = PASSWORD_ITERATIONS) {
  const key = await crypto.subtle.importKey("raw", encoder.encode(password), "PBKDF2", false, ["deriveBits"]);
  const bits = await crypto.subtle.deriveBits(
    { name: "PBKDF2", hash: "SHA-256", salt: fromHex(salt), iterations },
    key,
    256,
  );
  return { salt, hash: toHex(new Uint8Array(bits)) };
}

// ---- One device per account -------------------------------------------------

/**
 * Decides which device an unbound account goes to. KV can take a minute to show
 * a write everywhere, which is long enough for two phones to both be the first.
 */
export class DeviceLock {
  constructor(state) {
    this.storage = state.storage;
  }

  async fetch(request) {
    if (new URL(request.url).pathname === "/release") {
      await this.storage.delete("deviceId");
      return json({ owner: null });
    }
    const { deviceId } = await request.json();
    const owner = await this.storage.transaction(async (storage) => {
      const current = await storage.get("deviceId");
      if (current === undefined) await storage.put("deviceId", deviceId);
      return current ?? deviceId;
    });
    return json({ owner });
  }
}

async function deviceLock(env, username, path, body = {}) {
  const lock = env.DEVICE_LOCKS.get(env.DEVICE_LOCKS.idFromName(username));
  const response = await lock.fetch(`https://device-lock${path}`, { method: "POST", body: JSON.stringify(body) });
  if (!response.ok) throw new Error(`The device lock answered HTTP ${response.status}`);
  return (await response.json()).owner;
}

async function releaseDevice(env, username) {
  if (env.DEVICE_LOCKS) await deviceLock(env, username, "/release");
}

// ---- Requests and replies ---------------------------------------------------

function json(body, status = 200, headers = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: {
      "content-type": "application/json; charset=utf-8",
      "cache-control": "no-store",
      "x-content-type-options": "nosniff",
      ...headers,
    },
  });
}

/** The request's JSON object, or null for anything else, or for more of it than any client sends. */
async function readJson(request) {
  if (!request.body) return null;
  const decoder = new TextDecoder();
  let text = "";
  let size = 0;
  // Counted as it arrives: a chunked request states no length to check up front.
  for await (const chunk of request.body) {
    size += chunk.byteLength;
    if (size > MAX_BODY_BYTES) return null;
    text += decoder.decode(chunk, { stream: true });
  }
  try {
    const body = JSON.parse(text + decoder.decode());
    return body && typeof body === "object" && !Array.isArray(body) ? body : null;
  } catch {
    return null;
  }
}

function clientIp(request) {
  return request.headers.get("cf-connecting-ip") ?? "unknown";
}

async function allowed(env, key) {
  return !env.RATE_LIMITER || (await env.RATE_LIMITER.limit({ key })).success;
}

// ---- Bytes ------------------------------------------------------------------

function toHex(bytes) {
  return Array.from(bytes, (byte) => byte.toString(16).padStart(2, "0")).join("");
}

function fromHex(value) {
  return Uint8Array.from(value.match(/../g) ?? [], (pair) => Number.parseInt(pair, 16));
}

async function digest(text) {
  return toHex(new Uint8Array(await crypto.subtle.digest("SHA-256", encoder.encode(text))));
}

/** Takes as long for a near miss as for a wild guess. */
function sameText(left, right) {
  if (left.length !== right.length) return false;
  let difference = 0;
  for (let at = 0; at < left.length; at += 1) difference |= left.charCodeAt(at) ^ right.charCodeAt(at);
  return difference === 0;
}

// ---- The admin page ---------------------------------------------------------

/**
 * The page holds no data and no secret of its own: it asks for ADMIN_SECRET and
 * then talks to /admin like any other client. Names and device ids are only ever
 * set as text, and the policy below keeps any other script from running.
 */
function panel() {
  const nonce = crypto.randomUUID();
  const policy = [
    "default-src 'none'",
    `script-src 'nonce-${nonce}'`,
    `style-src 'nonce-${nonce}'`,
    "connect-src 'self'",
    "base-uri 'none'",
    "form-action 'none'",
    "frame-ancestors 'none'",
  ].join("; ");
  return new Response(PANEL.replaceAll("__NONCE__", nonce), {
    headers: {
      "content-type": "text/html; charset=utf-8",
      "content-security-policy": policy,
      "cache-control": "no-store",
      "referrer-policy": "no-referrer",
      "x-content-type-options": "nosniff",
      "x-robots-tag": "noindex",
    },
  });
}

const PANEL = String.raw`<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>SomiMusic accounts</title>
<style nonce="__NONCE__">
  :root {
    color-scheme: light dark;
    --page: light-dark(#f4f5f7, #0f1115);
    --card: light-dark(#ffffff, #181b22);
    --line: light-dark(#d8dce3, #2a2f3d);
    --text: light-dark(#14171d, #f1f5f9);
    --soft: light-dark(#59616e, #9aa5b5);
    --accent: light-dark(#2459c9, #7fa8ff);
    --good: light-dark(#17713a, #4ade80);
    --bad: light-dark(#b3261e, #ff8a80);
  }
  * { box-sizing: border-box; }
  body { margin: 0; padding: 24px 16px 64px; background: var(--page); color: var(--text); font: 16px/1.5 system-ui, sans-serif; }
  main { max-width: 720px; margin: 0 auto; }
  h1 { font-size: 24px; margin: 0 0 16px; }
  h2 { font-size: 18px; margin: 0 0 12px; }
  form, li { background: var(--card); border: 1px solid var(--line); border-radius: 12px; padding: 16px; }
  form { display: grid; gap: 12px; margin-bottom: 24px; }
  label { display: grid; gap: 4px; font-size: 14px; color: var(--soft); }
  input, button { font: inherit; color: var(--text); border: 1px solid var(--line); border-radius: 8px; padding: 10px 12px; min-height: 44px; background: var(--page); }
  input { width: 100%; }
  button { cursor: pointer; }
  button:hover { border-color: var(--accent); }
  button:disabled { opacity: .5; cursor: default; }
  .main { background: var(--accent); border-color: var(--accent); color: var(--page); font-weight: 600; }
  .danger { color: var(--bad); }
  :focus-visible { outline: 2px solid var(--accent); outline-offset: 2px; }
  .fields { display: grid; gap: 12px; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); }
  .actions { display: flex; flex-wrap: wrap; gap: 8px; }
  .password { display: flex; gap: 8px; }
  #message { min-height: 24px; margin: 0 0 16px; }
  #message.bad, .state.bad { color: var(--bad); }
  #message.good, .state.good { color: var(--good); }
  ul { list-style: none; margin: 0; padding: 0; display: grid; gap: 12px; }
  .top { display: flex; justify-content: space-between; gap: 12px; }
  .name { font-weight: 600; overflow-wrap: anywhere; }
  .detail { color: var(--soft); font-size: 14px; margin: 4px 0 12px; }
  [hidden] { display: none !important; }
</style>
</head>
<body>
<main>
  <h1>SomiMusic accounts</h1>

  <form id="open">
    <label>Admin secret
      <input id="secret" type="password" autocomplete="current-password" required>
    </label>
    <button class="main">Open</button>
  </form>

  <p id="message" role="status"></p>

  <div id="accounts" hidden>
    <form id="create">
      <h2>New account</h2>
      <div class="fields">
        <label>Username
          <input id="username" autocomplete="off" autocapitalize="none" spellcheck="false" required minlength="3" maxlength="48" pattern="[A-Za-z0-9._\-]+" title="Letters, digits, dots, dashes and underscores">
        </label>
        <label>Days of access
          <input id="days" type="number" min="1" max="3650" value="30" required>
        </label>
      </div>
      <label>Password
        <span class="password">
          <input id="password" autocomplete="off" autocapitalize="none" spellcheck="false" required minlength="8" maxlength="256">
          <button type="button" id="generate">Generate</button>
        </span>
      </label>
      <button class="main">Create account</button>
    </form>
    <ul id="users"></ul>
  </div>
</main>

<script nonce="__NONCE__">
const byId = (id) => document.getElementById(id);
const date = new Intl.DateTimeFormat(undefined, { dateStyle: "medium" });
const DAY = 86400000;
const ERRORS = {
  unauthorized: "That is not the admin secret.",
  rate_limited: "Too many requests. Wait a minute and try again.",
  admin_secret_not_set: "ADMIN_SECRET is not set for this Worker.",
  not_configured: "The KV namespace USERS_KV is not connected to this Worker.",
  invalid_username: "A username has 3 to 48 letters, digits, dots, dashes or underscores.",
  invalid_password: "A password has 8 to 256 characters.",
  invalid_expiry: "The number of days must be between 1 and 3650.",
  user_already_exists: "That username is taken.",
  user_not_found: "That account no longer exists.",
};
let secret = "";
let users = new Map();

function say(text, kind = "good") {
  byId("message").textContent = text;
  byId("message").className = kind;
}

async function call(payload) {
  const response = await fetch("/admin", {
    method: "POST",
    headers: { "content-type": "application/json", authorization: "Bearer " + secret },
    body: JSON.stringify(payload),
  });
  const result = await response.json().catch(() => ({}));
  if (!result.ok) throw new Error(ERRORS[result.error] ?? "The service answered: " + (result.error ?? response.status));
  return result;
}

/** Runs one action with its button held down, and reports how it went. */
async function run(button, action) {
  button.disabled = true;
  try {
    await action();
  } catch (error) {
    say(error.message, "bad");
  } finally {
    button.disabled = false;
  }
}

function element(tag, className, text) {
  const node = document.createElement(tag);
  if (className) node.className = className;
  if (text) node.textContent = text;
  return node;
}

function action(label, className, task) {
  const button = element("button", className, label);
  button.type = "button";
  button.addEventListener("click", () => run(button, task));
  return button;
}

function stateOf(user) {
  if (!user.active) return ["Disabled", "bad"];
  return user.expiresAt > Date.now() ? ["Active", "good"] : ["Expired", "bad"];
}

function row(user) {
  const name = user.username;
  const change = async (payload, done) => {
    const result = await call({ username: name, ...payload });
    users.set(name, result.user);
    draw();
    say(done(result.user));
  };
  const [label, kind] = stateOf(user);
  const item = element("li");
  const top = element("div", "top");
  top.append(element("span", "name", name), element("span", "state " + kind, label));
  const left = Math.ceil((user.expiresAt - Date.now()) / DAY);
  const details = [
    left > 0 ? "Until " + date.format(user.expiresAt) + " (" + left + (left === 1 ? " day)" : " days)") : "Ended " + date.format(user.expiresAt),
    user.boundDeviceId ? "locked to device " + user.boundDeviceId.slice(0, 8) : "not locked to a device",
  ];
  const actions = element("div", "actions");
  actions.append(
    action("Add 30 days", "", () => change({ action: "extend", days: 30, active: true }, (next) => name + " runs until " + date.format(next.expiresAt) + ".")),
    action("New password", "", async () => {
      const password = prompt("New password for " + name, randomPassword());
      if (password !== null) await change({ action: "update", password }, () => name + " now signs in with: " + password);
    }),
    action(user.active ? "Disable" : "Enable", "", () => change({ action: user.active ? "disable" : "enable" }, (next) => name + (next.active ? " can sign in again." : " is signed out at the next check."))),
  );
  if (user.boundDeviceId) {
    actions.append(action("Unlock device", "", () => change({ action: "reset_device" }, () => "The next device to sign in as " + name + " gets the account.")));
  }
  actions.append(action("Delete", "danger", async () => {
    if (!confirm("Delete " + name + "? This cannot be undone.")) return;
    await call({ action: "delete", username: name });
    users.delete(name);
    draw();
    say(name + " is deleted.");
  }));
  item.append(top, element("p", "detail", details.join(" · ")), actions);
  return item;
}

function draw() {
  const sorted = [...users.values()].sort((a, b) => a.username.localeCompare(b.username));
  byId("users").replaceChildren(...sorted.map(row));
}

function randomPassword() {
  // No letters or digits that are easily taken for one another.
  const alphabet = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKMNPQRSTUVWXYZ23456789";
  const bytes = crypto.getRandomValues(new Uint8Array(64)).filter((byte) => byte < alphabet.length * 4);
  return Array.from(bytes.slice(0, 14), (byte) => alphabet[byte % alphabet.length]).join("");
}

byId("open").addEventListener("submit", (event) => {
  event.preventDefault();
  run(event.submitter, async () => {
    secret = byId("secret").value.trim();
    const result = await call({ action: "list" });
    users = new Map(result.users.map((user) => [user.username, user]));
    byId("open").hidden = true;
    byId("accounts").hidden = false;
    draw();
    say(users.size === 1 ? "1 account" : users.size + " accounts");
  });
});

byId("generate").addEventListener("click", () => { byId("password").value = randomPassword(); });

byId("create").addEventListener("submit", (event) => {
  event.preventDefault();
  run(event.submitter, async () => {
    const password = byId("password").value;
    const { user } = await call({ action: "create", username: byId("username").value, password, days: Number(byId("days").value) });
    users.set(user.username, user);
    draw();
    event.target.reset();
    say("Created " + user.username + " with the password: " + password);
  });
});
</script>
</body>
</html>`;
