package app.melodify.youtube

import app.melodify.data.ArtistRef
import app.melodify.data.Song
import org.json.JSONArray
import org.json.JSONObject

/**
 * Turns YouTube Music's web responses into [YtItem]s. One item parser handles every list row
 * (search, filtered search, suggestions, album tracks, playlists), using the row's type label
 * ("Song", "Album", ...) or, when there is no label, where the row links to.
 */
object YtParser {
    private val DURATION = Regex("^\\d+(:\\d{2})+$")
    private val YEAR = Regex("^(19|20)\\d{2}$")
    private val LABELS = setOf("Song", "Video", "Album", "Single", "EP", "Artist", "Playlist", "Episode", "Podcast", "Profile", "Station", "Audiobook")
    private val SEPARATORS = setOf("•", ",", "&", "and")

    enum class Hint { SONG, VIDEO, NONE }

    // ---------------------------------------------------------------- small helpers

    fun runs(o: JSONObject?): JSONArray? = o?.optJSONArray("runs")
    fun text(o: JSONObject?): String = runs(o)?.let { r -> (0 until r.length()).joinToString("") { r.optJSONObject(it)?.optString("text").orEmpty() } }
        ?: o?.optString("simpleText").orEmpty()

    fun pageType(run: JSONObject?): String? = run?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
        ?.optJSONObject("browseEndpointContextSupportedConfigs")?.optJSONObject("browseEndpointContextMusicConfig")?.optString("pageType")?.ifEmpty { null }

    fun browseId(o: JSONObject?): String? = o?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")?.optString("browseId")?.ifEmpty { null }

    fun bestThumbnail(container: JSONObject?): String? {
        val list = container?.optJSONObject("musicThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: container?.optJSONObject("croppedSquareThumbnailRenderer")?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
            ?: container?.optJSONArray("thumbnails")
            ?: return null
        val url = list.optJSONObject(list.length() - 1)?.optString("url")?.ifEmpty { null } ?: return null
        return upscale(url)
    }

    fun upscale(url: String): String = url
        .replace(Regex("=w\\d+-h\\d+(-[a-zA-Z0-9-]+)?"), "=w544-h544-l90-rj")
        .replace(Regex("=s\\d+(-[a-zA-Z0-9-]+)?$"), "=s544")

    fun parseDuration(s: String): Int? = if (DURATION.matches(s.trim())) s.trim().split(":").fold(0) { acc, p -> acc * 60 + p.toInt() } else null

    private fun col(r: JSONObject, i: Int): JSONArray? =
        r.optJSONArray("flexColumns")?.optJSONObject(i)?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")?.optJSONObject("text")?.optJSONArray("runs")

    private fun fixedText(r: JSONObject): String? =
        r.optJSONArray("fixedColumns")?.optJSONObject(0)?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
            ?.optJSONObject("text")?.let { text(it) }?.ifBlank { null }

    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }

    private fun explicit(r: JSONObject): Boolean = explicitBadges(r.optJSONArray("badges"))

    private fun explicitBadges(badges: JSONArray?): Boolean = badges.objects().any {
        it.optJSONObject("musicInlineBadgeRenderer")?.optJSONObject("icon")?.optString("iconType") == "MUSIC_EXPLICIT_BADGE"
    }

    private fun musicVideoType(r: JSONObject): String? {
        val overlay = r.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")?.optJSONObject("content")
            ?.optJSONObject("musicPlayButtonRenderer")?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")
        val first = col(r, 0)?.optJSONObject(0)?.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")
        return (overlay ?: first)?.optJSONObject("watchEndpointMusicSupportedConfigs")?.optJSONObject("watchEndpointMusicConfig")
            ?.optString("musicVideoType")?.ifEmpty { null }
    }

    private fun videoId(r: JSONObject): String? =
        r.optJSONObject("playlistItemData")?.optString("videoId")?.ifEmpty { null }
            ?: col(r, 0)?.optJSONObject(0)?.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")?.optString("videoId")?.ifEmpty { null }
            ?: r.optJSONObject("overlay")?.optJSONObject("musicItemThumbnailOverlayRenderer")?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")?.optJSONObject("playNavigationEndpoint")?.optJSONObject("watchEndpoint")
                ?.optString("videoId")?.ifEmpty { null }

