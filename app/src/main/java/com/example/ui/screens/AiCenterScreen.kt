package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.JaniverseViewModel
import com.example.ui.components.GlassCard
import com.example.ui.components.HologramCoreOrb
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.GlassPanelElevated
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack

@Composable
fun AiCenterScreen(vm: JaniverseViewModel) {
    val messages by vm.chatMessages.collectAsStateWithLifecycle()
    val notes by vm.memoryNotes.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isProcessing by vm.isAiProcessing.collectAsStateWithLifecycle()
    val useExternal by vm.useExternalAi.collectAsStateWithLifecycle()
    val pendingAction by vm.pendingAction.collectAsStateWithLifecycle()

    var tabIndex by remember { mutableIntStateOf(0) }
    var prompt by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }
    var showAddMemory by remember { mutableStateOf(false) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && tabIndex == 0) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_center_screen")
    ) {
        // Header with Hologram AI Core Visualizer
        GlassCard(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            accentColor = if (isProcessing) HoloCrimson else HoloCyan,
            borderAlpha = 0.42f
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HologramCoreOrb(isProcessing = isProcessing, size = 76.dp)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("MOD 02 • AI CORE", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    StatusPill(
                        label = when {
                            isProcessing -> "PROCESSING..."
                            useExternal && settings.localAiEndpointUrl.isNotBlank() -> "CUSTOM ENDPOINT"
                            else -> "BUILT-IN LOCAL ENGINE"
                        },
                        color = if (isProcessing) HoloCrimson else if (useExternal) HoloBlue else StatusOnline
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = if (settings.localAiEndpointUrl.isBlank()) {
                            "Zero external AI connected. All data stays local."
                        } else {
                            "Endpoint: ${settings.localAiEndpointUrl}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
                IconButton(
                    onClick = { showSettings = true },
                    modifier = Modifier.testTag("ai_settings_button")
                ) {
                    Icon(Icons.Default.Settings, contentDescription = "AI Router Settings", tint = HoloCyan)
                }
                IconButton(
                    onClick = { showClearConfirm = true },
                    modifier = Modifier.testTag("ai_clear_button")
                ) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear Chat", tint = TextSecondary)
                }
            }
        }

        TabRow(
            selectedTabIndex = tabIndex,
            containerColor = VoidBlack,
            contentColor = HoloCyan
        ) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Assistant (${messages.size})") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Memory (${notes.size})") })
        }

        if (tabIndex == 0) {
            // Quick Admin Commands
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quick = listOf(
                    "system report",
                    "pending requests",
                    "api keys",
                    "cloud vps kya hai",
                    "database stats",
                    "list files",
                    "backup database",
                    "25 * 48",
                    "security logs"
                )
                items(quick) { cmd ->
                    FilterChip(
                        selected = false,
                        onClick = { vm.sendChat(cmd) },
                        label = { Text(cmd, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(messages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.9f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (isUser) HoloBlue.copy(alpha = 0.22f)
                                    else GlassPanelElevated.copy(alpha = 0.9f)
                                )
                                .border(
                                    1.dp,
                                    if (isUser) HoloBlue.copy(alpha = 0.55f) else HoloCyan.copy(alpha = 0.28f),
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(12.dp)
                        ) {
                            Column {
                                Text(
                                    text = if (isUser) "ADMIN" else "JANIVERSE • ${msg.provider.uppercase()}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isUser) HoloBlue else HoloCyan
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = msg.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextPrimary
                                )
                                if (msg.citations.isNotBlank()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        text = "Sources: ${msg.citations}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusOnline
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Input Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(VoidBlack.copy(alpha = 0.95f))
                    .border(1.dp, BorderSubtle)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    placeholder = { Text("Ask Janiverse Admin...") },
                    singleLine = false,
                    maxLines = 3,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ai_prompt_input")
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val txt = prompt
                        prompt = ""
                        vm.sendChat(txt)
                    },
                    enabled = !isProcessing && prompt.isNotBlank(),
                    modifier = Modifier.testTag("ai_send_button")
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send command",
                        tint = if (prompt.isNotBlank()) HoloCyan else TextMuted
                    )
                }
            }
        } else {
            // AI Memory & Knowledge Base
            Column(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Local RAG Knowledge & Memory", style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                    Button(
                        onClick = { showAddMemory = true },
                        modifier = Modifier.testTag("add_memory_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Note")
                    }
                }
                Spacer(Modifier.height(10.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(notes, key = { it.id }) { note ->
                        GlassCard(accentColor = if (note.isPrivate) HoloCrimson else HoloBlue) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    if (note.isPrivate) {
                                        Icon(Icons.Default.Lock, contentDescription = "Private", tint = HoloCrimson, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(6.dp))
                                    }
                                    Text(note.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                }
                                IconButton(onClick = { vm.deleteMemoryNote(note) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete memory note", tint = TextMuted, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(note.content, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Spacer(Modifier.height(4.dp))
                            StatusPill(
                                label = "${note.category}${if (note.isPrivate) " • PRIVATE" else " • SHAREABLE"}",
                                color = if (note.isPrivate) HoloCrimson else HoloBlue
                            )
                        }
                    }
                }
            }
        }
    }

    // Tool Calling Confirmation Dialog
    pendingAction?.let { action ->
        AlertDialog(
            onDismissRequest = { vm.dismissProposedAction() },
            title = { Text(action.title, color = if (action.isDestructive) HoloCrimson else HoloCyan) },
            text = { Text(action.description) },
            confirmButton = {
                Button(
                    onClick = { vm.confirmProposedAction(action) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (action.isDestructive) HoloCrimson else HoloCyan,
                        contentColor = VoidBlack
                    )
                ) { Text("Execute Action") }
            },
            dismissButton = {
                TextButton(onClick = { vm.dismissProposedAction() }) { Text("Cancel") }
            }
        )
    }

    if (showSettings) {
        var url by remember(settings.localAiEndpointUrl) { mutableStateOf(settings.localAiEndpointUrl) }
        var model by remember(settings.localAiModel) { mutableStateOf(settings.localAiModel) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Hybrid AI Router Settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Default mode is 100% local (Built-in Janiverse Engine, zero external APIs). Optionally attach your own private Ollama / LM Studio / Termux FastAPI endpoint on LAN/Tailscale.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Use Custom Endpoint", style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = useExternal, onCheckedChange = { vm.setUseExternalAi(it) })
                    }
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Endpoint URL (e.g. http://192.168.1.10:11434)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model name (e.g. llama3.2)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    StatusPill(label = "Private files stay blocked from external URLs", color = StatusWarning)
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateLocalAiConfig(url, model)
                    showSettings = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showSettings = false }) { Text("Close") }
            }
        )
    }

    if (showAddMemory) {
        var title by remember { mutableStateOf("") }
        var content by remember { mutableStateOf("") }
        var isPrivate by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showAddMemory = false },
            title = { Text("Add Local Memory Note") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = content, onValueChange = { content = it }, label = { Text("Knowledge content") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isPrivate, onCheckedChange = { isPrivate = it })
                        Text("Private (block from external AI endpoints)", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addMemoryNote(title, content, "KNOWLEDGE", isPrivate)
                    showAddMemory = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddMemory = false }) { Text("Cancel") } }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Chat History?") },
            text = { Text("This deletes all messages from the local SQLite chat_messages table.") },
            confirmButton = {
                Button(
                    onClick = {
                        vm.clearChatHistory()
                        showClearConfirm = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCrimson)
                ) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") } }
        )
    }
}
