package app.melodify.transfer

import app.melodify.data.ItemStatus
import app.melodify.data.JobStatus
import app.melodify.data.Library
import app.melodify.data.Song
import app.melodify.data.SongJson
import app.melodify.data.TransferItem
import app.melodify.youtube.SearchFilter
import app.melodify.youtube.SongItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

enum class Tier { EXACT, HIGH, POSSIBLE, NONE }

data class Scored(val song: Song, val score: Double, val tier: Tier)

data class MatchResult(val options: List<Scored>) {
    val best: Scored? get() = options.firstOrNull()
    val tier: Tier get() = best?.tier ?: Tier.NONE
    val isAuto: Boolean get() = tier == Tier.EXACT || tier == Tier.HIGH

    fun toJson(): String = JSONArray(options.map { JSONObject().put("song", SongJson.toJson(it.song)).put("score", it.score).put("tier", it.tier.name) }).toString()

    companion object {
        fun fromJson(s: String) = MatchResult(JSONArray(s).let { a ->
            List(a.length()) { a.getJSONObject(it).let { o -> Scored(SongJson.fromJson(o.getJSONObject("song")), o.getDouble("score"), Tier.valueOf(o.getString("tier"))) } }
        })
    }
}

/** What the user chose to transfer. */
data class TransferOptions(val includeLiked: Boolean, val playlistIds: Set<String>, val autoAcceptPossible: Boolean) {
    fun toJson(): String = JSONObject().put("includeLiked", includeLiked).put("playlistIds", JSONArray(playlistIds.toList()))
        .put("autoAcceptPossible", autoAcceptPossible).toString()
}

data class PlaylistReport(val name: String, val copied: Int, val total: Int)

data class TransferReport(
    val likedAdded: Int, val likedAlready: Int, val likedMissing: Int,
    val playlists: List<PlaylistReport>, val notFound: Int, val skipped: Int,
) {
    fun toJson(): String = JSONObject().put("likedAdded", likedAdded).put("likedAlready", likedAlready).put("likedMissing", likedMissing)
        .put("notFound", notFound).put("skipped", skipped)
        .put("playlists", JSONArray(playlists.map { JSONObject().put("name", it.name).put("copied", it.copied).put("total", it.total) })).toString()

    companion object {
        fun fromJson(s: String) = JSONObject(s).let { o ->
            TransferReport(o.optInt("likedAdded"), o.optInt("likedAlready"), o.optInt("likedMissing"),
                o.optJSONArray("playlists")?.let { a -> List(a.length()) { a.getJSONObject(it).let { p -> PlaylistReport(p.getString("name"), p.getInt("copied"), p.getInt("total")) } } }.orEmpty(),
                o.optInt("notFound"), o.optInt("skipped"))
        }
    }
}

sealed interface TransferPhase {
    data object Idle : TransferPhase
    data class Matching(val jobId: Long, val done: Int, val total: Int, val current: String) : TransferPhase
    data class Review(val jobId: Long, val uncertain: List<Pair<SourceTrack, MatchResult>>, val matched: Int, val total: Int) : TransferPhase
    data class Writing(val jobId: Long) : TransferPhase
    data class Done(val jobId: Long, val report: TransferReport) : TransferPhase
    data class Failed(val jobId: Long?, val message: String) : TransferPhase
}

/**
 * Moves a library from another service into Melodify.
 *  1. every unique track is searched on YouTube Music and scored (cached, so a stopped job resumes),
 *  2. uncertain matches wait for the user,
 *  3. liked songs and playlists are written, skipping duplicates; playlists keep their name and order,
 *  4. a report and per-song status are saved for history and retries.
 */
