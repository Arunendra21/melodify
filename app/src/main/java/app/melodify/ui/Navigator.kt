package app.melodify.ui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.mutableStateListOf

/** Every place the app can show. Tabs are roots; the rest are pushed on top. */
sealed interface Route {
    sealed interface Tab : Route
    data object Home : Tab
    data object Search : Tab
    data object Library : Tab
    data object Transfer : Tab

    data class Album(val browseId: String, val title: String? = null) : Route
    data class Artist(val browseId: String, val name: String? = null) : Route
    data class OnlinePlaylist(val browseId: String, val title: String? = null) : Route
    data class LocalPlaylist(val id: Long) : Route
    data object LikedSongs : Route
    data object History : Route
    data object Stats : Route
    data object Settings : Route
    data object Services : Route
    data object Help : Route
    data object About : Route
    data object TransferHistory : Route
    data class TransferReport(val jobId: Long) : Route
    data object Compare : Route
    data object Equalizer : Route
}

/** A small back stack. One stack per tab, so switching tabs keeps your place. */
@Stable
class Navigator(start: Route.Tab = Route.Home) {
    private val stacks = mutableMapOf<Route.Tab, MutableList<Route>>()
    val stack = mutableStateListOf<Route>(start)

    val current: Route get() = stack.last()
    val tab: Route.Tab get() = stack.first() as Route.Tab
    val canGoBack: Boolean get() = stack.size > 1 || tab != Route.Home

    fun push(route: Route) {
        if (route is Route.Tab) return selectTab(route)
        if (stack.lastOrNull() != route) stack.add(route)
    }

    fun selectTab(t: Route.Tab) {
        if (t == tab) {
            while (stack.size > 1) stack.removeAt(stack.lastIndex) // tap again: back to the top
            return
        }
        stacks[tab] = stack.toMutableList()
        val next = stacks[t] ?: mutableListOf(t)
        stack.clear()
        stack.addAll(next)
    }

    fun back(): Boolean {
        if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }
        if (tab != Route.Home) { selectTab(Route.Home); return true }
        return false
    }
}
