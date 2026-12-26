package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.system.formatBytes
import com.example.system.formatUptime
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.PrimaryTab
import com.example.ui.components.GlassCard
import com.example.ui.components.HologramCoreOrb
import com.example.ui.components.HologramGauge
import com.example.ui.components.QuickActionChip
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.statusColorFor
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

@Composable
fun DashboardScreen(
    vm: JaniverseViewModel,
    isExpanded: Boolean
) {
    val context = LocalContext.current
    val clock by vm.clockText.collectAsStateWithLifecycle()
    val date by vm.dateText.collectAsStateWithLifecycle()
    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val serverState by vm.serverState.collectAsStateWithLifecycle()
    val nodes by vm.nodes.collectAsStateWithLifecycle()
    val customDbs by vm.customDatabases.collectAsStateWithLifecycle()
    val customRecords by vm.customRecords.collectAsStateWithLifecycle()
    val cloudFiles by vm.cloudFiles.collectAsStateWithLifecycle()
    val vaultBytes by vm.vaultTotalBytes.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val isAiProcessing by vm.isAiProcessing.collectAsStateWithLifecycle()
    val builtApps by vm.builtApps.collectAsStateWithLifecycle()
    val connectionRequests by vm.connectionRequests.collectAsStateWithLifecycle()
    val pendingReqCount = connectionRequests.count { it.status.equals("PENDING", true) }

    val serverUrl = settings.publicGatewayUrl.trim().trimEnd('/')
        .ifBlank { "http://${telemetry.localIpv4}:${settings.serverPort}" }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        vm.toggleLocalServer(true)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // --- Holographic Command Header + Live Clock ---
        item {
            GlassCard(
                accentColor = if (serverState.isRunning) StatusOnline else HoloCyan,
                borderAlpha = 0.45f
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        StatusPill(
                            label = "100% SELF-HOSTED • OWN DB & CLOUD",
                            color = HoloCyan
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "JANIVERSE OS",
                            style = MaterialTheme.typography.displayMedium.copy(
                                letterSpacing = 2.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = TextPrimary
                        )
                        Text(
                            text = clock.ifEmpty { "00:00:00" },
                            style = MaterialTheme.typography.headlineLarge.copy(
                                color = HoloCyan,
                                letterSpacing = 2.sp
                            ),
                            modifier = Modifier.testTag("live_digital_clock")
                        )
                        Text(
                            text = date,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextMuted
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "${telemetry.deviceModel} • Android ${telemetry.androidVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    HologramCoreOrb(
                        isProcessing = isAiProcessing || serverState.isRunning,
                        size = if (isExpanded) 136.dp else 112.dp,
                        modifier = Modifier
                            .clickable { vm.selectTab(PrimaryTab.AI) }
                            .testTag("dashboard_holo_orb")
                    )
                }
            }
        }

        // --- Live Pending Connection Request Banner ---
        if (pendingReqCount > 0) {
            item {
                GlassCard(
                    accentColor = HoloCrimson,
                    borderAlpha = 0.65f,
                    onClick = { vm.openModule(ModuleScreen.CONNECTION_REQUESTS) },
                    modifier = Modifier.testTag("dashboard_pending_request_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = "Pending connection requests",
                                tint = HoloCrimson,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(
                                    "$pendingReqCount NEW CONNECTION REQUEST${if (pendingReqCount > 1) "S" else ""}",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = HoloCrimson
                                )
                                Text(
                                    "Tap to review app permissions, Accept, or Reject",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextPrimary
                                )
                            }
                        }
                        StatusPill("REVIEW", HoloCrimson)
                    }
                }
            }
        }

        // --- Quick Actions Row ---
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    QuickActionChip(
                        label = "Own Database",
                        icon = Icons.Default.Storage,
                        accent = HoloBlue,
                        onClick = { vm.openModule(ModuleScreen.DATABASE) }
                    )
                }
                item {
                    QuickActionChip(
                        label = "Cloud Vault",
                        icon = Icons.Default.CloudDone,
                        accent = HoloCyan,
                        onClick = { vm.selectTab(PrimaryTab.CLOUD) }
                    )
                }
                item {
                    QuickActionChip(
                        label = "AI Core",
                        icon = Icons.Default.AutoAwesome,
                        accent = HoloCrimson,
                        onClick = { vm.selectTab(PrimaryTab.AI) }
                    )
                }
                item {
                    QuickActionChip(
                        label = "AI App Builder",
                        icon = Icons.Default.Build,
                        accent = HoloCyan,
                        onClick = { vm.openModule(ModuleScreen.AI_APP_BUILDER) },
                        modifier = Modifier.testTag("quick_ai_app_builder")
                    )
                }
                item {
                    QuickActionChip(
                        label = if (builtApps.isEmpty()) "Connector" else "Apps (${builtApps.size})",
                        icon = Icons.Default.Hub,
                        accent = HoloBlue,
                        onClick = {
                            vm.openModule(if (builtApps.isEmpty()) ModuleScreen.UNIVERSAL_CONNECTOR else ModuleScreen.MY_APPS)
                        },
                        modifier = Modifier.testTag("quick_connector")
                    )
                }
                if (pendingReqCount > 0) {
                    item {
                        QuickActionChip(
                            label = "Pending ($pendingReqCount)",
                            icon = Icons.Default.VerifiedUser,
                            accent = HoloCrimson,
                            onClick = { vm.openModule(ModuleScreen.CONNECTION_REQUESTS) },
                            modifier = Modifier.testTag("quick_pending_requests")
                        )
                    }
                }
                item {
                    QuickActionChip(
                        label = "Backup Now",
                        icon = Icons.Default.Backup,
                        accent = StatusOnline,
                        onClick = { vm.createBackup("Dashboard Snapshot") }
                    )
                }
                if (settings.adminPinEnabled) {
                    item {
                        QuickActionChip(
                            label = "Lock",
                            icon = Icons.Default.Lock,
                            accent = StatusWarning,
                            onClick = { vm.lockNow() }
                        )
                    }
                }
            }
        }

        // --- Real Node A Embedded HTTP Server Card ---
        item {
            GlassCard(
                accentColor = if (serverState.isRunning) StatusOnline else HoloCrimson,
                borderAlpha = 0.4f
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Dns,
                            contentDescription = "Node A Server",
                            tint = if (serverState.isRunning) StatusOnline else HoloCrimson,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "NODE A HTTP SERVER",
                                style = MaterialTheme.typography.titleSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = if (serverState.isRunning) "ONLINE • $serverUrl" else "STOPPED • Port ${settings.serverPort}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (serverState.isRunning) StatusOnline else TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Switch(
                        checked = serverState.isRunning,
                        onCheckedChange = { enable ->
                            if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                val granted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!granted) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    vm.toggleLocalServer(true)
                                }
                            } else {
                                vm.toggleLocalServer(enable)
                            }
                        },
                        modifier = Modifier.testTag("node_a_server_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = VoidBlack,
                            checkedTrackColor = StatusOnline,
                            uncheckedThumbColor = TextSecondary,
                            uncheckedTrackColor = VoidBlack
                        )
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Req: ${serverState.requestCount} • ${serverState.lastRequestInfo}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Janiverse URL", serverUrl))
                            Toast.makeText(context, "Copied $serverUrl", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.testTag("copy_server_url_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy server URL",
                            tint = HoloCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { vm.restartLocalServer() },
                        modifier = Modifier.testTag("dashboard_restart_server_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.RestartAlt,
                            contentDescription = "Restart Node A Server",
                            tint = StatusOnline,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { vm.openModule(ModuleScreen.DEVELOPER) },
                        modifier = Modifier.testTag("open_api_tester_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Terminal,
                            contentDescription = "Open Server Console & API Tester",
                            tint = HoloBlue,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                serverState.error?.let { err ->
                    Spacer(Modifier.height(4.dp))
                    Text(err, style = MaterialTheme.typography.bodySmall, color = StatusOffline)
                }
            }
        }

        // --- Live Hardware Telemetry Gauges ---
        item {
            SectionHeader(
                title = "Live Device Telemetry",
                subtitle = "Real Android readings • Uptime ${formatUptime(telemetry.uptimeMs)}",
                accent = HoloCyan,
                trailing = {
                    IconButton(onClick = { vm.refreshStats() }) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh telemetry",
                            tint = HoloCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            )
            GlassCard(accentColor = HoloBlue) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    HologramGauge(
                        label = "RAM",
                        valueText = "${(telemetry.ramUsedFraction * 100).toInt()}%",
                        subText = "${formatBytes(telemetry.ramUsedBytes)}/${formatBytes(telemetry.ramTotalBytes)}",
                        fraction = telemetry.ramUsedFraction,
                        color = HoloCyan
                    )
                    HologramGauge(
                        label = "STORAGE",
                        valueText = "${(telemetry.storageUsedFraction * 100).toInt()}%",
                        subText = "${formatBytes(telemetry.storageFreeBytes)} free",
                        fraction = telemetry.storageUsedFraction,
                        color = HoloBlue
                    )
                    HologramGauge(
                        label = "BATTERY",
                        valueText = if (telemetry.batteryPercent >= 0) "${telemetry.batteryPercent}%" else "N/A",
                        subText = "${telemetry.batteryTempC}°C • ${if (telemetry.isCharging) "CHG" else "BAT"}",
                        fraction = (telemetry.batteryPercent.coerceAtLeast(0)) / 100f,
                        color = if (telemetry.batteryPercent in 0..20) HoloCrimson else StatusOnline
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TelemetryMiniChip(
                        icon = Icons.Default.Memory,
                        text = "${telemetry.cpuCores} Cores • ${telemetry.cpuLoadPercent?.let { "$it%" } ?: "SELinux"}"
                    )
                    TelemetryMiniChip(
                        icon = Icons.Default.Security,
                        text = "${telemetry.networkType} • ${telemetry.localIpv4}"
                    )
                }
            }
        }

        // --- Built-in Self-Hosted DB & Cloud Summary ---
        item {
            SectionHeader(
                title = "Own Local Infrastructure",
                subtitle = "No external database or cloud connected",
                accent = HoloBlue
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("card_own_database"),
                    accentColor = HoloBlue,
                    onClick = { vm.openModule(ModuleScreen.DATABASE) }
                ) {
                    Icon(Icons.Default.Storage, contentDescription = "Own Database", tint = HoloBlue, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("OWN DATABASE", style = MaterialTheme.typography.labelSmall, color = HoloBlue)
                    Text("${customDbs.size} DB • ${customRecords.size} Rows", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text("SQLite WAL Local", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
                GlassCard(
                    modifier = Modifier
                        .weight(1f)
                        .testTag("card_own_cloud"),
                    accentColor = HoloCyan,
                    onClick = { vm.selectTab(PrimaryTab.CLOUD) }
                ) {
                    Icon(Icons.Default.CloudDone, contentDescription = "Own Cloud Vault", tint = HoloCyan, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("OWN CLOUD VAULT", style = MaterialTheme.typography.labelSmall, color = HoloCyan)
                    val realFiles = cloudFiles.count { !it.isFolder }
                    Text("$realFiles Files", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                    Text("${formatBytes(vaultBytes)} saved", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                }
            }
        }

        // --- Hybrid 3-Node Topology Visual ---
        item {
            SectionHeader(
                title = "Hybrid Node Topology",
                subtitle = "Node A active • B & C optional",
                accent = HoloCrimson,
                trailing = {
                    StatusPill(
                        label = "VIEW NODES",
                        color = HoloCyan,
                        modifier = Modifier.clickable { vm.selectTab(PrimaryTab.NODES) }
                    )
                }
            )
            GlassCard(
                accentColor = HoloCyan,
                onClick = { vm.selectTab(PrimaryTab.NODES) }
            ) {
                val previewPainter = if (LocalInspectionMode.current) painterResource(R.drawable.img_node_topology_1798286496345) else null
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(145.dp)
                        .clip(RoundedCornerShape(12.dp))
                ) {
                    AsyncImage(
                        model = R.drawable.img_node_topology_1798286496345,
                        contentDescription = "Three-node Janiverse architecture illustration",
                        placeholder = previewPainter,
                        error = previewPainter,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, VoidBlack.copy(alpha = 0.7f))
                                )
                            )
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    nodes.forEach { n ->
                        val c = statusColorFor(n.status)
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(VoidBlack.copy(alpha = 0.55f))
                                .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                                .padding(8.dp)
                        ) {
                            Text(
                                text = n.name.substringBefore(" •"),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                            Text(
                                text = n.status,
                                style = MaterialTheme.typography.labelSmall,
                                color = c,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // --- Recent Audit Activity ---
        item {
            SectionHeader(
                title = "Security & System Feed",
                subtitle = "Real local audit log entries",
                accent = StatusOnline,
                trailing = {
                    IconButton(onClick = { vm.openModule(ModuleScreen.SECURITY) }) {
                        Icon(Icons.Default.PlayArrow, contentDescription = "Open Security Center", tint = StatusOnline)
                    }
                }
            )
        }
        items(auditLogs.take(5), key = { it.id }) { log ->
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(log.timestamp))
            val c = statusColorFor(log.severity)
            GlassCard(accentColor = c, borderAlpha = 0.25f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${log.category} • ${log.action}", style = MaterialTheme.typography.titleSmall, color = c)
                    Text(ts, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Spacer(Modifier.height(3.dp))
                Text(log.details, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun TelemetryMiniChip(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}
