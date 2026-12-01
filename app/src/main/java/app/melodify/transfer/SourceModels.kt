package app.melodify.transfer

import org.json.JSONArray
import org.json.JSONObject

/** A song as some other service (Spotify, a file, Meld) describes it, before it is matched. */
data class SourceTrack(
    val title: String,
    val artists: List<String>,
    val album: String? = null,
    val durationS: Int? = null,
    val spotifyId: String? = null,
    val isrc: String? = null,
) {
    /** Stable identity for the match cache and review decisions. */
    val key: String
        get() = spotifyId?.let { "sp:$it" }
            ?: ("tx:" + title.lowercase().trim() + "|" + (artists.firstOrNull() ?: "").lowercase().trim())

    fun toJson(): JSONObject = JSONObject().put("title", title).put("artists", JSONArray(artists))
        .put("album", album ?: JSONObject.NULL).put("durationS", durationS ?: JSONObject.NULL)
        .put("spotifyId", spotifyId ?: JSONObject.NULL).put("isrc", isrc ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject) = SourceTrack(
            o.getString("title"), o.getJSONArray("artists").let { a -> List(a.length()) { a.getString(it) } },
            o.optNullable("album"), if (o.isNull("durationS")) null else o.optInt("durationS"),
            o.optNullable("spotifyId"), o.optNullable("isrc"),
        )
    }
}

data class SourcePlaylist(
    val id: String,
    val name: String,
    val owner: String? = null,
    val description: String? = null,
    val tracks: MutableList<SourceTrack> = mutableListOf(),
)

/** Everything read from a source, ready to be matched. */
class SourceLibrary(val source: String, val liked: List<SourceTrack>, val playlists: List<SourcePlaylist>) {
    fun uniqueTracks(includeLiked: Boolean, playlistIds: Set<String>): LinkedHashMap<String, SourceTrack> {
        val out = LinkedHashMap<String, SourceTrack>()
        if (includeLiked) liked.forEach { out.putIfAbsent(it.key, it) }
        playlists.filter { it.id in playlistIds }.forEach { p -> p.tracks.forEach { out.putIfAbsent(it.key, it) } }
        return out
    }

    fun toJson(): JSONObject = JSONObject().put("source", source)
        .put("liked", JSONArray(liked.map { it.toJson() }))
        .put("playlists", JSONArray(playlists.map { p ->
            JSONObject().put("id", p.id).put("name", p.name).put("owner", p.owner ?: JSONObject.NULL)
                .put("description", p.description ?: JSONObject.NULL).put("tracks", JSONArray(p.tracks.map { it.toJson() }))
        }))

    companion object {
        fun fromJson(o: JSONObject): SourceLibrary {
            val liked = o.getJSONArray("liked").let { a -> List(a.length()) { SourceTrack.fromJson(a.getJSONObject(it)) } }
            val pls = o.getJSONArray("playlists").let { a ->
                List(a.length()) {
                    val p = a.getJSONObject(it); val t = p.getJSONArray("tracks")
                    SourcePlaylist(p.getString("id"), p.getString("name"), p.optNullable("owner"), p.optNullable("description"),
                        MutableList(t.length()) { i -> SourceTrack.fromJson(t.getJSONObject(i)) })
                }
            }
            return SourceLibrary(o.optString("source", "spotify"), liked, pls)
        }
    }
}

internal fun JSONObject.optNullable(k: String): String? = if (!has(k) || isNull(k)) null else getString(k)
