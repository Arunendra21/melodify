package app.melodify.playback

import androidx.test.core.app.ApplicationProvider
import app.melodify.data.ArtistRef
import app.melodify.data.Song
import app.melodify.data.SongJson
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlaybackPiecesTest {
    private val song = Song("fsiPzT50ZiM", "Tum Hi Ho", listOf(ArtistRef("Arijit Singh", "UC1"), ArtistRef("Mithoon")),
        album = "Aashiqui 2", albumId = "MPREb_x", durationS = 262, thumbnail = "https://lh3/x=w544", explicit = true)

    @Test fun songSurvivesTheTripThroughAMediaItem() {
        val item = MediaItems.of(song)
        assertEquals("fsiPzT50ZiM", item.mediaId)
        assertEquals("fsiPzT50ZiM", item.localConfiguration!!.customCacheKey)
        assertEquals("Arijit Singh, Mithoon", item.mediaMetadata.artist.toString())
        assertEquals(262_000L, item.mediaMetadata.durationMs)
        assertEquals(song, MediaItems.song(item))
    }

    @Test fun uriIsRestoredAfterCrossingToTheService() {
        val stripped = MediaItems.of(song).buildUpon().setUri(null as String?).build()
        val restored = MediaItems.restore(stripped)
        assertEquals("fsiPzT50ZiM", MediaItems.videoIdFrom(restored.localConfiguration!!.uri))
        assertEquals("fsiPzT50ZiM", restored.localConfiguration!!.customCacheKey)
    }

    @Test fun songJsonRoundTrip() {
        assertEquals(song, SongJson.fromJson(JSONObject(SongJson.toJson(song).toString())))
        val bare = Song("x", "X", emptyList())
        assertEquals(bare, SongJson.fromJson(SongJson.toJson(bare)))
    }

    @Test fun savedQueueLoadsAndBadFilesAreIgnored() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val f = File(ctx.filesDir, "queue.json")
        f.writeText(JSONObject().put("songs", SongJson.listToJson(listOf(song, song.copy(id = "b")))).put("index", 5)
            .put("position", 1234).put("shuffle", true).put("repeat", 2).toString())
        val q = QueueStore.load(ctx)!!
        assertEquals(listOf("fsiPzT50ZiM", "b"), q.songs.map { it.id })
        assertEquals(1, q.index)          // clamped into range
        assertEquals(1234L, q.positionMs)
        assertEquals(true, q.shuffle); assertEquals(2, q.repeatMode)
        f.writeText("{not json")
        assertNull(QueueStore.load(ctx))
    }
}
