package com.example.ui.screens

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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.R
import com.example.data.db.NodeEntity
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.statusColorFor
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.VoidBlack

@Composable
fun NodesScreen(vm: JaniverseViewModel) {
    val nodes by vm.nodes.collectAsStateWithLifecycle()
    val isPinging by vm.isPinging.collectAsStateWithLifecycle()
    var editNode by remember { mutableStateOf<NodeEntity?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("nodes_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(accentColor = HoloCyan, borderAlpha = 0.42f) {
                val preview = if (LocalInspectionMode.current) painterResource(R.drawable.img_node_topology_1798286496345) else null
                AsyncImage(
                    model = R.drawable.img_node_topology_1798286496345,
                    contentDescription = "Three node topology",
                    placeholder = preview,
                    error = preview,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxWidth().height(150.dp).clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("HYBRID 3-NODE CLUSTER", style = MaterialTheme.typography.titleLarge, color = TextPrimary)
                        Text("Node A runs standalone. B & C are optional.", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Button(
                        onClick = { vm.refreshNodes() },
                        enabled = !isPinging,
                        modifier = Modifier.testTag("ping_all_nodes_button"),
                        colors = ButtonDefaults.buttonColors(containerColor = HoloCyan, contentColor = VoidBlack)
                    ) {
                        if (isPinging) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = VoidBlack)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ping All")
                        }
                    }
                }
            }
        }

        item {
            SectionHeader(title = "Compute Nodes", subtitle = "Real HTTP /api/health latency probe", accent = HoloBlue)
        }

        items(nodes, key = { it.id }) { node ->
            val icon = when (node.id) {
                "node_a" -> Icons.Default.PhoneAndroid
                "node_b" -> Icons.Default.Cloud
                else -> Icons.Default.Computer
            }
            val accent = when (node.id) {
                "node_a" -> HoloCyan
                "node_b" -> HoloBlue
                else -> HoloCrimson
            }
            GlassCard(accentColor = accent, borderAlpha = 0.38f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, contentDescription = node.name, tint = accent, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(node.name, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        Text(node.role, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    StatusPill(label = node.status, color = statusColorFor(node.status))
                }
                Spacer(Modifier.height(8.dp))
                Text("Specs: ${node.specs}", style = MaterialTheme.typography.bodySmall, color = TextMuted)
                Text(
                    "Endpoint: ${node.endpointUrl.ifBlank { "Not configured (standalone mode)" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Latency: ${if (node.lastLatencyMs >= 0) "${node.lastLatencyMs} ms" else "—"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    if (node.id != "node_a") {
                        IconButton(onClick = { editNode = node }) {
                            Icon(Icons.Default.Edit, contentDescription = "Configure node", tint = accent, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        TextButton(onClick = { vm.openModule(ModuleScreen.DEVELOPER) }) {
                            Text("API Docs")
                        }
                    }
                }
            }
        }

        item {
            GlassCard(accentColor = HoloBlue, onClick = { vm.openModule(ModuleScreen.DEVELOPER) }) {
                Text("NEED DEPLOYMENT SCRIPTS?", style = MaterialTheme.typography.titleSmall, color = HoloCyan)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Open Developer Center (Module 12) for Termux, VPS Docker Compose, Caddy HTTPS, FastAPI starter, and Node C Ollama setup kits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
        }
    }

    editNode?.let { node ->
        var endpoint by remember(node.id) { mutableStateOf(node.endpointUrl) }
        var token by remember(node.id) { mutableStateOf(node.authToken) }
        AlertDialog(
            onDismissRequest = { editNode = null },
            title = { Text("Configure ${node.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Leave blank to keep Node A 100% standalone. Or enter your own self-hosted server URL (LAN / Tailscale).", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    OutlinedTextField(value = endpoint, onValueChange = { endpoint = it }, label = { Text("Endpoint URL (e.g. http://100.x.y.z:8000)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = token, onValueChange = { token = it }, label = { Text("Optional Bearer Token") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = {
                    vm.updateNode(node, endpoint, token)
                    editNode = null
                }) { Text("Save & Ping") }
            },
            dismissButton = { TextButton(onClick = { editNode = null }) { Text("Cancel") } }
        )
    }
}
