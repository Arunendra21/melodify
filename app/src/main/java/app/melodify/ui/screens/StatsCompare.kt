package app.melodify.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CompareArrows
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.data.Library
import app.melodify.data.Song
import app.melodify.transfer.MatchResult
import app.melodify.transfer.SourceLibrary
import app.melodify.transfer.SourceTrack
import app.melodify.transfer.TransferService
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Route
import app.melodify.ui.components.EmptyState
import app.melodify.ui.components.SectionHeader
import app.melodify.ui.components.SongRow
import app.melodify.ui.theme.Space
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun StatsScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    var range by remember { mutableIntStateOf(30) }
    val since = remember(range) { if (range == 0) 0L else System.currentTimeMillis() - range * 86_400_000L }
    val totals by remember(since) { app.library.listeningTotals(since) }.collectAsState(0 to 0L)
    val top by remember(since) { app.library.topSongs(since, 10) }.collectAsState(emptyList())
    val artists by remember(since) { app.library.topArtists(since, 8) }.collectAsState(emptyList())
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item {
            TopBar("Your stats", onBack = nav::back)
            LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                items(listOf(7 to "Last 7 days", 30 to "Last 30 days", 0 to "All time")) { (d, label) -> FilterChip(range == d, { range = d }, { Text(label) }) }
            }
        }
        if (totals.first == 0) item { EmptyState(Icons.Rounded.BarChart, "Nothing to show yet", "Listen for a while: songs played for 30 seconds or more count toward your stats.") }
        else {
            item {
                Row(Modifier.padding(Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    Big("${totals.first}", "plays", Modifier.weight(1f))
                    Big("${totals.second / 60_000}", "minutes listened", Modifier.weight(1f))
                }
            }
            item { SectionHeader("Top artists") }
            val maxA = artists.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
            items(artists) { (name, n) -> Bar(name, n, maxA, "plays") }
            item { SectionHeader("Top songs") }
            itemsIndexed(top, key = { _, p -> p.song.id }) { i, p ->
                SongRow(p.song.title, "${p.plays} plays • ${p.song.artistLine}", p.song.thumbnail,
                    leading = { Text("${i + 1}", Modifier.width(28.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary) }) {
                    app.player.play(top.map { it.song }, i)
                }
            }
        }
    }
}

@Composable
private fun Big(value: String, label: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large, modifier = modifier) {
        Column(Modifier.padding(Space.lg)) {
            Text(value, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Bar(label: String, value: Int, max: Int, unit: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 6.dp)) {
        Row { Text(label, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("$value $unit", style = MaterialTheme.typography.bodySmall) }
        Spacer(Modifier.height(4.dp))
        Box(Modifier.fillMaxWidth().height(8.dp).background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.extraSmall)) {
            Box(Modifier.fillMaxWidth(value.toFloat() / max).fillMaxHeight().background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.extraSmall))
        }
    }
}

/** Result of comparing a source library (last Spotify read) with the Melodify library. */
data class Comparison(val inBoth: List<SourceTrack>, val missing: List<Pair<SourceTrack, Song>>, val notOnYouTube: List<SourceTrack>, val unchecked: List<SourceTrack>)

/** Compares liked songs: matched songs that are liked in Melodify, matched but missing, and never found. */
fun compareLiked(library: Library, source: SourceLibrary, likedIds: Set<String>): Comparison {
    val both = mutableListOf<SourceTrack>(); val missing = mutableListOf<Pair<SourceTrack, Song>>()
    val none = mutableListOf<SourceTrack>(); val unchecked = mutableListOf<SourceTrack>()
    source.liked.forEach { t ->
        val cached = library.matchOptions(t.key)
        if (cached == null) { unchecked += t; return@forEach }
        val r = MatchResult.fromJson(cached.first)
        val song = cached.second?.let { id -> r.options.firstOrNull { it.song.id == id }?.song } ?: r.best?.takeIf { r.isAuto }?.song
        when {
            song == null -> none += t
            song.id in likedIds -> both += t
            else -> missing += t to song
        }
    }
    return Comparison(both, missing, none, unchecked)
}

@Composable
fun CompareScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val source = remember { TransferService.savedSource(ctx) }
    val cmp by produceState<Comparison?>(null, refresh) {
        value = source?.let { s -> withContext(Dispatchers.IO) { compareLiked(app.library, s, app.library.likedSongs().first().map { it.id }.toSet()) } }
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { TopBar("Spotify vs Melodify", onBack = nav::back) }
        if (source == null) item {
            EmptyState(Icons.Rounded.CompareArrows, "Read your Spotify library first", "Connect Spotify in the Transfer tab. Then this page shows what's missing.", action = "Go to Transfer") { nav.selectTab(Route.Transfer) }
        }
        cmp?.let { c ->
            item {
                Text("Liked songs on Spotify, compared with your Melodify likes.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.gutter))
                Row(Modifier.padding(Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    Big("${c.inBoth.size}", "in both", Modifier.weight(1f))
                    Big("${c.missing.size}", "missing here", Modifier.weight(1f))
                    Big("${c.notOnYouTube.size + c.unchecked.size}", "not matched", Modifier.weight(1f))
                }
                if (c.missing.isNotEmpty()) Button(onClick = {
                    scope.launch {
                        val n = withContext(Dispatchers.IO) { app.library.transaction { c.missing.count { (_, s) -> app.library.likeIfNot(s, System.currentTimeMillis()) } } }
                        Toast.makeText(ctx, "Added $n songs to your liked songs", Toast.LENGTH_SHORT).show(); refresh++
                    }
                }, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.gutter)) { Text("Add ${c.missing.size} missing songs") }
            }
            if (c.missing.isNotEmpty()) { item { SectionHeader("Missing in Melodify") }; items(c.missing, key = { "m:" + it.first.key }) { (t, s) -> SongRow(t.title, t.artists.joinToString(", "), s.thumbnail) { app.player.playRadio(s) } } }
            if (c.notOnYouTube.isNotEmpty()) { item { SectionHeader("Not found on YouTube Music") }; items(c.notOnYouTube, key = { "n:" + it.key }) { t -> SongRow(t.title, t.artists.joinToString(", "), null) {} } }
            if (c.unchecked.isNotEmpty()) item {
                Text("${c.unchecked.size} liked songs haven't been searched yet. Run a transfer to match them.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(Space.gutter))
            }
        }
    }
}
