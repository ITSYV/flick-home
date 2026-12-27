package app.flick.tv.remote

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.flick.tv.apps.AppEntry
import app.flick.tv.ui.components.TvChoiceDialog
import app.flick.tv.ui.components.TvDialog
import app.flick.tv.ui.components.TvPanel
import app.flick.tv.ui.components.TvSettingRow
import app.flick.tv.ui.theme.FlickColors

private const val REMOVE = "remove"

@Composable
internal fun RemoteButtonsPanel(state: RemoteButtonState, mapping: Map<String, String>, apps: List<AppEntry>,
    onLearn: (Boolean) -> Unit, onSet: (String, String?) -> Unit, onPermission: () -> Unit, onBack: () -> Unit) {
    var editing by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.learned) { state.learned?.let { editing = it; onLearn(false) } }
    fun name(target: String) = if (target == RemoteButtons.PROFILES) "Choose profile"
        else apps.find { it.packageName == target }?.name ?: "$target (not installed)"
    TvPanel("Remote buttons", onBack = onBack, focusKey = state.enabled) {
        if (!state.enabled) {
            TvSettingRow("Allow remote buttons", detail = "Turn on Flick Home under Accessibility", icon = Icons.Default.Accessibility,
                onClick = onPermission)
            Text("Android needs this permission to hand a button to the launcher. The service receives button presses and which screen opens. It cannot read the screen.",
                style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
        } else {
            TvSettingRow("Add a button", detail = "Then press it on the remote", icon = Icons.Default.Add, onClick = { onLearn(true) })
        }
        mapping.forEach { (id, target) -> key(id) {
            TvSettingRow(RemoteButtons.label(id), detail = name(target), icon = Icons.Default.SettingsRemote, onClick = { editing = id })
        } }
        Text("A button that opens an app follows the active profile: children can only open their allowed apps. Set the Netflix button to Netflix to protect it too.",
            style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
    }
    if (state.learning) TvDialog("Press a button", onDismiss = { onLearn(false) }) {
        Text("Press the button you want to use, for example Xiaomi TV+. Home, Back, volume and the arrows keep their normal job.",
            style = MaterialTheme.typography.bodyMedium)
        TvSettingRow("Cancel", onClick = { onLearn(false) })
    }
    editing?.let { id ->
        val options = listOf(RemoteButtons.PROFILES) + apps.map { it.packageName } + if (id in mapping) listOf(REMOVE) else emptyList()
        TvChoiceDialog(RemoteButtons.label(id), options, mapping[id] ?: RemoteButtons.PROFILES,
            { if (it == REMOVE) "Use the button’s original action" else name(it) },
            { onSet(id, it.takeUnless { value -> value == REMOVE }) }, { editing = null })
    }
}
