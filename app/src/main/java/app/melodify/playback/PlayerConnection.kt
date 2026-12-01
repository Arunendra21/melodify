package app.melodify.playback

import android.content.ComponentName
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.melodify.App
import app.melodify.data.Song
import app.melodify.youtube.YouTubeMusic
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlayerState(
    val song: Song? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val queue: List<Song> = emptyList(),
    val index: Int = -1,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
    val sleepAtMs: Long? = null,
    val sleepAtEndOfSong: Boolean = false,
    val loadingRadio: Boolean = false,
)

/**
 * The app's handle on the playback service. Screens call these functions and observe [state].
 * It also keeps the queue going: when a radio queue is close to its end, more songs are fetched.
 */
class PlayerConnection(private val app: App, private val yt: YouTubeMusic) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var ticker: Job? = null
    private var sleepJob: Job? = null

    /** Where the current queue came from, so the queue can be extended with more of the same. */
    private var radioPlaylistId: String? = null
    private var radioContinuation: String? = null
    private var radioJob: Job? = null

    fun connect() {
        if (controller != null) return
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(listener)
            refresh()
            pending.forEach { it(c) }
            pending.clear()
        }, MoreExecutors.directExecutor())
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else { pending += block; connect() }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh()
            if (events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) maybeExtendRadio()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (_state.value.sleepAtEndOfSong && reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                controller?.pause(); cancelSleepTimer()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(error = friendly(error))
        }
    }

    private fun friendly(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "No internet connection. Playback will continue when you're back online."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "YouTube refused this song. Try again or skip it."
        else -> generateSequence(e as Throwable) { it.cause }.firstOrNull { it is StreamResolver.PlaybackException }?.message
            ?: "This song can't be played right now."
    }

    private fun refresh() {
        val c = controller ?: return
        val queue = (0 until c.mediaItemCount).mapNotNull { MediaItems.song(c.getMediaItemAt(it)) }
        _state.value = _state.value.copy(
            song = MediaItems.song(c.currentMediaItem),
            isPlaying = c.isPlaying,
            buffering = c.playbackState == Player.STATE_BUFFERING,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: (MediaItems.song(c.currentMediaItem)?.durationS?.times(1000L) ?: 0L),
            queue = queue,
            index = c.currentMediaItemIndex,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            error = if (c.playerError == null) null else _state.value.error,
        )
        if (c.isPlaying && ticker?.isActive != true) ticker = scope.launch {
            while (true) {
                val p = controller ?: break
                _state.value = _state.value.copy(positionMs = p.currentPosition.coerceAtLeast(0), durationMs = p.duration.takeIf { it > 0 } ?: _state.value.durationMs)
                if (!p.isPlaying) break
                delay(500)
            }
        }
    }

    // ------------------------------------------------------------ queue actions

    /** Plays a list (an album, a playlist, search results) starting at [start]. */
    fun play(songs: List<Song>, start: Int = 0, shuffle: Boolean = false, continueWith: String? = null) {
        if (songs.isEmpty()) return
        radioPlaylistId = continueWith; radioContinuation = null
        withController { c ->
            c.shuffleModeEnabled = shuffle
            c.setMediaItems(songs.map(MediaItems::of), if (shuffle) (songs.indices).random() else start.coerceIn(songs.indices), 0)
            c.prepare(); c.play()
        }
    }

    /** Plays one song followed by its radio (similar songs), like tapping a song in search. */
    fun playRadio(song: Song) {
        radioPlaylistId = "RDAMVM${song.id}"; radioContinuation = null
        withController { c ->
            c.shuffleModeEnabled = false
            c.setMediaItem(MediaItems.of(song)); c.prepare(); c.play()
        }
        loadRadio(song.id, radioPlaylistId!!, replaceAfterFirst = true)
    }

    private fun loadRadio(videoId: String?, playlistId: String, replaceAfterFirst: Boolean) {
        radioJob?.cancel()
        _state.value = _state.value.copy(loadingRadio = true)
        radioJob = scope.launch {
            val page = runCatching { yt.next(videoId, playlistId) }.getOrNull()
            _state.value = _state.value.copy(loadingRadio = false)
            page ?: return@launch
            radioContinuation = page.continuation
            withController { c ->
                val existing = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.toHashSet()
                val add = page.songs.filter { it.id !in existing }
                if (add.isNotEmpty()) c.addMediaItems(add.map(MediaItems::of))
            }
        }
    }

    private fun maybeExtendRadio() {
        val c = controller ?: return
        val pl = radioPlaylistId ?: return
        if (!app.settings.autoplayRadio.value) return
        if (c.mediaItemCount - c.currentMediaItemIndex > 3 || radioJob?.isActive == true) return
        val cont = radioContinuation
        radioJob = scope.launch {
            val page = runCatching { if (cont != null) yt.nextMore(cont, pl) else yt.next(c.currentMediaItem?.mediaId, pl) }.getOrNull() ?: return@launch
            radioContinuation = page.continuation
            val existing = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }.toHashSet()
            c.addMediaItems(page.songs.filter { it.id !in existing }.map(MediaItems::of))
        }
    }

    fun playNext(songs: List<Song>) = withController { c ->
        if (c.mediaItemCount == 0) { play(songs); return@withController }
        c.addMediaItems(c.currentMediaItemIndex + 1, songs.map(MediaItems::of))
    }

    fun addToQueue(songs: List<Song>) = withController { c ->
        if (c.mediaItemCount == 0) { play(songs); return@withController }
        c.addMediaItems(songs.map(MediaItems::of))
    }

    fun removeAt(index: Int) = withController { it.removeMediaItem(index) }
    fun move(from: Int, to: Int) = withController { it.moveMediaItem(from, to) }
    fun skipTo(index: Int) = withController { it.seekToDefaultPosition(index); it.play() }
    fun clearQueue() = withController { it.clearMediaItems(); radioPlaylistId = null }

    // ------------------------------------------------------------ transport

    fun toggle() = withController { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } }
    fun next() = withController { it.seekToNext() }
    fun previous() = withController { if (it.currentPosition > 4000) it.seekTo(0) else it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms); _state.value = _state.value.copy(positionMs = ms) }
    fun setShuffle(on: Boolean) = withController { it.shuffleModeEnabled = on }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
    }
    fun dismissError() { _state.value = _state.value.copy(error = null) }

    // ------------------------------------------------------------ sleep timer

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        val at = System.currentTimeMillis() + minutes * 60_000L
        _state.value = _state.value.copy(sleepAtMs = at, sleepAtEndOfSong = false)
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            controller?.pause()
            _state.value = _state.value.copy(sleepAtMs = null)
        }
    }

    fun sleepAtEndOfSong() {
        sleepJob?.cancel()
        _state.value = _state.value.copy(sleepAtMs = null, sleepAtEndOfSong = true)
    }

    fun cancelSleepTimer() {
        sleepJob?.cancel()
        _state.value = _state.value.copy(sleepAtMs = null, sleepAtEndOfSong = false)
    }
}
