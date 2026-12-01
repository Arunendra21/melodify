package app.melodify.ui.transfer

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.melodify.App
import app.melodify.data.JobStatus
import app.melodify.data.Song
import app.melodify.spotify.Spotify
import app.melodify.spotify.SpotifySession
import app.melodify.transfer.SourceLibrary
import app.melodify.transfer.TransferOptions
import app.melodify.transfer.TransferPhase
import app.melodify.transfer.TransferService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Steps of the transfer setup, shown one at a time. */
enum class Step { SOURCE, CONNECT, READING, CHOOSE, RUNNING }

class TransferViewModel(private val app: App) : ViewModel() {
    var step by mutableStateOf(Step.SOURCE); private set
    var source by mutableStateOf<SourceLibrary?>(TransferService.savedSource(app)); private set
    var readProgress by mutableStateOf(""); private set
    var error by mutableStateOf<String?>(null); private set
    var includeLiked by mutableStateOf(app.settings.importLiked.value)
    var selected by mutableStateOf<Set<String>>(emptySet())
    var autoAccept by mutableStateOf(app.settings.autoAcceptPossible.value)
    var connectedAs by mutableStateOf(if (SpotifySession.token != null) SpotifySession.username ?: "your account" else null); private set

    init {
        // A job left "running" by a process that was killed is marked interrupted; matches it made are kept.
        viewModelScope.launch(Dispatchers.IO) {
            if (app.transfer.phase.value == TransferPhase.Idle) app.library.jobs().first()
                .filter { it.status == JobStatus.RUNNING }.forEach { app.library.updateJob(it.id, JobStatus.FAILED, """{"error":"Interrupted. Start again to continue."}""") }
        }
        if (app.transfer.phase.value !is TransferPhase.Idle) step = Step.RUNNING
    }

    fun chooseSpotify() { error = null; step = if (SpotifySession.token != null) Step.CHOOSE.takeIf { source?.source == "spotify" } ?: Step.CONNECT else Step.CONNECT }
    fun back() { step = when (step) { Step.CHOOSE -> Step.CONNECT; Step.CONNECT -> Step.SOURCE; else -> Step.SOURCE } }

    fun onLoggedIn() { connectedAs = SpotifySession.username ?: "your account"; readSpotify() }

    /** Uses the Spotify login saved inside a Meld backup. */
    fun useMeldBackup(file: File) {
        error = null
        viewModelScope.launch {
            val login = withContext(Dispatchers.IO) { SpotifySession.meldLogin(file) }
            if (login == null) { error = "This Meld backup isn't logged in to Spotify. Log in to Spotify in Meld first, or log in here."; return@launch }
            step = Step.READING; readProgress = "Connecting with Meld's Spotify login…"
            val ok = withContext(Dispatchers.IO) { SpotifySession.signInWithMeld(login) }
            if (!ok) { step = Step.CONNECT; error = "Couldn't use Meld's Spotify login. Log in here instead."; return@launch }
            connectedAs = login.username ?: "your account"
            readSpotify()
        }
    }

    fun readSpotify() {
        val token = SpotifySession.token ?: run { step = Step.CONNECT; return }
        step = Step.READING; error = null
        viewModelScope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val sp = Spotify(token, Spotify.Hashes(HashMap(SpotifySession.capturedHashes)).apply { loadRemote() })
                    val liked = sp.likedSongs { n, total -> readProgress = "Reading liked songs… $n of $total" }
                    val pls = sp.playlists()
                    pls.forEachIndexed { i, p -> readProgress = "Reading playlist ${i + 1} of ${pls.size}: ${p.name}"; p.tracks += sp.playlistTracks(p.id) }
                    SourceLibrary("spotify", liked, pls).also { TransferService.saveSource(app, it) }
                }
            }.onSuccess { lib ->
                source = lib
                selected = if (app.settings.importAllPlaylists.value) lib.playlists.map { it.id }.toSet() else emptySet()
                step = Step.CHOOSE
            }.onFailure { e ->
                step = Step.CONNECT
                error = "Couldn't read your Spotify library: ${e.message ?: "unknown error"}"
            }
        }
    }

    /** Files and Meld backups hand over an already-read library. */
    fun useLibrary(lib: SourceLibrary) {
        TransferService.saveSource(app, lib)
        source = lib
        includeLiked = lib.liked.isNotEmpty()
        selected = lib.playlists.map { it.id }.toSet()
        step = Step.CHOOSE
    }

    fun start(ctx: Context) {
        val opts = TransferOptions(includeLiked, selected, autoAccept)
        app.settings.importLiked.value = includeLiked
        app.settings.autoAcceptPossible.value = autoAccept
        TransferService.start(ctx, opts)
        step = Step.RUNNING
    }

    fun finishReview(ctx: Context, jobId: Long, accepted: Map<String, Song>) {
        TransferService.finish(ctx, jobId, TransferOptions(includeLiked, selected, autoAccept), accepted)
    }

    fun stop(ctx: Context) = ctx.startService(android.content.Intent(ctx, TransferService::class.java).setAction(TransferService.ACTION_STOP))

    fun newTransfer() { app.transfer.reset(); step = Step.SOURCE }
}
