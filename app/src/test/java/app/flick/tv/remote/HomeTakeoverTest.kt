package app.flick.tv.remote

import android.view.KeyEvent.*
import app.flick.tv.remote.HomeTakeover.Action.*
import org.junit.Assert.*
import org.junit.Test

class HomeTakeoverTest {
    private val home = "com.google.android.apps.tv.launcherx"
    @Test fun shortPressOpensThisLauncher() {
        val t = HomeTakeover()
        assertEquals(Consume, t.onKey(KEYCODE_HOME, ACTION_DOWN, 0, true))
        assertEquals(OpenHome, t.onKey(KEYCODE_HOME, ACTION_UP, 120, true))
        assertEquals(Ignore, t.onKey(KEYCODE_HOME, ACTION_UP, 120, true))
    }
    @Test fun longPressOpensQuickSettings() {
        val t = HomeTakeover()
        t.onKey(KEYCODE_HOME, ACTION_DOWN, 0, true); t.onKey(KEYCODE_HOME, ACTION_DOWN, 550, true)
        assertEquals(OpenQuickSettings, t.onKey(KEYCODE_HOME, ACTION_UP, 700, true))
    }
    @Test fun switchedOffLeavesHomeToAndroid() {
        val t = HomeTakeover()
        assertEquals(Ignore, t.onKey(KEYCODE_HOME, ACTION_DOWN, 0, false)); assertEquals(Ignore, t.onKey(KEYCODE_HOME, ACTION_UP, 90, true))
        assertEquals(Ignore, t.onKey(KEYCODE_BACK, ACTION_DOWN, 0, true))
    }
    @Test fun onlyTheHomeScreenItselfIsReplaced() {
        val screen = "$home.home.HomeActivity"
        assertTrue(HomeTakeover.isOtherHome(home, screen, home, screen, "app.flick.tv.home"))
        assertFalse(HomeTakeover.isOtherHome(home, "$home.search.SearchActivity", home, screen, "app.flick.tv.home"))
        assertFalse(HomeTakeover.isOtherHome("app.flick.tv.home", "x", "app.flick.tv.home", "x", "app.flick.tv.home"))
    }
}
