package app.melodify

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.melodify.ui.MelodifyApp
import app.melodify.ui.Navigator
import app.melodify.ui.Route
import app.melodify.ui.Screen
import app.melodify.ui.screens.OnboardingScreen
import app.melodify.ui.player.FullPlayer
import app.melodify.ui.player.MiniPlayer
import app.melodify.ui.theme.MelodifyTheme

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_OPEN = "open" }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getStringExtra(EXTRA_OPEN) == "transfer") openTransfer?.invoke()
    }

    private var openTransfer: (() -> Unit)? = null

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
                    val navigator = remember { Navigator(if (intent?.getStringExtra(EXTRA_OPEN) == "transfer") Route.Transfer else Route.Home) }
                    openTransfer = { navigator.selectTab(Route.Transfer) }
                    val playerState by app.player.state.collectAsStateWithLifecycle()
                    var playerOpen by rememberSaveable { mutableStateOf(false) }
                    val onboarded by app.settings.onboardingDone.flow.collectAsStateWithLifecycle()
                    if (!onboarded) {
                        OnboardingScreen { transfer ->
                            app.settings.onboardingDone.value = true
                            if (transfer) navigator.selectTab(Route.Transfer)
                        }
                        return@Surface
                    }
                    Box(Modifier.fillMaxSize()) {
                        MelodifyApp(navigator, miniPlayer = { MiniPlayer(playerState) { playerOpen = true } }) { route -> Screen(route) }
                        FullPlayer(playerOpen, playerState, onClose = { playerOpen = false },
                            onEqualizer = { playerOpen = false; navigator.push(Route.Equalizer) })
                    }
                }
            }
        }
    }
}
