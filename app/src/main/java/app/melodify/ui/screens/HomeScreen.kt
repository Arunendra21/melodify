package app.melodify.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.melodify.App
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Route
import app.melodify.ui.components.CardRowSkeleton
import app.melodify.ui.components.ErrorState
import app.melodify.ui.components.SectionHeader
import app.melodify.ui.components.ShimmerBox
import app.melodify.ui.components.SquareCard
import app.melodify.ui.theme.Space
import app.melodify.ui.transfer.ResyncBanner
import app.melodify.youtube.HomeSection
import kotlinx.coroutines.launch
import java.util.Calendar

class HomeViewModel(private val app: App) : ViewModel() {
    var sections by mutableStateOf<List<HomeSection>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var loadingMore by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    private var continuation: String? = null

    init { load() }

    fun load() {
        if (loading) return
        loading = true; error = null
        viewModelScope.launch {
            runCatching { app.youtube.home() }
                .onSuccess { sections = it.sections; continuation = it.continuation }
                .onFailure { error = if (sections.isEmpty()) "Couldn't load your home feed. Check your connection." else null }
            loading = false
        }
    }

    fun loadMore() {
        val c = continuation ?: return
        if (loadingMore) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { app.youtube.homeMore(c) }.onSuccess { page ->
                val titles = sections.map { it.title }.toSet()
                sections = sections + page.sections.filter { it.title !in titles }
                continuation = page.continuation
            }.onFailure { continuation = null }
            loadingMore = false
        }
    }
}

private fun greeting(): String = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 5..11 -> "Good morning"
    in 12..16 -> "Good afternoon"
    in 17..21 -> "Good evening"
    else -> "Late night listening"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val vm: HomeViewModel = viewModel { HomeViewModel(app) }
    val history by remember { app.library.history(20) }.collectAsState(emptyList())
    val playlists by remember { app.library.playlists() }.collectAsState(emptyList())
    val listState = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 3 } == true } }
    LaunchedEffect(nearEnd) { if (nearEnd) vm.loadMore() }

    PullToRefreshBox(isRefreshing = vm.loading && vm.sections.isNotEmpty(), onRefresh = vm::load, modifier = Modifier.fillMaxSize()) {
        LazyColumn(state = listState, contentPadding = PaddingValues(bottom = Space.xxl)) {
            item {
                Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = Space.gutter, end = 4.dp, top = Space.md), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("MELODIFY", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(greeting(), style = MaterialTheme.typography.headlineMedium)
                    }
                    IconButton(onClick = { nav.push(Route.Stats) }) { Icon(Icons.Outlined.BarChart, "Your stats") }
                    IconButton(onClick = { nav.push(Route.Settings) }) { Icon(Icons.Outlined.Settings, "Settings") }
                }
            }
            if (app.settings.resyncDue()) item { ResyncBanner { nav.selectTab(Route.Transfer) } }
            if (history.isNotEmpty()) item {
                SectionHeader("Recently played", action = "History") { nav.push(Route.History) }
                LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    items(history.distinctBy { it.first.id }.take(15), key = { it.first.id }) { (song, _) ->
                        SquareCard(song.title, song.artistLine, song.thumbnail, width = 128.dp) { app.player.playRadio(song) }
                    }
                }
            }
            if (playlists.isNotEmpty()) item {
                SectionHeader("Your playlists", action = "Library") { nav.selectTab(Route.Library) }
                LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    items(playlists.take(12), key = { it.id }) { p ->
                        SquareCard(p.name, "${p.songCount} songs", p.thumbnails.firstOrNull(), width = 128.dp) { nav.push(Route.LocalPlaylist(p.id)) }
                    }
                }
            }
            when {
                vm.sections.isEmpty() && vm.loading -> items(3) {
                    Column {
                        ShimmerBox(Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.md).fillMaxWidth(0.5f).height(22.dp))
                        CardRowSkeleton()
                    }
                }
                vm.sections.isEmpty() && vm.error != null -> item { ErrorState(vm.error!!, onRetry = vm::load) }
                else -> items(vm.sections, key = { it.title }) { ShelfRow(it) }
            }
            if (vm.loadingMore) item {
                Row(Modifier.fillMaxWidth().padding(Space.xl), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() }
            }
            item { Spacer(Modifier.height(Space.lg)) }
        }
    }
}