class TransferEngine(
    private val library: Library,
    private val search: suspend (String, SearchFilter) -> List<Song>,
    private val pauseMs: Long = 200,
) {
    private val _phase = MutableStateFlow<TransferPhase>(TransferPhase.Idle)
    val phase: StateFlow<TransferPhase> = _phase.asStateFlow()

    fun reset() { _phase.value = TransferPhase.Idle }

    /** Finds a track on YouTube Music: songs first, then videos when nothing scores high. */
    suspend fun find(t: SourceTrack, broad: Boolean = false): MatchResult {
        val artist = t.artists.firstOrNull().orEmpty()
        val q = if (broad) Matcher.queryTitle(t.title) else (Matcher.queryTitle(t.title) + " " + artist).trim()
        var ranked = Matcher.rank(t, search(q, SearchFilter.SONGS))
        if ((ranked.firstOrNull()?.score ?: 0.0) < Matcher.HIGH) {
            delay(pauseMs)
            ranked = (ranked + Matcher.rank(t, search(q, SearchFilter.VIDEOS))).sortedByDescending { it.score }
        }
        delay(pauseMs)
        return MatchResult(ranked.distinctBy { it.song.id }.take(3))
    }

    private fun cached(key: String): MatchResult? = library.matchOptions(key)?.let { (json, chosen) ->
        val r = MatchResult.fromJson(json)
        if (chosen == null) r else {
            val pick = r.options.firstOrNull { it.song.id == chosen } ?: return@let r
            MatchResult(listOf(pick.copy(tier = Tier.EXACT)) + r.options.filter { it.song.id != chosen })
        }
    }

    /** Step 1 and 2. Ends in Review (when the user must check songs) or goes straight on to writing. */
    suspend fun run(source: SourceLibrary, options: TransferOptions, destination: String = "melodify"): Long = withContext(Dispatchers.IO) {
        val tracks = source.uniqueTracks(options.includeLiked, options.playlistIds).values.toList()
        val jobId = library.createJob(source.source, destination, options.toJson())
        try {
            val done = AtomicInteger(0)
            val gate = Semaphore(3)
            _phase.value = TransferPhase.Matching(jobId, 0, tracks.size, "")
            coroutineScope {
                tracks.forEach { t ->
                    launch {
                        gate.withPermit {
                            coroutineContext.ensureActive()
                            if (cached(t.key) == null) runCatching { find(t) }.onSuccess { library.saveMatch(t.key, it.toJson()) }
                            _phase.value = TransferPhase.Matching(jobId, done.incrementAndGet(), tracks.size, "${t.title} - ${t.artists.joinToString(", ")}")
                        }
                    }
                }
            }
            val unsearched = tracks.count { cached(it.key) == null }
            if (unsearched > 0) {
                library.updateJob(jobId, JobStatus.FAILED, JSONObject().put("error", "$unsearched songs could not be searched").toString())
                _phase.value = TransferPhase.Failed(jobId, "$unsearched songs could not be searched. Check your connection, then start again: songs already found are remembered.")
                return@withContext jobId
            }
            val uncertain = tracks.mapNotNull { t -> cached(t.key)?.takeIf { it.tier == Tier.POSSIBLE }?.let { t to it } }
            if (uncertain.isNotEmpty() && !options.autoAcceptPossible) {
                library.updateJob(jobId, JobStatus.REVIEW)
                _phase.value = TransferPhase.Review(jobId, uncertain, tracks.count { cached(it.key)?.isAuto == true }, tracks.size)
            } else {
                write(jobId, source, options, accepted = uncertain.associate { (t, r) -> t.key to r.best!!.song })
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) {
                library.updateJob(jobId, JobStatus.CANCELLED); _phase.value = TransferPhase.Idle; throw e
            }
            library.updateJob(jobId, JobStatus.FAILED, JSONObject().put("error", e.message ?: e.toString()).toString())
            _phase.value = TransferPhase.Failed(jobId, e.message ?: "The transfer stopped unexpectedly.")
        }
        jobId
    }

    /** Step 3 and 4: write to the Melodify library and save the report. */
    suspend fun write(jobId: Long, source: SourceLibrary, options: TransferOptions, accepted: Map<String, Song>) = withContext(Dispatchers.IO) {
        _phase.value = TransferPhase.Writing(jobId)
        accepted.forEach { (key, song) -> library.chooseMatch(key, song.id) }
        fun resolve(t: SourceTrack): Song? = accepted[t.key] ?: cached(t.key)?.takeIf { it.isAuto }?.best?.song
        val items = mutableListOf<TransferItem>()
        fun item(t: SourceTrack, kind: String, status: ItemStatus, song: Song?) {
            items += TransferItem(0, jobId, t.key, kind, t.title, t.artists.joinToString(", "), status, song?.id, cached(t.key)?.best?.score, null)
        }
        var likedAdded = 0; var likedAlready = 0; var likedMissing = 0
        val reports = mutableListOf<PlaylistReport>()
        val now = System.currentTimeMillis()
        library.transaction {
            if (options.includeLiked) source.liked.forEachIndexed { i, t ->
                val s = resolve(t)
                when {
                    s == null -> { likedMissing++; item(t, "liked", statusFor(t), null) }
                    // Spotify lists newest likes first: keep that order with descending timestamps.
                    library.likeIfNot(s, now - i * 1000L) -> { likedAdded++; item(t, "liked", ItemStatus.TRANSFERRED, s) }
                    else -> { likedAlready++; item(t, "liked", ItemStatus.DUPLICATE, s) }
                }
            }
            source.playlists.filter { it.id in options.playlistIds }.forEach { p ->
                val songs = p.tracks.mapNotNull { t ->
                    val s = resolve(t)
                    item(t, "playlist:${p.name}", if (s == null) statusFor(t) else ItemStatus.TRANSFERRED, s)
                    s
                }
                val id = library.playlistBySource(source.source, p.id) ?: library.createPlaylist(p.name, p.description, source.source, p.id)
                library.renamePlaylist(id, p.name)
                library.replacePlaylistSongs(id, songs)
                reports += PlaylistReport(p.name, songs.size, p.tracks.size)
            }
        }
        library.addItems(jobId, items)
        val report = TransferReport(likedAdded, likedAlready, likedMissing, reports,
            notFound = items.count { it.status == ItemStatus.NOT_FOUND }, skipped = items.count { it.status == ItemStatus.SKIPPED })
        library.updateJob(jobId, JobStatus.DONE, report.toJson())
        _phase.value = TransferPhase.Done(jobId, report)
    }

    private fun statusFor(t: SourceTrack): ItemStatus = if (cached(t.key)?.tier == Tier.POSSIBLE) ItemStatus.SKIPPED else ItemStatus.NOT_FOUND

    /**
     * Retry: searches again for songs that were not found (a broader search by title), and adds the
     * ones that now match. Returns how many were added.
     */
    suspend fun retryNotFound(jobId: Long, source: SourceLibrary): Int = withContext(Dispatchers.IO) {
        val failed = library.items(jobId).filter { it.status == ItemStatus.NOT_FOUND }
        val byKey = (source.liked + source.playlists.flatMap { it.tracks }).associateBy { it.key }
        var added = 0
        for (item in failed) {
            val t = byKey[item.sourceKey] ?: continue
            val r = runCatching { find(t, broad = true) }.getOrNull() ?: continue
            if (!r.isAuto) continue
            val song = r.best!!.song
            library.saveMatch(t.key, r.toJson(), chosen = song.id, decidedBy = "retry")
            library.transaction {
                if (item.kind == "liked") library.likeIfNot(song, System.currentTimeMillis())
                else {
                    val p = source.playlists.firstOrNull { "playlist:${it.name}" == item.kind }
                    val pid = p?.let { library.playlistBySource(source.source, it.id) }
                    if (pid != null) library.addToPlaylist(pid, listOf(song))
                }
            }
            library.setItemStatus(item.id, ItemStatus.TRANSFERRED, song.id)
            added++
        }
        added
    }
}
