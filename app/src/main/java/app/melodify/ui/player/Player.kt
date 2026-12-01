package app.melodify.ui.player

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import app.melodify.App
import app.melodify.playback.PlayerState
import app.melodify.ui.components.Artwork
import app.melodify.ui.components.SongActionsSheet
import app.melodify.ui.components.placeholderBrush
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

fun formatTime(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

@Composable
fun MiniPlayer(state: PlayerState, onOpen: () -> Unit) {
    val song = state.song ?: return
    val app = App.get(LocalContext.current)
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column {
            LinearProgressIndicator(
                progress = { if (state.durationMs > 0) (state.positionMs.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = MaterialTheme.colorScheme.primary, trackColor = Color.Transparent, drawStopIndicator = {},
            )
            Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = Space.md, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(song.thumbnail, song.title, Modifier.size(44.dp))
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(song.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                PlayPause(state, small = true) { app.player.toggle() }
                IconButton(onClick = { app.player.next() }) { Icon(Icons.Rounded.SkipNext, "Next") }
            }
        }
    }
}

@Composable
private fun PlayPause(state: PlayerState, small: Boolean, onClick: () -> Unit) {
    if (small) {
        IconButton(onClick = onClick) {
            if (state.buffering && !state.isPlaying) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play")
        }
    } else {
        FilledIconButton(onClick = onClick, modifier = Modifier.size(76.dp), shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.onSurface, contentColor = MaterialTheme.colorScheme.surface)) {
            if (state.buffering && !state.isPlaying) CircularProgressIndicator(Modifier.size(30.dp), color = MaterialTheme.colorScheme.surface, strokeWidth = 3.dp)
            else Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (state.isPlaying) "Pause" else "Play", Modifier.size(40.dp))
        }
    }
}

