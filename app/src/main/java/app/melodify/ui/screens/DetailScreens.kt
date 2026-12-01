package app.melodify.ui.screens

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.LibraryAddCheck
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.data.SavedAlbum
import app.melodify.data.Song
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Route
import app.melodify.ui.components.CollectionHeader
import app.melodify.ui.components.ErrorState
import app.melodify.ui.components.SectionHeader
import app.melodify.ui.components.SongActionsSheet
import app.melodify.ui.components.SongRow
import app.melodify.ui.components.SongRowSkeleton
import app.melodify.ui.components.ShimmerBox
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loading, loaded or failed: every remote page goes through this. */
sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

@Composable
fun <T> rememberLoad(vararg keys: Any?, block: suspend () -> T): Pair<Load<T>, () -> Unit> {
    var attempt by remember { mutableIntStateOf(0) }
    val state by produceState<Load<T>>(Load.Loading, *keys, attempt) {
        value = Load.Loading
        value = runCatching { block() }.fold({ Load.Ready(it) }, { Load.Failed("Couldn't load this page. Check your connection and try again.") })
    }
    return state to { attempt++ }
}

@Composable
private fun LoadingPage(title: String?, onBack: () -> Unit) {
    LazyColumn(Modifier.fillMaxSize()) {
        item { TopBar(title.orEmpty(), onBack = onBack) }
        item { ShimmerBox(Modifier.padding(horizontal = 80.dp, vertical = Space.lg).fillMaxWidth().padding(bottom = 200.dp), MaterialTheme.shapes.large) }
        item { SongRowSkeleton(6) }
    }
}

private fun minutes(songs: List<Song>): String? = songs.sumOf { it.durationS ?: 0 }.takeIf { it > 0 }?.let { s ->
    if (s >= 3600) "${s / 3600} hr ${(s % 3600) / 60} min" else "${s / 60} min"
}

@Composable
fun AlbumScreen(route: Route.Album) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val (load, retry) = rememberLoad(route.browseId) { app.youtube.album(route.browseId) }
    val saved by remember(route.browseId) { app.library.isAlbumSaved(route.browseId) }.collectAsState(false)
    val playing by app.player.state.collectAsState()
    var menu by remember { mutableStateOf<Song?>(null) }
    when (val l = load) {
        Load.Loading -> LoadingPage(route.title, nav::back)
        is Load.Failed -> LazyColumn { item { TopBar(route.title.orEmpty(), onBack = nav::back) }; item { ErrorState(l.message, onRetry = retry) } }
        is Load.Ready -> {
            val a = l.value
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
                item { TopBar("", onBack = nav::back) }
                item {
                    CollectionHeader(
                        a.title, a.artists.joinToString(", ") { it.name },
                        listOfNotNull(a.kind, a.year?.toString(), a.stats ?: minutes(a.tracks)).joinToString(" • "),
                        a.thumbnail, description = a.description, canPlay = a.tracks.isNotEmpty(),
                        onPlay = { app.player.play(a.tracks, continueWith = null) }, onShuffle = { app.player.play(a.tracks, shuffle = true) },
                    ) {
                        FilledTonalIconButton(onClick = {
                            app.library.setAlbumSaved(SavedAlbum(a.browseId, a.title, a.artists.joinToString(", ") { it.name }, a.year, a.thumbnail, 0), !saved)
                        }) { Icon(if (saved) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (saved) "Remove from library" else "Save to library") }
                    }
                }
                itemsIndexed(a.tracks, key = { _, s -> s.id }) { i, s ->
                    SongRow(s.title, s.artistLine, null, explicit = s.explicit, playing = s.id == playing.song?.id, onMore = { menu = s },
                        leading = { Text("${i + 1}", Modifier.width(32.dp), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    ) { app.player.play(a.tracks, i) }
                }
                items(a.more, key = { "m:" + it.title }) { ShelfRow(it) }
            }
        }
    }
    menu?.let { SongActionsSheet(it, onDismiss = { menu = null }) }
}

