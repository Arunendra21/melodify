package app.melodify.transfer

import androidx.test.core.app.ApplicationProvider
import app.melodify.AppSettings
import app.melodify.data.ArtistRef
import app.melodify.data.Database
import app.melodify.data.Library
import app.melodify.data.Song
import app.melodify.ui.screens.compareLiked
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CompareTest {
    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test fun comparesSpotifyLikesWithMelodify() {
        val lib = Library(Database(ctx, null))
        val a = SourceTrack("A", listOf("X"), spotifyId = "a"); val b = SourceTrack("B", listOf("Y"), spotifyId = "b")
        val c = SourceTrack("C", listOf("Z"), spotifyId = "c"); val d = SourceTrack("D", listOf("W"), spotifyId = "d")
        val sa = Song("va", "A", listOf(ArtistRef("X"))); val sb = Song("vb", "B", listOf(ArtistRef("Y")))
        lib.saveMatch(a.key, MatchResult(listOf(Scored(sa, 0.95, Tier.EXACT))).toJson())
        lib.saveMatch(b.key, MatchResult(listOf(Scored(sb, 0.9, Tier.HIGH))).toJson())
        lib.saveMatch(c.key, MatchResult(listOf(Scored(sa.copy(id = "vc"), 0.4, Tier.NONE))).toJson())
        val r = compareLiked(lib, SourceLibrary("spotify", listOf(a, b, c, d), emptyList()), likedIds = setOf("va"))
        assertEquals(listOf("a"), r.inBoth.map { it.spotifyId })
        assertEquals(listOf("vb"), r.missing.map { it.second.id })
        assertEquals(listOf("c"), r.notOnYouTube.map { it.spotifyId })
        assertEquals(listOf("d"), r.unchecked.map { it.spotifyId })
    }

    @Test fun resyncReminderIsDueOnlyWhenAsked() {
        val s = AppSettings(ctx)
        val day = 86_400_000L
        s.scheduledSyncDays.value = 0; s.lastSpotifySync.value = 1
        assertFalse(s.resyncDue(10 * day))
        s.scheduledSyncDays.value = 7
        assertTrue(s.resyncDue(8 * day))
        assertFalse(s.resyncDue(3 * day))
        s.lastSpotifySync.value = 0
        assertFalse(s.resyncDue(100 * day))   // never synced: nothing to remind about
    }
}
