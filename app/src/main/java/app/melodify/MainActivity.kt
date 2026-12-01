package app.melodify

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.melodify.ui.MelodifyApp
import app.melodify.ui.Navigator
import app.melodify.ui.components.EmptyState
import app.melodify.ui.theme.MelodifyTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val settings = App.get(this).settings
        App.get(this).player.connect()
        setContent {
            val mode by settings.themeMode.flow.collectAsStateWithLifecycle()
            val black by settings.pureBlack.flow.collectAsStateWithLifecycle()
            val dynamic by settings.dynamicColor.flow.collectAsStateWithLifecycle()
            MelodifyTheme(mode, black, dynamic) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val navigator = remember { Navigator() }
                    MelodifyApp(navigator) { route ->
                        Column(Modifier.fillMaxSize().statusBarsPadding()) {
                            Text(route.toString(), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.then(Modifier))
                            EmptyState(Icons.Rounded.GraphicEq, "Melodify", "This screen is being built.")
                        }
                    }
                }
            }
        }
    }
}
