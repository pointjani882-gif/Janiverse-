package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ConnectionTestOutcome
import com.example.data.CreatedAppBundle
import com.example.data.DatabaseStats
import com.example.data.IssuedKeyBundle
import com.example.data.JaniverseRepository
import com.example.data.ai.ProposedAdminAction
import com.example.data.db.ApiKeyEntity
import com.example.data.db.ApiUsageLogEntity
import com.example.data.db.AuditLogEntity
import com.example.data.db.AutomationTaskEntity
import com.example.data.db.BuiltAppEntity
import com.example.data.db.ChatMessageEntity
import com.example.data.db.CloudFileEntity
import com.example.data.db.CommMessageEntity
import com.example.data.db.ConnectionRequestEntity
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.CustomRecordEntity
import com.example.data.db.ManagedItemEntity
import com.example.data.db.MemoryNoteEntity
import com.example.data.db.NodeEntity
import com.example.data.prefs.JaniverseSettings
import com.example.system.DeviceTelemetry
import com.example.system.ExternalDriveFile
import com.example.system.LocalServerState
import com.example.system.NodeAServerService
import com.example.system.formatBytes
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PrimaryTab(val label: String) {
    CORE("Core"),
    AI("AI Core"),
    CLOUD("Cloud"),
    MODULES("Modules"),
    NODES("Nodes")
}

enum class ModuleScreen(val code: String, val title: String, val subtitle: String) {
    WEB_HOSTING("04", "Web Hosting", "Sites, domains & Caddy/Nginx configs"),
    DATABASE("05", "Database Center", "Own SQLite DB, custom tables & stats"),
    APPLICATIONS("06", "App Center", "Node A services & deployment registry"),
    AUTOMATION("07", "Automation Engine", "Executable workflows & run history"),
    COMMUNICATION("08", "Communication", "Local admin channel & node events"),
    MEDIA("09", "Media Center", "Photos, videos & audio in your Cloud"),
    SECURITY("10", "Security Center", "Admin PIN, API token & audit logs"),
    NETWORK("11", "Network Center", "Interfaces, IPs, probes & latency"),
    DEVELOPER("12", "Developer Center", "Scripts, Docker kits & live API test"),
    BACKUPS("13", "Backup & Recovery", "SHA-256 snapshots & restore"),
    PLUGINS("14", "Plugin Ecosystem", "Modular runtime toggles & webhooks"),
    AI_APP_BUILDER("15", "AI App Builder", "Build & auto-register real apps"),
    MY_APPS("16", "My Applications", "Isolated apps, permissions & status"),
    UNIVERSAL_CONNECTOR("17", "Universal Connector", "Connect external apps & SDKs"),
    API_KEYS("18", "API Key Manager", "Scoped hashed keys & rate limits"),
    CONNECTION_REQUESTS("19", "Connection Requests", "Approve, reject & suspend apps"),
    GATEWAY_SDK("20", "SDK & API Gateway", "SDKs, /api/v1 docs & analytics")
}

class JaniverseViewModel(application: Application) : AndroidViewModel(application) {
    val repo = JaniverseRepository(application)

    // --- Navigation State ---
    private val _selectedTab = MutableStateFlow(PrimaryTab.CORE)
    val selectedTab: StateFlow<PrimaryTab> = _selectedTab.asStateFlow()

    private val _activeModule = MutableStateFlow<ModuleScreen?>(null)
    val activeModule: StateFlow<ModuleScreen?> = _activeModule.asStateFlow()

    // --- Real-time Clock & Hardware Telemetry ---
    private val _clockText = MutableStateFlow("")
    val clockText: StateFlow<String> = _clockText.asStateFlow()

    private val _dateText = MutableStateFlow("")
    val dateText: StateFlow<String> = _dateText.asStateFlow()

