package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.system.formatBytes
import com.example.system.formatUptime
import com.example.ui.JaniverseViewModel
import com.example.ui.theme.BorderSubtle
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
fun ServerControlConsoleCard(
    vm: JaniverseViewModel,
    showAccessLog: Boolean = true
) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val serverState by vm.serverState.collectAsStateWithLifecycle()

    var portText by remember { mutableStateOf(settings.serverPort.toString()) }
    var autoStart by remember { mutableStateOf(settings.autoStartServer) }
    var publicUrl by remember { mutableStateOf(settings.publicGatewayUrl) }
    var corsOrigins by remember { mutableStateOf(settings.corsAllowedOrigins) }
    var maxUploadText by remember { mutableStateOf(settings.maxUploadMb.toString()) }

    LaunchedEffect(
        settings.serverPort,
        settings.autoStartServer,
        settings.publicGatewayUrl,
        settings.corsAllowedOrigins,
        settings.maxUploadMb
    ) {
        portText = settings.serverPort.toString()
        autoStart = settings.autoStartServer
        publicUrl = settings.publicGatewayUrl
        corsOrigins = settings.corsAllowedOrigins
        maxUploadText = settings.maxUploadMb.toString()
    }

    val uptimeMs = serverState.startedAtMs?.let { (System.currentTimeMillis() - it).coerceAtLeast(0L) } ?: 0L

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // --- Live Server Metrics ---
        GlassCard(
            accentColor = if (serverState.isRunning) StatusOnline else StatusWarning,
            borderAlpha = 0.42f,
            modifier = Modifier.testTag("server_metrics_card")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "SERVER ENGINE v${serverState.serverVersion}",
                    style = MaterialTheme.typography.titleSmall,
                    color = HoloCyan
                )
                StatusPill(
                    label = if (serverState.isRunning) "ONLINE • ${formatUptime(uptimeMs)}" else "STOPPED",
                    color = if (serverState.isRunning) StatusOnline else StatusWarning
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricMiniBox("REQ", "${serverState.requestCount}", HoloCyan, Modifier.weight(1f))
                MetricMiniBox("2XX", "${serverState.total2xx}", StatusOnline, Modifier.weight(1f))
                MetricMiniBox("4XX", "${serverState.total4xx}", StatusWarning, Modifier.weight(1f))
                MetricMiniBox("5XX", "${serverState.total5xx}", StatusOffline, Modifier.weight(1f))
            }
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                MetricMiniBox("AVG", "${serverState.avgLatencyMs}ms", HoloBlue, Modifier.weight(1f))
                MetricMiniBox("CONN", "${serverState.activeConnections}", HoloCyan, Modifier.weight(1f))
                MetricMiniBox("IN", formatBytes(serverState.bytesIn), TextPrimary, Modifier.weight(1f))
                MetricMiniBox("OUT", formatBytes(serverState.bytesOut), StatusOnline, Modifier.weight(1f))
            }
            if (serverState.rateLimitHits > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Rate limit blocks (HTTP 429): ${serverState.rateLimitHits}",
                    style = MaterialTheme.typography.labelSmall,
                    color = StatusWarning
                )
            }
        }

        // --- Production Configuration ---
        GlassCard(
            accentColor = HoloBlue,
            borderAlpha = 0.4f,
            modifier = Modifier.testTag("server_config_card")
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Tune, contentDescription = null, tint = HoloCyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("SERVER CONTROL CONSOLE", style = MaterialTheme.typography.titleSmall, color = TextPrimary)
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-Start Server on Launch", style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                    Text("Runs Node A HTTP Gateway as a foreground service", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                }
                Switch(
                    checked = autoStart,
                    onCheckedChange = { autoStart = it },
                    modifier = Modifier.testTag("server_autostart_switch")
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = publicUrl,
                onValueChange = { publicUrl = it },
                label = { Text("Public Gateway URL (optional)") },
                placeholder = { Text("https://node.your-domain.com or Tailscale URL") },
                supportingText = {
                    Text(
                        "Leave blank for LAN IP. For global internet access, point Tailscale Funnel, Cloudflare Tunnel, or a VPS here.",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("server_public_url_input")
            )
            Spacer(Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = portText,
                    onValueChange = { portText = it.filter(Char::isDigit).take(5) },
                    label = { Text("Port") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("server_port_input")
                )
                OutlinedTextField(
                    value = maxUploadText,
                    onValueChange = { maxUploadText = it.filter(Char::isDigit).take(2) },
                    label = { Text("Max MB (1–50)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("server_max_mb_input")
                )
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = corsOrigins,
                onValueChange = { corsOrigins = it },
                label = { Text("CORS Allowed Origins") },
                placeholder = { Text("* or https://app1.com,https://app2.com") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("server_cors_input")
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        vm.saveServerConfig(
                            port = portText.toIntOrNull() ?: settings.serverPort,
                            autoStart = autoStart,
                            publicUrl = publicUrl,
                            corsOrigins = corsOrigins,
                            maxUploadMb = maxUploadText.toIntOrNull() ?: settings.maxUploadMb
                        )
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("server_save_config_button"),
                    colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save & Apply", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { vm.restartLocalServer() },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("server_restart_button")
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Restart")
                }
            }
        }

        // --- Live HTTP Access Log ---
        if (showAccessLog) {
            GlassCard(
                accentColor = HoloCyan,
                borderAlpha = 0.3f,
                modifier = Modifier.testTag("server_access_log_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("LIVE HTTP ACCESS LOG", style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                    StatusPill("${serverState.recentRequests.size} RECENT", HoloBlue)
                }
                Spacer(Modifier.height(6.dp))
                if (serverState.recentRequests.isEmpty()) {
                    Text(
                        "No HTTP requests captured yet. Static sites live at /sites/<name>/index.html; probes at /api/ready and /api/metrics.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        serverState.recentRequests.take(25).forEach { entry ->
                            val codeColor = when {
                                entry.statusCode in 200..299 -> StatusOnline
                                entry.statusCode == 429 -> StatusWarning
                                entry.statusCode >= 400 -> HoloCrimson
                                else -> HoloCyan
                            }
                            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(entry.timestamp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(VoidBlack.copy(alpha = 0.65f))
                                    .border(1.dp, BorderSubtle.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "${entry.method} ${entry.path}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        "${entry.latencyMs}ms • ${formatBytes(entry.bytesOut)} • ${entry.remoteIp} • $ts",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextSecondary
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                StatusPill("${entry.statusCode}", codeColor)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricMiniBox(
    label: String,
    value: String,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(VoidBlack.copy(alpha = 0.7f))
            .border(1.dp, color.copy(alpha = 0.3f), RoundedCornerShape(8.dp))
            .padding(vertical = 6.dp, horizontal = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
            Text(value, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
        }
    }
}
