package app.melodify.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import app.melodify.ui.components.Artwork
import app.melodify.ui.components.CollectionHeader
import app.melodify.ui.components.EmptyState
import app.melodify.ui.components.Mosaic
import app.melodify.ui.components.SongActionsSheet
import app.melodify.ui.components.SongRow
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

private enum class LibFilter(val label: String) { PLAYLISTS("Playlists"), ALBUMS("Albums"), ARTISTS("Artists") }

@Composable
fun LibraryScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    var filter by rememberSaveable { mutableStateOf(LibFilter.PLAYLISTS) }
    var creating by remember { mutableStateOf(false) }
    val liked by remember { app.library.likedSongs() }.collectAsState(emptyList())
    val playlists by remember { app.library.playlists() }.collectAsState(emptyList())
    val albums by remember { app.library.savedAlbums() }.collectAsState(emptyList())
    val followed by remember { app.library.followedArtists() }.collectAsState(emptyList())
    val likedArtists by remember { app.library.libraryArtists() }.collectAsState(emptyList())

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item {
            TopBar("Your library") { IconButton(onClick = { creating = true }) { Icon(Icons.Rounded.Add, "New playlist") } }
            Row(Modifier.padding(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                QuickTile(Icons.Rounded.Favorite, "Liked songs", "${liked.size} songs", Modifier.weight(1f)) { nav.push(Route.LikedSongs) }
                QuickTile(Icons.Rounded.History, "History", "Recently played", Modifier.weight(1f)) { nav.push(Route.History) }
            }
            Spacer(Modifier.height(Space.md))
            Row(Modifier.padding(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                QuickTile(Icons.Rounded.SwapHoriz, "Import", "From Spotify and files", Modifier.weight(1f)) { nav.selectTab(Route.Transfer) }
                QuickTile(Icons.Rounded.BarChart, "Your stats", "Top songs and artists", Modifier.weight(1f)) { nav.push(Route.Stats) }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter, vertical = Space.lg), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                items(LibFilter.entries.toList()) { f -> FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }) }
            }
        }
        when (filter) {
            LibFilter.PLAYLISTS -> if (playlists.isEmpty()) item {
                EmptyState(Icons.AutoMirrored.Rounded.QueueMusic, "No playlists yet", "Create one, or bring your playlists over from Spotify in the Transfer tab.", action = "New playlist") { creating = true }
            } else items(playlists, key = { it.id }) { p ->
                Row(Modifier.fillMaxWidth().clickable { nav.push(Route.LocalPlaylist(p.id)) }.padding(horizontal = Space.gutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.layout.Box(Modifier.size(56.dp)) {
                        if (p.thumbnails.size >= 4) Mosaic(p.thumbnails, p.name) else Artwork(p.thumbnails.firstOrNull(), p.name, Modifier.size(56.dp), icon = Icons.AutoMirrored.Rounded.QueueMusic)
                    }
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull("${p.songCount} songs", if (p.source == "spotify") "from Spotify" else if (p.source == "youtube") "from YouTube Music" else null).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            LibFilter.ALBUMS -> if (albums.isEmpty()) item {
                EmptyState(Icons.Rounded.Album, "No saved albums", "Open an album and tap the heart to keep it here.")
            } else items(albums, key = { it.id }) { a ->
                Row(Modifier.fillMaxWidth().clickable { nav.push(Route.Album(a.id, a.title)) }.padding(horizontal = Space.gutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(a.thumbnail, a.title, Modifier.size(56.dp), icon = Icons.Rounded.Album)
                    Spacer(Modifier.width(Space.md))
                    Column(Modifier.weight(1f)) {
                        Text(a.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(a.artist, a.year?.toString()).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            LibFilter.ARTISTS -> {
                if (followed.isEmpty() && likedArtists.isEmpty()) item {
                    EmptyState(Icons.Rounded.Person, "No artists yet", "Follow artists from their page, or like songs and their artists show up here.")
                }
                if (followed.isNotEmpty()) item { Text("Following", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = Space.gutter, vertical = Space.sm)) }
                items(followed, key = { "f:" + it.id }) { a -> ArtistLine(a.name, a.thumbnail, "Following") { nav.push(Route.Artist(a.id, a.name)) } }
                if (likedArtists.isNotEmpty()) item { Text("From your liked songs", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = Space.gutter, vertical = Space.sm)) }
                items(likedArtists.take(100), key = { "l:" + (it.first.id ?: it.first.name) }) { (a, n) ->
                    ArtistLine(a.name, null, "$n liked songs") { a.id?.let { nav.push(Route.Artist(it, a.name)) } ?: nav.selectTab(Route.Search) }
                }
            }
        }
    }
    if (creating) NamePlaylistDialog("New playlist", "") { name ->
        creating = false
        if (name != null) { val id = app.library.createPlaylist(name); nav.push(Route.LocalPlaylist(id)) }
    }
}

@Composable
private fun ArtistLine(name: String, thumb: String?, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Space.gutter, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Artwork(thumb, name, Modifier.size(52.dp), shape = CircleShape, icon = Icons.Rounded.Person)
        Spacer(Modifier.width(Space.md))
        Column { Text(name, style = MaterialTheme.typography.titleSmall); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
private fun QuickTile(icon: ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick = onClick, color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = modifier) {
        Row(Modifier.padding(Space.md), verticalAlignment = Alignment.CenterVertically) {
            Surface(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f), shape = MaterialTheme.shapes.small) {
                Icon(icon, null, Modifier.padding(8.dp).size(20.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(Space.md))
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun NamePlaylistDialog(title: String, initial: String, onDone: (String?) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = { onDone(null) },
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onDone(name.trim()) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { onDone(null) }) { Text("Cancel") } },
    )
}

private fun totalDuration(songs: List<Song>): String {
    val s = songs.sumOf { it.durationS ?: 0 }
    return if (s >= 3600) "${s / 3600} hr ${(s % 3600) / 60} min" else "${s / 60} min"
}

@Composable
fun LikedSongsScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val songs by remember { app.library.likedSongs() }.collectAsState(null)
    val playing by app.player.state.collectAsState()
    var menu by remember { mutableStateOf<Song?>(null) }
    val list = songs
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item { TopBar("Liked songs", onBack = { nav.back() }) }
        if (list != null && list.isEmpty()) item {
            EmptyState(Icons.Rounded.Favorite, "No liked songs yet", "Tap the heart on any song, or import your Spotify likes from the Transfer tab.", action = "Import from Spotify") { nav.selectTab(Route.Transfer) }
        } else if (list != null) {
            item {
                CollectionHeader("Liked songs", "${list.size} songs", totalDuration(list), null, mosaic = list.mapNotNull { it.thumbnail }.distinct().take(4),
                    onPlay = { app.player.play(list) }, onShuffle = { app.player.play(list, shuffle = true) })
            }
            itemsIndexed(list, key = { _, s -> s.id }) { i, s ->
                SongRow(s.title, s.subtitle, s.thumbnail, explicit = s.explicit, playing = s.id == playing.song?.id, onMore = { menu = s }) { app.player.play(list, i) }
            }
        }
    }
    menu?.let { SongActionsSheet(it, onDismiss = { menu = null }) }
}

@Composable
fun LocalPlaylistScreen(id: Long) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val summary by remember(id) { app.library.playlist(id) }.collectAsState(null)
    val songs by remember(id) { app.library.playlistSongs(id) }.collectAsState(emptyList())
    val playing by app.player.state.collectAsState()
    var menu by remember { mutableStateOf<Pair<Int, Song>?>(null) }
    var editing by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var overflow by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val p = summary

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item {
            TopBar(if (editing) "Edit playlist" else "", onBack = { nav.back() }) {
                if (editing) TextButton(onClick = { editing = false }) { Text("Done") }
                else Column {
                    IconButton(onClick = { overflow = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                    DropdownMenu(overflow, { overflow = false }) {
                        DropdownMenuItem({ Text("Reorder or remove songs") }, { overflow = false; editing = true }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                        DropdownMenuItem({ Text("Rename") }, { overflow = false; renaming = true }, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                        DropdownMenuItem({ Text("Delete playlist") }, { overflow = false; deleting = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                    }
                }
            }
        }
        if (p != null) item {
            CollectionHeader(p.name, listOfNotNull("${songs.size} songs", if (p.source == "spotify") "from Spotify" else null).joinToString(" • "),
                totalDuration(songs), null, mosaic = p.thumbnails, description = p.description, canPlay = songs.isNotEmpty(),
                onPlay = { app.player.play(songs) }, onShuffle = { app.player.play(songs, shuffle = true) })
        }
        if (p != null && songs.isEmpty()) item {
            EmptyState(Icons.AutoMirrored.Rounded.QueueMusic, "This playlist is empty", "Use \"Add to playlist\" from any song's menu to fill it.", action = "Find songs") { nav.selectTab(Route.Search) }
        }
        itemsIndexed(songs, key = { i, s -> "$i:${s.id}" }) { i, s ->
            if (editing) Row(Modifier.fillMaxWidth().padding(start = Space.gutter, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { app.library.removeFromPlaylist(id, i) }) { Icon(Icons.Rounded.RemoveCircleOutline, "Remove", tint = MaterialTheme.colorScheme.error) }
                Column(Modifier.weight(1f)) {
                    Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(s.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = { app.library.movePlaylistSong(id, i, i - 1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") }
                IconButton(onClick = { app.library.movePlaylistSong(id, i, i + 1) }, enabled = i < songs.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down") }
            } else SongRow(s.title, s.subtitle, s.thumbnail, explicit = s.explicit, playing = s.id == playing.song?.id, onMore = { menu = i to s }) { app.player.play(songs, i) }
        }
    }
    menu?.let { (i, s) -> SongActionsSheet(s, onDismiss = { menu = null }, extra = listOf("Remove from this playlist" to { app.library.removeFromPlaylist(id, i) })) }
    if (renaming && p != null) NamePlaylistDialog("Rename playlist", p.name) { n -> renaming = false; if (n != null) app.library.renamePlaylist(id, n) }
    if (deleting && p != null) AlertDialog(
        onDismissRequest = { deleting = false },
        title = { Text("Delete \"${p.name}\"?") },
        text = { Text("The playlist is removed from Melodify. The songs stay in your library if you liked them.") },
        confirmButton = { TextButton(onClick = { deleting = false; scope.launch { withContext(Dispatchers.IO) { app.library.deletePlaylist(id) }; nav.back() } }) { Text("Delete") } },
        dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } },
    )
}

@Composable
fun HistoryScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val history by remember { app.library.history(500) }.collectAsState(null)
    var menu by remember { mutableStateOf<Song?>(null) }
    var confirm by remember { mutableStateOf(false) }
    val list = history
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
        item { TopBar("History", onBack = { nav.back() }) { if (!list.isNullOrEmpty()) TextButton(onClick = { confirm = true }) { Text("Clear") } } }
        if (list != null && list.isEmpty()) item { EmptyState(Icons.Rounded.History, "Nothing played yet", "Songs you listen to for at least 30 seconds show up here.") }
        list?.groupBy { dayLabel(it.second) }?.forEach { (day, rows) ->
            item(key = "d:$day") { Text(day, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = Space.gutter, vertical = Space.sm)) }
            items(rows, key = { "h:" + it.first.id }) { (s, _) -> SongRow(s.title, s.subtitle, s.thumbnail, explicit = s.explicit, onMore = { menu = s }) { app.player.playRadio(s) } }
        }
    }
    menu?.let { SongActionsSheet(it, onDismiss = { menu = null }) }
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Clear listening history?") },
        text = { Text("This also resets your stats. It can't be undone.") },
        confirmButton = { TextButton(onClick = { confirm = false; app.library.clearHistory() }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
    )
}

private fun dayLabel(t: Long): String {
    val now = Calendar.getInstance()
    val c = Calendar.getInstance().apply { timeInMillis = t }
    val sameYear = c.get(Calendar.YEAR) == now.get(Calendar.YEAR)
    val diff = now.get(Calendar.DAY_OF_YEAR) - c.get(Calendar.DAY_OF_YEAR)
    return when {
        sameYear && diff == 0 -> "Today"
        sameYear && diff == 1 -> "Yesterday"
        else -> DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(t))
    }
}
