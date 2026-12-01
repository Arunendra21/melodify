package app.melodify.ui.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.data.Song
import app.melodify.lyrics.Lrc
import app.melodify.lyrics.Lyrics
import app.melodify.ui.theme.Space

/** Lyrics for the playing song. Synced lyrics follow the song; tap a line to jump there. */
@Composable
fun LyricsView(song: Song, positionMs: Long, modifier: Modifier = Modifier) {
    val app = App.get(LocalContext.current)
    val lyrics by produceState<Lyrics?>(null, song.id) { value = runCatching { app.lyrics.lyrics(song) }.getOrDefault(Lyrics.None) }
    Box(modifier, contentAlignment = Alignment.Center) {
        when (val l = lyrics) {
            null -> CircularProgressIndicator()
            Lyrics.None -> Text("No lyrics found for this song.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Lyrics.Instrumental -> Text("Instrumental", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            is Lyrics.Plain -> Text(l.text, Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = Space.lg),
                style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            is Lyrics.Synced -> {
                val current = Lrc.indexAt(l.lines, positionMs + 250)
                val list = rememberLazyListState()
                LaunchedEffect(current) { if (current >= 0) list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
                LazyColumn(state = list, contentPadding = PaddingValues(vertical = 120.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    itemsIndexed(l.lines) { i, line ->
                        val color by animateColorAsState(
                            if (i == current) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = if (i < current) 0.35f else 0.5f),
                            label = "lyric",
                        )
                        Text(
                            line.text.ifBlank { "♪" }, color = color,
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = if (i == current) FontWeight.ExtraBold else FontWeight.Bold),
                            modifier = Modifier.fillMaxWidth().clickable { app.player.seekTo(line.timeMs) },
                        )
                    }
                }
            }
        }
    }
}
