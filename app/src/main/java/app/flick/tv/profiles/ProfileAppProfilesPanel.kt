package app.flick.tv.profiles

import androidx.compose.runtime.*
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.flick.tv.appprofiles.AppProfileChooser
import app.flick.tv.apps.AppEntry
import app.flick.tv.ui.components.TvChoiceDialog
import app.flick.tv.ui.components.TvPanel
import app.flick.tv.ui.components.TvSettingRow
import app.flick.tv.ui.theme.FlickColors

private const val ASK = "Ask every time"

/** Couples a profile here with the profile of the same person inside an app. */
@Composable
internal fun ProfileAppProfilesPanel(profile: Profile, apps: List<AppEntry>, names: Map<String, List<String>>, ready: Boolean,
    onChange: (String, String?) -> Unit, onOpen: (AppEntry) -> Unit, onBack: () -> Unit) {
    var choosing by remember { mutableStateOf<AppEntry?>(null) }
    val offered = apps.filter { AppProfileChooser.supports(it.packageName) && (!profile.child || it.packageName in profile.allowedApps) }
    TvPanel("App profiles", onBack = onBack, focusKey = offered.size) {
        offered.forEach { app -> key(app.packageName) {
            val known = names[app.packageName].orEmpty()
            val chosen = profile.appProfiles[app.packageName]
            TvSettingRow(app.name, detail = chosen ?: if (known.isEmpty()) "Select to open it and read its profiles" else ASK,
                onClick = { if (known.isNotEmpty() || chosen != null) choosing = app else onOpen(app) })
        } }
        val note = when {
            !ready -> "First allow Remote buttons in Settings. Flick uses it to press the profile for you."
            offered.isEmpty() && profile.child -> "Allow VTM GO or VRT MAX for this profile first."
            offered.isEmpty() -> "This works with VTM GO and VRT MAX."
            else -> "${profile.name} then skips the question who is watching. When an app opens to read its profiles, wait until it asks who is watching and come back. " +
                "Protect adult and child profiles in the app itself too: switching inside the app stays possible."
        }
        Text(note, style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
    }
    choosing?.let { app ->
        val chosen = profile.appProfiles[app.packageName]
        TvChoiceDialog(app.name, (listOf(ASK) + names[app.packageName].orEmpty() + listOfNotNull(chosen)).distinct(), chosen ?: ASK, { it },
            { onChange(app.packageName, it.takeUnless { name -> name == ASK }) }, { choosing = null })
    }
}
