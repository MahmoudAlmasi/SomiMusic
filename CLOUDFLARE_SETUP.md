# The access service

SomiMusic opens with a sign-in. The app asks a small Cloudflare Worker,
[`cloudflare-worker/worker.js`](cloudflare-worker/worker.js), whether an account
may use the app, until when, and on which device. This page covers deploying the
Worker and managing the accounts.

The app talks to `https://somimusic-auth.somitv.workers.dev` unless a build says
otherwise; see [Pointing the app elsewhere](#pointing-the-app-elsewhere).

## Deploy

You need a Cloudflare account and Node.js 20 or newer.

```sh
cd cloudflare-worker
npm test
npx wrangler@latest login
npx wrangler@latest deploy
```

`wrangler.toml` names no KV namespace id on purpose. Wrangler keeps the namespace
that the deployed Worker already uses, so the accounts stay, and creates one on a
first deployment. The first `deploy` over a Worker that was last edited in the
dashboard asks whether to overwrite it: that is expected, and secrets are kept.

On a first deployment, set the admin secret too. Use a long random value and keep
it in a password manager. It must never be committed or built into the app.

```sh
openssl rand -base64 32
npx wrangler@latest secret put ADMIN_SECRET
```

### Without Wrangler

`worker.js` is one file without dependencies, so it can also be pasted into the
Worker's editor in the Cloudflare dashboard. Under **Settings → Bindings** it
needs a KV namespace called `USERS_KV` and a secret called `ADMIN_SECRET`.

Two protections come only with Wrangler, because they need configuration that the
editor can't add: a limit on password guessing (`RATE_LIMITER`), and a lock that
settles two devices signing in to a new account at the same moment
(`DEVICE_LOCKS`). The Worker runs without either.

## Manage accounts

Open the Worker's address in a browser and enter the admin secret. The page
creates accounts, adds days, sets a new password, unlocks a device, and disables
or deletes an account. The secret stays in that tab and is forgotten when it
closes.

The same is available to scripts as `POST /admin`:

```sh
curl https://somimusic-auth.somitv.workers.dev/admin \
  -H "Authorization: Bearer $ADMIN_SECRET" \
  -d '{"action":"create","username":"listener01","password":"<password>","days":30}'
```

| Action | Also takes | Does |
| --- | --- | --- |
| `list` | | Every account, without its password hash |
| `create` | `password`, `days` or `expiresAt` | A new account |
| `extend` | `days` or `expiresAt` | `days` adds to the time that is left |
| `update` | any of `password`, `days`, `expiresAt`, `active`, `resetDevice` | Several changes at once |
| `disable`, `enable` | | Closes or reopens an account |
| `reset_device` | | Lets the next device that signs in have the account |
| `delete` | | Removes the account |

Everything but `list` takes a `username` of 3 to 48 letters, digits, dots, dashes
or underscores. Passwords have at least 8 characters and are stored as a salted
PBKDF2-SHA-256 hash. `expiresAt` is in milliseconds since 1970.

A change can take up to a minute to reach every Cloudflare location.

## How sign-in behaves

- **One device per account.** The first device to sign in is the one the account
  belongs to. After a new phone, unlock the account and sign in again.
- **The signing key is part of the device.** Android gives an app a different
  device id for every key its APK is signed with. An APK signed with another key
  counts as another device and needs one unlock.
- **Three days without internet.** A session that was verified within the last
  three days opens the app at once, and is checked again when there is a
  connection. After the phone restarts it needs one online check, because
  Android offers no clock across restarts that can't be set back.
- **Access ends quickly.** A running app asks again every four hours and when it
  comes back to the front. Once the service refuses an account the app closes
  and the music stops.
- **Trouble is not a refusal.** If the service can't be reached or fails, the
  three days above still apply.

## The `/verify` contract

`POST /verify` takes `{"username", "password", "deviceId"}`, where `deviceId` is
a SHA-256 in hex, and answers:

```json
{ "valid": true, "expiresAt": 1798761600000, "reason": "ok", "serverTime": 1790000000000 }
```

| Status | `reason` | Meaning for the app |
| --- | --- | --- |
| 200 | `ok` | Open, and remember this for three days |
| 200 | `invalid_credentials`, `expired`, `disabled`, `device_mismatch` | Sign out and say why |
| 400 | `invalid_request` | Not a request this app sends |
| 429 | `rate_limited` | Wait a minute; a recent session stays open |
| 5xx | | No answer; a recent session stays open |

## Pointing the app elsewhere

Put your Worker's address into `local.properties` in the root of the repository,
or into the environment of the build:

```properties
CLOUDFLARE_AUTH_URL=https://somimusic-auth.example.workers.dev
```

It is built into the APK, and it isn't a secret.

## If something goes wrong

- **`not_configured`**: the KV namespace isn't connected as `USERS_KV`.
- **`admin_secret_not_set`**: the secret `ADMIN_SECRET` is missing.
- **Error 1102 on sign-in**: the Worker ran out of CPU time. Checking a password
  takes about 20 to 45 ms, and Cloudflare states 10 ms per request for its Free
  plan. It has not cut this service off so far; Workers Paid removes the risk.
- **Anything else**: `npx wrangler@latest tail` shows the errors as they happen.

If the admin secret may have leaked, set a new one with `wrangler secret put`. The
old one stops working at once.
