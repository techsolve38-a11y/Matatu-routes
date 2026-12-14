package app.wakala.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import app.wakala.Agent
import app.wakala.Api
import app.wakala.ChatItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(api: Api, agent: Agent, onBack: () -> Unit) {
    var current by remember { mutableStateOf(agent) }
    var items by remember { mutableStateOf<List<ChatItem>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var input by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var deciding by remember { mutableStateOf(setOf<String>()) }
    var menu by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) } // "reset" | "delete"
    var pollFast by remember { mutableStateOf(0) } // bump to poll quickly for a while
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()

    suspend fun load() {
        try {
            val s = api.chat(current.id)
            items = s.items
            busy = s.busy
            error = null
        } catch (e: Exception) {
            error = e.message
        }
    }

    LaunchedEffect(current.id, pollFast) {
        var quickPolls = if (pollFast > 0) 10 else 0
        while (true) {
            load()
            val fast = busy || quickPolls > 0
            if (quickPolls > 0) quickPolls--
            delay(if (fast) 1500 else 5000)
        }
    }

    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) listState.animateScrollToItem(items.size - 1)
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || sending) return
        sending = true
        scope.launch {
            try {
                api.send(current.id, text)
                input = ""
                busy = true
                pollFast++
            } catch (e: Exception) {
                error = e.message
            }
            sending = false
        }
    }

    fun decide(actionId: String, approve: Boolean) {
        deciding = deciding + actionId
        scope.launch {
            try {
                api.decide(actionId, approve)
                busy = true
                pollFast++
            } catch (e: Exception) {
                error = e.message
            }
            delay(500)
            load()
            deciding = deciding - actionId
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                title = {
                    Column {
                        Text(current.name)
                        if (busy) Text("working…", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                },
                actions = {
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Edit agent") }, onClick = { menu = false; editing = true })
                            DropdownMenuItem(text = { Text("Clear conversation") }, onClick = { menu = false; confirm = "reset" })
                            DropdownMenuItem(text = { Text("Delete agent") }, onClick = { menu = false; confirm = "delete" })
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().imePadding()) {
            ErrorBanner(error)
            Box(Modifier.weight(1f)) {
                if (items.isEmpty()) {
                    EmptyState(
                        "Hi, I'm ${current.name}",
                        "Ask me to do something, like \"Find the cheapest flight to Mombasa on Friday\" or \"Remind Wanjiku by SMS that rent is due\". I'll ask you before I send anything or move money.",
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(items, key = { it.id }) { item ->
                            when (item.kind) {
                                "user" -> Bubble(item.text, mine = true)
                                "assistant" -> Bubble(item.text, mine = false)
                                "action" -> ActionCard(item, deciding.contains(item.actionId), ::decide)
                                else -> Notice(item.text)
                            }
                        }
                        if (busy) item { Thinking() }
                    }
                }
            }
            HorizontalDivider()
            Row(
                Modifier.fillMaxWidth().padding(8.dp).navigationBarsPadding(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("Message ${current.name}") },
                    modifier = Modifier.weight(1f),
                    maxLines = 5,
                    shape = RoundedCornerShape(24.dp),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = ::send, enabled = input.isNotBlank() && !sending) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }

    if (editing) {
        AgentDialog(
            title = "Edit agent",
            initialName = current.name,
            initialInstructions = current.instructions,
            confirmLabel = "Save",
            onDismiss = { editing = false },
            onConfirm = { name, instructions ->
                scope.launch {
                    try {
                        api.updateAgent(current.id, name, instructions)
                        current = current.copy(name = name, instructions = instructions)
                        editing = false
                    } catch (e: Exception) {
                        error = e.message
                    }
                }
            },
        )
    }

    confirm?.let { what ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(if (what == "reset") "Clear conversation?" else "Delete ${current.name}?") },
            text = {
                Text(
                    if (what == "reset") "The agent forgets this conversation. Anything waiting for approval is cancelled."
                    else "The agent and its conversation are deleted. This can't be undone.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirm = null
                    scope.launch {
                        try {
                            if (what == "reset") {
                                api.resetAgent(current.id)
                                load()
                            } else {
                                api.deleteAgent(current.id)
                                onBack()
                            }
                        } catch (e: Exception) {
                            error = e.message
                        }
                    }
                }) { Text(if (what == "reset") "Clear" else "Delete") }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Bubble(text: String, mine: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
        Surface(
            color = if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            contentColor = if (mine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(
                topStart = 18.dp, topEnd = 18.dp,
                bottomStart = if (mine) 18.dp else 4.dp, bottomEnd = if (mine) 4.dp else 18.dp,
            ),
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            SelectionContainer {
                Text(text, Modifier.padding(horizontal = 14.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun ActionCard(item: ChatItem, deciding: Boolean, onDecide: (String, Boolean) -> Unit) {
    val status = item.actionStatus ?: "pending"
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Shield, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    when (status) {
                        "pending" -> "Needs your approval"
                        "approved" -> "Approved, running…"
                        "done" -> "Done"
                        "failed" -> "Approved, but it failed"
                        "declined" -> "Declined"
                        else -> status
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = when (status) {
                        "failed" -> MaterialTheme.colorScheme.error
                        "declined" -> MaterialTheme.colorScheme.onSurfaceVariant
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
            }
            Text(item.text, style = MaterialTheme.typography.bodyMedium)
            if (status == "failed" && !item.actionResult.isNullOrBlank()) {
                Text(item.actionResult, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (status == "pending" && item.actionId != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onDecide(item.actionId, true) }, enabled = !deciding) { Text("Approve") }
                    OutlinedButton(onClick = { onDecide(item.actionId, false) }, enabled = !deciding) { Text("Decline") }
                }
            }
        }
    }
}

@Composable
private fun Notice(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp),
    )
}

@Composable
private fun Thinking() {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        Text("Working on it…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
