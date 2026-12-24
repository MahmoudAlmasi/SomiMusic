import assert from "node:assert/strict";
import { test } from "node:test";
import { activityFrame, LIMITS, newCode, Party, readCode, readIdentity, readPartySize } from "./party.js";

const who = (name, extra = {}) => ({ userId: `user-${name}`, deviceId: `device-${name}`, displayName: name, avatarUrl: null, ...extra });
const track = (videoId, extra = {}) => ({ videoId, title: videoId.toUpperCase(), artist: "Somebody", ...extra });
const code = (word) => (error) => error.code === word;

/** A party with a clock of its own, and a host who plays [videoIds] from the first one. */
function start(...videoIds) {
  const clock = { time: 1_000_000 };
  const party = new Party({ code: "ABC123", now: () => clock.time });
  const host = party.join(who("host"));
  party.connected(host, true);
  if (videoIds.length) {
    party.control(host, { action: "setTrack", track: track(videoIds[0]) });
    party.control(host, { action: "setQueue", queue: videoIds.map((id) => track(id)), queueIndex: 0 });
  }
  return { clock, party, host, ids: () => party.queue.map((each) => each.videoId).join() };
}

test("a code can be read the way people type it", () => {
  assert.equal(readCode(" ab-c1 lo "), "ABC110");
  assert.equal(readCode("0oIl-9z"), "00119Z");
  for (const wrong of ["", "ABC", "ABC1234", "ABC12É", null]) assert.equal(readCode(wrong), null);
  for (let i = 0; i < 500; i += 1) {
    const fresh = newCode();
    assert.equal(readCode(fresh), fresh);
  }
});

test("a device has to say who it is", () => {
  assert.deepEqual(readIdentity({ userId: " u ", deviceId: "d", displayName: "Somi", avatarUrl: " " }), {
    userId: "u", deviceId: "d", displayName: "Somi", avatarUrl: null,
  });
  for (const body of [null, {}, { userId: "u", deviceId: "d" }, { userId: "u", deviceId: "d", displayName: "x".repeat(81) }]) {
    assert.throws(() => readIdentity(body), code("validation_error"));
  }
  assert.throws(() => readIdentity({ userId: "u", deviceId: "d", displayName: "n", avatarUrl: "javascript:alert(1)" }), code("validation_error"));
  assert.equal(readPartySize(undefined), LIMITS.members);
  for (const size of [1, 11, 2.5, "5"]) assert.throws(() => readPartySize(size), code("validation_error"));
});

test("the first one in is the host, and a full party stays full", () => {
  const { party, host } = start();
  assert.equal(host.isHost, true);
  for (let i = 1; i < LIMITS.members; i += 1) assert.equal(party.join(who(`guest ${i}`)).isHost, false);
  assert.throws(() => party.join(who("one too many")), code("party_full"));
});

test("coming back takes the token, and changes nothing without it", () => {
  const { party, host } = start();
  const before = structuredClone(party.members);
  for (const token of ["", "wrong", `${host.token}x`]) {
    assert.throws(() => party.join(who("impostor", { deviceId: host.deviceId }), token), code("rejoin_denied"));
  }
  assert.deepEqual(party.members, before);

  const back = party.join(who("host", { displayName: "Host again" }), host.token);
  assert.equal(back.memberId, before[0].memberId);
  assert.equal(back.token, before[0].token, "a retry after a lost answer must still work");
  assert.equal(back.displayName, "Host again");
  assert.equal(party.members.length, 1);

  const guest = party.join(who("guest"));
  assert.throws(() => party.join(who("host"), guest.token), code("rejoin_denied"));
  party.remove(guest.memberId);
  assert.throws(() => party.authenticate(guest.token), code("bad_token"));
  assert.throws(() => party.authenticate(""), code("bad_token"));
});

