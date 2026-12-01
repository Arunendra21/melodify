package app.melodify.formats

import app.melodify.data.Song
import app.melodify.transfer.SourceLibrary
import app.melodify.transfer.SourcePlaylist
import app.melodify.transfer.SourceTrack
import org.json.JSONArray
import org.json.JSONObject

/**
 * Playlist files in and out: CSV (including Exportify exports), M3U/M3U8 and JSPF.
 * Imported files become a [SourceLibrary] and go through the same matching and review as Spotify.
 */
object PlaylistFiles {
    enum class Format(val ext: String, val mime: String) { CSV("csv", "text/csv"), M3U("m3u8", "audio/x-mpegurl"), JSPF("jspf", "application/json") }

    fun detect(name: String, text: String): Format? = when {
        name.endsWith(".jspf", true) || name.endsWith(".json", true) || text.trimStart().startsWith("{") -> Format.JSPF
        name.endsWith(".m3u", true) || name.endsWith(".m3u8", true) || text.trimStart().startsWith("#EXTM3U") -> Format.M3U
        name.endsWith(".csv", true) || text.lineSequence().firstOrNull()?.contains(",") == true -> Format.CSV
        else -> null
    }

    /** Reads one file. A file whose name contains "liked" becomes liked songs; otherwise a playlist named after the file. */
    fun read(name: String, text: String): SourceLibrary {
        val base = name.substringBeforeLast('.').replace('_', ' ').trim().ifEmpty { "Imported playlist" }
        val (title, tracks) = when (detect(name, text)) {
            Format.CSV -> base to readCsv(text)
            Format.M3U -> base to readM3u(text)
            Format.JSPF -> readJspf(text).let { (t, list) -> (t ?: base) to list }
            null -> throw IllegalArgumentException("This file isn't a CSV, M3U or JSPF playlist.")
        }
        if (tracks.isEmpty()) throw IllegalArgumentException("No songs were found in this file.")
        return if (base.contains("liked", true)) SourceLibrary("file", tracks, emptyList())
        else SourceLibrary("file", emptyList(), listOf(SourcePlaylist("file:$base", title, null, null, tracks.toMutableList())))
    }

    // ---------------------------------------------------------------- CSV

    private val TITLE = listOf("track name", "title", "song", "name", "track")
    private val ARTIST = listOf("artist name(s)", "artist name", "artists", "artist", "creator")
    private val ALBUM = listOf("album name", "album")
    private val DURATION_MS = listOf("duration (ms)", "duration_ms", "track duration (ms)")
    private val DURATION_S = listOf("duration", "length")
    private val URI = listOf("track uri", "spotify uri", "uri")
    private val ISRC = listOf("isrc")

    fun parseCsvLine(line: String): List<String> {
        val out = mutableListOf<String>(); val cur = StringBuilder(); var quoted = false; var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                c == '"' && quoted && i + 1 < line.length && line[i + 1] == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out.map { it.trim() }
    }

    fun readCsv(text: String): List<SourceTrack> {
        val lines = text.removePrefix("﻿").lines().filter { it.isNotBlank() }
        if (lines.isEmpty()) return emptyList()
        val header = parseCsvLine(lines[0]).map { it.lowercase() }
        fun col(names: List<String>) = names.firstNotNullOfOrNull { n -> header.indexOf(n).takeIf { it >= 0 } }
        val ti = col(TITLE) ?: return emptyList()
        val ai = col(ARTIST); val al = col(ALBUM); val dm = col(DURATION_MS); val ds = col(DURATION_S); val ui = col(URI); val ii = col(ISRC)
        return lines.drop(1).mapNotNull { line ->
            val r = parseCsvLine(line)
            val title = r.getOrNull(ti)?.ifBlank { null } ?: return@mapNotNull null
            val artistsRaw = ai?.let { r.getOrNull(it) }.orEmpty()
            val sep = if (';' in artistsRaw) ";" else ","
            val dur = dm?.let { r.getOrNull(it)?.toLongOrNull()?.let { ms -> ((ms + 500) / 1000).toInt() } }
                ?: ds?.let { r.getOrNull(it)?.let(::parseClock) }
            val uri = ui?.let { r.getOrNull(it) }
            SourceTrack(title, artistsRaw.split(sep).map { it.trim() }.filter { it.isNotEmpty() },
                al?.let { r.getOrNull(it)?.ifBlank { null } }, dur,
                uri?.takeIf { it.startsWith("spotify:track:") }?.substringAfterLast(':'), ii?.let { r.getOrNull(it)?.ifBlank { null } })
        }
    }

