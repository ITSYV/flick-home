package app.flick.tv.remote

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class RemoteButtonState(val enabled: Boolean = false, val learning: Boolean = false, val learned: String? = null)

/** Main-thread owned. A mapped press is consumed completely, so the maker's own app never opens as well. */
class RemoteButtonController(context: Context, private val mapping: () -> Map<String, String>,
    private val canLearn: () -> Boolean, private val open: (String) -> Unit) {
    private val app = context.applicationContext
    private val mutable = MutableStateFlow(RemoteButtonState())
    val state = mutable.asStateFlow()
    private val held = mutableSetOf<String>()

    fun refresh() {
        val component = ComponentName(app, RemoteButtonService::class.java)
        val services = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
        val enabled = services.split(':').any { ComponentName.unflattenFromString(it) == component }
        mutable.value = mutable.value.copy(enabled = enabled)
    }

    fun learn(active: Boolean) { mutable.value = mutable.value.copy(learning = active, learned = null) }

    fun onKey(event: KeyEvent): Boolean {
        val id = RemoteButtons.id(event.keyCode, event.scanCode) ?: return false
        if (event.action == KeyEvent.ACTION_UP) return held.remove(id)
        if (event.action != KeyEvent.ACTION_DOWN) return false
        if (event.repeatCount > 0) return id in held
        if (mutable.value.learning) {
            if (canLearn()) {
                held += id
                mutable.value = mutable.value.copy(learning = false, learned = id)
                return true
            }
            learn(false)
        }
        val target = mapping()[id] ?: return false
        held += id
        open(target)
        return true
    }
}
