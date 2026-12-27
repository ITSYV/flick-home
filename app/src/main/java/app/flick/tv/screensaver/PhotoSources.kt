package app.flick.tv.screensaver

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

data class ScreensaverPhoto(val url: String, val headers: Map<String, String> = emptyMap()) {
    override fun toString() = "ScreensaverPhoto(redacted)"
}

data class ImmichAlbum(val id: String, val name: String, val count: Int)

/** Redirects stay off, so an API key is only ever sent to the address that was entered. */
internal class PhotoSources(private val client: OkHttpClient = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(20, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()) {

    suspend fun albums(credentials: ImmichCredentials): List<ImmichAlbum> {
        val own = albumList(credentials, "")
        val shared = runCatching { albumList(credentials, "?shared=true") }.getOrDefault(emptyList())
        return (own + shared).distinctBy { it.id }.sortedBy { it.name.lowercase() }
    }

    private suspend fun albumList(credentials: ImmichCredentials, query: String): List<ImmichAlbum> {
        val body = send(request(credentials, "/api/albums$query").build())
        return withContext(Dispatchers.Default) { PhotoFormats.albums(body) }
    }

    suspend fun immich(credentials: ImmichCredentials, albumId: String): List<ScreensaverPhoto> {
        require(ScreensaverChoice.validAlbum(albumId)) { "Choose the album again" }
        val ids = linkedSetOf<String>()
        var page: Int? = 1
        // Immich answers newest first, a page at a time. One page would leave the older photos out.
        while (page != null && page <= MAX_PAGES) {
            val filter = JSONObject().put("albumIds", JSONArray(listOf(albumId))).put("type", "IMAGE").put("size", 1000).put("page", page)
            val text = try {
                send(request(credentials, "/api/search/metadata").post(filter.toString().toRequestBody("application/json".toMediaType())).build())
            } catch (problem: IOException) { if (ids.isEmpty()) throw problem else break }
            val next = withContext(Dispatchers.Default) { ids += PhotoFormats.searchIds(text); PhotoFormats.nextPage(text) }
            page = next?.takeIf { it > page!! }
        }
        return ids.map { ScreensaverPhoto("${credentials.url}/api/assets/$it/thumbnail?size=preview", mapOf(KEY_HEADER to credentials.key)) }
    }

    suspend fun bing(): List<ScreensaverPhoto> =
        PhotoFormats.bing(send(Request.Builder().url("https://www.bing.com/HPImageArchive.aspx?format=js&idx=0&n=8&mkt=en-GB").build()))

    /** Fixed subjects keep launches, portraits and news photos out of a family screensaver. */
    suspend fun nasa(): List<ScreensaverPhoto> = listOf("spiral galaxy hubble", "nebula hubble", "earth from space station aurora")
        .flatMap { subject ->
            val query = java.net.URLEncoder.encode(subject, "UTF-8")
            runCatching { PhotoFormats.nasa(send(Request.Builder()
                .url("https://images-api.nasa.gov/search?media_type=image&page_size=40&q=$query").build())) }.getOrDefault(emptyList())
        }.distinct()

    private fun request(credentials: ImmichCredentials, path: String) = Request.Builder().url(credentials.url + path)
        .header(KEY_HEADER, credentials.key).header("Accept", "application/json")

    private suspend fun send(request: Request): String = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { client.dispatcher.executorService.execute { call.cancel() } }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(IOException("The server could not be reached."))
            }
            override fun onResponse(call: Call, response: Response) {
                val result = runCatching { response.use {
                    when {
                        it.code == 401 || it.code == 403 -> throw IOException("The API key was not accepted. It needs album.read, asset.read and asset.view.")
                        it.isRedirect -> throw IOException("The server redirected. Enter its final address, for example with https.")
                        !it.isSuccessful -> throw IOException("The server answered with error ${it.code}.")
                    }
                    val source = it.body?.source() ?: throw IOException("The server sent an empty answer.")
                    if (source.request(MAX_BYTES + 1)) throw IOException("The server sent too much data.")
                    source.readUtf8()
                } }
                if (continuation.isActive) result.fold({ value -> continuation.resume(value) }, { problem -> continuation.resumeWithException(problem) })
            }
        })
    }

    companion object {
        const val KEY_HEADER = "x-api-key"
        private const val MAX_PAGES = 20
        private const val MAX_BYTES = 16L * 1024 * 1024
    }
}

internal object PhotoFormats {
    fun albums(text: String): List<ImmichAlbum> = JSONArray(text).objects().mapNotNull {
        val id = it.optString("id").takeIf(ScreensaverChoice::validAlbum) ?: return@mapNotNull null
        ImmichAlbum(id, it.optString("albumName").ifBlank { "Untitled album" }.take(100), it.optInt("assetCount"))
    }

    fun searchIds(text: String): List<String> = JSONObject(text).getJSONObject("assets").getJSONArray("items").objects()
        .filter { it.optString("type", "IMAGE") == "IMAGE" && !it.optBoolean("isTrashed") }
        .map { it.optString("id") }.filter(ScreensaverChoice::validAlbum).distinct()

    fun nextPage(text: String): Int? = JSONObject(text).getJSONObject("assets").let { if (it.isNull("nextPage")) null else it.optString("nextPage").toIntOrNull() }

    fun bing(text: String): List<ScreensaverPhoto> = JSONObject(text).getJSONArray("images").objects()
        .map { it.optString("url") }.filter { it.startsWith("/th?") }.map { ScreensaverPhoto("https://www.bing.com$it") }

    fun nasa(text: String): List<ScreensaverPhoto> = JSONObject(text).getJSONObject("collection").getJSONArray("items").objects()
        .mapNotNull { item ->
            val links = item.optJSONArray("links")?.objects().orEmpty().filter { it.optString("render") == "image" }
                .map { it.optString("href") }.filter { it.startsWith("https://images-assets.nasa.gov/") }
            // Originals can be hundreds of megabytes, so they are never used.
            listOf("~large.jpg", "~medium.jpg").firstNotNullOfOrNull { size -> links.find { it.endsWith(size) } }
        }.map { ScreensaverPhoto(it.replace(" ", "%20")) }

    private fun JSONArray.objects() = (0 until length()).mapNotNull(::optJSONObject)
}
