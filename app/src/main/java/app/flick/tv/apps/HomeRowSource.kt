package app.flick.tv.apps

import android.content.Context
import android.net.Uri
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

/** Reads the extra home rows: channels from the TV's own listing, catalogues from addons. */
internal class HomeRowSource(context: Context, private val client: OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()) {
    private val resolver = context.applicationContext.contentResolver
    private val cache = ConcurrentHashMap<String, Pair<Long, List<HomeRowItem>>>()

    /** What an app offers for the home screen. Apps without channels simply do not appear. */
    suspend fun channels(): List<AppChannel> = withContext(Dispatchers.IO) {
        resolver.query(Uri.parse("content://android.media.tv/channel"), arrayOf("_id", "package_name", "display_name", "type"), null, null, null)
            ?.use { cursor -> buildList {
                while (cursor.moveToNext() && size < 200) {
                    if (cursor.getString(3) != "TYPE_PREVIEW") continue
                    add(AppChannel(cursor.getLong(0), cursor.getString(1) ?: continue, cursor.getString(2)?.take(80)?.ifBlank { null } ?: continue))
                }
            } }.orEmpty().distinctBy { it.id }
    }

    suspend fun catalogues(address: String): List<AddonCatalogue> {
        val text = download("$address/manifest.json")
        return try { HomeRows.catalogues(address, text) } catch (_: org.json.JSONException) { throw IOException("This is not an addon link.") }
    }

    suspend fun load(row: HomeRow): List<HomeRowItem> = when (row.kind) {
        HomeRowKind.Channel -> programs(row)
        HomeRowKind.Addon -> {
            val known = cache[row.key]
            val now = System.nanoTime()
            if (known != null && now - known.first < FRESH_NANOS) known.second
            else try {
                val text = download(HomeRows.catalogueUrl(row))
                withContext(Dispatchers.Default) { HomeRows.items(row, text) }.also { cache[row.key] = now to it }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (problem: Exception) { known?.second ?: throw problem }
        }
    }

    private suspend fun programs(row: HomeRow): List<HomeRowItem> = withContext(Dispatchers.IO) {
        resolver.query(Uri.parse("content://android.media.tv/preview_program").buildUpon()
            .appendQueryParameter("channel", row.channel.toString()).build(),
            arrayOf("_id", "package_name", "title", "poster_art_uri", "thumbnail_uri", "intent_uri", "channel_id", "weight"), null, null, null)
            ?.use { cursor -> buildList {
                var seen = 0
                while (cursor.moveToNext() && seen++ < 500) {
                    if (cursor.getLong(6) != row.channel || cursor.getString(1) != row.app) continue
                    val art = cursor.getString(4)?.takeIf(String::isNotBlank) ?: cursor.getString(3)
                    add(cursor.getInt(7) to HomeRowItem(cursor.getLong(0).toString(), cursor.getString(2).orEmpty(), art, cursor.getString(5) ?: continue))
                }
            } }.orEmpty().sortedByDescending { it.first }.map { it.second }.take(HomeRows.MAX_ITEMS)
    }

    private suspend fun download(url: String): String = runInterruptible(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).header("Accept", "application/json").build()).execute().use { response ->
                if (!response.isSuccessful) throw IOException("The addon answered with error ${response.code}.")
                val source = response.body?.source() ?: throw IOException("The addon sent an empty answer.")
                if (source.request(MAX_BYTES + 1)) throw IOException("The addon sent too much data.")
                source.readUtf8()
            }
        } catch (problem: IOException) {
            // Network errors can quote the address, which may hold a personal key.
            throw if (problem.message?.startsWith("The addon") == true) problem else IOException("The addon could not be reached.")
        }
    }

    private companion object {
        const val MAX_BYTES = 8L * 1024 * 1024
        const val FRESH_NANOS = 3L * 60 * 60 * 1_000_000_000
    }
}
