package app.melodify.ui.transfer

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.melodify.App
import app.melodify.data.ItemStatus
import app.melodify.data.JobStatus
import app.melodify.data.Song
import app.melodify.spotify.SpotifyLoginActivity
import app.melodify.transfer.TransferPhase
import app.melodify.transfer.TransferReport
import app.melodify.transfer.TransferService
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Route
import app.melodify.ui.components.Artwork
import app.melodify.ui.components.EmptyState
import app.melodify.ui.components.Pill
import app.melodify.ui.screens.TopBar
import app.melodify.ui.theme.Brand
import app.melodify.ui.theme.LocalExtra
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Platforms people ask about, with the honest reason they can't be connected. */
private val unavailable = listOf(
    "Apple Music" to "Needs a paid Apple developer account; not connected yet.",
    "Deezer" to "Deezer is not accepting new developer apps.",
    "Amazon Music" to "Amazon's API is invite-only (closed beta).",
    "TIDAL" to "TIDAL is not available in every country, including India.",
    "Qobuz" to "Qobuz does not give access to new apps.",
    "SoundCloud" to "SoundCloud restricts new API access.",
)

@Composable
fun TransferScreen() {
    val app = App.get(LocalContext.current)
    val vm: TransferViewModel = viewModel { TransferViewModel(app) }
    val phase by app.transfer.phase.collectAsState()
    val ctx = LocalContext.current
    val login = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK) vm.onLoggedIn()
    }
    when {
        vm.step == Step.RUNNING || phase !is TransferPhase.Idle -> RunningView(vm, phase)
        vm.step == Step.CONNECT -> ConnectView(vm, onLogin = { login.launch(Intent(ctx, SpotifyLoginActivity::class.java)) })
        vm.step == Step.READING -> Column(Modifier.fillMaxSize()) {
            TopBar("Spotify")
            EmptyState(Icons.Rounded.SwapHoriz, "Reading your library", vm.readProgress.ifBlank { "Connecting to Spotify…" })
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = Space.xxl))
        }
        vm.step == Step.CHOOSE && vm.source != null -> ChooseView(vm)
        else -> SourceView(vm)
    }
}

@Composable
private fun SourceView(vm: TransferViewModel) {
    val nav = LocalNavigator.current
    val app = App.get(LocalContext.current)
    val jobs by remember { app.library.jobs() }.collectAsState(emptyList())
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item {
            TopBar("Transfer") {
                TextButton(onClick = { nav.push(Route.Compare) }) { Text("Compare") }
                TextButton(onClick = { nav.push(Route.TransferHistory) }) { Icon(Icons.Rounded.History, null); Spacer(Modifier.width(6.dp)); Text("History") }
            }
            if (app.settings.resyncDue()) ResyncBanner { vm.chooseSpotify() }
            Box(Modifier.padding(horizontal = Space.gutter).fillMaxWidth()
                .background(Brush.linearGradient(listOf(Brand.IrisDeep, Brand.Iris, Brand.Coral)), MaterialTheme.shapes.large).padding(Space.xl)) {
                Column {
                    Text("Bring your music", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    Text("Move liked songs and playlists into Melodify. Every song is matched carefully, and you check the uncertain ones before anything is added.",
                        style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
                }
            }
            Text("FROM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm))
        }
        item { SourceCard(Icons.Rounded.MusicNote, "Spotify", "Liked songs and playlists. Free accounts work.", Color(0xFF1DB954)) { vm.chooseSpotify() } }
        item { ImportExportCards(vm) }
        item { Text("NOT AVAILABLE YET", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm)) }
        items(unavailable) { (name, why) ->
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(Space.md))
                Column { Text(name, style = MaterialTheme.typography.titleSmall); Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
        if (jobs.isNotEmpty()) item {
            Text("RECENT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm))
        }
        items(jobs.take(3), key = { it.id }) { JobRow(it) }
    }
}

@Composable
fun SourceCard(icon: ImageVector, title: String, text: String, color: Color, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 5.dp)) {
        Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).background(color.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, tint = color) }
            Spacer(Modifier.width(Space.lg))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ConnectView(vm: TransferViewModel, onLogin: () -> Unit) {
    val ctx = LocalContext.current
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        copyToCache(ctx, uri, "picked_meld.backup")?.let(vm::useMeldBackup)
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item { TopBar("Connect Spotify", onBack = vm::back) }
        vm.error?.let { e -> item { ErrorBanner(e) } }
        item {
            Column(Modifier.padding(horizontal = Space.gutter)) {
                Text("Choose one way to connect. Melodify only reads your library; nothing on Spotify is changed.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.lg))
                OptionCard("Log in to Spotify", "Type your details into Spotify's own page. Melodify never sees your password.", "Log in", onLogin)
                OptionCard("Already logged in inside Meld?", "In Meld: Settings → Backup & restore → Backup. Pick that file and Melodify uses Meld's Spotify login.", "Choose Meld backup") {
                    pick.launch(arrayOf("*/*"))
                }
            }
        }
    }
}

/** Copies a file the user picked into app storage, so it can be read as a regular file. */
fun copyToCache(ctx: android.content.Context, uri: android.net.Uri, name: String): File? = runCatching {
    val f = File(ctx.cacheDir, name)
    ctx.contentResolver.openInputStream(uri)!!.use { i -> f.outputStream().use { i.copyTo(it) } }
    f
}.getOrNull()

@Composable
private fun OptionCard(title: String, text: String, action: String, onClick: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(Space.lg)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.md))
            Button(onClick = onClick) { Text(action) }
        }
    }
}

