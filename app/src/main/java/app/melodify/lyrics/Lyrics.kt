package app.melodify.lyrics

import app.melodify.data.Library
import app.melodify.data.LyricsEntry
import app.melodify.data.Song
import app.melodify.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

sealed interface Lyrics {
    data class Synced(val lines: List<LyricLine>) : Lyrics
    data class Plain(val text: String) : Lyrics
    data object Instrumental : Lyrics
    data object None : Lyrics
}

/** Parses LRC text ("[01:02.34] line"). A line may carry several timestamps. Metadata tags are skipped. */
object Lrc {
    private val TAG = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    fun parse(lrc: String): List<LyricLine> = lrc.lineSequence().flatMap { raw ->
        val stamps = TAG.findAll(raw).toList()
        if (stamps.isEmpty()) return@flatMap emptySequence()
        val text = raw.substring(stamps.last().range.last + 1).trim()
        stamps.asSequence().map { m ->
            val frac = m.groupValues[3]
            val ms = when (frac.length) { 0 -> 0; 1 -> frac.toInt() * 100; 2 -> frac.toInt() * 10; else -> frac.take(3).toInt() }
            LyricLine(m.groupValues[1].toLong() * 60_000 + m.groupValues[2].toLong() * 1000 + ms, text)
        }
    }.sortedBy { it.timeMs }.toList()

    /** Index of the line playing at [positionMs], or -1 before the first line. */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        var lo = 0; var hi = lines.lastIndex; var ans = -1
        while (lo <= hi) { val mid = (lo + hi) / 2; if (lines[mid].timeMs <= positionMs) { ans = mid; lo = mid + 1 } else hi = mid - 1 }
        return ans
    }
}

/** Lyrics from LRCLIB (free, public). Results, including "no lyrics", are cached in the library database. */
class LyricsProvider(
    private val library: Library,
    private val get: (String) -> String = { Http.get(it, mapOf("User-Agent" to "Melodify Android")) },
) {
    suspend fun lyrics(song: Song): Lyrics = withContext(Dispatchers.IO) {
        library.lyrics(song.id)?.let { return@withContext toLyrics(it.synced, it.plain) }
        val found = fetch(song)
        library.saveLyrics(LyricsEntry(song.id, found?.optStr("syncedLyrics"), found?.optStr("plainLyrics")
            ?: if (found?.optBoolean("instrumental") == true) "" else null, System.currentTimeMillis()))
        if (found?.optBoolean("instrumental") == true) Lyrics.Instrumental else toLyrics(found?.optStr("syncedLyrics"), found?.optStr("plainLyrics"))
    }

    private fun toLyrics(synced: String?, plain: String?): Lyrics = when {
        !synced.isNullOrBlank() -> Lrc.parse(synced).takeIf { it.isNotEmpty() }?.let { Lyrics.Synced(it) } ?: Lyrics.Plain(synced)
        plain == "" -> Lyrics.Instrumental
        !plain.isNullOrBlank() -> Lyrics.Plain(plain)
        else -> Lyrics.None
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun cleanTitle(t: String) = t.replace(Regex("\\s*[(\\[](feat|ft|from|with)[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE), "").trim()

    internal fun fetch(song: Song): JSONObject? {
        val artist = song.artists.firstOrNull()?.name ?: return null
        val title = cleanTitle(song.title)
        val exact = buildString {
            append("$BASE/get?artist_name=${enc(artist)}&track_name=${enc(title)}")
            song.album?.let { append("&album_name=${enc(it)}") }
            song.durationS?.let { append("&duration=$it") }
        }
        runCatching { JSONObject(get(exact)) }.getOrNull()?.takeIf { it.has("id") }?.let { return it }
        val results = runCatching { JSONArray(get("$BASE/search?q=${enc("$title $artist")}")) }.getOrNull() ?: return null
        return pick(results, song)
    }

    /** Prefers synced lyrics whose length matches the song within 3 seconds. */
    internal fun pick(results: JSONArray, song: Song): JSONObject? {
        val all = (0 until results.length()).map { results.getJSONObject(it) }
        val near = all.filter { r -> song.durationS == null || abs(r.optDouble("duration", 0.0) - song.durationS) <= 3 }
        return near.firstOrNull { !it.optStr("syncedLyrics").isNullOrBlank() } ?: near.firstOrNull { !it.optStr("plainLyrics").isNullOrBlank() }
    }

    private fun JSONObject.optStr(k: String): String? = if (!has(k) || isNull(k)) null else getString(k)

    companion object { const val BASE = "https://lrclib.net/api" }
}
