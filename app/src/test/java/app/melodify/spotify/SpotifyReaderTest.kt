package app.melodify.spotify

import app.melodify.transfer.SourceLibrary
import app.melodify.transfer.SourcePlaylist
import app.melodify.transfer.SourceTrack
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SpotifyReaderTest {
    @Test fun parsesTracksAndSkipsEpisodes() {
        val d = JSONObject("""{"__typename":"Track","name":"Tum Hi Ho","artists":{"items":[{"uri":"spotify:artist:x","profile":{"name":"Arijit Singh"}}]},
            "albumOfTrack":{"name":"Aashiqui 2","uri":"spotify:album:y"},"duration":{"totalMilliseconds":262000}}""")
        assertEquals(SourceTrack("Tum Hi Ho", listOf("Arijit Singh"), "Aashiqui 2", 262, "56zZ48jdyY2oDXHVnwg5Di"),
            Spotify.parseTrack(d, "spotify:track:56zZ48jdyY2oDXHVnwg5Di"))
        assertNull(Spotify.parseTrack(JSONObject("""{"__typename":"Episode","name":"x"}"""), null))
        assertEquals("tx:local song|me", Spotify.parseTrack(JSONObject("""{"__typename":"LocalTrack","name":"Local Song","artists":{"items":[{"profile":{"name":"Me"}}]}}"""), "spotify:local:abc")!!.key)
    }

    @Test fun libraryRoundTripAndUniqueTracks() {
        val a = SourceTrack("A", listOf("X"), spotifyId = "1"); val b = SourceTrack("B", listOf("Y"), spotifyId = "2")
        val lib = SourceLibrary("spotify", listOf(a), listOf(SourcePlaylist("p1", "Road", "me", null, mutableListOf(a, b)), SourcePlaylist("p2", "Skip", null, null, mutableListOf(SourceTrack("C", listOf("Z"))))))
        val back = SourceLibrary.fromJson(JSONObject(lib.toJson().toString()))
        assertEquals(lib.liked, back.liked); assertEquals(lib.playlists, back.playlists)
        assertEquals(listOf("sp:1", "sp:2"), lib.uniqueTracks(true, setOf("p1")).keys.toList())
        assertEquals(listOf("sp:1", "sp:2"), lib.uniqueTracks(false, setOf("p1")).keys.toList())
    }

    @Test fun readsMeldLoginFromBackupSettings() {
        fun ByteArrayOutputStream.varint(v: Int) { var x = v; while (x >= 0x80) { write((x and 0x7F) or 0x80); x = x ushr 7 }; write(x) }
        fun ByteArrayOutputStream.field(tag: Int, bytes: ByteArray) { varint(tag); varint(bytes.size); write(bytes) }
        fun msg(f: ByteArrayOutputStream.() -> Unit) = ByteArrayOutputStream().apply(f).toByteArray()
        fun entry(k: String, v: String) = msg { field(0x0A, msg { field(0x0A, k.toByteArray()); field(0x12, msg { field(0x2A, v.toByteArray()) }) }) }
        val settings = entry("spotifySpDc", "AQ-cookie") + entry("spotifyUsername", "listener")
        val f = File.createTempFile("meld", ".backup")
        ZipOutputStream(f.outputStream()).use { z -> z.putNextEntry(ZipEntry("settings.preferences_pb")); z.write(settings); z.closeEntry() }
        assertEquals(SpotifySession.MeldLogin("AQ-cookie", null, "listener"), SpotifySession.meldLogin(f))
        val empty = File.createTempFile("meld", ".backup")
        ZipOutputStream(empty.outputStream()).use { z -> z.putNextEntry(ZipEntry("song.db")); z.write(byteArrayOf(1)); z.closeEntry() }
        assertNull(SpotifySession.meldLogin(empty))
    }
}
