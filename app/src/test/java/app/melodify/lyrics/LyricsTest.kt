package app.melodify.lyrics

import androidx.test.core.app.ApplicationProvider
import app.melodify.data.ArtistRef
import app.melodify.data.Database
import app.melodify.data.Library
import app.melodify.data.Song
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LyricsTest {
    private val song = Song("v1", "Kesariya (From \"Brahmastra\")", listOf(ArtistRef("Pritam")), album = "Brahmastra", durationS = 268)

    @Test fun parsesLrcWithMultipleStampsAndFractions() {
        val lines = Lrc.parse("[ar:Someone]\n[00:11.20] Hum tere bin\n[00:05.5][01:00.123]Chorus\n[00:15]\nnot a lyric")
        assertEquals(listOf(5_500L, 11_200L, 15_000L, 60_123L), lines.map { it.timeMs })
        assertEquals(listOf("Chorus", "Hum tere bin", "", "Chorus"), lines.map { it.text })
        assertEquals(-1, Lrc.indexAt(lines, 1000))
        assertEquals(1, Lrc.indexAt(lines, 12_000))
        assertEquals(3, Lrc.indexAt(lines, 999_999))
    }

    @Test fun searchFallbackPicksSyncedLyricsWithMatchingLength() = runTest {
        val lib = Library(Database(ApplicationProvider.getApplicationContext(), null))
        val urls = mutableListOf<String>()
        val results = JSONArray()
            .put(JSONObject().put("id", 1).put("duration", 257.0).put("syncedLyrics", "[00:01.00]wrong length").put("plainLyrics", "x"))
            .put(JSONObject().put("id", 2).put("duration", 268.0).put("syncedLyrics", JSONObject.NULL).put("plainLyrics", "plain only"))
            .put(JSONObject().put("id", 3).put("duration", 267.0).put("syncedLyrics", "[00:02.00] Kesariya tera").put("plainLyrics", "p"))
        val p = LyricsProvider(lib) { url ->
            urls += url
            if (url.contains("/get?")) JSONObject().put("code", 404).toString() else results.toString()
        }
        val l = p.lyrics(song) as Lyrics.Synced
        assertEquals("Kesariya tera", l.lines.single().text)
        assertTrue("feat/from part dropped from the query: ${urls[0]}", urls[0].contains("track_name=Kesariya&"))
        // Second time comes from the cache: no new requests.
        p.lyrics(song)
        assertEquals(2, urls.size)
    }

    @Test fun nothingFoundIsCachedAsNone() = runTest {
        val lib = Library(Database(ApplicationProvider.getApplicationContext(), null))
        var calls = 0
        val p = LyricsProvider(lib) { calls++; if (it.contains("/get?")) "{}" else "[]" }
        assertEquals(Lyrics.None, p.lyrics(song))
        assertEquals(Lyrics.None, p.lyrics(song))
        assertEquals(2, calls)
    }
}