@Composable
private fun ErrorBanner(text: String) {
    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth().padding(Space.gutter)) {
        Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.onErrorContainer)
            Spacer(Modifier.width(Space.md))
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
        }
    }
}

@Composable
private fun ChooseView(vm: TransferViewModel) {
    val lib = vm.source ?: return
    val ctx = LocalContext.current
    val total = remember(lib, vm.includeLiked, vm.selected) { lib.uniqueTracks(vm.includeLiked, vm.selected).size }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = Space.lg)) {
            item {
                TopBar("Choose what to bring", onBack = vm::back)
                vm.connectedAs?.let { Text("Connected to Spotify as $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = Space.gutter)) }
            }
            if (lib.liked.isNotEmpty()) item {
                CheckRow(Icons.Rounded.Favorite, "Liked songs", "${lib.liked.size} songs", vm.includeLiked) { vm.includeLiked = it }
                HorizontalDivider(Modifier.padding(vertical = Space.sm), color = MaterialTheme.colorScheme.outlineVariant)
            }
            if (lib.playlists.isNotEmpty()) item {
                Row(Modifier.fillMaxWidth().padding(start = Space.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Playlists", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { vm.selected = if (vm.selected.size == lib.playlists.size) emptySet() else lib.playlists.map { it.id }.toSet() }) {
                        Text(if (vm.selected.size == lib.playlists.size) "Select none" else "Select all")
                    }
                }
            }
            items(lib.playlists, key = { it.id }) { p ->
                CheckRow(Icons.AutoMirrored.Rounded.QueueMusic, p.name, listOfNotNull("${p.tracks.size} songs", p.owner?.let { "by $it" }).joinToString(" • "), p.id in vm.selected) { on ->
                    vm.selected = if (on) vm.selected + p.id else vm.selected - p.id
                }
            }
            item {
                Row(Modifier.fillMaxWidth().padding(Space.gutter), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Accept uncertain matches", style = MaterialTheme.typography.titleSmall)
                        Text("Off: you check each uncertain song before it's added (recommended).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(vm.autoAccept, { vm.autoAccept = it })
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(Modifier.fillMaxWidth().padding(Space.gutter)) {
                Text("$total unique songs to find", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(Space.sm))
                Button(onClick = { vm.start(ctx) }, enabled = total > 0, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Start transfer") }
            }
        }
    }
}

@Composable
private fun CheckRow(icon: ImageVector, title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = Space.gutter, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Checkbox(checked, onChange)
    }
}

@Composable
private fun RunningView(vm: TransferViewModel, phase: TransferPhase) {
    val ctx = LocalContext.current
    val nav = LocalNavigator.current
    when (phase) {
        is TransferPhase.Matching -> Column(Modifier.fillMaxSize().padding(Space.gutter)) {
            TopBar("Transferring")
            Spacer(Modifier.height(Space.xl))
            Text("Finding your songs", style = MaterialTheme.typography.headlineSmall)
            Text("You can leave this screen. A notification shows the progress.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(Space.xl))
            LinearProgressIndicator(progress = { if (phase.total > 0) phase.done.toFloat() / phase.total else 0f }, modifier = Modifier.fillMaxWidth().height(8.dp))
            Spacer(Modifier.height(Space.sm))
            Text("${phase.done} of ${phase.total}", style = MaterialTheme.typography.titleMedium)
            Text(phase.current, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(Space.xl))
            OutlinedButton(onClick = { vm.stop(ctx) }) { Text("Stop") }
            Text("Stopping is safe: songs already found are remembered, and the next transfer skips them.", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.sm))
        }
        is TransferPhase.Writing -> Column(Modifier.fillMaxSize()) {
            TopBar("Transferring")
            EmptyState(Icons.Rounded.SwapHoriz, "Adding to your library", "Saving liked songs and playlists…")
            LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = Space.xxl))
        }
        is TransferPhase.Review -> ReviewView(phase) { accepted -> vm.finishReview(ctx, phase.jobId, accepted) }
        is TransferPhase.Done -> ReportView(phase.jobId, phase.report, onNew = vm::newTransfer, onLibrary = { vm.newTransfer(); nav.selectTab(Route.Library) })
        is TransferPhase.Failed -> Column(Modifier.fillMaxSize()) {
            TopBar("Transfer")
            EmptyState(Icons.Rounded.ErrorOutline, "Transfer stopped", phase.message, action = "Start again") { vm.start(ctx) }
            TextButton(onClick = vm::newTransfer, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Back to sources") }
        }
        TransferPhase.Idle -> Column(Modifier.fillMaxSize()) {
            TopBar("Transfer")
            Row(Modifier.fillMaxWidth().padding(Space.xxl), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
        }
    }
}

@Composable
private fun ReviewView(phase: TransferPhase.Review, onDone: (Map<String, Song>) -> Unit) {
    // Default: nothing accepted. Each row lets the user pick one of up to three options, or skip.
    val choice = remember(phase.jobId) { mutableStateMapOf<String, Int>() }
    val app = App.get(LocalContext.current)
    Column(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = Space.lg)) {
            item {
                TopBar("Check ${phase.uncertain.size} songs")
                Text("${phase.matched} of ${phase.total} songs matched with confidence. These weren't certain: pick the right version or leave them out. Tap an option to hear it.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.gutter))
                Row(Modifier.padding(horizontal = 4.dp)) {
                    TextButton(onClick = { phase.uncertain.forEach { (t, _) -> choice[t.key] = 0 } }) { Text("Accept all best guesses") }
                    TextButton(onClick = { choice.clear() }) { Text("Skip all") }
                }
            }
            items(phase.uncertain, key = { it.first.key }) { (track, result) ->
                Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 5.dp)) {
                    Column(Modifier.padding(Space.md)) {
                        Text("ON SPOTIFY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(track.title, style = MaterialTheme.typography.titleSmall)
                        Text(listOfNotNull(track.artists.joinToString(", "), track.album, track.durationS?.let { "%d:%02d".format(it / 60, it % 60) }).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.height(Space.sm))
                        result.options.forEachIndexed { i, opt ->
                            Row(Modifier.fillMaxWidth().clickable { choice[track.key] = i; app.player.play(listOf(opt.song)) }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(choice[track.key] == i, { choice[track.key] = i })
                                Artwork(opt.song.thumbnail, opt.song.title, Modifier.size(40.dp))
                                Spacer(Modifier.width(Space.sm))
                                Column(Modifier.weight(1f)) {
                                    Text(opt.song.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(listOfNotNull(opt.song.artistLine, opt.song.album ?: if (opt.song.isVideo) "video" else null,
                                        opt.song.durationS?.let { "%d:%02d".format(it / 60, it % 60) }).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Pill("${(opt.score * 100).toInt()}%", if (opt.score >= 0.7) LocalExtra.current.warning else LocalExtra.current.danger)
                            }
                        }
                        Row(Modifier.fillMaxWidth().clickable { choice.remove(track.key) }, verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(choice[track.key] == null, { choice.remove(track.key) })
                            Text("Leave this song out", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Button(onClick = {
                onDone(phase.uncertain.mapNotNull { (t, r) -> choice[t.key]?.let { t.key to r.options[it].song } }.toMap())
            }, modifier = Modifier.fillMaxWidth().padding(Space.gutter).height(52.dp)) { Text("Finish (${choice.size} accepted)") }
        }
    }
}

@Composable
fun ReportView(jobId: Long, report: TransferReport, onNew: (() -> Unit)?, onLibrary: (() -> Unit)?) {
    val nav = LocalNavigator.current
    val app = App.get(LocalContext.current)
    val scope = rememberCoroutineScope()
    var retrying by remember { mutableStateOf(false) }
    var retryResult by remember { mutableStateOf<String?>(null) }
    val ctx = LocalContext.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item {
            TopBar("Transfer report", onBack = if (onNew == null) ({ nav.back() }) else null)
            Column(Modifier.padding(horizontal = Space.gutter)) {
                Icon(Icons.Rounded.CheckCircle, null, tint = LocalExtra.current.success, modifier = Modifier.size(48.dp))
                Spacer(Modifier.height(Space.sm))
                Text("Your music is in Melodify", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(Space.lg))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    Stat("${report.likedAdded}", "liked songs added", Modifier.weight(1f))
                    Stat("${report.playlists.size}", "playlists copied", Modifier.weight(1f))
                    Stat("${report.notFound + report.skipped}", "not copied", Modifier.weight(1f))
                }
                if (report.likedAlready > 0) Text("${report.likedAlready} liked songs were already in your library and were not added twice.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.md))
            }
        }
        if (report.playlists.isNotEmpty()) item { Text("Playlists", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm)) }
        items(report.playlists) { p ->
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Space.md))
                Text(p.name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${p.copied} of ${p.total}", style = MaterialTheme.typography.bodyMedium,
                    color = if (p.copied == p.total) LocalExtra.current.success else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        item {
            Column(Modifier.padding(Space.gutter), verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                if (report.notFound > 0) OutlinedButton(enabled = !retrying, onClick = {
                    retrying = true
                    scope.launch {
                        val src = TransferService.savedSource(ctx)
                        val n = if (src == null) 0 else withContext(Dispatchers.IO) { runCatching { app.transfer.retryNotFound(jobId, src) }.getOrDefault(0) }
                        retryResult = if (n == 0) "No new matches found." else "Found and added $n more songs."
                        retrying = false
                    }
                }, modifier = Modifier.fillMaxWidth()) { Text(if (retrying) "Searching again…" else "Retry ${report.notFound} songs not found") }
                retryResult?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                OutlinedButton(onClick = { nav.push(Route.TransferReport(jobId)) }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Rounded.Description, null); Spacer(Modifier.width(6.dp)); Text("Song by song details") }
                if (onLibrary != null) Button(onClick = onLibrary, modifier = Modifier.fillMaxWidth()) { Text("Open my library") }
                if (onNew != null) TextButton(onClick = onNew, modifier = Modifier.fillMaxWidth()) { Text("New transfer") }
            }
        }
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = modifier) {
        Column(Modifier.padding(Space.md)) {
            Text(value, style = MaterialTheme.typography.headlineMedium)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun JobRow(job: app.melodify.data.TransferJob) {
    val nav = LocalNavigator.current
    val (label, color) = when (job.status) {
        JobStatus.DONE -> "Done" to LocalExtra.current.success
        JobStatus.REVIEW -> "Needs review" to LocalExtra.current.warning
        JobStatus.RUNNING -> "Running" to MaterialTheme.colorScheme.primary
        JobStatus.FAILED -> "Stopped" to LocalExtra.current.danger
        JobStatus.CANCELLED -> "Cancelled" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    val report = job.reportJson?.takeIf { job.status == JobStatus.DONE }?.let { runCatching { TransferReport.fromJson(it) }.getOrNull() }
    Row(Modifier.fillMaxWidth().clickable(enabled = report != null) { nav.push(Route.TransferReport(job.id)) }.padding(horizontal = Space.gutter, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(Space.md))
        Column(Modifier.weight(1f)) {
            Text("${job.source.replaceFirstChar { it.uppercase() }} to Melodify", style = MaterialTheme.typography.titleSmall)
            Text(listOfNotNull(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(job.createdAt)),
                report?.let { "${it.likedAdded} liked, ${it.playlists.size} playlists" }).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Pill(label, color)
    }
}

@Composable
fun TransferHistoryScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val jobs by remember { app.library.jobs() }.collectAsState(null)
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item { TopBar("Transfer history", onBack = nav::back) }
        if (jobs?.isEmpty() == true) item { EmptyState(Icons.Rounded.History, "No transfers yet", "Transfers you run show up here with a full report.") }
        items(jobs.orEmpty(), key = { it.id }) { JobRow(it) }
    }
}

@Composable
fun TransferReportScreen(jobId: Long) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val data by androidx.compose.runtime.produceState<Pair<app.melodify.data.TransferJob?, List<app.melodify.data.TransferItem>>?>(null, jobId) {
        value = withContext(Dispatchers.IO) { app.library.job(jobId) to app.library.items(jobId) }
    }
    val (job, items) = data ?: (null to emptyList())
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item { TopBar("Transfer details", onBack = nav::back) }
        val report = job?.reportJson?.let { runCatching { TransferReport.fromJson(it) }.getOrNull() }
        if (report != null) item {
            Text("${report.likedAdded} liked songs added • ${report.playlists.size} playlists • ${report.notFound} not found • ${report.skipped} left out",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.gutter))
        }
        listOf(ItemStatus.NOT_FOUND to "Not found on YouTube Music", ItemStatus.SKIPPED to "Left out after review",
            ItemStatus.TRANSFERRED to "Added", ItemStatus.DUPLICATE to "Already in your library").forEach { (status, title) ->
            val group = items.filter { it.status == status }
            if (group.isNotEmpty()) {
                item(key = status.name) { Text("$title (${group.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm)) }
                items(group, key = { "i:" + it.id }) { i ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 6.dp)) {
                        Text(i.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOf(i.artists, if (i.kind == "liked") "Liked songs" else i.kind.removePrefix("playlist:")).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

@Composable
fun ResyncBanner(onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.primaryContainer, shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.sm)) {
        Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.SwapHoriz, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text("Time to re-sync from Spotify", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                Text("New likes and playlist changes come over; nothing is duplicated.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
    }
}
