package app.flick.tv.apps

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
 * by name, only in that app and only while it is in front. Main-thread owned, except [current].
 */
internal class PlayerScreenWatcher(private val scope: CoroutineScope, private val record: (PlaybackReport) -> Unit) {
    private var screen: (() -> AccessibilityNodeInfo?)? = null
    private var watch: Job? = null
    @Volatile private var playback: ScreenPlayback? = null

    fun connect(read: (() -> AccessibilityNodeInfo?)?) { screen = read; if (read == null) stop() }

    fun current(): ScreenPlayback? = playback
    fun position(value: ScreenPlayback) = value.positionAt(SystemClock.elapsedRealtime())

    fun onWindow(packageName: String?) {
        val read = screen ?: return
        if (packageName != PLAY || watch?.isActive == true) return
        watch = scope.launch {
            var away = 0
            var recorded = 0L
            while (away < MAX_AWAY) {
                delay(INTERVAL_MILLIS)
                val now = SystemClock.elapsedRealtime()
                val (inPlayer, found) = withContext(Dispatchers.Default) { runCatching { look(read()) }.getOrDefault(false to null) }
                if (!inPlayer) { away++; if (away >= PLAYER_CLOSED) playback = null; continue }
                away = 0
                if (found != null) ScreenPlayback.read(PLAY, found, playback, now)?.let { playback = it }
                val known = playback ?: continue
                if (known.playing && now - recorded >= RECORD_MILLIS) { recorded = now; record(known.report(now)) }
            }
            playback = null
        }
    }

    private fun stop() { watch?.cancel(); watch = null; playback = null }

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
        const val RECORD_MILLIS = 10_000L
        const val PLAYER_CLOSED = 3
        const val MAX_AWAY = 30
    }
}