@Composable
fun ArtistScreen(route: Route.Artist) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val (load, retry) = rememberLoad(route.browseId) { app.youtube.artist(route.browseId) }
    val following by remember(route.browseId) { app.library.isArtistFollowed(route.browseId) }.collectAsState(false)
    val playing by app.player.state.collectAsState()
    var menu by remember { mutableStateOf<Song?>(null) }
    when (val l = load) {
        Load.Loading -> LoadingPage(route.name, nav::back)
        is Load.Failed -> LazyColumn { item { TopBar(route.name.orEmpty(), onBack = nav::back) }; item { ErrorState(l.message, onRetry = retry) } }
        is Load.Ready -> {
            val a = l.value
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = Space.xxl)) {
                item { TopBar("", onBack = nav::back) }
                item {
                    CollectionHeader(a.name, a.audience, null, a.thumbnail, circle = true, description = a.description, canPlay = a.topSongs.isNotEmpty(),
                        onPlay = { app.player.play(a.topSongs, continueWith = a.topSongsBrowseId?.removePrefix("VL")) },
                        onShuffle = { app.player.play(a.topSongs, shuffle = true) }) {
                        OutlinedButton(onClick = { app.library.setArtistFollowed(a.browseId, a.name, a.thumbnail, !following) }) { Text(if (following) "Following" else "Follow") }
                    }
                }
                if (a.topSongs.isNotEmpty()) item {
                    SectionHeader("Top songs", action = if (a.topSongsBrowseId != null) "See all" else null) {
                        a.topSongsBrowseId?.let { nav.push(Route.OnlinePlaylist(it, "${a.name}: top songs")) }
                    }
                }
                itemsIndexed(a.topSongs, key = { _, s -> "t:" + s.id }) { i, s ->
                    SongRow(s.title, s.subtitle, s.thumbnail, explicit = s.explicit, playing = s.id == playing.song?.id, onMore = { menu = s }) { app.player.play(a.topSongs, i) }
                }
                items(a.sections, key = { "s:" + it.title }) { ShelfRow(it) }
            }
        }
    }
    menu?.let { SongActionsSheet(it, onDismiss = { menu = null }) }
}

@Composable
fun OnlinePlaylistScreen(route: Route.OnlinePlaylist) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val (load, retry) = rememberLoad(route.browseId) { app.youtube.playlist(route.browseId) }
    val playing by app.player.state.collectAsState()
    var extra by remember(route.browseId) { mutableStateOf<List<Song>>(emptyList()) }
    var continuation by remember(route.browseId) { mutableStateOf<String?>(null) }
    var loadingMore by remember { mutableStateOf(false) }
    var savedId by remember(route.browseId) { mutableStateOf(app.library.playlistBySource("youtube", route.browseId)) }
    var menu by remember { mutableStateOf<Song?>(null) }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 5 } == true } }

    when (val l = load) {
        Load.Loading -> LoadingPage(route.title, nav::back)
        is Load.Failed -> LazyColumn { item { TopBar(route.title.orEmpty(), onBack = nav::back) }; item { ErrorState(l.message, onRetry = retry) } }
        is Load.Ready -> {
            val p = l.value
            LaunchedEffect(p) { if (extra.isEmpty()) continuation = p.continuation }
            val all = remember(p, extra) { (p.songs + extra).distinctBy { it.id } }
            LaunchedEffect(nearEnd, continuation) {
                val c = continuation
                if (nearEnd && c != null && !loadingMore) {
                    loadingMore = true
                    runCatching { app.youtube.playlistMore(c) }.onSuccess { (more, next) -> extra = extra + more; continuation = next }.onFailure { continuation = null }
                    loadingMore = false
                }
            }
            LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = Space.xxl)) {
                item { TopBar("", onBack = nav::back) }
                item {
                    CollectionHeader(p.title, p.author, p.stats, p.thumbnail, description = p.description, canPlay = all.isNotEmpty(),
                        onPlay = { app.player.play(all, continueWith = p.browseId.removePrefix("VL")) }, onShuffle = { app.player.play(all, shuffle = true) }) {
                        FilledTonalIconButton(onClick = {
                            scope.launch {
                                // Saving copies every song (loading the rest of a long playlist first) into a Melodify playlist.
                                var songs = all; var c = continuation
                                while (c != null) { val (more, next) = runCatching { app.youtube.playlistMore(c!!) }.getOrDefault(emptyList<Song>() to null); songs = (songs + more).distinctBy { it.id }; c = next }
                                val id = withContext(Dispatchers.IO) {
                                    app.library.transaction {
                                        val id = app.library.playlistBySource("youtube", p.browseId) ?: app.library.createPlaylist(p.title, p.description, "youtube", p.browseId)
                                        app.library.replacePlaylistSongs(id, songs); id
                                    }
                                }
                                savedId = id
                                Toast.makeText(ctx, "Saved ${songs.size} songs to your library", Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(if (savedId != null) Icons.Rounded.LibraryAddCheck else Icons.Rounded.LibraryAdd, if (savedId != null) "Update saved copy" else "Save to library") }
                    }
                }
                itemsIndexed(all, key = { _, s -> s.id }) { i, s ->
                    SongRow(s.title, s.subtitle, s.thumbnail, explicit = s.explicit, playing = s.id == playing.song?.id, onMore = { menu = s }) { app.player.play(all, i) }
                }
                if (loadingMore) item { Row(Modifier.fillMaxWidth().padding(Space.lg), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
            }
        }
    }
    menu?.let { SongActionsSheet(it, onDismiss = { menu = null }) }
}
