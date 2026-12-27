package app.flick.tv.profiles

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.flick.tv.apps.AppEntry
import app.flick.tv.apps.ContinueMode
import app.flick.tv.apps.ContinuePolicy
import app.flick.tv.ui.components.TvChoiceDialog
import app.flick.tv.ui.components.TvLazyPanel
import app.flick.tv.ui.components.TvSettingRow
import app.flick.tv.ui.theme.FlickColors

private fun ContinueMode.label() = when (this) {
    ContinueMode.Off -> "Off"
    ContinueMode.Own -> "Watched in this profile"
    ContinueMode.All -> "Everything from this app"
}

@Composable
internal fun ProfileContinuePanel(profile: Profile, apps: List<AppEntry>, available: Boolean,
    onChange: (String, ContinueMode) -> Unit, onBack: () -> Unit) {
    var choosing by remember { mutableStateOf<AppEntry?>(null) }
    val offered = if (profile.child) apps.filter { it.packageName in profile.allowedApps } else apps
    TvLazyPanel("Continue watching", onBack = onBack, focusKey = offered.isNotEmpty()) {
        item(key = "note") {
            Text(if (!available) "First turn on Continue watching in Settings, Home screen."
                else if (profile.child) "“Watched in this profile” hides what others watched, even when they use the same app."
                else "Choose which apps fill the row for ${profile.name}. Apps without a list of their own appear once TV Scrobble has seen them play.",
                style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
        }
        items(offered, key = { it.packageName }) { app ->
            TvSettingRow(app.name, detail = ContinuePolicy.mode(profile, app.packageName).label(), onClick = { choosing = app })
        }
        if (offered.isEmpty()) item(key = "empty") {
            Text(if (profile.child) "Choose allowed apps for this profile first." else "No TV apps are installed.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
    choosing?.let { app ->
        TvChoiceDialog(app.name, ContinueMode.entries, ContinuePolicy.mode(profile, app.packageName), { it.label() },
            { onChange(app.packageName, it) }, { choosing = null })
    }
}
