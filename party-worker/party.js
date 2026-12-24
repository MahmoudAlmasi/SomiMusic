/*
 * The rules of a Listen Together party: who is in it, what is playing, and who
 * may change that. No sockets, no storage and no Cloudflare in here, so all of
 * it runs under plain Node; see party.test.js. worker.js puts it on the network.
 */

export const LIMITS = {
  members: 5,
  /** Upcoming tracks, besides the one that is playing. */
  upcoming: 25,
  /**
   * How far ahead play and seek are anchored. Every device then aims at one
   * common instant and has time to buffer, instead of starting whenever its own
   * packet arrived.
   */
  playLeadMs: 350,
  /** A device that drops off keeps its place this long: a tunnel, a dead spot. */
  disconnectGraceMs: 45_000,
  /** How long a party with nobody connected is kept. */
  emptyMs: 120_000,
  maxAgeMs: 12 * 60 * 60 * 1000,
  controlsPerSecond: 25,
  framesPerSecond: 30,
};

/** Without I, L and O, which are too easily read as 1 and 0. */
const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTUVWXYZ";
const CODE_LENGTH = 6;

/** What `hostOnlyControl` reserves for the host. The rest is the host's anyway. */
const CONTROLS = new Set([
  "play", "pause", "seek", "setTrack", "setQueue", "queueAdd", "queueRemove",
  "queueClear", "queueMove", "next", "previous", "setAutoplay",
]);

/** Refused, with the HTTP status and the word the app looks at. */
export class PartyError extends Error {
  constructor(status, code, message) {
    super(message);
    this.status = status;
    this.code = code;
  }
}

export function newCode() {
  let code = "";
  // Bytes that would favour the first letters of the alphabet are drawn again.
  const usable = 256 - (256 % ALPHABET.length);
  while (code.length < CODE_LENGTH) {
    for (const byte of crypto.getRandomValues(new Uint8Array(CODE_LENGTH * 2))) {
      if (byte < usable && code.length < CODE_LENGTH) code += ALPHABET[byte % ALPHABET.length];
    }
  }
  return code;
}

/** A code as somebody typed it: any case, spaces, and the look-alikes. Null if it can't be one. */
export function readCode(text) {
  const code = String(text ?? "")
    .toUpperCase()
    .replace(/[^A-Z0-9]/g, "")
    .replace(/[IL]/g, "1")
    .replace(/O/g, "0");
  return code.length === CODE_LENGTH && [...code].every((letter) => ALPHABET.includes(letter)) ? code : null;
}

