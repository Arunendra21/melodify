# Melodify architecture

Melodify is an Android music player that streams from the YouTube Music catalog, keeps its own local library, and can bring in a whole Spotify library (liked songs and playlists) in one step.

This document records what was researched, what is in scope, how the app is built, and the implementation checklist.

## 1. Research: what Meld actually does

Meld (github.com/FrancescoGrazioso/Meld, a fork of Metrolist, about 150k lines of Kotlin) was studied from its source code.

Meld is a **music player**, not a migration tool. Its main parts:

| Area | What Meld does |
|---|---|
| Playback | Streams audio from YouTube Music through the InnerTubeX library, background playback, media notification, queue, radio, gapless, crossfade, audio normalization, cache |
| Home and discovery | Home feed, charts, moods and genres, new releases, recommendations driven by Spotify top tracks and artists |
| Search | YouTube Music search, or Spotify search with automatic YouTube matching |
| Library | Liked songs, local playlists, albums, artists, history, downloads, local files, podcasts |
| Spotify | Login inside a WebView (free accounts work), library sync, liked songs sync, Spotify playlists browsable in app, manual match override |
| Lyrics | Synced lyrics from several providers, romanization |
| Extras | Equalizer, sleep timer, Listen Together, Discord status, Last.fm scrobbling, song recognition, stats and "wrapped", Android Auto, widgets, backup and restore |
| Experimental | "Lossless" playback through third party Qobuz resolvers |

What Meld does **not** have: a transfer tool, a match review screen, transfer history, or any way to move a library into or out of it besides its own backup file.

Weak spots seen in the source and in use:

- The Spotify liked songs sync stops at 3000 songs and silently un-likes local songs it could not re-match.
- Spotify playlists are only shown live; they are not copied into the local library.
- Matching accepts fairly weak matches (threshold 0.35) without showing confidence.
- Login uses a desktop browser identity inside an Android WebView, which Spotify's login page sometimes rejects.

## 2. Scope

### In Melodify

| Area | Melodify |
|---|---|
| Playback | Media3 player service, background playback, notification and lock screen controls, queue with reorder, shuffle, repeat, radio (up next), resume where you left off, stream cache, audio normalization, sleep timer, equalizer |
| Discovery | Home feed, search with suggestions, album, artist and playlist pages |
| Library | Liked songs, playlists (create, rename, delete, reorder, add and remove songs), albums, artists, listening history, statistics |
| Lyrics | Synced and plain lyrics from LRCLIB (free public API) with tap to seek |
| Spotify import | Login (or reuse a Meld login), read liked songs and playlists, match with confidence scores, review screen, duplicate detection, background job with notification, resume, retry, per-playlist report, history |
| Other import and export | Meld backup (import and export), CSV, M3U, JSPF playlists, full Melodify library backup and restore |
| Comparison | Spotify vs Melodify library comparison and missing song finder |
| Settings | Theme (system, light, dark, pure black), accent color, audio quality, cache size, normalization, transfer defaults, re-sync reminders |

### Not in Melodify, and why

| Feature | Reason |
|---|---|
| Qobuz "lossless" | Meld uses unofficial third party servers that hand out Qobuz streams without permission |
| Apple Music, Deezer, Amazon Music, Qobuz, SoundCloud, TIDAL connections | No usable access: Deezer and Amazon closed to new developers, Qobuz closed, SoundCloud restricted, Apple needs a paid developer account, TIDAL is not sold in India. They appear in Connected services with the reason, never as working |
| Listen Together, Discord status, Android Auto, widgets, song recognition | Possible later; not needed for a first complete release |

## 3. Platform matrix

| Platform | Read | Write | Method |
|---|---|---|---|
| Melodify library | yes | yes | Local SQLite |
| YouTube Music catalog | search, browse, stream | no account writes | InnerTubeX (no login) |
| Spotify | liked songs, playlists | not needed | Web player API with the user's own login |
| Meld | backup file | backup file | Meld database schema v41 |
| Files | CSV, M3U, JSPF | CSV, M3U, JSPF | Storage Access Framework |

## 4. Layers

