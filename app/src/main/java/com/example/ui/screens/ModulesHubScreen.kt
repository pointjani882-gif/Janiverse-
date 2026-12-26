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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Api
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.components.GlassCard
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.HoloBlue
import com.example.ui.theme.HoloCrimson
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.StatusOnline
import com.example.ui.theme.StatusWarning
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class ModuleTile(
    val screen: ModuleScreen,
    val icon: ImageVector,
    val accent: Color,
    val badge: String
)

@Composable
fun ModulesHubScreen(vm: JaniverseViewModel, isExpanded: Boolean) {
    val customDbs by vm.customDatabases.collectAsStateWithLifecycle()
    val automations by vm.automations.collectAsStateWithLifecycle()
    val auditLogs by vm.auditLogs.collectAsStateWithLifecycle()
    val managedItems by vm.managedItems.collectAsStateWithLifecycle()
    val cloudFiles by vm.cloudFiles.collectAsStateWithLifecycle()
    val commMessages by vm.commMessages.collectAsStateWithLifecycle()
    val builtApps by vm.builtApps.collectAsStateWithLifecycle()
    val apiKeys by vm.apiKeys.collectAsStateWithLifecycle()
    val connRequests by vm.connectionRequests.collectAsStateWithLifecycle()
    val apiLogs by vm.apiUsageLogs.collectAsStateWithLifecycle()

    val mediaCount = cloudFiles.count {
        !it.isFolder && (it.mimeType.startsWith("image/") || it.mimeType.startsWith("video/") || it.mimeType.startsWith("audio/"))
    }
    val backupCount = managedItems.count { it.itemType == "BACKUP" }
    val pluginCount = managedItems.count { it.itemType == "PLUGIN" && it.isEnabled }
    val siteCount = managedItems.count { it.itemType == "SITE" }
    val appCount = managedItems.count { it.itemType == "APP" }
    val pendingReqs = connRequests.count { it.status.equals("PENDING", true) }
    val activeKeys = apiKeys.count { !it.isRevoked }

    val tiles = listOf(
        ModuleTile(ModuleScreen.AI_APP_BUILDER, Icons.Default.Build, HoloCyan, "v3.0 AI"),
        ModuleTile(ModuleScreen.MY_APPS, Icons.Default.RocketLaunch, StatusOnline, "${builtApps.size} Built"),
        ModuleTile(ModuleScreen.UNIVERSAL_CONNECTOR, Icons.Default.Hub, HoloBlue, "API + SDK"),
        ModuleTile(ModuleScreen.API_KEYS, Icons.Default.Key, StatusWarning, "$activeKeys Active"),
        ModuleTile(ModuleScreen.CONNECTION_REQUESTS, Icons.Default.VerifiedUser, if (pendingReqs > 0) HoloCrimson else HoloCyan, "$pendingReqs Pend"),
        ModuleTile(ModuleScreen.GATEWAY_SDK, Icons.Default.Api, HoloCyan, "${apiLogs.size} Calls"),
        ModuleTile(ModuleScreen.DATABASE, Icons.Default.Storage, HoloBlue, "${customDbs.size} DBs"),
        ModuleTile(ModuleScreen.WEB_HOSTING, Icons.Default.Language, HoloCyan, "$siteCount Sites"),
        ModuleTile(ModuleScreen.APPLICATIONS, Icons.Default.Apps, StatusOnline, "$appCount Apps"),
        ModuleTile(ModuleScreen.AUTOMATION, Icons.Default.AutoFixHigh, StatusWarning, "${automations.size} Jobs"),
        ModuleTile(ModuleScreen.COMMUNICATION, Icons.Default.Forum, HoloCyan, "${commMessages.size} Msgs"),
        ModuleTile(ModuleScreen.MEDIA, Icons.Default.PermMedia, HoloBlue, "$mediaCount Media"),
        ModuleTile(ModuleScreen.SECURITY, Icons.Default.Security, HoloCrimson, "${auditLogs.size} Logs"),
        ModuleTile(ModuleScreen.NETWORK, Icons.Default.Router, HoloCyan, "LAN / IP"),
        ModuleTile(ModuleScreen.DEVELOPER, Icons.Default.Code, HoloBlue, "Scripts + API"),
        ModuleTile(ModuleScreen.BACKUPS, Icons.Default.Backup, StatusOnline, "$backupCount Snaps"),
        ModuleTile(ModuleScreen.PLUGINS, Icons.Default.Extension, StatusWarning, "$pluginCount Active")
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .testTag("modules_hub_screen")
    ) {
        SectionHeader(
            title = "All Server Modules",
            subtitle = "Modules 01–03 in tabs • 04–20 (v3.0 Builder & Gateway)",
            accent = HoloCyan
        )
        Spacer(Modifier.height(10.dp))
        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isExpanded) 3 else 2),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            items(tiles, key = { it.screen.code }) { tile ->
                GlassCard(
                    accentColor = tile.accent,
                    borderAlpha = 0.35f,
                    onClick = { vm.openModule(tile.screen) },
                    modifier = Modifier.testTag("module_tile_${tile.screen.code}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(tile.icon, contentDescription = tile.screen.title, tint = tile.accent, modifier = Modifier.size(26.dp))
                        StatusPill(label = tile.badge, color = tile.accent)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("MOD ${tile.screen.code}", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                    Text(
                        tile.screen.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        tile.screen.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
