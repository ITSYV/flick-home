package app.flick.tv.screensaver

import app.flick.tv.profiles.Profile
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Test

class PhotoSourcesTest {
    private val album = "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0"
    private val asset = "11111111-2222-3333-4444-555555555555"
    private fun server(vararg replies: MockResponse, block: suspend (MockWebServer, ImmichCredentials) -> Unit) = MockWebServer().use { server ->
        replies.forEach(server::enqueue); server.start()
        runBlocking { block(server, ImmichCredentials(server.url("/").toString().trimEnd('/'), "k".repeat(32))) }
    }

    @Test fun readsOnlyTheChosenAlbumAndSendsTheKeyWithEachPhoto() = server(MockResponse().setBody(
        """{"assets":{"items":[{"id":"$asset","type":"IMAGE"},{"id":"${asset.replace('1', '9')}","type":"VIDEO"}],"nextPage":null}}""")) { server, login ->
        val photo = PhotoSources().immich(login, album).single()
        assertTrue(photo.url.endsWith("/api/assets/$asset/thumbnail?size=preview"))
        assertEquals("k".repeat(32), photo.headers["x-api-key"])
        val request = server.takeRequest()
        assertEquals("/api/search/metadata", request.path)
        assertTrue(request.body.readUtf8().contains("\"albumIds\":[\"$album\"]"))
    }
    @Test fun olderPhotosOnLaterPagesAreIncluded() {
        fun page(id: Char, next: String) = MockResponse().setBody("""{"assets":{"items":[{"id":"${asset.replace('1', id)}","type":"IMAGE"}],"nextPage":$next}}""")
        server(page('1', "\"2\""), page('6', "null")) { server, login ->
            assertEquals(2, PhotoSources().immich(login, album).size)
            server.takeRequest(); assertTrue(server.takeRequest().body.readUtf8().contains("\"page\":2"))
        }
        server(page('1', "\"2\""), MockResponse().setResponseCode(500)) { _, login -> assertEquals(1, PhotoSources().immich(login, album).size) }
    }
    @Test fun everyPhotoHasItsTurnBeforeOneReturns() {
        val photos = (1..50).map { ScreensaverPhoto("p$it") }
        val deck = PhotoDeck(kotlin.random.Random(7))
        val first = deck.order("a", photos)
        assertNotEquals(photos, first); assertEquals(photos.toSet(), first.toSet())
        first.take(20).forEach(deck::shown)
        val rest = deck.order("a", photos)
        assertEquals(first.drop(20).toSet(), rest.toSet())
        rest.forEach(deck::shown)
        val again = deck.order("a", photos)
        assertEquals(50, again.size); assertNotEquals(rest.last(), again.first())
        assertEquals(50, deck.order("b", photos).size)
    }
    @Test fun listsOwnAndSharedAlbumsOnce() = server(
        MockResponse().setBody("""[{"id":"$album","albumName":"Zomer","assetCount":12}]"""),
        MockResponse().setBody("""[{"id":"$album","albumName":"Zomer","assetCount":12},{"id":"$asset","albumName":"Kust","assetCount":3}]""")) { _, login ->
        assertEquals(listOf("Kust", "Zomer"), PhotoSources().albums(login).map { it.name })
    }
    @Test fun aRedirectNeverReceivesTheKey() = server(MockResponse().setResponseCode(302).setHeader("Location", "/elsewhere")) { server, login ->
        assertTrue(runCatching { PhotoSources().immich(login, album) }.exceptionOrNull()!!.message!!.contains("redirected"))
        assertEquals(1, server.requestCount)
    }
    @Test fun publicSourcesPickTvSizedImages() {
        assertEquals("https://www.bing.com/th?id=OHR.X_1920x1080.jpg", PhotoFormats.bing("""{"images":[{"url":"/th?id=OHR.X_1920x1080.jpg"},{"url":"https://other"}]}""").single().url)
        val base = "https://images-assets.nasa.gov/image/A B/A B"
        assertEquals("https://images-assets.nasa.gov/image/A%20B/A%20B~large.jpg", PhotoFormats.nasa(
            """{"collection":{"items":[{"links":[{"href":"$base~orig.jpg","render":"image"},{"href":"$base~medium.jpg","render":"image"},{"href":"$base~large.jpg","render":"image"}]},{"links":[{"href":"$base~orig.jpg","render":"image"}]}]}}""").single().url)
    }
    @Test fun aLockedTvNeverShowsTheAlbum() {
        val choice = ScreensaverChoice(ScreensaverSource.Immich, album, "Gezin")
        assertEquals(ScreensaverSource.Scenery, ScreensaverPolicy.choice(null).source)
        assertEquals(ScreensaverSource.Scenery, ScreensaverPolicy.choice(Profile("guest", "Guest", child = true, guest = true)).source)
        assertEquals(choice, ScreensaverPolicy.choice(Profile("kids", "Kids", screensaver = choice)))
    }
    @Test fun addressesAreCleaned() {
        assertEquals("http://192.168.1.10:2283", ImmichStore.parse("192.168.1.10:2283/api/", "k".repeat(32)).url)
        assertTrue(runCatching { ImmichStore.parse("http://x", "short") }.isFailure)
    }
}
