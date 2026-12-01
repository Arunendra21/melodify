package app.melodify.formats

import android.content.Context
import app.melodify.data.Database
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Full Melodify backup: the library database and preferences in one zip. Restore replaces both. */
object LibraryBackup {
    private const val DB_ENTRY = "melodify.db"
    private const val PREFS_ENTRY = "settings.xml"
    private const val MARKER = "melodify-backup.txt"

    fun export(ctx: Context, database: Database, out: OutputStream) {
        database.writableDatabase.rawQuery("PRAGMA wal_checkpoint(TRUNCATE)", null).use { it.moveToFirst() }
        val dbFile = ctx.getDatabasePath("melodify.db")
        val prefs = File(ctx.applicationInfo.dataDir, "shared_prefs/melodify.xml")
        ZipOutputStream(out.buffered()).use { z ->
            z.putNextEntry(ZipEntry(MARKER)); z.write("Melodify backup, database version ${Database.VERSION}\n".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry(DB_ENTRY)); dbFile.inputStream().use { it.copyTo(z) }; z.closeEntry()
            if (prefs.exists()) { z.putNextEntry(ZipEntry(PREFS_ENTRY)); prefs.inputStream().use { it.copyTo(z) }; z.closeEntry() }
        }
    }

    /** Restores a backup. The app must restart afterwards so every screen reads the restored data. */
    fun restore(ctx: Context, database: Database, input: InputStream) {
        val staged = File(ctx.cacheDir, "restore.db")
        var prefs: ByteArray? = null
        var marker = false
        ZipInputStream(input.buffered()).use { z ->
            generateSequence { z.nextEntry }.forEach { e ->
                when (e.name) {
                    MARKER -> { marker = true; z.readBytes() }
                    DB_ENTRY -> staged.outputStream().use { z.copyTo(it) }
                    PREFS_ENTRY -> prefs = z.readBytes()
                    else -> z.readBytes()
                }
            }
        }
        if (!marker || !staged.exists()) throw IllegalArgumentException("That file isn't a Melodify backup.")
        database.close()
        val target = ctx.getDatabasePath("melodify.db")
        File(target.path + "-wal").delete(); File(target.path + "-shm").delete()
        staged.copyTo(target, overwrite = true)
        staged.delete()
        prefs?.let { File(ctx.applicationInfo.dataDir, "shared_prefs/melodify.xml").writeBytes(it) }
    }
}
