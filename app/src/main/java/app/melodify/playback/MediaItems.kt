package app.melodify.playback

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.melodify.data.Song
import app.melodify.data.SongJson
import org.json.JSONObject

/** Song <-> Media3 MediaItem. The song itself rides along in the metadata extras. */
object MediaItems {
    private const val SONG = "melodify.song"

    fun uriFor(id: String): Uri = Uri.parse("https://music.youtube.com/watch?v=$id")

    fun of(song: Song): MediaItem = MediaItem.Builder()
        .setMediaId(song.id)
        .setUri(uriFor(song.id))
        .setCustomCacheKey(song.id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(song.title)
                .setArtist(song.artistLine)
                .setAlbumTitle(song.album)
                .setArtworkUri(song.thumbnail?.let(Uri::parse))
                .setDurationMs(song.durationS?.let { it * 1000L })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(Bundle().apply { putString(SONG, SongJson.toJson(song).toString()) })
                .build(),
        )
        .build()

    /** Restores the playable URI after a MediaItem crossed from the app to the service (URIs are not sent across). */
    fun restore(item: MediaItem): MediaItem = item.buildUpon().setUri(uriFor(item.mediaId)).setCustomCacheKey(item.mediaId).build()

    fun song(item: MediaItem?): Song? {
        item ?: return null
        item.mediaMetadata.extras?.getString(SONG)?.let { return runCatching { SongJson.fromJson(JSONObject(it)) }.getOrNull() }
        val m = item.mediaMetadata
        return Song(item.mediaId, m.title?.toString() ?: "", listOfNotNull(m.artist?.toString()).map { app.melodify.data.ArtistRef(it) },
            album = m.albumTitle?.toString(), thumbnail = m.artworkUri?.toString())
    }

    fun videoIdFrom(uri: Uri): String? = uri.getQueryParameter("v")
}
