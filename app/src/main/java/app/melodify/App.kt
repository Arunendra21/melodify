package app.melodify

import android.app.Application
import android.content.Context
import app.melodify.data.Database
import app.melodify.data.Library
import app.melodify.playback.AudioEffects
import app.melodify.playback.PlayerConnection
import app.melodify.playback.StreamResolver
import app.melodify.youtube.YouTubeMusic
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade

/** Application and the app-wide objects every screen and service shares. */
class App : Application(), SingletonImageLoader.Factory {
    val settings by lazy { AppSettings(this) }
    val database by lazy { Database(this) }
    val library by lazy { Library(database) }
    val youtube by lazy { YouTubeMusic(region = { settings.contentRegion.value }, language = { "en" }) }
    val resolver by lazy { StreamResolver { settings.audioQuality.value } }
    val equalizer by lazy { AudioEffects(settings) }
    val player by lazy { PlayerConnection(this, youtube) }
    val transfer by lazy {
        app.melodify.transfer.TransferEngine(library, search = { q, f ->
            youtube.search(q, f).items.filterIsInstance<app.melodify.youtube.SongItem>().map { it.song }
        })
    }
    val lyrics by lazy { app.melodify.lyrics.LyricsProvider(library) }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .crossfade(true)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("artwork")).maxSizeBytes(150L * 1024 * 1024).build() }
            .build()

    companion object {
        fun get(ctx: Context): App = ctx.applicationContext as App
    }
}