/** Full-screen player. [lyrics] is drawn in place of the artwork when the lyrics button is on. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FullPlayer(visible: Boolean, state: PlayerState, onClose: () -> Unit, onEqualizer: () -> Unit = {}) {
    AnimatedVisibility(visible && state.song != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
        val song = state.song ?: return@AnimatedVisibility
        val app = App.get(LocalContext.current)
        val liked by remember(song.id) { app.library.isLiked(song.id) }.collectAsState(false)
        var showQueue by remember { mutableStateOf(false) }
        var showMenu by remember { mutableStateOf(false) }
        var showSleep by remember { mutableStateOf(false) }
        var showLyrics by remember { mutableStateOf(false) }
        var seeking by remember { mutableStateOf(false) }
        var seekValue by remember { mutableFloatStateOf(0f) }
        val scope = rememberCoroutineScope()
        BackHandler { onClose() }

        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            // Background: blurred artwork on Android 12+, a soft gradient below that.
            if (Build.VERSION.SDK_INT >= 31) Artwork(song.thumbnail, song.title, Modifier.fillMaxSize().blur(80.dp).alpha(0.55f))
            else Box(Modifier.fillMaxSize().background(placeholderBrush(song.title)).alpha(0.35f))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.92f)))))

            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = Space.xl)) {
                Row(Modifier.fillMaxWidth().padding(vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.ExpandMore, "Close player", Modifier.size(30.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("PLAYING FROM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(song.album ?: song.artistLine, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onEqualizer) { Icon(Icons.Rounded.Tune, "Equalizer") }
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                }
                Spacer(Modifier.weight(0.6f))
                if (showLyrics) LyricsView(song, state.positionMs, Modifier.fillMaxWidth().weight(4f))
                else Artwork(song.thumbnail, song.title, Modifier.fillMaxWidth().aspectRatio(1f), shape = MaterialTheme.shapes.large)
                Spacer(Modifier.weight(0.6f))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(song.title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(song.artistLine, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = { scope.launch { withContext(Dispatchers.IO) { app.library.setLiked(song, !liked) } } }) {
                        Icon(if (liked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, if (liked) "Unlike" else "Like",
                            tint = if (liked) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface)
                    }
                }
                Spacer(Modifier.height(Space.sm))
                val dur = state.durationMs.coerceAtLeast(1)
                Slider(
                    value = if (seeking) seekValue else (state.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                    onValueChange = { seeking = true; seekValue = it },
                    onValueChangeFinished = { app.player.seekTo((seekValue * dur).toLong()); seeking = false },
                    colors = SliderDefaults.colors(thumbColor = MaterialTheme.colorScheme.onSurface, activeTrackColor = MaterialTheme.colorScheme.onSurface),
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(formatTime(if (seeking) (seekValue * dur).toLong() else state.positionMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(formatTime(state.durationMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth().padding(vertical = Space.md), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { app.player.setShuffle(!state.shuffle) }) {
                        Icon(Icons.Rounded.Shuffle, "Shuffle", tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { app.player.previous() }, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipPrevious, "Previous", Modifier.size(38.dp)) }
                    PlayPause(state, small = false) { app.player.toggle() }
                    IconButton(onClick = { app.player.next() }, Modifier.size(56.dp)) { Icon(Icons.Rounded.SkipNext, "Next", Modifier.size(38.dp)) }
                    IconButton(onClick = { app.player.cycleRepeat() }) {
                        Icon(if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat, "Repeat",
                            tint = if (state.repeatMode != Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                state.error?.let { err ->
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(start = Space.md), verticalAlignment = Alignment.CenterVertically) {
                            Text(err, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                            IconButton(onClick = { app.player.dismissError() }) { Icon(Icons.Rounded.Close, "Dismiss") }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = Space.md), horizontalArrangement = Arrangement.SpaceAround) {
                    TextButton(onClick = { showLyrics = !showLyrics }) {
                        Icon(Icons.Rounded.Lyrics, null, tint = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp)); Text("Lyrics", color = if (showLyrics) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                    }
                    TextButton(onClick = { showSleep = true }) {
                        Icon(Icons.Rounded.Bedtime, null, tint = if (state.sleepAtMs != null || state.sleepAtEndOfSong) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp)); Text(sleepLabel(state), color = MaterialTheme.colorScheme.onSurface)
                    }
                    TextButton(onClick = { showQueue = true }) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, null, tint = MaterialTheme.colorScheme.onSurface)
                        Spacer(Modifier.width(6.dp)); Text("Up next", color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        if (showMenu) SongActionsSheet(song, onDismiss = { showMenu = false })
        if (showQueue) QueueSheet(state) { showQueue = false }
        if (showSleep) SleepDialog(state) { showSleep = false }
    }
}

private fun sleepLabel(s: PlayerState): String = when {
    s.sleepAtEndOfSong -> "End of song"
    s.sleepAtMs != null -> "${((s.sleepAtMs - System.currentTimeMillis()) / 60_000 + 1).coerceAtLeast(1)} min"
    else -> "Sleep"
}

@Composable
private fun SleepDialog(state: PlayerState, onDone: () -> Unit) {
    val app = App.get(LocalContext.current)
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text("Sleep timer") },
        text = {
            Column {
                listOf(5, 10, 15, 30, 45, 60, 90).forEach { m ->
                    Text("$m minutes", Modifier.fillMaxWidth().clickable { app.player.setSleepTimer(m); onDone() }.padding(vertical = 12.dp))
                }
                Text("End of this song", Modifier.fillMaxWidth().clickable { app.player.sleepAtEndOfSong(); onDone() }.padding(vertical = 12.dp))
            }
        },
        confirmButton = {
            if (state.sleepAtMs != null || state.sleepAtEndOfSong) TextButton(onClick = { app.player.cancelSleepTimer(); onDone() }) { Text("Turn off") }
        },
        dismissButton = { TextButton(onClick = onDone) { Text("Close") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(state: PlayerState, onDismiss: () -> Unit) {
    val app = App.get(LocalContext.current)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = state.index.coerceAtLeast(0))
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxHeight(0.85f)) {
            Row(Modifier.padding(horizontal = Space.gutter), verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text("${state.queue.size} songs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = { app.player.clearQueue(); onDismiss() }) { Text("Clear") }
            }
            if (state.loadingRadio) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = Space.gutter))
            LazyColumn(state = listState, modifier = Modifier.navigationBarsPadding()) {
                itemsIndexed(state.queue, key = { i, s -> "$i:${s.id}" }) { i, s ->
                    val current = i == state.index
                    Row(
                        Modifier.fillMaxWidth().clickable { app.player.skipTo(i) }
                            .background(if (current) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f) else Color.Transparent)
                            .padding(start = Space.gutter, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Artwork(s.thumbnail, s.title, Modifier.size(44.dp).clip(MaterialTheme.shapes.extraSmall))
                        Spacer(Modifier.width(Space.md))
                        Column(Modifier.weight(1f)) {
                            Text(s.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            Text(s.artistLine, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(onClick = { app.player.move(i, i - 1) }, enabled = i > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Move up") }
                        IconButton(onClick = { app.player.move(i, i + 1) }, enabled = i < state.queue.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Move down") }
                        IconButton(onClick = { app.player.removeAt(i) }, enabled = !current) { Icon(Icons.Rounded.Delete, "Remove") }
                    }
                }
            }
        }
    }
}
