package app.melodify.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Construction
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import app.melodify.ui.components.EmptyState
import app.melodify.ui.screens.AboutScreen
import app.melodify.ui.screens.AlbumScreen
import app.melodify.ui.screens.CompareScreen
import app.melodify.ui.screens.StatsScreen
import app.melodify.ui.screens.HelpScreen
import app.melodify.ui.screens.ServicesScreen
import app.melodify.ui.screens.SettingsScreen
import app.melodify.ui.screens.ArtistScreen
import app.melodify.ui.screens.EqualizerScreen
import app.melodify.ui.screens.HistoryScreen
import app.melodify.ui.screens.OnlinePlaylistScreen
import app.melodify.ui.screens.HomeScreen
import app.melodify.ui.screens.LibraryScreen
import app.melodify.ui.screens.LikedSongsScreen
import app.melodify.ui.screens.LocalPlaylistScreen
import app.melodify.ui.screens.SearchScreen
import app.melodify.ui.screens.TopBar
import app.melodify.ui.transfer.TransferHistoryScreen
import app.melodify.ui.transfer.TransferReportScreen
import app.melodify.ui.transfer.TransferScreen

/** Maps every route to its screen. */
@Composable
fun Screen(route: Route) {
    val nav = LocalNavigator.current
    when (route) {
        Route.Home -> HomeScreen()
        Route.Search -> SearchScreen()
        Route.Library -> LibraryScreen()
        Route.LikedSongs -> LikedSongsScreen()
        Route.History -> HistoryScreen()
        is Route.LocalPlaylist -> LocalPlaylistScreen(route.id)
        is Route.Album -> AlbumScreen(route)
        is Route.Artist -> ArtistScreen(route)
        is Route.OnlinePlaylist -> OnlinePlaylistScreen(route)
        Route.Equalizer -> EqualizerScreen()
        Route.Transfer -> TransferScreen()
        Route.Settings -> SettingsScreen()
        Route.Stats -> StatsScreen()
        Route.Compare -> CompareScreen()
        Route.Services -> ServicesScreen()
        Route.Help -> HelpScreen()
        Route.About -> AboutScreen()
        Route.TransferHistory -> TransferHistoryScreen()
        is Route.TransferReport -> TransferReportScreen(route.jobId)
        else -> Column(Modifier.fillMaxSize()) {
            TopBar(route::class.simpleName.orEmpty(), onBack = { nav.back() })
            EmptyState(Icons.Rounded.Construction, "Almost here", "This part of Melodify is still being built.")
        }
    }
}
