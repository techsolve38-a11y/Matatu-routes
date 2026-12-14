package app.wakala

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.wakala.ui.AgentsScreen
import app.wakala.ui.ChatScreen
import app.wakala.ui.InboxScreen
import app.wakala.ui.PaymentsScreen
import app.wakala.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val prefs = Prefs(applicationContext)
        val api = Api(prefs)
        setContent { WakalaTheme { WakalaApp(prefs, api) } }
    }
}

private val Green = Color(0xFF0F6E56)

@Composable
fun WakalaTheme(content: @Composable () -> Unit) {
    val colors = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF5DCAA5), secondary = Color(0xFF9FE1CB))
    } else {
        lightColorScheme(primary = Green, secondary = Color(0xFF1D9E75), primaryContainer = Color(0xFFD7F2E8))
    }
    MaterialTheme(colorScheme = colors, content = content)
}

enum class Tab(val label: String) { Agents("Agents"), Inbox("Inbox"), Payments("M-Pesa"), Settings("Settings") }

@Composable
fun WakalaApp(prefs: Prefs, api: Api) {
    var tab by rememberSaveable { mutableStateOf(if (prefs.isSetUp) Tab.Agents else Tab.Settings) }
    var openAgent by remember { mutableStateOf<Agent?>(null) }

    val agent = openAgent
    if (agent != null) {
        BackHandler { openAgent = null }
        ChatScreen(api = api, agent = agent, onBack = { openAgent = null })
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { t ->
                    NavigationBarItem(
                        selected = tab == t,
                        onClick = { tab = t },
                        icon = {
                            Icon(
                                when (t) {
                                    Tab.Agents -> Icons.Filled.SmartToy
                                    Tab.Inbox -> Icons.Filled.Inbox
                                    Tab.Payments -> Icons.Filled.Payments
                                    Tab.Settings -> Icons.Filled.Settings
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text(t.label) },
                    )
                }
            }
        },
    ) { padding ->
        val m = Modifier.padding(padding)
        when (tab) {
            Tab.Agents -> AgentsScreen(api, m, onOpen = { openAgent = it })
            Tab.Inbox -> InboxScreen(api, m)
            Tab.Payments -> PaymentsScreen(api, m)
            Tab.Settings -> SettingsScreen(prefs, api, m, onSaved = { tab = Tab.Agents })
        }
    }
}
