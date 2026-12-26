package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.db.ManagedItemEntity
import com.example.system.DeploymentScripts
import com.example.system.formatBytes
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.components.ExternalDriveCard
import com.example.ui.components.GlassCard
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.ServerControlConsoleCard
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

// --- MODULE 10: SECURITY CENTER ---
@Composable
fun SecurityCenterScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val logs by vm.auditLogs.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("ALL") }
    var showPinDialog by remember { mutableStateOf(false) }
    var showVaultPwDialog by remember { mutableStateOf(false) }

    val filtered = remember(logs, filter) {
        if (filter == "ALL") logs else logs.filter { it.category.equals(filter, ignoreCase = true) }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.SECURITY.code,
            title = ModuleScreen.SECURITY.title,
            subtitle = "Admin PIN, Bearer token & live audit logs",
            onBack = onBack,
            accent = HoloCrimson,
            actions = {
                IconButton(onClick = { vm.clearAuditLogs() }) {
                    Icon(Icons.Default.DeleteSweep, contentDescription = "Clear logs", tint = TextSecondary)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(accentColor = HoloCrimson, borderAlpha = 0.4f) {
                    Text("LOCAL ADMIN AUTH (SALTED SHA-256)", style = MaterialTheme.typography.titleSmall, color = HoloCrimson)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (settings.adminPinEnabled) "PIN Lock Active" else "PIN Lock Off", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { showPinDialog = true }) { Text(if (settings.adminPinEnabled) "Change PIN" else "Set PIN") }
                            if (settings.adminPinEnabled) {
                                TextButton(onClick = { vm.disableAdminPin() }) { Text("Disable") }
                            }
                        }
                    }
                }
            }
            item {
                GlassCard(accentColor = if (settings.vaultPasswordEnabled) StatusOnline else StatusWarning, borderAlpha = 0.4f) {
                    Text("VAULT RECOVERY PASSWORD (AES-256-GCM)", style = MaterialTheme.typography.titleSmall, color = if (settings.vaultPasswordEnabled) StatusOnline else StatusWarning)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (settings.vaultPasswordEnabled) "Active • Used to lock & recover encrypted .jnvault archives"
                        else "Not set yet • Set a password to export & recover data across uninstalls",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = { showVaultPwDialog = true },
                        modifier = Modifier.heightIn(min = 48.dp).testTag("security_vault_pw_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (settings.vaultPasswordEnabled) "Change Recovery Password" else "Set Recovery Password")
                    }
                }
            }
            item {
                GlassCard(accentColor = HoloCyan) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Require Bearer Token on Node A API", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                            Text("Applies to /api/status, /api/database, /api/logs", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        Switch(checked = settings.requireServerToken, onCheckedChange = { vm.toggleRequireToken(it) })
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (settings.serverBearerToken.isBlank()) "Not generated yet" else settings.serverBearerToken,
                        style = MaterialTheme.typography.labelSmall,
                        color = HoloCyan
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Janiverse Token", settings.serverBearerToken))
                            Toast.makeText(context, "Token copied", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        TextButton(onClick = { vm.regenerateBearerToken() }) { Text("Rotate Token") }
                    }
                }
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(listOf("ALL", "SECURITY", "SERVER", "DATABASE", "CLOUD", "AI", "BACKUP", "NETWORK")) { cat ->
                        FilterChip(selected = filter == cat, onClick = { filter = cat }, label = { Text(cat, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
            items(filtered, key = { it.id }) { log ->
                val ts = SimpleDateFormat("dd MMM HH:mm:ss", Locale.US).format(Date(log.timestamp))
                GlassCard(accentColor = statusColorFor(log.severity), borderAlpha = 0.28f) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${log.category}/${log.action}", style = MaterialTheme.typography.titleSmall, color = statusColorFor(log.severity))
                        Text(ts, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    }
                    Text("${log.actor} • ${log.details}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
            }
        }
    }

    if (showPinDialog) {
        var pin by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPinDialog = false },
            title = { Text("Set Local Admin PIN") },
            text = {
                OutlinedTextField(
                    value = pin,
                    onValueChange = { if (it.length <= 12) pin = it },
                    label = { Text("4–12 digit PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    vm.setAdminPin(pin)
                    showPinDialog = false
                }) { Text("Save PIN") }
            },
            dismissButton = { TextButton(onClick = { showPinDialog = false }) { Text("Cancel") } }
        )
    }

    if (showVaultPwDialog) {
        VaultRecoveryPasswordDialog(
            hasExisting = settings.vaultPasswordEnabled,
            onDismiss = { showVaultPwDialog = false },
            onSave = { current, next, cb -> vm.setOrChangeVaultPassword(current, next, cb) }
        )
    }
}

@Composable
private fun VaultRecoveryPasswordDialog(
    hasExisting: Boolean,
    onDismiss: () -> Unit,
    onSave: (String, String, (Boolean, String) -> Unit) -> Unit
) {
    var currentPw by remember { mutableStateOf("") }
    var newPw by remember { mutableStateOf("") }
    var confirmPw by remember { mutableStateOf("") }
    var feedback by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (hasExisting) "Change Vault Recovery Password" else "Set Vault Recovery Password") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Stored only as a salted SHA-256 hash inside the server. Older .jnvault files still unlock with the password used when exported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                if (hasExisting) {
                    OutlinedTextField(
                        value = currentPw,
                        onValueChange = { currentPw = it },
                        label = { Text("Current Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = newPw,
                    onValueChange = { newPw = it },
                    label = { Text("New Password (min 6 chars)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = confirmPw,
                    onValueChange = { confirmPw = it },
                    label = { Text("Confirm New Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (feedback.isNotBlank()) {
                    Text(feedback, style = MaterialTheme.typography.bodySmall, color = HoloCrimson)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (newPw != confirmPw) {
                        feedback = "New passwords do not match."
                    } else {
                        onSave(currentPw, newPw) { ok, msg ->
                            if (ok) onDismiss() else feedback = msg
                        }
                    }
                },
                modifier = Modifier.heightIn(min = 48.dp)
            ) { Text("Save Password") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

// --- MODULE 11: NETWORK CENTER ---
@Composable
fun NetworkCenterScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val probeOutput by vm.apiTestOutput.collectAsStateWithLifecycle()
    var probeUrl by remember { mutableStateOf("http://127.0.0.1:${settings.serverPort}/api/health") }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.NETWORK.code,
            title = ModuleScreen.NETWORK.title,
            subtitle = "Real device interfaces, IPv4/IPv6 & HTTP probe",
            onBack = onBack,
            actions = {
                IconButton(onClick = { vm.refreshStats() }) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh network", tint = HoloCyan)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(accentColor = if (telemetry.isOnline) StatusOnline else HoloCrimson) {
                    Text("Transport: ${telemetry.networkType}", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("Primary IPv4: ${telemetry.localIpv4}", style = MaterialTheme.typography.bodySmall, color = HoloCyan)
                    if (settings.publicGatewayUrl.isNotBlank()) {
                        Text("Public Gateway: ${settings.publicGatewayUrl}", style = MaterialTheme.typography.bodySmall, color = StatusOnline)
                    }
                    Text("Connectivity: ${if (telemetry.isOnline) "ACTIVE" else "OFFLINE"}", style = MaterialTheme.typography.labelSmall, color = if (telemetry.isOnline) StatusOnline else HoloCrimson)
                }
            }
            item {
                ServerControlConsoleCard(vm = vm, showAccessLog = false)
            }
            item {
                SectionHeader(title = "Network Interfaces", subtitle = "Live java.net.NetworkInterface scan", accent = HoloBlue)
            }
            items(telemetry.allInterfaces) { ni ->
                GlassCard(accentColor = if (ni.isLoopback) TextMuted else HoloCyan, borderAlpha = 0.28f) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(ni.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        StatusPill(label = if (ni.isUp) "UP" else "DOWN", color = if (ni.isUp) StatusOnline else StatusWarning)
                    }
                    ni.ipv4?.let { Text("IPv4: $it", style = MaterialTheme.typography.bodySmall, color = HoloCyan) }
                    ni.ipv6?.let { Text("IPv6: $it", style = MaterialTheme.typography.bodySmall, color = TextMuted) }
                }
            }
            item {
                SectionHeader(title = "HTTP Reachability Probe", subtitle = "Test local Node A, VPS, or LAN host", accent = HoloCyan)
                GlassCard(accentColor = HoloCyan) {
                    OutlinedTextField(value = probeUrl, onValueChange = { probeUrl = it }, label = { Text("Target URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Button(onClick = { vm.testEndpointUrl(probeUrl, settings.serverBearerToken) }) { Text("Send Probe") }
                    if (probeOutput.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(probeOutput, style = MaterialTheme.typography.bodySmall, color = StatusOnline)
                    }
                }
            }
        }
    }
}

// --- MODULE 12: DEVELOPER CENTER ---
@Composable
fun DeveloperCenterScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val settings by vm.settings.collectAsStateWithLifecycle()
    val apiOutput by vm.apiTestOutput.collectAsStateWithLifecycle()
    val serverState by vm.serverState.collectAsStateWithLifecycle()

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.DEVELOPER.code,
            title = ModuleScreen.DEVELOPER.title,
            subtitle = "Deployment kits, scripts & live Node A API test",
            onBack = onBack,
            accent = HoloBlue
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                ServerControlConsoleCard(vm = vm, showAccessLog = true)
            }
            item {
                GlassCard(accentColor = if (serverState.isRunning) StatusOnline else StatusWarning) {
                    Text("LIVE NODE A REST API TESTER", style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                    Text("Server: ${if (serverState.isRunning) "ONLINE port ${serverState.port} (v${serverState.serverVersion})" else "STOPPED (start it from Core tab)"}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(listOf("/api/health", "/api/ready", "/api/metrics", "/api/v1/docs", "/api/status", "/api/database", "/api/cloud", "/api/automations", "/api/nodes", "/api/logs")) { path ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    vm.testEndpointUrl("http://127.0.0.1:${settings.serverPort}$path", settings.serverBearerToken)
                                },
                                label = { Text(path, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    if (apiOutput.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(apiOutput, style = MaterialTheme.typography.bodySmall, color = StatusOnline)
                    }
                }
            }
            item {
                SectionHeader(title = "Self-Hosted Deployment Kits", subtitle = "Copy or save directly to your Cloud Vault", accent = HoloBlue)
            }
            items(DeploymentScripts.templates, key = { it.id }) { tpl ->
                GlassCard(accentColor = HoloBlue) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tpl.title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text("${tpl.filename} • ${tpl.description}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                        }
                        StatusPill(label = tpl.nodeLabel, color = HoloCyan)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(tpl.content.take(260) + if (tpl.content.length > 260) "\n..." else "", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText(tpl.filename, tpl.content))
                            Toast.makeText(context, "Copied ${tpl.filename}", Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        TextButton(onClick = {
                            vm.saveNoteToCloud("/scripts", tpl.filename, tpl.content, isPrivate = true)
                        }) {
                            Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save to Cloud")
                        }
                    }
                }
            }
        }
    }
}

// --- MODULE 13: BACKUP & RECOVERY ---
@Composable
fun BackupRecoveryScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val allItems by vm.managedItems.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isVaultBusy by vm.isVaultBusy.collectAsStateWithLifecycle()
    val transferStatus by vm.vaultTransferStatus.collectAsStateWithLifecycle()
    val backups = remember(allItems) { allItems.filter { it.itemType == "BACKUP" } }

    var restoreTarget by remember { mutableStateOf<ManagedItemEntity?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var pendingExportUri by remember { mutableStateOf<Uri?>(null) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) pendingExportUri = uri
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingRestoreUri = uri
    }

    Column(modifier = Modifier.fillMaxSize().testTag("backup_recovery_screen")) {
        ModuleTopBar(
            code = ModuleScreen.BACKUPS.code,
            title = ModuleScreen.BACKUPS.title,
            subtitle = "Encrypted .jnvault cloud export & local snapshots",
            onBack = onBack,
            accent = StatusOnline
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                GlassCard(accentColor = HoloCyan, borderAlpha = 0.45f) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ENCRYPTED .JNVAULT RECOVERY", style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                        StatusPill(
                            if (settings.vaultPasswordEnabled) "PASSWORD SET" else "NO PASSWORD",
                            if (settings.vaultPasswordEnabled) StatusOnline else StatusWarning
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Compresses (ZIP) & encrypts (AES-256-GCM) your Cloud Vault files, custom databases, records, notes, and apps. Save straight to Google Drive, Downloads, SD card, or USB — recover anytime after reinstalling.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
                                exportLauncher.launch("janiverse_vault_$stamp.jnvault")
                            },
                            enabled = !isVaultBusy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_jnvault_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                        ) {
                            Icon(Icons.Default.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Export .jnvault", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { restoreLauncher.launch(arrayOf("*/*")) },
                            enabled = !isVaultBusy,
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("restore_jnvault_button")
                        ) {
                            Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Recover File", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedButton(
                        onClick = { showPasswordDialog = true },
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("change_vault_password_button")
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (settings.vaultPasswordEnabled) "Change Recovery Password" else "Set Recovery Password")
                    }
                    if (isVaultBusy) {
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = HoloCyan)
                    }
                    if (transferStatus.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            transferStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = when {
                                transferStatus.startsWith("SUCCESS") || transferStatus.startsWith("RECOVERED") -> StatusOnline
                                transferStatus.startsWith("ERROR") || transferStatus.contains("FAILED") -> HoloCrimson
                                else -> HoloCyan
                            }
                        )
                    }
                }
            }
            item {
                ExternalDriveCard(vm = vm)
            }
            item {
                GlassCard(accentColor = StatusOnline, borderAlpha = 0.4f) {
                    Text("Quick local snapshots save databases, records, AI memory notes, and messages into filesDir/janiverse_cloud/backups/.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { vm.createBackup("Manual Recovery Snapshot") },
                        modifier = Modifier.heightIn(min = 48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = StatusOnline, contentColor = VoidBlack)
                    ) {
                        Icon(Icons.Default.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create Local Snapshot")
                    }
                }
            }
            if (backups.isEmpty()) {
                item {
                    GlassCard(accentColor = HoloBlue) {
                        Text("No local snapshots yet. Tap above to create your first SHA-256 snapshot.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
            }
            items(backups, key = { it.id }) { b ->
                GlassCard(accentColor = StatusOnline) {
                    Text(b.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                    Text("${b.subtitle} • ${formatBytes(b.sizeBytes)}", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    Text("SHA-256: ${b.checksum.take(28)}...", style = MaterialTheme.typography.labelSmall, color = HoloCyan)
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(onClick = { vm.verifyBackup(b) }) {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Verify")
                        }
                        TextButton(onClick = { restoreTarget = b }) {
                            Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Restore")
                        }
                        IconButton(onClick = { vm.deleteManagedItem(b) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete backup", tint = TextMuted)
                        }
                    }
                }
            }
        }
    }

    if (showPasswordDialog) {
        VaultRecoveryPasswordDialog(
            hasExisting = settings.vaultPasswordEnabled,
            onDismiss = { showPasswordDialog = false },
            onSave = { current, next, cb -> vm.setOrChangeVaultPassword(current, next, cb) }
        )
    }

    pendingExportUri?.let { uri ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingExportUri = null },
            title = { Text("Encrypt & Export .jnvault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (settings.vaultPasswordEnabled) "Enter your saved Vault Recovery Password to lock this archive."
                        else "Enter a password (min 6 chars) to encrypt this .jnvault archive with AES-256-GCM.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { Text("Recovery Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.exportEncryptedVaultToUri(uri, pw)
                        pendingExportUri = null
                    },
                    enabled = pw.length >= 6
                ) { Text("Encrypt & Save") }
            },
            dismissButton = { TextButton(onClick = { pendingExportUri = null }) { Text("Cancel") } }
        )
    }

    pendingRestoreUri?.let { uri ->
        var pw by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { pendingRestoreUri = null },
            title = { Text("Recover Encrypted .jnvault") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Enter the password that was used when this .jnvault archive was created.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = pw,
                        onValueChange = { pw = it },
                        label = { Text("Recovery Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.restoreEncryptedVaultFromUri(uri, pw)
                        pendingRestoreUri = null
                    },
                    enabled = pw.isNotBlank()
                ) { Text("Decrypt & Recover") }
            },
            dismissButton = { TextButton(onClick = { pendingRestoreUri = null }) { Text("Cancel") } }
        )
    }

    restoreTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { restoreTarget = null },
            title = { Text("Restore Snapshot?", color = StatusWarning) },
            text = { Text("Verify SHA-256 checksum and restore records/notes from ${target.name} into your local database?") },
            confirmButton = {
                Button(onClick = {
                    vm.restoreBackup(target)
                    restoreTarget = null
                }) { Text("Verify & Restore") }
            },
            dismissButton = { TextButton(onClick = { restoreTarget = null }) { Text("Cancel") } }
        )
    }
}

// --- MODULE 14: PLUGIN ECOSYSTEM ---
@Composable
fun PluginsScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val allItems by vm.managedItems.collectAsStateWithLifecycle()
    val plugins = remember(allItems) { allItems.filter { it.itemType == "PLUGIN" } }
    var showAdd by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize()) {
        ModuleTopBar(
            code = ModuleScreen.PLUGINS.code,
            title = ModuleScreen.PLUGINS.title,
            subtitle = "Modular capabilities & runtime toggles",
            onBack = onBack,
            accent = StatusWarning,
            actions = {
                IconButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "Register plugin", tint = HoloCyan)
                }
            }
        )
        LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(plugins, key = { it.id }) { p ->
                GlassCard(accentColor = if (p.isEnabled) HoloCyan else TextMuted) {
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                            Text(p.subtitle, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Text("Module Key: ${p.configText}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        Switch(checked = p.isEnabled, onCheckedChange = { vm.toggleManagedItem(p) })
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
            title = { Text("Register Custom Plugin") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Plugin name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Capability / permissions") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.addManagedItem("PLUGIN", name, desc, "NODE_A", "CUSTOM_PLUGIN")
                    showAdd = false
                }) { Text("Install") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}
