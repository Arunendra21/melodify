package app.melodify.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** Melodify's own library database. Plain SQLite with foreign keys on. */
class Database(context: Context, name: String? = "melodify.db") : SQLiteOpenHelper(context, name, null, VERSION) {

    override fun onConfigure(db: SQLiteDatabase) {
        db.setForeignKeyConstraintsEnabled(true)
        if (databaseName != null) db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        SCHEMA.forEach(db::execSQL)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Version 1 is the first schema. Future migrations go here, one step at a time.
    }

    companion object {
        const val VERSION = 1

        val SCHEMA = listOf(
            """CREATE TABLE song (
                id TEXT PRIMARY KEY, title TEXT NOT NULL, album TEXT, album_id TEXT, duration_s INTEGER,
                thumbnail TEXT, explicit INTEGER NOT NULL DEFAULT 0, is_video INTEGER NOT NULL DEFAULT 0,
                liked_at INTEGER, added_at INTEGER NOT NULL)""",
            "CREATE INDEX song_liked ON song(liked_at)",
            """CREATE TABLE artist (
                id TEXT PRIMARY KEY, name TEXT NOT NULL, thumbnail TEXT, followed_at INTEGER)""",
            """CREATE TABLE song_artist (
                song_id TEXT NOT NULL REFERENCES song(id) ON DELETE CASCADE,
                artist_id TEXT NOT NULL REFERENCES artist(id) ON DELETE CASCADE,
                position INTEGER NOT NULL, PRIMARY KEY(song_id, artist_id))""",
            "CREATE INDEX song_artist_artist ON song_artist(artist_id)",
            """CREATE TABLE album (
                id TEXT PRIMARY KEY, title TEXT NOT NULL, artist TEXT, year INTEGER, thumbnail TEXT, saved_at INTEGER)""",
            """CREATE TABLE playlist (
                id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT NOT NULL, description TEXT, thumbnail TEXT,
                created_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, source TEXT, source_id TEXT)""",
            "CREATE UNIQUE INDEX playlist_source ON playlist(source, source_id) WHERE source_id IS NOT NULL",
            """CREATE TABLE playlist_song (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                playlist_id INTEGER NOT NULL REFERENCES playlist(id) ON DELETE CASCADE,
                song_id TEXT NOT NULL REFERENCES song(id) ON DELETE CASCADE,
                position INTEGER NOT NULL)""",
            "CREATE INDEX playlist_song_pl ON playlist_song(playlist_id, position)",
            """CREATE TABLE play_event (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                song_id TEXT NOT NULL REFERENCES song(id) ON DELETE CASCADE,
                played_at INTEGER NOT NULL, listened_ms INTEGER NOT NULL)""",
            "CREATE INDEX play_event_time ON play_event(played_at)",
            "CREATE TABLE search_history (query TEXT PRIMARY KEY, searched_at INTEGER NOT NULL)",
            "CREATE TABLE lyrics (song_id TEXT PRIMARY KEY, synced TEXT, plain TEXT, fetched_at INTEGER NOT NULL)",
            """CREATE TABLE match (
                source_key TEXT PRIMARY KEY, options_json TEXT NOT NULL, chosen_video_id TEXT,
                decided_by TEXT, updated_at INTEGER NOT NULL)""",
            """CREATE TABLE transfer_job (
                id INTEGER PRIMARY KEY AUTOINCREMENT, source TEXT NOT NULL, destination TEXT NOT NULL,
                status TEXT NOT NULL, created_at INTEGER NOT NULL, finished_at INTEGER,
                options_json TEXT NOT NULL, report_json TEXT)""",
            """CREATE TABLE transfer_item (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                job_id INTEGER NOT NULL REFERENCES transfer_job(id) ON DELETE CASCADE,
                source_key TEXT NOT NULL, kind TEXT NOT NULL, title TEXT NOT NULL, artists TEXT NOT NULL,
                status TEXT NOT NULL, video_id TEXT, score REAL, error TEXT)""",
            "CREATE INDEX transfer_item_job ON transfer_item(job_id, status)",
        )
    }
}