    private val _telemetry = MutableStateFlow(repo.telemetry.snapshot())
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    // --- Settings & Security Gate ---
    val settings: StateFlow<JaniverseSettings> = repo.prefs.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), JaniverseSettings())

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private var lockChecked = false
    private var autoStartChecked = false

    // --- Embedded Node A HTTP Server ---
    val serverState: StateFlow<LocalServerState> = repo.localServer.state

    // --- Reactive Room Database Flows ---
    val chatMessages: StateFlow<List<ChatMessageEntity>> = repo.dao.observeChatMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val memoryNotes: StateFlow<List<MemoryNoteEntity>> = repo.dao.observeMemoryNotes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val cloudFiles: StateFlow<List<CloudFileEntity>> = repo.dao.observeAllCloudFiles()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customDatabases: StateFlow<List<CustomDatabaseEntity>> = repo.dao.observeCustomDatabases()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val customRecords: StateFlow<List<CustomRecordEntity>> = repo.dao.observeAllCustomRecords()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val automations: StateFlow<List<AutomationTaskEntity>> = repo.dao.observeAutomations()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditLogEntity>> = repo.dao.observeAuditLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val nodes: StateFlow<List<NodeEntity>> = repo.dao.observeNodes()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val managedItems: StateFlow<List<ManagedItemEntity>> = repo.dao.observeAllManagedItems()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val commMessages: StateFlow<List<CommMessageEntity>> = repo.dao.observeCommMessages()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // --- V3.0 Reactive Flows ---
    val builtApps: StateFlow<List<BuiltAppEntity>> = repo.dao.observeBuiltApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val apiKeys: StateFlow<List<ApiKeyEntity>> = repo.dao.observeApiKeys()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val connectionRequests: StateFlow<List<ConnectionRequestEntity>> = repo.dao.observeConnectionRequests()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val apiUsageLogs: StateFlow<List<ApiUsageLogEntity>> = repo.dao.observeApiUsageLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _lastBuiltBundle = MutableStateFlow<CreatedAppBundle?>(null)
    val lastBuiltBundle: StateFlow<CreatedAppBundle?> = _lastBuiltBundle.asStateFlow()

    private val _revealedOneTimeKey = MutableStateFlow<IssuedKeyBundle?>(null)
    val revealedOneTimeKey: StateFlow<IssuedKeyBundle?> = _revealedOneTimeKey.asStateFlow()

    private val _connectionTestOutcome = MutableStateFlow<ConnectionTestOutcome?>(null)
    val connectionTestOutcome: StateFlow<ConnectionTestOutcome?> = _connectionTestOutcome.asStateFlow()

    private val _isBuildingApp = MutableStateFlow(false)
    val isBuildingApp: StateFlow<Boolean> = _isBuildingApp.asStateFlow()

    private val _isVaultBusy = MutableStateFlow(false)
    val isVaultBusy: StateFlow<Boolean> = _isVaultBusy.asStateFlow()

    private val _vaultTransferStatus = MutableStateFlow("")
    val vaultTransferStatus: StateFlow<String> = _vaultTransferStatus.asStateFlow()

    // --- External Drive / SD Card / PC Folder State ---
    private val _isExternalDriveConnected = MutableStateFlow(false)
    val isExternalDriveConnected: StateFlow<Boolean> = _isExternalDriveConnected.asStateFlow()

    private val _externalDriveFiles = MutableStateFlow<List<ExternalDriveFile>>(emptyList())
    val externalDriveFiles: StateFlow<List<ExternalDriveFile>> = _externalDriveFiles.asStateFlow()

    // --- Dynamic Screen State ---
    private val _isAiProcessing = MutableStateFlow(false)
    val isAiProcessing: StateFlow<Boolean> = _isAiProcessing.asStateFlow()

    private val _useExternalAi = MutableStateFlow(false)
    val useExternalAi: StateFlow<Boolean> = _useExternalAi.asStateFlow()

    private val _pendingAction = MutableStateFlow<ProposedAdminAction?>(null)
    val pendingAction: StateFlow<ProposedAdminAction?> = _pendingAction.asStateFlow()

    private val _dbStats = MutableStateFlow<DatabaseStats?>(null)
    val dbStats: StateFlow<DatabaseStats?> = _dbStats.asStateFlow()

    private val _sqlQueryOutput = MutableStateFlow<String>("")
    val sqlQueryOutput: StateFlow<String> = _sqlQueryOutput.asStateFlow()

    private val _vaultTotalBytes = MutableStateFlow(0L)
    val vaultTotalBytes: StateFlow<Long> = _vaultTotalBytes.asStateFlow()

    private val _apiTestOutput = MutableStateFlow("")
    val apiTestOutput: StateFlow<String> = _apiTestOutput.asStateFlow()

    private val _toastMessage = MutableStateFlow<String?>(null)
    val toastMessage: StateFlow<String?> = _toastMessage.asStateFlow()

    private val _isPinging = MutableStateFlow(false)
    val isPinging: StateFlow<Boolean> = _isPinging.asStateFlow()

    init {
        viewModelScope.launch {
            NodeAServerService.attachServer(repo.localServer) {
                viewModelScope.launch { refreshNodes() }
            }
            repo.prefs.ensureServerToken()
            repo.prefs.settingsFlow.collect { s ->
                if (!lockChecked) {
                    lockChecked = true
                    _isLocked.value = s.adminPinEnabled
                }
                if (!autoStartChecked) {
                    autoStartChecked = true
                    if (s.autoStartServer && !repo.localServer.state.value.isRunning) {
                        repo.localServer.start(s.serverPort)
                        NodeAServerService.startService(getApplication(), s.serverPort)
                    }
                }
                if (s.externalDriveUri.isNotBlank()) {
                    refreshExternalDriveInternal(s.externalDriveUri)
                } else {
                    _isExternalDriveConnected.value = false
                    _externalDriveFiles.value = emptyList()
                }
            }
        }
        startClockAndTelemetryLoop()
        refreshStats()
    }

    private fun startClockAndTelemetryLoop() {
        val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        val dateFmt = SimpleDateFormat("EEE, dd MMM yyyy", Locale.US)
        viewModelScope.launch {
            var tick = 0
            while (isActive) {
                val now = Date()
                _clockText.value = timeFmt.format(now)
                _dateText.value = dateFmt.format(now).uppercase(Locale.US)
                if (tick % 3 == 0) {
                    _telemetry.value = repo.telemetry.snapshot()
                }
                tick++
                delay(1000L)
            }
        }
    }

    fun selectTab(tab: PrimaryTab) {
        _activeModule.value = null
        _selectedTab.value = tab
        if (tab == PrimaryTab.CLOUD) {
            refreshVaultSize()
            refreshExternalDrive()
        }
    }

    fun openModule(module: ModuleScreen) {
        _activeModule.value = module
        if (module == ModuleScreen.DATABASE) refreshDbStats()
        if (module == ModuleScreen.MEDIA) refreshVaultSize()
    }

    fun closeModule() {
        _activeModule.value = null
    }

    fun clearToast() {
        _toastMessage.value = null
    }

    private fun notify(msg: String) {
        _toastMessage.value = msg
    }

    fun refreshStats() {
        refreshDbStats()
        refreshVaultSize()
    }

    fun refreshDbStats() {
        viewModelScope.launch {
            _dbStats.value = repo.inspectDatabase()
        }
    }

    fun refreshVaultSize() {
        viewModelScope.launch {
            _vaultTotalBytes.value = repo.cloud.totalVaultBytes()
        }
    }

    // --- PIN Lock ---
    fun unlockWithPin(pin: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = repo.prefs.verifyPin(pin)
            if (ok) {
                _isLocked.value = false
                repo.log("SECURITY", "INFO", "ADMIN_UNLOCK", "Admin unlocked Janiverse OS locally")
            } else {
                repo.log("SECURITY", "WARN", "ADMIN_UNLOCK_FAILED", "Invalid local PIN entered")
            }
            onResult(ok)
        }
    }

    fun setAdminPin(pin: String) {
        viewModelScope.launch {
            if (pin.length < 4) {
                notify("PIN must be at least 4 digits.")
                return@launch
            }
            repo.prefs.setAdminPin(pin)
            repo.log("SECURITY", "INFO", "ADMIN_PIN_SET", "Local admin PIN enabled (salted SHA-256)")
            notify("Admin PIN lock enabled.")
        }
    }

    fun disableAdminPin() {
        viewModelScope.launch {
            repo.prefs.disableAdminPin()
            _isLocked.value = false
            repo.log("SECURITY", "WARN", "ADMIN_PIN_DISABLED", "Local admin PIN lock disabled")
            notify("Admin PIN lock disabled.")
        }
    }

    fun lockNow() {
        if (settings.value.adminPinEnabled) {
            _isLocked.value = true
        }
    }

    fun effectiveGatewayUrl(): String {
        val custom = settings.value.publicGatewayUrl.trim().trimEnd('/')
        return custom.ifBlank { "http://${telemetry.value.localIpv4}:${settings.value.serverPort}" }
    }

    // --- Embedded Server Controls ---
    fun toggleLocalServer(enable: Boolean) {
        viewModelScope.launch {
            if (enable) {
                repo.prefs.ensureServerToken()
                val port = settings.value.serverPort
                repo.localServer.start(port)
                NodeAServerService.startService(getApplication(), port)
                notify("Node A HTTP server starting on port $port")
            } else {
                repo.localServer.stop()
                NodeAServerService.stopService(getApplication())
                notify("Node A HTTP server stopped.")
            }
            refreshNodes()
        }
    }

    fun restartLocalServer() {
        viewModelScope.launch {
            val port = settings.value.serverPort
            repo.localServer.restart(port)
            NodeAServerService.startService(getApplication(), port)
            repo.log("SERVER", "INFO", "NODE_A_SERVER_RESTART", "Restarted Node A HTTP Gateway on port $port")
            notify("Node A HTTP server restarted on port $port.")
            refreshNodes()
        }
    }

    fun saveServerConfig(
        port: Int,
        autoStart: Boolean,
        publicUrl: String,
        corsOrigins: String,
        maxUploadMb: Int
    ) {
        viewModelScope.launch {
            val safePort = port.coerceIn(1024, 65535)
            val safeMb = maxUploadMb.coerceIn(1, 50)
            repo.prefs.updateServerConfig(
                port = safePort,
                autoStart = autoStart,
                publicUrl = publicUrl,
                corsOrigins = corsOrigins,
                maxUploadMb = safeMb
            )
            if (serverState.value.isRunning) {
                repo.localServer.restart(safePort)
                NodeAServerService.startService(getApplication(), safePort)
            }
            repo.log(
                "SERVER",
                "INFO",
                "SERVER_CONFIG_UPDATED",
                "port=$safePort, autoStart=$autoStart, maxMb=$safeMb, cors=${corsOrigins.ifBlank { "*" }}, publicUrl=${publicUrl.ifBlank { "LAN" }}"
            )
            notify("Server configuration saved & applied.")
        }
    }

    fun updateServerPort(port: Int) {
        viewModelScope.launch {
            repo.prefs.updateServerPort(port)
            if (serverState.value.isRunning) {
                val safePort = port.coerceIn(1024, 65535)
                repo.localServer.restart(safePort)
                NodeAServerService.startService(getApplication(), safePort)
            }
            repo.log("SERVER", "INFO", "SERVER_PORT_CHANGED", "Node A API port set to $port")
            notify("Server port updated to $port")
        }
    }

    fun toggleRequireToken(required: Boolean) {
        viewModelScope.launch {
            repo.prefs.setRequireServerToken(required)
            repo.log("SECURITY", "WARN", "SERVER_AUTH_TOGGLE", "Bearer token required=$required")
        }
    }

    fun regenerateBearerToken() {
        viewModelScope.launch {
            repo.prefs.regenerateServerToken()
            repo.log("SECURITY", "WARN", "TOKEN_ROTATED", "Generated new SecureRandom Bearer token")
            notify("Bearer token rotated.")
        }
    }

    // --- AI Center ---
    fun setUseExternalAi(use: Boolean) {
        _useExternalAi.value = use
    }

    fun updateLocalAiConfig(url: String, model: String) {
        viewModelScope.launch {
            repo.prefs.updateLocalAiConfig(url, model)
            repo.log("AI", "INFO", "AI_ENDPOINT_UPDATED", "Custom endpoint=${url.ifBlank { "NONE" }}, model=$model")
            notify("AI routing settings saved.")
        }
    }

    fun sendChat(prompt: String, allowPrivateContext: Boolean = false) {
        if (prompt.isBlank() || _isAiProcessing.value) return
        viewModelScope.launch {
            _isAiProcessing.value = true
            try {
                val reply = repo.sendAiPrompt(prompt, _useExternalAi.value, allowPrivateContext)
                if (reply.proposedAction != null) {
                    _pendingAction.value = reply.proposedAction
                }
            } finally {
                delay(350L)
                _isAiProcessing.value = false
            }
        }
    }

    fun dismissProposedAction() {
        _pendingAction.value = null
    }

    fun confirmProposedAction(action: ProposedAdminAction) {
        _pendingAction.value = null
        viewModelScope.launch {
            when (action.actionType) {
                "BACKUP_DB" -> createBackup("AI Approved Snapshot")
                "CLEAN_CACHE" -> {
                    val freed = repo.cloud.clearExportCache()
                    repo.log("AUTOMATION", "INFO", "AI_CLEAN_CACHE", "Freed $freed bytes")
                    notify("Temporary cache cleared.")
                }
                "PING_NODES" -> refreshNodes()
                "START_SERVER" -> toggleLocalServer(true)
                "STOP_SERVER" -> toggleLocalServer(false)
            }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repo.dao.clearChatMessages()
            repo.log("AI", "WARN", "CHAT_CLEARED", "Cleared local AI conversation history")
            notify("Chat history cleared.")
        }
    }

    fun addMemoryNote(title: String, content: String, category: String, isPrivate: Boolean) {
        if (title.isBlank() || content.isBlank()) return
        viewModelScope.launch {
            repo.dao.insertMemoryNote(
                MemoryNoteEntity(title = title.trim(), content = content.trim(), category = category, isPrivate = isPrivate)
            )
            repo.log("AI", "INFO", "MEMORY_ADDED", "Added memory note: $title")
            notify("Saved to AI Memory.")
        }
    }

    fun deleteMemoryNote(note: MemoryNoteEntity) {
        viewModelScope.launch {
            repo.dao.deleteMemoryNote(note)
            notify("Memory note removed.")
        }
    }

    // --- Personal Cloud Vault ---
    fun createVaultFolder(parentFolder: String, name: String) {
        viewModelScope.launch {
            repo.createFolder(parentFolder, name).fold(
                onSuccess = {
                    notify("Folder '${it.name}' created.")
                    refreshVaultSize()
                },
                onFailure = { notify(it.localizedMessage ?: "Failed to create folder.") }
            )
        }
    }

    fun saveNoteToCloud(folder: String, fileName: String, content: String, isPrivate: Boolean) {
        viewModelScope.launch {
            val finalName = if (fileName.contains(".")) fileName else "$fileName.txt"
            repo.saveTextToVault(folder, finalName, content, isPrivate).fold(
                onSuccess = {
                    notify("Saved '${it.name}' to your Cloud Vault.")
                    refreshVaultSize()
                },
                onFailure = { notify(it.localizedMessage ?: "Save failed.") }
            )
        }
    }

    fun importFileToCloud(uri: Uri, folder: String) {
        viewModelScope.launch {
            repo.importUriToVault(uri, folder, isPrivate = true).fold(
                onSuccess = {
                    notify("Uploaded '${it.name}' to Cloud Vault.")
                    refreshVaultSize()
                },
                onFailure = { notify(it.localizedMessage ?: "Upload failed.") }
            )
        }
    }

    fun deleteVaultItem(item: CloudFileEntity) {
        viewModelScope.launch {
            repo.deleteVaultItem(item).fold(
                onSuccess = {
                    notify("Deleted '${item.name}'.")
                    refreshVaultSize()
                },
                onFailure = { notify(it.localizedMessage ?: "Delete failed.") }
            )
        }
    }

    fun toggleVaultPrivacy(item: CloudFileEntity) {
        viewModelScope.launch {
            repo.toggleFilePrivacy(item)
            notify(if (!item.isPrivate) "Locked from external AI." else "Marked shareable with custom endpoint.")
        }
    }

    fun updateVaultText(item: CloudFileEntity, newContent: String) {
        viewModelScope.launch {
            repo.updateVaultTextFile(item, newContent).fold(
                onSuccess = {
                    refreshVaultSize()
                    notify("Updated '${it.name}' in Cloud Vault.")
                },
                onFailure = { notify(it.localizedMessage ?: "Update failed.") }
            )
        }
    }

    fun renameVaultItem(item: CloudFileEntity, newName: String) {
        viewModelScope.launch {
            repo.renameVaultItem(item, newName).fold(
                onSuccess = { notify("Renamed to '${it.name}'.") },
                onFailure = { notify(it.localizedMessage ?: "Rename failed.") }
            )
        }
    }

    fun verifyVaultFile(item: CloudFileEntity) {
        viewModelScope.launch {
            val ok = repo.verifyVaultFile(item)
            notify(if (ok) "SHA-256 PASS: ${item.name}" else "SHA-256 MISMATCH: ${item.name}")
        }
    }

    fun readVaultText(item: CloudFileEntity, onLoaded: (String) -> Unit) {
        viewModelScope.launch {
            try {
                onLoaded(repo.cloud.readTextFile(item.relativePath))
            } catch (e: Exception) {
                onLoaded("Could not preview file: ${e.localizedMessage}")
            }
        }
    }

    fun buildShareIntent(item: CloudFileEntity): Intent? {
        return try {
            repo.cloud.buildShareIntent(item.relativePath, item.mimeType)
        } catch (_: Exception) {
            notify("File unavailable for sharing.")
            null
        }
    }

    // --- Self-Hosted Custom User Databases ---
    fun createCustomDatabase(name: String, description: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.dao.insertCustomDatabase(
                CustomDatabaseEntity(
                    name = name.trim().replace(" ", "_"),
                    description = description.trim().ifBlank { "Self-hosted Janiverse local database" }
                )
            )
            repo.log("DATABASE", "INFO", "CUSTOM_DB_CREATED", "Created local DB: $name")
            refreshDbStats()
            notify("Created database '$name'.")
        }
    }

    fun deleteCustomDatabase(db: CustomDatabaseEntity) {
        viewModelScope.launch {
            repo.dao.deleteRecordsForDatabase(db.id)
            repo.dao.deleteCustomDatabase(db)
            repo.log("DATABASE", "WARN", "CUSTOM_DB_DELETED", "Deleted local DB: ${db.name}")
            refreshDbStats()
            notify("Deleted database '${db.name}'.")
        }
    }

    fun saveCustomRecord(databaseId: Long, key: String, payload: String, tag: String) {
        if (key.isBlank()) return
        viewModelScope.launch {
            repo.dao.insertCustomRecord(
                CustomRecordEntity(
                    databaseId = databaseId,
                    recordKey = key.trim(),
                    payload = payload.trim(),
                    tag = tag.trim().ifBlank { "GENERAL" }
                )
            )
            repo.log("DATABASE", "INFO", "RECORD_SAVED", "Saved record '$key' to DB#$databaseId")
            refreshDbStats()
            notify("Record saved in local DB.")
        }
    }

    fun updateCustomRecord(record: CustomRecordEntity, newKey: String, newPayload: String, newTag: String) {
        if (newKey.isBlank()) return
        viewModelScope.launch {
            repo.dao.updateCustomRecord(
                record.copy(
                    recordKey = newKey.trim(),
                    payload = newPayload.trim(),
                    tag = newTag.trim().ifBlank { "GENERAL" },
                    updatedAt = System.currentTimeMillis()
                )
            )
            repo.log("DATABASE", "INFO", "RECORD_UPDATED", "Updated record '$newKey' in DB#${record.databaseId}")
            refreshDbStats()
            notify("Record updated.")
        }
    }

    fun runSqlQuery(sql: String) {
        viewModelScope.launch {
            repo.runReadOnlySqlQuery(sql).fold(
                onSuccess = { (cols, rows) ->
                    val formatted = buildString {
                        append(cols.joinToString(" | "))
                        append("\n" + "-".repeat(32) + "\n")
                        if (rows.isEmpty()) {
                            append("(0 rows)")
                        } else {
                            rows.forEach { r ->
                                append(r.joinToString(" | ") { cell ->
                                    if (cell.length > 80) cell.take(77) + "..." else cell
                                })
                                append("\n")
                            }
                            append("\nReturned ${rows.size} row(s).")
                        }
                    }
                    _sqlQueryOutput.value = formatted
                },
                onFailure = {
                    _sqlQueryOutput.value = "ERROR: ${it.localizedMessage}"
                }
            )
        }
    }

    fun deleteCustomRecord(record: CustomRecordEntity) {
        viewModelScope.launch {
            repo.dao.deleteCustomRecord(record)
            refreshDbStats()
            notify("Record deleted.")
        }
    }

    fun exportCustomDbToVault(db: CustomDatabaseEntity) {
        viewModelScope.launch {
            val recs = customRecords.value.filter { it.databaseId == db.id }
            val json = buildString {
                append("{\n  \"database\": \"${db.name}\",\n  \"engine\": \"${db.engineLabel}\",\n  \"records\": [\n")
                recs.forEachIndexed { i, r ->
                    val safePayload = r.payload.replace("\"", "\\\"").replace("\n", "\\n")
                    append("    {\"key\": \"${r.recordKey}\", \"tag\": \"${r.tag}\", \"payload\": \"$safePayload\"}")
                    if (i < recs.lastIndex) append(",")
                    append("\n")
                }
                append("  ]\n}")
            }
            saveNoteToCloud("/exports", "${db.name}_export.json", json, isPrivate = true)
        }
    }

    // --- Nodes & Network ---
    fun refreshNodes() {
        viewModelScope.launch {
            _isPinging.value = true
            repo.pingAllNodes()
            _isPinging.value = false
        }
    }

    fun updateNode(node: NodeEntity, endpoint: String, token: String) {
        viewModelScope.launch {
            repo.dao.upsertNode(node.copy(endpointUrl = endpoint.trim(), authToken = token.trim()))
            repo.log("NETWORK", "INFO", "NODE_UPDATED", "Updated ${node.id} endpoint=${endpoint.ifBlank { "NONE" }}")
            refreshNodes()
            notify("Updated ${node.name}.")
        }
    }

    fun testEndpointUrl(url: String, token: String = "") {
        viewModelScope.launch {
            _apiTestOutput.value = "Probing $url ..."
            val (ok, output) = repo.probeUrl(url, token)
            _apiTestOutput.value = output
            repo.log("NETWORK", if (ok) "INFO" else "WARN", "URL_PROBE", "$url -> ${if (ok) "REACHABLE" else "FAILED"}")
        }
    }

    // --- Automations ---
    fun runAutomation(task: AutomationTaskEntity) {
        viewModelScope.launch {
            val res = repo.executeAutomation(task)
            refreshStats()
            notify("${task.name}: $res")
        }
    }

    fun toggleAutomation(task: AutomationTaskEntity) {
        viewModelScope.launch {
            repo.dao.updateAutomation(task.copy(isEnabled = !task.isEnabled))
        }
    }

    fun createAutomation(name: String, desc: String, actionType: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.dao.insertAutomation(
                AutomationTaskEntity(
                    name = name.trim(),
                    description = desc.trim().ifBlank { "Custom local workflow" },
                    triggerType = "MANUAL",
                    actionType = actionType
                )
            )
            notify("Automation created.")
        }
    }

    fun deleteAutomation(task: AutomationTaskEntity) {
        viewModelScope.launch {
            repo.dao.deleteAutomation(task)
            notify("Automation removed.")
        }
    }

    // --- Managed Items (Sites, Apps, Plugins) ---
    fun addManagedItem(type: String, name: String, subtitle: String, node: String, configText: String = "") {
        if (name.isBlank()) return
        viewModelScope.launch {
            repo.dao.insertManagedItem(
                ManagedItemEntity(
                    itemType = type,
                    name = name.trim(),
                    subtitle = subtitle.trim(),
                    targetNode = node,
                    status = "CONFIG",
                    configText = configText
                )
            )
            repo.log(type, "INFO", "ITEM_ADDED", "Added $type: $name ($node)")
            notify("Saved $name.")
        }
    }

    fun toggleManagedItem(item: ManagedItemEntity) {
        viewModelScope.launch {
            val nextEnabled = !item.isEnabled
            val nextStatus = if (nextEnabled) "ACTIVE" else "DISABLED"
            repo.dao.updateManagedItem(item.copy(isEnabled = nextEnabled, status = nextStatus, updatedAt = System.currentTimeMillis()))
            repo.log(item.itemType, "INFO", "ITEM_TOGGLED", "${item.name} -> $nextStatus")
        }
    }

    fun deleteManagedItem(item: ManagedItemEntity) {
        viewModelScope.launch {
            if (item.itemType == "BACKUP" && item.configText.isNotBlank()) {
                repo.cloud.deleteRelative(item.configText)
                refreshVaultSize()
            }
            repo.dao.deleteManagedItem(item)
            notify("Deleted '${item.name}'.")
        }
    }

    // --- Backups & Recovery ---
    fun createBackup(label: String = "Manual Snapshot") {
        viewModelScope.launch {
            repo.createBackupSnapshot(label).fold(
                onSuccess = {
                    refreshVaultSize()
                    notify("Verified backup saved: ${it.name}")
                },
                onFailure = { notify(it.localizedMessage ?: "Backup failed.") }
            )
        }
    }

    fun verifyBackup(item: ManagedItemEntity) {
        viewModelScope.launch {
            val ok = repo.verifyBackup(item)
            notify(if (ok) "SHA-256 PASS: ${item.name}" else "SHA-256 MISMATCH: ${item.name}")
        }
    }

    fun restoreBackup(item: ManagedItemEntity) {
        viewModelScope.launch {
            repo.restoreBackup(item).fold(
                onSuccess = {
                    refreshDbStats()
                    notify(it)
                },
                onFailure = { notify(it.localizedMessage ?: "Restore failed.") }
            )
        }
    }

    // --- Password-Encrypted Compressed .jnvault Export / Recovery ---
    fun setOrChangeVaultPassword(
        currentPassword: String,
        newPassword: String,
        onResult: (Boolean, String) -> Unit
    ) {
        viewModelScope.launch {
            if (newPassword.length < 6) {
                onResult(false, "Password must be at least 6 characters.")
                return@launch
            }
            val s = settings.value
            if (s.vaultPasswordEnabled && !repo.prefs.verifyVaultRecoveryPassword(currentPassword)) {
                repo.log("SECURITY", "WARN", "VAULT_PW_CHANGE_DENIED", "Incorrect current vault recovery password")
                onResult(false, "Current recovery password is incorrect.")
                return@launch
            }
            repo.prefs.setVaultRecoveryPassword(newPassword)
            repo.log("SECURITY", "WARN", "VAULT_PW_UPDATED", if (s.vaultPasswordEnabled) "Changed vault recovery password" else "Enabled vault recovery password")
            notify("Vault recovery password saved.")
            onResult(true, "Saved! New .jnvault backups will use this password.")
        }
    }

    fun exportEncryptedVaultToUri(uri: Uri, password: String) {
        if (_isVaultBusy.value) return
        viewModelScope.launch {
            if (password.length < 6) {
                notify("Password must be at least 6 characters.")
                return@launch
            }
            if (settings.value.vaultPasswordEnabled && !repo.prefs.verifyVaultRecoveryPassword(password)) {
                _vaultTransferStatus.value = "ERROR: Entered password does not match your saved Vault Recovery Password."
                notify("Password mismatch.")
                return@launch
            }
            _isVaultBusy.value = true
            _vaultTransferStatus.value = "Compressing & encrypting Cloud Vault + Database (AES-256-GCM)..."
            try {
                val resolver = getApplication<Application>().contentResolver
                val out = resolver.openOutputStream(uri)
                    ?: throw IllegalStateException("Could not open selected destination.")
                val res = repo.encryptedVault.exportEncryptedVault(password, out)
                res.fold(
                    onSuccess = { sum ->
                        val ratio = if (sum.rawBytes > 0) (100 - (sum.archiveBytes * 100 / sum.rawBytes)).coerceAtLeast(0) else 0
                        val msg = "Exported .jnvault (${com.example.system.formatBytes(sum.archiveBytes)}, saved ~${ratio}%): ${sum.fileCount} files, ${sum.dbCount} DBs, ${sum.recordCount} rows, ${sum.appCount} apps."
                        _vaultTransferStatus.value = "SUCCESS • $msg"
                        notify("Encrypted .jnvault exported safely!")
                    },
                    onFailure = {
                        _vaultTransferStatus.value = "EXPORT FAILED: ${it.localizedMessage}"
                        notify(it.localizedMessage ?: "Export failed.")
                    }
                )
            } catch (e: Exception) {
                _vaultTransferStatus.value = "EXPORT FAILED: ${e.localizedMessage}"
                notify(e.localizedMessage ?: "Could not write .jnvault file.")
            } finally {
                _isVaultBusy.value = false
            }
        }
    }

    fun restoreEncryptedVaultFromUri(uri: Uri, password: String) {
        if (_isVaultBusy.value) return
        viewModelScope.launch {
            if (password.isBlank()) {
                notify("Enter the password used to lock this .jnvault file.")
                return@launch
            }
            _isVaultBusy.value = true
            _vaultTransferStatus.value = "Decrypting & verifying AES-256-GCM .jnvault archive..."
            try {
                val resolver = getApplication<Application>().contentResolver
                val input = resolver.openInputStream(uri)
                    ?: throw IllegalStateException("Could not open selected .jnvault file.")
                val res = repo.encryptedVault.restoreEncryptedVault(password, input)
                res.fold(
                    onSuccess = { sum ->
                        refreshStats()
                        val msg = "Recovered ${sum.fileCount} vault files, ${sum.dbCount} DBs, ${sum.recordCount} records, ${sum.noteCount} notes, ${sum.appCount} apps!"
                        _vaultTransferStatus.value = "RECOVERED • $msg"
                        notify("Vault recovery complete!")
                    },
                    onFailure = {
                        _vaultTransferStatus.value = "RECOVERY FAILED: ${it.localizedMessage}"
                        notify(it.localizedMessage ?: "Wrong password or invalid file.")
                    }
                )
            } catch (e: Exception) {
                _vaultTransferStatus.value = "RECOVERY FAILED: ${e.localizedMessage}"
                notify(e.localizedMessage ?: "Could not read .jnvault file.")
            } finally {
                _isVaultBusy.value = false
            }
        }
    }

    // --- External SD Card / USB Hard Drive / PC Folder Actions ---
    private suspend fun refreshExternalDriveInternal(uriString: String) {
        val uri = Uri.parse(uriString)
        val ok = repo.externalDrive.isDriveAccessible(uri)
        _isExternalDriveConnected.value = ok
        _externalDriveFiles.value = if (ok) repo.externalDrive.listDriveFiles(uri) else emptyList()
    }

    fun refreshExternalDrive() {
        val uriStr = settings.value.externalDriveUri
        if (uriStr.isBlank()) {
            _isExternalDriveConnected.value = false
            _externalDriveFiles.value = emptyList()
            return
        }
        viewModelScope.launch {
            refreshExternalDriveInternal(uriStr)
        }
    }

    fun connectExternalDrive(treeUri: Uri, driveType: String) {
        viewModelScope.launch {
            repo.externalDrive.persistTreePermission(treeUri)
            val label = repo.externalDrive.deriveFriendlyLabel(treeUri, driveType)
            repo.prefs.setExternalDrive(treeUri.toString(), label, driveType)
            refreshExternalDriveInternal(treeUri.toString())
            repo.log("CLOUD", "INFO", "EXTERNAL_DRIVE_CONNECTED", "Mounted $label ($driveType)")
            notify("Connected $label!")
        }
    }

    fun disconnectExternalDrive() {
        viewModelScope.launch {
            val prev = settings.value.externalDriveUri
            if (prev.isNotBlank()) repo.externalDrive.releaseTreePermission(Uri.parse(prev))
            repo.prefs.clearExternalDrive()
            _isExternalDriveConnected.value = false
            _externalDriveFiles.value = emptyList()
            repo.log("CLOUD", "WARN", "EXTERNAL_DRIVE_DISCONNECTED", "Unmounted external drive")
            notify("External drive disconnected.")
        }
    }

    fun syncCloudFilesToExternalDrive() {
        val uriStr = settings.value.externalDriveUri
        if (uriStr.isBlank() || _isVaultBusy.value) return
        viewModelScope.launch {
            _isVaultBusy.value = true
            _vaultTransferStatus.value = "Exporting Cloud Vault files to connected drive..."
            val res = repo.externalDrive.syncCloudVaultToDrive(Uri.parse(uriStr), repo.cloud)
            res.fold(
                onSuccess = { (count, bytes) ->
                    refreshExternalDriveInternal(uriStr)
                    val msg = "Exported $count new file(s) (${formatBytes(bytes)}) to ${settings.value.externalDriveLabel}."
                    _vaultTransferStatus.value = "SUCCESS • $msg"
                    repo.log("CLOUD", "INFO", "EXTERNAL_DRIVE_SYNC", msg)
                    notify(msg)
                },
                onFailure = {
                    _vaultTransferStatus.value = "EXPORT FAILED: ${it.localizedMessage}"
                    notify(it.localizedMessage ?: "Drive export failed.")
                }
            )
            _isVaultBusy.value = false
        }
    }

    fun exportEncryptedVaultToExternalDrive(password: String) {
        val uriStr = settings.value.externalDriveUri
        if (uriStr.isBlank() || _isVaultBusy.value) return
        viewModelScope.launch {
            if (password.length < 6) {
                notify("Password must be at least 6 characters.")
                return@launch
            }
            if (settings.value.vaultPasswordEnabled && !repo.prefs.verifyVaultRecoveryPassword(password)) {
                _vaultTransferStatus.value = "ERROR: Password does not match your saved Vault Recovery Password."
                notify("Password mismatch.")
                return@launch
            }
            _isVaultBusy.value = true
            _vaultTransferStatus.value = "Encrypting & writing .jnvault to ${settings.value.externalDriveLabel}..."
            val res = repo.externalDrive.exportEncryptedVaultToDrive(Uri.parse(uriStr), password, repo.encryptedVault)
            res.fold(
                onSuccess = { (fileName, sum) ->
                    refreshExternalDriveInternal(uriStr)
                    val msg = "Saved $fileName (${formatBytes(sum.archiveBytes)}) on ${settings.value.externalDriveLabel}."
                    _vaultTransferStatus.value = "SUCCESS • $msg"
                    notify("Encrypted backup saved to drive!")
                },
                onFailure = {
                    _vaultTransferStatus.value = "EXPORT FAILED: ${it.localizedMessage}"
                    notify(it.localizedMessage ?: "Drive write failed.")
                }
            )
            _isVaultBusy.value = false
        }
    }

    fun importDriveFileToCloud(file: ExternalDriveFile, folder: String = "/") {
        viewModelScope.launch {
            repo.externalDrive.importFileToCloudVault(file, folder, repo.dao, repo.cloud).fold(
                onSuccess = {
                    refreshVaultSize()
                    notify("Imported '${it.name}' from drive to Cloud Vault.")
                },
                onFailure = { notify(it.localizedMessage ?: "Import failed.") }
            )
        }
    }

    // --- Communication Center ---
    fun sendCommMessage(channel: String, body: String, attachment: String? = null) {
        if (body.isBlank()) return
        viewModelScope.launch {
            repo.dao.insertCommMessage(
                CommMessageEntity(
                    channel = channel,
                    sender = settings.value.ownerName,
                    body = body.trim(),
                    attachmentName = attachment,
                    isSystem = false
                )
            )
        }
    }

    fun clearAuditLogs() {
        viewModelScope.launch {
            repo.dao.clearAuditLogs()
            repo.log("SECURITY", "WARN", "LOGS_CLEARED", "Admin cleared previous audit log entries")
            notify("Audit logs cleared.")
        }
    }

    // --- V3.0: AI App Builder, Connector, API Keys, Approval & Testing ---
    fun buildAppWithAi(name: String, description: String, platform: String) {
        if (_isBuildingApp.value) return
        viewModelScope.launch {
            _isBuildingApp.value = true
            val serverUrl = effectiveGatewayUrl()
            repo.apps.buildAndRegisterApp(name, description, platform, serverUrl).fold(
                onSuccess = { bundle ->
                    _lastBuiltBundle.value = bundle
                    _revealedOneTimeKey.value = null
                    refreshStats()
                    notify("Built '${bundle.app.name}' (${bundle.buildResult.files.size} files) & auto-registered!")
                },
                onFailure = { notify(it.localizedMessage ?: "App build failed.") }
            )
            _isBuildingApp.value = false
        }
    }

    fun dismissLastBuiltBundle() { _lastBuiltBundle.value = null }
    fun dismissRevealedKey() { _revealedOneTimeKey.value = null }
    fun clearConnectionTest() { _connectionTestOutcome.value = null }

    fun createExternalConnection(
        appName: String,
        platform: String,
        devInfo: String,
        services: List<String>,
        credentialType: String,
        rateLimit: Int
    ) {
        viewModelScope.launch {
            repo.apps.createExternalConnection(appName, platform, devInfo, services, credentialType, rateLimit).fold(
                onSuccess = { (app, issued) ->
                    _revealedOneTimeKey.value = issued
                    refreshStats()
                    notify("Registered '${app.name}' (PENDING). Save the one-time API key!")
                },
                onFailure = { notify(it.localizedMessage ?: "Connection creation failed.") }
            )
        }
    }

    fun issueNewApiKey(name: String, appId: String, type: String, perms: List<String>, rateLimit: Int, expiresDays: Int?) {
        viewModelScope.launch {
            val issued = repo.apps.issueApiKey(name, appId, type, perms, rateLimit, expiresDays)
            _revealedOneTimeKey.value = issued
            notify("Issued key ${issued.entity.keyPrefix}. Copy it now!")
        }
    }

    fun rotateApiKey(key: ApiKeyEntity) {
        viewModelScope.launch {
            val rotated = repo.apps.rotateApiKey(key)
            _revealedOneTimeKey.value = rotated
            notify("Rotated key to ${rotated.entity.keyPrefix}.")
        }
    }

    fun revokeApiKey(key: ApiKeyEntity) {
        viewModelScope.launch {
            repo.apps.revokeApiKey(key)
            notify("Key ${key.keyPrefix} revoked immediately.")
        }
    }

    fun reviewConnectionRequest(req: ConnectionRequestEntity, status: String) {
        viewModelScope.launch {
            repo.apps.reviewRequest(req, status)
            notify("${req.appName} marked $status.")
        }
    }

    fun setAppStatus(app: BuiltAppEntity, status: String) {
        viewModelScope.launch {
            repo.apps.setAppStatus(app, status)
            notify("${app.name} → $status")
        }
    }

    fun updateAppPermissions(app: BuiltAppEntity, perms: List<String>) {
        viewModelScope.launch {
            repo.apps.updateAppPermissions(app, perms)
            notify("Permissions updated for ${app.name}.")
        }
    }

    fun deleteBuiltApp(app: BuiltAppEntity) {
        viewModelScope.launch {
            repo.apps.deleteApp(app)
            refreshStats()
            notify("Deleted '${app.name}'.")
        }
    }

    fun testAppConnection(serverUrl: String, appId: String, rawApiKey: String) {
        viewModelScope.launch {
            _connectionTestOutcome.value = ConnectionTestOutcome("PENDING", "Testing connection to $serverUrl ...")
            _connectionTestOutcome.value = repo.apps.testLiveGatewayConnection(serverUrl, appId, rawApiKey)
        }
    }

    fun clearApiUsageLogs() {
        viewModelScope.launch {
            repo.dao.clearApiUsageLogs()
            notify("API analytics logs cleared.")
        }
    }

    override fun onCleared() {
        super.onCleared()
        if (!NodeAServerService.isServiceRequested) {
            repo.localServer.stop()
        }
    }
}
