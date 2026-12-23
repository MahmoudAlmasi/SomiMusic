/*
 * The server as a whole, in Cloudflare's own runtime: start it with
 * `npx wrangler dev --port 8787` and run this next to it. PARTY_SERVER points it
 * at a deployed one instead.
 */
import assert from "node:assert/strict";
import { after, test } from "node:test";
import { setTimeout as sleep } from "node:timers/promises";

const SERVER = process.env.PARTY_SERVER ?? "http://localhost:8787";
const open = new Set();
let calls = 0;
/** An address of its own for every call, or the tests run into the limit on new parties. Cloudflare itself allows no such header. */
const caller = () => (process.env.PARTY_SERVER ? {} : { "cf-connecting-ip": `test-${calls += 1}` });
after(() => open.forEach((device) => device.socket.close()));

async function call(path, { method = "GET", token, body } = {}) {
  const response = await fetch(SERVER + path, {
    method,
    headers: { ...caller(), ...(token && { authorization: `Bearer ${token}` }) },
    body: body && (typeof body === "string" ? body : JSON.stringify(body)),
  });
  const answer = { status: response.status, body: await response.json() };
  if (answer.body.error !== "create_rate_limited") return answer;
  // The deployed server knows the real address, and counts all of these as one.
  await sleep(10_000);
  return call(path, { method, token, body });
}

const who = (name) => ({ userId: `user-${name}`, deviceId: `device-${name}`, displayName: name });
const create = async (name = "host", extra = {}) => (await call("/api/parties", { method: "POST", body: { ...who(name), ...extra } })).body;
const join = async (code, name, token) => call(`/api/parties/${code}/join`, { method: "POST", token, body: who(name) });

/** A connected phone that remembers every frame it was sent. */
async function connect(code, token, protocols = ["somimusic.v1", `somimusic.token.${token}`]) {
  const socket = new WebSocket(`${SERVER.replace("http", "ws")}/ws/parties/${code}`, protocols);
  const device = { socket, frames: [] };
  open.add(device);
  socket.onmessage = ({ data }) => device.frames.push(JSON.parse(data));
  device.send = (frame) => socket.send(typeof frame === "string" ? frame : JSON.stringify(frame));
  device.control = (action, extra) => device.send({ type: "control", action, ...extra });
  /** The next frame of [type] that [fits], from the ones not looked at yet. */
  device.next = async (type, fits = () => true, wait = 8_000) => {
    for (const end = Date.now() + wait; Date.now() < end; await sleep(10)) {
      const at = device.frames.findIndex((frame) => frame.type === type && fits(frame));
      if (at >= 0) return device.frames.splice(0, at + 1).at(-1);
    }
    throw new Error(`No ${type} frame came. Got: ${device.frames.map((frame) => frame.type)}`);
  };
  device.gone = async () => {
    // Closing is enough: the server has said goodbye, and the line itself may stay up a little longer.
    for (const end = Date.now() + 5_000; Date.now() < end; await sleep(10)) if (socket.readyState >= WebSocket.CLOSING) return;
    throw new Error("The socket stayed open");
  };
  await new Promise((resolve, reject) => { socket.onopen = resolve; socket.onerror = () => reject(new Error("refused")); });
  return device;
}

test("it is there, and knows the time", async () => {
  assert.equal((await call("/healthz")).body.ok, true);
  assert.ok(Math.abs((await call("/api/time")).body.serverMs - Date.now()) < 5_000);
  assert.equal((await call("/nothing/here")).status, 404);
  assert.equal((await call("/api/parties")).status, 405);
  assert.deepEqual((await call("/.well-known/assetlinks.json")).body, []);
});

test("bad requests are refused, not crashed on", async () => {
  const post = (body) => call("/api/parties", { method: "POST", body });
  assert.equal((await post("not json")).body.error, "invalid_json");
  assert.equal((await post("[]")).body.error, "invalid_json");
  assert.equal((await post({ userId: "u" })).body.error, "validation_error");
  assert.equal((await post({ ...who("x"), pad: "x".repeat(20_000) })).status, 413);
  for (const path of ["/api/parties/ZZZZZZ/preview", "/api/parties/nope/preview", "/api/parties/ZZZZZZ"]) {
    assert.deepEqual([path, (await call(path)).body.error], [path, "no_such_party"]);
  }
});

