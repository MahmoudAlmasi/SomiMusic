/** The page behind an invitation: it opens the app, and says what this is if there is no app. */

const RELEASES = "https://github.com/MahmoudAlmasi/SomiMusic/releases/latest";

/** [party] is a party's preview, or null when there is none with this code (any more). */
export function invitePage({ code, party, origin }) {
  const nonce = crypto.randomUUID();
  const query = `server=${encodeURIComponent(origin)}`;
  const link = `somimusic://party/${encodeURIComponent(code)}?${query}`;
  // Android's own form of the same link, with somewhere to go when the app isn't installed.
  const intent = `intent://party/${encodeURIComponent(code)}?${query}#Intent;scheme=somimusic;` +
    `S.browser_fallback_url=${encodeURIComponent(RELEASES)};end`;
  const policy = [
    "default-src 'none'",
    `style-src 'nonce-${nonce}'`,
    `script-src 'nonce-${nonce}'`,
    "base-uri 'none'",
    "form-action 'none'",
    "frame-ancestors 'none'",
  ].join("; ");

  const title = party ? `${party.hostName || "Somebody"} invites you to listen together` : "This party is over";
  const body = party ? `
    <h1>${escape(title)}</h1>
    <p>${party.memberCount === 1 ? "One device is" : `${party.memberCount} devices are`} listening${
      party.isFull ? ", and the party is full right now." : "."} Everybody hears the same moment of the same song.</p>
    <p class="code" aria-label="Party code">${escape(code)}</p>
    <a class="open" id="open" href="${escape(link)}">Open in SomiMusic</a>
    <p class="small">No SomiMusic yet? <a href="${RELEASES}">Get it here</a>. In the app, the code above works too.</p>
    <script nonce="${nonce}">
      const open = document.getElementById("open");
      if (/Android/i.test(navigator.userAgent)) open.href = ${script(intent)};
      setTimeout(() => { location.href = open.href; }, 150);
    </script>` : `
    <h1>${title}</h1>
    <p>There is no party with the code <strong>${escape(code)}</strong> any more. Ask for a new invitation.</p>
    <a class="open" href="${RELEASES}">Get SomiMusic</a>`;

  return new Response(`<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${escape(title)} · SomiMusic</title>
<meta name="description" content="Listen to the same music at the same time in SomiMusic.">
<style nonce="${nonce}">
  :root { color-scheme: dark; }
  * { box-sizing: border-box; margin: 0; }
  body {
    min-height: 100vh; display: grid; place-items: center; padding: 24px;
    font: 17px/1.5 system-ui, sans-serif; color: #f6f1ea;
    background: radial-gradient(90vmax 70vmax at 80% -10%, #7a3b12 0, transparent 60%),
      radial-gradient(80vmax 70vmax at 0 110%, #1d2f4d 0, transparent 60%), #0b0b0d;
  }
  main { width: 100%; max-width: 420px; display: grid; gap: 20px; justify-items: center; text-align: center; }
  .brand { font-weight: 700; letter-spacing: .02em; color: #ff9d3c; }
  h1 { font-size: 28px; line-height: 1.2; text-wrap: balance; }
  p { color: #cfc7bc; }
  .code { font: 700 34px/1 ui-monospace, monospace; letter-spacing: .2em; margin-right: -.2em; color: #fff; padding: 12px 0; }
  .open {
    display: block; width: 100%; padding: 16px 24px; border-radius: 999px; background: #ff9d3c; color: #1c0f03;
    font-weight: 700; text-decoration: none;
  }
  .open:hover { background: #ffb163; }
  :focus-visible { outline: 3px solid #fff; outline-offset: 3px; }
  .small { font-size: 15px; }
  .small a { color: #ffb163; }
</style>
</head>
<body><main>
    <p class="brand">SomiMusic</p>${body}
</main></body>
</html>
`, {
    status: party ? 200 : 404,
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

const escape = (text) => String(text).replace(/[&<>"']/g, (character) => `&#${character.charCodeAt(0)};`);

/** A string as a script may hold it: no `</script>` can come out of it. */
const script = (text) => JSON.stringify(text).replace(/</g, "\\u003c");
