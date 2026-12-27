package app.flick.tv.apps

/** Two editions of one app often share a name. An adult who allows one of them must see which one it is. */
internal object AppNames {
    fun distinct(apps: List<AppEntry>, source: (String) -> String?): List<AppEntry> {
        val shared = apps.groupBy { it.name.trim().lowercase() }.filterValues { it.size > 1 }.values
        val labels = shared.flatMap { same ->
            val sources = same.associate { it.packageName to source(it.packageName)?.trim()?.take(40).orEmpty() }
            same.map { app ->
                val own = sources.getValue(app.packageName)
                val unique = own.isNotEmpty() && sources.values.count { it == own } == 1
                app.packageName to "${app.name} (${if (unique) own else app.packageName})"
            }
        }.toMap()
        return apps.map { app -> labels[app.packageName]?.let { app.copy(name = it) } ?: app }
    }
}
