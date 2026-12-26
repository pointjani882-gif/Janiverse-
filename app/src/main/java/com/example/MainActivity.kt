package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.ui.JaniverseViewModel
import com.example.ui.ModuleScreen
import com.example.ui.PrimaryTab
import com.example.ui.screens.AiAppBuilderScreen
import com.example.ui.screens.AiCenterScreen
import com.example.ui.screens.ApiKeyManagerScreen
import com.example.ui.screens.AppCenterScreen
import com.example.ui.screens.AutomationScreen
import com.example.ui.screens.BackupRecoveryScreen
import com.example.ui.screens.CloudVaultScreen
import com.example.ui.screens.CommunicationScreen
import com.example.ui.screens.ConnectionRequestsScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.DatabaseModuleScreen
import com.example.ui.screens.DeveloperCenterScreen
import com.example.ui.screens.GatewaySdkAnalyticsScreen
import com.example.ui.screens.MediaCenterScreen
import com.example.ui.screens.ModulesHubScreen
import com.example.ui.screens.MyAppsScreen
import com.example.ui.screens.NetworkCenterScreen
import com.example.ui.screens.NodesScreen
import com.example.ui.screens.PinLockScreen
import com.example.ui.screens.PluginsScreen
import com.example.ui.screens.SecurityCenterScreen
import com.example.ui.screens.UniversalConnectorScreen
import com.example.ui.screens.WebHostingScreen
import com.example.ui.theme.DeepSpace
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.JaniverseTheme
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.VoidBlack

class MainActivity : ComponentActivity() {
    private val vm: JaniverseViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        setContent {
            JaniverseTheme {
                JaniverseApp(vm)
            }
        }
    }
}

private fun PrimaryTab.icon(selected: Boolean): ImageVector = when (this) {
    PrimaryTab.CORE -> if (selected) Icons.Filled.Dashboard else Icons.Outlined.Dashboard
    PrimaryTab.AI -> if (selected) Icons.Filled.AutoAwesome else Icons.Outlined.AutoAwesome
    PrimaryTab.CLOUD -> if (selected) Icons.Filled.Cloud else Icons.Outlined.Cloud
    PrimaryTab.MODULES -> if (selected) Icons.Filled.GridView else Icons.Outlined.GridView
    PrimaryTab.NODES -> if (selected) Icons.Filled.Hub else Icons.Outlined.Hub
}

@Composable
fun JaniverseApp(vm: JaniverseViewModel) {
    val selectedTab by vm.selectedTab.collectAsStateWithLifecycle()
    val activeModule by vm.activeModule.collectAsStateWithLifecycle()
    val isLocked by vm.isLocked.collectAsStateWithLifecycle()
    val toastMsg by vm.toastMessage.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(toastMsg) {
        val msg = toastMsg
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.clearToast()
        }
    }

    if (isLocked) {
        PinLockScreen(vm)
        return
    }

    BackHandler(enabled = activeModule != null) {
        vm.closeModule()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(VoidBlack)
    ) {
        // Subtle holographic circuit grid backdrop
        val previewBg = if (LocalInspectionMode.current) painterResource(R.drawable.img_janiverse_core_bg_1798286497638) else null
        AsyncImage(
            model = R.drawable.img_janiverse_core_bg_1798286497638,
            contentDescription = null,
            placeholder = previewBg,
            error = previewBg,
            contentScale = ContentScale.Crop,
            alpha = 0.42f,
            modifier = Modifier.fillMaxSize()
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 700.dp

            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                bottomBar = {
                    if (!isExpanded && activeModule == null) {
                        NavigationBar(
                            containerColor = DeepSpace.copy(alpha = 0.94f),
                            contentColor = HoloCyan
                        ) {
                            PrimaryTab.entries.forEach { tab ->
                                val selected = selectedTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { vm.selectTab(tab) },
                                    modifier = Modifier.testTag("nav_${tab.name.lowercase()}"),
                                    icon = {
                                        Icon(tab.icon(selected), contentDescription = tab.label)
                                    },
                                    label = {
                                        Text(tab.label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = VoidBlack,
                                        selectedTextColor = HoloCyan,
                                        indicatorColor = HoloCyan,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted
                                    )
                                )
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (isExpanded) {
                        NavigationRail(
                            containerColor = DeepSpace.copy(alpha = 0.9f),
                            contentColor = HoloCyan,
                            modifier = Modifier.windowInsetsPadding(WindowInsets(0))
                        ) {
                            PrimaryTab.entries.forEach { tab ->
                                val selected = activeModule == null && selectedTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { vm.selectTab(tab) },
                                    icon = { Icon(tab.icon(selected), contentDescription = tab.label) },
                                    label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                                    colors = NavigationRailItemDefaults.colors(
                                        selectedIconColor = VoidBlack,
                                        selectedTextColor = HoloCyan,
                                        indicatorColor = HoloCyan,
                                        unselectedIconColor = TextMuted,
                                        unselectedTextColor = TextMuted
                                    )
                                )
                            }
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        Crossfade(targetState = activeModule to selectedTab, label = "screen_crossfade") { (mod, tab) ->
                            if (mod != null) {
                                when (mod) {
                                    ModuleScreen.WEB_HOSTING -> WebHostingScreen(vm) { vm.closeModule() }
                                    ModuleScreen.DATABASE -> DatabaseModuleScreen(vm) { vm.closeModule() }
                                    ModuleScreen.APPLICATIONS -> AppCenterScreen(vm) { vm.closeModule() }
                                    ModuleScreen.AUTOMATION -> AutomationScreen(vm) { vm.closeModule() }
                                    ModuleScreen.COMMUNICATION -> CommunicationScreen(vm) { vm.closeModule() }
                                    ModuleScreen.MEDIA -> MediaCenterScreen(vm) { vm.closeModule() }
                                    ModuleScreen.SECURITY -> SecurityCenterScreen(vm) { vm.closeModule() }
                                    ModuleScreen.NETWORK -> NetworkCenterScreen(vm) { vm.closeModule() }
                                    ModuleScreen.DEVELOPER -> DeveloperCenterScreen(vm) { vm.closeModule() }
                                    ModuleScreen.BACKUPS -> BackupRecoveryScreen(vm) { vm.closeModule() }
                                    ModuleScreen.PLUGINS -> PluginsScreen(vm) { vm.closeModule() }
                                    ModuleScreen.AI_APP_BUILDER -> AiAppBuilderScreen(vm) { vm.closeModule() }
                                    ModuleScreen.MY_APPS -> MyAppsScreen(vm) { vm.closeModule() }
                                    ModuleScreen.UNIVERSAL_CONNECTOR -> UniversalConnectorScreen(vm) { vm.closeModule() }
                                    ModuleScreen.API_KEYS -> ApiKeyManagerScreen(vm) { vm.closeModule() }
                                    ModuleScreen.CONNECTION_REQUESTS -> ConnectionRequestsScreen(vm) { vm.closeModule() }
                                    ModuleScreen.GATEWAY_SDK -> GatewaySdkAnalyticsScreen(vm) { vm.closeModule() }
                                }
                            } else {
                                when (tab) {
                                    PrimaryTab.CORE -> DashboardScreen(vm, isExpanded = isExpanded)
                                    PrimaryTab.AI -> AiCenterScreen(vm)
                                    PrimaryTab.CLOUD -> CloudVaultScreen(vm)
                                    PrimaryTab.MODULES -> ModulesHubScreen(vm, isExpanded = isExpanded)
                                    PrimaryTab.NODES -> NodesScreen(vm)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
