package app.flick.tv.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class AppNamesTest {
    private fun app(id: String, name: String) = AppEntry(id, name, null)

    @Test fun editionsWithTheSameNameAreToldApart() {
        val apps = listOf(app("com.nuvio.tv", "Nuvio"), app("com.nuvio.app", "Nuvio"), app("org.other", "Other"))
        val sources = mapOf("com.nuvio.tv" to "1.2.0-beta.10", "com.nuvio.app" to "Google Play", "org.other" to "3")
        assertEquals(listOf("Nuvio (1.2.0-beta.10)", "Nuvio (Google Play)", "Other"), AppNames.distinct(apps, sources::get).map { it.name })
    }

    @Test fun thePackageNameDecidesWhenTheSourceDoesNot() {
        val apps = listOf(app("a.one", "App"), app("a.two", "app"), app("a.three", "App"))
        val sources = mapOf("a.one" to "Google Play", "a.two" to "Google Play")
        assertEquals(listOf("App (a.one)", "app (a.two)", "App (a.three)"), AppNames.distinct(apps, sources::get).map { it.name })
    }
}
