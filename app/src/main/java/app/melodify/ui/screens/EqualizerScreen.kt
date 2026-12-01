package app.melodify.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.ui.LocalNavigator
import app.melodify.ui.components.EmptyState
import app.melodify.ui.theme.Space

@Composable
fun EqualizerScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val eq = app.equalizer
    val enabled by app.settings.eqEnabled.flow.collectAsState()
    val preset by app.settings.eqPreset.flow.collectAsState()
    val bandsText by app.settings.eqBands.flow.collectAsState()
    val bass by app.settings.bassBoost.flow.collectAsState()
    val version = remember { mutableIntStateOf(0) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { TopBar("Equalizer", onBack = nav::back) }
        if (!eq.available) {
            item { EmptyState(Icons.Rounded.GraphicEq, "Play a song first", "The equalizer attaches to Melodify's player. Start any song, then come back here.") }
            return@LazyColumn
        }
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = Space.sm), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Equalizer", style = MaterialTheme.typography.titleMedium)
                    Text("Shape the sound of everything Melodify plays", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(enabled, { eq.setEnabled(it) })
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = Space.gutter, vertical = Space.sm), horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                itemsIndexed(eq.presets()) { i, name -> FilterChip(selected = preset == i, enabled = enabled, onClick = { eq.usePreset(i); version.intValue++ }, label = { Text(name) }) }
            }
        }
        val range = eq.levelRange()
        val levels = bandsText.split(',').mapNotNull { it.toIntOrNull() }
        items(eq.bandCount()) { band ->
            val hz = eq.centerHz(band)
            Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter), verticalAlignment = Alignment.CenterVertically) {
                Text(if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz", Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = (levels.getOrNull(band) ?: 0).toFloat(), enabled = enabled,
                    onValueChange = { eq.setBand(band, it.toInt()) },
                    valueRange = range.first.toFloat()..range.last.toFloat(), modifier = Modifier.weight(1f),
                )
                Text("%+.0f dB".format((levels.getOrNull(band) ?: 0) / 100f), Modifier.width(56.dp), style = MaterialTheme.typography.labelMedium)
            }
        }
        item {
            Column(Modifier.padding(horizontal = Space.gutter, vertical = Space.lg)) {
                Text("Bass boost", style = MaterialTheme.typography.titleMedium)
                Slider(bass.toFloat(), { eq.setBass(it.toInt()) }, enabled = enabled, valueRange = 0f..1000f)
            }
        }
    }
}