test("a host who leaves hands the party to whoever is there, longest first", () => {
  const { party, host } = start();
  const away = party.join(who("away"));
  const here = party.join(who("here"));
  party.connected(here, true);
  party.control(host, { action: "setHostOnlyControl", enabled: true });
  party.remove(host.memberId);
  assert.equal(here.isHost, true);
  assert.equal(away.isHost, false);
  assert.equal(party.hostOnlyControl, true, "the setting is the party's, not whoever's set it");
  party.control(here, { action: "pause" });
  assert.throws(() => party.control(away, { action: "pause" }), code("host_only"));
});

test("a dropped connection keeps its place for a while, and an empty party ends", () => {
  const { clock, party, host } = start();
  const guest = party.join(who("guest"));
  party.connected(guest, true);
  party.connected(guest, false);
  clock.time += LIMITS.disconnectGraceMs;
  assert.equal(party.sweep(), false);
  clock.time += 1;
  assert.equal(party.sweep(), true);
  assert.deepEqual(party.members, [host]);

  party.connected(host, false);
  clock.time += LIMITS.emptyMs;
  assert.equal(party.isOver, false);
  clock.time += 1;
  assert.equal(party.isOver, true);

  const long = start();
  long.clock.time += LIMITS.maxAgeMs + 1;
  assert.equal(long.party.isOver, true);
});

test("everybody is given one moment to be at", () => {
  const { clock, party, host } = start();
  party.control(host, { action: "setTrack", track: track("song", { durationMs: 200_000 }), positionMs: 5_000 });
  const { playback } = party;
  assert.equal(playback.anchorMs, clock.time + LIMITS.playLeadMs);
  assert.equal(party.positionAt(clock.time), 5_000, "it waits at the position until the anchor");
  assert.equal(party.positionAt(clock.time + LIMITS.playLeadMs + 1_500), 6_500);
  assert.equal(party.positionAt(clock.time + 1_000_000), 200_000, "a song ends");

  clock.time += LIMITS.playLeadMs + 10_000;
  party.control(host, { action: "pause" });
  assert.deepEqual([playback.isPlaying, playback.positionMs, playback.anchorMs], [false, 15_000, clock.time]);
  clock.time += 60_000;
  assert.equal(party.positionAt(clock.time), 15_000);
  party.control(host, { action: "seek", positionMs: 30_000 });
  assert.deepEqual([playback.isPlaying, playback.positionMs, playback.anchorMs], [false, 30_000, clock.time]);
  party.control(host, { action: "play" });
  assert.deepEqual([playback.isPlaying, playback.positionMs], [true, 30_000]);
  assert.throws(() => party.control(host, { action: "seek" }), code("missing_position"));
  party.control(host, { action: "seek", positionMs: -5 });
  assert.equal(playback.positionMs, 0);
});

test("who picked the song is remembered until the next one", () => {
  const { party, host } = start("a", "b");
  const guest = party.join(who("guest"));
  party.control(guest, { action: "next" });
  party.control(host, { action: "pause" });
  assert.deepEqual(
    [party.playback.track.videoId, party.playback.queueIndex, party.playback.startedByName, party.playback.updatedBy],
    ["b", 1, "guest", host.memberId],
  );
  assert.throws(() => party.control(guest, { action: "next" }), code("end_of_queue"));
  party.control(guest, { action: "previous" });
  assert.throws(() => party.control(guest, { action: "previous" }), code("start_of_queue"));
});

test("a queue holds twenty-five songs to come", () => {
  const { party, host, ids } = start("now");
  const batch = (from, count) => Array.from({ length: count }, (_, i) => track(`t${from + i}`));
  party.control(host, { action: "queueAdd", tracks: batch(0, 20) });
  party.control(host, { action: "queueAdd", tracks: batch(20, 10) });
  assert.equal(party.queue.length, 1 + LIMITS.upcoming);
  assert.throws(() => party.control(host, { action: "queueAdd", track: track("one more") }), code("queue_full"));
  assert.throws(() => start("now").party.control(host, { action: "queueAdd", tracks: [] }), code("no_tracks"));

  party.control(host, { action: "queueClear" });
  assert.equal(ids(), "now");
  assert.throws(() => party.control(host, { action: "queueClear" }), code("no_upcoming"));
  party.control(host, { action: "queueAdd", tracks: batch(0, 2) });
  party.control(host, { action: "queueAdd", track: track("next"), playNext: true });
  assert.equal(ids(), "now,next,t0,t1");
  party.control(host, { action: "setQueue", queue: batch(0, 60), queueIndex: 9 });
  assert.equal(party.queue.length, LIMITS.upcoming + 1, "the playing track isn't in that list");
});

