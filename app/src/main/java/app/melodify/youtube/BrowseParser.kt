package app.melodify.youtube

import app.melodify.data.ArtistRef
import app.melodify.data.Song
import org.json.JSONArray
import org.json.JSONObject

data class HomeSection(val title: String, val strapline: String?, val items: List<YtItem>)
data class HomePage(val sections: List<HomeSection>, val continuation: String?)

data class AlbumPage(
    val browseId: String,
    val title: String,
    val kind: String,
    val artists: List<ArtistRef>,
    val year: Int?,
    val thumbnail: String?,
    val description: String?,
    val stats: String?,
    val playlistId: String?,
    val tracks: List<Song>,
    val more: List<HomeSection>,
)

data class ArtistPage(
    val browseId: String,
    val name: String,
    val thumbnail: String?,
    val description: String?,
    val audience: String?,
    val topSongs: List<Song>,
    val topSongsBrowseId: String?,
    val sections: List<HomeSection>,
)

data class PlaylistPage(
    val browseId: String,
    val title: String,
    val author: String?,
    val thumbnail: String?,
    val description: String?,
    val stats: String?,
    val songs: List<Song>,
    val continuation: String?,
)

data class NextPage(val songs: List<Song>, val continuation: String?)

/** Parsers for browse pages (home, album, artist, playlist) and the "up next" queue. */
object BrowseParser {
    private fun JSONArray?.objects(): List<JSONObject> = if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject.path(vararg keys: String): JSONObject? = keys.fold(this as JSONObject?) { o, k -> o?.optJSONObject(k) }
    private val YEAR = Regex("^(19|20)\\d{2}$")

    // ---------------------------------------------------------------- home

    fun carousel(c: JSONObject): HomeSection? {
        val header = c.path("header", "musicCarouselShelfBasicHeaderRenderer")
        val title = YtParser.text(header?.optJSONObject("title")).ifBlank { return null }
        val strap = YtParser.text(header?.optJSONObject("strapline")).ifBlank { null }
        val items = c.optJSONArray("contents").objects().mapNotNull { x ->
            x.optJSONObject("musicTwoRowItemRenderer")?.let(YtParser::twoRowItem)
                ?: x.optJSONObject("musicResponsiveListItemRenderer")?.let { YtParser.listItem(it) }
        }
        return if (items.isEmpty()) null else HomeSection(title, strap, items)
    }

    private fun sectionsFrom(contents: List<JSONObject>): List<HomeSection> = contents.mapNotNull { s ->
        s.optJSONObject("musicCarouselShelfRenderer")?.let(::carousel)
    }

    private fun sectionListContinuation(list: JSONObject?): String? =
        list?.optJSONArray("continuations")?.optJSONObject(0)?.optJSONObject("nextContinuationData")?.optString("continuation")?.ifEmpty { null }

    fun home(root: JSONObject): HomePage {
        val list = root.path("contents", "singleColumnBrowseResultsRenderer")?.optJSONArray("tabs")?.optJSONObject(0)
            ?.path("tabRenderer", "content", "sectionListRenderer")
        return HomePage(sectionsFrom(list?.optJSONArray("contents").objects()), sectionListContinuation(list))
    }

    fun homeContinuation(root: JSONObject): HomePage {
        val list = root.path("continuationContents", "sectionListContinuation")
        return HomePage(sectionsFrom(list?.optJSONArray("contents").objects()), sectionListContinuation(list))
    }

    // ---------------------------------------------------------------- album

    private data class Header(val title: String, val subtitle: List<JSONObject>, val strap: List<JSONObject>, val thumb: String?, val description: String?, val second: String?)

    private fun responsiveHeader(root: JSONObject): Header? {
        val tabs = root.path("contents", "twoColumnBrowseResultsRenderer")?.optJSONArray("tabs") ?: return null
        val h = tabs.optJSONObject(0)?.path("tabRenderer", "content", "sectionListRenderer")?.optJSONArray("contents")?.optJSONObject(0)
            ?.optJSONObject("musicResponsiveHeaderRenderer") ?: return null
        val description = h.path("description", "musicDescriptionShelfRenderer", "description")?.let(YtParser::text)?.ifBlank { null }
        return Header(
            YtParser.text(h.optJSONObject("title")),
            YtParser.runs(h.optJSONObject("subtitle")).objects(),
            YtParser.runs(h.optJSONObject("straplineTextOne")).objects(),
            YtParser.bestThumbnail(h.optJSONObject("thumbnail")),
            description,
            YtParser.text(h.optJSONObject("secondSubtitle")).ifBlank { null },
        )
    }

