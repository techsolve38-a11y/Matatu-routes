package app.wakala.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.wakala.Api
import app.wakala.Email
import app.wakala.InboxItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val filters = listOf("all" to "All", "sms" to "SMS", "whatsapp" to "WhatsApp", "mpesa" to "M-Pesa", "email" to "Email")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(api: Api, modifier: Modifier) {
    var filter by remember { mutableStateOf("all") }
    var items by remember { mutableStateOf<List<InboxItem>>(emptyList()) }
    var emails by remember { mutableStateOf<List<Email>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        try {
            if (filter == "email") emails = api.emails() else items = api.inbox()
            error = null
        } catch (e: Exception) {
            error = e.message
        }
    }

    LaunchedEffect(filter) {
        while (true) {
            load()
            delay(if (filter == "email") 60_000 else 10_000)
        }
    }

    Column(modifier.fillMaxSize()) {
        TopAppBar(title = { Text("Inbox") })
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            filters.forEach { (key, label) ->
                FilterChip(selected = filter == key, onClick = { filter = key }, label = { Text(label) })
            }
        }
        ErrorBanner(error)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
            modifier = Modifier.fillMaxSize(),
        ) {
            if (filter == "email") {
                if (emails.isEmpty()) {
                    EmptyState("No emails", "Emails sent to your agent's address show up here, if email reading is set up on the server.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(emails, key = { it.uid }) { e ->
                            MessageCard("email", e.from, e.subject, e.preview, shortTime(e.date), unread = false)
                        }
                    }
                }
            } else {
                val shown = if (filter == "all") items else items.filter { it.channel == filter }
                if (shown.isEmpty()) {
                    EmptyState("Nothing here yet", "SMS and WhatsApp messages people send your agent, and M-Pesa results, appear here. Your agents can read them too.")
                } else {
                    LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(shown, key = { it.id }) { m ->
                            MessageCard(m.channel, m.from ?: "", m.subject, m.body, shortTime(m.createdAt), unread = m.isRead == 0)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageCard(channel: String, from: String, subject: String?, body: String, time: String, unread: Boolean) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AssistChip(onClick = {}, label = {
                    Text(
                        when (channel) {
                            "sms" -> "SMS"; "whatsapp" -> "WhatsApp"; "mpesa" -> "M-Pesa"; "email" -> "Email"; else -> channel
                        },
                    )
                })
                Spacer(Modifier.width(8.dp))
                Text(
                    from,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!subject.isNullOrBlank()) Text(subject, style = MaterialTheme.typography.titleSmall)
            Text(body, style = MaterialTheme.typography.bodyMedium, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
    }
}
