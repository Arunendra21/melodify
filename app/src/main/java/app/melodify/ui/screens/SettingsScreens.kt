package app.melodify.ui.screens

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.melodify.App
import app.melodify.AppSettings
import app.melodify.BuildConfig
import app.melodify.formats.LibraryBackup
import app.melodify.playback.PlaybackService
import app.melodify.spotify.SpotifySession
import app.melodify.ui.LocalNavigator
import app.melodify.ui.Route
import app.melodify.ui.theme.LocalExtra
import app.melodify.ui.theme.Space
import app.melodify.ui.theme.ThemeMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun Group(title: String) = Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = Space.gutter, top = Space.xl, bottom = Space.xs))

@Composable
private fun Item(title: String, sub: String? = null, onClick: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = Space.gutter, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

@Composable
private fun Toggle(title: String, sub: String?, pref: AppSettings.Pref<Boolean>) {
    val on by pref.flow.collectAsState()
    Item(title, sub, onClick = { pref.value = !on }) { Switch(on, { pref.value = it }) }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, pref: AppSettings.Pref<T>) {
    val value by pref.flow.collectAsState()
    var open by remember { mutableStateOf(false) }
    Item(title, options.firstOrNull { it.first == value }?.second, onClick = { open = true })
    if (open) AlertDialog(
        onDismissRequest = { open = false }, title = { Text(title) },
        text = { Column { options.forEach { (v, label) -> Row(Modifier.fillMaxWidth().clickable { pref.value = v; open = false }, verticalAlignment = Alignment.CenterVertically) { RadioButton(value == v, { pref.value = v; open = false }); Text(label) } } } },
        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
    )
}

@Composable
fun SettingsScreen() {
    val app = App.get(LocalContext.current)
    val nav = LocalNavigator.current
    val ctx = LocalContext.current
    val s = app.settings
    val scope = rememberCoroutineScope()
    var cacheMb by remember { mutableStateOf(PlaybackService.cacheBytes() / (1024 * 1024)) }
    var confirmRestore by remember { mutableStateOf<android.net.Uri?>(null) }

    val backup = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            val ok = runCatching { withContext(Dispatchers.IO) { ctx.contentResolver.openOutputStream(uri)!!.use { LibraryBackup.export(ctx, app.database, it) } } }.isSuccess
            Toast.makeText(ctx, if (ok) "Backup saved" else "Backup failed", Toast.LENGTH_SHORT).show()
        }
    }
    val restore = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> confirmRestore = uri }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { TopBar("Settings", onBack = nav::back) }
        item {
            Group("Accounts")
            Item("Connected services", "Spotify, YouTube Music, Meld and lyrics", onClick = { nav.push(Route.Services) })
        }
        item {
            Group("Appearance")
            Choice("Theme", listOf(ThemeMode.SYSTEM to "Follow system", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark"), s.themeMode)
            Toggle("Pure black", "Use true black in dark theme (saves battery on OLED screens)", s.pureBlack)
            if (android.os.Build.VERSION.SDK_INT >= 31) Toggle("Colors from your wallpaper", "Use Android's dynamic colors instead of Melodify's palette", s.dynamicColor)
        }
        item {
            Group("Playback")
            Choice("Audio quality", listOf(2 to "High", 1 to "Normal", 0 to "Data saver"), s.audioQuality)
            Toggle("Even out volume", "Quieter playback for songs mastered louder than others", s.normalizeVolume)
            Toggle("Skip silence", "Skip silent parts at the start and end of songs (applies to the next song)", s.skipSilence)
            Toggle("Keep playing similar songs", "When a queue ends, continue with radio", s.autoplayRadio)
            Toggle("Resume where you left off", "Restore your queue when Melodify starts", s.resumeOnStart)
            Item("Equalizer", "Bands, presets and bass boost", onClick = { nav.push(Route.Equalizer) })
        }
        item {
            Group("Storage")
            Choice("Song cache size", listOf(256 to "256 MB", 512 to "512 MB", 1024 to "1 GB", 2048 to "2 GB"), s.cacheSizeMb)
            Item("Clear song cache", "$cacheMb MB used. Takes effect on the next app start for the size.", onClick = {
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { PlaybackService.mediaCache(ctx, s.cacheSizeMb.value).keys.toList().forEach { k -> PlaybackService.mediaCache(ctx, s.cacheSizeMb.value).removeResource(k) } } }
                    cacheMb = PlaybackService.cacheBytes() / (1024 * 1024)
                    Toast.makeText(ctx, "Song cache cleared", Toast.LENGTH_SHORT).show()
                }
            })
            Item("Clear artwork cache", null, onClick = {
                scope.launch { withContext(Dispatchers.IO) { ctx.cacheDir.resolve("artwork").deleteRecursively() }; Toast.makeText(ctx, "Artwork cache cleared", Toast.LENGTH_SHORT).show() }
            })
        }
        item {
            Group("Content")
            Choice("Region", listOf("IN" to "India", "US" to "United States", "GB" to "United Kingdom", "CA" to "Canada", "AU" to "Australia", "AE" to "United Arab Emirates", "SG" to "Singapore"), s.contentRegion)
        }
        item {
            Group("Privacy")
            Toggle("Save search history", null, s.searchHistoryEnabled)
            Item("Clear search history", onClick = { app.library.clearSearches(); Toast.makeText(ctx, "Search history cleared", Toast.LENGTH_SHORT).show() })
            Toggle("Save listening history", "Used for Recently played and your stats", s.listeningHistoryEnabled)
            Item("Clear listening history", onClick = { app.library.clearHistory(); Toast.makeText(ctx, "Listening history cleared", Toast.LENGTH_SHORT).show() })
        }
        item {
            Group("Transfer defaults")
            Toggle("Include liked songs", null, s.importLiked)
            Toggle("Select all playlists", null, s.importAllPlaylists)
            Toggle("Accept uncertain matches", "Off means you check each one (recommended)", s.autoAcceptPossible)
            Choice("Remind me to re-sync from Spotify", listOf(0 to "Off", 1 to "Every day", 7 to "Every week", 30 to "Every month"), s.scheduledSyncDays)
            Item("Compare Spotify and Melodify", "See which liked songs are missing", onClick = { nav.push(Route.Compare) })
            Item("Transfer history", onClick = { nav.push(Route.TransferHistory) })
        }
        item {
            Group("Backup")
            Item("Back up Melodify", "Liked songs, playlists, history and settings in one file", onClick = {
                backup.launch("Melodify-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".zip")
            })
            Item("Restore a backup", "Replaces your current library", onClick = { restore.launch(arrayOf("application/zip", "*/*")) })
        }
        item {
            Group("About")
            Item("Help and troubleshooting", onClick = { nav.push(Route.Help) })
            Item("About Melodify", "Version ${BuildConfig.VERSION_NAME}", onClick = { nav.push(Route.About) })
        }
    }

    confirmRestore?.let { uri ->
        AlertDialog(
            onDismissRequest = { confirmRestore = null },
            title = { Text("Restore this backup?") },
            text = { Text("Your current library and settings are replaced. Melodify restarts afterwards.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmRestore = null
                    scope.launch {
                        val r = runCatching { withContext(Dispatchers.IO) { ctx.contentResolver.openInputStream(uri)!!.use { LibraryBackup.restore(ctx, app.database, it) } } }
                        if (r.isSuccess) {
                            ctx.packageManager.getLaunchIntentForPackage(ctx.packageName)?.let { ctx.startActivity(Intent.makeRestartActivityTask(it.component)) }
                            Runtime.getRuntime().exit(0)
                        } else Toast.makeText(ctx, r.exceptionOrNull()?.message ?: "Restore failed", Toast.LENGTH_LONG).show()
                    }
                }) { Text("Restore") }
            },
            dismissButton = { TextButton(onClick = { confirmRestore = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun ServicesScreen() {
    val nav = LocalNavigator.current
    var token by remember { mutableStateOf(SpotifySession.token) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { TopBar("Connected services", onBack = nav::back) }
        item {
            ServiceCard(Icons.Rounded.MusicNote, "Spotify", if (token != null) "Connected" + (SpotifySession.username?.let { " as $it" } ?: "") + if (SpotifySession.viaMeld) " (Meld's login)" else "" else "Not connected",
                "Used only to read your liked songs and playlists for transfers. The login lives in memory and ends when Melodify closes.", token != null) {
                if (token != null) OutlinedButton(onClick = { SpotifySession.signOut(); token = null }) { Text("Disconnect") }
                else OutlinedButton(onClick = { nav.selectTab(Route.Transfer) }) { Text("Connect in Transfer") }
            }
            ServiceCard(Icons.Rounded.CloudSync, "YouTube Music", "Catalog", "Search, browsing and playback use YouTube Music's public catalog. No Google account is used or needed.", true)
            ServiceCard(Icons.Rounded.Link, "Meld", "Backup files", "Import from and export to Meld through its backup files (Transfer tab).", true)
            ServiceCard(Icons.Rounded.Info, "LRCLIB", "Lyrics", "Free, public lyrics database. Only the song title, artist, album and length are sent.", true)
        }
        item {
            Text("NOT AVAILABLE", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = Space.gutter, top = Space.xl))
            listOf("Apple Music" to "Needs a paid Apple developer account.", "Deezer" to "Not accepting new developer apps.", "Amazon Music" to "Invite-only API.",
                "TIDAL" to "Not sold in every country, including India.", "Qobuz" to "No access for new apps.", "SoundCloud" to "Restricted API access.").forEach { (n, why) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Lock, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(Space.md))
                    Column { Text(n, style = MaterialTheme.typography.titleSmall); Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
}

@Composable
private fun ServiceCard(icon: androidx.compose.ui.graphics.vector.ImageVector, name: String, status: String, text: String, ok: Boolean, action: @Composable () -> Unit = {}) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth().padding(horizontal = Space.gutter, vertical = 5.dp)) {
        Column(Modifier.padding(Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Space.md))
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleMedium)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (ok) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(14.dp), tint = LocalExtra.current.success)
                        Text(" $status", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                action()
            }
            Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = Space.sm))
        }
    }
}