    private fun secondary(root: JSONObject) =
        root.path("contents", "twoColumnBrowseResultsRenderer", "secondaryContents", "sectionListRenderer")?.optJSONArray("contents").objects()

    fun album(browseId: String, root: JSONObject): AlbumPage {
        val h = responsiveHeader(root) ?: error("Album page has no header")
        val subtitleTexts = h.subtitle.map { it.optString("text").trim() }.filter { it.isNotEmpty() && it != "•" }
        val kind = subtitleTexts.firstOrNull { it in setOf("Album", "Single", "EP", "Audiobook") } ?: "Album"
        val year = subtitleTexts.firstNotNullOfOrNull { if (YEAR.matches(it)) it.toInt() else null }
        val artists = YtParser.artistsFrom(h.strap).ifEmpty { YtParser.artistsFrom(h.subtitle.drop(2)) }
        val playlistId = root.path("microformat", "microformatDataRenderer")?.optString("urlCanonical")
            ?.substringAfter("list=", "")?.ifEmpty { null }
        val sections = secondary(root)
        val tracks = sections.firstNotNullOfOrNull { it.optJSONObject("musicShelfRenderer") }?.optJSONArray("contents").objects()
            .mapNotNull { c -> c.optJSONObject("musicResponsiveListItemRenderer")?.let { YtParser.listItem(it, YtParser.Hint.SONG) } as? SongItem }
            .map { it.song.copy(
                album = it.song.album ?: h.title, albumId = it.song.albumId ?: browseId,
                thumbnail = it.song.thumbnail ?: h.thumb,
                artists = it.song.artists.ifEmpty { artists },
            ) }
        return AlbumPage(browseId, h.title, kind, artists, year, h.thumb, h.description, h.second, playlistId, tracks,
            sections.mapNotNull { it.optJSONObject("musicCarouselShelfRenderer")?.let(::carousel) })
    }

    // ---------------------------------------------------------------- playlist

    fun playlist(browseId: String, root: JSONObject): PlaylistPage {
        val h = responsiveHeader(root)
        val shelf = secondary(root).firstNotNullOfOrNull { it.optJSONObject("musicPlaylistShelfRenderer") ?: it.optJSONObject("musicShelfRenderer") }
        val contents = shelf?.optJSONArray("contents").objects()
        val songs = contents.mapNotNull { c -> (c.optJSONObject("musicResponsiveListItemRenderer")?.let { YtParser.listItem(it, YtParser.Hint.SONG) } as? SongItem)?.song }
        val continuation = contents.lastOrNull()?.path("continuationItemRenderer", "continuationEndpoint", "continuationCommand")?.optString("token")?.ifEmpty { null }
            ?: shelf?.let(YtParser::nextContinuation)
        return PlaylistPage(
            browseId, h?.title ?: "Playlist",
            h?.strap?.joinToString("") { it.optString("text") }?.ifBlank { null }
                ?: h?.subtitle?.map { it.optString("text").trim() }?.firstOrNull { it.isNotEmpty() && it != "•" && it != "Playlist" },
            h?.thumb, h?.description, h?.second, songs, continuation,
        )
    }

    fun playlistContinuation(root: JSONObject): Pair<List<Song>, String?> {
        val page = YtParser.continuationPage(root, YtParser.Hint.SONG)
        return page.items.mapNotNull { (it as? SongItem)?.song } to page.continuation
    }

    // ---------------------------------------------------------------- artist

