package app.melodify.youtube

import app.melodify.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * YouTube Music's public web endpoints (no account). Search, suggestions and browse pages.
 * Region and language follow the user's settings so results match what they expect locally.
 */
class YouTubeMusic(
    private val region: () -> String = { "IN" },
    private val language: () -> String = { "en" },
    private val transport: (String, String) -> String = { url, body -> Http.post(url, body, HEADERS) },
) {
    private fun clientVersion() = "1." + SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) + ".01.00"

    private fun body(extra: JSONObject.() -> Unit) = JSONObject()
        .put("context", JSONObject().put("client", JSONObject()
            .put("clientName", "WEB_REMIX").put("clientVersion", clientVersion())
            .put("hl", language()).put("gl", region())))
        .apply(extra)

    suspend fun post(endpoint: String, extra: JSONObject.() -> Unit): JSONObject = withContext(Dispatchers.IO) {
        JSONObject(transport("$BASE$endpoint?prettyPrint=false", body(extra).toString()))
    }

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL): SearchPage {
        val root = post("search") { put("query", query); filter.params?.let { put("params", it) } }
        return YtParser.searchPage(root, hint(filter))
    }

    suspend fun searchMore(continuation: String, filter: SearchFilter): SearchPage =
        YtParser.continuationPage(post("search") { put("continuation", continuation) }, hint(filter))

    suspend fun suggestions(input: String): Suggestions =
        YtParser.suggestions(post("music/get_search_suggestions") { put("input", input) })

    private fun hint(f: SearchFilter) = when (f) {
        SearchFilter.SONGS -> YtParser.Hint.SONG
        SearchFilter.VIDEOS -> YtParser.Hint.VIDEO
        else -> YtParser.Hint.NONE
    }

    companion object {
        const val BASE = "https://music.youtube.com/youtubei/v1/"
        val HEADERS = mapOf(
            "Content-Type" to "application/json",
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "User-Agent" to "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:128.0) Gecko/20100101 Firefox/128.0",
        )
    }
}
