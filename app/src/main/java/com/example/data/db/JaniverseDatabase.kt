package com.example.data.db

import android.content.Context
import android.os.Build
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [
        ChatMessageEntity::class,
        MemoryNoteEntity::class,
        CloudFileEntity::class,
        CustomDatabaseEntity::class,
        CustomRecordEntity::class,
        AutomationTaskEntity::class,
        AuditLogEntity::class,
        NodeEntity::class,
        ManagedItemEntity::class,
        CommMessageEntity::class,
        BuiltAppEntity::class,
        ApiKeyEntity::class,
        ConnectionRequestEntity::class,
        ApiUsageLogEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class JaniverseDatabase : RoomDatabase() {
    abstract fun dao(): JaniverseDao

    companion object {
        const val DB_NAME = "janiverse_os_local.db"

        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `built_apps` (
                        `appId` TEXT NOT NULL PRIMARY KEY,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `platform` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `connectionStatus` TEXT NOT NULL,
                        `permissions` TEXT NOT NULL,
                        `storageQuotaMb` INTEGER NOT NULL,
                        `storageUsedBytes` INTEGER NOT NULL,
                        `dbId` INTEGER,
                        `vaultFolder` TEXT NOT NULL,
                        `generatedFilesFolder` TEXT NOT NULL,
                        `developerInfo` TEXT NOT NULL,
                        `apiRequestCount` INTEGER NOT NULL,
                        `lastConnectedAt` INTEGER,
                        `lastError` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `api_keys` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `appId` TEXT NOT NULL,
                        `credentialType` TEXT NOT NULL,
                        `permissions` TEXT NOT NULL,
                        `keyPrefix` TEXT NOT NULL,
                        `keyHash` TEXT NOT NULL,
                        `keySalt` TEXT NOT NULL,
                        `isRevoked` INTEGER NOT NULL,
                        `rateLimitPerMin` INTEGER NOT NULL,
                        `usageCount` INTEGER NOT NULL,
                        `expiresAt` INTEGER,
                        `lastUsedAt` INTEGER,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `connection_requests` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `appId` TEXT NOT NULL,
                        `appName` TEXT NOT NULL,
                        `platform` TEXT NOT NULL,
                        `developerInfo` TEXT NOT NULL,
                        `requestedServices` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `authStatus` TEXT NOT NULL,
                        `remoteIp` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `reviewedAt` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `api_usage_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `appId` TEXT NOT NULL,
                        `keyPrefix` TEXT NOT NULL,
                        `method` TEXT NOT NULL,
                        `endpoint` TEXT NOT NULL,
                        `statusCode` INTEGER NOT NULL,
                        `latencyMs` INTEGER NOT NULL,
                        `remoteIp` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        @Volatile
        private var INSTANCE: JaniverseDatabase? = null

        fun getInstance(context: Context): JaniverseDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                val instance = Room.databaseBuilder(
                    appContext,
                    JaniverseDatabase::class.java,
                    DB_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2)
                    .addCallback(object : Callback() {
                        override fun onCreate(db: SupportSQLiteDatabase) {
                            super.onCreate(db)
                            CoroutineScope(Dispatchers.IO).launch {
                                seedInitialState(getInstance(appContext).dao())
                            }
                        }
                    })
                    .build()
                INSTANCE = instance
                instance
            }
        }

        private suspend fun seedInitialState(dao: JaniverseDao) {
            // Seed the three core hybrid nodes (only Node A is online locally; B & C honestly unconfigured)
            dao.upsertNode(
                NodeEntity(
                    id = "node_a",
                    name = "NODE A • ANDROID",
                    role = "Local Server, SQLite DB & Personal Cloud",
                    endpointUrl = "http://127.0.0.1:8765",
                    status = "ONLINE",
                    lastLatencyMs = 0L,
                    specs = "${Build.MANUFACTURER} ${Build.MODEL} • Android ${Build.VERSION.RELEASE} • ${Runtime.getRuntime().availableProcessors()} cores"
                )
            )
            dao.upsertNode(
                NodeEntity(
                    id = "node_b",
                    name = "NODE B • CLOUD VPS",
                    role = "Optional Public Gateway & PostgreSQL/Redis",
                    endpointUrl = "",
                    status = "UNCONFIGURED",
                    lastLatencyMs = -1L,
                    specs = "Ubuntu LTS / Docker / FastAPI / Caddy (optional)"
                )
            )
            dao.upsertNode(
                NodeEntity(
                    id = "node_c",
                    name = "NODE C • PC WORKSTATION",
                    role = "Optional Local GPU AI & Heavy Compute",
                    endpointUrl = "",
                    status = "UNCONFIGURED",
                    lastLatencyMs = -1L,
                    specs = "Linux or Windows / Ollama / Extra Storage (optional)"
                )
            )

            // Seed one starter self-hosted user database so user sees the built-in DB working immediately
            val starterDbId = dao.insertCustomDatabase(
                CustomDatabaseEntity(
                    name = "personal_vault_db",
                    description = "Built-in self-hosted Janiverse database (100% local SQLite — zero external services).",
                    engineLabel = "JANIVERSE-SQLITE",
                    schemaSummary = "key / json / tag"
                )
            )
            dao.insertCustomRecord(
                CustomRecordEntity(
                    databaseId = starterDbId,
                    recordKey = "ecosystem.mode",
                    payload = """{"mode":"SELF_HOSTED","external_db":"DISABLED","external_cloud":"DISABLED","node":"NODE_A"}""",
                    tag = "SYSTEM"
                )
            )
            dao.insertCustomRecord(
                CustomRecordEntity(
                    databaseId = starterDbId,
                    recordKey = "owner.workspace",
                    payload = """{"name":"Janiverse Personal Node","storage":"INTERNAL_CLOUD_VAULT","backup":"LOCAL_JSON_SHA256"}""",
                    tag = "CONFIG"
                )
            )

            // Seed real executable local automations
            dao.insertAutomation(
                AutomationTaskEntity(
                    name = "Snapshot Local Database",
                    description = "Exports all Janiverse SQLite tables to a SHA-256 verified JSON backup inside your Personal Cloud.",
                    triggerType = "MANUAL",
                    actionType = "BACKUP_DB",
                    isEnabled = true
                )
            )
            dao.insertAutomation(
                AutomationTaskEntity(
                    name = "Hardware & Storage Report",
                    description = "Captures live RAM, storage, battery, and network telemetry and writes it to the Audit Log & Messages.",
                    triggerType = "HEALTH_CHECK",
                    actionType = "SYSTEM_REPORT",
                    isEnabled = true
                )
            )
            dao.insertAutomation(
                AutomationTaskEntity(
                    name = "Ping Configured Nodes",
                    description = "Measures real TCP/HTTP reachability and latency for Node A, Node B, and Node C.",
                    triggerType = "HEALTH_CHECK",
                    actionType = "PING_NODES",
                    isEnabled = true
                )
            )
            dao.insertAutomation(
                AutomationTaskEntity(
                    name = "Clean Temporary Cache",
                    description = "Removes temporary export cache files while preserving your Personal Cloud and SQLite database.",
                    triggerType = "MANUAL",
                    actionType = "CLEAN_CACHE",
                    isEnabled = true
                )
            )

            // Seed core modular plugins (real feature toggles!)
            val plugins = listOf(
                Triple("System Monitor", "Live RAM, Storage, Battery & Network telemetry collector", "TELEMETRY"),
                Triple("Local HTTP Gateway", "Embedded Node A REST API on localhost/LAN port", "SERVER"),
                Triple("Local Knowledge Indexer", "On-device RAG-lite search across AI memory & non-private vault docs", "AI_INDEX"),
                Triple("Auto-Backup Verifier", "SHA-256 integrity checking for local database snapshots", "BACKUP"),
                Triple("Security Auditor", "Logs all DB, cloud vault, server & config changes locally", "AUDIT"),
                Triple("External AI Bridge", "Optional connector for your own Ollama / FastAPI inference URL", "AI_BRIDGE")
            )
            plugins.forEach { (name, desc, key) ->
                dao.insertManagedItem(
                    ManagedItemEntity(
                        itemType = "PLUGIN",
                        name = name,
                        subtitle = desc,
                        targetNode = "NODE_A",
                        status = if (key == "AI_BRIDGE") "STANDBY" else "ACTIVE",
                        configText = key,
                        isEnabled = key != "AI_BRIDGE"
                    )
                )
            }

            // Seed real core applications running inside Node A
            dao.insertManagedItem(
                ManagedItemEntity(
                    itemType = "APP",
                    name = "Janiverse Core Engine",
                    subtitle = "Built-in Room SQLite + Local Cloud Vault + Security",
                    targetNode = "NODE_A",
                    status = "ACTIVE",
                    configText = "port=internal, storage=filesDir/janiverse_cloud"
                )
            )
            dao.insertManagedItem(
                ManagedItemEntity(
                    itemType = "APP",
                    name = "Node A HTTP API Gateway",
                    subtitle = "Self-hosted REST server (/api/health, /api/status, /api/modules)",
                    targetNode = "NODE_A",
                    status = "STOPPED",
                    configText = "port=8765, bind=0.0.0.0"
                )
            )

            // Welcome message in AI Center & Communication Center
            dao.insertChatMessage(
                ChatMessageEntity(
                    role = "assistant",
                    content = "JANIVERSE OS Node A online. Running 100% locally with your own SQLite database and Personal Cloud Vault — zero external databases or cloud services connected.\n\nTry commands like:\n• \"system report\"\n• \"list files\"\n• \"database stats\"\n• \"backup database\"\n• \"ping nodes\"\n• \"start server\"\n\nYou can also optionally attach your own local Ollama / FastAPI endpoint inside AI Settings.",
                    provider = "local_engine"
                )
            )
            dao.insertCommMessage(
                CommMessageEntity(
                    channel = "NODE_EVENTS",
                    sender = "NODE A CORE",
                    body = "Janiverse OS initialized. Own SQLite database (${DB_NAME}) and internal Personal Cloud Vault are ready. Note: distant messaging requires an active network or VPS relay.",
                    isSystem = true
                )
            )
            dao.insertMemoryNote(
                MemoryNoteEntity(
                    title = "Janiverse Architecture Rule",
                    content = "Node A operates fully self-contained with local SQLite (Room) and local filesDir Personal Cloud Vault. Private files are never sent to external endpoints without explicit approval.",
                    category = "RUNBOOK",
                    isPrivate = true
                )
            )
            dao.insertAuditLog(
                AuditLogEntity(
                    category = "SYSTEM",
                    severity = "INFO",
                    action = "OS_BOOTSTRAP",
                    actor = "NODE_A",
                    details = "Initialized local Janiverse SQLite DB (WAL mode) and internal Personal Cloud Vault."
                )
            )
        }
    }
}
