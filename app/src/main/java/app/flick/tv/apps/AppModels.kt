package app.flick.tv.apps

import android.graphics.drawable.Drawable

data class AppEntry(val packageName: String, val name: String, val artwork: Drawable?, val system: Boolean = false,
    val artworkIsBanner: Boolean = false, val canUninstall: Boolean = false, val icon: Drawable? = null)

data class ContinueItem(val id: Long, val packageName: String, val title: String, val artwork: String?, val intentUri: String,
    val progress: Float = 0f, val positionMillis: Long = 0, val durationMillis: Long = 0, val engagedAt: Long = 0,
    val season: String? = null, val episode: String? = null) {
    val minutesLeft: Int? get() = if (durationMillis <= 0 || positionMillis < 0 || positionMillis >= durationMillis) null
        else ((durationMillis - positionMillis + 59_999) / 60_000).toInt()

    /** Short line under the title: which episode and how much is left. */
    val detail: String get() = listOfNotNull(
        episodeLabel(), minutesLeft?.let { "$it min left" },
    ).joinToString(" · ")

    private fun episodeLabel(): String? {
        val s = season?.takeIf(String::isNotBlank)
        val e = episode?.takeIf(String::isNotBlank)
        return when { s != null && e != null -> "S$s E$e"; e != null -> "E$e"; else -> null }
    }
}

/** What one profile shows from one app in Continue watching. */
enum class ContinueMode { Off, Own, All }
