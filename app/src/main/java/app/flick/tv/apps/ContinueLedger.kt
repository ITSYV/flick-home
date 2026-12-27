package app.flick.tv.apps

import app.flick.tv.home.HomePolicy
import app.flick.tv.profiles.Profile
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android keeps one shared Continue watching list, and an app such as Nuvio replaces its part of the list
 * when somebody switches account inside it. The ledger remembers during which launcher profile a title
 * appeared or moved forward, so a child's row never fills with what an adult watched.
 */
internal data class ContinueLedger(
    val actor: String? = null,
    val seen: Map<String, Long>? = null,
    val owned: Map<String, List<ContinueItem>> = emptyMap(),
) {
    /**
     * Changes since the last read happened under the profile that was active then. Only afterwards does
     * [activeProfile] become responsible for what changes next.
     */
    fun observe(items: List<ContinueItem>, activeProfile: String, profileIds: Set<String>): ContinueLedger {
        val current = items.associateBy(HomePolicy::continueKey)
        val positions = current.mapValues { it.value.positionMillis }
        val people = owned.filterKeys { it in profileIds }.toMutableMap()
        val previous = seen
        val responsible = actor?.takeIf { it in profileIds }
        if (previous != null && responsible != null) {
            val changed = current.filter { (key, item) -> previous[key] != item.positionMillis }.values
            if (changed.isNotEmpty()) people[responsible] = changed.toList() + people[responsible].orEmpty()
        }
        val refreshed = people.mapValues { (_, saved) ->
            val unique = saved.distinctBy(HomePolicy::continueKey)
            // An app that still lists some of this profile's titles is showing this profile's account, so a
            // missing title is finished. When none are listed, another account is open: keep what we had.
            val listed = unique.filter { HomePolicy.continueKey(it) in current }.mapTo(mutableSetOf()) { it.packageName }
            unique.filter { HomePolicy.continueKey(it) in current || it.packageName !in listed }.take(MAX_ITEMS)
        }
        return ContinueLedger(activeProfile, positions, refreshed)
    }

    fun itemsFor(profile: Profile, items: List<ContinueItem>, removed: Set<String>): List<ContinueItem> {
        val current = items.associateBy(HomePolicy::continueKey)
        val own = owned[profile.id].orEmpty().filter { ContinuePolicy.mode(profile, it.packageName) == ContinueMode.Own }
        val shared = items.filter { ContinuePolicy.mode(profile, it.packageName) == ContinueMode.All }
        return (own + shared).filter { HomePolicy.continueKey(it) !in removed }
            .sortedByDescending { it.engagedAt }.distinctBy(HomePolicy::continueKey)
            .map { item ->
                // A remembered title has no live row, so give it an id that cannot collide with one.
                if (HomePolicy.continueKey(item) in current) item
                else item.copy(id = -1L - (HomePolicy.continueKey(item).hashCode().toLong() and 0xffffffffL))
            }.distinctBy { it.id }
    }

    fun write(): JSONObject = JSONObject().apply {
        actor?.let { put("actor", it) }
        seen?.let { values -> put("seen", JSONObject().apply { values.forEach { (key, position) -> put(key, position) } }) }
        put("owned", JSONObject().apply { owned.forEach { (id, items) -> put(id, JSONArray(items.map(::item))) } })
    }

    private fun item(value: ContinueItem) = JSONObject().put("id", value.id).put("package", value.packageName)
        .put("title", value.title).put("artwork", value.artwork).put("intent", value.intentUri)
        .put("progress", value.progress.toDouble()).put("position", value.positionMillis).put("duration", value.durationMillis)
        .put("engaged", value.engagedAt).put("season", value.season).put("episode", value.episode)

    companion object {
        const val MAX_ITEMS = 60

        fun read(json: JSONObject): ContinueLedger {
            val seen = json.optJSONObject("seen")?.let { values -> values.keys().asSequence().associateWith(values::getLong) }
            val owned = json.optJSONObject("owned")?.let { people ->
                people.keys().asSequence().associateWith { id ->
                    val array = people.getJSONArray(id)
                    (0 until minOf(array.length(), MAX_ITEMS)).map { index ->
                        val value = array.getJSONObject(index)
                        fun text(name: String) = if (value.isNull(name)) null else value.optString(name)
                        ContinueItem(value.getLong("id"), value.getString("package"), value.optString("title"), text("artwork"),
                            value.getString("intent"), value.optDouble("progress", 0.0).toFloat(), value.optLong("position"),
                            value.optLong("duration"), value.optLong("engaged"), text("season"), text("episode"))
                    }
                }
            }.orEmpty()
            return ContinueLedger(json.optString("actor").takeIf(String::isNotEmpty), seen, owned)
        }
    }
}

internal object ContinuePolicy {
    /** Restricted profiles start with nothing, and can never show an app they may not open. */
    fun mode(profile: Profile, packageName: String): ContinueMode {
        if (profile.child && packageName !in profile.allowedApps) return ContinueMode.Off
        return profile.continueApps?.get(packageName) ?: defaultMode(profile)
    }

    fun defaultMode(profile: Profile) = if (profile.child) ContinueMode.Off else ContinueMode.All
}
