# Melodify

Melodify is a music player for Android. It streams the full YouTube Music catalog, keeps your library on your own phone, and brings your Spotify liked songs and playlists over in a few taps.

I built it because I like Meld's idea (Spotify's taste with YouTube Music's catalog) but kept rebuilding my playlists by hand. Melodify does the moving for you and is careful about it: every song is matched on title, artists, album and length, uncertain matches are shown to you before anything is added, and a different recording (a live version, a sped up edit, a tribute band) is never swapped in silently.

No Google account, no Spotify Premium, no ads, no analytics.

## Features

### Listening
- Streams from YouTube Music's catalog, including songs, music videos and rare uploads
- Background playback with notification, lock screen, headphone and Bluetooth controls
- Queue you can reorder, trim and clear, with shuffle and repeat (all or one)
- Radio: tap any song and similar songs keep playing
- Synced lyrics that follow the song (tap a line to jump there), plain lyrics when synced ones don't exist
- Equalizer with presets, per band control and bass boost
- Volume leveling, so loud and quiet songs play at a similar level
- Sleep timer (minutes, or end of the current song)
- Songs are cached while you listen, so replays and seeking don't download again
- Picks up where you left off after a restart

### Finding music
- Home feed with mixes, new releases, charts and moods, loading more as you scroll
- Search with live suggestions, recent searches and filters (songs, videos, albums, artists, playlists, community playlists)
- Album, artist and playlist pages, with top songs, discography and "fans also like"

### Your library
- Liked songs, playlists, saved albums and followed artists, all stored on your phone
- Create, rename, reorder and delete playlists; add songs from any menu, duplicates are skipped
- Save any YouTube Music playlist into your library
- Listening history grouped by day
- Stats: plays, minutes listened, top songs and top artists for the last week, month or all time

### Moving your music
- **From Spotify**: liked songs and playlists, free or Premium accounts
- **From Meld**: straight from a Meld backup, no matching needed
- **From files**: CSV (Exportify exports work), M3U and JSPF
- **To Meld**: writes your Melodify likes and playlists into a Meld backup
- **To files**: any playlist as CSV, M3U or JSPF
- Live progress in a notification; keeps going while you use other apps
- Review screen for uncertain matches, with up to three options per song and a confidence score
- Songs you already have are counted, never added twice; importing again updates playlists instead of duplicating them
- Stop any time and start again later: songs already matched are remembered
- "Retry songs not found" runs a broader search on whatever was missed
- A report for every transfer, per playlist and song by song, kept in Transfer history
- Spotify vs Melodify comparison that lists missing liked songs and adds them in one tap
- Optional reminders to re-sync from Spotify every day, week or month

### Everything else
- Light, dark and pure black themes, or Android's colors from your wallpaper
- Full backup and restore of your library, history and settings
- Region setting for local charts and results
- Help and troubleshooting inside the app

## Install

1. Download `Melodify.apk` from [Releases](../../releases).
2. Open it on your phone and allow installs from your browser or file manager when Android asks.
3. Android 8.0 or newer.

## Bringing your Spotify library over

1. Open the **Transfer** tab and tap **Spotify**.
2. Connect in one of two ways:
   - **Log in to Spotify** on Spotify's own page inside the app. Melodify never sees your password. If the page shows "Oops, something went wrong", tap "Try the computer version of the page".
   - **Use Meld's login**: if you're logged in to Spotify in Meld, make a backup there (Settings > Backup & restore > Backup) and pick that file. Melodify reuses the login saved inside it.
3. Choose liked songs and the playlists you want, then tap **Start transfer**.
4. Leave the app if you like; a notification shows the progress.
5. If some songs weren't certain, Melodify asks you to pick the right version (or leave them out). Tap an option to hear it first.
6. Done. Your liked songs and playlists are in **Library**, with the same names and order as on Spotify.

Running the transfer again later only brings over what changed. Turn on **Settings > Remind me to re-sync from Spotify** to get a nudge.

## How matching works

Each song is searched on YouTube Music (songs first, music videos if nothing scores high) and every result gets a score from 0 to 1:

