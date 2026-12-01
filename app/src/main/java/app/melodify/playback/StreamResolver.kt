package app.melodify.playback

import com.metrolist.innertubex.InnerTube
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.compression.ContentEncoding
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import java.util.concurrent.ConcurrentHashMap

/** A playable stream for one song. */
data class ResolvedStream(
    val videoId: String,
    val url: String,
    val headers: Map<String, String>,
    val mimeType: String?,
    val bitrate: Int?,
    val loudnessDb: Double?,
    val expiresAtMs: Long,
    val client: String,
)

/**
 * Turns a YouTube video id into a direct audio URL using InnerTubeX, the maintained extraction
 * library also used by Meld and Metrolist. URLs are cached until they expire; a URL the server
 * rejects is dropped so the next attempt extracts a fresh one.
 */
class StreamResolver(private val quality: () -> Int) {
    private val cache = ConcurrentHashMap<String, ResolvedStream>()

    private val extractor: InnerTubeExtractor by lazy {
        val http = HttpClient(OkHttp) {
            expectSuccess = false
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true }) }
            install(ContentEncoding) { gzip(0.9F); deflate(0.8F) }
        }
        val innerTube = InnerTube(httpClient = http)
        val store = RemotePlayerConfigStore(httpClient = http, repository = PlayerConfigRepository.disabled())
        val cipher = YouTubeCipherService(http, store)
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(http, innerTube, store, cipherService = cipher),
            cipherService = cipher,
            innerTube = innerTube,
        )
    }

    fun cached(videoId: String): ResolvedStream? = cache[videoId]?.takeIf { it.expiresAtMs > System.currentTimeMillis() + 60_000 }

    fun invalidate(videoId: String) { cache.remove(videoId) }

    suspend fun resolve(videoId: String): ResolvedStream {
        cached(videoId)?.let { return it }
        val q = when (quality()) { 0 -> AudioQuality.LOW; 1 -> AudioQuality.AUTO; else -> AudioQuality.HIGH }
        val hints = ContentHints(wantVideo = false).withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = false)
        val s: ExtractedStream = extractor.extract(videoId = videoId, hints = hints, audioQuality = q)
            ?: throw PlaybackException("This song can't be played right now.")
        if (s.audioUrl.isBlank()) throw PlaybackException("No playable stream was found for this song.")
        val expires = s.expiresAt?.toEpochMilliseconds() ?: (System.currentTimeMillis() + 5 * 60 * 60 * 1000L)
        return ResolvedStream(videoId, s.audioUrl, s.headers, s.mimeType, s.bitrate, s.perceptualLoudnessDb ?: s.loudnessDb, expires, s.clientName)
            .also { cache[videoId] = it }
    }

    class PlaybackException(message: String) : Exception(message)
}
