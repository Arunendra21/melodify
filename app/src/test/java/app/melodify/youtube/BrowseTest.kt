package app.melodify.youtube

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseTest {
    private fun res(name: String) = JSONObject(javaClass.classLoader!!.getResource("yt/$name")!!.readText())

    @Test fun homeHasTitledShelvesAndContinuation() {
        val h = BrowseParser.home(res("home.json"))
        assertTrue(h.sections.size >= 2)
        assertEquals("Song mixes", h.sections[0].title)
        assertEquals(20, h.sections[0].items.size)
        assertEquals("SNUG MUSIC THAT FEELS LIKE A HUG", h.sections[1].strapline)
        assertTrue(h.sections.all { s -> s.items.all { it.title.isNotBlank() } })
        assertNotNull(h.continuation)
    }

    @Test fun albumHeaderTracksAndPlaylistId() {
        val a = BrowseParser.album("MPREb_E4GfUXfDfhy", res("album.json"))
        assertEquals("Aashiqui 2", a.title)
        assertEquals("Album", a.kind)
        assertEquals(2013, a.year)
        assertTrue(a.artists.map { it.name }.containsAll(listOf("Jeet Gannguli", "Mithoon")))
        assertTrue(a.playlistId!!.startsWith("OLAK5uy_"))
        val first = a.tracks.first()
        assertEquals("Tum Hi Ho", first.title)
        assertEquals("NUo8CKI34o4", first.id)
        assertEquals(262, first.durationS)
        assertEquals("Aashiqui 2", first.album); assertEquals("MPREb_E4GfUXfDfhy", first.albumId)
        assertNotNull(first.thumbnail)
        assertTrue(a.tracks.size >= 10)
        assertNotNull(a.stats)
    }

    @Test fun artistTopSongsAndSections() {
        val a = BrowseParser.artist("UCCTN01plFzn4npREHKT2_9Q", res("artist.json"))
        assertEquals("Pritam", a.name)
        assertNotNull(a.thumbnail)
        assertEquals(5, a.topSongs.size)
        assertTrue(a.topSongsBrowseId!!.startsWith("VL"))
        val titles = a.sections.map { it.title }
        assertTrue(titles.containsAll(listOf("Albums", "Singles & EPs", "Fans might also like")))
        assertTrue(a.sections.first { it.title == "Albums" }.items.all { it is AlbumItem })
        assertTrue(a.sections.first { it.title == "Fans might also like" }.items.all { it is ArtistItem })
    }

    @Test fun playlistHeaderSongsAndPaging() {
        val p = BrowseParser.playlist("VLRDCLAK5uy_n9Fbdw7e6ap-98_A-8JYBmPv64v-Uaq1g", res("playlist.json"))
        assertEquals("Bollywood Hitlist", p.title)
        assertEquals(50, p.songs.size)
        assertNull(p.continuation)
        val big = BrowseParser.playlist("VLPLafSq5UblCNWzrBiEOwBeIdoU8AFXfTqp", res("playlist_big.json"))
        assertEquals(5, big.songs.size); assertNotNull(big.continuation)
        val (more, next) = BrowseParser.playlistContinuation(res("playlist_big_page2.json"))
        assertEquals(5, more.size); assertNotNull(next)
    }

    @Test fun upNextQueue() {
        val n = BrowseParser.next(res("next.json"))
        assertEquals(50, n.songs.size)
        val first = n.songs.first()
        assertEquals("fsiPzT50ZiM", first.id); assertEquals("Tum Hi Ho", first.title)
        assertEquals(listOf("Arijit Singh"), first.artists.map { it.name })
        assertEquals("Aashiqui 2", first.album); assertEquals(262, first.durationS)
        assertNotNull(n.continuation)
    }

    @Test fun clientRemembersVisitorIdForContinuations() = runTest {
        val seen = mutableListOf<String?>()
        var first = true
        val yt = YouTubeMusic(transport = { _, _, headers ->
            seen += headers["X-Goog-Visitor-Id"]
            if (first) { first = false; JSONObject(res("home.json").toString()).put("responseContext", JSONObject().put("visitorData", "VIS123")).toString() }
            else res("home.json").toString()
        })
        yt.home(); yt.homeMore("tok")
        assertEquals(listOf(null, "VIS123"), seen)
    }
}
