/*
 * SomiMusic's Listen Together server.
 *
 *   POST /api/parties                  start a party, and be its host
 *   GET  /api/parties/<code>/preview   who is in it, before joining
 *   POST /api/parties/<code>/join      join it, or come back to it
 *   GET  /api/parties/<code>           all of it, for a member
 *   POST /api/parties/<code>/leave     leave it
 *   GET  /ws/parties/<code>            the socket everything else goes over
 *   GET  /invite/<code>                the page an invitation opens
 *   GET  /healthz, /api/time           is it there, and what time it thinks it is
 *
 * Every party is one Durable Object, found by its code: a single place for its
 * devices to meet, which keeps their messages in order without any locking. The
 * rules are in party.js; README.md has the protocol.
 */

import { invitePage } from "./invite.js";
import { activityFrame, LIMITS, newCode, Party, PartyError, readCode, readIdentity, readPartySize } from "./party.js";

/** How often each party is told again where it is, for whoever missed it. */
const HEARTBEAT_MS = 5_000;

/** The app sends something every few seconds; a socket this quiet has nobody at the other end. */
const SILENCE_MS = 90_000;

const MAX_BODY_BYTES = 16 * 1024;
const MAX_FRAME_LENGTH = 64 * 1024;

/** A browser can't set Authorization on a socket, so it offers its token as one of these. */
const SOCKET_PROTOCOL = "somimusic.v1";
const SOCKET_TOKEN = "somimusic.token.";

export default {
  async fetch(request, env) {
    try {
      return await route(request, env);
    } catch (error) {
      return refuse(error);
    }
  },
};

async function route(request, env) {
  const url = new URL(request.url);
  const path = url.pathname;
  const is = (method) => {
    if (request.method !== method) throw new PartyError(405, "method_not_allowed", `Use ${method} here.`);
  };

  if (path === "/") return json({ service: "somimusic-listen-together", serverMs: Date.now() });
  if (path === "/healthz") return json({ ok: true, serverMs: Date.now() });
  if (path === "/api/time") return json({ serverMs: Date.now() });
  if (path === "/.well-known/assetlinks.json") return json(appLinks(env));
  if (path === "/api/parties") {
    is("POST");
    return create(request, env);
  }

  const [, kind, typed, action] = path.match(/^\/(api\/parties|ws\/parties|invite)\/([^/]+)(?:\/([a-z]+))?$/) ?? [];
  if (!kind) throw new PartyError(404, "not_found", "There is nothing at this address.");
  const code = readCode(decodeURIComponent(typed));
  if (kind === "invite") {
    is("GET");
    const found = code && await ask(env, code, "/preview");
    return invitePage({ code: code ?? typed, party: found?.ok ? await found.json() : null, origin: url.origin });
  }
  if (!code) throw new PartyError(404, "no_such_party", "No party with that code.");
  if (kind === "ws/parties") return partyAt(env, code).fetch(request);
  is(action === "join" || action === "leave" ? "POST" : "GET");
  if (![undefined, "join", "leave", "preview"].includes(action)) {
    throw new PartyError(404, "not_found", "There is nothing at this address.");
  }
  return ask(env, code, `/${action ?? "snapshot"}`, {
    method: "POST",
    headers: { authorization: request.headers.get("authorization") ?? "" },
    body: action === "join" ? JSON.stringify(await readJson(request)) : undefined,
  });
}

const partyAt = (env, code) => env.PARTIES.get(env.PARTIES.idFromName(code));
const ask = (env, code, path, init) => partyAt(env, code).fetch(`https://party${path}`, init);

async function create(request, env) {
  const address = request.headers.get("cf-connecting-ip") ?? "unknown";
  if (env.CREATE_LIMITER && !(await env.CREATE_LIMITER.limit({ key: address })).success) {
    throw new PartyError(429, "create_rate_limited", "Too many parties in one minute. Please try again shortly.");
  }
  const body = await readJson(request);
  const party = {
    identity: readIdentity(body),
    maxMembers: readPartySize(body.maxMembers),
    autoplayEnabled: body.autoplayEnabled === true,
  };
  // A billion codes, so the first one is as good as always free.
  for (let attempt = 0; attempt < 5; attempt += 1) {
    const code = newCode();
    const response = await ask(env, code, "/create", { method: "POST", body: JSON.stringify({ code, ...party }) });
    if (response.status !== 409) return response;
  }
  throw new PartyError(503, "code_exhausted", "Could not allocate a party code.");
}

/** Lets Android open invitations in the app directly, once APP_CERTIFICATE says how it is signed. */
function appLinks(env) {
  const certificates = (env.APP_CERTIFICATE ?? "").split(",").map((text) => text.trim()).filter(Boolean);
  if (!certificates.length) return [];
  return [{
    relation: ["delegate_permission/common.handle_all_urls"],
    target: { namespace: "android_app", package_name: "com.mahmoud.somimusic", sha256_cert_fingerprints: certificates },
  }];
}