    /** Splits subtitle runs into the type label and the remaining runs. */
    private fun splitLabel(runs: List<JSONObject>): Pair<String?, List<JSONObject>> {
        val first = runs.firstOrNull()?.optString("text")?.trim()
        return if (first != null && first in LABELS && pageType(runs.first()) == null) first to runs.drop(1).dropWhile { it.optString("text").trim() == "•" }
        else null to runs
    }

    /** Artists from linked runs; if none are linked, the plain text before the first "•". */
    fun artistsFrom(runs: List<JSONObject>): List<ArtistRef> {
        val linked = runs.filter { pageType(it) in setOf("MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL") }
            .map { ArtistRef(it.optString("text").trim(), browseId(it)) }
        if (linked.isNotEmpty()) {
            // Unlinked collaborators sit between linked ones ("A, B & C" where B has no page).
            val all = mutableListOf<ArtistRef>()
            for (run in runs) {
                val t = run.optString("text").trim()
                if (t == "•") break
                if (t.isEmpty() || t in SEPARATORS || t == ",") continue
                val pt = pageType(run)
                if (pt == "MUSIC_PAGE_TYPE_ALBUM") break
                if (pt == null && (DURATION.matches(t) || YEAR.matches(t) || t.endsWith("views") || t.endsWith("plays"))) continue
                all += ArtistRef(t, if (pt in setOf("MUSIC_PAGE_TYPE_ARTIST", "MUSIC_PAGE_TYPE_USER_CHANNEL")) browseId(run) else null)
            }
            return all.ifEmpty { linked }
        }
        val firstSegment = runs.takeWhile { it.optString("text").trim() != "•" }.joinToString("") { it.optString("text") }.trim()
        if (firstSegment.isEmpty() || DURATION.matches(firstSegment) || firstSegment.endsWith("views") || firstSegment.endsWith("plays")) return emptyList()
        return firstSegment.split(Regex(", | & ")).map { ArtistRef(it.trim()) }.filter { it.name.isNotEmpty() }
    }

    // ---------------------------------------------------------------- items

    /** Parses one list row (musicResponsiveListItemRenderer). Returns null for podcasts and unknown rows. */
    fun listItem(r: JSONObject, hint: Hint = Hint.NONE): YtItem? {
        val title = col(r, 0)?.let { arr -> (0 until arr.length()).joinToString("") { arr.optJSONObject(it).optString("text") } }?.trim()
            ?: return null
        if (title.isEmpty()) return null
        val (label, rest) = splitLabel(col(r, 1).objects() + col(r, 2).objects().let { if (it.isEmpty()) it else listOf(JSONObject().put("text", " • ")) + it })
        val thumb = bestThumbnail(r.optJSONObject("thumbnail"))
        val navPage = pageType(r)
        val navId = browseId(r)
        val vid = videoId(r)

        if (label == "Episode" || label == "Podcast" || label == "Profile" || label == "Audiobook") return null
        if (navPage == "MUSIC_PAGE_TYPE_NON_MUSIC_AUDIO_TRACK_PAGE" || navPage == "MUSIC_PAGE_TYPE_PODCAST_SHOW_DETAIL_PAGE") return null

        if (vid != null && navId == null) {
            val vtype = musicVideoType(r)
            val isVideo = when {
                label == "Video" -> true
                label == "Song" -> false
                vtype != null -> vtype != "MUSIC_VIDEO_TYPE_ATV"
                else -> hint == Hint.VIDEO
            }
            val albumRun = rest.firstOrNull { pageType(it) == "MUSIC_PAGE_TYPE_ALBUM" }
            val duration = rest.firstNotNullOfOrNull { parseDuration(it.optString("text")) } ?: fixedText(r)?.let(::parseDuration)
            return SongItem(Song(
                id = vid, title = title, artists = artistsFrom(rest),
                album = albumRun?.optString("text"), albumId = browseId(albumRun),
                durationS = duration, thumbnail = thumb, explicit = explicit(r), isVideo = isVideo,
            ))
        }

        val id = navId ?: return null
        return when {
            navPage == "MUSIC_PAGE_TYPE_ALBUM" || navPage == "MUSIC_PAGE_TYPE_AUDIOBOOK" || label in setOf("Album", "Single", "EP") -> AlbumItem(
                browseId = id, title = title, artists = artistsFrom(rest),
                year = rest.firstNotNullOfOrNull { it.optString("text").trim().takeIf { t -> YEAR.matches(t) }?.toInt() },
                thumbnail = thumb, kind = label ?: "Album",
            )
            navPage == "MUSIC_PAGE_TYPE_ARTIST" || navPage == "MUSIC_PAGE_TYPE_LIBRARY_ARTIST" || label == "Artist" -> ArtistItem(
                browseId = id, title = title, thumbnail = thumb,
                subtitle = rest.joinToString("") { it.optString("text") }.trim().ifBlank { null },
            )
            navPage == "MUSIC_PAGE_TYPE_PLAYLIST" || label == "Playlist" || id.startsWith("VL") -> {
                val parts = rest.joinToString("") { it.optString("text") }.split("•").map { it.trim() }.filter { it.isNotEmpty() }
                val count = parts.lastOrNull { it.contains("song", true) || it.contains("track", true) || it.contains("episode", true) }
                PlaylistItem(id, title, parts.firstOrNull { it != count && !it.contains("views") }, count, thumb)
            }
            else -> null
        }
    }

