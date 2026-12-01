package app.melodify.youtube

import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtSearchTest {
    private fun res(name: String) = JSONObject(javaClass.classLoader!!.getResource("yt/$name")!!.readText())

    @Test fun fullSearchHasTopResultAndMixedItems() {
        val p = YtParser.searchPage(res("search_all.json"))
        val top = p.top as ArtistItem
        assertEquals("Arijit Singh", top.title)
        assertTrue(top.browseId.startsWith("UC"))
        assertTrue(p.topExtras.isNotEmpty())
        val kinds = p.items.map { it::class.simpleName }.toSet()
        assertTrue("kinds=$kinds", kinds.containsAll(setOf("SongItem", "AlbumItem", "ArtistItem", "PlaylistItem")))
        val judaai = p.items.filterIsInstance<SongItem>().first { it.title == "Judaai" }.song
        assertEquals(listOf("Sachin-Jigar", "Rekha Bhardwaj", "Arijit Singh"), judaai.artists.map { it.name })
        assertTrue(judaai.artists.all { it.id?.startsWith("UC") == true })
        val tuMil = p.items.filterIsInstance<SongItem>().first { it.title.startsWith("Tu Mil Jaaye") }.song
        assertTrue("unlinked artist kept: ${tuMil.artists}", tuMil.artists.any { it.name == "Ed Sheeran" && it.id == null })
        val album = p.items.filterIsInstance<AlbumItem>().first()
        assertTrue(album.browseId.startsWith("MPREb_"))
        assertEquals(2023, album.year)
        val pl = p.items.filterIsInstance<PlaylistItem>().first()
        assertTrue(pl.browseId.startsWith("VL")); assertEquals("50 songs", pl.countText); assertFalse(pl.playlistId.startsWith("VL"))
        assertTrue(p.items.all { it.thumbnail == null || it.thumbnail!!.startsWith("https://") })
    }

    @Test fun songsFilterWithDurationAlbumAndContinuation() {
        val p = YtParser.searchPage(res("search_songs_page1.json"), YtParser.Hint.SONG)
        assertEquals(20, p.items.size)
        val s = (p.items.first() as SongItem).song
        assertTrue(s.durationS!! > 30)
        assertNotNull(s.album); assertTrue(s.albumId!!.startsWith("MPREb_"))
        assertFalse(s.isVideo)
        assertNotNull(p.continuation)
        val p2 = YtParser.continuationPage(res("search_songs_page2.json"), YtParser.Hint.SONG)
        assertEquals(20, p2.items.size); assertNotNull(p2.continuation)
        // YouTube sometimes repeats a song across pages; the search screen drops repeats when appending.
        val seen = p.items.map { it.key }.toSet()
        assertTrue(p2.items.count { it.key !in seen } >= 15)
    }

    @Test fun albumsArtistsPlaylistsFilters() {
        val albums = YtParser.searchPage(res("search_albums.json")).items.filterIsInstance<AlbumItem>()
        assertEquals(18, albums.size)
        assertEquals("Aashiqui 2", albums[0].title)
        assertEquals(listOf("Jeet Gannguli", "Ankit Tiwari", "Mithoon"), albums[0].artists.map { it.name })
        assertEquals(2013, albums[0].year)
        val artists = YtParser.searchPage(res("search_artists.json")).items.filterIsInstance<ArtistItem>()
        assertEquals("Pritam", artists[0].title); assertEquals("549M monthly audience", artists[0].subtitle)
        val pls = YtParser.searchPage(res("search_playlists.json"))
        assertTrue(pls.items.all { it is PlaylistItem }); assertNotNull(pls.continuation)
        assertEquals("YouTube Music", (pls.items[0] as PlaylistItem).author)
    }

    @Test fun suggestionsQueriesAndItems() {
        val s = YtParser.suggestions(res("suggestions.json"))
        assertEquals("tum hi ho", s.queries.first())
        val first = s.items.first() as SongItem
        assertEquals("fsiPzT50ZiM", first.song.id)
        assertEquals(listOf("Arijit Singh"), first.song.artists.map { it.name })
    }

    @Test fun clientSendsRegionLanguageAndFilter() = runTest {
        var sentUrl = ""; var sent = JSONObject()
        val yt = YouTubeMusic(region = { "US" }, language = { "hi" }, transport = { url, body, _ ->
            sentUrl = url; sent = JSONObject(body); res("search_albums.json").toString()
        })
        val page = yt.search("aashiqui 2", SearchFilter.ALBUMS)
        assertTrue(sentUrl.startsWith("https://music.youtube.com/youtubei/v1/search"))
        assertEquals("US", sent.getJSONObject("context").getJSONObject("client").getString("gl"))
        assertEquals("hi", sent.getJSONObject("context").getJSONObject("client").getString("hl"))
        assertEquals(SearchFilter.ALBUMS.params, sent.getString("params"))
        assertEquals(18, page.items.size)
    }

    @Test fun thumbnailsAreUpscaled() {
        assertEquals("https://lh3.googleusercontent.com/x=w544-h544-l90-rj", YtParser.upscale("https://lh3.googleusercontent.com/x=w60-h60-l90-rj"))
        assertEquals("https://yt3.ggpht.com/y=s544", YtParser.upscale("https://yt3.ggpht.com/y=s120-c-k-c0x00ffffff-no-rj"))
    }
}
