package app.flick.tv.profiles

import app.flick.tv.apps.ContinueMode
import app.flick.tv.apps.HomeRow
import app.flick.tv.screensaver.ScreensaverChoice

/**
 * Child is the authority flag: such a profile only sees apps granted by an adult. Guest is a label on
 * top of it with the same limits. A null [continueApps] or [screensaver] means the default for the role.
 */
data class Profile(val id: String, val name: String, val child: Boolean = false, val avatar: String? = null,
    val allowedApps: List<String> = emptyList(), val pinSalt: String? = null, val pinHash: String? = null,
    val wallpaperUri: String? = null, val appOrder: List<String> = emptyList(),
    val guest: Boolean = false, val continueApps: Map<String, ContinueMode>? = null,
    val screensaver: ScreensaverChoice? = null, val rows: List<HomeRow> = emptyList(),
    /** Package name to the name of this person's profile inside that app. */
    val appProfiles: Map<String, String> = emptyMap()) {
    val roleLabel: String get() = when { child && guest -> "Guest"; child -> "Child"; else -> "Adult" }
    override fun toString() = "Profile(child=$child, protected=${pinHash != null})"
}
