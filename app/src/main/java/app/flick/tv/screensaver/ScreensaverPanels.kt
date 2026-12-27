package app.flick.tv.screensaver

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import app.flick.tv.profiles.Profile
import app.flick.tv.ui.components.NativeTextField
import app.flick.tv.ui.components.TvChoiceRow
import app.flick.tv.ui.components.TvPanel
import app.flick.tv.ui.components.TvSettingRow
import app.flick.tv.ui.theme.FlickColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun ProfileScreensaverPanel(profile: Profile, immichConnected: Boolean, loadAlbums: suspend () -> List<ImmichAlbum>,
    onChange: (ScreensaverChoice) -> Unit, onBack: () -> Unit) {
    val current = profile.screensaver ?: ScreensaverChoice()
    var albums by remember { mutableStateOf<List<ImmichAlbum>?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(immichConnected) {
        if (!immichConnected) return@LaunchedEffect
        status = "Loading albums…"
        try { albums = loadAlbums(); status = if (albums.isNullOrEmpty()) "No albums found." else null }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (problem: Exception) { status = problem.message?.take(160) ?: "The albums could not be loaded." }
    }
    TvPanel("Screensaver", onBack = onBack) {
        ScreensaverSource.entries.filter { it != ScreensaverSource.Immich }.forEach { source ->
            TvChoiceRow(source.label, selected = current.source == source, onClick = { onChange(ScreensaverChoice(source)) })
        }
        Text("Immich albums", style = MaterialTheme.typography.titleMedium)
        if (!immichConnected) Text("Connect your server in Settings, Device, Immich photos.",
            style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
        status?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary) }
        val known = albums.orEmpty()
        if (current.source == ScreensaverSource.Immich && known.none { it.id == current.albumId })
            TvChoiceRow(current.label, selected = true, onClick = {})
        known.forEach { album -> key(album.id) {
            TvChoiceRow("${album.name} (${album.count})", selected = current.albumId == album.id,
                onClick = { onChange(ScreensaverChoice(ScreensaverSource.Immich, album.id, album.name)) })
        } }
        Text("Album photos only appear while ${profile.name} is active. When no profile is chosen, the TV shows the built-in artwork.",
            style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
    }
}

@Composable
internal fun ImmichPanel(savedUrl: String, connect: suspend (String, String) -> Int, onForget: () -> Unit, onBack: () -> Unit) {
    var address by remember(savedUrl) { mutableStateOf(savedUrl) }
    var key by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    TvPanel("Immich photos", onBack = onBack) {
        NativeTextField("Server address", address, { address = it.trim() }, keyboardType = KeyboardType.Uri)
        NativeTextField("API key", key, { key = it.trim() }, secret = true)
        TvSettingRow(if (busy) "Connecting…" else if (savedUrl.isEmpty()) "Connect" else "Update connection", icon = Icons.Default.Check, onClick = {
            if (!busy) scope.launch {
                busy = true
                status = try { val count = connect(address, key); key = ""; "Connected. $count albums found." }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (problem: Exception) { problem.message?.take(200) ?: "The connection failed." }
                    finally { busy = false }
            }
        })
        if (savedUrl.isNotEmpty()) TvSettingRow("Disconnect", icon = Icons.Default.Delete, onClick = { status = null; onForget() })
        Text(status ?: "Create a key in Immich under Account settings, API keys, with only album.read, asset.read and asset.view. Then choose an album in each profile.",
            style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary)
    }
}