| Signal | Weight / effect |
|---|---|
| Title similarity | 55% (ignores "feat.", "Remastered 2011", "From the movie ..." and similar noise) |
| Artist similarity | 35% (handles "A, B & C" style artist lists) |
| Album similarity | 10% when both sides have one |
| Length | bonus within 2 seconds; penalty above 7 seconds; almost rejected above 30 seconds |
| Different version | big penalty when only one side is live, remix, acoustic, sped up, slowed, karaoke, instrumental, cover and so on |
| Different artist | capped below the "possible" line, so it is never added automatically |

0.92 and above is an exact match and 0.80 and above a strong match; both are added automatically. Between 0.60 and 0.80 the song waits for you on the review screen. Below that it is reported as not found.

## Privacy

- Your library, history, lyrics cache and settings are stored only on your phone.
- Spotify: Melodify only reads your library. The login token lives in memory and is gone when the app closes. Your password is typed into Spotify's own page.
- Servers Melodify talks to: YouTube Music (search, browse, streams), Spotify (reading your library, only during a transfer), LRCLIB (lyrics: title, artist, album and length are sent), and GitHub (to fetch the current version of Spotify's web player queries that the Meld project publishes).
- No analytics, no crash reporting, no ads.

## Build from source

You need JDK 17 and the Android SDK with platform 37.

```bash
git clone https://github.com/Arunendra21/melodify.git
cd melodify
echo "sdk.dir=/path/to/Android/Sdk" > local.properties
./gradlew testDebugUnitTest     # unit tests
./gradlew assembleRelease       # app/build/outputs/apk/release/app-release.apk
```

The release build is signed with the debug key so it installs directly. Use your own keystore for anything you distribute.

Every push runs the unit tests and builds the release APK on GitHub Actions; the APK is attached to each run.

## Project layout

```
app/src/main/java/app/melodify/
  App.kt                 app-wide objects (database, player, YouTube Music, transfers)
  AppSettings.kt         preferences
  data/                  SQLite schema and the library (songs, likes, playlists, history, jobs)
  youtube/               YouTube Music search, home, album, artist, playlist and up next parsing
  playback/              playback service, stream resolver, cache, equalizer, queue, history
  lyrics/                LRCLIB client and LRC parser
  spotify/               Spotify login, web player client, Meld login reuse
  transfer/              matcher, transfer engine, background transfer service
  formats/               CSV, M3U, JSPF, Meld backups, full Melodify backup
  ui/                    design system, navigation, player and every screen
app/src/test/            unit tests (parsers, matching, library, transfers, formats, lyrics)
docs/ARCHITECTURE.md     research notes, scope, architecture and database design
```

## Tests

About fifty unit tests cover:

- YouTube Music parsing (search, suggestions, home, albums, artists, playlists, up next) against real saved responses
- The local library (likes, playlist ordering, duplicates, history, stats, transfer jobs)
- Matching, including tribute bands, version mismatches, multi-artist songs and Hindi titles
- The transfer engine: review, duplicates, re-imports, going offline and resuming, retrying songs not found
- CSV, M3U, JSPF and Meld backup import and export, including Meld's real database schema
- Lyrics parsing, caching and picking the right version by length
- Backup and restore

## Limitations

- Streams come from YouTube Music through InnerTubeX. YouTube changes things from time to time and an update may be needed when it does.
- Spotify is read through its web player's API, which is not an official public API. If Spotify changes it, logging in again usually picks up the new version.
- Apple Music, Deezer, Amazon Music, TIDAL, Qobuz and SoundCloud can't be connected: their APIs are closed to new apps, paid, invite-only or not sold in every country. The app says so instead of pretending.
- Listen Together, Android Auto and home screen widgets are not there yet.

## Credits

- [InnerTubeX](https://github.com/MetrolistGroup/innertubex) for YouTube Music stream extraction
- [Meld](https://github.com/FrancescoGrazioso/Meld) and [Metrolist](https://github.com/MetrolistGroup/Metrolist) for showing how Meld stores its library and how Spotify's web player can be read
- [LRCLIB](https://lrclib.net) for lyrics
- [ytmusicapi](https://github.com/sigma67/ytmusicapi) for documenting YouTube Music's search parameters
- AndroidX Media3, Jetpack Compose, Coil, Ktor

## License

GPL-3.0, see [LICENSE](LICENSE). Melodify uses InnerTubeX and code based on Meld, both GPL-3.0.

Melodify is not affiliated with YouTube, Google, Spotify or the Meld developers.