```
ui/            Compose screens, design system, navigation
playback/      MelodifyPlaybackService (Media3), StreamResolver, queue, sleep timer
library/       repositories over the database
data/          SQLite schema, migrations, DAOs
youtube/       search and browse parsing, stream extraction (InnerTubeX)
spotify/       login token, library reader
lyrics/        LRCLIB client, LRC parser
transfer/      sources, destinations, matcher, job engine, background service
formats/       CSV, M3U, JSPF, Meld backup readers and writers
```

Rules:

- UI talks to repositories and the player controller only. No network or SQL in composables.
- Tokens never leave memory except Spotify's login cookie, which stays inside the WebView cookie store.
- Every network call has a timeout, retries with backoff on 429 and 5xx, and a typed error that the UI can show.

## 5. Source and destination adapters

```kotlin
interface LibrarySource {
    val id: String
    val title: String
    val capabilities: Set<Capability>      // LIKED_SONGS, PLAYLISTS, ALBUMS, ARTISTS
    suspend fun read(progress: (Progress) -> Unit): SourceLibrary
}

interface LibraryDestination {
    val id: String
    val title: String
    suspend fun write(plan: TransferPlan, progress: (Progress) -> Unit): TransferReport
}
```

Adding a platform means adding one adapter. The engine (matching, review, job state, resume, history) does not change.

## 6. Database (SQLite, version 1)

| Table | Purpose |
|---|---|
| `song` | id (YouTube video id), title, album, album_id, duration, thumbnail, explicit, is_video, liked_at, added_at |
| `artist` | id, name, thumbnail, followed_at |
| `song_artist` | song_id, artist_id, position |
| `album` | id, title, artist, year, thumbnail, saved_at |
| `playlist` | id, name, description, thumbnail, created_at, updated_at, source, source_id |
| `playlist_song` | playlist_id, song_id, position |
| `play_event` | song_id, played_at, listened_ms |
| `search_history` | query, searched_at |
| `lyrics` | song_id, synced, plain, fetched_at |
| `match` | source_key, video_id, score, tier, options_json, decided_by, updated_at |
| `transfer_job` | id, source, destination, status, created_at, finished_at, options_json, report_json |
| `transfer_item` | job_id, source_key, kind, title, artists, status, video_id, error |

Foreign keys are enforced. Playlists imported from Spotify keep `source_id`, so importing again updates them instead of creating duplicates.

## 7. Playback pipeline

1. The queue holds `MediaItem`s with the YouTube video id as media id.
2. A custom `DataSource.Factory` resolves the id to a stream through InnerTubeX the first time a byte is needed, and caches the URL until it expires.
3. Media is read through a `CacheDataSource` with a size limited `SimpleCache`, so replays and seeks do not download again.
4. If a URL is rejected (403), the resolver drops it and extracts again once.

## 8. Transfer engine

1. **Read** the source into `SourceLibrary`.
2. **Match** every unique track (YouTube Music search, scored on title, artists, album, duration, version markers). Results are cached in `match`, so a stopped job resumes without searching again.
3. **Review**: exact and high matches are accepted, possible matches wait for the user, unmatched songs are listed.
4. **Write** to the destination. Duplicate detection: a song already in the library is linked, not added again; a playlist with the same `source_id` is rewritten in place.
5. **Report** per playlist, saved to `transfer_job` and shown in history. Failed items can be retried on their own.

The job runs in a foreground service with a progress notification and survives leaving the app.

## 9. Checklist

- [x] 1. Project setup, toolchain, CI, architecture
- [x] 2. Design system and app shell
- [x] 3. Database and repositories
- [x] 4. YouTube Music search
- [x] 5. Home, album, artist and playlist pages
- [x] 6. Playback service and stream resolver
- [x] 7. Player screens and queue
- [x] 8. Home and search screens
- [x] 9. Library screens and song actions
- [x] 10. Album, artist and playlist screens
- [x] 11. Lyrics, equalizer and sleep timer
- [x] 12. Spotify login and library reader
- [x] 13. Transfer engine
- [x] 14. Transfer screens, review and history
- [x] 15. Import and export formats, Meld backup
- [x] 16. Onboarding, connected services, settings, help
- [x] 17. Stats, library comparison, scheduled sync
- [x] 18. Polish, tests and release
