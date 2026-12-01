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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.melodify.App
import app.melodify.ui.LocalNavigator
import app.melodify.ui.components.Artwork
import app.melodify.ui.components.EmptyState
import app.melodify.ui.components.ErrorState
import app.melodify.ui.components.SongRowSkeleton
import app.melodify.ui.theme.Space
import app.melodify.youtube.ArtistItem
import app.melodify.youtube.SearchFilter
import app.melodify.youtube.SearchPage
import app.melodify.youtube.Suggestions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class SearchViewModel(private val app: App) : ViewModel() {
    var query by mutableStateOf(""); private set
    var submitted by mutableStateOf<String?>(null); private set
    var filter by mutableStateOf(SearchFilter.ALL); private set
    var suggestions by mutableStateOf(Suggestions(emptyList(), emptyList())); private set
    var page by mutableStateOf<SearchPage?>(null); private set
    var loading by mutableStateOf(false); private set
    var loadingMore by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    private var suggestJob: Job? = null
    private var searchJob: Job? = null

    fun onQuery(q: String) {
        query = q
        suggestJob?.cancel()
        if (q.isBlank()) { suggestions = Suggestions(emptyList(), emptyList()); return }
        suggestJob = viewModelScope.launch {
            delay(250)
            runCatching { app.youtube.suggestions(q) }.onSuccess { suggestions = it }
        }
    }

    fun submit(q: String = query, f: SearchFilter = filter) {
        if (q.isBlank()) return
        query = q; submitted = q.trim(); filter = f
        suggestJob?.cancel()
        searchJob?.cancel()
        loading = true; error = null; page = null
        if (app.settings.searchHistoryEnabled.value) viewModelScope.launch(Dispatchers.IO) { app.library.addSearch(q) }
        searchJob = viewModelScope.launch {
            runCatching { app.youtube.search(q.trim(), f) }
                .onSuccess { page = it }
                .onFailure { error = "Search failed. Check your connection and try again." }
            loading = false
        }
    }

    fun loadMore() {
        val p = page ?: return
        val c = p.continuation ?: return
        if (loadingMore || filter == SearchFilter.ALL) return
        loadingMore = true
        viewModelScope.launch {
            runCatching { app.youtube.searchMore(c, filter) }.onSuccess { more ->
                val seen = p.items.map { it.key }.toHashSet()
                page = p.copy(items = p.items + more.items.filter { seen.add(it.key) }, continuation = more.continuation)
            }.onFailure { page = p.copy(continuation = null) }
            loadingMore = false
        }
    }

    fun clear() { query = ""; submitted = null; page = null; error = null; suggestions = Suggestions(emptyList(), emptyList()) }
}

@Composable
fun SearchScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val vm: SearchViewModel = viewModel { SearchViewModel(app) }
    val recent by remember { app.library.recentSearches() }.collectAsState(emptyList())
    val playing by app.player.state.collectAsState()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    var editing by remember { mutableStateOf(vm.submitted == null) }
    val listState = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index?.let { it >= listState.layoutInfo.totalItemsCount - 5 } == true } }
    LaunchedEffect(nearEnd) { if (nearEnd) vm.loadMore() }
    LaunchedEffect(Unit) { if (vm.submitted == null) focus.requestFocus() }

    fun submit(q: String) { vm.submit(q); editing = false; keyboard?.hide() }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        TextField(
            value = vm.query,
            onValueChange = { vm.onQuery(it); editing = true },
            modifier = Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.sm).focusRequester(focus),
            placeholder = { Text("Songs, artists, albums, playlists") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = { if (vm.query.isNotEmpty()) IconButton(onClick = { vm.clear(); editing = true; focus.requestFocus() }) { Icon(Icons.Rounded.Close, "Clear") } },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { submit(vm.query) }),
        )

        if (editing || vm.submitted == null) {
            LazyColumn(contentPadding = PaddingValues(bottom = Space.xxl)) {
                if (vm.query.isBlank()) {
                    if (recent.isEmpty()) item {
                        EmptyState(Icons.Rounded.Search, "Find your music", "Search YouTube Music's whole catalog. Your recent searches will show up here.")
                    } else {
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = Space.gutter, end = 4.dp, top = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                                Text("Recent searches", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                TextButton(onClick = { app.library.clearSearches() }) { Text("Clear all") }
                            }
                        }
                        items(recent, key = { "r:$it" }) { q ->
                            Row(Modifier.fillMaxWidth().clickable { submit(q) }.padding(start = Space.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.History, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(Modifier.width(Space.lg))
                                Text(q, Modifier.weight(1f).padding(vertical = 14.dp))
                                IconButton(onClick = { app.library.removeSearch(q) }) { Icon(Icons.Rounded.Close, "Remove", Modifier.size(18.dp)) }
                            }
                        }
                    }
                } else {
                    items(vm.suggestions.queries, key = { "q:$it" }) { q ->
                        Row(Modifier.fillMaxWidth().clickable { submit(q) }.padding(start = Space.gutter, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(Space.lg))
                            Text(q, Modifier.weight(1f).padding(vertical = 14.dp))
                            IconButton(onClick = { vm.onQuery("$q ") }) { Icon(Icons.Rounded.NorthWest, "Use", Modifier.size(18.dp)) }
                        }
                    }
                    items(vm.suggestions.items, key = { "i:" + it.key }) { YtItemRow(it, playing.song?.id) }
                }
            }
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                items(SearchFilter.entries.toList()) { f ->
                    FilterChip(selected = vm.filter == f, onClick = { vm.submit(vm.submitted ?: vm.query, f) }, label = { Text(f.label) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)))
                }
            }
            when {
                vm.loading -> SongRowSkeleton(8)
                vm.error != null -> ErrorState(vm.error!!) { vm.submit() }
                vm.page != null && vm.page!!.items.isEmpty() && vm.page!!.top == null ->
                    EmptyState(Icons.Rounded.SearchOff, "No results", "Nothing matched \"${vm.submitted}\". Try different words or another filter.")
                else -> LazyColumn(state = listState, contentPadding = PaddingValues(bottom = Space.xxl)) {
                    vm.page?.top?.let { top ->
                        item { TopResultCard(top) }
                        items(vm.page!!.topExtras, key = { "t:" + it.key }) { YtItemRow(it, playing.song?.id) }
                    }
                    items(vm.page?.items.orEmpty(), key = { it.key }) { YtItemRow(it, playing.song?.id) }
                    if (vm.loadingMore) item { Row(Modifier.fillMaxWidth().padding(Space.lg), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
                }
            }
        }
    }
}

@Composable
private fun TopResultCard(item: app.melodify.youtube.YtItem) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.large,
        modifier = Modifier.fillMaxWidth().padding(Space.gutter).clickable { openItem(item, nav, app) },
    ) {
        Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
            Artwork(item.thumbnail, item.title, Modifier.size(84.dp), shape = if (item is ArtistItem) CircleShape else MaterialTheme.shapes.medium)
            Spacer(Modifier.width(Space.lg))
            Column(Modifier.weight(1f)) {
                Text("TOP RESULT", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(2.dp))
                Text(item.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitleOf(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
