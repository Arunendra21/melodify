package app.melodify.formats

import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import app.melodify.data.ArtistRef
import app.melodify.data.Database
import app.melodify.data.Library
import app.melodify.data.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FormatsTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val songs = listOf(
        Song("fsiPzT50ZiM", "Tum Hi Ho", listOf(ArtistRef("Arijit Singh", "UC1")), album = "Aashiqui 2", durationS = 262, thumbnail = "t1"),
        Song("kesariya01", "Kesariya, \"Brahmastra\"", listOf(ArtistRef("Pritam"), ArtistRef("Arijit Singh")), durationS = 268),
    )

    @Test fun exportifyCsvWithQuotesAndDurations() {
        val csv = "﻿\"Track URI\",\"Track Name\",\"Artist Name(s)\",\"Album Name\",\"Duration (ms)\",\"ISRC\"\n" +
            "\"spotify:track:56z\",\"Tum Hi Ho\",\"Arijit Singh\",\"Aashiqui 2\",\"261800\",\"INS171300132\"\n" +
            "\"spotify:track:9xx\",\"Hello, \"\"World\"\"\",\"A, B\",\"\",\"200000\",\"\"\n"
        val lib = PlaylistFiles.read("Road_Trip.csv", csv)
        val p = lib.playlists.single()
        assertEquals("Road Trip", p.name)
        assertEquals(262, p.tracks[0].durationS); assertEquals("56z", p.tracks[0].spotifyId); assertEquals("INS171300132", p.tracks[0].isrc)
        assertEquals("Hello, \"World\"", p.tracks[1].title); assertEquals(listOf("A", "B"), p.tracks[1].artists)
        assertTrue(PlaylistFiles.read("Liked_Songs.csv", csv).liked.size == 2)
    }

    @Test fun m3uAndJspfRoundTrip() {
        val m3u = PlaylistFiles.write(PlaylistFiles.Format.M3U, "Mix", songs)
        val back = PlaylistFiles.read("Mix.m3u8", m3u).playlists.single().tracks
        assertEquals(listOf("Tum Hi Ho", "Kesariya, \"Brahmastra\""), back.map { it.title })
        assertEquals(listOf("Pritam", "Arijit Singh"), back[1].artists); assertEquals(262, back[0].durationS)
        val jspf = PlaylistFiles.write(PlaylistFiles.Format.JSPF, "Evening", songs)
        val j = PlaylistFiles.read("x.jspf", jspf).playlists.single()
        assertEquals("Evening", j.name); assertEquals("Aashiqui 2", j.tracks[0].album); assertEquals(268, j.tracks[1].durationS)
        val csv = PlaylistFiles.write(PlaylistFiles.Format.CSV, "c", songs)
        assertEquals("Kesariya, \"Brahmastra\"", PlaylistFiles.read("c.csv", csv).playlists.single().tracks[1].title)
    }

    @Test(expected = IllegalArgumentException::class) fun emptyFileIsRejected() { PlaylistFiles.read("x.csv", "Track Name,Artist\n") }

    private fun fixture(): File = File.createTempFile("meld", ".backup").also { f ->
        javaClass.classLoader!!.getResourceAsStream("Meld_test.backup").use { i -> f.outputStream().use { i.copyTo(it) } }
    }

    @Test fun meldExportMergesAndReadsBack() = runTest {
        val out = ByteArrayOutputStream()
        val r = MeldFormat.export(ctx, fixture(), songs, listOf("Road Trip" to songs.reversed()), out)
        assertEquals(2, r.likedAdded); assertEquals(1, r.playlists)
        val merged = File.createTempFile("merged", ".backup").apply { writeBytes(out.toByteArray()) }
        ZipFile(merged).use { z -> assertTrue(z.getEntry("settings.preferences_pb") != null) }   // Meld settings kept
        val meld = MeldFormat.read(ctx, merged)
        assertTrue(meld.liked.map { it.id }.containsAll(listOf("fsiPzT50ZiM", "kesariya01", "J7p4bzqLvCw")))
        assertEquals(listOf("kesariya01", "fsiPzT50ZiM"), meld.playlists.single { it.first == "Road Trip" }.second.map { it.id })
        // Meld's library only lists playlists with bookmarkedAt; check the raw row.
        val dir = File(ctx.cacheDir, "check").apply { mkdirs() }
        ZipFile(merged).use { z -> z.getInputStream(z.getEntry("song.db")).use { i -> File(dir, "song.db").outputStream().use { i.copyTo(it) } } }
        SQLiteDatabase.openDatabase(File(dir, "song.db").path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            assertEquals(1, db.rawQuery("SELECT count(*) FROM playlist WHERE bookmarkedAt IS NOT NULL", null).use { it.moveToFirst(); it.getInt(0) })
            assertEquals("ok", db.rawQuery("PRAGMA integrity_check", null).use { it.moveToFirst(); it.getString(0) })
        }
    }

    @Test fun meldFreshExportAndImportIntoMelodify() = runTest {
        val out = ByteArrayOutputStream()
        MeldFormat.export(ctx, null, songs, listOf("Gym" to songs), out)
        val f = File.createTempFile("fresh", ".backup").apply { writeBytes(out.toByteArray()) }
        val meld = MeldFormat.read(ctx, f)
        val lib = Library(Database(ctx, null))
        val r1 = MeldFormat.importInto(lib, meld)
        assertEquals(2, r1.likedAdded); assertEquals(1, r1.playlists)
        val r2 = MeldFormat.importInto(lib, meld)
        assertEquals(0, r2.likedAdded); assertEquals(2, r2.likedAlready)
        assertEquals(1, lib.playlists().first().size)                       // re-import updates, no duplicate
        assertEquals("Gym", lib.playlists().first().single().name)
    }

    @Test fun melodifyBackupRestoresLibrary() = runTest {
        val db = Database(ctx)
        val lib = Library(db)
        lib.setLiked(songs[0], true)
        val out = ByteArrayOutputStream()
        LibraryBackup.export(ctx, db, out)
        lib.setLiked(songs[0], false)
        lib.setLiked(songs[1], true)
        LibraryBackup.restore(ctx, db, ByteArrayInputStream(out.toByteArray()))
        val reopened = Library(Database(ctx))
        assertEquals(listOf("fsiPzT50ZiM"), reopened.likedSongs().first().map { it.id })
    }
}
