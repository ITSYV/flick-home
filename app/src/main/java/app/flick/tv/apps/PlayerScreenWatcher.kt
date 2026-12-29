package app.flick.tv.apps

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Play tells Android nothing about what it plays, but its player shows title, episode and time. They are read
 * by name, only in that app and only while it is in front. In VTM GO and VRT MAX the season and number of episodes
 * are noted from their pages and player. Main-thread owned, except [current] and [episodes].
 */
internal class PlayerScreenWatcher(private val scope: CoroutineScope, private val record: (PlaybackReport) -> Unit) {
    private var screen: (() -> AccessibilityNodeInfo?)? = null
    private var watch: Job? = null
    @Volatile private var playback: ScreenPlayback? = null

    val episodes = EpisodeBook()
    private var reading: Job? = null
    private var front: String? = null
    private var keyAt = 0L

    /** Season and number of an episode that the app itself only names by title. */
    fun episode(packageName: String, show: String, title: String) = episodes.find(packageName, show, title, SystemClock.elapsedRealtime())

    /**
     * Reading a screen is work for the app that owns it, so nothing is read while someone just watches. A screen only
     * changes after a key, and one look shortly after the last key is enough.
     */
    fun onKey() {
        val read = screen ?: return
        when (front) {
            PLAY -> keyAt = SystemClock.elapsedRealtime()
            EpisodeBook.VRT, EpisodeBook.VTM -> lookLater(front!!, read)
        }
    }

    private fun lookLater(packageName: String, read: () -> AccessibilityNodeInfo?) {
        reading?.cancel()
        reading = scope.launch {
            // The second look is for a list that still had to load.
            for (wait in longArrayOf(AFTER_KEY_MILLIS, LOADED_MILLIS)) {
                delay(wait)
                withContext(Dispatchers.Default) { runCatching {
                    val root = read()?.takeIf { it.packageName?.toString() == packageName } ?: return@runCatching
                    episodes.read(packageName, texts(root), SystemClock.elapsedRealtime())
                } }
            }
        }
    }

    private fun texts(root: AccessibilityNodeInfo): List<ScreenText> {
        val screen = Rect().also(root::getBoundsInScreen)
        val result = mutableListOf<ScreenText>()
        val open = ArrayDeque(listOf(root))
        var visited = 0
        while (open.isNotEmpty() && visited++ < 400) {
            val node = open.removeFirst()
            val bounds = Rect().also(node::getBoundsInScreen)
            listOfNotNull(node.text, node.contentDescription).map { it.toString().trim() }.distinct().filter { it.length in 1..600 }.forEach {
                result += ScreenText(it, bounds.left / screen.width().coerceAtLeast(1).toFloat(), bounds.top / screen.height().coerceAtLeast(1).toFloat())
            }
            for (index in 0 until node.childCount) node.getChild(index)?.let(open::add)
        }
        return result
    }

    fun connect(read: (() -> AccessibilityNodeInfo?)?) { screen = read; if (read == null) stop() }

    fun current(): ScreenPlayback? = playback
    fun position(value: ScreenPlayback) = value.positionAt(SystemClock.elapsedRealtime())

    fun onWindow(packageName: String?) {
        val read = screen ?: return
        // Dialogs and the keyboard open windows of their own; the app behind them stays the one in front.
        if (packageName == null || packageName == "android" || packageName.startsWith("com.android.systemui")) return
        front = packageName
        if (packageName == EpisodeBook.VRT || packageName == EpisodeBook.VTM) { lookLater(packageName, read); return }
        reading?.cancel()
        if (packageName != PLAY || watch?.isActive == true) return
        watch = scope.launch {
            var away = 0
            var missed = 0
            var looked = 0L
            var opened = SystemClock.elapsedRealtime()
            var recorded = 0L
            while (away < MAX_AWAY) {
                delay(INTERVAL_MILLIS)
                val now = SystemClock.elapsedRealtime()
                val known = playback
                // Often only until the title is known and right after a key; otherwise now and then.
                val eager = front != PLAY || missed > 0 || now - keyAt < KEY_MILLIS || known == null && now - opened < START_MILLIS
                if (eager || now - looked >= IDLE_MILLIS) {
                    looked = now
                    val (inPlayer, found) = withContext(Dispatchers.Default) { runCatching { look(read()) }.getOrDefault(false to null) }
                    if (!inPlayer) {
                        if (front != PLAY) away++
                        // One empty answer happens while a screen changes.
                        if (playback == null || ++missed >= PLAYER_CLOSED) missed = 0 else continue
                        if (playback != null) { playback = null; opened = now }
                        continue
                    }
                    away = 0; missed = 0
                    if (found != null) ScreenPlayback.read(PLAY, found, playback, now)?.let { playback = it }
                }
                playback?.takeIf { it.playing && now - recorded >= RECORD_MILLIS }?.let { recorded = now; record(it.report(now)) }
            }
            playback = null
        }
    }

    private fun stop() { watch?.cancel(); watch = null; playback = null; reading?.cancel(); reading = null }

    /** First whether the player is open at all; the second value only while its controls are visible. */
    private fun look(root: AccessibilityNodeInfo?): Pair<Boolean, PlayerScreen?> {
        if (root?.packageName?.toString() != PLAY) return false to null
        fun node(id: String) = root.findAccessibilityNodeInfosByViewId("$PLAY:id/$id").firstOrNull { it.isVisibleToUser }
        if (node("theo_player_container") == null) return false to null
        val bar = node("seekbar")?.rangeInfo ?: return true to null
        val title = node("title")?.text?.toString() ?: return true to null
        val button = node("play_pause_button")?.contentDescription?.toString().orEmpty()
        return true to PlayerScreen(title, node("subtitle")?.text?.toString().orEmpty(), node("position_view")?.text?.toString().orEmpty(),
            bar.current - bar.min, bar.max - bar.min, playing = !button.equals("Afspelen", ignoreCase = true) && !button.equals("Play", ignoreCase = true))
    }

    private companion object {
        const val PLAY = "be.goplay.app"
        const val INTERVAL_MILLIS = 2_000L
        const val AFTER_KEY_MILLIS = 1_200L
        const val LOADED_MILLIS = 5_000L
        const val KEY_MILLIS = 7_000L
        const val START_MILLIS = 5 * 60_000L
        const val IDLE_MILLIS = 15_000L
        const val RECORD_MILLIS = 30_000L
        const val MAX_AWAY = 3
        const val PLAYER_CLOSED = 2
    }
}
