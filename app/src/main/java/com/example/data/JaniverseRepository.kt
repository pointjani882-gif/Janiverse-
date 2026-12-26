package com.example.data

import android.content.Context
import android.net.Uri
import com.example.data.ai.AiReply
import com.example.data.ai.HybridJaniverseAiRepository
import com.example.data.db.AuditLogEntity
import com.example.data.db.AutomationTaskEntity
import com.example.data.db.ChatMessageEntity
import com.example.data.db.CloudFileEntity
import com.example.data.db.CommMessageEntity
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.CustomRecordEntity
import com.example.data.db.JaniverseDatabase
import com.example.data.db.ManagedItemEntity
import com.example.data.db.MemoryNoteEntity
import com.example.data.db.NodeEntity
import com.example.data.prefs.JaniversePreferences
import com.example.system.CloudStorageManager
import com.example.system.DeviceTelemetryProvider
import com.example.system.EncryptedVaultManager
import com.example.system.ExternalDriveManager
import com.example.system.NodeALocalServer
import com.example.system.formatBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class DatabaseStats(
    val dbFileName: String,
    val dbSizeBytes: Long,
    val journalMode: String,
    val integrityResult: String,
    val tableCounts: List<Pair<String, Int>>
)

class JaniverseRepository(private val context: Context) {
    val db = JaniverseDatabase.getInstance(context)
    val dao = db.dao()
    val prefs = JaniversePreferences(context)
    val telemetry = DeviceTelemetryProvider(context)
    val cloud = CloudStorageManager(context)
    val encryptedVault = EncryptedVaultManager(context, dao, cloud)
    val externalDrive = ExternalDriveManager(context)
    val apps = AppConnectivityRepository(dao, cloud)
    val ai = HybridJaniverseAiRepository(dao, telemetry, cloud)
    val localServer = NodeALocalServer(
        dao = dao,
        telemetryProvider = telemetry,
        cloudStorage = cloud,
        tokenProvider = {
            val s = prefs.settingsFlow.first()
            s.requireServerToken to s.serverBearerToken
        },
        configProvider = {
            val s = prefs.settingsFlow.first()
            com.example.system.ServerRuntimeConfig(
                corsAllowedOrigins = s.corsAllowedOrigins,
                maxUploadBytes = s.maxUploadMb * 1024 * 1024
            )
        },
        readinessCheck = {
            runCatching {
                db.openHelper.readableDatabase.query("PRAGMA integrity_check;").use { c ->
                    c.moveToFirst() && c.getString(0).equals("ok", ignoreCase = true)
                }
            }.getOrDefault(false)
        },
        aiHandler = { prompt, allowPrivate ->
            val s = prefs.settingsFlow.first()
            ai.respond(prompt, s, useExternalEndpoint = false, allowPrivateContextForThisCall = allowPrivate).text
        }
    )

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    // --- Real Audit Logging ---
    suspend fun log(category: String, severity: String, action: String, details: String, actor: String = "ADMIN") {
        dao.insertAuditLog(
            AuditLogEntity(
                category = category,
                severity = severity,
                action = action,
                actor = actor,
                details = details
            )
        )
    }

    // --- Real Personal Cloud Vault Actions ---
    suspend fun createFolder(parentFolder: String, rawFolderName: String): Result<CloudFileEntity> = runCatching {
        val cleanName = rawFolderName.trim().replace(Regex("[^a-zA-Z0-9._ -]"), "_")
        require(cleanName.isNotBlank()) { "Folder name required" }
        val fullPath = if (parentFolder == "/") "/$cleanName" else "${parentFolder.trimEnd('/')}/$cleanName"
        cloud.ensureFolder(fullPath)
        val rel = fullPath.removePrefix("/")
        val entity = CloudFileEntity(
            name = cleanName,
            relativePath = rel,
            folder = parentFolder,
            isFolder = true,
            mimeType = "inode/directory",
            sizeBytes = 0L,
            isPrivate = true
        )
        val id = dao.insertCloudFile(entity)
        log("CLOUD", "INFO", "FOLDER_CREATED", "Created vault folder $fullPath")
        entity.copy(id = id)
    }

    suspend fun saveTextToVault(folder: String, fileName: String, content: String, isPrivate: Boolean = true): Result<CloudFileEntity> =
        runCatching {
            val saved = cloud.saveTextFile(folder, fileName, content, "text/plain")
            val entity = CloudFileEntity(
                name = saved.name,
                relativePath = saved.relativePath,
                folder = saved.folder,
                isFolder = false,
                mimeType = saved.mimeType,
                sizeBytes = saved.sizeBytes,
                sha256 = saved.sha256,
                isPrivate = isPrivate
            )
            val id = dao.insertCloudFile(entity)
            log("CLOUD", "INFO", "FILE_SAVED", "Saved ${saved.name} (${formatBytes(saved.sizeBytes)}) in ${saved.folder}")
            entity.copy(id = id)
        }