    fun artist(browseId: String, root: JSONObject): ArtistPage {
        val header = root.optJSONObject("header")?.let { it.optJSONObject("musicImmersiveHeaderRenderer") ?: it.optJSONObject("musicVisualHeaderRenderer") }
        val name = YtParser.text(header?.optJSONObject("title")).ifBlank { "Artist" }
        val thumb = YtParser.bestThumbnail(header?.optJSONObject("thumbnail"))
        val description = YtParser.text(header?.optJSONObject("description")).ifBlank { null }
        val audience = YtParser.text(header?.optJSONObject("monthlyListenerCount")).ifBlank { null }
            ?: YtParser.text(header?.path("subscriptionButton", "subscribeButtonRenderer", "subscriberCountText")).ifBlank { null }
        val contents = root.path("contents", "singleColumnBrowseResultsRenderer")?.optJSONArray("tabs")?.optJSONObject(0)
            ?.path("tabRenderer", "content", "sectionListRenderer")?.optJSONArray("contents").objects()
        val topShelf = contents.firstNotNullOfOrNull { it.optJSONObject("musicShelfRenderer") }
        val topSongs = topShelf?.optJSONArray("contents").objects().mapNotNull { c ->
            (c.optJSONObject("musicResponsiveListItemRenderer")?.let { YtParser.listItem(it, YtParser.Hint.SONG) } as? SongItem)?.song
        }
        val topId = topShelf?.path("bottomEndpoint", "browseEndpoint")?.optString("browseId")?.ifEmpty { null }
            ?: topShelf?.optJSONObject("title")?.let { YtParser.runs(it)?.optJSONObject(0) }?.let(YtParser::browseId)
        val desc = description ?: contents.firstNotNullOfOrNull { it.optJSONObject("musicDescriptionShelfRenderer") }
            ?.let { YtParser.text(it.optJSONObject("description")) }?.ifBlank { null }
        return ArtistPage(browseId, name, thumb, desc, audience, topSongs, topId,
            contents.mapNotNull { it.optJSONObject("musicCarouselShelfRenderer")?.let(::carousel) })
    }

    // ---------------------------------------------------------------- up next / radio

    private fun panelSong(v: JSONObject): Song? {
        val id = v.optString("videoId").ifEmpty { return null }
        val title = YtParser.text(v.optJSONObject("title")).ifBlank { return null }
        val byline = YtParser.runs(v.optJSONObject("longBylineText")).objects()
        val albumRun = byline.firstOrNull { YtParser.pageType(it) == "MUSIC_PAGE_TYPE_ALBUM" }
        val vtype = v.path("navigationEndpoint", "watchEndpoint", "watchEndpointMusicSupportedConfigs", "watchEndpointMusicConfig")?.optString("musicVideoType")
        return Song(
            id = id, title = title, artists = YtParser.artistsFrom(byline),
            album = albumRun?.optString("text"), albumId = YtParser.browseId(albumRun),
            durationS = YtParser.parseDuration(YtParser.text(v.optJSONObject("lengthText"))),
            thumbnail = YtParser.bestThumbnail(v.optJSONObject("thumbnail")),
            isVideo = vtype != null && vtype != "MUSIC_VIDEO_TYPE_ATV",
        )
    }

    private fun panelItems(contents: List<JSONObject>) = contents.mapNotNull { c ->
        (c.optJSONObject("playlistPanelVideoRenderer")
            ?: c.path("playlistPanelVideoWrapperRenderer", "primaryRenderer", "playlistPanelVideoRenderer"))?.let(::panelSong)
    }

    private fun panelContinuation(panel: JSONObject?) = panel?.optJSONArray("continuations")?.optJSONObject(0)?.let {
        it.optJSONObject("nextRadioContinuationData") ?: it.optJSONObject("nextContinuationData")
    }?.optString("continuation")?.ifEmpty { null }

    fun next(root: JSONObject): NextPage {
        val panel = root.path("contents", "singleColumnMusicWatchNextResultsRenderer", "tabbedRenderer", "watchNextTabbedResultsRenderer")
            ?.optJSONArray("tabs")?.optJSONObject(0)?.path("tabRenderer", "content", "musicQueueRenderer", "content", "playlistPanelRenderer")
        return NextPage(panelItems(panel?.optJSONArray("contents").objects()), panelContinuation(panel))
    }

    fun nextContinuation(root: JSONObject): NextPage {
        val panel = root.path("continuationContents", "playlistPanelContinuation")
        return NextPage(panelItems(panel?.optJSONArray("contents").objects()), panelContinuation(panel))
    }
}
