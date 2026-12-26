package com.example.data

import com.example.data.db.ApiKeyEntity
import com.example.data.db.AuditLogEntity
import com.example.data.db.BuiltAppEntity
import com.example.data.db.CloudFileEntity
import com.example.data.db.ConnectionRequestEntity
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.JaniverseDao
import com.example.system.ApiSecurityManager
import com.example.system.AppBuildResult
import com.example.system.AppBuilderEngine
import com.example.system.CloudStorageManager
import com.example.system.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class CreatedAppBundle(
    val app: BuiltAppEntity,
    val buildResult: AppBuildResult,
    val oneTimeApiKey: String,
    val keyPrefix: String
)

data class IssuedKeyBundle(
    val entity: ApiKeyEntity,
    val oneTimeRawKey: String
)

data class ConnectionTestOutcome(
    val status: String, // "CONNECTED", "PENDING", "AUTHENTICATION FAILED", "PERMISSION DENIED", "SERVER UNAVAILABLE", "DISCONNECTED"
    val details: String
)

class AppConnectivityRepository(
    private val dao: JaniverseDao,
    private val cloud: CloudStorageManager
) {
    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .build()

    suspend fun buildAndRegisterApp(
        appName: String,
        description: String,
        platform: String,
        serverUrl: String,
        quotaMb: Int = 250
    ): Result<CreatedAppBundle> = runCatching {
        withContext(Dispatchers.IO) {
            val cleanName = appName.trim()
            require(cleanName.isNotBlank()) { "Application name is required." }
            require(description.isNotBlank()) { "Describe what the application should do." }

            val appId = ApiSecurityManager.generateAppId(cleanName)
            val result = AppBuilderEngine.buildProject(
                appId = appId,
                appName = cleanName,
                description = description.trim(),
                platform = platform,
                serverUrl = serverUrl
            )

            // Create isolated SQLite database record for this app
            val dbId = dao.insertCustomDatabase(
                CustomDatabaseEntity(
                    name = "${appId}_db",
                    description = "Isolated Janiverse database for $cleanName ($platform)",
                    engineLabel = "JANIVERSE-SQLITE",
                    schemaSummary = "isolated app records"
                )
            )

            // Create isolated Cloud Vault folder & save all generated project files
            val vaultFolder = "/apps/$appId"
            val projectFolder = "$vaultFolder/project"
            cloud.ensureFolder(vaultFolder)
            cloud.ensureFolder(projectFolder)
            var totalBytes = 0L

            result.files.forEach { file ->
                val subDir = file.relativeSubPath.substringBeforeLast("/", "")
                val targetFolder = if (subDir.isBlank()) projectFolder else "$projectFolder/$subDir"
                val fileName = file.relativeSubPath.substringAfterLast("/")
                val saved = cloud.saveTextFile(targetFolder, fileName, file.content, file.mimeType)
                totalBytes += saved.sizeBytes
                dao.insertCloudFile(
                    CloudFileEntity(
                        name = saved.name,
                        relativePath = saved.relativePath,
                        folder = saved.folder,
                        isFolder = false,
                        mimeType = saved.mimeType,
                        sizeBytes = saved.sizeBytes,
                        sha256 = saved.sha256,
                        isPrivate = true
                    )
                )
            }

            // Auto-register the app inside built_apps
            val app = BuiltAppEntity(
                appId = appId,
                name = cleanName,
                description = description.trim(),
                platform = platform,
                source = "AI_BUILDER",
                connectionStatus = "CONNECTED",
                permissions = result.requestedPermissions.joinToString(","),
                storageQuotaMb = quotaMb,
                storageUsedBytes = totalBytes,
                dbId = dbId,
                vaultFolder = vaultFolder,
                generatedFilesFolder = projectFolder,
                developerInfo = "Janiverse AI App Builder",
                lastConnectedAt = System.currentTimeMillis()
            )
            dao.upsertBuiltApp(app)

            // Issue initial scoped hashed API key (plaintext returned once only!)
            val issued = issueApiKey(
                name = "$cleanName Primary Key",
                appId = appId,
                credentialType = "APP_AUTH",
                permissions = result.requestedPermissions,
                rateLimitPerMin = 120,
                expiresInDays = 365
            )

            dao.insertAuditLog(
                AuditLogEntity(
                    category = "APP_BUILDER",
                    severity = "INFO",
                    action = "APP_GENERATED",
                    actor = "ADMIN",
                    details = "Built & registered '$cleanName' ($appId, $platform) • ${result.files.size} files (${formatBytes(totalBytes)}), isolated DB#$dbId"
                )
            )

            CreatedAppBundle(
                app = app,
                buildResult = result,
                oneTimeApiKey = issued.oneTimeRawKey,
                keyPrefix = issued.entity.keyPrefix
            )
        }
    }

    suspend fun createExternalConnection(
        appName: String,
        platform: String,
        developerInfo: String,
        selectedServices: List<String>,
        credentialType: String = "APP_AUTH",
        rateLimitPerMin: Int = 60,
        expiresInDays: Int? = 90
    ): Result<Pair<BuiltAppEntity, IssuedKeyBundle>> = runCatching {
        withContext(Dispatchers.IO) {
            val cleanName = appName.trim()
            require(cleanName.isNotBlank()) { "External app name is required." }
            val perms = selectedServices.ifEmpty { listOf("STORAGE", "DATABASE") }
            val appId = ApiSecurityManager.generateAppId(cleanName)

            val dbId = dao.insertCustomDatabase(
                CustomDatabaseEntity(
                    name = "${appId}_db",
                    description = "Isolated DB for external $platform app '$cleanName'",
                    engineLabel = "JANIVERSE-SQLITE",
                    schemaSummary = "isolated app records"
                )
            )
            val vaultFolder = "/apps/$appId"
            cloud.ensureFolder(vaultFolder)

            val app = BuiltAppEntity(
                appId = appId,
                name = cleanName,
                description = "External $platform application registered via Universal Connector.",
                platform = platform,
                source = "EXTERNAL",
                connectionStatus = "PENDING",
                permissions = perms.joinToString(","),
                storageQuotaMb = 250,
                dbId = dbId,
                vaultFolder = vaultFolder,
                developerInfo = developerInfo.trim().ifBlank { "External Developer" }
            )
            dao.upsertBuiltApp(app)

            dao.insertConnectionRequest(
                ConnectionRequestEntity(
                    appId = appId,
                    appName = cleanName,
                    platform = platform,
                    developerInfo = app.developerInfo,
                    requestedServices = perms.joinToString(","),
                    status = "PENDING",
                    authStatus = "KEY_ISSUED",
                    remoteIp = "admin_created"
                )
            )

            val issued = issueApiKey(
                name = "$cleanName ($credentialType)",
                appId = appId,
                credentialType = credentialType,
                permissions = perms,
                rateLimitPerMin = rateLimitPerMin,
                expiresInDays = expiresInDays
            )

            dao.insertAuditLog(
                AuditLogEntity(
                    category = "CONNECTOR",
                    severity = "INFO",
                    action = "EXTERNAL_APP_REGISTERED",
                    actor = "ADMIN",
                    details = "Created PENDING connection for '$cleanName' ($appId, $platform)"
                )
            )
            app to issued
        }
    }

    suspend fun issueApiKey(
        name: String,
        appId: String,
        credentialType: String,
        permissions: List<String>,
        rateLimitPerMin: Int = 60,
        expiresInDays: Int? = 90
    ): IssuedKeyBundle {
        val secret = ApiSecurityManager.generateApiKey(credentialType)
        val expiresAt = expiresInDays?.takeIf { it > 0 }?.let {
            System.currentTimeMillis() + it * 86_400_000L
        }
        val entity = ApiKeyEntity(
            name = name.trim().ifBlank { "$appId Key" },
            appId = appId,
            credentialType = credentialType,
            permissions = permissions.joinToString(","),
            keyPrefix = secret.keyPrefix,
            keyHash = secret.keyHash,
            keySalt = secret.keySalt,
            rateLimitPerMin = rateLimitPerMin.coerceIn(1, 10_000),
            expiresAt = expiresAt
        )
        val id = dao.insertApiKey(entity)
        dao.insertAuditLog(
            AuditLogEntity(
                category = "SECURITY",
                severity = "INFO",
                action = "API_KEY_CREATED",
                actor = "ADMIN",
                details = "Issued $credentialType key ${secret.keyPrefix} for $appId"
            )
        )
        return IssuedKeyBundle(entity.copy(id = id), secret.rawKey)
    }

    suspend fun rotateApiKey(existing: ApiKeyEntity): IssuedKeyBundle {
        dao.updateApiKey(existing.copy(isRevoked = true))
        val rotated = issueApiKey(
            name = existing.name,
            appId = existing.appId,
            credentialType = existing.credentialType,
            permissions = existing.permissions.split(",").filter { it.isNotBlank() },
            rateLimitPerMin = existing.rateLimitPerMin,
            expiresInDays = 90
        )
        dao.insertAuditLog(
            AuditLogEntity(
                category = "SECURITY",
                severity = "WARN",
                action = "API_KEY_ROTATED",
                actor = "ADMIN",
                details = "Revoked ${existing.keyPrefix} and rotated to ${rotated.entity.keyPrefix} for ${existing.appId}"
            )
        )
        return rotated
    }

    suspend fun revokeApiKey(existing: ApiKeyEntity) {
        dao.updateApiKey(existing.copy(isRevoked = true))
        dao.insertAuditLog(
            AuditLogEntity(
                category = "SECURITY",
                severity = "WARN",
                action = "API_KEY_REVOKED",
                actor = "ADMIN",
                details = "Revoked key ${existing.keyPrefix} for ${existing.appId}"
            )
        )
    }

    suspend fun reviewRequest(req: ConnectionRequestEntity, newStatus: String) {
        val now = System.currentTimeMillis()
        dao.updateConnectionRequest(req.copy(status = newStatus, reviewedAt = now))
        var app = dao.getBuiltAppById(req.appId)
        val mappedAppStatus = when (newStatus) {
            "APPROVED" -> "CONNECTED"
            "REJECTED" -> "REJECTED"
            "SUSPENDED" -> "SUSPENDED"
            else -> "DISCONNECTED"
        }
        val approvedScopes = req.requestedServices
            .split(",")
            .map { it.trim().uppercase() }
            .filter { it.isNotBlank() }

        if (app == null && newStatus == "APPROVED") {
            val dbId = dao.insertCustomDatabase(
                CustomDatabaseEntity(
                    name = "${req.appId}_db",
                    description = "Isolated DB for ${req.appName} (${req.platform})",
                    engineLabel = "JANIVERSE-SQLITE",
                    schemaSummary = "isolated app records"
                )
            )
            val vaultFolder = "/apps/${req.appId}"
            cloud.ensureFolder(vaultFolder)
            app = BuiltAppEntity(
                appId = req.appId,
                name = req.appName,
                description = "External ${req.platform} application approved via Connection Requests.",
                platform = req.platform,
                source = "EXTERNAL",
                connectionStatus = "CONNECTED",
                permissions = approvedScopes.joinToString(","),
                storageQuotaMb = 250,
                dbId = dbId,
                vaultFolder = vaultFolder,
                developerInfo = req.developerInfo,
                lastConnectedAt = now,
                updatedAt = now
            )
            dao.upsertBuiltApp(app)
        } else if (app != null) {
            val mergedPerms = if (newStatus == "APPROVED" && approvedScopes.isNotEmpty()) {
                val existing = app.permissions.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }
                (existing + approvedScopes).distinct().joinToString(",")
            } else {
                app.permissions
            }
            dao.upsertBuiltApp(
                app.copy(
                    connectionStatus = mappedAppStatus,
                    permissions = mergedPerms,
                    lastConnectedAt = if (newStatus == "APPROVED") now else app.lastConnectedAt,
                    updatedAt = now
                )
            )
            if (newStatus == "APPROVED") {
                dao.getApiKeysForApp(req.appId).forEach { key ->
                    if (!key.isRevoked) {
                        val keyPerms = key.permissions.split(",").map { it.trim().uppercase() }.filter { it.isNotBlank() }
                        val updatedPerms = (keyPerms + approvedScopes).distinct().joinToString(",")
                        if (updatedPerms != key.permissions) {
                            dao.updateApiKey(key.copy(permissions = updatedPerms))
                        }
                    }
                }
            }
        }
        dao.insertCommMessage(
            com.example.data.db.CommMessageEntity(
                channel = "ALERTS",
                sender = "ADMIN",
                body = when (newStatus) {
                    "APPROVED" -> "ACCEPTED '${req.appName}' (${req.appId}). Server is now fulfilling [${req.requestedServices}]."
                    "REJECTED" -> "REJECTED '${req.appName}' (${req.appId}). All gateway calls are blocked with HTTP 403."
                    else -> "Updated '${req.appName}' (${req.appId}) status to $newStatus."
                },
                isSystem = true
            )
        )
        dao.insertAuditLog(
            AuditLogEntity(
                category = "CONNECTOR",
                severity = if (newStatus == "APPROVED") "INFO" else "WARN",
                action = "CONNECTION_$newStatus",
                actor = "ADMIN",
                details = "${req.appName} (${req.appId}) marked $newStatus"
            )
        )
    }

    suspend fun setAppStatus(app: BuiltAppEntity, status: String) {
        dao.upsertBuiltApp(app.copy(connectionStatus = status, updatedAt = System.currentTimeMillis()))
        dao.getAllConnectionRequests()
            .filter { it.appId == app.appId }
            .forEach { r ->
                val reqStatus = if (status == "CONNECTED") "APPROVED" else status
                dao.updateConnectionRequest(r.copy(status = reqStatus, reviewedAt = System.currentTimeMillis()))
            }
        dao.insertAuditLog(
            AuditLogEntity(
                category = "CONNECTOR",
                severity = if (status == "CONNECTED") "INFO" else "WARN",
                action = "APP_STATUS_$status",
                actor = "ADMIN",
                details = "${app.name} (${app.appId}) set to $status"
            )
        )
    }

    suspend fun updateAppPermissions(app: BuiltAppEntity, perms: List<String>) {
        val csv = perms.joinToString(",")
        dao.upsertBuiltApp(app.copy(permissions = csv, updatedAt = System.currentTimeMillis()))
        dao.getApiKeysForApp(app.appId).forEach { k ->
            if (!k.isRevoked) dao.updateApiKey(k.copy(permissions = csv))
        }
        dao.insertAuditLog(
            AuditLogEntity(
                category = "SECURITY",
                severity = "INFO",
                action = "APP_PERMISSIONS_UPDATED",
                actor = "ADMIN",
                details = "${app.appId} scopes updated to: $csv"
            )
        )
    }

    suspend fun deleteApp(app: BuiltAppEntity) {
        dao.getApiKeysForApp(app.appId).forEach { dao.deleteApiKey(it) }
        dao.getAllConnectionRequests().filter { it.appId == app.appId }.forEach { dao.deleteConnectionRequest(it) }
        cloud.deleteRelative(app.vaultFolder.removePrefix("/"))
        dao.deleteBuiltApp(app)
        dao.insertAuditLog(
            AuditLogEntity(
                category = "CONNECTOR",
                severity = "WARN",
                action = "APP_DELETED",
                actor = "ADMIN",
                details = "Removed app '${app.name}' (${app.appId}), revoked keys, and deleted isolated vault folder."
            )
        )
    }

    /**
     * Real connection test hitting the live Node A HTTP Gateway when running.
     * Never falsely reports CONNECTED unless the HTTP test succeeds!
     */
    suspend fun testLiveGatewayConnection(
        serverUrl: String,
        appId: String,
        rawApiKey: String
    ): ConnectionTestOutcome = withContext(Dispatchers.IO) {
        try {
            val cleanBase = serverUrl.trim().trimEnd('/')
            val req = Request.Builder()
                .url("$cleanBase/api/v1/apps/test")
                .header("Authorization", "Bearer ${rawApiKey.trim()}")
                .header("X-Janiverse-App-Id", appId.trim())
                .post("{}".toRequestBody("application/json".toMediaType()))
                .build()

            probeClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                val json = runCatching { JSONObject(raw) }.getOrNull()
                val outcome = when (resp.code) {
                    200 -> {
                        val st = json?.optString("connection_status", "CONNECTED") ?: "CONNECTED"
                        ConnectionTestOutcome(st, raw.ifBlank { "Verified HTTP 200" })
                    }
                    401 -> ConnectionTestOutcome("AUTHENTICATION FAILED", raw)
                    403 -> {
                        val err = json?.optString("error").orEmpty()
                        if (err.contains("pending", true)) ConnectionTestOutcome("PENDING", raw)
                        else ConnectionTestOutcome("PERMISSION DENIED", raw)
                    }
                    429 -> ConnectionTestOutcome("PERMISSION DENIED", "Rate limit exceeded (HTTP 429)")
                    else -> ConnectionTestOutcome("SERVER UNAVAILABLE", "HTTP ${resp.code}: $raw")
                }
                val app = dao.getBuiltAppById(appId)
                if (app != null) {
                    dao.upsertBuiltApp(
                        app.copy(
                            lastConnectedAt = if (outcome.status == "CONNECTED") System.currentTimeMillis() else app.lastConnectedAt,
                            lastError = if (outcome.status == "CONNECTED") "" else outcome.details.take(180)
                        )
                    )
                }
                outcome
            }
        } catch (e: Exception) {
            ConnectionTestOutcome(
                "SERVER UNAVAILABLE",
                "Could not reach $serverUrl. Make sure Node A HTTP Server is turned ON. (${e.localizedMessage})"
            )
        }
    }
}
