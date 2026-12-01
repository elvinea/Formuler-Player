# Player

A custom TV player for an Android box (built for a Formuler), using a standard Xtream login.
Designed for the remote, and readable when the box's screen is mirrored to a phone.

## Install on the box

1. Open **Downloader** on the box.
2. Enter this address:
   `https://github.com/elvinea/formuler-player/releases/latest/download/formuler-player.apk`
3. Install. To update later, do the same again: every push to `main` builds a new APK at that same link.

## First run

Enter your server URL, username and password (or paste an M3U link). They are saved on the box only.

## What's in it

- **Home** – continue watching, your channels (favourites and recent), my list, new films and series.
- **Live TV** – the highlighted channel plays in the corner (picture-in-guide), now/next from the TV guide, hold OK to favourite.
- **Films / Series** – categories and a poster grid; film and series pages with resume, trailer and My list.
- **Player** – Left/Right skip 10 s / 30 s, Up/Down change channel on live TV, OK shows the controls, audio and subtitle switching, next episode.
- **Your categories** (Settings) – hide, rename and reorder categories, or hide a whole prefix like "US |" at once.

## Notes

- The signing key in `keystore/` is only for this personal sideloaded app, so updates install over the old version.
- Built by GitHub Actions (`.github/workflows/build.yml`) with Gradle 8.9, AGP 8.5, Kotlin 2.0, Compose and Media3.
