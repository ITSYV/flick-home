package app.flick.tv.profiles

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import app.flick.tv.ui.components.TvFocusSurface
import app.flick.tv.ui.components.TvPanel
import app.flick.tv.ui.components.TvSettingRow

private const val PER_ROW = 4

@Composable
internal fun BuiltInAvatarPicker(selectedUri: String?, onSelect: (BuiltInAvatar) -> Unit, onPhoto: () -> Unit, onBack: () -> Unit) {
    TvPanel("Choose a picture", onBack = onBack) {
        BuiltInAvatars.items.chunked(PER_ROW).forEach { row ->
            Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { avatar ->
                    TvFocusSurface(onClick = { onSelect(avatar) }, shape = CircleShape, modifier = Modifier.size(56.dp).semantics {
                        contentDescription = avatar.title
                        selected = avatar.uri == selectedUri
                    }) { Image(painterResource(avatar.drawable), contentDescription = null, modifier = Modifier.fillMaxSize()) }
                }
            }
        }
        TvSettingRow("Choose your own photo", icon = Icons.Default.PhotoLibrary, onClick = onPhoto)
    }
}