private val faq = listOf(
    "A song won't play" to "YouTube sometimes refuses a stream for a moment. Melodify fetches a fresh link once automatically; if it still fails, skip the song and try again later. Check that you're online.",
    "Spotify login says \"Oops, something went wrong\"" to "On the login page, tap \"Try the computer version of the page\". Or log in to Spotify inside Meld, make a Meld backup, and choose it in Transfer: Melodify reuses that login.",
    "Some songs were not transferred" to "Open the transfer report and tap \"Retry songs not found\" for a broader search. Songs that aren't on YouTube Music can't be added. The report lists every song and why.",
    "A transfer stopped halfway" to "Start it again from the Transfer tab. Songs already found are remembered, so it continues quickly from where it stopped.",
    "Playback stops when the screen is off" to "Some phones (Xiaomi, Redmi, POCO, Oppo, Vivo, Realme, OnePlus) close background apps. Set Melodify's battery usage to \"No restrictions\", and on Xiaomi turn on Autostart.",
    "Lyrics are missing or out of sync" to "Lyrics come from LRCLIB, a community database. Some songs aren't there yet, and live or alternate versions may not line up.",
    "The equalizer does nothing" to "Play a song first: the equalizer attaches to Melodify's player. Some phones' own audio effects can override it.",
    "Where is my data?" to "Your library, history and settings stay on your phone. Use Settings → Back up Melodify to keep a copy, for example before changing phones.",
)

