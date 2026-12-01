package app.melodify.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No navigator") }

private data class TabItem(val tab: Route.Tab, val label: String, val icon: ImageVector, val selectedIcon: ImageVector)

private val tabs = listOf(
    TabItem(Route.Home, "Home", Icons.Outlined.Home, Icons.Rounded.Home),
    TabItem(Route.Search, "Search", Icons.Outlined.Search, Icons.Rounded.Search),
    TabItem(Route.Library, "Library", Icons.Outlined.LibraryMusic, Icons.Rounded.LibraryMusic),
    TabItem(Route.Transfer, "Transfer", Icons.Outlined.SwapHoriz, Icons.Rounded.SwapHoriz),
)

/**
 * App shell: bottom navigation, the screen for the current route, and a slot above the
 * navigation bar for the mini player.
 */
@Composable
fun MelodifyApp(
    navigator: Navigator = remember { Navigator() },
    miniPlayer: @Composable () -> Unit = {},
    screen: @Composable (Route) -> Unit,
) {
    BackHandler(enabled = navigator.canGoBack) { navigator.back() }
    CompositionLocalProvider(LocalNavigator provides navigator) {
        Scaffold(
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                Column {
                    miniPlayer()
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                        tabs.forEach { item ->
                            val selected = navigator.tab == item.tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigator.selectTab(item.tab) },
                                icon = { Icon(if (selected) item.selectedIcon else item.icon, item.label) },
                                label = { Text(item.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }
            },
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                AnimatedContent(
                    targetState = navigator.current,
                    transitionSpec = {
                        if (targetState is Route.Tab || initialState is Route.Tab && targetState is Route.Tab) {
                            fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                        } else {
                            (slideInHorizontally(tween(240)) { it / 8 } + fadeIn(tween(240))) togetherWith fadeOut(tween(120))
                        }
                    },
                    label = "route",
                ) { route -> screen(route) }
            }
        }
    }
}