    private fun parseClock(s: String): Int? = s.trim().toIntOrNull() ?: s.split(":").takeIf { it.size in 2..3 }?.mapNotNull { it.toIntOrNull() }?.fold(0) { a, p -> a * 60 + p }

    // ---------------------------------------------------------------- M3U

    fun readM3u(text: String): List<SourceTrack> = text.lines().mapNotNull { line ->
        val l = line.trim()
        if (!l.startsWith("#EXTINF:")) return@mapNotNull null
        val dur = l.substringAfter("#EXTINF:").substringBefore(',').trim().toIntOrNull()?.takeIf { it > 0 }
        val info = l.substringAfter(',').trim()
        val (artist, title) = if (" - " in info) info.substringBefore(" - ").trim() to info.substringAfter(" - ").trim() else "" to info
        if (title.isEmpty()) null
        else SourceTrack(title, artist.split(Regex(", | & |;")).map { it.trim() }.filter { it.isNotEmpty() }, null, dur)
    }

    // ---------------------------------------------------------------- JSPF

    fun readJspf(text: String): Pair<String?, List<SourceTrack>> {
        val pl = JSONObject(text).optJSONObject("playlist") ?: return null to emptyList()
        val arr = pl.optJSONArray("track") ?: JSONArray()
        val tracks = (0 until arr.length()).mapNotNull { i ->
            val t = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = t.optString("title").ifBlank { return@mapNotNull null }
            SourceTrack(title, t.optString("creator").split(Regex(", | & |;")).map { it.trim() }.filter { it.isNotEmpty() },
                t.optString("album").ifBlank { null }, t.optLong("duration", 0).takeIf { it > 0 }?.let { ((it + 500) / 1000).toInt() })
        }
        return pl.optString("title").ifBlank { null } to tracks
    }

    // ---------------------------------------------------------------- export

    private fun csvCell(s: String?) = (s ?: "").let { if (it.contains(',') || it.contains('"') || it.contains('\n')) "\"" + it.replace("\"", "\"\"") + "\"" else it }

    fun write(format: Format, name: String, songs: List<Song>): String = when (format) {
        Format.CSV -> buildString {
            append("Track Name,Artist Name(s),Album Name,Duration (ms),YouTube Music URL\n")
            songs.forEach { s ->
                append(listOf(s.title, s.artists.joinToString(";") { it.name }, s.album.orEmpty(), s.durationS?.let { (it * 1000L).toString() }.orEmpty(),
                    "https://music.youtube.com/watch?v=${s.id}").joinToString(",") { csvCell(it) }).append('\n')
            }
        }
        Format.M3U -> buildString {
            append("#EXTM3U\n#PLAYLIST:").append(name).append('\n')
            songs.forEach { s -> append("#EXTINF:${s.durationS ?: -1},${s.artistLine} - ${s.title}\nhttps://music.youtube.com/watch?v=${s.id}\n") }
        }
        Format.JSPF -> JSONObject().put("playlist", JSONObject().put("title", name).put("track", JSONArray(songs.map { s ->
            JSONObject().put("title", s.title).put("creator", s.artistLine).put("album", s.album ?: JSONObject.NULL)
                .put("duration", (s.durationS ?: 0) * 1000L).put("identifier", JSONArray().put("https://music.youtube.com/watch?v=${s.id}"))
        }))).toString(2)
    }
}