/** One party, awake while somebody is in it. */
export class PartyRoom {
  constructor(state) {
    this.state = state;
    this.party = null;
    state.blockConcurrencyWhile(async () => {
      const saved = await state.storage.get("party");
      if (!saved) return;
      this.party = new Party({ saved });
      // A deployment closes every socket without saying so to anybody.
      for (const member of this.party.members) {
        if (member.connected && !this.sockets(member.memberId).length) this.party.connected(member, false);
      }
    });
  }

  // ---- Requests --------------------------------------------------------------

  async fetch(request) {
    try {
      const { pathname } = new URL(request.url);
      if (pathname === "/create") return await this.create(await request.json());
      if (!this.party || this.party.isOver) throw new PartyError(404, "no_such_party", "No party with that code.");
      if (pathname.startsWith("/ws/")) return await this.connect(request);
      const token = bearer(request);
      switch (pathname) {
        case "/preview":
          return json(this.party.preview());
        case "/snapshot":
          this.party.authenticate(token);
          return json(this.party.snapshot());
        case "/join":
          return await this.admit(readIdentity(await request.json()), token, 200);
        case "/leave":
          return await this.leave(this.party.authenticate(token));
        default:
          throw new PartyError(404, "not_found", "There is nothing at this address.");
      }
    } catch (error) {
      return refuse(error);
    }
  }

  async create({ code, identity, maxMembers, autoplayEnabled }) {
    if (this.party && !this.party.isOver) return json({ error: "taken" }, 409);
    this.party = new Party({ code, maxMembers, autoplayEnabled });
    return this.admit(identity, "", 201);
  }

  async admit(identity, token, status) {
    const member = this.party.join(identity, token);
    await this.keep();
    return json({ code: this.party.code, token: member.token, you: Party.describe(member), party: this.party.snapshot() }, status);
  }

  async leave(member) {
    this.party.remove(member.memberId);
    this.showOut(member.memberId, { type: "bye", reason: "left" });
    this.tellAll(this.party.membersFrame());
    await this.keep();
    return json({ ok: true });
  }

  async connect(request) {
    if (request.headers.get("upgrade")?.toLowerCase() !== "websocket") {
      throw new PartyError(426, "websocket_only", "This address is a WebSocket.");
    }
    const offered = (request.headers.get("sec-websocket-protocol") ?? "").split(",").map((text) => text.trim());
    const token = bearer(request) || offered.find((text) => text.startsWith(SOCKET_TOKEN))?.slice(SOCKET_TOKEN.length);
    const member = this.party.authenticate(token);

    const [client, server] = Object.values(new WebSocketPair());
    // A device has one socket. An older one is what a phone left behind when it changed networks.
    const older = this.sockets(member.memberId);
    this.state.acceptWebSocket(server, [member.memberId]);
    older.forEach((socket) => close(socket, 4000, "replaced"));

    this.party.connected(member, true);
    await this.keep();
    server.send(JSON.stringify({ type: "welcome", you: Party.describe(member), party: this.party.snapshot(), serverMs: Date.now() }));
    this.tellAll(this.party.membersFrame());
    // Answered with the protocol alone: the token must not come back in a header.
    const headers = offered.includes(SOCKET_PROTOCOL) ? { "sec-websocket-protocol": SOCKET_PROTOCOL } : {};
    return new Response(null, { status: 101, webSocket: client, headers });
  }

  // ---- The socket ------------------------------------------------------------

  async webSocketMessage(socket, message) {
    const member = this.memberOf(socket);
    // Somebody who has left no longer speaks for the party, whatever was still on its way.
    if (!member) return close(socket, 4401, "not a member");
    if (typeof message !== "string" || message.length > MAX_FRAME_LENGTH) return close(socket, 1009, "too large");
    let frame;
    try {
      frame = JSON.parse(message);
    } catch {
      return close(socket, 1007, "not JSON");
    }
    const tell = (answer) => send(socket, answer);
    if (!this.party.mayAlsoSend(member, frame?.type === "control")) {
      return tell({ type: "error", error: "rate_limited", message: "Too many messages at once." });
    }
    member.lastSeenMs = Date.now();
    switch (frame?.type) {
      case "ping":
        return tell({ type: "pong", clientMs: frame.clientMs, serverMs: Date.now() });
      case "sync":
        return tell(this.party.stateFrame());
      case "syncQueue":
        return tell(this.party.queueFrame());
      case "control":
        return this.control(member, frame, tell);
      default:
        // "report" among others: it says the device is there, which has been noted.
        return undefined;
    }
  }

