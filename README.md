<div align="center">

<img src="Banner.png" alt="SomiMusic on three phones: Radio with its moods, the player, and lyrics that light up word by word" width="100%" />

# SomiMusic

A music app for Android with a DJ that learns on your phone, lyrics that light up
word by word, and Karaoke for any song.

[![Android build](https://img.shields.io/github/actions/workflow/status/MahmoudAlmasi/SomiMusic/build-somimusic.yml?branch=main&label=build)](https://github.com/MahmoudAlmasi/SomiMusic/actions/workflows/build-somimusic.yml)
[![Latest release](https://img.shields.io/github/v/release/MahmoudAlmasi/SomiMusic?label=release)](https://github.com/MahmoudAlmasi/SomiMusic/releases/latest)
[![License: GPL-3.0](https://img.shields.io/github/license/MahmoudAlmasi/SomiMusic)](LICENSE)

</div>

SomiMusic is made by [Mahmoud Almasi](https://mahmoudalmasi.github.io/). It speaks
English and German.

> [!IMPORTANT]
> SomiMusic is not affiliated with, endorsed by or connected to YouTube, Google
> or any other service named here. Use it at your own discretion.

<p align="center">
<img src="docs/screenshots/radio.jpg" alt="Radio, with a station for every mood" width="19%" />
<img src="docs/screenshots/player.jpg" alt="The player, with the play button in the shape of a lens" width="19%" />
<img src="docs/screenshots/lyrics.jpg" alt="Lyrics, lit up word by word" width="19%" />
<img src="docs/screenshots/studio.jpg" alt="Somi Studio, with the equalizer" width="19%" />
<img src="docs/screenshots/studio-de.jpg" alt="The DJ of Somi Studio, in German" width="19%" />
</p>

## Install

You need a phone or tablet with Android 8.0 or newer, and a SomiMusic account.
Accounts are handed out personally: the app opens with a sign-in and there is no
public registration.

1. Download the APK from the
   [latest release](https://github.com/MahmoudAlmasi/SomiMusic/releases/latest).
2. Open it and allow your browser or file manager to install apps.
3. Sign in with the username and password you were given.

The app looks for new releases by itself and offers to install them. One account
works on one device at a time; ask for it to be unlocked when you change phones.

## Features

**Somi Studio**

- An Auto DJ that orders your radio by what you play through, skip and like. It
  learns and runs on the phone, without a key.
- With your own Gemini or Groq key, a queue made from a sentence, and an
  equalizer curve drawn up for the track and the headphones you are using.
- A 10-band equalizer with an automatic preamp and a limiter. The
  [equalizer builder](https://mahmoudalmasi.github.io/tools/dynamicsprocessing-equalizer/)
  shows how it works and writes the same for your own app.

**Playback**

- Everything on YouTube Music, every other video on YouTube, and lossless audio
  from sources you configure.
- YouTube links open in it, from a browser or shared from any app.
- Your own music: on the phone, on a NAS or Windows share, or on a WebDAV server
  such as Nextcloud.
- Gapless playback, crossfade up to 12 seconds, and Automix, which matches beats
  and tempo between tracks.
- Bit-perfect output to a USB DAC, at each track's own rate and bit depth.
- Offline downloads with embedded tags, separate quality limits for Wi-Fi and
  mobile data, speed control, skipping of silence, and a sleep timer.

**Lyrics**

- Highlighted by word or syllable, and translated on request, from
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
- Karaoke, which separates a song on the phone as it plays and turns its vocals,
  drums, bass and instruments up or down. It needs a fast phone.

**Looks**

- SomiMusic's own: ink and amber, Mona Sans, and Somi's glasses as the button that
  plays. Six launcher icons to choose from.
- Animated album art, colours taken from the cover, widgets, and Replay: your
  week, month and year in music, worked out on the phone.

**Connections**

- Your YouTube Music library through your Google account, and your Spotify
  playlists and Liked Songs.
- Listen Together: up to ten devices play the same thing at the same time.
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

Settings go into `local.properties` or the environment. All are optional. For the
builds on GitHub, `DISCORD_APPLICATION_ID` and `DRIVE_BACKUP` are repository
variables and the Last.fm credentials are repository secrets.

| Name | What it is |
| --- | --- |
| `CLOUDFLARE_AUTH_URL` | The access service that accounts are checked against |
| `LISTEN_TOGETHER_SERVER` | The party server that Listen Together starts with |
| `LASTFM_API_KEY`, `LASTFM_SECRET` | [Last.fm credentials](https://www.last.fm/api/account/create) for scrobbling |
| `DISCORD_APPLICATION_ID` | An application from [Discord's developer portal](https://discord.com/developers/applications) for Rich Presence. Without one, the "Listening" line has no button, and covers reach Discord through BitChord's application |
| `DRIVE_BACKUP` | `true` offers the backup to Google Drive. Google allows it only to an app registered in its [console](https://console.cloud.google.com/auth/clients), under the package name and the key that signs it |

The TV and watch apps are not part of a release yet and are left out unless asked
for, with `-Psomimusic.tv=true` and `-Psomimusic.wear=true`.

### What is where

| Path | What it is |
| --- | --- |
| `app/` | The Android app |
| `shared/`, `sharedUi/` | Data layer and player, shared with the other targets |
| `tv/`, `wearos/` | Android TV and Wear OS |
| `cloudflare-worker/` | The access service behind the sign-in |
| `party-worker/` | The Listen Together server |
| `native/` | Native audio code and how its libraries are built |
| `tools/` | The icons, the signing key, and taking over new versions of BitChord |

The icons are drawn from [Phosphor](https://phosphoricons.com) by
`tools/icons.py`; the tables at its top say which one goes where.

## Releasing

Every release has to be signed with the same key. Android refuses to update an
app whose key has changed, and each account's device lock depends on it as well.

**Once**, on your own computer:

```sh
tools/signing-key.sh
```

It creates the key and stores it as the repository secrets `KEYSTORE_BASE64`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. Keep the two files it leaves
behind, `somimusic-release.jks` and `keystore.properties`, somewhere safe outside
this repository. If they are lost, nobody can update without uninstalling first.

**For each release:**

1. Raise `somimusicVersionCode` and `somimusicVersionName` in `build.gradle.kts`.
2. Tag that commit with the version and push it: `git tag v2.0.0 && git push origin v2.0.0`.
3. The [Release workflow](.github/workflows/release.yml) tests, builds and signs
   the APK and leaves a draft on the releases page. Check it, then publish it.

Phones find the update the next time the app starts.

## Servers

Sign-in and Listen Together run on Mahmoud's own Cloudflare account, from the code
in this repository: [`cloudflare-worker/`](CLOUDFLARE_SETUP.md) and
[`party-worker/`](party-worker/README.md). Nothing in SomiMusic calls a server of
the project it began as.

## New versions of BitChord

SomiMusic's code has names of its own, so changes made to BitChord can't be merged
directly. This puts BitChord's newest version under SomiMusic's names and merges
that:

```sh
tools/merge-bitchord.sh           # or a tag: tools/merge-bitchord.sh v1.11.1
```

## Security

Please report problems privately, as described in [SECURITY.md](SECURITY.md).

## Credits

SomiMusic is a modified version of
[BitChord](https://github.com/kushagrasinghx/BitChord) by Kushagra Singh and
contributors; [NOTICE.md](NOTICE.md) has the details. Everything else it is built
on is listed in the app, under Settings, About, Credits.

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
code under the same license. The licenses of what it contains are in
[`app/src/main/assets/licenses/`](app/src/main/assets/licenses).
