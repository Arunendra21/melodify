package app.melodify.playback

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import app.melodify.App
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Counts a play once a song has been listened to for 30 seconds or half its length. */
class HistoryRecorder(private val player: Player, private val app: App) : Player.Listener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var item: MediaItem? = null
    private var listenedMs = 0L
    private var since = 0L

    private fun pauseClock() {
        if (since != 0L) { listenedMs += SystemClock.elapsedRealtime() - since; since = 0L }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) { if (item == null) item = player.currentMediaItem; since = SystemClock.elapsedRealtime() } else pauseClock()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        flush()
        item = mediaItem
        if (player.isPlaying) since = SystemClock.elapsedRealtime()
    }

    fun flush() {
        pauseClock()
        val done = item
        val ms = listenedMs
        item = null; listenedMs = 0
        val song = MediaItems.song(done) ?: return
        val enough = ms >= 30_000 || (song.durationS != null && ms >= song.durationS * 500L)
        if (enough && app.settings.listeningHistoryEnabled.value) scope.launch { runCatching { app.library.recordPlay(song, ms) } }
    }
}
