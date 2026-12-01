package app.melodify.data

/** An artist as shown next to a song. `id` is a YouTube Music channel id when known. */
data class ArtistRef(val name: String, val id: String? = null)

/** A playable song. `id` is the YouTube video id. */
data class Song(
    val id: String,
    val title: String,
    val artists: List<ArtistRef>,
    val album: String? = null,
    val albumId: String? = null,
    val durationS: Int? = null,
    val thumbnail: String? = null,
    val explicit: Boolean = false,
    val isVideo: Boolean = false,
    val likedAt: Long? = null,
) {
    val artistLine: String get() = artists.joinToString(", ") { it.name }
    val subtitle: String get() = listOfNotNull(artistLine.ifBlank { null }, album).joinToString(" • ")
}

data class PlaylistSummary(
    val id: Long,
    val name: String,
    val description: String?,
    val songCount: Int,
    val thumbnails: List<String>,
    val source: String?,
    val sourceId: String?,
    val updatedAt: Long,
)

data class SavedAlbum(val id: String, val title: String, val artist: String?, val year: Int?, val thumbnail: String?, val savedAt: Long)

data class FollowedArtist(val id: String, val name: String, val thumbnail: String?, val followedAt: Long)

data class PlayCount(val song: Song, val plays: Int, val listenedMs: Long)

data class LyricsEntry(val songId: String, val synced: String?, val plain: String?, val fetchedAt: Long)

enum class JobStatus { RUNNING, REVIEW, DONE, FAILED, CANCELLED }

data class TransferJob(
    val id: Long,
    val source: String,
    val destination: String,
    val status: JobStatus,
    val createdAt: Long,
    val finishedAt: Long?,
    val optionsJson: String,
    val reportJson: String?,
)

enum class ItemStatus { PENDING, MATCHED, REVIEW, NOT_FOUND, SKIPPED, TRANSFERRED, DUPLICATE, FAILED }

data class TransferItem(
    val id: Long,
    val jobId: Long,
    val sourceKey: String,
    val kind: String,          // "liked" or "playlist:<name>"
    val title: String,
    val artists: String,
    val status: ItemStatus,
    val videoId: String?,
    val score: Double?,
    val error: String?,
)
