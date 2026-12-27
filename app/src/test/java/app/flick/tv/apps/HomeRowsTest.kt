package app.flick.tv.apps

import app.flick.tv.profiles.BuiltInAvatars
import app.flick.tv.profiles.Profile
import app.flick.tv.settings.LauncherSettings
import app.flick.tv.settings.SettingsCodec
import org.junit.Assert.*
import org.junit.Test

class HomeRowsTest {
    private val row = HomeRow(HomeRowKind.Addon, "Popular · Family · films", "com.nuvio.tv", address = HomeRows.CINEMETA,
        type = "movie", catalogue = "top", genre = "Sci-Fi & Fun")

    @Test fun addonLinksBecomeABaseAddress() {
        assertEquals("https://example.com/abc", HomeRows.address(" stremio://example.com/abc/manifest.json "))
        assertEquals("http://192.168.1.4:7000", HomeRows.address("http://192.168.1.4:7000/manifest.json"))
        listOf("", "https://example.com", "https://user:pw@example.com/manifest.json", "https://example.com/manifest.json?x=1",
            "file:///manifest.json").forEach { assertNull(it, HomeRows.address(it)) }
    }

    @Test fun genreIsEncodedInTheCatalogueAddress() {
        assertEquals("https://v3-cinemeta.strem.io/catalog/movie/top/genre=Sci-Fi%20%26%20Fun.json", HomeRows.catalogueUrl(row))
        assertEquals("https://v3-cinemeta.strem.io/catalog/movie/top.json", HomeRows.catalogueUrl(row.copy(genre = "")))
    }

    @Test fun onlyBrowsableFilmAndSeriesCataloguesAreOffered() {
        val found = HomeRows.catalogues("https://a.example", """{"catalogs":[
            {"type":"movie","id":"top","name":"Popular","extra":[{"name":"genre","options":["Family"]},{"name":"search"}]},
            {"type":"series","id":"year","name":"New","extra":[{"name":"genre","isRequired":true,"options":["2026"]}]},
            {"type":"movie","id":"find","name":"Search","extra":[{"name":"search","isRequired":true}]},
            {"type":"channel","id":"yt","name":"Channels"}]}""")
        assertEquals(listOf("top", "year"), found.map { it.id })
        assertEquals(listOf(false, true), found.map { it.genreRequired })
        assertEquals(listOf("Family"), found.first().genres)
    }

    @Test fun titlesOpenInTheChosenApp() {
        val items = HomeRows.items(row, """{"metas":[{"id":"tt1","type":"movie","name":"One","poster":"https://p/1.jpg"},
            {"id":"tt1","type":"movie","name":"One again"},{"id":"x/2","name":"Two","poster":"file:///secret"},{"id":"tt3"}]}""")
        assertEquals(listOf("nuvio://detail/movie/tt1", "nuvio://detail/movie/x%2F2"), items.map { it.intentUri })
        assertNull(items[1].artwork)
        assertEquals("nuvio://detail/series/tt5", HomeRows.titleLink("com.nuvio.gast", "series", "tt5"))
        assertEquals("stremio:///detail/series/tt5%3A1", HomeRows.titleLink("com.stremio.one", "series", "tt5:1"))
    }

    @Test fun rowsAndAvatarSurviveSavingAndBadRowsAreDropped() {
        val channel = HomeRow(HomeRowKind.Channel, "New", "org.example.app", channel = 7)
        val avatar = BuiltInAvatars.items.first().uri
        val saved = LauncherSettings(profiles = listOf(Profile("home", "Home", rows = listOf(row, channel), avatar = avatar)), activeProfileId = "home")
        val profile = SettingsCodec.read(SettingsCodec.write(saved)).profiles.single()
        assertEquals(listOf(row, channel), profile.rows)
        assertEquals(avatar, profile.avatar)
        val bad = listOf(row.copy(app = "com.other"), channel.copy(channel = 0), row.copy(address = "javascript:x"))
        assertTrue(HomeRows.read(HomeRows.write(bad)).isEmpty())
    }

    @Test fun channelsAreGroupedPerAllowedApp() {
        val channels = listOf(AppChannel(1, "b.app", "Zoo"), AppChannel(2, "a.app", "One"), AppChannel(3, "b.app", "art"), AppChannel(4, "c.app", "Hidden"))
        assertEquals(listOf("b.app" to listOf(3L, 1L), "a.app" to listOf(2L)),
            HomeRows.byApp(channels, mapOf("a.app" to "Zed", "b.app" to "Alpha")).map { (app, offered) -> app to offered.map { it.id } })
    }

    @Test fun anAddressIsNeverPrinted() { assertFalse(row.toString().contains("cinemeta")) }
}