    suspend fun importUriToVault(uri: Uri, folder: String, isPrivate: Boolean = true): Result<CloudFileEntity> = runCatching {
        val saved = cloud.importFromUri(uri, folder)
        val entity = CloudFileEntity(
            name = saved.name,
            relativePath = saved.relativePath,
            folder = saved.folder,
            isFolder = false,
            mimeType = saved.mimeType,
            sizeBytes = saved.sizeBytes,
            sha256 = saved.sha256,
            isPrivate = isPrivate
        )
        val id = dao.insertCloudFile(entity)
        log("CLOUD", "INFO", "FILE_UPLOADED", "Uploaded ${saved.name} (${formatBytes(saved.sizeBytes)}) to ${saved.folder}")
        entity.copy(id = id)
    }

    suspend fun deleteVaultItem(item: CloudFileEntity): Result<Unit> = runCatching {
        cloud.deleteRelative(item.relativePath)
        if (item.isFolder) {
            val prefix = if (item.folder == "/") "/${item.name}" else "${item.folder.trimEnd('/')}/${item.name}"
            dao.deleteCloudFolderCascade(prefix, item.relativePath)
        } else {
            dao.deleteCloudFile(item)
        }
        log("CLOUD", "WARN", "ITEM_DELETED", "Deleted ${item.name} from ${item.folder}")
    }

    suspend fun toggleFilePrivacy(item: CloudFileEntity) {
        val updated = item.copy(isPrivate = !item.isPrivate, updatedAt = System.currentTimeMillis())
        dao.updateCloudFile(updated)
        log("SECURITY", "INFO", "FILE_PRIVACY_CHANGED", "${item.name} private AI lock=${updated.isPrivate}")
    }

    suspend fun updateVaultTextFile(item: CloudFileEntity, newContent: String): Result<CloudFileEntity> = runCatching {
        val saved = cloud.overwriteTextFile(item.relativePath, newContent)
        val updated = item.copy(
            sizeBytes = saved.sizeBytes,
            sha256 = saved.sha256,
            updatedAt = System.currentTimeMillis()
        )
        dao.updateCloudFile(updated)
        log("CLOUD", "INFO", "FILE_UPDATED", "Edited ${item.name} (${formatBytes(saved.sizeBytes)}) in place")
        updated
    }

    suspend fun renameVaultItem(item: CloudFileEntity, newName: String): Result<CloudFileEntity> = runCatching {
        require(!item.isFolder) { "Folder renaming coming soon; rename files directly." }
        val (safeName, newRel) = cloud.renameRelative(item.relativePath, newName)
        val updated = item.copy(
            name = safeName,
            relativePath = newRel,
            updatedAt = System.currentTimeMillis()
        )
        dao.updateCloudFile(updated)
        log("CLOUD", "INFO", "FILE_RENAMED", "Renamed '${item.name}' -> '$safeName'")
        updated
    }

    suspend fun verifyVaultFile(item: CloudFileEntity): Boolean {
        if (item.sha256.isBlank()) return false
        val ok = cloud.verifySha256(item.relativePath, item.sha256)
        log("CLOUD", if (ok) "INFO" else "ALERT", "FILE_VERIFY", "${item.name} SHA-256=${if (ok) "PASS" else "MISMATCH"}")
        return ok
    }

    suspend fun runReadOnlySqlQuery(rawSql: String): Result<Pair<List<String>, List<List<String>>>> = runCatching {
        withContext(Dispatchers.IO) {
            val trimmed = rawSql.trim().trimEnd(';').trim()
            require(trimmed.isNotBlank()) { "Enter a SQL query." }
            val upper = trimmed.uppercase()
            val allowed = upper.startsWith("SELECT ") || upper.startsWith("PRAGMA ") || upper.startsWith("EXPLAIN ")
            require(allowed) { "For safety, the SQL console only runs read-only SELECT, PRAGMA, or EXPLAIN queries." }
            require(!trimmed.contains(';')) { "Only a single statement is permitted per query." }

            val sqLiteDb = db.openHelper.readableDatabase
            sqLiteDb.query(trimmed).use { cursor ->
                val cols = cursor.columnNames.toList()
                val rows = mutableListOf<List<String>>()
                var count = 0
                while (cursor.moveToNext() && count < 100) {
                    val row = cols.indices.map { idx ->
                        when {
                            cursor.isNull(idx) -> "NULL"
                            else -> cursor.getString(idx) ?: ""
                        }
                    }
                    rows.add(row)
                    count++
                }
                cols to rows
            }
        }
    }

