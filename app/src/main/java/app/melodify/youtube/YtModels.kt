package app.melodify.youtube

import app.melodify.data.ArtistRef
import app.melodify.data.Song

/** Anything YouTube Music can show in a list: songs, videos, albums, artists, playlists. */
sealed interface YtItem {
    val key: String
    val title: String
    val thumbnail: String?
}

data class SongItem(val song: Song) : YtItem {
    override val key get() = "song:" + song.id
    override val title get() = song.title
    override val thumbnail get() = song.thumbnail
}

data class AlbumItem(
    val browseId: String,
    override val title: String,
    val artists: List<ArtistRef>,
    val year: Int?,
    override val thumbnail: String?,
    val kind: String = "Album",
    val playlistId: String? = null,
) : YtItem {
    override val key get() = "album:$browseId"
    val subtitle get() = listOfNotNull(kind, artists.joinToString(", ") { it.name }.ifBlank { null }, year?.toString()).joinToString(" • ")
}

data class ArtistItem(
    val browseId: String,
    override val title: String,
    override val thumbnail: String?,
    val subtitle: String? = null,
) : YtItem {
    override val key get() = "artist:$browseId"
}

data class PlaylistItem(
    val browseId: String,
    override val title: String,
    val author: String?,
    val countText: String?,
    override val thumbnail: String?,
) : YtItem {
    override val key get() = "playlist:$browseId"
    val subtitle get() = listOfNotNull(author, countText).joinToString(" • ")
    /** The id the "next" (queue) endpoint wants: playlist browse ids start with VL. */
    val playlistId get() = browseId.removePrefix("VL")
}

data class SearchPage(
    val top: YtItem? = null,
    val topExtras: List<YtItem> = emptyList(),
    val items: List<YtItem> = emptyList(),
    val continuation: String? = null,
)

data class Suggestions(val queries: List<String>, val items: List<YtItem>)

enum class SearchFilter(val label: String, val params: String?) {
    ALL("All", null),
    SONGS("Songs", "EgWKAQIIAWoMEA4QChADEAQQCRAF"),
    VIDEOS("Videos", "EgWKAQIQAWoMEA4QChADEAQQCRAF"),
    ALBUMS("Albums", "EgWKAQIYAWoMEA4QChADEAQQCRAF"),
    ARTISTS("Artists", "EgWKAQIgAWoMEA4QChADEAQQCRAF"),
    PLAYLISTS("Playlists", "EgeKAQQoADgBagwQDhAKEAMQBBAJEAU="),
    COMMUNITY("Community playlists", "EgeKAQQoAEABagwQDhAKEAMQBBAJEAU="),
}
