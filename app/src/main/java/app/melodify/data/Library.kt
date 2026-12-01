package app.melodify.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * All reads and writes of the local library. Reads are exposed as Flows that re-run whenever
 * anything is written, so every screen stays up to date without manual refresh.
 */
class Library(private val database: Database) {
    private val db: SQLiteDatabase get() = database.writableDatabase
    private val version = MutableStateFlow(0L)
    private fun changed() { version.value = version.value + 1 }
    private fun <T> observe(query: () -> T): Flow<T> = version.map { query() }.flowOn(Dispatchers.IO)

    fun <T> transaction(block: () -> T): T {
        db.beginTransaction()
        try {
            val r = block()
            db.setTransactionSuccessful()
            return r
        } finally {
            db.endTransaction()
            changed()
        }
    }

    // ------------------------------------------------------------------ songs

    private fun artistId(a: ArtistRef) = a.id?.takeIf { it.isNotBlank() } ?: ("name:" + a.name.trim().lowercase())

    /** Inserts or refreshes a song's metadata. Keeps liked state and added date. */
    fun upsertSong(s: Song, now: Long = System.currentTimeMillis()) {
        val exists = db.rawQuery("SELECT 1 FROM song WHERE id=?", arrayOf(s.id)).use { it.moveToFirst() }
        val cv = ContentValues().apply {
            put("title", s.title); put("album", s.album); put("album_id", s.albumId); put("duration_s", s.durationS)
            put("thumbnail", s.thumbnail); put("explicit", if (s.explicit) 1 else 0); put("is_video", if (s.isVideo) 1 else 0)
        }
        if (exists) {
            db.update("song", cv.apply {
                if (s.album == null) remove("album"); if (s.albumId == null) remove("album_id")
                if (s.durationS == null) remove("duration_s"); if (s.thumbnail == null) remove("thumbnail")
            }, "id=?", arrayOf(s.id))
        } else {
            cv.put("id", s.id); cv.put("added_at", now); cv.put("liked_at", s.likedAt)
            db.insertOrThrow("song", null, cv)
        }
        if (s.artists.isNotEmpty()) {
            db.delete("song_artist", "song_id=?", arrayOf(s.id))
            s.artists.forEachIndexed { i, a ->
                val aid = artistId(a)
                db.insertWithOnConflict("artist", null, ContentValues().apply { put("id", aid); put("name", a.name) }, SQLiteDatabase.CONFLICT_IGNORE)
                db.insertWithOnConflict("song_artist", null, ContentValues().apply {
                    put("song_id", s.id); put("artist_id", aid); put("position", i)
                }, SQLiteDatabase.CONFLICT_IGNORE)
            }
        }
    }

    fun saveSong(s: Song) = transaction { upsertSong(s) }

    fun song(id: String): Song? = songsWhere("s.id=?", arrayOf(id)).firstOrNull()
    fun songExists(id: String) = db.rawQuery("SELECT 1 FROM song WHERE id=?", arrayOf(id)).use { it.moveToFirst() }

    private fun songsWhere(where: String, args: Array<String>, order: String = "", limit: String = ""): List<Song> =
        db.rawQuery(
            """SELECT s.id, s.title, s.album, s.album_id, s.duration_s, s.thumbnail, s.explicit, s.is_video, s.liked_at,
               (SELECT group_concat(a.name, char(31)) FROM (SELECT a.name FROM song_artist sa JOIN artist a ON a.id=sa.artist_id
                 WHERE sa.song_id=s.id ORDER BY sa.position) a) AS names,
               (SELECT group_concat(a.id, char(31)) FROM (SELECT a.id FROM song_artist sa JOIN artist a ON a.id=sa.artist_id
                 WHERE sa.song_id=s.id ORDER BY sa.position) a) AS ids
               FROM song s WHERE $where $order $limit""", args,
        ).use { c -> buildList { while (c.moveToNext()) add(readSong(c, 0)) } }

