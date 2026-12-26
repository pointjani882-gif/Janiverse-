package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.system.formatBytes
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.components.GlassCard
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.statusColorFor
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// --- MODULE 04: WEB HOSTING ---
@Composable
fun WebHostingScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val allItems by vm.managedItems.collectAsStateWithLifecycle()
    val probeOut by vm.apiTestOutput.collectAsStateWithLifecycle()
    val sites = remember(allItems) { allItems.filter { it.itemType == "SITE" } }
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.WEB_HOSTING.code,
            title = ModuleScreen.WEB_HOSTING.title,
            subtitle = "Domains, Caddy/HTTPS & reachability probes",
            onBack = onBack,
            actions = {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Add site", tint = HoloCyan)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (sites.isEmpty()) {
                item {
                    GlassCard(accentColor = HoloCyan) {
                        Text("No websites registered yet.", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text("Add your self-hosted static site or backend domain to track uptime and export Caddy HTTPS configs.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = { showAdd = true }) { Text("+ Register Website") }
                    }
                }
            }
            items(sites, key = { it.id }) { site ->
                GlassCard(accentColor = HoloCyan) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Language, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(site.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("${site.subtitle} • ${site.targetNode}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        IconButton(onClick = {
                            val caddy = "${site.name} {\n    encode gzip zstd\n    reverse_proxy api:8000\n}\n"
                            vm.saveNoteToCloud("/scripts", "${site.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.Caddyfile", caddy, isPrivate = true)
                        }) {
                            Icon(Icons.Default.Save, contentDescription = "Save Caddyfile to Cloud", tint = HoloBlue, modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { vm.testEndpointUrl(site.name) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Probe site", tint = StatusOnline)
                        }
                        IconButton(onClick = { vm.deleteManagedItem(site) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete site", tint = TextMuted, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
            if (probeOut.isNotBlank()) {
                item {
                    GlassCard(accentColor = HoloBlue) {
                        Text("LAST PROBE RESULT", style = MaterialTheme.typography.labelSmall, color = HoloBlue)
                        Spacer(Modifier.height(4.dp))
                        Text(probeOut, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    }
                }
            }
        }
    }

    if (showAdd) {
        var domain by remember { mutableStateOf("") }
        var kind by remember { mutableStateOf("Static / HTTPS via Caddy") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Register Website") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = domain, onValueChange = { domain = it }, label = { Text("Domain or URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = kind, onValueChange = { kind = it }, label = { Text("Type (Static / FastAPI / Docker)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addManagedItem("SITE", domain, kind, "NODE_B")
                    showAdd = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// --- MODULE 06: APPLICATION CENTER ---
@Composable
fun AppCenterScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val allItems by vm.managedItems.collectAsStateWithLifecycle()
    val serverState by vm.serverState.collectAsStateWithLifecycle()
    val apps = remember(allItems) { allItems.filter { it.itemType == "APP" } }
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.APPLICATIONS.code,
            title = ModuleScreen.APPLICATIONS.title,
            subtitle = "Manage Node A services & app deployments",
            onBack = onBack,
            accent = StatusOnline,
            actions = {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Register app", tint = StatusOnline)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(accentColor = if (serverState.isRunning) StatusOnline else StatusWarning) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Embedded Node A REST Service", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("Port ${serverState.port} • ${serverState.requestCount} requests served", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Switch(checked = serverState.isRunning, onCheckedChange = { vm.toggleLocalServer(it) })
                    }
                }
            }
            items(apps, key = { it.id }) { app ->
                val effectiveStatus = if (app.name.contains("HTTP API")) {
                    if (serverState.isRunning) "ACTIVE" else "STOPPED"
                } else app.status
                GlassCard(accentColor = statusColorFor(effectiveStatus)) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(app.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(app.subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Text(app.configText, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        StatusPill(label = effectiveStatus, color = statusColorFor(effectiveStatus))
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Register Application") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("App name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Runtime / description") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addManagedItem("APP", name, desc, "NODE_A", "custom-service")
                    showAdd = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// --- MODULE 07: AUTOMATION ENGINE ---
@Composable
fun AutomationScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val tasks by vm.automations.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.AUTOMATION.code,
            title = ModuleScreen.AUTOMATION.title,
            subtitle = "Real executable local workflows & history",
            onBack = onBack,
            accent = StatusWarning,
            actions = {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Create automation", tint = StatusWarning)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(tasks, key = { it.id }) { task ->
                val lastStr = task.lastRunAt?.let { SimpleDateFormat("dd MMM HH:mm:ss", Locale.US).format(Date(it)) } ?: "Never run"
                GlassCard(accentColor = if (task.isEnabled) StatusWarning else TextMuted) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(task.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(task.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Switch(checked = task.isEnabled, onCheckedChange = { vm.toggleAutomation(task) })
                    }
                    Spacer(Modifier.height(6.dp))
                    Text("Action: ${task.actionType} • Runs: ${task.runCount} • Last: $lastStr", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text("Status: ${task.lastStatus}", style = MaterialTheme.typography.labelSmall, color = statusColorFor(task.lastStatus))
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { vm.runAutomation(task) },
                            colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Run Now")
                        }
                        IconButton(onClick = { vm.deleteAutomation(task) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete workflow", tint = TextMuted)
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var action by remember { mutableStateOf("BACKUP_DB") }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New Local Automation") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Workflow name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("BACKUP_DB", "PING_NODES", "CLEAN_CACHE").forEach { opt ->
                            FilterChip(selected = action == opt, onClick = { action = opt }, label = { Text(opt.substringBefore("_"), style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.createAutomation(name, desc, action)
                    showAdd = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

// --- MODULE 08: COMMUNICATION CENTER ---
@Composable
fun CommunicationScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val messages by vm.commMessages.collectAsStateWithLifecycle()
    val cloudFiles by vm.cloudFiles.collectAsStateWithLifecycle()
    var body by remember { mutableStateOf("") }
    var channelFilter by remember { mutableStateOf("ALL") }
    var selectedAttachment by remember { mutableStateOf<String?>(null) }
    var showAttachPicker by remember { mutableStateOf(false) }

    val visible = remember(messages, channelFilter) {
        if (channelFilter == "ALL") messages else messages.filter { it.channel == channelFilter }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.COMMUNICATION.code,
            title = ModuleScreen.COMMUNICATION.title,
            subtitle = "Local admin log, events & LAN messages",
            onBack = onBack
        )
        GlassCard(modifier = Modifier.padding(horizontal = 14.dp), accentColor = StatusWarning) {
            Text(
                "Note: Messages are stored in your local SQLite DB. Distant offline communication requires an active network, VPS relay, or physical transfer.",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(listOf("ALL", "LOCAL_ADMIN", "NODE_EVENTS", "ALERTS")) { ch ->
                FilterChip(
                    selected = channelFilter == ch,
                    onClick = { channelFilter = ch },
                    label = { Text(ch, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(visible, key = { it.id }) { m ->
                val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(m.timestamp))
                GlassCard(accentColor = if (m.isSystem) HoloCyan else HoloBlue) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${m.sender} • ${m.channel}", style = MaterialTheme.typography.labelSmall, color = if (m.isSystem) HoloCyan else HoloBlue)
                        Text(ts, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(m.body, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                    m.attachmentName?.let { att ->
                        Spacer(Modifier.height(4.dp))
                        StatusPill(label = "Vault file: $att", color = StatusOnline)
                    }
                }
            }
        }
        selectedAttachment?.let { att ->
            Row(modifier = Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(label = "Attached: $att", color = StatusOnline)
                TextButton(onClick = { selectedAttachment = null }) { Text("Remove") }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { showAttachPicker = true }) {
                Icon(Icons.Default.AttachFile, contentDescription = "Attach file from Cloud Vault", tint = HoloBlue)
            }
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                placeholder = { Text("Post local admin note or event...") },
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = {
                val targetChannel = if (channelFilter == "ALL") "LOCAL_ADMIN" else channelFilter
                vm.sendCommMessage(targetChannel, body, selectedAttachment)
                body = ""
                selectedAttachment = null
            }) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send", tint = HoloCyan)
            }
        }
    }

    if (showAttachPicker) {
        val vaultFiles = cloudFiles.filter { !it.isFolder }
        AlertDialog(
            onDismissRequest = { showAttachPicker = false },
            title = { Text("Attach from Own Cloud Vault") },
            text = {
                if (vaultFiles.isEmpty()) {
                    Text("Your Personal Cloud Vault has no files yet.", style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.height(220.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(vaultFiles, key = { it.id }) { f ->
                            TextButton(
                                onClick = {
                                    selectedAttachment = f.name
                                    showAttachPicker = false
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("${f.name} (${formatBytes(f.sizeBytes)})", modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAttachPicker = false }) { Text("Close") } }
        )
    }
}

// --- MODULE 09: MEDIA CENTER ---
@Composable
fun MediaCenterScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val allFiles by vm.cloudFiles.collectAsStateWithLifecycle()
    val mediaFiles = remember(allFiles) {
        allFiles.filter { !it.isFolder && (it.mimeType.startsWith("image/") || it.mimeType.startsWith("video/") || it.mimeType.startsWith("audio/")) }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { vm.importFileToCloud(it, "/media") }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.MEDIA.code,
            title = ModuleScreen.MEDIA.title,
            subtitle = "Photos, videos & audio inside your Cloud Vault",
            onBack = onBack,
            accent = HoloBlue,
            actions = {
                IconButton(onClick = {
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                }) {
                    Icon(Icons.Default.Add, contentDescription = "Add media", tint = HoloCyan)
                }
            }
        )
        if (mediaFiles.isEmpty()) {
            Column(modifier = Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.Center) {
                GlassCard(accentColor = HoloBlue) {
                    Text("No media stored in your Cloud Vault yet.", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("Uses the zero-permission Android Photo Picker to save photos/videos inside Janiverse.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    Spacer(Modifier.height(10.dp))
                    Button(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                    }) { Text("Import Photo / Video") }
                }
            }
        } else {
            LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(mediaFiles, key = { it.id }) { m ->
                    GlassCard(accentColor = HoloBlue) {
                        if (m.mimeType.startsWith("image/")) {
                            val file = remember(m.relativePath) { vm.repo.cloud.resolveSafeFile(m.relativePath) }
                            AsyncImage(
                                model = file,
                                contentDescription = m.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.height(8.dp))
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (m.mimeType.startsWith("video/")) Icons.Default.VideoFile else Icons.Default.AudioFile,
                                    contentDescription = m.mimeType,
                                    tint = HoloCyan,
                                    modifier = Modifier.size(30.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(m.mimeType, style = MaterialTheme.typography.labelSmall, color = HoloCyan)
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(m.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text("${formatBytes(m.sizeBytes)} • ${m.folder}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                            IconButton(onClick = {
                                vm.buildShareIntent(m)?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Open ${m.name}"))
                                }
                            }) {
                                Icon(Icons.Default.Share, contentDescription = "Open/Share media", tint = HoloCyan)
                            }
                        }
                    }
                }
            }
        }
    }
}
