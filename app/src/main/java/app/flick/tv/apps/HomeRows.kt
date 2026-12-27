package app.flick.tv.apps

import java.net.URI
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

enum class HomeRowKind { Channel, Addon }

/**
 * An extra row an adult placed under Continue watching. Titles always open in [app].
 * A channel is published by that app itself. An addon speaks the public Stremio addon protocol.
 */
data class HomeRow(val kind: HomeRowKind, val title: String, val app: String, val channel: Long = 0,
    val address: String = "", val type: String = "", val catalogue: String = "", val genre: String = "") {
    val key: String get() = listOf(kind.name, app, channel, address, type, catalogue, genre).joinToString("|").hashCode().toUInt().toString(16)
    // An addon address can hold a personal key.
    override fun toString() = "HomeRow($kind, $title)"
}

data class HomeRowItem(val id: String, val title: String, val artwork: String?, val intentUri: String)

data class LoadedHomeRow(val row: HomeRow, val items: List<HomeRowItem>)

data class AppChannel(val id: Long, val packageName: String, val name: String)

data class AddonCatalogue(val address: String, val type: String, val id: String, val name: String,
    val genres: List<String>, val genreRequired: Boolean)

object HomeRows {
    const val MAX = 6
    const val MAX_ITEMS = 30
    const val CINEMETA = "https://v3-cinemeta.strem.io"
    private val nuvio = listOf("com.nuvio.tv", "com.nuvio.app", "com.nuvio.gast")
    private val stremio = listOf("com.stremio.one")
    /** Apps that can open a title from an addon catalogue, best first. */
    val openers = nuvio + stremio
    private val part = Regex("[^\\p{Cntrl}]{1,200}")

    fun valid(row: HomeRow): Boolean = part.matches(row.title) && row.title.length <= 80 && when (row.kind) {
        HomeRowKind.Channel -> row.channel > 0
        HomeRowKind.Addon -> row.app in openers && address(row.address + "/manifest.json") == row.address &&
            part.matches(row.type) && part.matches(row.catalogue) && row.genre.length <= 100 && row.genre.none(Char::isISOControl)
    }

    /** The base address of an addon, from the link that is normally pasted in Stremio or Nuvio. */
    fun address(link: String): String? {
        val typed = link.trim().replace(Regex("^(stremio|nuvio)://", RegexOption.IGNORE_CASE), "https://")
        val uri = runCatching { URI(if ("://" in typed) typed else "https://$typed") }.getOrNull() ?: return null
        if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank() || uri.rawUserInfo != null || uri.rawQuery != null ||
            uri.rawFragment != null || typed.length > 2000 || !uri.rawPath.orEmpty().endsWith("/manifest.json")) return null
        return uri.toString().removeSuffix("/manifest.json")
    }

    fun catalogueUrl(row: HomeRow): String = "${row.address}/catalog/${encode(row.type)}/${encode(row.catalogue)}" +
        (if (row.genre.isEmpty()) "" else "/genre=${encode(row.genre)}") + ".json"

    /** Nuvio and Stremio both open a title page this way, from which playback starts. */
    fun titleLink(app: String, type: String, id: String): String =
        if (app in nuvio) "nuvio://detail/${encode(type)}/${encode(id)}" else "stremio:///detail/${encode(type)}/${encode(id)}"

    fun catalogues(address: String, manifest: String): List<AddonCatalogue> =
        JSONObject(manifest).optJSONArray("catalogs").objects().mapNotNull { json ->
            val extras = json.optJSONArray("extra").objects()
            val required = extras.filter { it.optBoolean("isRequired") }.map { it.optString("name") } +
                json.optJSONArray("extraRequired").strings()
            // A search-only catalogue has nothing to show without a question.
            if (required.any { it != "genre" }) return@mapNotNull null
            val type = json.optString("type"); val id = json.optString("id")
            if (type !in setOf("movie", "series") || !part.matches(id)) return@mapNotNull null
            val genres = (extras.find { it.optString("name") == "genre" }?.optJSONArray("options") ?: json.optJSONArray("genres")).strings()
            AddonCatalogue(address, type, id, json.optString("name").filterNot(Char::isISOControl).ifBlank { id }.take(60),
                genres.filter { it.length <= 100 }.take(200), "genre" in required)
        }

    fun items(row: HomeRow, text: String): List<HomeRowItem> = JSONObject(text).optJSONArray("metas").objects().mapNotNull { json ->
        val id = json.optString("id").takeIf(part::matches) ?: return@mapNotNull null
        val title = json.optString("name").ifBlank { return@mapNotNull null }
        val type = json.optString("type").ifBlank { row.type }
        HomeRowItem(id, title.take(200), json.optString("poster").takeIf { it.startsWith("https://") || it.startsWith("http://") },
            titleLink(row.app, type, id))
    }.distinctBy { it.id }.take(MAX_ITEMS)

    /** Channels grouped per app, both by name. Apps this profile may not use are left out. */
    fun byApp(channels: List<AppChannel>, names: Map<String, String>): List<Pair<String, List<AppChannel>>> =
        channels.filter { it.packageName in names }.groupBy { it.packageName }.toList()
            .sortedBy { names[it.first]?.lowercase() }.map { (app, offered) -> app to offered.sortedBy { it.name.lowercase() } }

    fun read(array: JSONArray?): List<HomeRow> = array.objects().mapNotNull { json ->
        val kind = HomeRowKind.entries.find { it.name == json.optString("kind") } ?: return@mapNotNull null
        HomeRow(kind, json.optString("title"), json.optString("app"), json.optLong("channel"), json.optString("address"),
            json.optString("type"), json.optString("catalogue"), json.optString("genre")).takeIf(::valid)
    }.distinctBy { it.key }.take(MAX)

    fun write(rows: List<HomeRow>) = JSONArray(rows.map { JSONObject().put("kind", it.kind.name).put("title", it.title).put("app", it.app)
        .put("channel", it.channel).put("address", it.address).put("type", it.type).put("catalogue", it.catalogue).put("genre", it.genre) })

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    private fun JSONArray?.objects() = if (this == null) emptyList() else (0 until length()).mapNotNull(::optJSONObject)
    private fun JSONArray?.strings() = if (this == null) emptyList() else (0 until length()).mapNotNull { opt(it) as? String }
}
