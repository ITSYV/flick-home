package app.flick.tv.home

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SettingsEthernet
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import app.flick.tv.ui.components.TvAction

private enum class Connection { Wifi, Cable, None }

/** Shows the live connection and opens Android's network settings. */
@Composable
internal fun NetworkAction(modifier: Modifier, enabled: Boolean, onClick: () -> Unit) {
    val connection = rememberConnection()
    TvAction(
        label = when (connection) { Connection.Wifi -> "Wi-Fi connected"; Connection.Cable -> "Network connected"; Connection.None -> "No network" },
        icon = when (connection) {
            Connection.Wifi -> Icons.Default.Wifi
            Connection.Cable -> Icons.Default.SettingsEthernet
            Connection.None -> Icons.Default.WifiOff
        },
        modifier = modifier, enabled = enabled, onClick = onClick,
    )
}

@Composable
private fun rememberConnection(): Connection {
    val context = LocalContext.current
    val manager = remember(context) { context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager }
    fun kind(capabilities: NetworkCapabilities?) = when {
        capabilities == null -> Connection.None
        capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> Connection.Wifi
        else -> Connection.Cable
    }
    return produceState(kind(runCatching { manager.getNetworkCapabilities(manager.activeNetwork) }.getOrNull()), manager) {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) { value = kind(networkCapabilities) }
            override fun onLost(network: Network) { value = Connection.None }
        }
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        awaitDispose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }.value
}