/** Who a device says it is. Nothing here can check that; the token it gets can't be guessed. */
export function readIdentity(body) {
  const text = (name, max) => {
    const value = typeof body?.[name] === "string" ? body[name].trim() : "";
    if (!value || value.length > max) throw invalid(`${name} must be between 1 and ${max} characters`);
    return value;
  };
  const identity = {
    userId: text("userId", 128),
    deviceId: text("deviceId", 128),
    displayName: text("displayName", 80),
    avatarUrl: null,
  };
  const avatarUrl = typeof body.avatarUrl === "string" ? body.avatarUrl.trim() : "";
  if (avatarUrl) {
    if (avatarUrl.length > 1000 || !/^https?:\/\//.test(avatarUrl)) throw invalid("avatarUrl must be an http(s) URL");
    identity.avatarUrl = avatarUrl;
  }
  return identity;
}

export function readPartySize(value) {
  if (value === undefined || value === null) return LIMITS.members;
  if (!Number.isInteger(value) || value < 2 || value > 10) throw invalid("maxMembers must be between 2 and 10");
  return value;
}

const invalid = (message) => new PartyError(422, "validation_error", message);

/** A track as the party knows it: enough to find it and to show it, and nothing about where from. */
function readTrack(raw) {
  if (!raw || typeof raw !== "object" || typeof raw.videoId !== "string" || !raw.videoId) return null;
  const text = (value, max) => (typeof value === "string" ? value.slice(0, max) : "");
  const track = {
    videoId: raw.videoId.slice(0, 128),
    title: text(raw.title, 300),
    artist: text(raw.artist, 300),
    fromAutoplay: raw.fromAutoplay === true,
  };
  if (text(raw.thumbnailUrl, 1000)) track.thumbnailUrl = text(raw.thumbnailUrl, 1000);
  if (Number.isFinite(raw.durationMs) && raw.durationMs > 0) track.durationMs = Math.trunc(raw.durationMs);
  return track;
}

const readTracks = (raw) => (Array.isArray(raw) ? raw.map(readTrack).filter(Boolean) : []);
const wholeNumber = (value) => (Number.isFinite(value) ? Math.trunc(value) : null);

function randomHex(bytes) {
  return Array.from(crypto.getRandomValues(new Uint8Array(bytes)), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

/** Takes as long for a near miss as for a wild guess. */
function sameText(left, right) {
  if (left.length !== right.length) return false;
  let difference = 0;
  for (let at = 0; at < left.length; at += 1) difference |= left.charCodeAt(at) ^ right.charCodeAt(at);
  return difference === 0;
}

/**
 * One party.
 *
 * What it holds of the music is not "play now" but a position and the instant on
 * the server's clock at which that position was true. A device that knows its
 * own offset from that clock can work out where it should be at any time, and a
 * frame that arrives late carries an anchor that is that much older.
 */
export class Party {
  /** [saved] is what [save] returned, for a party that was put to sleep. */
  constructor({ code, maxMembers = LIMITS.members, autoplayEnabled = false, now = Date.now, saved = null }) {
    this.now = now;
    const time = now();
    Object.assign(this, saved ?? {
      code,
      maxMembers,
      hostOnlyControl: false,
      createdAtMs: time,
      emptySinceMs: time,
      members: [],
      queue: [],
      playback: {
        seq: 0,
        queueSeq: 0,
        track: null,
        queueIndex: -1,
        isPlaying: false,
        positionMs: 0,
        anchorMs: time,
        updatedBy: null,
        startedBy: null,
        startedByName: null,
        autoplayEnabled,
        updatedAtMs: time,
      },
    });
    /** How much each member may still send; not worth remembering across a sleep. */
    this.budgets = new Map();
  }

  save() {
    const { code, maxMembers, hostOnlyControl, createdAtMs, emptySinceMs, members, queue, playback } = this;
    return { code, maxMembers, hostOnlyControl, createdAtMs, emptySinceMs, members, queue, playback };
  }

  // ---- Who is in it ----------------------------------------------------------

  /**
   * Lets a device in, or back in.
   *
   * A device id is no secret, so coming back takes the token the device was
   * given the first time. It stays the same one: a retry after a lost answer
   * would otherwise shut the device out.
   */
  join(identity, token = "") {
    const known = this.members.find((member) => member.deviceId === identity.deviceId);
    if (known) {
      if (!sameText(known.token, token)) {
        throw new PartyError(401, "rejoin_denied", "This device is already in that party. Rejoin from the app it was joined from.");
      }
      Object.assign(known, identity, { lastSeenMs: this.now() });
      return known;
    }
    if (this.members.length >= this.maxMembers) {
      throw new PartyError(409, "party_full", `This party is full (${this.maxMembers} devices).`);
    }
    const member = {
      ...identity,
      memberId: randomHex(8),
      token: randomHex(24),
      isHost: this.members.length === 0,
      connected: false,
      joinedAtMs: this.now(),
      lastSeenMs: this.now(),
    };
    this.members.push(member);
    return member;
  }

  authenticate(token) {
    const member = token && this.members.find((each) => sameText(each.token, token));
    if (!member) throw new PartyError(401, "bad_token", "This device is not a member of that party.");
    return member;
  }

  member(memberId) {
    return this.members.find((member) => member.memberId === memberId) ?? null;
  }

  connected(member, isConnected) {
    member.connected = isConnected;
    member.lastSeenMs = this.now();
    this.#noteEmptiness();
  }

  /** Takes a member out. The one who has been there longest becomes the host if the host goes. */
  remove(memberId) {
    const member = this.member(memberId);
    if (!member) return null;
    this.members = this.members.filter((each) => each !== member);
    this.budgets.delete(memberId);
    if (member.isHost) {
      const next = this.members.find((each) => each.connected) ?? this.members[0];
      if (next) next.isHost = true;
    }
    this.#noteEmptiness();
    return member;
  }

  /** Removes everybody who has been gone for too long, and says whether anybody was. */
  sweep() {
    const time = this.now();
    const gone = this.members.filter((member) => !member.connected && time - member.lastSeenMs > LIMITS.disconnectGraceMs);
    gone.forEach((member) => this.remove(member.memberId));
    return gone.length > 0;
  }

  get isOver() {
    const time = this.now();
    if (time - this.createdAtMs > LIMITS.maxAgeMs) return true;
    return this.emptySinceMs !== null && time - this.emptySinceMs > LIMITS.emptyMs;
  }

  #noteEmptiness() {
    if (this.members.some((member) => member.connected)) this.emptySinceMs = null;
    else this.emptySinceMs ??= this.now();
  }

  /** Counts one frame, and one control if it is one, against what a member may send in a second. */
  mayAlsoSend(member, isControl) {
    const time = this.now();
    const budget = this.budgets.get(member.memberId) ?? {
      frames: LIMITS.framesPerSecond, controls: LIMITS.controlsPerSecond, at: time,
    };
    const seconds = Math.max(0, time - budget.at) / 1000;
    budget.at = time;
    budget.frames = Math.min(LIMITS.framesPerSecond, budget.frames + seconds * LIMITS.framesPerSecond);
    budget.controls = Math.min(LIMITS.controlsPerSecond, budget.controls + seconds * LIMITS.controlsPerSecond);
    this.budgets.set(member.memberId, budget);
    if (budget.frames < 1 || (isControl && budget.controls < 1)) return false;
    budget.frames -= 1;
    if (isControl) budget.controls -= 1;
    return true;
  }

  // ---- What is playing -------------------------------------------------------

  positionAt(time) {
    const { isPlaying, positionMs, anchorMs, track } = this.playback;
    if (!isPlaying) return positionMs;
    // Before the anchor the playhead waits, rather than running backwards.
    const position = positionMs + Math.max(0, time - anchorMs);
    return track?.durationMs ? Math.min(position, track.durationMs) : position;
  }

  /**
   * Does what [member] asked for, or throws. Returns what else has to happen: a
   * member to show out, if it was that.
   */
  control(member, frame) {
    if (CONTROLS.has(frame.action) && this.hostOnlyControl && !member.isHost) {
      throw new PartyError(403, "host_only", "Only the host can control the music in this party.");
    }
    const position = wholeNumber(frame.positionMs);
    switch (frame.action) {
      case "play":
        return this.#move(member, { positionMs: position ?? this.positionAt(this.now()), isPlaying: true });
      case "pause":
        return this.#move(member, { positionMs: position ?? this.positionAt(this.now()), isPlaying: false });
      case "seek":
        if (position === null) throw new PartyError(422, "missing_position", "seek requires positionMs");
        return this.#move(member, { positionMs: position });
      case "setTrack": {
        const track = readTrack(frame.track);
        if (!track) throw new PartyError(422, "invalid_track", "Track must include videoId");
        return this.#start(member, track, wholeNumber(frame.queueIndex), {
          positionMs: position ?? 0,
          isPlaying: frame.isPlaying !== false,
        });
      }
      case "next":
      case "previous": {
        const index = this.playback.queueIndex + (frame.action === "next" ? 1 : -1);
        const track = this.queue[index];
        if (!track) {
          throw frame.action === "next"
            ? new PartyError(409, "end_of_queue", "Already at the end of the queue.")
            : new PartyError(409, "start_of_queue", "Already at the beginning of the queue.");
        }
        return this.#start(member, track, index, { positionMs: 0, isPlaying: true });
      }
      case "setQueue":
        return this.#replaceQueue(member, readTracks(frame.queue), wholeNumber(frame.queueIndex) ?? -1);
      case "queueAdd":
        return this.#add(member, frame.track ? readTracks([frame.track]) : readTracks(frame.tracks), frame.playNext === true);
      case "queueRemove":
        return this.#removeUpcoming(member, frame.videoId || this.queue[wholeNumber(frame.index)]?.videoId);
      case "queueClear":
        if (this.queue.length <= this.playback.queueIndex + 1) {
          throw new PartyError(409, "no_upcoming", "No upcoming tracks to clear");
        }
        return this.#changeQueue(member, this.queue.slice(0, this.playback.queueIndex + 1));
      case "queueMove":
        return this.#moveUpcoming(member, wholeNumber(frame.fromIndex), wholeNumber(frame.toIndex), frame.videoId);
      case "setAutoplay":
        if (typeof frame.enabled !== "boolean") {
          throw new PartyError(422, "invalid_autoplay", "AutoPlay must be enabled or disabled.");
        }
        Object.assign(this.playback, { autoplayEnabled: frame.enabled, updatedBy: member.memberId, updatedAtMs: this.now() });
        return {};
      case "setMaxMembers":
        this.#hostOnly(member, "Only the host can change the party size.");
        if (!Number.isInteger(frame.maxMembers) || frame.maxMembers < 2 || frame.maxMembers > 10) {
          throw new PartyError(422, "invalid_capacity", "Party size must be between 2 and 10.");
        }
        if (frame.maxMembers < this.members.length) {
          throw new PartyError(409, "party_too_small", "Party size cannot be smaller than the current member count.");
        }
        this.maxMembers = frame.maxMembers;
        return {};
      case "setHostOnlyControl":
        this.#hostOnly(member, "Only the host can change who controls the music.");
        if (typeof frame.enabled !== "boolean") {
          throw new PartyError(422, "invalid_control_policy", "Host-only control must be enabled or disabled.");
        }
        this.hostOnlyControl = frame.enabled;
        return {};
      case "kick":
        this.#hostOnly(member, "Only the host can remove listeners.");
        if (!frame.memberId || frame.memberId === member.memberId) {
          throw new PartyError(422, "invalid_member", "Choose another listener to remove.");
        }
        if (!this.remove(frame.memberId)) {
          throw new PartyError(404, "not_found", "That listener is no longer in this party.");
        }
        return { kicked: frame.memberId };
      default:
        throw new PartyError(422, "unknown_action", `Unknown control action '${String(frame.action).slice(0, 40)}'`);
    }
  }

  #hostOnly(member, message) {
    if (!member.isHost) throw new PartyError(403, "host_only", message);
  }

  #move(member, { positionMs, isPlaying = this.playback.isPlaying }) {
    const time = this.now();
    Object.assign(this.playback, {
      positionMs: Math.max(0, positionMs),
      isPlaying,
      anchorMs: isPlaying ? time + LIMITS.playLeadMs : time,
      seq: this.playback.seq + 1,
      updatedBy: member.memberId,
      updatedAtMs: time,
    });
    return {};
  }

  #start(member, track, index, { positionMs, isPlaying }) {
    this.playback.track = track;
    // The sender's own index wins when it names this track; it may be in the queue twice.
    this.playback.queueIndex = this.queue[index]?.videoId === track.videoId
      ? index
      : this.#nearest(this.queue, track.videoId, this.playback.queueIndex);
    this.playback.startedBy = member.memberId;
    this.playback.startedByName = member.displayName;
    return this.#move(member, { positionMs, isPlaying });
  }

  #changeQueue(member, queue) {
    this.queue = queue;
    this.playback.queueSeq += 1;
    this.playback.updatedBy = member.memberId;
    this.playback.updatedAtMs = this.now();
    return {};
  }

  #replaceQueue(member, queue, index) {
    const playing = this.playback.track?.videoId;
    if (playing && queue[index]?.videoId !== playing) index = this.#nearest(queue, playing, index);
    const known = index >= 0 && index < queue.length;
    this.playback.queueIndex = known ? index : -1;
    return this.#changeQueue(member, queue.slice(0, (known ? index : 0) + 1 + LIMITS.upcoming));
  }

  #add(member, tracks, playNext) {
    const after = this.playback.queueIndex + 1;
    const room = LIMITS.upcoming - (this.queue.length - after);
    if (room <= 0) throw new PartyError(409, "queue_full", `Queue is full (maximum ${LIMITS.upcoming} upcoming songs).`);
    if (!tracks.length) throw new PartyError(422, "no_tracks", "Could not add track to queue.");
    // Two devices can both believe for a moment that they supply AutoPlay, and
    // one can retry before its first batch has come back. A song that somebody
    // queued by hand is never dropped: queueing it twice is allowed.
    const waiting = new Set(this.queue.slice(after).map((track) => track.videoId));
    const fresh = tracks.filter((track) => {
      if (!track.fromAutoplay) return true;
      if (waiting.has(track.videoId)) return false;
      waiting.add(track.videoId);
      return true;
    }).slice(0, room);
    if (!fresh.length) return {};
    const at = playNext && this.playback.queueIndex >= 0 ? after : this.queue.length;
    return this.#changeQueue(member, this.queue.toSpliced(at, 0, ...fresh));
  }

  /** The queue keeps what has been played, and that copy is never the one meant. */
  #upcoming(videoId) {
    return this.queue.findIndex((track, index) => index > this.playback.queueIndex && track.videoId === videoId);
  }

  #removeUpcoming(member, videoId) {
    if (!videoId) throw new PartyError(422, "missing_track", "queueRemove requires videoId or index");
    const index = this.#upcoming(videoId);
    if (index < 0) throw new PartyError(404, "not_found", "Track is not in the upcoming queue");
    return this.#changeQueue(member, this.queue.toSpliced(index, 1));
  }

  #moveUpcoming(member, from, to, videoId) {
    if (from === null || to === null) throw new PartyError(422, "missing_indices", "queueMove requires fromIndex and toIndex");
    // The indices may be a moment old; the track they were meant for is not.
    if (videoId && !(from > this.playback.queueIndex && this.queue[from]?.videoId === videoId)) from = this.#upcoming(videoId);
    const isUpcoming = (index) => index > this.playback.queueIndex && index < this.queue.length;
    if (!isUpcoming(from) || !isUpcoming(to)) throw new PartyError(422, "invalid_move", "Invalid queue move indices");
    if (from === to) return {};
    const queue = this.queue.toSpliced(from, 1);
    return this.#changeQueue(member, queue.toSpliced(to, 0, this.queue[from]));
  }

  /** The copy of a track closest to [around]: the next one first, then the one before, then the nearest. */
  #nearest(queue, videoId, around) {
    if (queue[around + 1]?.videoId === videoId) return around + 1;
    if (queue[around - 1]?.videoId === videoId) return around - 1;
    let best = -1;
    let bestDistance = Infinity;
    queue.forEach((track, index) => {
      if (track.videoId !== videoId) return;
      const distance = index >= around ? index - around : (around - index) * 2 + 1;
      if (distance < bestDistance) [best, bestDistance] = [index, distance];
    });
    return best;
  }

  // ---- What the devices are told ----------------------------------------------

  static describe({ memberId, userId, displayName, avatarUrl, isHost, connected, joinedAtMs, lastSeenMs }) {
    return { memberId, userId, displayName, avatarUrl, isHost, connected, joinedAtMs, lastSeenMs };
  }

  /** Sent to everybody every few seconds, so the queue itself stays out of it. */
  stateFrame() {
    const time = this.now();
    return {
      type: "state",
      playback: { ...this.playback, queueLength: this.queue.length, effectivePositionMs: this.positionAt(time) },
      serverMs: time,
    };
  }

  queueFrame() {
    return {
      type: "queue",
      queue: { seq: this.playback.queueSeq, index: this.playback.queueIndex, items: this.queue },
      serverMs: this.now(),
    };
  }

  membersFrame() {
    return {
      type: "members",
      members: this.members.map(Party.describe),
      maxMembers: this.maxMembers,
      hostOnlyControl: this.hostOnlyControl,
      serverMs: this.now(),
    };
  }

  snapshot() {
    return {
      code: this.code,
      createdAtMs: this.createdAtMs,
      maxMembers: this.maxMembers,
      hostOnlyControl: this.hostOnlyControl,
      members: this.members.map(Party.describe),
      playback: this.stateFrame().playback,
      queue: this.queueFrame().queue,
      serverMs: this.now(),
    };
  }

  /** Who is there, for somebody who holds the code and hasn't joined. Nothing they could act on. */
  preview() {
    return {
      code: this.code,
      hostName: this.members.find((member) => member.isHost)?.displayName ?? "",
      memberCount: this.members.length,
      maxMembers: this.maxMembers,
      isFull: this.members.length >= this.maxMembers,
      members: this.members.map(({ displayName, avatarUrl, isHost }) => ({ displayName, avatarUrl, isHost })),
    };
  }
}

