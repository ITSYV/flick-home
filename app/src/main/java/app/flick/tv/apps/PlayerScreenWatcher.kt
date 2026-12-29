package app.flick.tv.apps

import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** Season and number of an episode that the app itself only names by title. */
    fun episode(packageName: String, show: String, title: String) = episodes.find(packageName, show, title, SystemClock.elapsedRealtime())

    /**
     * Reading a screen is work for the app that owns it, so nothing is read while someone just watches. A screen only
     * changes after a key, and one look shortly after the last key is enough.
     */
    fun onKey() {
        val read = screen ?: return
        when (front) {
            PLAY -> wake.trySend(Unit)
            EpisodeBook.VRT, EpisodeBook.VTM -> lookLater(front!!, read)
        }
    }

    private fun lookLater(packageName: String, read: () -> AccessibilityNodeInfo?) {
        reading?.cancel()
        reading = scope.launch {
            delay(AFTER_KEY_MILLIS)
            withContext(Dispatchers.Default) { runCatching {
                val root = read()?.takeIf { it.packageName?.toString() == packageName } ?: return@runCatching
                episodes.read(packageName, texts(root), SystemClock.elapsedRealtime())
            } }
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
        if (packageName != PLAY) { if (watch?.isActive == true) wake.trySend(Unit); return }
        if (watch?.isActive == true) return
        while (wake.tryReceive().isSuccess) Unit
        watch = scope.launch {
            // The player shows its controls after a key. In between the time is counted on, so nothing is read then.
            // Only right after it opens it shows them by itself, often after an advertisement: look for that title once.
            var searchUntil = 0L
            var wasOpen = false
            while (true) {
                val searching = playback == null && SystemClock.elapsedRealtime() < searchUntil
                val key = withTimeoutOrNull(if (searching) SEARCH_MILLIS else RECORD_MILLIS) { wake.receive() } != null
                if (searching && !key) {
                    if (!lookAtPlayer(read)) searchUntil = 0L
                    if (playback == null) continue
                }
                if (key) {
                    val before = wasOpen
                    var open = false
                    for (wait in longArrayOf(AFTER_KEY_MILLIS, AGAIN_MILLIS)) { delay(wait); if (lookAtPlayer(read)) open = true }
                    // One empty answer happens while a screen changes; two in a row mean the player was closed.
                    if (!open) { playback = null; if (front != PLAY) break }
                    if (open && !before) searchUntil = SystemClock.elapsedRealtime() + SEARCH_LIMIT_MILLIS
                    wasOpen = open
                }
                val now = SystemClock.elapsedRealtime()
                playback?.takeIf { it.playing }?.let { record(it.report(now)) }
            }
            playback = null
        }
    }

    private suspend fun lookAtPlayer(read: () -> AccessibilityNodeInfo?): Boolean {
        val (open, found) = withContext(Dispatchers.Default) { runCatching { look(read()) }.getOrDefault(false to null) }
        if (found != null) ScreenPlayback.read(PLAY, found, playback, SystemClock.elapsedRealtime())?.let { playback = it }
        return open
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
        const val AFTER_KEY_MILLIS = 1_500L
        const val AGAIN_MILLIS = 2_500L
        const val SEARCH_MILLIS = 4_000L
        const val SEARCH_LIMIT_MILLIS = 4 * 60_000L
        const val RECORD_MILLIS = 2 * 60_000L
    }
}