test("suggestions that are already waiting are not queued twice", () => {
  const { party, host } = start("now");
  const batch = Array.from({ length: 10 }, (_, i) => track(`a${i}`, { fromAutoplay: true }));
  party.control(host, { action: "queueAdd", tracks: batch });
  const { queueSeq } = party.playback;
  party.control(host, { action: "queueAdd", tracks: batch });
  assert.equal(party.queue.length, 11);
  assert.equal(party.playback.queueSeq, queueSeq);
  party.control(host, { action: "queueAdd", tracks: [track("a0")] });
  assert.equal(party.queue.length, 12, "a person may want a song twice");
});

test("a song that is in the queue twice is the copy near the needle", () => {
  const { party, host, ids } = start("x");
  party.control(host, { action: "setQueue", queue: ["x", "a", "x", "b"].map((id) => track(id)), queueIndex: 2 });
  assert.equal(party.playback.queueIndex, 2);
  party.control(host, { action: "setTrack", track: track("b"), queueIndex: 0 });
  assert.equal(party.playback.queueIndex, 3, "an index that names another song is ignored");
  party.control(host, { action: "setTrack", track: track("x") });
  assert.equal(party.playback.queueIndex, 2);

  party.control(host, { action: "setTrack", track: track("a") });
  party.control(host, { action: "setQueue", queue: ["x", "a", "x", "b"].map((id) => track(id)), queueIndex: 1 });
  party.control(host, { action: "queueMove", fromIndex: 2, toIndex: 3, videoId: "x" });
  assert.equal(ids(), "x,a,b,x");
  party.control(host, { action: "queueRemove", videoId: "x" });
  assert.equal(ids(), "x,a,b");
  assert.equal(party.playback.queueIndex, 1);
  assert.throws(() => party.control(host, { action: "queueRemove", videoId: "x" }), code("not_found"));
  assert.throws(() => party.control(host, { action: "queueRemove" }), code("missing_track"));
});

test("only what is to come can be moved", () => {
  const { party, host, ids } = start("t0", "t1", "t2", "t3");
  const move = (fromIndex, toIndex, videoId) => party.control(host, { action: "queueMove", fromIndex, toIndex, videoId });
  for (const [from, to, id] of [[0, 2], [2, 0], [1, 10], [1, 2, "unknown"], [-1, 2]]) assert.throws(() => move(from, to, id), code("invalid_move"));
  assert.throws(() => move(1), code("missing_indices"));
  move(1, 3);
  assert.equal(ids(), "t0,t2,t3,t1");
  move(3, 1);
  assert.equal(ids(), "t0,t1,t2,t3");
  move(0, 3, "t2");
  assert.equal(ids(), "t0,t1,t3,t2", "the song counts, not an index that has gone stale");
  move(2, 2);
});

test("changing the queue is not a change of what plays", () => {
  const { party, host } = start("a", "b", "c");
  const { seq, queueSeq } = party.playback;
  party.control(host, { action: "queueMove", fromIndex: 1, toIndex: 2 });
  party.control(host, { action: "queueAdd", track: track("d") });
  party.control(host, { action: "queueRemove", videoId: "d" });
  party.control(host, { action: "queueClear" });
  party.control(host, { action: "setAutoplay", enabled: true });
  assert.deepEqual([party.playback.seq, party.playback.queueSeq, party.playback.autoplayEnabled], [seq, queueSeq + 4, true]);
});

