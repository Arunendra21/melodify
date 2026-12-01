package app.melodify.playback

import android.content.Context
import androidx.media3.common.Player
import app.melodify.data.Song
import app.melodify.data.SongJson
import org.json.JSONObject
import java.io.File

/** Saves the queue and position so Melodify reopens where you left off. */
object QueueStore {
    data class Saved(val songs: List<Song>, val index: Int, val positionMs: Long, val shuffle: Boolean, val repeatMode: Int)

    private fun file(ctx: Context) = File(ctx.filesDir, "queue.json")

    fun save(ctx: Context, player: Player) {
        if (player.mediaItemCount == 0) { file(ctx).delete(); return }
        val songs = (0 until player.mediaItemCount).mapNotNull { MediaItems.song(player.getMediaItemAt(it)) }
        val o = JSONObject().put("songs", SongJson.listToJson(songs)).put("index", player.currentMediaItemIndex)
            .put("position", player.currentPosition).put("shuffle", player.shuffleModeEnabled).put("repeat", player.repeatMode)
        runCatching { file(ctx).writeText(o.toString()) }
    }

    fun load(ctx: Context): Saved? = runCatching {
        val o = JSONObject(file(ctx).readText())
        val songs = SongJson.listFromJson(o.getJSONArray("songs"))
        if (songs.isEmpty()) null else Saved(songs, o.optInt("index").coerceIn(0, songs.lastIndex), o.optLong("position"),
            o.optBoolean("shuffle"), o.optInt("repeat"))
    }.getOrNull()
}
