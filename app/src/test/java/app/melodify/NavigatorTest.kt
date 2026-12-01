package app.melodify

import app.melodify.ui.Navigator
import app.melodify.ui.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigatorTest {
    @Test fun keepsAStackPerTab() {
        val n = Navigator()
        n.push(Route.Album("MPREb_1"))
        n.selectTab(Route.Library)
        n.push(Route.LikedSongs)
        n.selectTab(Route.Home)
        assertEquals(Route.Album("MPREb_1"), n.current)
        n.selectTab(Route.Library)
        assertEquals(Route.LikedSongs, n.current)
    }

    @Test fun backGoesUpThenHome() {
        val n = Navigator()
        n.selectTab(Route.Search)
        n.push(Route.Artist("UC1"))
        assertTrue(n.back()); assertEquals(Route.Search, n.current)
        assertTrue(n.back()); assertEquals(Route.Home, n.current)
        assertFalse(n.back())
    }

    @Test fun tappingTheSameTabReturnsToItsTop() {
        val n = Navigator()
        n.push(Route.Album("a")); n.push(Route.Artist("b"))
        n.selectTab(Route.Home)
        assertEquals(Route.Home, n.current)
    }

    @Test fun noDuplicatePushes() {
        val n = Navigator()
        n.push(Route.Settings); n.push(Route.Settings)
        assertEquals(2, n.stack.size)
    }
}