  async control(member, frame, tell) {
    const queueBefore = this.party.playback.queueSeq;
    let kicked;
    try {
      ({ kicked } = this.party.control(member, frame));
    } catch (error) {
      if (!(error instanceof PartyError)) throw error;
      return tell({ type: "error", error: error.code, message: error.message });
    }
    if (kicked) this.showOut(kicked, { type: "bye", reason: "kicked", message: "The host removed you from this party." });
    // The queue goes first, so nobody holds a position in a list they haven't been given.
    if (this.party.playback.queueSeq !== queueBefore) this.tellAll(this.party.queueFrame());
    this.tellAll(this.party.stateFrame());
    if (["kick", "setMaxMembers", "setHostOnlyControl"].includes(frame.action)) this.tellAll(this.party.membersFrame());
    this.tellAll(activityFrame(member, frame, Date.now()));
    return this.keep();
  }

  webSocketClose(socket, code) {
    close(socket, code === 1005 || code === 1006 ? 1000 : code, "");
    return this.dropped(socket);
  }

  webSocketError(socket) {
    return this.dropped(socket);
  }

  async dropped(socket) {
    const member = this.memberOf(socket);
    const others = member && this.sockets(member.memberId).some((each) => each !== socket);
    if (!member || others) return;
    this.party.connected(member, false);
    this.tellAll(this.party.membersFrame());
    await this.keep();
  }

  // ---- The clock -------------------------------------------------------------

  async alarm() {
    if (!this.party) return;
    const now = Date.now();
    for (const socket of this.sockets()) {
      const member = this.memberOf(socket);
      if (!member || now - member.lastSeenMs > SILENCE_MS) {
        close(socket, 1001, "silent");
        await this.dropped(socket);
      }
    }
    const changed = this.party.sweep();
    if (this.party.isOver) return this.end();
    this.tellAll(this.party.stateFrame());
    if (changed) this.tellAll(this.party.membersFrame());
    if (changed) await this.state.storage.put("party", this.party.save());
    await this.wakeLater();
  }

  async end() {
    this.tellAll({ type: "bye", reason: "ended" });
    this.sockets().forEach((socket) => close(socket, 1000, "ended"));
    this.party = null;
    await this.state.storage.deleteAll();
  }

  async keep() {
    await this.state.storage.put("party", this.party.save());
    await this.wakeLater();
  }

  /** With somebody listening, at the next heartbeat; with nobody, when there is something to tidy up. */
  async wakeLater() {
    const listening = this.sockets().length > 0;
    const next = Date.now() + (listening ? HEARTBEAT_MS : Math.min(LIMITS.disconnectGraceMs, LIMITS.emptyMs) + 1_000);
    const due = await this.state.storage.getAlarm();
    if (due === null || due > next) await this.state.storage.setAlarm(next);
  }

  // ---- Who is on the line ------------------------------------------------------

  /** The open sockets, of one member or of everybody. One that is closing may be listed for a while yet. */
  sockets(memberId) {
    return this.state.getWebSockets(memberId).filter((socket) => socket.readyState === WebSocket.READY_STATE_OPEN);
  }

  memberOf(socket) {
    const [memberId] = this.state.getTags(socket);
    return this.party?.member(memberId) ?? null;
  }

  tellAll(frame) {
    const text = JSON.stringify(frame);
    this.sockets().forEach((socket) => send(socket, text));
  }

  showOut(memberId, goodbye) {
    for (const socket of this.sockets(memberId)) {
      send(socket, goodbye);
      close(socket, 1000, goodbye.reason);
    }
  }
}

/** A socket that is already gone is about to be reported as closed; nothing else has to happen here. */
function send(socket, frame) {
  try {
    socket.send(typeof frame === "string" ? frame : JSON.stringify(frame));
  } catch {
    // See above.
  }
}

function close(socket, code, reason) {
  try {
    socket.close(code, reason);
  } catch {
    // See above.
  }
}

const bearer = (request) => (request.headers.get("authorization") ?? "").replace(/^Bearer\s+/i, "").trim();

async function readJson(request) {
  const tooLarge = () => new PartyError(413, "request_too_large", "Request body is too large.");
  if (Number(request.headers.get("content-length")) > MAX_BODY_BYTES) throw tooLarge();
  const text = await request.text();
  if (text.length > MAX_BODY_BYTES) throw tooLarge();
  try {
    const body = JSON.parse(text);
    if (body && typeof body === "object" && !Array.isArray(body)) return body;
  } catch {
    // Falls through to the same answer.
  }
  throw new PartyError(422, "invalid_json", "Request body must be one JSON object.");
}

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store", "x-content-type-options": "nosniff" },
  });
}

function refuse(error) {
  if (error instanceof PartyError) return json({ error: error.code, message: error.message }, error.status);
  console.error(error);
  return json({ error: "server_error", message: "Something went wrong here. Please try again." }, 500);
}
