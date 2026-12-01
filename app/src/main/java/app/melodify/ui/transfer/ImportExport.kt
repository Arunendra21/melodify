package app.melodify.ui.transfer

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.formats.MeldFormat
import app.melodify.formats.PlaylistFiles
import app.melodify.ui.theme.Brand
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Import and export cards on the Transfer tab: Meld backups and playlist files. */
@Composable
fun ImportExportCards(vm: TransferViewModel) {
    val app = App.get(LocalContext.current)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var meldPreview by remember { mutableStateOf<Pair<File, MeldFormat.MeldLibrary>?>(null) }
    var exporting by remember { mutableStateOf(false) }
    var exportFile by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun toast(t: String) = Toast.makeText(ctx, t, Toast.LENGTH_LONG).show()

    val pickMeld = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            runCatching { withContext(Dispatchers.IO) { val f = copyToCache(ctx, uri, "import_meld.backup")!!; f to MeldFormat.read(ctx, f) } }
                .onSuccess { meldPreview = it }.onFailure { toast(it.message ?: "Couldn't read that file.") }
            busy = false
        }
    }
    val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val name = ctx.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: "playlist.csv"
            runCatching { withContext(Dispatchers.IO) { PlaylistFiles.read(name, ctx.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }) } }
                .onSuccess { vm.useLibrary(it) }.onFailure { toast(it.message ?: "Couldn't read that file.") }
        }
    }

    Text("IMPORT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm))
    SourceCard(Icons.Rounded.GraphicEq, "Meld backup", if (busy) "Reading…" else "Liked songs and playlists from Meld. No matching needed.", Brand.Iris) { pickMeld.launch(arrayOf("*/*")) }
    SourceCard(Icons.Rounded.Description, "Playlist file", "CSV (Exportify works), M3U or JSPF. Songs are matched like Spotify.", Brand.Amber) { pickFile.launch(arrayOf("*/*")) }
    Text("SEND TO", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.sm))
    SourceCard(Icons.Rounded.Upload, "Meld", "Put your Melodify likes and playlists into a Meld backup.", Brand.Coral) { exporting = true }
    SourceCard(Icons.Rounded.Download, "Playlist file", "Save any playlist as CSV, M3U or JSPF.", Brand.Mint) { exportFile = true }

    meldPreview?.let { (file, lib) ->
        AlertDialog(
            onDismissRequest = { meldPreview = null },
            title = { Text("Import from Meld?") },
            text = { Text("${lib.liked.size} liked songs and ${lib.playlists.size} playlists will be added. Songs you already have are not added twice, and playlists imported before are updated.") },
            confirmButton = {
                TextButton(onClick = {
                    meldPreview = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { MeldFormat.importInto(app.library, lib) }
                        file.delete()
                        toast("Added ${r.likedAdded} liked songs and ${r.playlists} playlists from Meld")
                    }
                }) { Text("Import") }
            },
            dismissButton = { TextButton(onClick = { meldPreview = null }) { Text("Cancel") } },
        )
    }
    if (exporting) ExportToMeldDialog { exporting = false }
    if (exportFile) ExportFileDialog { exportFile = false }
}

@Composable
private fun ExportToMeldDialog(onDone: () -> Unit) {
    val app = App.get(LocalContext.current)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var base by remember { mutableStateOf<File?>(null) }
    var merge by remember { mutableStateOf(true) }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri == null) { onDone(); return@rememberLauncherForActivityResult }
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    val liked = app.library.likedSongs().first()
                    val pls = app.library.playlistsNow().map { it.name to app.library.playlistSongsNow(it.id) }.filter { it.second.isNotEmpty() }
                    ctx.contentResolver.openOutputStream(uri)!!.use { MeldFormat.export(ctx, base, liked, pls, it) }
                }
            }
            Toast.makeText(ctx, r.fold({ "Saved. In Meld: Settings → Backup & restore → Restore, then pick this file." }, { it.message ?: "Export failed." }), Toast.LENGTH_LONG).show()
            onDone()
        }
    }
    val pickBase = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) base = copyToCache(ctx, uri, "export_base.backup")
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Send to Meld") },
        text = {
            Column {
                Row(Modifier.fillMaxWidth().clickable { merge = true }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(merge, { merge = true })
                    Text("Add to my Meld library (pick a backup made in Meld)")
                }
                Row(Modifier.fillMaxWidth().clickable { merge = false; base = null }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(!merge, { merge = false; base = null })
                    Text("My Meld library is empty (start fresh)")
                }
                if (merge) TextButton(onClick = { pickBase.launch(arrayOf("*/*")) }) { Text(if (base == null) "Choose Meld backup" else "Meld backup chosen ✓") }
            }
        },
        confirmButton = {
            TextButton(enabled = !merge || base != null, onClick = {
                save.launch("Melodify-for-Meld-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".backup")
            }) { Text("Save backup") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}

@Composable
private fun ExportFileDialog(onDone: () -> Unit) {
    val app = App.get(LocalContext.current)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val playlists by remember { app.library.playlists() }.collectAsState(emptyList())
    var choice by remember { mutableStateOf<Long?>(-1L) } // -1 = liked songs
    var format by remember { mutableStateOf(PlaylistFiles.Format.CSV) }
    val name = if (choice == -1L) "Liked songs" else playlists.firstOrNull { it.id == choice }?.name ?: "Playlist"
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(format.mime)) { uri ->
        if (uri == null) { onDone(); return@rememberLauncherForActivityResult }
        scope.launch {
            withContext(Dispatchers.IO) {
                val songs = if (choice == -1L) app.library.likedSongs().first() else app.library.playlistSongsNow(choice!!)
                ctx.contentResolver.openOutputStream(uri)!!.bufferedWriter().use { it.write(PlaylistFiles.write(format, name, songs)) }
            }
            Toast.makeText(ctx, "Saved $name", Toast.LENGTH_SHORT).show()
            onDone()
        }
    }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Save a playlist file") },
        text = {
            Column {
                Row { PlaylistFiles.Format.entries.forEach { f -> FilterChip(format == f, { format = f }, { Text(f.name) }, Modifier.padding(end = 6.dp)) } }
                LazyColumn(Modifier.heightIn(max = 280.dp)) {
                    item { Row(Modifier.fillMaxWidth().clickable { choice = -1L }, verticalAlignment = Alignment.CenterVertically) { RadioButton(choice == -1L, { choice = -1L }); Text("Liked songs") } }
                    items(playlists, key = { it.id }) { p ->
                        Row(Modifier.fillMaxWidth().clickable { choice = p.id }, verticalAlignment = Alignment.CenterVertically) { RadioButton(choice == p.id, { choice = p.id }); Text("${p.name} (${p.songCount})") }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { save.launch("${name.replace(Regex("[^A-Za-z0-9 _-]"), "")}.${format.ext}") }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
