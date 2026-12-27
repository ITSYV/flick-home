package app.flick.tv.apps

import app.flick.tv.profiles.Profile
import org.junit.Assert.*
import org.junit.Test

class WatchedLogTest {
    private val app = "be.vrt.vrtnu"
    private val adult = Profile("adult", "Adult")
    private val kids = Profile("kids", "Kids", child = true, allowedApps = listOf(app), continueApps = mapOf(app to ContinueMode.All))
    private val hour = 3_600_000L
    private fun play(title: String, minutes: Long, episode: String? = "1", pkg: String = app, art: String? = null) =
        PlaybackReport(pkg, title, "1", episode, minutes * 60_000, hour, art)
    private fun WatchedLog.titles(who: Profile, publishers: Set<String> = emptySet()) = itemsFor(who, publishers).map { it.title }

    @Test fun eachProfileOnlySeesItsOwnTitles() {
        val log = WatchedLog().record("adult", play("Thriller", 20), 1).record("kids", play("Cartoon", 20), 2)
        assertEquals(listOf("Thriller"), log.titles(adult))
        assertEquals(listOf("Cartoon"), log.titles(kids))
        assertEquals(emptyList<String>(), log.titles(kids.copy(continueApps = null)))
        assertEquals(emptyList<String>(), log.titles(kids.copy(allowedApps = emptyList())))
    }

    @Test fun progressMovesAndTheNextEpisodeReplacesTheLast() {
        var log = WatchedLog().record("adult", play("Show", 10, art = "https://p/1.jpg"), 1).record("adult", play("Show", 30), 2)
        assertEquals(.5f, log.itemsFor(adult, emptySet()).single().progress, .001f)
        assertEquals("https://p/1.jpg", log.itemsFor(adult, emptySet()).single().artwork)
        log = log.record("adult", play("Show", 5, episode = "2"), 3)
        assertEquals("2", log.itemsFor(adult, emptySet()).single().episode)
    }

    @Test fun finishedTitlesLeaveAndTheCreditsDoNotBringThemBack() {
        val log = WatchedLog().record("adult", play("Show", 30), 1).record("adult", play("Show", 59), 2)
        assertEquals(emptyList<String>(), log.titles(adult))
        assertEquals(emptyList<String>(), log.record("adult", play("Show", 0), 3).titles(adult))
    }

    @Test fun clipsLiveTelevisionAndUntitledItemsAreSkipped() {
        val log = WatchedLog().record("adult", play("Trailer", 1).copy(duration = 120_000), 1)
            .record("adult", play("Live", 5).copy(duration = 0), 1).record("adult", play(" ", 20), 1)
        assertEquals(WatchedLog(), log)
    }

    @Test fun appsWithTheirOwnListAreNotDoubled() {
        val log = WatchedLog().record("adult", play("Show", 20), 1)
        assertEquals(emptyList<String>(), log.titles(adult, setOf(app)))
        assertEquals(emptyList<String>(), log.remove("adult", log.itemsFor(adult, emptySet()).single()).titles(adult))
    }

    @Test fun savedLogIsReadBackUnchanged() {
        val log = WatchedLog().record("adult", play("Show", 20), 1).record("adult", play("Film", 20, episode = null), 2)
        assertEquals(log, WatchedLog.read(org.json.JSONObject(log.write().toString())))
        assertEquals(WatchedLog(), log.keepProfiles(setOf("kids")))
    }
}
