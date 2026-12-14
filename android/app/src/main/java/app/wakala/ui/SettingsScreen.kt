package app.wakala.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.wakala.Api
import app.wakala.Prefs
import app.wakala.Status
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(prefs: Prefs, api: Api, modifier: Modifier, onSaved: () -> Unit) {
    var url by remember { mutableStateOf(prefs.serverUrl) }
    var token by remember { mutableStateOf(prefs.token) }
    var status by remember { mutableStateOf<Status?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var testing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val insecure = url.startsWith("http://") &&
        !Regex("^http://(localhost|127\\.|10\\.|192\\.168\\.|172\\.(1[6-9]|2\\d|3[01])\\.)").containsMatchIn(url)

    fun test() {
        prefs.serverUrl = url
        prefs.token = token
        testing = true
        scope.launch {
            try {
                status = api.status()
                message = null
            } catch (e: Exception) {
                status = null
                message = e.message
            }
            testing = false
        }
    }

    Column(modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Settings") })
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Connect the app to your Wakala server. You'll find the app token in the server's .env file (APP_TOKEN).",
                style = MaterialTheme.typography.bodyMedium,
            )
            OutlinedTextField(
                url, { url = it },
                label = { Text("Server address") },
                placeholder = { Text("https://wakala.example.com") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                modifier = Modifier.fillMaxWidth(),
            )
            if (insecure) {
                Text(
                    "This address isn't https, so your token and messages travel unencrypted. Use https for anything outside your home network.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            OutlinedTextField(
                token, { token = it },
                label = { Text("App token") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = ::test, enabled = url.isNotBlank() && token.isNotBlank() && !testing) {
                    Text(if (testing) "Testing…" else "Test connection")
                }
                Button(
                    onClick = { prefs.serverUrl = url; prefs.token = token; onSaved() },
                    enabled = url.isNotBlank() && token.isNotBlank(),
                ) { Text("Save") }
            }
            message?.let { ErrorBanner(it) }
            status?.let { s ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Connected. Working for ${s.owner}.", style = MaterialTheme.typography.titleSmall)
                        Text("Model: ${s.model}", style = MaterialTheme.typography.bodySmall)
                        val c = s.capabilities
                        listOf(
                            "SMS" to c.sms,
                            "WhatsApp" to c.whatsapp,
                            "Email sending" to c.emailSend,
                            "Email reading" to c.emailRead,
                            "M-Pesa payment requests" to c.mpesaCollect,
                            "M-Pesa sending money" to c.mpesaSend,
                        ).forEach { (name, on) ->
                            Text("${if (on) "✓" else "✗"}  $name${if (on) "" else " (not set up)"}", style = MaterialTheme.typography.bodyMedium)
                        }
                        Text("✓  Web search and code sandbox", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
