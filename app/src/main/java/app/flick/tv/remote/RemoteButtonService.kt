package app.flick.tv.remote

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import app.flick.tv.FlickApplication

/**
 * Receives remote keys and the name of a screen that opens. AppProfileController borrows the screen of
 * two named apps for a moment after they were opened, to press a profile. PlayerScreenWatcher reads title and
 * time in the player of Play, and episode numbers in VTM GO and VRT MAX. No other screen is read.
 */
class RemoteButtonService : AccessibilityService() {
    private val runtime get() = (application as FlickApplication).runtime
    private val home = HomeTakeover()

    override fun onServiceConnected() {
        runtime.remoteButtons.refresh()
        val read = {
            // Android refreshes its copy of a screen from events this service does not ask for, so start clean.
            if (Build.VERSION.SDK_INT >= 33) clearCache()
            rootInActiveWindow
        }
        runtime.appProfiles.connect(read)
        runtime.playerScreen.connect(read)
        // At startup the built-in home screen can open before this service is ready.
        if (SystemClock.elapsedRealtime() < STARTUP_MILLIS) runtime.openInsteadOfOtherHome()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) runtime.playerScreen.onKey()
        return when (home.onKey(event.keyCode, event.action, event.eventTime - event.downTime, runtime.takesOverHome())) {
            HomeTakeover.Action.Ignore -> runtime.remoteButtons.onKey(event)
            HomeTakeover.Action.Consume -> true
            HomeTakeover.Action.OpenHome -> { runtime.showHome(); true }
            HomeTakeover.Action.OpenQuickSettings -> { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS); true }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        runtime.playerScreen.onWindow(event.packageName?.toString())
        if (runtime.takesOverHome() && runtime.isOtherHome(event.packageName?.toString(), event.className?.toString())) runtime.showHome()
    }

    override fun onInterrupt() = Unit
    override fun onUnbind(intent: Intent?): Boolean {
        runtime.remoteButtons.refresh()
        runtime.appProfiles.connect(null)
        runtime.playerScreen.connect(null)
        return super.onUnbind(intent)
    }

    private companion object { const val STARTUP_MILLIS = 5 * 60_000L }
}
