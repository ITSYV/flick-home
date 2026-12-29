package app.flick.tv.apps

import app.flick.tv.home.HomePolicy
import org.json.JSONArray
import org.json.JSONObject

/** What a player reports while it runs. Times are in milliseconds. */
data class PlaybackReport(val packageName: String, val title: String, val season: String?, val episode: String?,
    val position: Long, val duration: Long, val artwork: String? = null)

/**
 * Continue watching for apps that publish no list of their own. Each profile keeps only what was played while
 * that profile was active. Such a title opens its app, because these apps offer no address for one title.
 */
internal data class WatchedLog(val people: Map<String, List<ContinueItem>> = emptyMap()) {
    fun record(profile: String, report: PlaybackReport, now: Long): WatchedLog {
        if (report.title.isBlank() || report.duration < MIN_DURATION || report.position !in 0..report.duration) return this
        val mine = people[profile].orEmpty()
        val item = ContinueItem(0, report.packageName, report.title.trim().take(200), report.artwork, "",
            (report.position.toDouble() / report.duration).toFloat(), report.position, report.duration, now,
            report.season?.take(8), report.episode?.take(8))
        val key = HomePolicy.continueKey(item)
        val before = mine.find { HomePolicy.continueKey(it) == key }
        val sameEpisode = before != null && before.season == item.season && before.episode == item.episode
        val rest = mine.filterNot { HomePolicy.continueKey(it) == key }
        val left = report.duration - report.position
        val kept = when {
            // The start of something is no reason to continue it, and credits often jump back to zero.
            report.position < MIN_POSITION -> return this
            left < maxOf(END_MILLIS, report.duration / 20) -> if (before == null || sameEpisode) rest else return this
            else -> listOf(item.copy(id = id(key), artwork = item.artwork ?: before?.artwork)) + rest
        }
        val shown = kept.groupBy { it.packageName }.values.flatMap { it.take(PER_APP) }.sortedByDescending { it.engagedAt }
        return copy(people = people + (profile to shown))
    }

    fun remove(profile: String, item: ContinueItem) =
        copy(people = people + (profile to people[profile].orEmpty().filterNot { HomePolicy.continueKey(it) == HomePolicy.continueKey(item) }))

    fun forget(profile: String, packageName: String, title: String): WatchedLog {
        val mine = people[profile] ?: return this
        val rest = mine.filterNot { it.packageName == packageName && it.title == title }
        return if (rest.size == mine.size) this else copy(people = people + (profile to rest))
    }

    fun keepProfiles(ids: Set<String>) = if (ids.containsAll(people.keys)) this else copy(people = people.filterKeys { it in ids })

    /** An app that does publish its own list is left alone, so nothing appears twice. */
    fun itemsFor(profile: app.flick.tv.profiles.Profile, publishers: Set<String>): List<ContinueItem> = people[profile.id].orEmpty()
        .filter { it.packageName !in publishers && ContinuePolicy.mode(profile, it.packageName) != ContinueMode.Off }

    fun write() = JSONObject().apply { people.forEach { (id, items) -> put(id, JSONArray(items.map { JSONObject()
        .put("package", it.packageName).put("title", it.title).put("artwork", it.artwork).put("season", it.season).put("episode", it.episode)
        .put("position", it.positionMillis).put("duration", it.durationMillis).put("engaged", it.engagedAt) })) } }

    companion object {
        const val MIN_DURATION = 4 * 60_000L
        const val MIN_POSITION = 60_000L
        const val END_MILLIS = 150_000L
        const val PER_APP = 8
        // Far below the IDs of Android's list and of remembered titles.
        private fun id(key: String) = -(1L shl 40) - (key.hashCode().toLong() and 0xffffffffL)

        fun read(json: JSONObject) = WatchedLog(json.keys().asSequence().associateWith { person ->
            val items = json.getJSONArray(person)
            (0 until minOf(items.length(), 100)).map { index ->
                val value = items.getJSONObject(index)
                fun text(name: String) = if (value.isNull(name)) null else value.optString(name)
                val position = value.getLong("position"); val duration = value.getLong("duration")
                val item = ContinueItem(0, value.getString("package"), value.getString("title"), text("artwork"), "",
                    if (duration > 0) (position.toDouble() / duration).toFloat() else 0f, position, duration, value.getLong("engaged"),
                    text("season"), text("episode"))
                item.copy(id = id(HomePolicy.continueKey(item)))
            }
        })
    }
}
