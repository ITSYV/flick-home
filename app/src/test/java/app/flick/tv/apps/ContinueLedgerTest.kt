package app.flick.tv.apps

import app.flick.tv.profiles.Profile
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ContinueLedgerTest {
    private val app = "com.nuvio.tv"
    private val kids = Profile("kids", "Kids", child = true, allowedApps = listOf(app), continueApps = mapOf(app to ContinueMode.Own))
    private val adult = Profile("adult", "Adult")
    private val people = setOf("kids", "adult")
    private fun show(title: String, position: Long, pkg: String = app, engaged: Long = position) =
        ContinueItem(title.hashCode().toLong(), pkg, title, null, "intent:#Intent;end", .5f, position, 3_600_000, engaged)
    private fun ContinueLedger.titles(profile: Profile, items: List<ContinueItem>) = itemsFor(profile, items, emptySet()).map { it.title }

    @Test fun titlesPresentBeforeTheFirstReadBelongToNobody() {
        val items = listOf(show("Horror", 10))
        assertEquals(emptyList<String>(), ContinueLedger().observe(items, "kids", people).titles(kids, items))
    }

    @Test fun whatAnAdultWatchesNeverReachesTheChildRow() {
        val cartoon = show("Bluey", 10); val horror = show("Horror", 20)
        var ledger = ContinueLedger().observe(emptyList(), "kids", people)
        ledger = ledger.observe(listOf(cartoon), "adult", people) // the child watched, then an adult unlocked
        val replaced = listOf(horror) // the adult switched account inside the app, which replaces its list
        ledger = ledger.observe(replaced, "kids", people)
        assertEquals(listOf("Bluey"), ledger.titles(kids, replaced))
        assertEquals(listOf("Horror"), ledger.titles(adult, replaced))
        assertTrue(ledger.itemsFor(kids, replaced, emptySet()).single().id < 0)
    }

    @Test fun rewatchingInAnotherProfileBelongsToThatProfileToo() {
        val before = show("Bluey", 10); val after = show("Bluey", 90)
        var ledger = ContinueLedger().observe(listOf(before), "kids", people)
        ledger = ledger.observe(listOf(after), "kids", people)
        assertEquals(listOf("Bluey"), ledger.titles(kids, listOf(after)))
        assertEquals(90L, ledger.itemsFor(kids, listOf(after), emptySet()).single().positionMillis)
    }

    @Test fun finishedTitlesDisappearWhileTheSameAccountIsStillOpen() {
        val a = show("Bluey", 10); val b = show("Pingu", 20)
        var ledger = ContinueLedger().observe(emptyList(), "kids", people).observe(listOf(a, b), "kids", people)
        ledger = ledger.observe(listOf(b), "kids", people)
        assertEquals(listOf("Pingu"), ledger.titles(kids, listOf(b)))
    }

    @Test fun restartWhileWatchingKeepsTheRightOwner() {
        val saved = ContinueLedger().observe(emptyList(), "kids", people).write().toString()
        val items = listOf(show("Bluey", 10))
        val ledger = ContinueLedger.read(JSONObject(saved)).observe(items, "adult", people)
        assertEquals(listOf("Bluey"), ledger.titles(kids, items))
        assertEquals(ledger, ContinueLedger.read(JSONObject(ledger.write().toString())))
    }

    @Test fun restrictedProfilesStartEmptyAndCannotShowForbiddenApps() {
        assertEquals(ContinueMode.Off, ContinuePolicy.mode(Profile("guest", "Guest", child = true, guest = true, allowedApps = listOf(app)), app))
        assertEquals(ContinueMode.Off, ContinuePolicy.mode(kids.copy(allowedApps = emptyList()), app))
        assertEquals(ContinueMode.All, ContinuePolicy.mode(adult, app))
    }

    @Test fun remainingTimeRoundsUpAndIgnoresUnknownLength() {
        assertEquals("S2 E4 · 31 min left", show("x", 1_799_000).copy(season = "2", episode = "4").detail)
        assertEquals("", show("x", 5).copy(durationMillis = 0).detail)
    }
}
