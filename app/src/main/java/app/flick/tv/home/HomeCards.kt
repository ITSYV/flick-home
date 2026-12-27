package app.flick.tv.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.*
import app.flick.tv.apps.AppEntry
import app.flick.tv.apps.ContinueItem
import app.flick.tv.ui.components.TvFocusSurface
import app.flick.tv.ui.theme.FlickColors
import app.flick.tv.ui.theme.TvLayout
import coil.compose.AsyncImage

@Composable
internal fun AppCard(app: AppEntry, compact: Boolean, modifier: Modifier = Modifier, moving: Boolean = false,
    enabled: Boolean = true, onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    TvFocusSurface(onClick = onClick, onLongClick = onLongClick, enabled = enabled,
        modifier = modifier.width(TvLayout.appTileWidth(compact)).aspectRatio(16f / 9f)) {
        if (app.artwork != null) AsyncImage(model = app.artwork, contentDescription = app.name,
            contentScale = if (app.artworkIsBanner) ContentScale.Crop else ContentScale.Fit,
            modifier = if (app.artworkIsBanner) Modifier.fillMaxSize() else Modifier.size(44.dp).align(Alignment.Center))
        else Text(app.name, modifier = Modifier.align(Alignment.Center).padding(12.dp), style = MaterialTheme.typography.titleMedium)
        if (moving) Icon(Icons.Default.SwapHoriz, "Moving ${app.name}", Modifier.align(Alignment.BottomCenter).padding(6.dp))
    }
}

/** A title from an extra row. Posters stand upright; app channels use wide pictures. */
@Composable
internal fun RowItemCard(item: app.flick.tv.apps.HomeRowItem, poster: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
    onClick: () -> Unit) {
    val width = if (poster) 96.dp else 168.dp
    Column(Modifier.width(width)) {
        TvFocusSurface(onClick = onClick, enabled = enabled, modifier = modifier.size(width, if (poster) 144.dp else 94.5.dp)
            .semantics { contentDescription = item.title }) {
            var failed by remember(item.artwork) { mutableStateOf(item.artwork.isNullOrBlank()) }
            if (!failed) AsyncImage(model = item.artwork, contentDescription = null, onError = { failed = true },
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(item.title, maxLines = 4, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.align(Alignment.Center).padding(8.dp))
        }
        Text(item.title, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp).clearAndSetSemantics {})
    }
}

/** Picture, how far, what, and then which app with the time left. */
@Composable
internal fun ContinueCard(item: ContinueItem, app: AppEntry?, modifier: Modifier = Modifier, enabled: Boolean = true,
    onClick: () -> Unit, onLongClick: (() -> Unit)?) {
    Column(Modifier.width(168.dp)) {
        TvFocusSurface(onClick = onClick, onLongClick = onLongClick, enabled = enabled, modifier = modifier.size(168.dp, 94.5.dp)
            .semantics { contentDescription = listOf(item.title, app?.name.orEmpty(), item.detail).filter(String::isNotBlank).joinToString(", ") }) {
            var failed by remember(item.artwork) { mutableStateOf(item.artwork.isNullOrBlank()) }
            if (!failed) AsyncImage(model = item.artwork, contentDescription = null,
                onError = { failed = true }, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Text(item.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyMedium, modifier = Modifier.align(Alignment.Center).padding(12.dp))
        }
        val progress = item.progress.takeIf { it.isFinite() } ?: 0f
        Box(Modifier.padding(start = 8.dp, end = 8.dp, top = 9.dp).fillMaxWidth().height(3.dp)
            .background(Color.White.copy(alpha = if (progress > 0f) .22f else 0f), CircleShape)) {
            if (progress > 0f) Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight()
                .background(Color.White.copy(alpha = .9f), CircleShape))
        }
        Text(item.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 7.dp).clearAndSetSemantics {})
        Row(Modifier.padding(start = 8.dp, end = 8.dp, top = 5.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            (app?.icon ?: app?.artwork)?.let { AsyncImage(model = it, contentDescription = null, contentScale = ContentScale.Fit,
                modifier = Modifier.size(16.dp).clip(RoundedCornerShape(4.dp))) }
            Text(item.detail.ifEmpty { app?.name.orEmpty() }, style = MaterialTheme.typography.bodySmall, color = FlickColors.Secondary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
