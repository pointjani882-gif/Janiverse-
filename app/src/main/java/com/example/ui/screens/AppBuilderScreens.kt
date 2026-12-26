package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ConnectionTestOutcome
import com.example.data.db.BuiltAppEntity
import com.example.system.ApiSecurityManager
import com.example.system.AppBuilderEngine
import com.example.system.formatBytes
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.components.GlassCard
import com.example.ui.components.ModuleTopBar
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.BorderSubtle
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOffline
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val EXAMPLE_MESSAGING_PROMPT =
    "Create a messaging application with registration, login, profiles, private messaging, file sharing and notifications."

private fun copyText(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
}

private fun appStatusColor(status: String): Color = when (status.uppercase(Locale.US)) {
    "CONNECTED", "APPROVED" -> StatusOnline
    "PENDING" -> StatusWarning
    "SUSPENDED" -> HoloCrimson
    "REJECTED", "DISCONNECTED", "AUTHENTICATION FAILED", "PERMISSION DENIED", "SERVER UNAVAILABLE" -> StatusOffline
    else -> HoloCyan
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiAppBuilderScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isBuilding by vm.isBuildingApp.collectAsStateWithLifecycle()
    val lastBundle by vm.lastBuiltBundle.collectAsStateWithLifecycle()
    val builtApps by vm.builtApps.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var appName by remember { mutableStateOf("") }
    var promptText by remember { mutableStateOf("") }
    var selectedPlatform by remember { mutableStateOf("WEB") }
    var previewTitle by remember { mutableStateOf<String?>(null) }
    var previewContent by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize().testTag("ai_app_builder_screen")) {
        ModuleTopBar(
            code = ModuleScreen.AI_APP_BUILDER.code,
            title = ModuleScreen.AI_APP_BUILDER.title,
            subtitle = ModuleScreen.AI_APP_BUILDER.subtitle,
            onBack = onBack,
            accent = HoloCyan,
            actions = {
                IconButton(onClick = { vm.openModule(ModuleScreen.MY_APPS) }) {
                    Icon(Icons.Default.Folder, contentDescription = "My Applications", tint = HoloBlue)
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                GlassCard(accentColor = HoloCyan, borderAlpha = 0.42f) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusPill("LOCAL CODEGEN • AUTO-REGISTER", HoloCyan)
                        StatusPill("${builtApps.size} APPS", HoloBlue)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Describe the app you want to build. Janiverse generates source files, schema, FastAPI service, SDK client, runs validation checks, creates an isolated DB + Vault folder, and issues a one-time scoped API key.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = appName,
                        onValueChange = { appName = it },
                        label = { Text("Application Name") },
                        placeholder = { Text("e.g. Janiverse Messenger") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("builder_app_name_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        label = { Text("Natural-Language Specification") },
                        placeholder = { Text("Describe features: login, profiles, chat, files, AI, alerts...") },
                        minLines = 3,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth().testTag("builder_prompt_input")
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Quick Example:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Spacer(Modifier.height(4.dp))
                    FilterChip(
                        selected = promptText == EXAMPLE_MESSAGING_PROMPT,
                        onClick = {
                            if (appName.isBlank()) appName = "Pulse Messenger"
                            promptText = EXAMPLE_MESSAGING_PROMPT
                        },
                        label = {
                            Text(
                                "Messaging app w/ auth, profiles, chat, files & alerts",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        modifier = Modifier.testTag("builder_example_prompt_chip"),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = HoloCyan.copy(alpha = 0.2f),
                            selectedLabelColor = HoloCyan
                        )
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("Target Platform:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        AppBuilderEngine.APP_TYPES.forEach { plat ->
                            FilterChip(
                                selected = selectedPlatform == plat,
                                onClick = { selectedPlatform = plat },
                                label = { Text(plat.replace("_", " "), style = MaterialTheme.typography.labelSmall) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = HoloBlue.copy(alpha = 0.24f),
                                    selectedLabelColor = HoloCyan
                                )
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = { vm.buildAppWithAi(appName, promptText, selectedPlatform) },
                        enabled = !isBuilding && appName.isNotBlank() && promptText.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("builder_generate_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                    ) {
                        if (isBuilding) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = VoidBlack)
                            Spacer(Modifier.width(8.dp))
                            Text("Generating & Registering...", fontWeight = FontWeight.Bold)
                        } else {
                            Icon(Icons.Default.Build, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Build & Auto-Register App", fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    val gatewayBase = settings.publicGatewayUrl.trim().trimEnd('/')
                        .ifBlank { "http://${telemetry.localIpv4}:${settings.serverPort}" }
                    Text(
                        "Central Gateway: $gatewayBase/api/v1",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Last Built Bundle Result Card
            lastBundle?.let { bundle ->
                item {
                    GlassCard(
                        accentColor = if (bundle.buildResult.allChecksPassed) StatusOnline else StatusWarning,
                        borderAlpha = 0.5f,
                        modifier = Modifier.testTag("builder_result_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("BUILD COMPLETE", style = MaterialTheme.typography.labelSmall, color = StatusOnline)
                                Text(bundle.app.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "${bundle.app.appId} • DB#${bundle.app.dbId ?: "-"} • ${bundle.app.vaultFolder}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HoloCyan,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            TextButton(onClick = { vm.dismissLastBuiltBundle() }) {
                                Text("Dismiss", color = TextMuted)
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        // One-time API key reveal
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(VoidBlack)
                                .border(1.dp, StatusWarning.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        ) {
                            Column {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Key, contentDescription = null, tint = StatusWarning, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "ONE-TIME API KEY (SHOWN ONCE — NOT STORED RAW)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusWarning
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    bundle.oneTimeApiKey,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary,
                                    fontFamily = FontFamily.Monospace
                                )
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = { copyText(context, "API Key", bundle.oneTimeApiKey) },
                                        modifier = Modifier.heightIn(min = 48.dp).testTag("builder_copy_api_key_button")
                                    ) {
                                        Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Copy Key")
                                    }
                                    OutlinedButton(
                                        onClick = { copyText(context, "App ID", bundle.app.appId) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Copy App ID")
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text("Detected Modules:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            bundle.buildResult.detectedFeatures.forEach { feat ->
                                StatusPill(feat, HoloBlue)
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text("Automated Validation Checks:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        bundle.buildResult.validationChecks.forEach { check ->
                            val pass = check.startsWith("PASS")
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                                Icon(
                                    if (pass) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                                    contentDescription = null,
                                    tint = if (pass) StatusOnline else StatusOffline,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(check, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Generated Project Files (${bundle.buildResult.files.size}):",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(4.dp))
                        bundle.buildResult.files.forEach { f ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DeepSpace.copy(alpha = 0.7f))
                                    .clickable {
                                        scope.launch {
                                            val fullRel = "${bundle.app.generatedFilesFolder}/${f.relativeSubPath}".removePrefix("/")
                                            val text = withContext(Dispatchers.IO) {
                                                runCatching { vm.repo.cloud.readTextFile(fullRel) }.getOrDefault(f.content)
                                            }
                                            previewTitle = f.relativeSubPath
                                            previewContent = text
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Code, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        f.relativeSubPath,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Icon(Icons.Default.Visibility, contentDescription = "Preview", tint = TextMuted, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.height(4.dp))
                        }

                        Spacer(Modifier.height(6.dp))
                        Button(
                            onClick = { vm.openModule(ModuleScreen.MY_APPS) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = HoloBlue, contentColor = TextPrimary)
                        ) {
                            Text("Manage in My Applications")
                        }
                    }
                }
            }

            item {
                SectionHeader(
                    title = "Recently Built Apps",
                    subtitle = "Tap to inspect in My Applications",
                    accent = HoloBlue
                )
            }
            val aiBuilt = builtApps.filter { it.source == "AI_BUILDER" }
            if (aiBuilt.isEmpty()) {
                item {
                    GlassCard(accentColor = BorderSubtle, borderAlpha = 0.25f) {
                        Text(
                            "No apps built yet. Enter a name and description above to generate your first Janiverse-connected application.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            } else {
                items(aiBuilt.take(5), key = { it.appId }) { app ->
                    GlassCard(
                        accentColor = appStatusColor(app.connectionStatus),
                        borderAlpha = 0.3f,
                        onClick = { vm.openModule(ModuleScreen.MY_APPS) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    "${app.platform} • ${app.appId} • ${formatBytes(app.storageUsedBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                            StatusPill(app.connectionStatus, appStatusColor(app.connectionStatus))
                        }
                    }
                }
            }
        }
    }

    if (previewTitle != null) {
        AlertDialog(
            onDismissRequest = { previewTitle = null },
            containerColor = GlassPanelColor,
            title = {
                Text(previewTitle ?: "", style = MaterialTheme.typography.titleSmall, color = HoloCyan, fontFamily = FontFamily.Monospace)
            },
            text = {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(VoidBlack)
                        .border(1.dp, BorderSubtle, RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        previewContent,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { copyText(context, previewTitle ?: "code", previewContent) }) {
                    Text("Copy", color = HoloCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { previewTitle = null }) { Text("Close", color = TextSecondary) }
            }
        )
    }
}

private val GlassPanelColor = Color(0xFF0D1526)

@Composable
fun MyAppsScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val apps by vm.builtApps.collectAsStateWithLifecycle()
    val testOutcome by vm.connectionTestOutcome.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    var filterSource by remember { mutableStateOf("ALL") }
    var permEditorApp by remember { mutableStateOf<BuiltAppEntity?>(null) }
    var deleteConfirmApp by remember { mutableStateOf<BuiltAppEntity?>(null) }
    var testDialogApp by remember { mutableStateOf<BuiltAppEntity?>(null) }

    val filtered = remember(apps, filterSource) {
        when (filterSource) {
            "AI_BUILDER" -> apps.filter { it.source == "AI_BUILDER" }
            "EXTERNAL" -> apps.filter { it.source == "EXTERNAL" }
            else -> apps
        }
    }

    val defaultServerUrl = "http://127.0.0.1:${settings.serverPort}"

    Column(modifier = Modifier.fillMaxSize().testTag("my_apps_screen")) {
        ModuleTopBar(
            code = ModuleScreen.MY_APPS.code,
            title = ModuleScreen.MY_APPS.title,
            subtitle = ModuleScreen.MY_APPS.subtitle,
            onBack = onBack,
            accent = StatusOnline,
            actions = {
                IconButton(onClick = { vm.openModule(ModuleScreen.AI_APP_BUILDER) }) {
                    Icon(Icons.Default.Add, contentDescription = "Build new app", tint = HoloCyan)
                }
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("ALL" to "All (${apps.size})", "AI_BUILDER" to "AI Built", "EXTERNAL" to "External").forEach { (key, label) ->
                FilterChip(
                    selected = filterSource == key,
                    onClick = { filterSource = key },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = HoloCyan.copy(alpha = 0.2f),
                        selectedLabelColor = HoloCyan
                    )
                )
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    GlassCard(accentColor = HoloCyan, borderAlpha = 0.3f) {
                        Text("No registered applications yet.", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Create one with AI App Builder (MOD 15) or connect an external app via Universal Connector (MOD 17).",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { vm.openModule(ModuleScreen.AI_APP_BUILDER) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                            ) { Text("Build App") }
                            OutlinedButton(
                                onClick = { vm.openModule(ModuleScreen.UNIVERSAL_CONNECTOR) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) { Text("Connect") }
                        }
                    }
                }
            } else {
                items(filtered, key = { it.appId }) { app ->
                    val statusColor = appStatusColor(app.connectionStatus)
                    val quotaBytes = app.storageQuotaMb.toLong() * 1024L * 1024L
                    val usedFrac = if (quotaBytes > 0) (app.storageUsedBytes.toFloat() / quotaBytes.toFloat()).coerceIn(0f, 1f) else 0f
                    val dateStr = app.lastConnectedAt?.let {
                        SimpleDateFormat("MMM d HH:mm", Locale.US).format(Date(it))
                    } ?: "Never"

                    GlassCard(accentColor = statusColor, borderAlpha = 0.38f, modifier = Modifier.testTag("app_card_${app.appId}")) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "${app.appId} • ${app.platform} • ${app.source}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HoloCyan,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            StatusPill(app.connectionStatus, statusColor)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(app.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(8.dp))

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Vault: ${formatBytes(app.storageUsedBytes)} / ${app.storageQuotaMb} MB", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            Text("DB#${app.dbId ?: "-"} • ${app.apiRequestCount} req", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        }
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { usedFrac },
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(4.dp)),
                            color = HoloBlue,
                            trackColor = DeepSpace
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Scopes: ${app.permissions.ifBlank { "NONE" }} • Last live: $dateStr",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (app.lastError.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Last error: ${app.lastError}", style = MaterialTheme.typography.labelSmall, color = StatusOffline, maxLines = 2)
                        }
                        Spacer(Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = {
                                    vm.clearConnectionTest()
                                    testDialogApp = app
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Test", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = { permEditorApp = app },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Security, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Scopes", maxLines = 1, style = MaterialTheme.typography.labelSmall)
                            }
                            IconButton(
                                onClick = {
                                    val next = if (app.connectionStatus == "CONNECTED") "SUSPENDED" else "CONNECTED"
                                    vm.setAppStatus(app, next)
                                }
                            ) {
                                Icon(
                                    if (app.connectionStatus == "CONNECTED") Icons.Default.PauseCircle else Icons.Default.PlayArrow,
                                    contentDescription = if (app.connectionStatus == "CONNECTED") "Suspend app" else "Resume app",
                                    tint = if (app.connectionStatus == "CONNECTED") StatusWarning else StatusOnline
                                )
                            }
                            IconButton(
                                onClick = { vm.setAppStatus(app, "DISCONNECTED") }
                            ) {
                                Icon(Icons.Default.LinkOff, contentDescription = "Disconnect app", tint = TextMuted)
                            }
                            IconButton(
                                onClick = { deleteConfirmApp = app }
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete app", tint = StatusOffline)
                            }
                        }
                    }
                }
            }
            item {
                Spacer(Modifier.height(6.dp))
                val effectiveBase = settings.publicGatewayUrl.trim().trimEnd('/')
                    .ifBlank { "http://${telemetry.localIpv4}:${settings.serverPort}" }
                Text(
                    "Active Gateway: $effectiveBase",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }

    // Permission Editor Dialog
    permEditorApp?.let { app ->
        val selected = remember(app.appId) {
            mutableStateListOf<String>().apply {
                addAll(app.permissions.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() })
            }
        }
        AlertDialog(
            onDismissRequest = { permEditorApp = null },
            containerColor = GlassPanelColor,
            title = { Text("Permissions • ${app.name}", color = TextPrimary) },
            text = {
                Column(modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    Text(
                        "Updates both the app record and all active (non-revoked) API keys immediately.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    ApiSecurityManager.ALL_SERVICES.forEach { svc ->
                        val checked = svc in selected
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { if (checked) selected.remove(svc) else selected.add(svc) }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { if (it) selected.add(svc) else selected.remove(svc) },
                                colors = CheckboxDefaults.colors(checkedColor = HoloCyan, checkmarkColor = VoidBlack)
                            )
                            Text(svc, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.updateAppPermissions(app, selected.distinct())
                        permEditorApp = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                ) { Text("Save Scopes") }
            },
            dismissButton = {
                TextButton(onClick = { permEditorApp = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }

    // Live Connection Test Dialog
    testDialogApp?.let { app ->
        var keyInput by remember(app.appId) { mutableStateOf("") }
        var urlInput by remember(app.appId) { mutableStateOf(defaultServerUrl) }
        AlertDialog(
            onDismissRequest = { testDialogApp = null },
            containerColor = GlassPanelColor,
            title = { Text("Live Test • ${app.name}", color = HoloCyan) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Sends a real HTTP POST to /api/v1/apps/test. Never reports CONNECTED unless the gateway returns HTTP 200.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("Gateway Server URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text("Scoped API Key (or Master Token)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    testOutcome?.let { out: ConnectionTestOutcome ->
                        val c = appStatusColor(out.status)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(VoidBlack)
                                .border(1.dp, c.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                                .padding(8.dp)
                        ) {
                            Column {
                                StatusPill(out.status, c)
                                Spacer(Modifier.height(4.dp))
                                Text(out.details, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = { vm.testAppConnection(urlInput, app.appId, keyInput) },
                    enabled = keyInput.isNotBlank() && urlInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                ) { Text("Run Test") }
            },
            dismissButton = {
                TextButton(onClick = {
                    copyText(context, "App ID", app.appId)
                    testDialogApp = null
                }) { Text("Close", color = TextSecondary) }
            }
        )
    }

    // Delete Confirmation Dialog
    deleteConfirmApp?.let { app ->
        AlertDialog(
            onDismissRequest = { deleteConfirmApp = null },
            containerColor = GlassPanelColor,
            title = { Text("Delete '${app.name}'?", color = StatusOffline) },
            text = {
                Text(
                    "This immediately revokes all API keys, deletes connection requests, and removes its isolated Cloud Vault folder (${app.vaultFolder}).",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.deleteBuiltApp(app)
                        deleteConfirmApp = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StatusOffline, contentColor = TextPrimary)
                ) { Text("Delete App") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmApp = null }) { Text("Cancel", color = TextSecondary) }
            }
        )
    }
}
