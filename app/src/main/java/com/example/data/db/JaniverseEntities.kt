package com.example.data.db

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user", "assistant", "system"
    val content: String,
    val provider: String, // "local_engine", "local_endpoint", "action_proposal"
    val citations: String = "",
    val containsPrivateContext: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "memory_notes")
data class MemoryNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val category: String = "KNOWLEDGE", // "MEMORY", "KNOWLEDGE", "RUNBOOK"
    val isPrivate: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "cloud_files")
data class CloudFileEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val relativePath: String, // Relative path inside filesDir/janiverse_cloud/
    val folder: String, // "/" or "/docs" etc.
    val isFolder: Boolean = false,
    val mimeType: String = "application/octet-stream",
    val sizeBytes: Long = 0L,
    val sha256: String = "",
    val isPrivate: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_databases")
data class CustomDatabaseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val engineLabel: String = "JANIVERSE-SQLITE",
    val schemaSummary: String = "key-value / json",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "custom_records")
data class CustomRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val databaseId: Long,
    val recordKey: String,
    val payload: String,
    val tag: String = "GENERAL",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "automation_tasks")
data class AutomationTaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String,
    val triggerType: String, // "MANUAL", "HEALTH_CHECK", "DAILY_SLOT"
    val actionType: String, // "BACKUP_DB", "CLEAN_CACHE", "PING_NODES", "SYSTEM_REPORT", "AUDIT_CHECK"
    val isEnabled: Boolean = true,
    val runCount: Int = 0,
    val lastRunAt: Long? = null,
    val lastStatus: String = "READY"
)

@Entity(tableName = "audit_logs")
data class AuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // "SERVER", "SECURITY", "DATABASE", "CLOUD", "AI", "AUTOMATION", "NETWORK"
    val severity: String, // "INFO", "WARN", "ALERT"
    val action: String,
    val actor: String = "ADMIN",
    val details: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "nodes")
data class NodeEntity(
    @PrimaryKey val id: String, // "node_a", "node_b", "node_c"
    val name: String,
    val role: String,
    val endpointUrl: String,
    val authToken: String = "",
    val status: String, // "ONLINE", "OFFLINE", "UNCONFIGURED"
    val lastLatencyMs: Long = -1L,
    val specs: String,
    val lastCheckedAt: Long? = null
)

@Entity(tableName = "managed_items")
data class ManagedItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val itemType: String, // "SITE", "APP", "BACKUP", "PLUGIN"
    val name: String,
    val subtitle: String,
    val targetNode: String = "NODE_A",
    val status: String = "ACTIVE", // "ACTIVE", "STOPPED", "VERIFIED", "CONFIG"
    val configText: String = "",
    val checksum: String = "",
    val sizeBytes: Long = 0L,
    val isEnabled: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "comm_messages")
data class CommMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val channel: String = "LOCAL_ADMIN", // "LOCAL_ADMIN", "NODE_EVENTS", "ALERTS"
    val sender: String,
    val body: String,
    val attachmentName: String? = null,
    val isSystem: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

// --- VERSION 3.0: AI APP BUILDER & UNIVERSAL API CONNECTIVITY ---

@Entity(tableName = "built_apps")
data class BuiltAppEntity(
    @PrimaryKey val appId: String, // e.g., "app_jnv_..."
    val name: String,
    val description: String,
    val platform: String, // "ANDROID", "WEB", "PWA", "FASTAPI_BACKEND", "REST_API", "ADMIN_DASHBOARD", "FLUTTER", "REACT", "NEXTJS", "PYTHON", "PHP"
    val source: String, // "AI_BUILDER" or "EXTERNAL"
    val connectionStatus: String, // "PENDING", "CONNECTED", "REJECTED", "SUSPENDED", "DISCONNECTED"
    val permissions: String, // CSV: "STORAGE,DATABASE,AI,AUTH,FILES,NOTIFICATIONS,MESSAGING,MEDIA,AUTOMATION,CONFIG,ANALYTICS,BACKUP"
    val storageQuotaMb: Int = 250,
    val storageUsedBytes: Long = 0L,
    val dbId: Long? = null, // Isolated CustomDatabaseEntity ID
    val vaultFolder: String, // Isolated "/apps/<appId>"
    val generatedFilesFolder: String = "",
    val developerInfo: String = "Janiverse Admin",
    val apiRequestCount: Int = 0,
    val lastConnectedAt: Long? = null,
    val lastError: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "api_keys")
data class ApiKeyEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val appId: String,
    val credentialType: String, // "APP_REGISTRATION", "APP_AUTH", "SERVER_TO_SERVER", "DEVELOPER", "READ_ONLY", "SERVICE_SCOPED"
    val permissions: String, // CSV scopes
    val keyPrefix: String, // Safe display prefix only (never store raw secret!)
    val keyHash: String, // Salted SHA-256 hex
    val keySalt: String,
    val isRevoked: Boolean = false,
    val rateLimitPerMin: Int = 60,
    val usageCount: Int = 0,
    val expiresAt: Long? = null,
    val lastUsedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "connection_requests")
data class ConnectionRequestEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appId: String,
    val appName: String,
    val platform: String,
    val developerInfo: String = "",
    val requestedServices: String,
    val status: String = "PENDING", // "PENDING", "APPROVED", "REJECTED", "SUSPENDED", "DISCONNECTED"
    val authStatus: String = "AUTHENTICATED",
    val remoteIp: String = "local",
    val timestamp: Long = System.currentTimeMillis(),
    val reviewedAt: Long? = null
)

@Entity(tableName = "api_usage_logs")
data class ApiUsageLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val appId: String,
    val keyPrefix: String = "",
    val method: String,
    val endpoint: String,
    val statusCode: Int,
    val latencyMs: Long = 0L,
    val remoteIp: String = "local",
    val timestamp: Long = System.currentTimeMillis()
)

