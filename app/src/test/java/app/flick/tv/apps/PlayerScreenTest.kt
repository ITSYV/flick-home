package app.flick.tv.apps

import org.junit.Assert.*
import org.junit.Test

class PlayerScreenTest {
    private val app = "be.goplay.app"
    private val minute = 60_000L
    private fun screen(clock: String, value: Float, max: Float, playing: Boolean = true, subtitle: String = "S24-A39") =
        PlayerScreen("DE SHOW", subtitle, clock, value, max, playing)

    @Test fun aBarInMillisecondsOrSecondsGivesTheLength() {
        val left = requireNotNull(ScreenPlayback.read(app, screen("08:24", 2_496_000f, 3_000_000f), null, 0))
        assertEquals(50 * minute, left.duration); assertEquals(2_496_000L, left.position)
        val elapsed = requireNotNull(ScreenPlayback.read(app, screen("41:36", 2496f, 3000f), null, 0))
        assertEquals(50 * minute, elapsed.duration); assertEquals(2_496_000L, elapsed.position)
    }

    @Test fun aShareIsCombinedWithTheTimeLeft() {
        val first = requireNotNull(ScreenPlayback.read(app, screen("40:00", 200f, 1000f), null, 0))
        assertEquals(50.0 * minute, first.duration.toDouble(), 1000.0)
        // Later the share says less, so the better length is kept.
        val later = requireNotNull(ScreenPlayback.read(app, screen("05:00", 880f, 1000f), first, 0))
        assertEquals(first.duration, later.duration); assertEquals(first.duration - 5 * minute, later.position)
        assertNull(ScreenPlayback.read(app, screen("00:30", 990f, 1000f), null, 0))
    }

    @Test fun timeRunsOnOnlyWhilePlaying() {
        val playing = requireNotNull(ScreenPlayback.read(app, screen("40:00", 200f, 1000f), null, 1000))
        assertEquals(playing.position + minute, playing.positionAt(1000 + minute))
        assertEquals(playing.duration, playing.positionAt(10 * 60 * minute))
        val paused = requireNotNull(ScreenPlayback.read(app, screen("40:00", 200f, 1000f, playing = false), null, 1000))
        assertEquals(paused.position, paused.positionAt(1000 + minute))
    }

    @Test fun seasonAndEpisodeComeFromTheSubtitle() {
        val report = requireNotNull(ScreenPlayback.read(app, screen("40:00", 200f, 1000f, subtitle = "S02-A05"), null, 0)).report(0)
        assertEquals("2", report.season); assertEquals("5", report.episode)
        assertNull(requireNotNull(ScreenPlayback.read(app, screen("40:00", 200f, 1000f, subtitle = "Film"), null, 0)).season)
    }

    @Test fun nonsenseIsIgnored() {
        assertNull(ScreenPlayback.read(app, screen("LIVE", 1f, 1f), null, 0))
        assertNull(ScreenPlayback.read(app, screen("08:24", 1f, 0f), null, 0))
        assertNull(ScreenPlayback.clock("1:75")); assertEquals(3_723_000L, ScreenPlayback.clock("1:02:03"))
    }
}
