package app.flick.tv.apps

import kotlin.math.abs

/** What a player's own controls show. [value] and [max] describe the seek bar in whatever unit the app uses. */
internal data class PlayerScreen(val title: String, val subtitle: String, val clock: String, val value: Float, val max: Float, val playing: Boolean)

/** Where playback was when the controls were last visible, and where it must be by now. */
internal data class ScreenPlayback(val packageName: String, val title: String, val subtitle: String, val position: Long, val duration: Long,
    val playing: Boolean, val seenAt: Long, private val certainty: Float) {
    private val numbers = episode.find(subtitle)
    val season: String? get() = numbers?.groupValues?.get(1)?.trimStart('0')?.ifEmpty { null }
    val number: String? get() = numbers?.groupValues?.get(2)?.trimStart('0')?.ifEmpty { null }

    fun positionAt(now: Long) = if (playing) (position + (now - seenAt).coerceAtLeast(0)).coerceAtMost(duration) else position
    fun report(now: Long) = PlaybackReport(packageName, title, season, number, positionAt(now), duration)

    companion object {
        private val episode = Regex("(?i)^\\s*S(\\d{1,3})\\s*-\\s*A(\\d{1,4})\\s*$")
        private const val HOUR = 3_600_000L

        fun read(packageName: String, screen: PlayerScreen, before: ScreenPlayback?, now: Long): ScreenPlayback? {
            if (screen.title.isBlank() || !(screen.max > 0f) || screen.value !in 0f..screen.max) return null
            val shown = clock(screen.clock) ?: return null
            val share = screen.value / screen.max
            var certainty = 1f
            var duration = 0L; var position = 0L
            // A bar that counts milliseconds or seconds gives the length itself; the clock tells which one it is.
            for (unit in longArrayOf(1, 1000)) {
                val end = (screen.max.toDouble() * unit).toLong(); val at = (screen.value.toDouble() * unit).toLong()
                if (end in 4 * 60_000L..8 * HOUR && (abs(end - at - shown) < 3000 || abs(at - shown) < 3000)) { duration = end; position = at; break }
            }
            if (duration == 0L) {
                // Otherwise the bar only has a share, and the clock counts down. Near the end that is a poor guess.
                if (share > .97f) return null
                duration = (shown / (1.0 - share)).toLong()
                certainty = 1f - share
                val same = before?.takeIf { it.packageName == packageName && it.title == screen.title && it.subtitle == screen.subtitle }
                if (same != null && same.certainty > certainty && same.duration > shown) { duration = same.duration; certainty = same.certainty }
                position = duration - shown
            }
            if (duration !in 4 * 60_000L..8 * HOUR) return null
            return ScreenPlayback(packageName, screen.title.trim().take(200), screen.subtitle.trim().take(100), position, duration, screen.playing, now, certainty)
        }

        fun clock(text: String): Long? {
            val parts = text.trim().removePrefix("-").split(':').map { it.toLongOrNull() ?: return null }
            if (parts.size !in 2..3 || parts.any { it < 0 } || parts.drop(1).any { it > 59 }) return null
            return parts.fold(0L) { total, part -> total * 60 + part } * 1000
        }
    }
}