test("two phones share a party from beginning to end", async () => {
  const { code, token, you, party } = await create("host", { maxMembers: 3, autoplayEnabled: true });
  assert.match(code, /^[0-9A-Z]{6}$/);
  assert.deepEqual([you.isHost, party.maxMembers, party.playback.autoplayEnabled], [true, 3, true]);
  const host = await connect(code, token);
  assert.equal(host.socket.protocol, "somimusic.v1", "the token must not be echoed");
  assert.equal((await host.next("welcome")).you.connected, true);

  const guest = (await join(code.toLowerCase(), "guest")).body;
  const phone = await connect(code, guest.token);
  assert.equal((await phone.next("welcome")).party.members.length, 2);
  await host.next("members", (frame) => frame.members.length === 2 && frame.members.every((member) => member.connected));

  const sent = Date.now();
  phone.send({ type: "ping", clientMs: sent });
  assert.equal((await phone.next("pong")).clientMs, sent);

  const songs = ["a", "b", "c"].map((videoId) => ({ videoId, title: videoId, artist: "x" }));
  host.control("setQueue", { queue: songs, queueIndex: 0 });
  assert.equal((await phone.next("queue")).queue.items.length, 3);
  host.control("setTrack", { track: songs[0] });
  const state = await phone.next("state", (frame) => frame.playback.track?.videoId === "a");
  assert.deepEqual([state.playback.isPlaying, state.playback.queueLength, state.playback.startedByName], [true, 3, "host"]);
  assert.equal((await phone.next("activity")).detail, 'Changed the song to "a"');

  phone.control("next");
  await host.next("state", (frame) => frame.playback.track?.videoId === "b");
  phone.control("seek");
  assert.equal((await phone.next("error")).error, "missing_position");
  host.control("setHostOnlyControl", { enabled: true });
  assert.equal((await phone.next("members", (frame) => frame.hostOnlyControl)).hostOnlyControl, true);
  phone.control("pause");
  assert.equal((await phone.next("error")).error, "host_only");

  const preview = (await call(`/api/parties/${code}/preview`)).body;
  assert.deepEqual([preview.hostName, preview.memberCount, preview.isFull], ["host", 2, false]);
  assert.equal((await call(`/api/parties/${code}`)).status, 401);
  assert.equal((await call(`/api/parties/${code}`, { token })).body.queue.items.length, 3);

  host.control("kick", { memberId: guest.you.memberId });
  assert.equal((await phone.next("bye")).reason, "kicked");
  await phone.gone();
  await host.next("members", (frame) => frame.members.length === 1);
  await assert.rejects(connect(code, guest.token), /refused/);

  assert.equal((await call(`/api/parties/${code}/leave`, { method: "POST", token })).body.ok, true);
  assert.equal((await host.next("bye")).reason, "left");
  await host.gone();
});

test("a phone that comes back takes its own place, and only with its token", async () => {
  const { code, token, you } = await create();
  const first = await connect(code, token);
  await first.next("welcome");
  const second = await connect(code, token);
  assert.equal((await second.next("welcome")).you.memberId, you.memberId);
  await first.gone();
  second.send({ type: "sync" });
  await second.next("state");
  const { members } = await call(`/api/parties/${code}`, { token }).then((answer) => answer.body);
  assert.deepEqual(members.map((member) => member.connected), [true], "the old socket closing must not count as leaving");

  assert.equal((await join(code, "host")).body.error, "rejoin_denied");
  assert.equal((await join(code, "host", token)).body.you.memberId, you.memberId);
});

test("everybody is told where the party is without asking", async () => {
  const { code, token } = await create();
  const phone = await connect(code, token);
  await phone.next("welcome");
  await phone.next("state");
  await phone.next("state");
  const other = (await join(code, "guest")).body;
  const guest = await connect(code, other.token);
  await guest.next("welcome");
  guest.socket.close();
  await phone.next("members", (frame) => frame.members.some((member) => !member.connected));
});

test("a frame that makes no sense ends the socket, and a flood is slowed down", async () => {
  const { code, token } = await create();
  const phone = await connect(code, token);
  await phone.next("welcome");
  phone.send({ type: "something new" });
  for (let i = 0; i < 60; i += 1) phone.send({ type: "sync" });
  assert.equal((await phone.next("error")).error, "rate_limited");
  phone.send("not json");
  await phone.gone();
});

test("an invitation opens the app and escapes what people call themselves", async () => {
  const { code } = await create('<img src=x onerror="alert(1)">');
  const page = await fetch(`${SERVER}/invite/${code}`);
  const html = await page.text();
  assert.equal(page.status, 200);
  assert.ok(html.includes(`intent://party/${code}?server=`) && html.includes(`somimusic://party/${code}?server=`));
  assert.ok(!html.includes("<img"));
  assert.match(page.headers.get("content-security-policy"), /default-src 'none'/);

  const over = await fetch(`${SERVER}/invite/%3Cscript%3E`);
  assert.equal(over.status, 404);
  assert.ok(!(await over.text()).includes("<script>"));
});
