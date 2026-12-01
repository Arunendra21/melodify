package app.melodify.transfer

import androidx.test.core.app.ApplicationProvider
import app.melodify.data.ArtistRef
import app.melodify.data.Database
import app.melodify.data.ItemStatus
import app.melodify.data.JobStatus
import app.melodify.data.Library
import app.melodify.data.Song
import app.melodify.youtube.SearchFilter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TransferEngineTest {
    private lateinit var lib: Library
    private val searches = mutableListOf<String>()
    private var failSearch = false

    private fun yt(id: String, title: String, artist: String, dur: Int, album: String? = null, video: Boolean = false) =
        Song(id, title, listOf(ArtistRef(artist, "UC_$artist")), album = album, durationS = dur, isVideo = video)

    /** A tiny fake YouTube Music: query text -> results. */
    private val catalog = mapOf(
        "Tum Hi Ho Arijit Singh" to listOf(yt("tumhiho", "Tum Hi Ho", "Arijit Singh", 262, "Aashiqui 2")),
        "Hotel California Eagles" to listOf(yt("tribute", "Hotel California", "Eagles Experience", 390)),
        "Layla Eric Clapton" to listOf(yt("laylalive", "Layla", "Eric Clapton", 292)),   // 11 s longer: probably another recording
        "Kesariya Pritam" to listOf(yt("kesariya", "Kesariya (From \"Brahmastra\")", "Arijit Singh", 268).copy(artists = listOf(ArtistRef("Arijit Singh"), ArtistRef("Pritam")))),
        "Hotel California" to listOf(yt("eagles", "Hotel California", "Eagles", 391, "Hotel California")),
    )

    private fun engine() = TransferEngine(lib, search = { q, f ->
        if (failSearch) throw java.io.IOException("offline")
        searches += "$q|$f"
        if (f == SearchFilter.VIDEOS) emptyList() else catalog[q].orEmpty()
    }, pauseMs = 0)

    private val tumHiHo = SourceTrack("Tum Hi Ho", listOf("Arijit Singh"), "Aashiqui 2", 262, "s1")
    private val hotel = SourceTrack("Hotel California - 2013 Remaster", listOf("Eagles"), "Hotel California (2013 Remaster)", 391, "s2")
    private val layla = SourceTrack("Layla", listOf("Eric Clapton"), null, 281, "s3")
    private val kesariya = SourceTrack("Kesariya", listOf("Pritam"), "Brahmastra", 268, "s4")
    private val source = SourceLibrary("spotify", liked = listOf(kesariya, tumHiHo, hotel),
        playlists = listOf(SourcePlaylist("pl1", "Road Trip", "me", "for the car", mutableListOf(layla, tumHiHo, kesariya))))
    private val all = TransferOptions(includeLiked = true, playlistIds = setOf("pl1"), autoAcceptPossible = false)

    @Before fun setUp() { lib = Library(Database(ApplicationProvider.getApplicationContext(), null)) }

    @Test fun fullTransferWithReviewThenWrite() = runTest {
        val e = engine()
        val job = e.run(source, all)
        val review = e.phase.value as TransferPhase.Review
        assertEquals(listOf("s3"), review.uncertain.map { it.first.spotifyId })        // length differs: the user decides
        assertEquals(2, review.matched); assertEquals(4, review.total)                   // tribute band never auto-accepted

        e.write(job, source, all, accepted = mapOf(review.uncertain[0].first.key to review.uncertain[0].second.best!!.song))
        val done = (e.phase.value as TransferPhase.Done).report
        assertEquals(2, done.likedAdded); assertEquals(1, done.likedMissing)
        assertEquals(listOf(PlaylistReport("Road Trip", 3, 3)), done.playlists)

        assertEquals(listOf("kesariya", "tumhiho"), lib.likedSongs().first().map { it.id })   // Spotify order kept
        val pid = lib.playlistBySource("spotify", "pl1")!!
        assertEquals(listOf("laylalive", "tumhiho", "kesariya"), lib.playlistSongs(pid).first().map { it.id })
        assertEquals("for the car", lib.playlists().first().single().description)
        assertEquals(JobStatus.DONE, lib.job(job)!!.status)
        val items = lib.items(job)
        assertEquals(ItemStatus.NOT_FOUND, items.first { it.sourceKey == "sp:s2" }.status)
    }

    @Test fun runningAgainUsesTheCacheAndCreatesNoDuplicates() = runTest {
        val e = engine()
        val opts = all.copy(autoAcceptPossible = true)
        e.run(source, opts)
        val searchedOnce = searches.size
        val job2 = e.run(source, opts)
        assertEquals(searchedOnce, searches.size)                       // nothing searched again
        val r = (e.phase.value as TransferPhase.Done).report
        assertEquals(0, r.likedAdded); assertEquals(2, r.likedAlready)  // duplicates detected
        assertEquals(1, lib.playlists().first().size)                   // same playlist updated, not duplicated
        assertEquals(3, lib.playlistSongs(lib.playlistBySource("spotify", "pl1")!!).first().size)
        assertTrue(lib.items(job2).count { it.status == ItemStatus.DUPLICATE } == 2)
    }

    @Test fun offlineFailsThenResumes() = runTest {
        val e = engine()
        failSearch = true
        e.run(source, all)
        assertTrue((e.phase.value as TransferPhase.Failed).message.contains("could not be searched"))
        failSearch = false
        e.run(source, all.copy(autoAcceptPossible = true))
        assertTrue(e.phase.value is TransferPhase.Done)
    }

    @Test fun retryNotFoundUsesABroaderSearch() = runTest {
        val e = engine()
        val job = e.run(source, all.copy(autoAcceptPossible = true))
        assertEquals(1, (e.phase.value as TransferPhase.Done).report.likedMissing)
        val added = e.retryNotFound(job, source)
        assertEquals(1, added)
        assertTrue(lib.likedSongs().first().any { it.id == "eagles" })
        assertEquals(ItemStatus.TRANSFERRED, lib.items(job).first { it.sourceKey == "sp:s2" }.status)
    }

    @Test fun matchResultJsonRoundTrip() {
        val r = MatchResult(listOf(Scored(yt("a", "A", "X", 100), 0.93, Tier.EXACT), Scored(yt("b", "B", "Y", 101, video = true), 0.4, Tier.NONE)))
        assertEquals(r, MatchResult.fromJson(r.toJson()))
    }
}
