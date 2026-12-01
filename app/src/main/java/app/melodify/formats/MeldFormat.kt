package app.melodify.formats

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import app.melodify.data.ArtistRef
import app.melodify.data.Library
import app.melodify.data.Song
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Meld backups (a zip with Meld's `song.db`). Meld stores YouTube video ids, so importing needs
 * no matching. Exporting writes Melodify's liked songs and playlists into a Meld backup the user
 * restores in Meld (Settings > Backup & restore > Restore).
 */
object MeldFormat {
    const val DB = "song.db"
    private const val ID_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz"

    data class MeldLibrary(val liked: List<Song>, val playlists: List<Pair<String, List<Song>>>)
    data class ImportResult(val likedAdded: Int, val likedAlready: Int, val playlists: Int, val songs: Int)
    data class ExportResult(val likedAdded: Int, val playlists: Int, val songs: Int)

    class NotMeld(message: String) : Exception(message)

    private fun unpack(ctx: Context, backup: File): Triple<File, List<Pair<String, ByteArray>>, Boolean> {
        val dir = File(ctx.cacheDir, "meld").apply { deleteRecursively(); mkdirs() }
        val keep = mutableListOf<Pair<String, ByteArray>>()
        var found = false
        ZipInputStream(backup.inputStream().buffered()).use { z ->
            generateSequence { z.nextEntry }.forEach { e ->
                val bytes = z.readBytes()
                when (e.name) {
                    DB -> { File(dir, DB).writeBytes(bytes); found = true }
                    "$DB-wal", "$DB-shm" -> File(dir, e.name).writeBytes(bytes)
                    else -> keep += e.name to bytes
                }
            }
        }
        return Triple(File(dir, DB), keep, found)
    }

    private fun songs(db: SQLiteDatabase, where: String, args: Array<String>, order: String): List<Song> =
        db.rawQuery("""SELECT s.id, s.title, s.duration, s.thumbnailUrl, s.albumId, s.albumName, s.explicit, s.isVideo,
            (SELECT group_concat(a.name, char(31)) FROM (SELECT a.name FROM song_artist_map m JOIN artist a ON a.id=m.artistId WHERE m.songId=s.id ORDER BY m.position) a),
            (SELECT group_concat(a.id, char(31)) FROM (SELECT a.id FROM song_artist_map m JOIN artist a ON a.id=m.artistId WHERE m.songId=s.id ORDER BY m.position) a)
            FROM song s $where $order""", args).use { c ->
            buildList {
                while (c.moveToNext()) {
                    val names = c.getString(8)?.split('\u001f').orEmpty(); val ids = c.getString(9)?.split('\u001f').orEmpty()
                    add(Song(c.getString(0), c.getString(1), names.mapIndexed { i, n -> ArtistRef(n, ids.getOrNull(i)?.takeIf { it.startsWith("UC") }) },
                        album = c.getString(5), albumId = c.getString(4), durationS = c.getInt(2).takeIf { it > 0 },
                        thumbnail = c.getString(3), explicit = c.getInt(6) == 1, isVideo = c.getInt(7) == 1))
                }
            }
        }

    /** Reads liked songs and local playlists from a Meld backup. */
    fun read(ctx: Context, backup: File): MeldLibrary {
        val (dbFile, _, found) = unpack(ctx, backup)
        if (!found) throw NotMeld("That file isn't a Meld backup. In Meld use Settings → Backup & restore → Backup.")
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
        try {
            val liked = songs(db, "WHERE s.liked = 1", emptyArray(), "ORDER BY s.likedDate DESC")
            val playlists = db.rawQuery("SELECT id, name FROM playlist ORDER BY name COLLATE NOCASE", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) }
            }.map { (id, name) ->
                val order = db.rawQuery("SELECT songId FROM playlist_song_map WHERE playlistId=? ORDER BY position", arrayOf(id))
                    .use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
                val byId = if (order.isEmpty()) emptyMap() else songs(db, "WHERE s.id IN (${order.distinct().joinToString(",") { "?" }})", order.distinct().toTypedArray(), "").associateBy { it.id }
                name to order.mapNotNull { byId[it] }
            }.filter { it.second.isNotEmpty() }
            return MeldLibrary(liked, playlists)
        } finally { db.close() }
    }

    /** Copies a Meld library straight into Melodify. Playlists keep their names; re-importing updates them. */
    fun importInto(library: Library, meld: MeldLibrary): ImportResult = library.transaction {
        val now = System.currentTimeMillis()
        var added = 0; var already = 0
        meld.liked.forEachIndexed { i, s -> if (library.likeIfNot(s, now - i * 1000L)) added++ else already++ }
        meld.playlists.forEach { (name, songs) ->
            val id = library.playlistBySource("meld", name) ?: library.createPlaylist(name, null, "meld", name)
            library.replacePlaylistSongs(id, songs)
        }
        ImportResult(added, already, meld.playlists.size, (meld.liked + meld.playlists.flatMap { it.second }).distinctBy { it.id }.size)
    }

    private fun localId(prefix: String, seed: String): String {
        val h = MessageDigest.getInstance("SHA-256").digest(("melodify:$seed").toByteArray())
        return prefix + (0 until 8).map { ID_CHARS[(h[it].toInt() and 0xFF) % ID_CHARS.length] }.joinToString("")
    }

    /**
     * Writes liked songs and playlists into a Meld backup. With [base] (a backup made in Meld) everything
     * already in Meld is kept; without it a fresh Meld database is created (restoring it keeps Meld's settings).
     */
    fun export(ctx: Context, base: File?, liked: List<Song>, playlists: List<Pair<String, List<Song>>>, out: OutputStream): ExportResult {
        val (dbFile, keep, found) = if (base != null) unpack(ctx, base) else Triple(File(ctx.cacheDir, "meld").apply { deleteRecursively(); mkdirs() }.resolve(DB), emptyList(), false)
        if (base != null && !found) throw NotMeld("That file isn't a Meld backup.")
        val db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING)
        var likedAdded = 0; var inserted = 0
        try {
            if (base == null) createSchema(ctx, db)
            val now = System.currentTimeMillis()
            fun ensure(s: Song) {
                if (db.rawQuery("SELECT 1 FROM song WHERE id=?", arrayOf(s.id)).use { it.moveToFirst() }) return
                db.execSQL("INSERT INTO song (id, title, duration, thumbnailUrl, albumId, albumName, explicit, liked, totalPlayTime, isVideo) VALUES (?,?,?,?,?,?,?,0,0,?)",
                    arrayOf<Any?>(s.id, s.title, s.durationS ?: -1, s.thumbnail, s.albumId, s.album, if (s.explicit) 1 else 0, if (s.isVideo) 1 else 0))
                s.artists.forEachIndexed { i, a ->
                    val aid = a.id?.takeIf { it.startsWith("UC") } ?: localId("LA", a.name.lowercase())
                    db.execSQL("INSERT OR IGNORE INTO artist (id, name, channelId, lastUpdateTime) VALUES (?,?,?,?)", arrayOf<Any?>(aid, a.name, aid.takeIf { it.startsWith("UC") }, now))
                    db.execSQL("INSERT OR IGNORE INTO song_artist_map (songId, artistId, position) VALUES (?,?,?)", arrayOf<Any>(s.id, aid, i))
                }
                inserted++
            }
            db.setForeignKeyConstraintsEnabled(true)
            db.beginTransaction()
            try {
                liked.forEachIndexed { i, s ->
                    ensure(s)
                    val wasLiked = db.rawQuery("SELECT liked FROM song WHERE id=?", arrayOf(s.id)).use { it.moveToFirst() && it.getInt(0) == 1 }
                    if (!wasLiked) {
                        val at = now - i * 1000L
                        db.execSQL("UPDATE song SET liked=1, likedDate=?, inLibrary=COALESCE(inLibrary, ?) WHERE id=?", arrayOf<Any>(at, at, s.id)); likedAdded++
                    }
                }
                playlists.forEach { (name, songs) ->
                    val pid = localId("LP", "playlist:$name")
                    if (db.rawQuery("SELECT 1 FROM playlist WHERE id=?", arrayOf(pid)).use { it.moveToFirst() }) {
                        db.execSQL("DELETE FROM playlist_song_map WHERE playlistId=?", arrayOf(pid))
                        db.execSQL("UPDATE playlist SET name=?, lastUpdateTime=?, bookmarkedAt=COALESCE(bookmarkedAt, ?) WHERE id=?", arrayOf<Any>(name, now, now, pid))
                    } else {
                        // bookmarkedAt must be set: Meld's Library only lists playlists that have it.
                        db.execSQL("INSERT INTO playlist (id, name, browseId, createdAt, lastUpdateTime, isEditable, bookmarkedAt) VALUES (?,?,NULL,?,?,1,?)", arrayOf<Any>(pid, name, now, now, now))
                    }
                    songs.forEachIndexed { i, s -> ensure(s); db.execSQL("INSERT INTO playlist_song_map (playlistId, songId, position) VALUES (?,?,?)", arrayOf<Any>(pid, s.id, i)) }
                    db.execSQL("UPDATE playlist SET thumbnailUrl=COALESCE(thumbnailUrl, ?) WHERE id=?", arrayOf<Any?>(songs.firstOrNull()?.thumbnail, pid))
                }
                db.setTransactionSuccessful()
            } finally { db.endTransaction() }
            val ok = db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst(); it.getString(0) }
            val fk = db.rawQuery("PRAGMA foreign_key_check", null).use { it.count }
            if (ok != "ok" || fk > 0) throw IllegalStateException("Database check failed; nothing was saved.")
            db.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        } finally { db.close() }
        ZipOutputStream(out.buffered()).use { z ->
            keep.forEach { (n, b) -> z.putNextEntry(ZipEntry(n)); z.write(b); z.closeEntry() }
            z.putNextEntry(ZipEntry(DB)); dbFile.inputStream().use { it.copyTo(z) }; z.closeEntry()
        }
        return ExportResult(likedAdded, playlists.size, inserted)
    }

    private fun createSchema(ctx: Context, db: SQLiteDatabase) {
        val d = JSONObject(ctx.assets.open("meld_schema_41.json").bufferedReader().readText()).getJSONObject("database")
        val entities = d.getJSONArray("entities")
        for (i in 0 until entities.length()) {
            val e = entities.getJSONObject(i); val name = e.getString("tableName")
            db.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", name))
            e.optJSONArray("indices")?.let { ix -> for (k in 0 until ix.length()) db.execSQL(ix.getJSONObject(k).getString("createSql").replace("\${TABLE_NAME}", name)) }
        }
        d.optJSONArray("views")?.let { v -> for (i in 0 until v.length()) v.getJSONObject(i).let { db.execSQL(it.getString("createSql").replace("\${VIEW_NAME}", it.getString("viewName"))) } }
        val setup = d.getJSONArray("setupQueries"); for (i in 0 until setup.length()) db.execSQL(setup.getString(i))
        db.version = d.getInt("version")
    }
}
