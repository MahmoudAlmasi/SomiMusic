<div align="center">

<img src="Banner.png" alt="SomiMusic: an AI DJ, a player with word-by-word lyrics and a 10-band equalizer on three phones" width="100%" />

# SomiMusic

A YouTube Music client for Android with an AI DJ that learns on your phone,
beat-matched mixes and word-by-word lyrics.

[![Android build](https://img.shields.io/github/actions/workflow/status/MahmoudAlmasi/SomiMusic/build-somimusic.yml?branch=main&label=build)](https://github.com/MahmoudAlmasi/SomiMusic/actions/workflows/build-somimusic.yml)
[![Latest release](https://img.shields.io/github/v/release/MahmoudAlmasi/SomiMusic?label=release)](https://github.com/MahmoudAlmasi/SomiMusic/releases/latest)
[![License: GPL-3.0](https://img.shields.io/github/license/MahmoudAlmasi/SomiMusic)](LICENSE)

[Install](#install) · [Features](#features) · [Build](#build) · [Release](#releasing) · [Credits](#credits)

</div>

> [!IMPORTANT]
> SomiMusic is not affiliated with, endorsed by or connected to YouTube, Google
> or any other service named here. Use it at your own discretion.

## Install

You need a 64-bit ARM phone with Android 8.0 or newer, and a SomiMusic account.
Accounts are handed out personally: the app opens with a sign-in and there is no
public registration.

1. Download the APK from the
   [latest release](https://github.com/MahmoudAlmasi/SomiMusic/releases/latest).
2. Open it and allow your browser or file manager to install apps.
3. Sign in with the username and password you were given.

The app looks for new releases by itself and offers to install them. One account
works on one device at a time; ask for it to be unlocked when you change phones.

## Features

**SomiAI Studio**, SomiMusic's own addition

- An AI DJ that orders your radio by what you play through, skip and like. It
  learns and runs on the phone, without a key.
- With your own Gemini or Groq key, a queue made from a sentence, and an
  equalizer curve drawn up for the track and the headphones you are using.
- A 10-band equalizer with an automatic preamp and a limiter.

**Playback**

- Everything on YouTube Music, plus lossless audio from sources you configure.
- Gapless playback, crossfade up to 12 seconds, and Automix, which matches beats
  and tempo between tracks.
- Bit-perfect output to a USB DAC, at each track's own rate and bit depth.
- Offline downloads with embedded tags, and the music already on the phone.
- Separate quality limits for Wi-Fi and mobile data, speed control, skipping of
  silence, and a sleep timer.

**Lyrics and looks**

- Lyrics highlighted by word or syllable, from
  [lrc.red](https://lrc.red),
  [BiniLyrics](https://github.com/binimum),
  [BetterLyrics](https://github.com/better-lyrics/better-lyrics),
  [LyricsPlus](https://github.com/ibratabian17/YouLyPlus),
  [SimpMusic](https://github.com/maxrave-dev/SimpMusic),
  [Unison](https://unison.boidu.dev),
  [Megalobiz](https://www.megalobiz.com),
  [KuGou](https://www.kugou.com),
  [LRCLIB](https://lrclib.net) and
  [Genius](https://genius.com).
- Animated album art, colours taken from the cover, and frosted glass.

**Connections**

- Your YouTube Music library through your Google account, and your Spotify
  playlists and Liked Songs.
- Listen Together: up to five devices play the same thing at the same time.
- Google Cast, Discord Rich Presence, and scrobbling to Last.fm and
  ListenBrainz.

## Build

You need JDK 17 and the Android SDK with platform 37, the NDK and CMake 3.22.1.
Android Studio installs all three.

```sh
./gradlew :app:installDevDebug                    # onto a connected phone
./gradlew :app:testDevDebugUnitTest :shared:jvmTest :sharedUi:jvmTest
```

The `dev` build installs beside the real app instead of replacing it. It opens
with the same sign-in, so it needs an account too, or an access service of your
own: see [CLOUDFLARE_SETUP.md](CLOUDFLARE_SETUP.md).

Settings go into `local.properties` or the environment. All are optional.

| Name | What it is |
| --- | --- |
| `CLOUDFLARE_AUTH_URL` | The access service that accounts are checked against |
| `LISTEN_TOGETHER_SERVER` | The party server that Listen Together starts with |
| `LASTFM_API_KEY`, `LASTFM_SECRET` | Last.fm credentials for scrobbling |
| `ADDON_AUTH_SERVER` | The service that issues tokens for addons |

The TV and watch apps are not part of a release yet and are left out unless asked
for, with `-Psomimusic.tv=true` and `-Psomimusic.wear=true`.

### What is where

| Path | What it is |
| --- | --- |
| `app/` | The Android app |
| `shared/`, `sharedUi/` | Data layer and player UI, shared with the other targets |
| `tv/`, `wearos/` | Android TV and Wear OS |
| `cloudflare-worker/` | The access service behind the sign-in |
| `backend/` | The Listen Together server, in Go |
| `web/` | Web player and browser extension |
| `native/` | Native audio code and how its libraries are built |

The code keeps BitChord's package name, `com.music.bitchord`, so that changes
from the original can still be merged. The app itself installs as
`com.mahmoud.somimusic`.

## Releasing

Every release has to be signed with the same key. Android refuses to update an
app whose key has changed, and each account's device lock depends on it as well.

**Once**, create the key and store it as repository secrets:

```sh
keytool -genkeypair -keystore somimusic-release.jks -alias somimusic \
    -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 somimusic-release.jks          # on macOS: base64 -i somimusic-release.jks
```

Under **Settings → Secrets and variables → Actions**, add:

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | The output of the `base64` command |
| `KEYSTORE_PASSWORD` | The keystore's password |
| `KEY_ALIAS` | `somimusic` |
| `KEY_PASSWORD` | The key's password, usually the same one |

Keep the `.jks` file and its password somewhere safe outside this repository. If
they are lost, nobody can update without uninstalling first.

**For each release:**

1. Raise `somimusicVersionCode` and `somimusicVersionName` in `build.gradle.kts`.
2. Tag that commit with the version and push it: `git tag v1.10.2 && git push origin v1.10.2`.
3. The [Release workflow](.github/workflows/release.yml) tests, builds and signs
   the APK and leaves a draft on the releases page. Check it, then publish it.

Phones find the update the next time the app starts.

## Services of the original project

A few things still run on servers that belong to BitChord's author, because they
came with the code: the default Listen Together server and its invitation links,
the verification that addons ask for, and the application that Discord names in
Rich Presence. They can stop working without notice. The party server is the one
you can run yourself; it is in [`backend/`](backend).

## Security

Please report problems privately, as described in [SECURITY.md](SECURITY.md).

## Credits

SomiMusic is made by [Mahmoud Almasi](https://mahmoudalmasi.github.io/) and
contributors. It is a modified version of
[BitChord](https://github.com/kushagrasinghx/BitChord) by Kushagra Singh and
contributors; [NOTICE.md](NOTICE.md) has the details.

The lyrics animation follows [am-lyrics](https://github.com/binimum/am-lyrics) by
binimum, and [Mornye](https://github.com/mornyeapp/Mornye) was the reference for
the bit-perfect USB output.

## Disclaimer

SomiMusic is an independent player. It hosts, uploads and stores no music: it
plays files on your device and streams from services you use, with your account
where you signed in. You are responsible for using it in line with your local law
and with the terms of those services.

## License

[GNU General Public License v3.0](LICENSE). You may use, study, share and change
SomiMusic, and whoever passes it on, changed or not, has to pass on its source
code under the same license.