    /** Parses a carousel tile (musicTwoRowItemRenderer) as used on home, artist and album pages. */
    fun twoRowItem(r: JSONObject): YtItem? {
        val titleRuns = runs(r.optJSONObject("title")).objects()
        val title = titleRuns.joinToString("") { it.optString("text") }.trim().ifEmpty { return null }
        val subtitleRuns = runs(r.optJSONObject("subtitle")).objects()
        val (label, rest) = splitLabel(subtitleRuns)
        val thumb = bestThumbnail(r.optJSONObject("thumbnailRenderer"))
        val nav = r.optJSONObject("navigationEndpoint")
        val watch = nav?.optJSONObject("watchEndpoint")
        if (watch != null) {
            val vid = watch.optString("videoId").ifEmpty { return null }
            val vtype = watch.optJSONObject("watchEndpointMusicSupportedConfigs")?.optJSONObject("watchEndpointMusicConfig")?.optString("musicVideoType")
            return SongItem(Song(vid, title, artistsFrom(rest), thumbnail = thumb, explicit = explicitBadges(r.optJSONArray("subtitleBadges")),
                isVideo = vtype != null && vtype != "MUSIC_VIDEO_TYPE_ATV"))
        }
        val browse = nav?.optJSONObject("browseEndpoint") ?: return null
        val id = browse.optString("browseId").ifEmpty { return null }
        val page = browse.optJSONObject("browseEndpointContextSupportedConfigs")?.optJSONObject("browseEndpointContextMusicConfig")?.optString("pageType")
        return when (page) {
            "MUSIC_PAGE_TYPE_ALBUM", "MUSIC_PAGE_TYPE_AUDIOBOOK" -> AlbumItem(
                id, title, artistsFrom(rest),
                subtitleRuns.firstNotNullOfOrNull { it.optString("text").trim().takeIf { t -> YEAR.matches(t) }?.toInt() },
                thumb, label ?: "Album",
            )
            "MUSIC_PAGE_TYPE_ARTIST" -> ArtistItem(id, title, thumb, subtitleRuns.joinToString("") { it.optString("text") }.trim().ifBlank { null })
            "MUSIC_PAGE_TYPE_PLAYLIST" -> {
                val parts = subtitleRuns.joinToString("") { it.optString("text") }.split("•").map { it.trim() }.filter { it.isNotEmpty() }
                val count = parts.lastOrNull { it.contains("song", true) || it.contains("track", true) }
                PlaylistItem(id, title, parts.firstOrNull { it != count && it != "Playlist" }, count, thumb)
            }
            else -> null
        }
    }

    // ---------------------------------------------------------------- search

