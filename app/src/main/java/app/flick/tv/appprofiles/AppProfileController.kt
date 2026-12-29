package app.flick.tv.appprofiles

import android.content.Context
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.util.Log
import android.widget.Toast
import app.flick.tv.profiles.Profile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Presses the right profile in apps that ask who is watching. The screen is read only for a short time after
 * such an app was opened from here, and only while that app is in front. Main-thread owned.
 */
class AppProfileController(context: Context, private val scope: CoroutineScope, private val profile: () -> Profile?,
    private val appName: (String) -> String, private val showHome: () -> Unit) {
    private val app = context.applicationContext
    private val preferences = app.getSharedPreferences("flick_app_profiles", Context.MODE_PRIVATE)
    private val mutable = MutableStateFlow(readNames())
    /** Profile names last seen in each app, to choose from in the settings. */
    val names = mutable.asStateFlow()
    private var screen: (() -> AccessibilityNodeInfo?)? = null
    private var watch: Job? = null

    internal fun connect(read: (() -> AccessibilityNodeInfo?)?) { screen = read; if (read == null) watch?.cancel() }

    /** [start] receives true when the app has to start afresh, because someone else used it last. */
    fun launch(packageName: String, start: (Boolean) -> Unit) {
        watch?.cancel()
        val who = profile()
        if (who == null || !AppProfileChooser.supports(packageName)) { start(false); return }
        val key = "last:$packageName"
        // Until its names are known the app has to ask, also when the same person opened it before.
        val fresh = preferences.getString(key, null) != who.id || mutable.value[packageName].isNullOrEmpty()
        start(fresh)
        val wanted = who.appProfiles[packageName]
        if (wanted == null) remember(key, who.id) else remember(key, who.id.takeUnless { fresh })
        val read = screen
        Log.i(TAG, "open $packageName fresh=$fresh coupled=${wanted != null} reader=${read != null}")
        // Same person, nothing to press and names known: the app is left to start in peace.
        if (read == null || !fresh && wanted == null) return
        watch = scope.launch {
            var pressed = 0
            var switches = 0
            var inFront = false
            var seen = false
            var reads = 0
            var mostParts = 0
            var settled = 0
            delay(START_MILLIS)
            repeat(ATTEMPTS) {
                delay(INTERVAL_MILLIS)
                if (profile()?.id != who.id) return@launch
                val parts = withContext(Dispatchers.Default) { runCatching { read()?.takeIf { it.packageName?.toString() == packageName }?.let(::parts) }.getOrNull() }
                inFront = parts != null
                if (parts != null) { reads++; mostParts = maxOf(mostParts, parts.size) }
                val chooser = parts?.let { AppProfileChooser.find(packageName, it) }
                if (chooser == null) {
                    if (pressed > 0 && inFront) { remember(key, who.id); Log.i(TAG, "pressed after $reads reads"); return@launch }
                    // The same person and an app that is simply open: it will not ask anymore.
                    if (!fresh && parts != null && parts.size >= OPEN_PARTS && ++settled >= SETTLED_READS) return@launch
                    // Someone else used the app last and it did not ask: open its own page to switch.
                    val switch = parts?.takeIf { fresh && switches < MAX_SWITCHES }?.let { AppProfileChooser.switchButton(packageName, it) }
                    if (switch != null) {
                        switches++
                        withContext(Dispatchers.Default) { runCatching { switch.press?.invoke() } }
                        delay(AFTER_PRESS_MILLIS)
                    }
                    return@repeat
                }
                if (!seen) Log.i(TAG, "chooser after $reads reads, ${chooser.names.size} names, coupled=${wanted != null && chooser.has(wanted)}")
                seen = true
                learn(packageName, chooser.names)
                if (wanted == null) { if (chooser.names.isNotEmpty()) return@launch else return@repeat }
                if (chooser.has(wanted) && pressed < MAX_PRESSES) {
                    withContext(Dispatchers.Default) { runCatching { chooser.press(wanted) } }
                    pressed++
                    delay(AFTER_PRESS_MILLIS)
                }
            }
            Log.i(TAG, "stopped: seen=$seen reads=$reads parts=$mostParts switches=$switches pressed=$pressed inFront=$inFront")
            if (wanted == null || !inFront) return@launch
            if (seen) say("${appName(packageName)}: choose “$wanted” yourself")
            else if (fresh && who.child) {
                // The app kept someone else's profile open. A child is not left there.
                showHome()
                say("${appName(packageName)} still has another profile open. Ask an adult to stop the app first.")
            }
        }
    }

    private fun say(text: String) { Toast.makeText(app, text, Toast.LENGTH_LONG).show() }
    private fun remember(key: String, value: String?) { preferences.edit().putString(key, value).apply() }

    private fun learn(packageName: String, found: List<String>) {
        if (found.isEmpty() || mutable.value[packageName] == found) return
        mutable.value = mutable.value + (packageName to found.take(20))
        preferences.edit().putString("names", JSONObject(mutable.value.mapValues { JSONArray(it.value) }).toString()).apply()
    }

    private fun readNames(): Map<String, List<String>> = runCatching {
        val json = JSONObject(preferences.getString("names", null) ?: "{}")
        json.keys().asSequence().filter(AppProfileChooser::supports).associateWith { key ->
            val array = json.getJSONArray(key)
            (0 until array.length()).map(array::getString).filter(AppProfileChooser::validName)
        }
    }.getOrDefault(emptyMap())

    private fun parts(root: AccessibilityNodeInfo): List<ScreenPart> {
        val result = mutableListOf<ScreenPart>()
        val screen = Rect().also(root::getBoundsInScreen)
        val width = screen.width().coerceAtLeast(1).toFloat()
        val height = screen.height().coerceAtLeast(1).toFloat()
        val open = ArrayDeque(listOf(root))
        var visited = 0
        while (open.isNotEmpty() && visited++ < MAX_NODES) {
            val node = open.removeFirst()
            val own = label(node)
            val bounds = Rect().also(node::getBoundsInScreen)
            val place = Place(bounds.left / width, bounds.top / height, bounds.right / width, bounds.bottom / height)
            if (node.isClickable) result += ScreenPart(own.ifEmpty { children(node).map(::label).firstOrNull(String::isNotEmpty).orEmpty() }, place) {
                node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } else if (own.isNotEmpty()) result += ScreenPart(own, place)
            if (!node.isClickable) open += children(node)
        }
        return result
    }

    private fun children(node: AccessibilityNodeInfo) = (0 until node.childCount).mapNotNull(node::getChild)
    private fun label(node: AccessibilityNodeInfo) =
        (node.text?.toString()?.trim()?.ifEmpty { null } ?: node.contentDescription?.toString()?.trim()).orEmpty()

    private companion object {
        // Counts only: names of people never reach the log.
        const val TAG = "FlickAppProfiles"
        const val START_MILLIS = 1_000L
        const val INTERVAL_MILLIS = 700L
        const val OPEN_PARTS = 8
        const val SETTLED_READS = 4
        const val AFTER_PRESS_MILLIS = 900L
        const val ATTEMPTS = 40
        const val MAX_PRESSES = 4
        const val MAX_SWITCHES = 3
        const val MAX_NODES = 400
    }
}