    private fun readSong(c: Cursor, o: Int): Song {
        val names = c.getString(o + 9)?.split('\u001f').orEmpty()
        val ids = c.getString(o + 10)?.split('\u001f').orEmpty()
        return Song(
            id = c.getString(o), title = c.getString(o + 1), album = c.getStringOrNull(o + 2), albumId = c.getStringOrNull(o + 3),
            durationS = if (c.isNull(o + 4)) null else c.getInt(o + 4), thumbnail = c.getStringOrNull(o + 5),
            explicit = c.getInt(o + 6) == 1, isVideo = c.getInt(o + 7) == 1,
            likedAt = if (c.isNull(o + 8)) null else c.getLong(o + 8),
            artists = names.mapIndexed { i, n -> ArtistRef(n, ids.getOrNull(i)?.takeUnless { it.startsWith("name:") }) },
        )
    }

    // ------------------------------------------------------------------ likes

    fun setLiked(s: Song, liked: Boolean, at: Long = System.currentTimeMillis()) = transaction {
        upsertSong(s)
        db.execSQL("UPDATE song SET liked_at=? WHERE id=?", arrayOf<Any?>(if (liked) at else null, s.id))
    }

    /** Likes a song only if it is not liked yet. Returns true when it changed anything. */
    fun likeIfNot(s: Song, at: Long): Boolean {
        upsertSong(s)
        val liked = db.rawQuery("SELECT liked_at FROM song WHERE id=?", arrayOf(s.id)).use { it.moveToFirst() && !it.isNull(0) }
        if (liked) return false
        db.execSQL("UPDATE song SET liked_at=? WHERE id=?", arrayOf<Any>(at, s.id))
        return true
    }

    fun likedSongs(): Flow<List<Song>> = observe { songsWhere("s.liked_at IS NOT NULL", emptyArray(), "ORDER BY s.liked_at DESC") }
    fun isLiked(id: String): Flow<Boolean> = observe {
        db.rawQuery("SELECT liked_at FROM song WHERE id=?", arrayOf(id)).use { it.moveToFirst() && !it.isNull(0) }
    }
    fun likedCount(): Int = db.rawQuery("SELECT count(*) FROM song WHERE liked_at IS NOT NULL", null).use { it.moveToFirst(); it.getInt(0) }

    // ------------------------------------------------------------------ playlists

    fun createPlaylist(name: String, description: String? = null, source: String? = null, sourceId: String? = null): Long = transaction {
        val now = System.currentTimeMillis()
        db.insertOrThrow("playlist", null, ContentValues().apply {
            put("name", name.trim().ifEmpty { "New playlist" }); put("description", description)
            put("created_at", now); put("updated_at", now); put("source", source); put("source_id", sourceId)
        })
    }

    fun playlistBySource(source: String, sourceId: String): Long? =
        db.rawQuery("SELECT id FROM playlist WHERE source=? AND source_id=?", arrayOf(source, sourceId)).use { if (it.moveToFirst()) it.getLong(0) else null }

    fun renamePlaylist(id: Long, name: String) = transaction {
        db.execSQL("UPDATE playlist SET name=?, updated_at=? WHERE id=?", arrayOf<Any>(name.trim(), System.currentTimeMillis(), id))
    }

    fun deletePlaylist(id: Long) = transaction { db.delete("playlist", "id=?", arrayOf(id.toString())) }

    fun addToPlaylist(id: Long, songs: List<Song>, skipDuplicates: Boolean = true): Int = transaction {
        var pos = nextPosition(id)
        var added = 0
        val existing = if (skipDuplicates) playlistSongIds(id).toHashSet() else hashSetOf()
        for (s in songs) {
            upsertSong(s)
            if (skipDuplicates && !existing.add(s.id)) continue
            db.insertOrThrow("playlist_song", null, ContentValues().apply { put("playlist_id", id); put("song_id", s.id); put("position", pos++) })
            added++
        }
        touch(id)
        added
    }

