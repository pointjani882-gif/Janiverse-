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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.IssuedKeyBundle
import com.example.data.db.ApiKeyEntity
import com.example.system.ApiSecurityManager
import com.example.system.SdkGenerator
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val EXTERNAL_PLATFORMS = listOf(
    "GOOGLE_AI_STUDIO",
    "ANDROID_STUDIO",
    "FLUTTER",
    "REACT",
    "NEXTJS",
    "HTML_JS",
    "PYTHON",
    "PHP",
    "REST_API"
)

private val ConnectorPanelColor = Color(0xFF0D1526)

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied $label", Toast.LENGTH_SHORT).show()
}

private fun connectorStatusColor(status: String): Color = when (status.uppercase(Locale.US)) {
    "CONNECTED", "APPROVED" -> StatusOnline
    "PENDING" -> StatusWarning
    "SUSPENDED" -> HoloCrimson
    "REJECTED", "DISCONNECTED", "AUTHENTICATION FAILED", "PERMISSION DENIED", "SERVER UNAVAILABLE" -> StatusOffline
    else -> HoloCyan
}

@Composable
private fun OneTimeKeyDialog(issued: IssuedKeyBundle, gatewayUrl: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ConnectorPanelColor,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.VpnKey, contentDescription = null, tint = StatusWarning)
                Spacer(Modifier.width(8.dp))
                Text("Save One-Time API Key", color = StatusWarning)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Paste this key in your app and connect to the URL below. A request will arrive in Connection Requests for you to Accept or Reject.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Text("Gateway: $gatewayUrl/api/v1/apps/connect", style = MaterialTheme.typography.labelSmall, color = StatusOnline, fontFamily = FontFamily.Monospace)
                Text("App ID: ${issued.entity.appId}", style = MaterialTheme.typography.labelSmall, color = HoloCyan, fontFamily = FontFamily.Monospace)
                Text("Scopes: ${issued.entity.permissions} • Limit: ${issued.entity.rateLimitPerMin}/min", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(VoidBlack)
                        .border(1.dp, StatusWarning.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        .padding(10.dp)
                ) {
                    Text(
                        issued.oneTimeRawKey,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextPrimary,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { copyToClipboard(context, "API Key", issued.oneTimeRawKey) },
                colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack),
                modifier = Modifier.testTag("one_time_key_copy_button")
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Copy Key")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("I Saved It", color = TextSecondary) }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UniversalConnectorScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val builtApps by vm.builtApps.collectAsStateWithLifecycle()
    val revealedKey by vm.revealedOneTimeKey.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    var appName by remember { mutableStateOf("") }
    var platform by remember { mutableStateOf("GOOGLE_AI_STUDIO") }
    var devInfo by remember { mutableStateOf("") }
    var credType by remember { mutableStateOf("APP_AUTH") }
    var rateLimitText by remember { mutableStateOf("60") }
    val selectedServices = remember { mutableStateListOf("STORAGE", "DATABASE") }

    var sdkLang by remember { mutableStateOf("JavaScript") }
    var sdkAppId by remember { mutableStateOf("app_your_external_id") }

    val serverUrl = settings.publicGatewayUrl.trim().trimEnd('/')
        .ifBlank { "http://${telemetry.localIpv4}:${settings.serverPort}" }

    Column(modifier = Modifier.fillMaxSize().testTag("universal_connector_screen")) {
        ModuleTopBar(
            code = ModuleScreen.UNIVERSAL_CONNECTOR.code,
            title = ModuleScreen.UNIVERSAL_CONNECTOR.title,
            subtitle = ModuleScreen.UNIVERSAL_CONNECTOR.subtitle,
            onBack = onBack,
            accent = HoloBlue
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = DeepSpace,
            contentColor = HoloCyan,
            indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(it[selectedTab]), color = HoloCyan) }
        ) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Method A: API Key") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Method B: SDK") })
        }

        if (selectedTab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassCard(accentColor = HoloCyan, borderAlpha = 0.4f) {
                        StatusPill("CREATES PENDING REQUEST + ONE-TIME KEY", StatusWarning)
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = appName,
                            onValueChange = { appName = it },
                            label = { Text("External Application Name") },
                            placeholder = { Text("e.g. Portfolio Dashboard") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("connector_app_name_input")
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = devInfo,
                            onValueChange = { devInfo = it },
                            label = { Text("Developer / Team Info (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("External Platform:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            EXTERNAL_PLATFORMS.forEach { p ->
                                FilterChip(
                                    selected = platform == p,
                                    onClick = { platform = p },
                                    label = { Text(p.replace("_", " "), style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HoloBlue.copy(alpha = 0.25f),
                                        selectedLabelColor = HoloCyan
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Credential Type:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ApiSecurityManager.CREDENTIAL_TYPES.forEach { ct ->
                                FilterChip(
                                    selected = credType == ct,
                                    onClick = { credType = ct },
                                    label = { Text(ct.replace("_", " "), style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HoloCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = HoloCyan
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Requested Service Scopes:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(4.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            ApiSecurityManager.ALL_SERVICES.forEach { svc ->
                                val active = svc in selectedServices
                                FilterChip(
                                    selected = active,
                                    onClick = { if (active) selectedServices.remove(svc) else selectedServices.add(svc) },
                                    label = { Text(svc, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = StatusOnline.copy(alpha = 0.2f),
                                        selectedLabelColor = StatusOnline
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = rateLimitText,
                            onValueChange = { rateLimitText = it.filter(Char::isDigit) },
                            label = { Text("Rate Limit (requests / min)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                vm.createExternalConnection(
                                    appName = appName,
                                    platform = platform,
                                    devInfo = devInfo,
                                    services = selectedServices.toList(),
                                    credentialType = credType,
                                    rateLimit = rateLimitText.toIntOrNull()?.coerceIn(1, 10_000) ?: 60
                                )
                                appName = ""
                                devInfo = ""
                            },
                            enabled = appName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("connector_create_button"),
                            colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                        ) {
                            Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Create Connection & Generate Key", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            val generatedSdk = remember(sdkLang, serverUrl, sdkAppId, selectedServices.toList()) {
                SdkGenerator.generateSdk(sdkLang, serverUrl, sdkAppId, selectedServices.ifEmpty { listOf("STORAGE", "DATABASE") })
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    GlassCard(accentColor = HoloBlue, borderAlpha = 0.4f) {
                        Text("Pick SDK Language & App ID:", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                        Spacer(Modifier.height(6.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            SdkGenerator.SUPPORTED_LANGUAGES.forEach { lang ->
                                FilterChip(
                                    selected = sdkLang == lang,
                                    onClick = { sdkLang = lang },
                                    label = { Text(lang, style = MaterialTheme.typography.labelSmall) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = HoloCyan.copy(alpha = 0.2f),
                                        selectedLabelColor = HoloCyan
                                    )
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = sdkAppId,
                            onValueChange = { sdkAppId = it },
                            label = { Text("App ID") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (builtApps.isNotEmpty()) {
                            Spacer(Modifier.height(6.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                builtApps.take(4).forEach { a ->
                                    FilterChip(
                                        selected = sdkAppId == a.appId,
                                        onClick = { sdkAppId = a.appId },
                                        label = { Text(a.name, style = MaterialTheme.typography.labelSmall) }
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VoidBlack)
                                .border(1.dp, BorderSubtle, RoundedCornerShape(10.dp))
                                .verticalScroll(rememberScrollState())
                                .padding(10.dp)
                        ) {
                            Text(generatedSdk, style = MaterialTheme.typography.bodySmall, color = StatusOnline, fontFamily = FontFamily.Monospace)
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { copyToClipboard(context, "$sdkLang SDK", generatedSdk) },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Copy SDK")
                            }
                            OutlinedButton(
                                onClick = {
                                    val ext = when (sdkLang) {
                                        "Python" -> "py"; "TypeScript" -> "ts"; "Kotlin" -> "kt"; "Flutter" -> "dart"; else -> "js"
                                    }
                                    vm.saveNoteToCloud("/sdks", "janiverse_client.$ext", generatedSdk, isPrivate = false)
                                },
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                            ) {
                                Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save to Vault")
                            }
                        }
                    }
                }
            }
        }
    }

    revealedKey?.let { issued ->
        OneTimeKeyDialog(issued = issued, gatewayUrl = serverUrl, onDismiss = { vm.dismissRevealedKey() })
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApiKeyManagerScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val keys by vm.apiKeys.collectAsStateWithLifecycle()
    val apps by vm.builtApps.collectAsStateWithLifecycle()
    val revealedKey by vm.revealedOneTimeKey.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val serverUrl = settings.publicGatewayUrl.trim().trimEnd('/')
        .ifBlank { "http://${telemetry.localIpv4}:${settings.serverPort}" }
    var showCreate by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().testTag("api_key_manager_screen")) {
        ModuleTopBar(
            code = ModuleScreen.API_KEYS.code,
            title = ModuleScreen.API_KEYS.title,
            subtitle = ModuleScreen.API_KEYS.subtitle,
            onBack = onBack,
            accent = StatusWarning,
            actions = {
                IconButton(onClick = { showCreate = true }, modifier = Modifier.testTag("api_key_add_button")) {
                    Icon(Icons.Default.Add, contentDescription = "Issue API key", tint = HoloCyan)
                }
            }
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                val activeCount = keys.count { !it.isRevoked && (it.expiresAt == null || it.expiresAt > System.currentTimeMillis()) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusPill("$activeCount ACTIVE", StatusOnline)
                    StatusPill("${keys.count { it.isRevoked }} REVOKED", StatusOffline)
                    StatusPill("SALTED SHA-256", HoloCyan)
                }
            }
            if (keys.isEmpty()) {
                item {
                    GlassCard(accentColor = BorderSubtle, borderAlpha = 0.25f) {
                        Text(
                            "No scoped API keys issued yet. Tap + to create one, or build/connect an app.",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted
                        )
                    }
                }
            } else {
                items(keys, key = { it.id }) { key: ApiKeyEntity ->
                    val expired = key.expiresAt != null && key.expiresAt < System.currentTimeMillis()
                    val statusLabel = when {
                        key.isRevoked -> "REVOKED"
                        expired -> "EXPIRED"
                        else -> "ACTIVE"
                    }
                    val statusColor = when (statusLabel) {
                        "ACTIVE" -> StatusOnline
                        else -> StatusOffline
                    }
                    val lastUsed = key.lastUsedAt?.let {
                        SimpleDateFormat("MMM d HH:mm", Locale.US).format(Date(it))
                    } ?: "Never"

                    GlassCard(accentColor = statusColor, borderAlpha = 0.35f) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(key.name, style = MaterialTheme.typography.titleSmall, color = TextPrimary)
                                Text(
                                    key.keyPrefix,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = HoloCyan,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            StatusPill(statusLabel, statusColor)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "App: ${key.appId} • ${key.credentialType}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Text(
                            "Scopes: ${key.permissions.ifBlank { "NONE" }}",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "Usage: ${key.usageCount} req • Limit: ${key.rateLimitPerMin}/min • Last: $lastUsed",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        if (!key.isRevoked) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { vm.rotateApiKey(key) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Rotate")
                                }
                                OutlinedButton(
                                    onClick = { vm.revokeApiKey(key) },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusOffline)
                                ) {
                                    Icon(Icons.Default.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Revoke")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        var keyName by remember { mutableStateOf("") }
        var targetAppId by remember { mutableStateOf(apps.firstOrNull()?.appId ?: "app_manual") }
        var credType by remember { mutableStateOf("APP_AUTH") }
        var limitText by remember { mutableStateOf("60") }
        var daysText by remember { mutableStateOf("90") }
        val perms = remember { mutableStateListOf("STORAGE", "DATABASE") }

        AlertDialog(
            onDismissRequest = { showCreate = false },
            containerColor = ConnectorPanelColor,
            title = { Text("Issue Scoped API Key", color = TextPrimary) },
            text = {
                Column(modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = keyName, onValueChange = { keyName = it }, label = { Text("Key Label") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = targetAppId, onValueChange = { targetAppId = it }, label = { Text("Target App ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Text("Type:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        ApiSecurityManager.CREDENTIAL_TYPES.forEach { ct ->
                            FilterChip(selected = credType == ct, onClick = { credType = ct }, label = { Text(ct, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = limitText, onValueChange = { limitText = it.filter(Char::isDigit) }, label = { Text("Rate/min") }, modifier = Modifier.weight(1f), singleLine = true)
                        OutlinedTextField(value = daysText, onValueChange = { daysText = it.filter(Char::isDigit) }, label = { Text("Expire days") }, modifier = Modifier.weight(1f), singleLine = true)
                    }
                    Text("Scopes:", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    ApiSecurityManager.ALL_SERVICES.forEach { svc ->
                        val checked = svc in perms
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { if (checked) perms.remove(svc) else perms.add(svc) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { if (it) perms.add(svc) else perms.remove(svc) },
                                colors = CheckboxDefaults.colors(checkedColor = HoloCyan, checkmarkColor = VoidBlack)
                            )
                            Text(svc, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        vm.issueNewApiKey(
                            name = keyName.ifBlank { "Scoped Key" },
                            appId = targetAppId.ifBlank { "app_manual" },
                            type = credType,
                            perms = perms.toList(),
                            rateLimit = limitText.toIntOrNull()?.coerceIn(1, 10_000) ?: 60,
                            expiresDays = daysText.toIntOrNull()?.takeIf { it > 0 }
                        )
                        showCreate = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                ) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { showCreate = false }) { Text("Cancel", color = TextSecondary) } }
        )
    }

    revealedKey?.let { issued ->
        OneTimeKeyDialog(issued = issued, gatewayUrl = serverUrl, onDismiss = { vm.dismissRevealedKey() })
    }
}

@Composable
fun ConnectionRequestsScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val requests by vm.connectionRequests.collectAsStateWithLifecycle()
    val tabs = listOf("PENDING", "APPROVED", "REJECTED", "SUSPENDED", "DISCONNECTED")
    var selectedTab by remember { mutableIntStateOf(0) }
    val activeStatus = tabs[selectedTab]
    val filtered = remember(requests, activeStatus) { requests.filter { it.status.equals(activeStatus, ignoreCase = true) } }

    Column(modifier = Modifier.fillMaxSize().testTag("connection_requests_screen")) {
        ModuleTopBar(
            code = ModuleScreen.CONNECTION_REQUESTS.code,
            title = ModuleScreen.CONNECTION_REQUESTS.title,
            subtitle = ModuleScreen.CONNECTION_REQUESTS.subtitle,
            onBack = onBack,
            accent = HoloCrimson
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = DeepSpace,
            contentColor = HoloCyan,
            indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(it[selectedTab]), color = HoloCyan) }
        ) {
            tabs.forEachIndexed { idx, label ->
                val count = requests.count { it.status.equals(label, true) }
                Tab(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    text = {
                        Text(
                            "${label.take(4)}($count)",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    }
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
                    GlassCard(accentColor = BorderSubtle, borderAlpha = 0.25f) {
                        Text("No $activeStatus connection requests.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                    }
                }
            } else {
                items(filtered, key = { it.id }) { req ->
                    val c = connectorStatusColor(req.status)
                    val ts = SimpleDateFormat("MMM d HH:mm:ss", Locale.US).format(Date(req.timestamp))
                    GlassCard(accentColor = c, borderAlpha = 0.4f) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.appName, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                                Text(
                                    "${req.appId} • ${req.platform}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = HoloCyan,
                                    fontFamily = FontFamily.Monospace
                                )
                            }
                            StatusPill(req.status, c)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text("Developer: ${req.developerInfo.ifBlank { "External" }} • IP: ${req.remoteIp}", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Text("Requested: ${req.requestedServices}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Text("Auth: ${req.authStatus} • $ts", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (req.status != "APPROVED") {
                                Button(
                                    onClick = { vm.reviewConnectionRequest(req, "APPROVED") },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("accept_request_${req.id}"),
                                    colors = ButtonDefaults.buttonColors(containerColor = StatusOnline, contentColor = VoidBlack)
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Accept", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (req.status == "PENDING") {
                                OutlinedButton(
                                    onClick = { vm.reviewConnectionRequest(req, "REJECTED") },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("reject_request_${req.id}"),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusOffline)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Reject", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (req.status == "APPROVED") {
                                OutlinedButton(
                                    onClick = { vm.reviewConnectionRequest(req, "SUSPENDED") },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = StatusWarning)
                                ) {
                                    Icon(Icons.Default.PauseCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Suspend", style = MaterialTheme.typography.labelSmall)
                                }
                                OutlinedButton(
                                    onClick = { vm.reviewConnectionRequest(req, "DISCONNECTED") },
                                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                                ) {
                                    Icon(Icons.Default.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Disconnect", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun GatewaySdkAnalyticsScreen(vm: JaniverseViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val serverState by vm.serverState.collectAsStateWithLifecycle()
    val usageLogs by vm.apiUsageLogs.collectAsStateWithLifecycle()
    val testOutcome by vm.connectionTestOutcome.collectAsStateWithLifecycle()
    val builtApps by vm.builtApps.collectAsStateWithLifecycle()

    var selectedTab by remember { mutableIntStateOf(0) }
    val lanBase = settings.publicGatewayUrl.trim().trimEnd('/')
        .ifBlank { "http://${telemetry.localIpv4}:${settings.serverPort}" }
    val localBase = "http://127.0.0.1:${settings.serverPort}"

    Column(modifier = Modifier.fillMaxSize().testTag("gateway_sdk_screen")) {
        ModuleTopBar(
            code = ModuleScreen.GATEWAY_SDK.code,
            title = ModuleScreen.GATEWAY_SDK.title,
            subtitle = ModuleScreen.GATEWAY_SDK.subtitle,
            onBack = onBack,
            accent = HoloCyan
        )

        TabRow(
            selectedTabIndex = selectedTab,
            containerColor = DeepSpace,
            contentColor = HoloCyan,
            indicator = { TabRowDefaults.SecondaryIndicator(Modifier.tabIndicatorOffset(it[selectedTab]), color = HoloCyan) }
        ) {
            Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("API Docs") })
            Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Live Test") })
            Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Analytics") })
        }

        when (selectedTab) {
            0 -> {
                val routes = listOf(
                    Triple("GET", "/api/health", "Public • Reachability & server status"),
                    Triple("GET", "/api/ready", "Public • Database & Vault readiness check"),
                    Triple("GET", "/api/metrics", "Public • Live traffic, latency & hardware metrics"),
                    Triple("GET", "/sites/<site>/<file>", "Public • Static web hosting from /sites/"),
                    Triple("GET", "/api/v1/docs", "Public • Machine-readable API schema"),
                    Triple("POST", "/api/v1/apps/connect", "Key • Send request to Admin (Accept / Reject)"),
                    Triple("POST", "/api/v1/apps/test", "Key • Verify auth, scopes & approval status"),
                    Triple("GET", "/api/v1/apps/me", "Key • Isolated app quota, DB ID & status"),
                    Triple("GET/POST", "/api/v1/apps/me/storage", "STORAGE • Isolated /apps/<appId>/ Vault files"),
                    Triple("GET/POST/DELETE", "/api/v1/apps/me/database", "DATABASE • Isolated SQLite records (?id=<id>)"),
                    Triple("POST", "/api/v1/apps/me/ai", "AI • Query Janiverse OS local hybrid AI engine"),
                    Triple("POST", "/api/v1/apps/me/notify", "NOTIFICATIONS • Send alert to ALERTS channel")
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        GlassCard(accentColor = if (serverState.isRunning) StatusOnline else StatusWarning) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StatusPill(
                                    if (serverState.isRunning) "GATEWAY ONLINE" else "GATEWAY STOPPED",
                                    if (serverState.isRunning) StatusOnline else StatusWarning
                                )
                                OutlinedButton(onClick = { copyToClipboard(context, "Gateway URL", lanBase) }) {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy URL")
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(lanBase, style = MaterialTheme.typography.titleSmall, color = HoloCyan, fontFamily = FontFamily.Monospace)
                            Text("Headers: Authorization: Bearer <api_key>  •  X-Janiverse-App-Id: <app_id>", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                    }
                    items(routes) { (method, path, desc) ->
                        GlassCard(accentColor = HoloBlue, borderAlpha = 0.28f) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                StatusPill(method, HoloCyan)
                                Spacer(Modifier.width(8.dp))
                                Text(path, style = MaterialTheme.typography.bodyMedium, color = TextPrimary, fontFamily = FontFamily.Monospace)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(desc, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                }
            }

            1 -> {
                var urlInput by remember { mutableStateOf(localBase) }
                var appIdInput by remember { mutableStateOf(builtApps.firstOrNull()?.appId ?: "") }
                var keyInput by remember { mutableStateOf("") }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        GlassCard(accentColor = HoloCyan, borderAlpha = 0.4f) {
                            SectionHeader("Live HTTP Connection Test", "Verifies real server, auth & approval", HoloCyan)
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(value = urlInput, onValueChange = { urlInput = it }, label = { Text("Server URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(value = appIdInput, onValueChange = { appIdInput = it }, label = { Text("App ID") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(value = keyInput, onValueChange = { keyInput = it }, label = { Text("Raw API Key or Master Token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(10.dp))
                            Button(
                                onClick = { vm.testAppConnection(urlInput, appIdInput, keyInput) },
                                enabled = urlInput.isNotBlank() && keyInput.isNotBlank(),
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("gateway_run_test_button"),
                                colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                            ) {
                                Icon(Icons.Default.NetworkCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Execute Live Connection Probe", fontWeight = FontWeight.Bold)
                            }
                            testOutcome?.let { out ->
                                val c = connectorStatusColor(out.status)
                                Spacer(Modifier.height(10.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(VoidBlack)
                                        .border(1.dp, c.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                                        .padding(10.dp)
                                ) {
                                    Column {
                                        StatusPill(out.status, c)
                                        Spacer(Modifier.height(6.dp))
                                        Text(out.details, style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontFamily = FontFamily.Monospace)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                val totalCount = usageLogs.size
                val errorCount = usageLogs.count { it.statusCode >= 400 }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                StatusPill("$totalCount REQ", HoloCyan)
                                StatusPill("$errorCount ERR", if (errorCount > 0) StatusOffline else StatusOnline)
                            }
                            IconButton(onClick = { vm.clearApiUsageLogs() }) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = "Clear analytics logs", tint = TextMuted)
                            }
                        }
                    }
                    if (usageLogs.isEmpty()) {
                        item {
                            GlassCard(accentColor = BorderSubtle, borderAlpha = 0.25f) {
                                Text("No /api/v1/* gateway calls logged yet. Run a live connection test or call from an external app.", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                            }
                        }
                    } else {
                        items(usageLogs.take(80), key = { it.id }) { log ->
                            val c = if (log.statusCode in 200..299) StatusOnline else if (log.statusCode == 429) StatusWarning else StatusOffline
                            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestamp))
                            GlassCard(accentColor = c, borderAlpha = 0.25f) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("${log.method} ${log.endpoint}", style = MaterialTheme.typography.bodySmall, color = TextPrimary, fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    StatusPill("${log.statusCode}", c)
                                }
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "${log.appId} • ${log.keyPrefix.ifBlank { "no-key" }} • ${log.latencyMs}ms • ${log.remoteIp} • $ts",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
