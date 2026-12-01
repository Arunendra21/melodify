package app.melodify.data

import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LibraryTest {
    private lateinit var lib: Library

    private fun song(id: String, title: String = "Song $id", vararg artists: String) =
        Song(id, title, (if (artists.isEmpty()) arrayOf("Artist $id") else artists).map { ArtistRef(it, "UC_$it") }, album = "Album", thumbnail = "t/$id", durationS = 200)

    @Before fun setUp() {
        lib = Library(Database(ApplicationProvider.getApplicationContext(), null)) // in-memory
    }

    @Test fun likesAreOrderedNewestFirstAndKeepArtists() = runTest {
        lib.setLiked(song("a", "A", "Arijit Singh", "Pritam"), true, at = 1000)
        lib.setLiked(song("b"), true, at = 2000)
        val liked = lib.likedSongs().first()
        assertEquals(listOf("b", "a"), liked.map { it.id })
        assertEquals(listOf("Arijit Singh", "Pritam"), liked[1].artists.map { it.name })
        assertEquals("UC_Pritam", liked[1].artists[1].id)
        lib.setLiked(song("a"), false)
        assertEquals(listOf("b"), lib.likedSongs().first().map { it.id })
    }

    @Test fun likeIfNotKeepsTheOriginalDate() {
        lib.setLiked(song("a"), true, at = 5)
        assertFalse(lib.transaction { lib.likeIfNot(song("a"), 99) })
        assertEquals(5L, lib.song("a")!!.likedAt)
        assertTrue(lib.transaction { lib.likeIfNot(song("c"), 99) })
    }

    @Test fun upsertKeepsLikeAndFillsMissingFields() {
        lib.setLiked(song("a"), true, at = 7)
        lib.saveSong(Song("a", "A (new title)", listOf(ArtistRef("X"))))
        val s = lib.song("a")!!
        assertEquals("A (new title)", s.title)
        assertEquals(7L, s.likedAt)
        assertEquals("t/a", s.thumbnail)      // not wiped by a partial update
        assertEquals(listOf("X"), s.artists.map { it.name })
        assertNull(s.artists[0].id)            // name-only artist keeps no fake id
    }

    @Test fun playlistOrderMoveRemoveAndDuplicates() = runTest {
        val id = lib.createPlaylist("Road Trip")
        assertEquals(3, lib.addToPlaylist(id, listOf(song("1"), song("2"), song("3"))))
        assertEquals(0, lib.addToPlaylist(id, listOf(song("2"))))            // duplicate skipped
        assertEquals(1, lib.addToPlaylist(id, listOf(song("2")), skipDuplicates = false))
        lib.movePlaylistSong(id, 0, 2)
        assertEquals(listOf("2", "3", "1", "2"), lib.playlistSongs(id).first().map { it.id })
        lib.removeFromPlaylist(id, 3)
        assertEquals(listOf("2", "3", "1"), lib.playlistSongs(id).first().map { it.id })
        val summary = lib.playlists().first().single()
        assertEquals(3, summary.songCount)
        assertEquals(listOf("t/2", "t/3", "t/1"), summary.thumbnails)
        lib.renamePlaylist(id, "  Drive  ")
        assertEquals("Drive", lib.playlists().first().single().name)
        lib.deletePlaylist(id)
        assertTrue(lib.playlists().first().isEmpty())
    }

    @Test fun reimportedPlaylistIsFoundBySourceAndReplaced() = runTest {
        val id = lib.createPlaylist("Gym", source = "spotify", sourceId = "37i9")
        lib.transaction { lib.replacePlaylistSongs(id, listOf(song("1"), song("2"))) }
        assertEquals(id, lib.playlistBySource("spotify", "37i9"))
        lib.transaction { lib.replacePlaylistSongs(id, listOf(song("3"))) }
        assertEquals(listOf("3"), lib.playlistSongs(id).first().map { it.id })
        assertNull(lib.playlistBySource("spotify", "other"))
    }

    @Test fun historyAndStats() = runTest {
        lib.recordPlay(song("a", "A", "Queen"), 180_000, at = 10)
        lib.recordPlay(song("b", "B", "Queen"), 60_000, at = 20)
        lib.recordPlay(song("a", "A", "Queen"), 120_000, at = 30)
        assertEquals(listOf("a", "b"), lib.history().first().map { it.first.id })
        val top = lib.topSongs(0).first()
        assertEquals("a", top[0].song.id); assertEquals(2, top[0].plays); assertEquals(300_000L, top[0].listenedMs)
        assertEquals(listOf("Queen" to 3), lib.topArtists(0).first())
        assertEquals(3 to 360_000L, lib.listeningTotals(0).first())
        assertEquals(1, lib.listeningTotals(25).first().first)
    }

    @Test fun albumsArtistsSearchAndLyrics() = runTest {
        lib.setAlbumSaved(SavedAlbum("MPREb_1", "After Hours", "The Weeknd", 2020, null, 0), true)
        assertTrue(lib.isAlbumSaved("MPREb_1").first())
        lib.setArtistFollowed("UC1", "The Weeknd", null, true)
        assertEquals(listOf("The Weeknd"), lib.followedArtists().first().map { it.name })
        lib.addSearch("tum hi ho"); lib.addSearch("kesariya"); lib.addSearch("tum hi ho")
        assertEquals(listOf("tum hi ho", "kesariya"), lib.recentSearches().first())
        lib.saveLyrics(LyricsEntry("a", "[00:01.00] hi", null, 1))
        assertEquals("[00:01.00] hi", lib.lyrics("a")!!.synced)
    }

    @Test fun transferJobsAndItems() = runTest {
        val job = lib.createJob("spotify", "melodify", "{}")
        lib.addItems(job, listOf(TransferItem(0, job, "sp:1", "liked", "T", "A", ItemStatus.PENDING, null, null, null)))
        val item = lib.items(job).single()
        lib.setItemStatus(item.id, ItemStatus.TRANSFERRED, videoId = "vid")
        assertEquals(ItemStatus.TRANSFERRED, lib.items(job).single().status)
        lib.updateJob(job, JobStatus.DONE, "{\"ok\":1}")
        val j = lib.jobs().first().single()
        assertEquals(JobStatus.DONE, j.status); assertTrue(j.finishedAt != null)
        lib.deleteJob(job)
        assertTrue(lib.items(job).isEmpty())   // cascade
    }

    @Test fun matchCache() {
        lib.saveMatch("sp:1", "[]")
        lib.chooseMatch("sp:1", "vid")
        assertEquals("[]" to "vid", lib.matchOptions("sp:1"))
    }
}