    /** Replaces a playlist's songs in order (used by imports, so a re-import updates instead of duplicating). */
    fun replacePlaylistSongs(id: Long, songs: List<Song>) {
        db.delete("playlist_song", "playlist_id=?", arrayOf(id.toString()))
        songs.forEachIndexed { i, s ->
            upsertSong(s)
            db.insertOrThrow("playlist_song", null, ContentValues().apply { put("playlist_id", id); put("song_id", s.id); put("position", i) })
        }
        touch(id)
    }

    fun removeFromPlaylist(id: Long, index: Int) = transaction {
        val rowId = db.rawQuery("SELECT id FROM playlist_song WHERE playlist_id=? ORDER BY position LIMIT 1 OFFSET ?", arrayOf(id.toString(), index.toString()))
            .use { if (it.moveToFirst()) it.getLong(0) else null } ?: return@transaction
        db.delete("playlist_song", "id=?", arrayOf(rowId.toString()))
        renumber(id)
    }

    fun movePlaylistSong(id: Long, from: Int, to: Int) = transaction {
        val rows = db.rawQuery("SELECT id FROM playlist_song WHERE playlist_id=? ORDER BY position", arrayOf(id.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }.toMutableList()
        if (from !in rows.indices || to !in rows.indices) return@transaction
        rows.add(to, rows.removeAt(from))
        rows.forEachIndexed { i, r -> db.execSQL("UPDATE playlist_song SET position=? WHERE id=?", arrayOf<Any>(i, r)) }
        touch(id)
    }

    private fun renumber(id: Long) {
        val rows = db.rawQuery("SELECT id FROM playlist_song WHERE playlist_id=? ORDER BY position", arrayOf(id.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getLong(0)) } }
        rows.forEachIndexed { i, r -> db.execSQL("UPDATE playlist_song SET position=? WHERE id=?", arrayOf<Any>(i, r)) }
        touch(id)
    }

    private fun nextPosition(id: Long) = db.rawQuery("SELECT COALESCE(MAX(position)+1, 0) FROM playlist_song WHERE playlist_id=?", arrayOf(id.toString()))
        .use { it.moveToFirst(); it.getInt(0) }

    private fun touch(id: Long) = db.execSQL("UPDATE playlist SET updated_at=? WHERE id=?", arrayOf<Any>(System.currentTimeMillis(), id))

