package app.melodify

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.melodify.ui.MelodifyApp
import app.melodify.ui.Navigator
import app.melodify.ui.components.EmptyState
import app.melodify.ui.player.FullPlayer
import app.melodify.ui.player.MiniPlayer
import app.melodify.ui.theme.MelodifyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = App.get(this)
        app.player.connect()
        setContent {
            val mode by app.settings.themeMode.flow.collectAsStateWithLifecycle()
            val black by app.settings.pureBlack.flow.collectAsStateWithLifecycle()
            val dynamic by app.settings.dynamicColor.flow.collectAsStateWithLifecycle()
            MelodifyTheme(mode, black, dynamic) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val navigator = remember { Navigator() }
                    val playerState by app.player.state.collectAsStateWithLifecycle()
                    var playerOpen by rememberSaveable { mutableStateOf(false) }
                    Box(Modifier.fillMaxSize()) {
                        MelodifyApp(navigator, miniPlayer = { MiniPlayer(playerState) { playerOpen = true } }) { route ->
                            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                                Text(route.toString(), style = MaterialTheme.typography.headlineMedium)
                                EmptyState(Icons.Rounded.GraphicEq, "Melodify", "This screen is being built.")
                            }
                        }
                        FullPlayer(playerOpen, playerState, onClose = { playerOpen = false })
                    }
                }
            }
        }
    }
}
