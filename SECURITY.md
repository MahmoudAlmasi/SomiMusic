# Security policy

## Reporting a vulnerability

**Please don't open a public issue or pull request for a security problem.**

Report it privately on GitHub: open the repository's **Security** tab and choose
**Report a vulnerability**. Only the maintainer sees the report.

Please include:

- what the problem is, and what somebody could do with it
- the part it is in and its version
- the steps that show it, or a proof of concept
- anything you know about a fix

You will get an answer there, and credit in the release notes unless you would
rather stay anonymous. Please give the fix a chance to reach people before you
publish the details.

## Supported versions

Only the latest release gets security fixes. Please update before you report.

## What counts

- The apps in this repository: Android, Android TV, Wear OS, the web player and
  its browser extension
- The access service in `cloudflare-worker/`: accounts, device locks and the
  admin page
- The Listen Together server in `backend/`
- How SomiMusic keeps and sends account data: its own sign-in, Google, Spotify,
  Discord and network share credentials, AI keys, backups and party codes
- The workflows in `.github/` and the files on this repository's releases page

What doesn't:

- Services SomiMusic talks to, such as YouTube, Discord or Google, and the Listen
  Together server that is set by default, which belongs to
  [BitChord](https://github.com/kushagrasinghx/BitChord). Report those to them.
- Copies of SomiMusic that somebody else built or changed
- Attacks that need a rooted device or an unlocked phone in hand
- Outdated dependencies without a way to exploit them here
- Flooding a server with traffic

## Research in good faith

Nobody will take action against you for research that stays within this page,
leaves other people's accounts and data alone, and doesn't disturb a running
service.