    fun searchPage(root: JSONObject, hint: Hint = Hint.NONE): SearchPage {
        val contents = root.optJSONObject("contents")?.optJSONObject("tabbedSearchResultsRenderer")?.optJSONArray("tabs")
            ?.optJSONObject(0)?.optJSONObject("tabRenderer")?.optJSONObject("content")?.optJSONObject("sectionListRenderer")
            ?.optJSONArray("contents").objects()
        var top: YtItem? = null
        val topExtras = mutableListOf<YtItem>()
        val items = mutableListOf<YtItem>()
        var continuation: String? = null
        for (section in contents) {
            section.optJSONObject("musicCardShelfRenderer")?.let { card ->
                top = cardItem(card)
                card.optJSONArray("contents").objects().forEach { c -> c.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem(it, hint) }?.let(topExtras::add) }
            }
            section.optJSONObject("musicShelfRenderer")?.let { shelf ->
                shelf.optJSONArray("contents").objects().forEach { c -> c.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem(it, hint) }?.let(items::add) }
                continuation = continuation ?: nextContinuation(shelf)
            }
            section.optJSONObject("itemSectionRenderer")?.optJSONArray("contents").objects().forEach { c ->
                c.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem(it, hint) }?.let(items::add)
            }
        }
        return SearchPage(top, topExtras, items.distinctBy { it.key }, continuation)
    }

    fun continuationPage(root: JSONObject, hint: Hint = Hint.NONE): SearchPage {
        val shelf = root.optJSONObject("continuationContents")?.optJSONObject("musicShelfContinuation")
        if (shelf != null) {
            val items = shelf.optJSONArray("contents").objects().mapNotNull { c -> c.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem(it, hint) } }
            return SearchPage(items = items, continuation = nextContinuation(shelf))
        }
        val appended = root.optJSONArray("onResponseReceivedActions")?.optJSONObject(0)?.optJSONObject("appendContinuationItemsAction")
            ?.optJSONArray("continuationItems").objects()
        val items = appended.mapNotNull { c -> c.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem(it, hint) } }
        val next = appended.firstNotNullOfOrNull {
            it.optJSONObject("continuationItemRenderer")?.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")?.optString("token")?.ifEmpty { null }
        }
        return SearchPage(items = items, continuation = next)
    }

    fun nextContinuation(shelf: JSONObject): String? =
        shelf.optJSONArray("continuations")?.optJSONObject(0)?.let {
            it.optJSONObject("nextContinuationData") ?: it.optJSONObject("reloadContinuationData")
        }?.optString("continuation")?.ifEmpty { null }
            ?: shelf.optJSONArray("contents").objects().lastOrNull()?.optJSONObject("continuationItemRenderer")
                ?.optJSONObject("continuationEndpoint")?.optJSONObject("continuationCommand")?.optString("token")?.ifEmpty { null }

    private fun cardItem(card: JSONObject): YtItem? {
        val titleRun = runs(card.optJSONObject("title"))?.optJSONObject(0) ?: return null
        val title = titleRun.optString("text").trim()
        val subtitle = runs(card.optJSONObject("subtitle")).objects()
        val (label, rest) = splitLabel(subtitle)
        val thumb = bestThumbnail(card.optJSONObject("thumbnail"))
        val watch = titleRun.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")
        if (watch != null) {
            val vtype = watch.optJSONObject("watchEndpointMusicSupportedConfigs")?.optJSONObject("watchEndpointMusicConfig")?.optString("musicVideoType")
            return SongItem(Song(
                watch.optString("videoId"), title, artistsFrom(rest),
                album = rest.firstOrNull { pageType(it) == "MUSIC_PAGE_TYPE_ALBUM" }?.optString("text"),
                albumId = browseId(rest.firstOrNull { pageType(it) == "MUSIC_PAGE_TYPE_ALBUM" }),
                durationS = rest.firstNotNullOfOrNull { parseDuration(it.optString("text")) },
                thumbnail = thumb, isVideo = label == "Video" || (vtype != null && vtype != "MUSIC_VIDEO_TYPE_ATV"),
            ))
        }
        val id = browseId(titleRun) ?: return null
        return when (pageType(titleRun)) {
            "MUSIC_PAGE_TYPE_ARTIST" -> ArtistItem(id, title, thumb, rest.joinToString("") { it.optString("text") }.trim().ifBlank { null })
            "MUSIC_PAGE_TYPE_ALBUM" -> AlbumItem(id, title, artistsFrom(rest),
                rest.firstNotNullOfOrNull { it.optString("text").trim().takeIf { t -> YEAR.matches(t) }?.toInt() }, thumb, label ?: "Album")
            "MUSIC_PAGE_TYPE_PLAYLIST" -> PlaylistItem(id, title, rest.firstOrNull()?.optString("text"), null, thumb)
            else -> null
        }
    }

    fun suggestions(root: JSONObject): Suggestions {
        val queries = mutableListOf<String>()
        val items = mutableListOf<YtItem>()
        root.optJSONArray("contents").objects().forEach { sec ->
            sec.optJSONObject("searchSuggestionsSectionRenderer")?.optJSONArray("contents").objects().forEach { c ->
                c.optJSONObject("searchSuggestionRenderer")?.let { queries += text(it.optJSONObject("suggestion")) }
                c.optJSONObject("musicResponsiveListItemRenderer")?.let { listItem(it) }?.let(items::add)
            }
        }
        return Suggestions(queries.filter { it.isNotBlank() }, items)
    }
}