test("a host can keep the music to themselves, change the size and show people out", () => {
  const { party, host } = start("a", "b");
  const guest = party.join(who("guest"));
  for (const frame of [{ action: "setHostOnlyControl", enabled: true }, { action: "setMaxMembers", maxMembers: 3 }, { action: "kick", memberId: host.memberId }]) {
    assert.throws(() => party.control(guest, frame), code("host_only"));
  }
  party.control(guest, { action: "next" });
  party.control(host, { action: "setHostOnlyControl", enabled: true });
  for (const action of ["play", "pause", "next", "queueClear", "setAutoplay"]) {
    assert.throws(() => party.control(guest, { action }), code("host_only"));
  }
  assert.equal(party.snapshot().hostOnlyControl, true);
  party.control(host, { action: "setHostOnlyControl", enabled: false });
  party.control(guest, { action: "pause" });

  party.control(host, { action: "setMaxMembers", maxMembers: 2 });
  assert.throws(() => party.join(who("third")), code("party_full"));
  assert.throws(() => party.control(host, { action: "setMaxMembers", maxMembers: 1 }), code("invalid_capacity"));
  party.control(host, { action: "setMaxMembers", maxMembers: 3 });
  party.join(who("third"));
  assert.throws(() => party.control(host, { action: "setMaxMembers", maxMembers: 2 }), code("party_too_small"));

  assert.throws(() => party.control(host, { action: "kick", memberId: host.memberId }), code("invalid_member"));
  assert.deepEqual(party.control(host, { action: "kick", memberId: guest.memberId }), { kicked: guest.memberId });
  assert.equal(party.member(guest.memberId), null);
  assert.throws(() => party.control(host, { action: "dance" }), code("unknown_action"));
});

test("what a device sends is counted", () => {
  const { clock, party, host } = start();
  let controls = 0;
  while (party.mayAlsoSend(host, true)) controls += 1;
  assert.equal(controls, LIMITS.controlsPerSecond);
  let others = 0;
  while (party.mayAlsoSend(host, false)) others += 1;
  assert.equal(controls + others, LIMITS.framesPerSecond);
  clock.time += 1_000;
  assert.equal(party.mayAlsoSend(host, true), true);
});

test("tokens and device ids stay here, and long texts are cut", () => {
  const { party, host } = start();
  party.control(host, { action: "setTrack", track: { videoId: "v", title: "t".repeat(400), artist: 7, thumbnailUrl: "", durationMs: -1, url: "secret" } });
  assert.deepEqual(party.playback.track, { videoId: "v", title: "t".repeat(300), artist: "", fromAutoplay: false });
  assert.throws(() => party.control(host, { action: "setTrack", track: { title: "no id" } }), code("invalid_track"));
  const told = JSON.stringify([party.snapshot(), party.membersFrame(), party.preview(), party.stateFrame(), party.queueFrame()]);
  assert.ok(!told.includes(host.token) && !told.includes(host.deviceId));
  assert.ok(!JSON.stringify(party.preview()).includes(host.memberId));
  assert.ok(!("items" in party.stateFrame().playback) && !("queue" in party.stateFrame().playback));
});

test("a party that slept is the same party", () => {
  const { clock, party, host } = start("a", "b");
  party.control(host, { action: "seek", positionMs: 9_000 });
  const awake = new Party({ saved: structuredClone(party.save()), now: () => clock.time });
  assert.deepEqual(awake.snapshot(), party.snapshot());
  assert.equal(awake.authenticate(host.token).memberId, host.memberId);
});

test("the activity list says what somebody did", () => {
  const { host } = start();
  const said = (frame) => activityFrame(host, frame, 5).detail;
  assert.equal(said({ action: "setTrack", track: track("a") }), 'Changed the song to "A"');
  assert.equal(said({ action: "queueAdd", tracks: [track("a"), track("b")] }), 'Added "A" and 1 more to the queue');
  assert.equal(said({ action: "queueAdd", track: track("a") }), 'Added "A" to the queue');
  assert.equal(said({ action: "queueAdd", tracks: [{ videoId: "x" }] }), "queueAdd");
  assert.deepEqual(activityFrame(host, { action: "pause" }, 5), { type: "activity", action: "pause", by: "host", detail: "Paused playback", atMs: 5 });
});