    // --- Real Local Database Stats & Integrity Check ---
    suspend fun inspectDatabase(): DatabaseStats = withContext(Dispatchers.IO) {
        val dbFile = context.getDatabasePath(JaniverseDatabase.DB_NAME)
        val walFile = File(dbFile.path + "-wal")
        val shmFile = File(dbFile.path + "-shm")
        val totalSize = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (walFile.exists()) walFile.length() else 0L) +
            (if (shmFile.exists()) shmFile.length() else 0L)

        val sqLiteDb = db.openHelper.readableDatabase
        val journalMode = sqLiteDb.query("PRAGMA journal_mode;").use {
            if (it.moveToFirst()) it.getString(0).uppercase() else "UNKNOWN"
        }
        val integrity = sqLiteDb.query("PRAGMA integrity_check;").use {
            if (it.moveToFirst()) it.getString(0) else "unknown"
        }

        val counts = listOf(
            "custom_databases" to dao.countCustomDatabases(),
            "custom_records" to dao.countCustomRecords(),
            "cloud_files" to dao.countCloudFiles(),
            "memory_notes" to dao.countMemoryNotes(),
            "chat_messages" to dao.countChatMessages(),
            "automation_tasks" to dao.countAutomations(),
            "audit_logs" to dao.countAuditLogs(),
            "nodes" to dao.countNodes(),
            "managed_items" to dao.countManagedItems(),
            "comm_messages" to dao.countCommMessages(),
            "built_apps" to dao.countBuiltApps(),
            "api_keys" to dao.countApiKeys(),
            "connection_requests" to dao.countConnectionRequests(),
            "api_usage_logs" to dao.countApiUsageLogs()
        )
        DatabaseStats(
            dbFileName = JaniverseDatabase.DB_NAME,
            dbSizeBytes = totalSize,
            journalMode = journalMode,
            integrityResult = integrity,
            tableCounts = counts
        )
    }

    // --- Real Local Backup & Restore (JSON Snapshot + SHA-256) ---
    suspend fun createBackupSnapshot(label: String = "Manual Snapshot"): Result<ManagedItemEntity> = runCatching {
        withContext(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val root = JSONObject()
            root.put("schema", "janiverse_backup_v1")
            root.put("created_at", System.currentTimeMillis())
            root.put("label", label)

            // Custom databases & records
            val dbsArr = JSONArray()
            dao.getAllCustomDatabases().forEach { d ->
                dbsArr.put(
                    JSONObject()
                        .put("id", d.id)
                        .put("name", d.name)
                        .put("description", d.description)
                        .put("engineLabel", d.engineLabel)
                        .put("schemaSummary", d.schemaSummary)
                )
            }
            root.put("custom_databases", dbsArr)

            val recsArr = JSONArray()
            dao.getAllCustomRecords().forEach { r ->
                recsArr.put(
                    JSONObject()
                        .put("databaseId", r.databaseId)
                        .put("recordKey", r.recordKey)
                        .put("payload", r.payload)
                        .put("tag", r.tag)
                )
            }
            root.put("custom_records", recsArr)

            val notesArr = JSONArray()
            dao.getAllMemoryNotes().forEach { n ->
                notesArr.put(
                    JSONObject()
                        .put("title", n.title)
                        .put("content", n.content)
                        .put("category", n.category)
                        .put("isPrivate", n.isPrivate)
                )
            }
            root.put("memory_notes", notesArr)

            val commArr = JSONArray()
            dao.getAllCommMessages().forEach { c ->
                commArr.put(
                    JSONObject()
                        .put("channel", c.channel)
                        .put("sender", c.sender)
                        .put("body", c.body)
                        .put("isSystem", c.isSystem)
                )
            }
            root.put("comm_messages", commArr)

            val fileName = "janiverse_backup_$stamp.json"
            val saved = cloud.saveBackupJson(fileName, root.toString(2))
            val item = ManagedItemEntity(
                itemType = "BACKUP",
                name = saved.name,
                subtitle = "$label • ${dbsArr.length()} DBs, ${recsArr.length()} records, ${notesArr.length()} notes",
                targetNode = "NODE_A",
                status = "VERIFIED",
                configText = saved.relativePath,
                checksum = saved.sha256,
                sizeBytes = saved.sizeBytes
            )
            val id = dao.insertManagedItem(item)
            log("BACKUP", "INFO", "SNAPSHOT_CREATED", "Saved verified snapshot ${saved.name} (${formatBytes(saved.sizeBytes)})")
            item.copy(id = id)
        }
    }

    suspend fun verifyBackup(item: ManagedItemEntity): Boolean {
        val ok = cloud.verifySha256(item.configText, item.checksum)
        log(
            "BACKUP",
            if (ok) "INFO" else "ALERT",
            "SNAPSHOT_VERIFY",
            "${item.name} integrity=${if (ok) "PASS" else "FAIL"}"
        )
        return ok
    }

    suspend fun restoreBackup(item: ManagedItemEntity): Result<String> = runCatching {
        withContext(Dispatchers.IO) {
            val valid = cloud.verifySha256(item.configText, item.checksum)
            require(valid) { "Backup SHA-256 verification failed! Restore aborted." }
            val json = JSONObject(cloud.readTextFile(item.configText, maxBytes = 5_000_000))
            val dbMap = mutableMapOf<Long, Long>()
            val existingDbs = dao.getAllCustomDatabases().associateBy { it.name }

            val dbsArr = json.optJSONArray("custom_databases") ?: JSONArray()
            var dbRestored = 0
            for (i in 0 until dbsArr.length()) {
                val obj = dbsArr.getJSONObject(i)
                val oldId = obj.getLong("id")
                val name = obj.getString("name")
                val match = existingDbs[name]
                val targetId = match?.id ?: dao.insertCustomDatabase(
                    CustomDatabaseEntity(
                        name = name,
                        description = obj.optString("description"),
                        engineLabel = obj.optString("engineLabel", "JANIVERSE-SQLITE"),
                        schemaSummary = obj.optString("schemaSummary", "key-value / json")
                    )
                )
                dbMap[oldId] = targetId
                dbRestored++
            }

            val recsArr = json.optJSONArray("custom_records") ?: JSONArray()
            var recRestored = 0
            for (i in 0 until recsArr.length()) {
                val obj = recsArr.getJSONObject(i)
                val mappedDb = dbMap[obj.getLong("databaseId")] ?: continue
                dao.insertCustomRecord(
                    CustomRecordEntity(
                        databaseId = mappedDb,
                        recordKey = obj.getString("recordKey"),
                        payload = obj.getString("payload"),
                        tag = obj.optString("tag", "RESTORED")
                    )
                )
                recRestored++
            }

            val notesArr = json.optJSONArray("memory_notes") ?: JSONArray()
            var notesRestored = 0
            for (i in 0 until notesArr.length()) {
                val obj = notesArr.getJSONObject(i)
                dao.insertMemoryNote(
                    MemoryNoteEntity(
                        title = obj.getString("title"),
                        content = obj.getString("content"),
                        category = obj.optString("category", "KNOWLEDGE"),
                        isPrivate = obj.optBoolean("isPrivate", true)
                    )
                )
                notesRestored++
            }

            val msg = "Restored $dbRestored DB(s), $recRestored record(s), $notesRestored memory note(s)."
            log("BACKUP", "WARN", "SNAPSHOT_RESTORED", "${item.name}: $msg")
            msg
        }
    }

    // --- Real Node Probe & Ping Scanner ---
    suspend fun pingAllNodes(): List<NodeEntity> = withContext(Dispatchers.IO) {
        val updated = dao.getAllNodes().map { node ->
            if (node.id == "node_a") {
                val port = prefs.settingsFlow.first().serverPort
                val t = telemetry.snapshot()
                val srvRunning = localServer.state.value.isRunning
                val updatedA = node.copy(
                    endpointUrl = "http://${t.localIpv4}:$port",
                    status = if (srvRunning) "ONLINE (API)" else "ONLINE (LOCAL)",
                    lastLatencyMs = 0L,
                    specs = "${t.deviceModel} • Android ${t.androidVersion} • ${t.cpuCores} cores • ${formatBytes(t.storageFreeBytes)} free",
                    lastCheckedAt = System.currentTimeMillis()
                )
                dao.upsertNode(updatedA)
                updatedA
            } else if (node.endpointUrl.isBlank()) {
                val unconf = node.copy(
                    status = "UNCONFIGURED",
                    lastLatencyMs = -1L,
                    lastCheckedAt = System.currentTimeMillis()
                )
                dao.upsertNode(unconf)
                unconf
            } else {
                val latency = probeHttpLatency(node.endpointUrl, node.authToken)
                val next = node.copy(
                    status = if (latency >= 0L) "ONLINE" else "OFFLINE",
                    lastLatencyMs = latency,
                    lastCheckedAt = System.currentTimeMillis()
                )
                dao.upsertNode(next)
                next
            }
        }
        log("NETWORK", "INFO", "NODE_PING_SWEEP", updated.joinToString(" | ") { "${it.id}=${it.status}" })
        updated
    }

    suspend fun probeUrl(url: String, bearerToken: String = ""): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val clean = url.trim().let { if (it.startsWith("http://") || it.startsWith("https://")) it else "https://$it" }
        val t0 = System.nanoTime()
        try {
            val builder = Request.Builder().url(clean).get()
            if (bearerToken.isNotBlank()) builder.header("Authorization", "Bearer $bearerToken")
            probeClient.newCall(builder.build()).execute().use { resp ->
                val ms = (System.nanoTime() - t0) / 1_000_000L
                val bodyPreview = resp.body?.string()?.take(600).orEmpty()
                true to "HTTP ${resp.code} (${ms}ms)\n$bodyPreview"
            }
        } catch (e: Exception) {
            false to (e.localizedMessage ?: "Connection failed")
        }
    }

    private fun probeHttpLatency(baseUrl: String, token: String): Long {
        val clean = baseUrl.trim().trimEnd('/').let { if (it.startsWith("http")) it else "http://$it" }
        val healthUrl = if (clean.endsWith("/api/health")) clean else "$clean/api/health"
        val t0 = System.nanoTime()
        return try {
            val req = Request.Builder().url(healthUrl).get().apply {
                if (token.isNotBlank()) header("Authorization", "Bearer $token")
            }.build()
            probeClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful || resp.code == 401) (System.nanoTime() - t0) / 1_000_000L else -1L
            }
        } catch (_: Exception) {
            -1L
        }
    }

    // --- Real Automation Task Executor ---
    suspend fun executeAutomation(task: AutomationTaskEntity): String {
        val statusMsg = when (task.actionType) {
            "BACKUP_DB" -> {
                val res = createBackupSnapshot("Auto: ${task.name}")
                res.fold(
                    onSuccess = { "OK • Saved ${it.name}" },
                    onFailure = { "FAIL • ${it.message}" }
                )
            }
            "CLEAN_CACHE" -> {
                val freed = cloud.clearExportCache()
                "OK • Freed ${formatBytes(freed)}"
            }
            "PING_NODES" -> {
                val nodes = pingAllNodes()
                val online = nodes.count { it.status.startsWith("ONLINE") }
                "OK • $online/${nodes.size} nodes online"
            }
            "SYSTEM_REPORT" -> {
                val t = telemetry.snapshot()
                val report = "RAM ${(t.ramUsedFraction * 100).toInt()}% • Storage ${formatBytes(t.storageFreeBytes)} free • Bat ${t.batteryPercent}% • ${t.networkType}"
                dao.insertCommMessage(
                    CommMessageEntity(
                        channel = "NODE_EVENTS",
                        sender = "AUTOMATION",
                        body = "[${task.name}] $report",
                        isSystem = true
                    )
                )
                "OK • $report"
            }
            else -> {
                val stats = inspectDatabase()
                "OK • SQLite integrity: ${stats.integrityResult}"
            }
        }
        dao.updateAutomation(
            task.copy(
                runCount = task.runCount + 1,
                lastRunAt = System.currentTimeMillis(),
                lastStatus = statusMsg
            )
        )
        log("AUTOMATION", "INFO", "TASK_EXECUTED", "${task.name} → $statusMsg")
        return statusMsg
    }

    // --- Chat helper ---
    suspend fun sendAiPrompt(
        prompt: String,
        useExternalEndpoint: Boolean,
        allowPrivateForThisCall: Boolean
    ): AiReply {
        val settings = prefs.settingsFlow.first()
        dao.insertChatMessage(
            ChatMessageEntity(
                role = "user",
                content = prompt,
                provider = "admin"
            )
        )
        val reply = ai.respond(prompt, settings, useExternalEndpoint, allowPrivateForThisCall)
        dao.insertChatMessage(
            ChatMessageEntity(
                role = "assistant",
                content = reply.text,
                provider = reply.provider,
                citations = reply.citations.joinToString(" | "),
                containsPrivateContext = reply.containsPrivateContext
            )
        )
        log("AI", "INFO", "AI_QUERY", "Provider=${reply.provider}, citations=${reply.citations.size}")
        return reply
    }
}