@Composable
fun HelpScreen() {
    val nav = LocalNavigator.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { TopBar("Help", onBack = nav::back) }
        items(faq) { (q, a) ->
            var open by remember { mutableStateOf(false) }
            Column(Modifier.fillMaxWidth().clickable { open = !open }.animateContentSize().padding(horizontal = Space.gutter, vertical = 14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.HelpOutline, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(Space.md))
                    Text(q, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.ExpandMore, null)
                }
                if (open) Text(a, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 40.dp, top = Space.sm))
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        }
    }
}

@Composable
fun AboutScreen() {
    val nav = LocalNavigator.current
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 48.dp)) {
        item { TopBar("About", onBack = nav::back) }
        item {
            Column(Modifier.padding(horizontal = Space.gutter)) {
                Text("Melodify", style = MaterialTheme.typography.displaySmall)
                Text("Version ${BuildConfig.VERSION_NAME}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(Space.lg))
                Text("A music player that streams YouTube Music's catalog, keeps your library on your phone, and brings your Spotify library over in one step.",
                    style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.size(Space.lg))
                Text("License", style = MaterialTheme.typography.titleMedium)
                Text("GPL-3.0. Melodify is free software; you can share and change it under the terms of the GNU General Public License version 3.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(Space.lg))
                Text("Built with", style = MaterialTheme.typography.titleMedium)
                listOf("InnerTubeX (GPL-3.0): YouTube Music streams", "AndroidX Media3 (Apache 2.0): playback", "Jetpack Compose and Material 3 (Apache 2.0)",
                    "Coil (Apache 2.0): artwork", "Ktor and kotlinx (Apache 2.0)", "LRCLIB: lyrics",
                    "Meld and Metrolist (GPL-3.0): reference for the Spotify web player client and the Meld backup format").forEach {
                    Text("• $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(Space.lg))
                Text("Melodify is not affiliated with Spotify, YouTube, Google or the Meld developers.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
