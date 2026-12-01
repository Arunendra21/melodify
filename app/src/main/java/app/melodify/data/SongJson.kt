package app.melodify.data

import org.json.JSONArray
import org.json.JSONObject

/** Song <-> JSON, used for the saved queue, media item extras and transfer reports. */
object SongJson {
    fun toJson(s: Song): JSONObject = JSONObject()
        .put("id", s.id).put("title", s.title)
        .put("artists", JSONArray(s.artists.map { JSONObject().put("name", it.name).put("id", it.id ?: JSONObject.NULL) }))
        .put("album", s.album ?: JSONObject.NULL).put("albumId", s.albumId ?: JSONObject.NULL)
        .put("durationS", s.durationS ?: JSONObject.NULL).put("thumbnail", s.thumbnail ?: JSONObject.NULL)
        .put("explicit", s.explicit).put("isVideo", s.isVideo)

    fun fromJson(o: JSONObject): Song = Song(
        id = o.getString("id"), title = o.getString("title"),
        artists = o.optJSONArray("artists")?.let { a ->
            (0 until a.length()).map { i -> a.getJSONObject(i).let { ArtistRef(it.getString("name"), it.optStr("id")) } }
        }.orEmpty(),
        album = o.optStr("album"), albumId = o.optStr("albumId"),
        durationS = if (o.isNull("durationS") || !o.has("durationS")) null else o.getInt("durationS"),
        thumbnail = o.optStr("thumbnail"), explicit = o.optBoolean("explicit"), isVideo = o.optBoolean("isVideo"),
    )

    fun listToJson(list: List<Song>) = JSONArray(list.map(::toJson))
    fun listFromJson(a: JSONArray) = (0 until a.length()).map { fromJson(a.getJSONObject(it)) }

    private fun JSONObject.optStr(k: String): String? = if (!has(k) || isNull(k)) null else getString(k)
}
