package app.melodify.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.data.Song
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Navigator
import app.melodify.ui.Route
import app.melodify.ui.components.Artwork
import app.melodify.ui.components.SectionHeader
import app.melodify.ui.components.SongActionsSheet
import app.melodify.ui.components.SongRow
import app.melodify.ui.components.SquareCard
import app.melodify.ui.theme.Space
import app.melodify.youtube.AlbumItem
import app.melodify.youtube.ArtistItem
import app.melodify.youtube.HomeSection
import app.melodify.youtube.PlaylistItem
import app.melodify.youtube.SongItem
import app.melodify.youtube.YtItem

/** What tapping an item does: songs play (followed by their radio), everything else opens its page. */
fun openItem(item: YtItem, nav: Navigator, app: App) {
    when (item) {
        is SongItem -> app.player.playRadio(item.song)
        is AlbumItem -> nav.push(Route.Album(item.browseId, item.title))
        is ArtistItem -> nav.push(Route.Artist(item.browseId, item.title))
        is PlaylistItem -> nav.push(Route.OnlinePlaylist(item.browseId, item.title))
    }
}

fun subtitleOf(item: YtItem): String = when (item) {
    is SongItem -> (if (item.song.isVideo) "Video • " else "") + item.song.subtitle
    is AlbumItem -> item.subtitle
    is ArtistItem -> item.subtitle ?: "Artist"
    is PlaylistItem -> item.subtitle.ifBlank { "Playlist" }
}

/** One row for any YouTube Music item. Songs get a "more" menu. */
@Composable
fun YtItemRow(item: YtItem, playingId: String? = null) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    var menu by remember { mutableStateOf<Song?>(null) }
    if (item is SongItem) {
        SongRow(item.song.title, subtitleOf(item), item.song.thumbnail, explicit = item.song.explicit,
            playing = item.song.id == playingId, onMore = { menu = item.song }) { openItem(item, nav, app) }
    } else {
        Row(
            Modifier.fillMaxWidth().clickable { openItem(item, nav, app) }.padding(horizontal = Space.gutter, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Artwork(
                item.thumbnail, item.title, Modifier.size(52.dp),
                shape = if (item is ArtistItem) CircleShape else MaterialTheme.shapes.small,
                icon = when (item) { is ArtistItem -> Icons.Rounded.Person; is AlbumItem -> Icons.Rounded.Album; else -> Icons.AutoMirrored.Rounded.QueueMusic },
            )
            Spacer(Modifier.width(Space.md))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitleOf(item), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    menu?.let { SongActionsSheet(it, onDismiss = { menu = null }) }
}

/** A titled horizontal shelf of cards (home feed, artist and album pages). */
@Composable
fun ShelfRow(section: HomeSection) {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    SectionHeader(section.title, subtitle = section.strapline)
    LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
        items(section.items, key = { it.key }) { item ->
            SquareCard(item.title, subtitleOf(item), item.thumbnail, circle = item is ArtistItem) { openItem(item, nav, app) }
        }
    }
}

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(start = if (onBack == null) Space.gutter else 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
}
