package app.wakala.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.unit.dp
import app.wakala.Api
import app.wakala.Payment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentsScreen(api: Api, modifier: Modifier) {
    var list by remember { mutableStateOf<List<Payment>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    suspend fun load() {
        try {
            list = api.payments()
            error = null
        } catch (e: Exception) {
            error = e.message
        }
    }

    LaunchedEffect(Unit) {
        while (true) {
            load()
            delay(10_000)
        }
    }

    Column(modifier.fillMaxSize()) {
        TopAppBar(title = { Text("M-Pesa") })
        ErrorBanner(error)
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = { scope.launch { refreshing = true; load(); refreshing = false } },
            modifier = Modifier.fillMaxSize(),
        ) {
            if (list.isEmpty()) {
                EmptyState("No payments yet", "Payments your agents request or send, after you approve them, are listed here with their M-Pesa result.")
            } else {
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(list, key = { it.id }) { p -> PaymentCard(p) }
                }
            }
        }
    }
}

@Composable
private fun PaymentCard(p: Payment) {
    val amount = "KES " + NumberFormat.getIntegerInstance().format(p.amount)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (p.kind == "collect") "Request from ${p.phone}" else "Sent to ${p.phone}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    (if (p.kind == "collect") "+" else "−") + amount,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            if (!p.reason.isNullOrBlank()) Text(p.reason, style = MaterialTheme.typography.bodyMedium)
            Text(
                buildString {
                    append(
                        when (p.status) {
                            "success" -> "Completed"
                            "failed" -> "Failed"
                            else -> "Waiting for M-Pesa"
                        },
                    )
                    if (!p.receipt.isNullOrBlank()) append(" · ${p.receipt}")
                    if (p.status == "failed" && !p.resultDesc.isNullOrBlank()) append(" · ${p.resultDesc}")
                    append(" · ${shortTime(p.createdAt)}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = when (p.status) {
                    "failed" -> MaterialTheme.colorScheme.error
                    "success" -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}