    private fun playlistSongIds(id: Long) = db.rawQuery("SELECT song_id FROM playlist_song WHERE playlist_id=? ORDER BY position", arrayOf(id.toString()))
        .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }

    fun playlistSongs(id: Long): Flow<List<Song>> = observe { playlistSongsNow(id) }

    fun playlistSongsNow(id: Long): List<Song> {
        val ids = playlistSongIds(id)
        val byId = if (ids.isEmpty()) emptyMap() else ids.distinct().chunked(500).flatMap { chunk ->
            songsWhere("s.id IN (${chunk.joinToString(",") { "?" }})", chunk.toTypedArray())
        }.associateBy { it.id }
        return ids.mapNotNull { byId[it] }
    }

    fun playlists(): Flow<List<PlaylistSummary>> = observe { playlistsNow() }

    fun playlistsNow(): List<PlaylistSummary> = db.rawQuery(
        """SELECT p.id, p.name, p.description, p.source, p.source_id, p.updated_at,
           (SELECT count(*) FROM playlist_song ps WHERE ps.playlist_id=p.id),
           (SELECT group_concat(t, char(31)) FROM (SELECT s.thumbnail t FROM playlist_song ps JOIN song s ON s.id=ps.song_id
             WHERE ps.playlist_id=p.id AND s.thumbnail IS NOT NULL ORDER BY ps.position LIMIT 4))
           FROM playlist p ORDER BY p.updated_at DESC""", null,
    ).use { c ->
        buildList {
            while (c.moveToNext()) add(PlaylistSummary(
                id = c.getLong(0), name = c.getString(1), description = c.getStringOrNull(2), source = c.getStringOrNull(3),
                sourceId = c.getStringOrNull(4), updatedAt = c.getLong(5), songCount = c.getInt(6),
                thumbnails = c.getStringOrNull(7)?.split('\u001f').orEmpty(),
            ))
        }
    }

    fun playlist(id: Long): Flow<PlaylistSummary?> = observe { playlistsNow().firstOrNull { it.id == id } }

    // ------------------------------------------------------------------ albums and artists

    fun setAlbumSaved(a: SavedAlbum, saved: Boolean) = transaction {
        db.insertWithOnConflict("album", null, ContentValues().apply {
            put("id", a.id); put("title", a.title); put("artist", a.artist); put("year", a.year); put("thumbnail", a.thumbnail)
            put("saved_at", if (saved) System.currentTimeMillis() else null)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun savedAlbums(): Flow<List<SavedAlbum>> = observe {
        db.rawQuery("SELECT id, title, artist, year, thumbnail, saved_at FROM album WHERE saved_at IS NOT NULL ORDER BY saved_at DESC", null).use { c ->
            buildList { while (c.moveToNext()) add(SavedAlbum(c.getString(0), c.getString(1), c.getStringOrNull(2), if (c.isNull(3)) null else c.getInt(3), c.getStringOrNull(4), c.getLong(5))) }
        }
    }

    fun isAlbumSaved(id: String): Flow<Boolean> = observe {
        db.rawQuery("SELECT saved_at FROM album WHERE id=?", arrayOf(id)).use { it.moveToFirst() && !it.isNull(0) }
    }

    fun setArtistFollowed(id: String, name: String, thumbnail: String?, followed: Boolean) = transaction {
        db.insertWithOnConflict("artist", null, ContentValues().apply { put("id", id); put("name", name) }, SQLiteDatabase.CONFLICT_IGNORE)
        db.execSQL("UPDATE artist SET name=?, thumbnail=COALESCE(?, thumbnail), followed_at=? WHERE id=?",
            arrayOf<Any?>(name, thumbnail, if (followed) System.currentTimeMillis() else null, id))
    }

    fun followedArtists(): Flow<List<FollowedArtist>> = observe {
        db.rawQuery("SELECT id, name, thumbnail, followed_at FROM artist WHERE followed_at IS NOT NULL ORDER BY name COLLATE NOCASE", null).use { c ->
            buildList { while (c.moveToNext()) add(FollowedArtist(c.getString(0), c.getString(1), c.getStringOrNull(2), c.getLong(3))) }
        }
    }

    fun isArtistFollowed(id: String): Flow<Boolean> = observe {
        db.rawQuery("SELECT followed_at FROM artist WHERE id=?", arrayOf(id)).use { it.moveToFirst() && !it.isNull(0) }
    }

    /** Artists of liked songs, most liked first: a "your artists" view without following anyone. */
    fun libraryArtists(): Flow<List<Pair<ArtistRef, Int>>> = observe {
        db.rawQuery(
            """SELECT a.id, a.name, count(*) n FROM song s JOIN song_artist sa ON sa.song_id=s.id JOIN artist a ON a.id=sa.artist_id
               WHERE s.liked_at IS NOT NULL GROUP BY a.id ORDER BY n DESC, a.name COLLATE NOCASE""", null,
        ).use { c -> buildList { while (c.moveToNext()) add(ArtistRef(c.getString(1), c.getString(0).takeUnless { it.startsWith("name:") }) to c.getInt(2)) } }
    }

    // ------------------------------------------------------------------ history and stats

    fun recordPlay(s: Song, listenedMs: Long, at: Long = System.currentTimeMillis()) = transaction {
        upsertSong(s)
        db.insertOrThrow("play_event", null, ContentValues().apply { put("song_id", s.id); put("played_at", at); put("listened_ms", listenedMs) })
    }

    fun history(limit: Int = 200): Flow<List<Pair<Song, Long>>> = observe {
        val rows = db.rawQuery("SELECT song_id, max(played_at) t FROM play_event GROUP BY song_id ORDER BY t DESC LIMIT ?", arrayOf(limit.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getLong(1)) } }
        val songs = rows.map { it.first }.let { ids -> if (ids.isEmpty()) emptyMap() else songsWhere("s.id IN (${ids.joinToString(",") { "?" }})", ids.toTypedArray()).associateBy { it.id } }
        rows.mapNotNull { (id, t) -> songs[id]?.let { it to t } }
    }

    fun clearHistory() = transaction { db.delete("play_event", null, null) }

    fun topSongs(sinceMs: Long, limit: Int = 25): Flow<List<PlayCount>> = observe {
        val rows = db.rawQuery(
            "SELECT song_id, count(*), sum(listened_ms) FROM play_event WHERE played_at>=? GROUP BY song_id ORDER BY count(*) DESC, sum(listened_ms) DESC LIMIT ?",
            arrayOf(sinceMs.toString(), limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(Triple(c.getString(0), c.getInt(1), c.getLong(2))) } }
        val songs = rows.map { it.first }.let { ids -> if (ids.isEmpty()) emptyMap() else songsWhere("s.id IN (${ids.joinToString(",") { "?" }})", ids.toTypedArray()).associateBy { it.id } }
        rows.mapNotNull { (id, n, ms) -> songs[id]?.let { PlayCount(it, n, ms) } }
    }

    fun topArtists(sinceMs: Long, limit: Int = 10): Flow<List<Pair<String, Int>>> = observe {
        db.rawQuery(
            """SELECT a.name, count(*) n FROM play_event e JOIN song_artist sa ON sa.song_id=e.song_id AND sa.position=0
               JOIN artist a ON a.id=sa.artist_id WHERE e.played_at>=? GROUP BY a.id ORDER BY n DESC LIMIT ?""",
            arrayOf(sinceMs.toString(), limit.toString()),
        ).use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getInt(1)) } }
    }

    fun listeningTotals(sinceMs: Long): Flow<Pair<Int, Long>> = observe {
        db.rawQuery("SELECT count(*), COALESCE(sum(listened_ms),0) FROM play_event WHERE played_at>=?", arrayOf(sinceMs.toString()))
            .use { it.moveToFirst(); it.getInt(0) to it.getLong(1) }
    }

    // ------------------------------------------------------------------ search history

    fun addSearch(query: String) = transaction {
        if (query.isNotBlank()) db.insertWithOnConflict("search_history", null, ContentValues().apply {
            put("query", query.trim()); put("searched_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun recentSearches(limit: Int = 12): Flow<List<String>> = observe {
        db.rawQuery("SELECT query FROM search_history ORDER BY searched_at DESC, rowid DESC LIMIT ?", arrayOf(limit.toString()))
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
    }

    fun removeSearch(query: String) = transaction { db.delete("search_history", "query=?", arrayOf(query)) }
    fun clearSearches() = transaction { db.delete("search_history", null, null) }

    // ------------------------------------------------------------------ lyrics cache

    fun lyrics(songId: String): LyricsEntry? =
        db.rawQuery("SELECT song_id, synced, plain, fetched_at FROM lyrics WHERE song_id=?", arrayOf(songId)).use { c ->
            if (c.moveToFirst()) LyricsEntry(c.getString(0), c.getStringOrNull(1), c.getStringOrNull(2), c.getLong(3)) else null
        }

    fun saveLyrics(e: LyricsEntry) {
        db.insertWithOnConflict("lyrics", null, ContentValues().apply {
            put("song_id", e.songId); put("synced", e.synced); put("plain", e.plain); put("fetched_at", e.fetchedAt)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    // ------------------------------------------------------------------ match cache

    fun matchOptions(sourceKey: String): Pair<String, String?>? =
        db.rawQuery("SELECT options_json, chosen_video_id FROM match WHERE source_key=?", arrayOf(sourceKey))
            .use { if (it.moveToFirst()) it.getString(0) to it.getStringOrNull(1) else null }

    fun saveMatch(sourceKey: String, optionsJson: String, chosen: String? = null, decidedBy: String? = null) {
        db.insertWithOnConflict("match", null, ContentValues().apply {
            put("source_key", sourceKey); put("options_json", optionsJson); put("chosen_video_id", chosen)
            put("decided_by", decidedBy); put("updated_at", System.currentTimeMillis())
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun chooseMatch(sourceKey: String, videoId: String?, decidedBy: String = "user") {
        db.execSQL("UPDATE match SET chosen_video_id=?, decided_by=?, updated_at=? WHERE source_key=?",
            arrayOf<Any?>(videoId, decidedBy, System.currentTimeMillis(), sourceKey))
    }

    fun clearMatches() = transaction { db.delete("match", null, null) }

    // ------------------------------------------------------------------ transfer jobs

    fun createJob(source: String, destination: String, optionsJson: String): Long = transaction {
        db.insertOrThrow("transfer_job", null, ContentValues().apply {
            put("source", source); put("destination", destination); put("status", JobStatus.RUNNING.name)
            put("created_at", System.currentTimeMillis()); put("options_json", optionsJson)
        })
    }

    fun updateJob(id: Long, status: JobStatus, reportJson: String? = null) = transaction {
        val cv = ContentValues().apply {
            put("status", status.name)
            if (reportJson != null) put("report_json", reportJson)
            if (status == JobStatus.DONE || status == JobStatus.FAILED || status == JobStatus.CANCELLED) put("finished_at", System.currentTimeMillis())
        }
        db.update("transfer_job", cv, "id=?", arrayOf(id.toString()))
    }

    fun deleteJob(id: Long) = transaction { db.delete("transfer_job", "id=?", arrayOf(id.toString())) }

    private fun readJob(c: Cursor) = TransferJob(
        c.getLong(0), c.getString(1), c.getString(2), JobStatus.valueOf(c.getString(3)), c.getLong(4),
        if (c.isNull(5)) null else c.getLong(5), c.getString(6), c.getStringOrNull(7),
    )

    private val jobCols = "id, source, destination, status, created_at, finished_at, options_json, report_json"

    fun jobs(): Flow<List<TransferJob>> = observe {
        db.rawQuery("SELECT $jobCols FROM transfer_job ORDER BY created_at DESC", null).use { c -> buildList { while (c.moveToNext()) add(readJob(c)) } }
    }

    fun job(id: Long): TransferJob? = db.rawQuery("SELECT $jobCols FROM transfer_job WHERE id=?", arrayOf(id.toString())).use { if (it.moveToFirst()) readJob(it) else null }

    fun addItems(jobId: Long, items: List<TransferItem>) = transaction {
        items.forEach { i ->
            db.insertOrThrow("transfer_item", null, ContentValues().apply {
                put("job_id", jobId); put("source_key", i.sourceKey); put("kind", i.kind); put("title", i.title); put("artists", i.artists)
                put("status", i.status.name); put("video_id", i.videoId); put("score", i.score); put("error", i.error)
            })
        }
    }

    fun items(jobId: Long): List<TransferItem> =
        db.rawQuery("SELECT id, job_id, source_key, kind, title, artists, status, video_id, score, error FROM transfer_item WHERE job_id=? ORDER BY id", arrayOf(jobId.toString()))
            .use { c ->
                buildList {
                    while (c.moveToNext()) add(TransferItem(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5),
                        ItemStatus.valueOf(c.getString(6)), c.getStringOrNull(7), if (c.isNull(8)) null else c.getDouble(8), c.getStringOrNull(9)))
                }
            }

    fun setItemStatus(itemId: Long, status: ItemStatus, videoId: String? = null, error: String? = null) = transaction {
        db.execSQL("UPDATE transfer_item SET status=?, video_id=COALESCE(?, video_id), error=? WHERE id=?", arrayOf<Any?>(status.name, videoId, error, itemId))
    }
}

private fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
