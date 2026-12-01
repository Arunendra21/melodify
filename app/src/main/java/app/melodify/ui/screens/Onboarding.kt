package app.melodify.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.melodify.ui.theme.Brand
import app.melodify.ui.theme.Space
import kotlinx.coroutines.launch

private data class Page(val icon: ImageVector, val title: String, val text: String)

private val pages = listOf(
    Page(Icons.Rounded.GraphicEq, "Welcome to Melodify", "Stream YouTube Music's whole catalog with a cleaner player, synced lyrics and an equalizer. No account needed."),
    Page(Icons.Rounded.LibraryMusic, "Your library, on your phone", "Like songs, build playlists, follow artists. Everything is saved on your device, and you can back it up any time."),
    Page(Icons.Rounded.SwapHoriz, "Bring your Spotify music", "Move liked songs and playlists over in one step. Songs are matched carefully and you check the uncertain ones."),
)

/** First-run introduction. [onFinish] gets true when the user wants to start with a Spotify transfer. */
@Composable
fun OnboardingScreen(onFinish: (startTransfer: Boolean) -> Unit) {
    val pager = rememberPagerState { pages.size }
    val scope = rememberCoroutineScope()
    var transfer = false
    val notify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { onFinish(transfer) }
    fun finish(t: Boolean) {
        transfer = t
        if (Build.VERSION.SDK_INT >= 33) notify.launch(Manifest.permission.POST_NOTIFICATIONS) else onFinish(t)
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Brand.IrisDeep.copy(alpha = 0.55f), MaterialTheme.colorScheme.background, MaterialTheme.colorScheme.background)))) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(Space.xl)) {
            Row(Modifier.fillMaxWidth()) {
                Text("MELODIFY", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.weight(1f))
                TextButton(onClick = { finish(false) }) { Text("Skip") }
            }
            HorizontalPager(pager, Modifier.weight(1f)) { i ->
                val p = pages[i]
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Box(Modifier.size(140.dp).background(Brush.linearGradient(listOf(Brand.Iris, Brand.Coral)), CircleShape), contentAlignment = Alignment.Center) {
                        Icon(p.icon, null, Modifier.size(64.dp), tint = Color.White)
                    }
                    Spacer(Modifier.height(Space.xxl))
                    Text(p.title, style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(Space.md))
                    Text(p.text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = Space.lg), horizontalArrangement = Arrangement.Center) {
                pages.indices.forEach { i ->
                    Box(Modifier.padding(4.dp).size(if (pager.currentPage == i) 22.dp else 8.dp, 8.dp)
                        .background(if (pager.currentPage == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape))
                }
            }
            if (pager.currentPage < pages.lastIndex) {
                Button(onClick = { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Next") }
            } else {
                Button(onClick = { finish(true) }, modifier = Modifier.fillMaxWidth().height(52.dp)) { Text("Bring my Spotify music") }
                TextButton(onClick = { finish(false) }, modifier = Modifier.fillMaxWidth()) { Text("Start listening") }
            }
            Spacer(Modifier.width(1.dp))
        }
    }
}
