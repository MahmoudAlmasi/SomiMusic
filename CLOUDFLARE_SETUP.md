# SomiMusic access service

The Android access gate verifies credentials over HTTPS against this Worker.
User records and password hashes are stored in Cloudflare KV (`USERS_KV`). A
Durable Object serializes first-device binding; KV alone is eventually
consistent and cannot safely enforce a one-device lock during concurrent
logins.

## Deploy the Worker

1. Install Node.js and Wrangler, then authenticate:

   ```sh
   npm install --global wrangler
   wrangler login
   ```

2. Create the KV namespace:

   ```sh
   cd cloudflare-worker
   wrangler kv namespace create USERS_KV
   ```

   Replace `REPLACE_WITH_USERS_KV_NAMESPACE_ID` in `wrangler.toml` with the
   namespace ID printed by Wrangler.

3. Set a long, random admin secret. Keep it in Cloudflare; never place it in
   this repository or the Android app:

   ```sh
   wrangler secret put ADMIN_SECRET
   ```

4. Deploy:

   ```sh
   wrangler deploy
   ```

   The deployed base URL is shown by Wrangler. This project is configured for
   `https://somimusic-auth.somitv.workers.dev`.

5. Add the URL to the ignored root `local.properties` file:

   ```properties
   CLOUDFLARE_AUTH_URL=https://somimusic-auth.somitv.workers.dev
   ```

   The Android and TV clients append `/verify`. Both build configurations read
   `CLOUDFLARE_AUTH_URL` from the root `local.properties`, with the configured
   endpoint as the default. GitHub Actions supplies the same value when it
   creates `local.properties`. The Wear OS app is a remote for
   the phone and relies on the phone's authenticated session rather than storing a
   separate access credential.

6. Add a Cloudflare rate-limiting rule for `POST /verify` before public use.
   The Worker rejects oversized requests and uses PBKDF2 password hashes, but
   subscription credentials still need online rate limiting.

## Create and manage users

`/admin` accepts only POST requests with `Authorization: Bearer <ADMIN_SECRET>`.
All expiry values are Unix epoch milliseconds. User passwords must be at least
12 characters; the Worker stores a salted PBKDF2-SHA-256 hash, never the
password.

Create a user:

```sh
curl -X POST "https://<worker-host>/admin" \
  -H "Authorization: Bearer $ADMIN_SECRET" \
  -H "Content-Type: application/json" \
  -d '{"action":"create","username":"listener01","password":"<strong-password>","expiresAt":1798761600000}'
```

Extend a subscription (set the new absolute expiry):

```sh
curl -X POST "https://<worker-host>/admin" \
  -H "Authorization: Bearer $ADMIN_SECRET" \
  -H "Content-Type: application/json" \
  -d '{"action":"extend","username":"listener01","expiresAt":1801439999000}'
```

Revoke access:

```sh
curl -X POST "https://<worker-host>/admin" \
  -H "Authorization: Bearer $ADMIN_SECRET" \
  -H "Content-Type: application/json" \
  -d '{"action":"revoke","username":"listener01"}'
```

If a listener replaces a device, explicitly clear its device binding before
allowing the replacement to sign in:

```sh
curl -X POST "https://<worker-host>/admin" \
  -H "Authorization: Bearer $ADMIN_SECRET" \
  -H "Content-Type: application/json" \
  -d '{"action":"reset_device","username":"listener01"}'
```

## Verification contract and offline behavior

`POST /verify` accepts `{"username":"...","password":"...","deviceId":"..."}`.
The response includes the requested fields plus `serverTime`, all in
milliseconds:

```json
{
  "valid": true,
  "expiresAt": 1798761600000,
  "reason": "ok",
  "serverTime": 1790000000000
}
```

The server checks subscription expiry and binds the first valid login to one
device. Subsequent requests from another device return `device_mismatch`.
Because that binding is per username, a subscription can be active on only one
phone or TV at a time; use `reset_device` before moving it to another device.
Revocation and expiration are checked on every online verification.

The Android client caches credentials in encrypted preferences and permits up
to three days without a successful online check. It measures that grace period
with Android's monotonic clock and the boot counter, not the wall clock; if the
device reboots while offline, a fresh online verification is required because
Android cannot provide a portable, tamper-proof elapsed-time value across
reboots. A successful response updates the trusted server timestamp. The
client blocks access immediately when a server response says the account is
expired, disabled, or bound to another device.

The admin API is intentionally not exposed in the app. Treat the admin secret
as a production credential and rotate it in Cloudflare if it is ever disclosed.
