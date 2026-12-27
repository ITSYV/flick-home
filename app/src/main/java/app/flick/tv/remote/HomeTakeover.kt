package app.flick.tv.remote

import android.view.KeyEvent

/** Decides about the Home button and the built-in home screen. Pure, so the rules can be tested. */
internal class HomeTakeover(private val longPressMillis: Long = 500) {
    enum class Action { Ignore, Consume, OpenHome, OpenQuickSettings }
    private var held = false

    fun onKey(keyCode: Int, action: Int, heldMillis: Long, active: Boolean): Action {
        if (keyCode != KeyEvent.KEYCODE_HOME) return Action.Ignore
        if (action == KeyEvent.ACTION_DOWN) {
            if (active) held = true
            return if (held) Action.Consume else Action.Ignore
        }
        if (action != KeyEvent.ACTION_UP || !held) return Action.Ignore
        held = false
        return if (heldMillis >= longPressMillis) Action.OpenQuickSettings else Action.OpenHome
    }

    companion object {
        /** Only the built-in home screen itself. Its search and settings pages stay reachable. */
        fun isOtherHome(eventPackage: String?, eventClass: String?, homePackage: String?, homeClass: String?, ownPackage: String) =
            homePackage != null && homePackage != ownPackage && eventPackage == homePackage && eventClass == homeClass
    }
}
