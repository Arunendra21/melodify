package app.melodify.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.melodify.ui.theme.Space

/** Big header for albums, playlists, liked songs and artists: artwork, titles, Play and Shuffle. */
@Composable
fun CollectionHeader(
    title: String,
    subtitle: String?,
    detail: String?,
    artwork: String?,
    modifier: Modifier = Modifier,
    circle: Boolean = false,
    mosaic: List<String> = emptyList(),
    description: String? = null,
    canPlay: Boolean = true,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    extra: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(horizontal = Space.xl), horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(Space.md))
        Box(Modifier.fillMaxWidth(0.62f).aspectRatio(1f)) {
            if (mosaic.size >= 4) Mosaic(mosaic, title)
            else Artwork(artwork ?: mosaic.firstOrNull(), title, Modifier.fillMaxWidth().aspectRatio(1f), shape = if (circle) CircleShape else MaterialTheme.shapes.large)
        }
        Spacer(Modifier.height(Space.lg))
        Text(title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (!description.isNullOrBlank()) {
            var expanded by remember { mutableStateOf(false) }
            Text(
                description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (expanded) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = Space.sm).clickable { expanded = !expanded },
            )
        }
        Spacer(Modifier.height(Space.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md), verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = onPlay, enabled = canPlay) { Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Play") }
            FilledTonalButton(onClick = onShuffle, enabled = canPlay) { Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Shuffle") }
            extra()
        }
        Spacer(Modifier.height(Space.md))
    }
}

/** Four covers in a 2x2 grid, for playlists. */
@Composable
fun Mosaic(urls: List<String>, seed: String) {
    Column(Modifier.fillMaxWidth().aspectRatio(1f).clip(MaterialTheme.shapes.large)) {
        for (r in 0..1) Row(Modifier.weight(1f)) {
            for (c in 0..1) Artwork(urls[r * 2 + c], seed + r + c, Modifier.weight(1f).fillMaxWidth().aspectRatio(1f), shape = androidx.compose.ui.graphics.RectangleShape)
        }
    }
}

@Composable
fun IconAction(icon: ImageVector, label: String, tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    androidx.compose.material3.IconButton(onClick = onClick) { Icon(icon, label, tint = tint) }
}
