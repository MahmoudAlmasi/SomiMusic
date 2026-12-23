# The Listen Together server

Up to ten phones hear the same moment of the same song. This Cloudflare Worker is
where they meet: it keeps who is in a party, what is playing and since when, and
it serves the page that an invitation opens. It holds no music and no accounts.

The app talks to `https://somimusic-party.somitv.workers.dev`. A build can start
with another server (`LISTEN_TOGETHER_SERVER`, in `local.properties` or the
environment), and anybody can type one on the Listen Together screen.

| File | What is in it |
| --- | --- |
| `party.js` | The rules of a party. Plain JavaScript, no network |
| `worker.js` | The addresses, and the Durable Object that holds one party |
| `invite.js` | The page behind an invitation |

## Test and deploy

You need Node.js 22 or newer, and a Cloudflare account. The free plan is enough.

```sh
npm test                                      # the rules
npx wrangler@latest dev --port 8787           # the server, on your computer
npm run test:socket                           # … and its tests, in a second terminal
npx wrangler@latest deploy
PARTY_SERVER=https://somimusic-party.somitv.workers.dev npm run test:socket
```

A deployment closes every open socket. The apps come back within seconds, and the
parties are still there.

Once the app is signed with a release key, put that key's SHA-256 fingerprint in
`APP_CERTIFICATE` in `wrangler.toml`. Android then opens invitations in the app
straight away; without it they open in the browser first, and the page opens the
app.

## How the phones stay in time

The server never says "play now", because that arrives at a different moment on
every phone. It says where the song was at one instant of the server's own clock:

```
serverNow = phoneNow + offset
position  = positionMs + max(0, serverNow - anchorMs)     while playing
position  = positionMs                                    while paused
```

- A phone measures `offset` with `ping`: `serverMs - (sent + received) / 2`. The
  sample with the shortest round trip is the best one.
- `play` and `seek` put the anchor 350 ms ahead, so that every phone has time to
  buffer and starts at the same instant.
- Every five seconds each phone is told again where the party is. Whatever got
  lost on the way is put right then.
- Every change of the playback raises `playback.seq`. A phone ignores a state
  that is not newer than the last one it applied.

## Protocol

Bodies and frames are JSON with names in camelCase. An error is
`{"error": "<word for the app>", "message": "<sentence for a person>"}`.

| Address | Does |
| --- | --- |
| `POST /api/parties` | Starts a party. Body: `userId`, `deviceId`, `displayName`, and if wanted `avatarUrl`, `maxMembers` (2 to 10), `autoplayEnabled`. Answers `code`, `token`, `you`, `party` |
| `POST /api/parties/<code>/join` | Joins it with the same body. A device that is in it already sends its token too |
| `GET /api/parties/<code>/preview` | Who is there, before joining |
| `GET /api/parties/<code>` | Everything about it, for a member |
| `POST /api/parties/<code>/leave` | Leaves it |
| `GET /ws/parties/<code>` | The WebSocket |
| `GET /invite/<code>` | The invitation page |
| `GET /healthz`, `GET /api/time` | Whether the server is there, and its clock |

A member proves itself with `Authorization: Bearer <token>`. A browser can't set
that on a WebSocket and offers the subprotocols `somimusic.v1` and
`somimusic.token.<token>` instead; only the first one is echoed. Tokens never go
into an address, because addresses end up in logs.

Names are not checked: a device says who it is, and the others see that. What
can't be claimed is somebody else's place, because that takes their token.

**From the phone**

```jsonc
{"type": "ping", "clientMs": 1757630000000}
{"type": "sync"}                                  // tell me the state again
{"type": "syncQueue"}                             // my copy of the queue is old
{"type": "report", "positionMs": 42210}           // I am still here
{"type": "control", "action": "play", "positionMs": 42000}
```

| `action` | Also takes |
| --- | --- |
| `play`, `pause` | `positionMs` if wanted |
| `seek` | `positionMs` |
| `setTrack` | `track`, and if wanted `positionMs`, `isPlaying`, `queueIndex` |
| `setQueue` | `queue`, `queueIndex` |
| `queueAdd` | `track` or `tracks`, and if wanted `playNext` |
| `queueRemove` | `videoId` or `index` |
| `queueMove` | `fromIndex`, `toIndex`, and `videoId` to be safe from a change in between |
| `queueClear`, `next`, `previous` | |
| `setAutoplay` | `enabled` |
| `setHostOnlyControl` | `enabled`; host only, and from then on so is all of the above |
| `setMaxMembers`, `kick` | `maxMembers`, `memberId`; host only |

A track is `videoId`, `title`, `artist`, `thumbnailUrl`, `durationMs` and
`fromAutoplay`. Where each phone gets the audio from is its own business.

**To the phone**

```jsonc
{"type": "welcome", "you": {…}, "party": {…}, "serverMs": …}
{"type": "pong", "clientMs": …, "serverMs": …}
{"type": "state", "playback": {…}, "serverMs": …}      // every five seconds, and on a change
{"type": "queue", "queue": {"seq": 3, "index": 1, "items": […]}, "serverMs": …}
{"type": "members", "members": […], "maxMembers": 5, "hostOnlyControl": false, "serverMs": …}
{"type": "activity", "action": "next", "by": "Sara", "detail": "…", "atMs": …}
{"type": "error", "error": "rate_limited", "message": "…"}
{"type": "bye", "reason": "left"}                      // or kicked, or ended
```

`state` carries `queueSeq` but not the queue, which is large and seldom changes.
The queue is sent before the state that points into it, and a phone that sees a
`queueSeq` it doesn't have asks with `syncQueue`.

## Limits

| | |
| --- | --- |
| Phones in a party | 5, or what the host sets between 2 and 10 |
| Songs waiting in the queue | 25 |
| A lost connection keeps its place | 45 seconds |
| A party with nobody connected ends | after 2 minutes |
| Any party ends | after 12 hours |
| New parties from one address | 6 a minute |
| Messages from one phone | 30 a second, 25 of them controls |