/** The line in the party's activity list. */
export function activityFrame(member, frame, now) {
  const titleOf = (track) => (typeof track?.title === "string" ? track.title.slice(0, 300) : "");
  const describe = {
    play: () => "Started playback",
    pause: () => "Paused playback",
    seek: () => "Changed the playback position",
    next: () => "Skipped to the next song",
    previous: () => "Went back to the previous song",
    setTrack: () => titleOf(frame.track) && `Changed the song to "${titleOf(frame.track)}"`,
    setQueue: () => Array.isArray(frame.queue) && `Replaced the queue with ${frame.queue.length} tracks`,
    queueAdd: () => {
      const tracks = frame.track ? [frame.track] : frame.tracks ?? [];
      const title = titleOf(tracks[0]);
      if (!title) return "";
      return tracks.length === 1 ? `Added "${title}" to the queue` : `Added "${title}" and ${tracks.length - 1} more to the queue`;
    },
    queueRemove: () => "Removed a track from the queue",
    queueClear: () => "Cleared upcoming tracks",
    queueMove: () => "Reordered the upcoming queue",
    kick: () => "Removed a listener from the party",
    setMaxMembers: () => "Changed the party size",
    setAutoplay: () => "Changed AutoPlay",
    setHostOnlyControl: () => (frame.enabled ? "Only the host controls the music now" : "Everybody controls the music now"),
  }[frame.action];
  return { type: "activity", action: frame.action, by: member.displayName, detail: describe?.() || frame.action, atMs: now };
}
