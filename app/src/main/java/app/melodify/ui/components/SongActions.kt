package app.melodify.ui.components

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.data.Song
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Route
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The menu every song shares: queue, like, playlists, album, artist, radio and share. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongActionsSheet(song: Song, onDismiss: () -> Unit, extra: List<Pair<String, () -> Unit>> = emptyList()) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val liked by remember(song.id) { app.library.isLiked(song.id) }.collectAsState(false)
    var pickPlaylist by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.navigationBarsPadding().padding(bottom = Space.lg)) {
            Row(Modifier.padding(horizontal = Space.gutter, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.thumbnail, song.title, Modifier.size(56.dp))
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.sm), color = MaterialTheme.colorScheme.outlineVariant)
            fun go(block: () -> Unit) { block(); onDismiss() }
            ActionRow(Icons.Rounded.SkipNext, "Play next") { go { app.player.playNext(listOf(song)) } }
            ActionRow(Icons.AutoMirrored.Rounded.QueueMusic, "Add to queue") { go { app.player.addToQueue(listOf(song)) } }
            ActionRow(Icons.Rounded.Radio, "Start radio") { go { app.player.playRadio(song) } }
            ActionRow(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Remove from liked songs" else "Add to liked songs") {
                scope.launch { withContext(Dispatchers.IO) { app.library.setLiked(song, !liked) } }
            }
            ActionRow(Icons.AutoMirrored.Rounded.PlaylistAdd, "Add to playlist") { pickPlaylist = true }
            song.albumId?.let { id -> ActionRow(Icons.Rounded.Album, "Go to album") { go { nav.push(Route.Album(id, song.album)) } } }
            song.artists.firstOrNull { it.id != null }?.let { a -> ActionRow(Icons.Rounded.Person, "Go to ${a.name}") { go { nav.push(Route.Artist(a.id!!, a.name)) } } }
            ActionRow(Icons.Rounded.Share, "Share") {
                go {
                    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, "${song.title} - ${song.artistLine}\nhttps://music.youtube.com/watch?v=${song.id}"), null))
                }
            }
            extra.forEach { (label, action) -> ActionRow(Icons.Rounded.Add, label) { go(action) } }
        }
    }
    if (pickPlaylist) AddToPlaylistDialog(listOf(song)) { pickPlaylist = false; onDismiss() }
}

@Composable
private fun ActionRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.gutter + 4.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Pick an existing playlist or create one, then add the songs. Duplicates are skipped. */
@Composable
fun AddToPlaylistDialog(songs: List<Song>, onDone: () -> Unit) {
    val app = App.get(LocalContext.current)
    val playlists by remember { app.library.playlists() }.collectAsState(emptyList())
    var creating by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    fun addTo(id: Long, label: String) = scope.launch {
        val added = withContext(Dispatchers.IO) { app.library.addToPlaylist(id, songs) }
        android.widget.Toast.makeText(ctx, if (added == 0) "Already in $label" else "Added to $label", android.widget.Toast.LENGTH_SHORT).show()
        onDone()
    }

    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (creating) "New playlist" else "Add to playlist") },
        text = {
            if (creating) OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true)
            else LazyColumn(Modifier.height(320.dp)) {
                item {
                    Row(Modifier.fillMaxWidth().clickable { creating = true }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Add, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(Space.md))
                        Text("New playlist", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
                    }
                }
                items(playlists, key = { it.id }) { p ->
                    Row(Modifier.fillMaxWidth().clickable { addTo(p.id, p.name) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Artwork(p.thumbnails.firstOrNull(), p.name, Modifier.size(44.dp))
                        Spacer(Modifier.width(Space.md))
                        Column { Text(p.name, style = MaterialTheme.typography.titleSmall); Text("${p.songCount} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) TextButton(enabled = name.isNotBlank(), onClick = {
                scope.launch { val id = withContext(Dispatchers.IO) { app.library.createPlaylist(name) }; addTo(id, name.trim()) }
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = { if (creating) creating = false else onDone() }) { Text(if (creating) "Back" else "Cancel") } },
    )
}
