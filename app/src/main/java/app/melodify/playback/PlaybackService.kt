package app.melodify.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.melodify.App
import app.melodify.MainActivity
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.pow

/**
 * Background playback. Owns the player, the media session (notification, lock screen,
 * headphones, Bluetooth) and the media cache.
 */
@UnstableApi
class PlaybackService : MediaSessionService() {
    private lateinit var player: ExoPlayer
    private var session: MediaSession? = null
    private lateinit var history: HistoryRecorder
    private val retried = HashSet<String>()

    override fun onCreate() {
        super.onCreate()
        val app = App.get(this)
        val ok = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
        val http = OkHttpDataSource.Factory(ok).setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
        val resolving = ResolvingDataSource.Factory(http) { spec -> resolve(spec) }
        val cacheFactory = CacheDataSource.Factory()
            .setCache(mediaCache(this, app.settings.cacheSizeMb.value))
            .setUpstreamDataSourceFactory(resolving)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(cacheFactory))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.skipSilenceEnabled = app.settings.skipSilence.value
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = applyNormalization()
            override fun onPlayerError(error: PlaybackException) = recover(error)
        })
        history = HistoryRecorder(player, app)
        player.addListener(history)

        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(items.map(MediaItems::restore).toMutableList())
            })
            .build()

        if (app.settings.resumeOnStart.value) QueueStore.load(this)?.let { saved ->
            player.setMediaItems(saved.songs.map(MediaItems::of), saved.index, saved.positionMs)
            player.repeatMode = saved.repeatMode
            player.shuffleModeEnabled = saved.shuffle
            player.prepare()
        }
        app.equalizer.attach(player.audioSessionId)
    }

    /** Called on a loader thread whenever bytes are needed and not cached. */
    private fun resolve(spec: DataSpec): DataSpec {
        val id = spec.key ?: MediaItems.videoIdFrom(spec.uri) ?: return spec
        if (!spec.uri.host.orEmpty().contains("music.youtube.com")) return spec
        val stream = runBlocking { App.get(this@PlaybackService).resolver.resolve(id) }
        mainHandler.post { applyNormalization() }
        return spec.withUri(android.net.Uri.parse(stream.url)).withAdditionalHeaders(stream.headers)
    }

    private val mainHandler by lazy { android.os.Handler(mainLooper) }

    /** Lowers loud songs toward a common level (never boosts above 100%). */
    private fun applyNormalization() {
        val app = App.get(this)
        val id = player.currentMediaItem?.mediaId ?: return
        val loud = app.resolver.cached(id)?.loudnessDb
        player.volume = if (app.settings.normalizeVolume.value && loud != null && loud > 0) 10.0.pow(-loud / 20.0).toFloat().coerceIn(0.25f, 1f) else 1f
    }

    /** An expired or rejected stream URL: extract a fresh one and continue from the same spot, once per song. */
    private fun recover(error: PlaybackException) {
        val id = player.currentMediaItem?.mediaId ?: return
        val http = generateSequence(error.cause) { it.cause }.filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        if (http != null && http.responseCode in setOf(403, 410) && retried.add(id)) {
            App.get(this).resolver.invalidate(id)
            val pos = player.currentPosition
            player.prepare()
            player.seekTo(pos)
            player.play()
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        save()
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    fun save() = QueueStore.save(this, player)

    override fun onDestroy() {
        save()
        history.flush()
        App.get(this).equalizer.release()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    companion object {
        @Volatile private var cache: SimpleCache? = null

        @Synchronized
        fun mediaCache(ctx: android.content.Context, sizeMb: Int): SimpleCache = cache ?: SimpleCache(
            File(ctx.cacheDir, "media"),
            LeastRecentlyUsedCacheEvictor(sizeMb.coerceAtLeast(64) * 1024L * 1024L),
            StandaloneDatabaseProvider(ctx),
        ).also { cache = it }

        fun cacheBytes(): Long = cache?.cacheSpace ?: 0L
    }
}
