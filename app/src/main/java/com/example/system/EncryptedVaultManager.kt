package com.example.system

import android.content.Context
import com.example.data.db.AuditLogEntity
import com.example.data.db.AutomationTaskEntity
import com.example.data.db.BuiltAppEntity
import com.example.data.db.CloudFileEntity
import com.example.data.db.CommMessageEntity
import com.example.data.db.ConnectionRequestEntity
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.CustomRecordEntity
import com.example.data.db.JaniverseDao
import com.example.data.db.MemoryNoteEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

data class VaultExportSummary(
    val archiveBytes: Long,
    val rawBytes: Long,
    val fileCount: Int,
    val dbCount: Int,
    val recordCount: Int,
    val noteCount: Int,
    val appCount: Int
)

data class VaultRestoreSummary(
    val fileCount: Int,
    val dbCount: Int,
    val recordCount: Int,
    val noteCount: Int,
    val appCount: Int
)

/**
 * Compressed (ZIP) + Authenticated Password-Encrypted (PBKDF2 + AES-256-GCM) .jnvault archive engine.
 * Designed for zero-permission SAF export/restore to Google Drive, Downloads, SD card, or USB.
 * Survives app uninstall and phone changes. Never hardcodes any password.
 */
class EncryptedVaultManager(
    private val context: Context,
    private val dao: JaniverseDao,
    private val cloud: CloudStorageManager
) {
    companion object {
        private val MAGIC = "JNVLT001".toByteArray(Charsets.US_ASCII)
        private const val KDF_SHA256: Byte = 1
        private const val KDF_SHA1_LEGACY: Byte = 2
        private const val DEFAULT_ITERATIONS = 100_000
        private const val SALT_BYTES = 16
        private const val IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val IO_BUF = 8192
    }

    suspend fun exportEncryptedVault(password: String, destination: OutputStream): Result<VaultExportSummary> =
        runCatching {
            withContext(Dispatchers.IO) {
                require(password.length >= 6) { "Recovery password must be at least 6 characters." }
                val tempZip = File.createTempFile("jnv_pack_", ".zip", context.cacheDir)
                try {
                    val dbs = dao.getAllCustomDatabases()
                    val recs = dao.getAllCustomRecords()
                    val notes = dao.getAllMemoryNotes()
                    val comms = dao.getAllCommMessages()
                    val automations = dao.getAllAutomations()
                    val apps = dao.getAllBuiltApps()
                    val requests = dao.getAllConnectionRequests()
                    val cloudMeta = dao.getAllCloudFiles().filter { !it.isFolder }
                        .associateBy { it.relativePath.replace("\\", "/") }

                    var rawBytes = 0L
                    var packedFiles = 0

                    val manifest = JSONObject()
                        .put("schema", "janiverse_jnvault_v1")
                        .put("created_at", System.currentTimeMillis())
                        .put("custom_databases", JSONArray().apply {
                            dbs.forEach { d ->
                                put(JSONObject()
                                    .put("id", d.id).put("name", d.name)
                                    .put("description", d.description)
                                    .put("engineLabel", d.engineLabel)
                                    .put("schemaSummary", d.schemaSummary))
                            }
                        })
                        .put("custom_records", JSONArray().apply {
                            recs.forEach { r ->
                                put(JSONObject()
                                    .put("databaseId", r.databaseId)
                                    .put("recordKey", r.recordKey)
                                    .put("payload", r.payload)
                                    .put("tag", r.tag))
                            }
                        })
                        .put("memory_notes", JSONArray().apply {
                            notes.forEach { n ->
                                put(JSONObject()
                                    .put("title", n.title).put("content", n.content)
                                    .put("category", n.category).put("isPrivate", n.isPrivate))
                            }
                        })
                        .put("comm_messages", JSONArray().apply {
                            comms.forEach { c ->
                                put(JSONObject()
                                    .put("channel", c.channel).put("sender", c.sender)
                                    .put("body", c.body).put("isSystem", c.isSystem))
                            }
                        })
                        .put("automations", JSONArray().apply {
                            automations.forEach { a ->
                                put(JSONObject()
                                    .put("name", a.name).put("description", a.description)
                                    .put("triggerType", a.triggerType)
                                    .put("actionType", a.actionType)
                                    .put("isEnabled", a.isEnabled))
                            }
                        })
                        .put("built_apps", JSONArray().apply {
                            apps.forEach { a ->
                                put(JSONObject()
                                    .put("appId", a.appId).put("name", a.name)
                                    .put("description", a.description)
                                    .put("platform", a.platform).put("source", a.source)
                                    .put("connectionStatus", a.connectionStatus)
                                    .put("permissions", a.permissions)
                                    .put("storageQuotaMb", a.storageQuotaMb)
                                    .put("storageUsedBytes", a.storageUsedBytes)
                                    .put("vaultFolder", a.vaultFolder)
                                    .put("generatedFilesFolder", a.generatedFilesFolder)
                                    .put("developerInfo", a.developerInfo))
                            }
                        })
                        .put("connection_requests", JSONArray().apply {
                            requests.forEach { r ->
                                put(JSONObject()
                                    .put("appId", r.appId).put("appName", r.appName)
                                    .put("platform", r.platform)
                                    .put("developerInfo", r.developerInfo)
                                    .put("requestedServices", r.requestedServices)
                                    .put("status", r.status).put("authStatus", r.authStatus))
                            }
                        })

                    val fileMetaArr = JSONArray()
                    ZipOutputStream(BufferedOutputStream(tempZip.outputStream())).use { zos ->
                        zos.setLevel(Deflater.DEFAULT_COMPRESSION)
                        val diskFiles = cloud.rootDir.walkTopDown().filter { file ->
                            if (!file.isFile) return@filter false
                            val rel = file.relativeTo(cloud.rootDir).path.replace("\\", "/")
                            // Skip old backups folder and .jnvault archives to prevent recursive bloat
                            !rel.startsWith("backups/") && !rel.endsWith(".jnvault")
                        }.toList()

                        val buf = ByteArray(IO_BUF)
                        diskFiles.forEach { file ->
                            val rel = file.relativeTo(cloud.rootDir).path.replace("\\", "/")
                            val meta = cloudMeta[rel]
                            fileMetaArr.put(
                                JSONObject()
                                    .put("relativePath", rel)
                                    .put("name", meta?.name ?: file.name)
                                    .put("folder", meta?.folder ?: relParentFolder(rel))
                                    .put("mimeType", meta?.mimeType ?: "application/octet-stream")
                                    .put("isPrivate", meta?.isPrivate ?: true)
                                    .put("sha256", meta?.sha256 ?: cloud.sha256File(file))
                            )
                            zos.putNextEntry(ZipEntry("vault/$rel"))
                            file.inputStream().use { input ->
                                var read = input.read(buf)
                                while (read >= 0) {
                                    if (read > 0) {
                                        zos.write(buf, 0, read)
                                        rawBytes += read
                                    }
                                    read = input.read(buf)
                                }
                            }
                            zos.closeEntry()
                            packedFiles++
                        }

                        manifest.put("vault_files", fileMetaArr)
                        val manifestBytes = manifest.toString(2).toByteArray(Charsets.UTF_8)
                        rawBytes += manifestBytes.size
                        zos.putNextEntry(ZipEntry("manifest.json"))
                        zos.write(manifestBytes)
                        zos.closeEntry()
                    }

                    // Encrypt temp ZIP -> destination stream with PBKDF2 + AES-256-GCM
                    val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
                    val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
                    val (kdfId, key) = deriveKeyBestAvailable(password, salt, DEFAULT_ITERATIONS)
                    val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                        init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                    }

                    var writtenBytes = 0L
                    DataOutputStream(BufferedOutputStream(destination)).use { dos ->
                        dos.write(MAGIC)
                        dos.writeByte(kdfId.toInt())
                        dos.writeInt(DEFAULT_ITERATIONS)
                        dos.write(salt)
                        dos.write(iv)
                        writtenBytes += MAGIC.size + 1 + 4 + salt.size + iv.size

                        val buf = ByteArray(IO_BUF)
                        tempZip.inputStream().use { fis ->
                            var read = fis.read(buf)
                            while (read >= 0) {
                                if (read > 0) {
                                    val enc = cipher.update(buf, 0, read)
                                    if (enc != null && enc.isNotEmpty()) {
                                        dos.write(enc)
                                        writtenBytes += enc.size
                                    }
                                }
                                read = fis.read(buf)
                            }
                        }
                        val tail = cipher.doFinal()
                        dos.write(tail)
                        writtenBytes += tail.size
                        dos.flush()
                    }

                    dao.insertAuditLog(
                        AuditLogEntity(
                            category = "BACKUP",
                            severity = "INFO",
                            action = "ENCRYPTED_VAULT_EXPORT",
                            actor = "ADMIN",
                            details = "Exported AES-256 .jnvault ($packedFiles files, ${dbs.size} DBs, ${recs.size} rows) • ${formatBytes(writtenBytes)} compressed from ${formatBytes(rawBytes)}"
                        )
                    )

                    VaultExportSummary(
                        archiveBytes = writtenBytes,
                        rawBytes = rawBytes,
                        fileCount = packedFiles,
                        dbCount = dbs.size,
                        recordCount = recs.size,
                        noteCount = notes.size,
                        appCount = apps.size
                    )
                } finally {
                    tempZip.delete()
                }
            }
        }

    suspend fun restoreEncryptedVault(password: String, source: InputStream): Result<VaultRestoreSummary> =
        runCatching {
            withContext(Dispatchers.IO) {
                require(password.isNotBlank()) { "Enter your recovery password." }
                val tempZip = File.createTempFile("jnv_unpack_", ".zip", context.cacheDir)
                try {
                    // 1. Parse header & decrypt + authenticate ENTIRE archive before touching local DB/files
                    DataInputStream(BufferedInputStream(source)).use { dis ->
                        val headerMagic = ByteArray(MAGIC.size)
                        dis.readFully(headerMagic)
                        require(headerMagic.contentEquals(MAGIC)) { "Invalid .jnvault archive header." }

                        val kdfId = dis.readByte()
                        val iterations = dis.readInt()
                        require(iterations in 10_000..1_000_000) { "Unsupported archive parameters." }

                        val salt = ByteArray(SALT_BYTES).also { dis.readFully(it) }
                        val iv = ByteArray(IV_BYTES).also { dis.readFully(it) }
                        val key = deriveKeyById(kdfId, password, salt, iterations)

                        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
                            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                        }

                        tempZip.outputStream().buffered().use { out ->
                            val buf = ByteArray(IO_BUF)
                            var read = dis.read(buf)
                            while (read >= 0) {
                                if (read > 0) {
                                    val dec = cipher.update(buf, 0, read)
                                    if (dec != null && dec.isNotEmpty()) out.write(dec)
                                }
                                read = dis.read(buf)
                            }
                            try {
                                val finalChunk = cipher.doFinal()
                                if (finalChunk.isNotEmpty()) out.write(finalChunk)
                            } catch (_: AEADBadTagException) {
                                throw SecurityException("Wrong recovery password or corrupted .jnvault file.")
                            }
                        }
                    }

                    // 2. Extract vault files safely (Zip-Slip protected) and read manifest.json
                    var manifestJson: JSONObject? = null
                    var restoredFiles = 0
                    val buf = ByteArray(IO_BUF)
                    ZipInputStream(BufferedInputStream(tempZip.inputStream())).use { zis ->
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val name = entry.name.replace("\\", "/")
                            if (!entry.isDirectory) {
                                when {
                                    name == "manifest.json" -> {
                                        manifestJson = JSONObject(zis.readBytes().toString(Charsets.UTF_8))
                                    }
                                    name.startsWith("vault/") -> {
                                        val rel = name.removePrefix("vault/")
                                        val target = cloud.resolveSafeFile(rel)
                                        target.parentFile?.mkdirs()
                                        target.outputStream().use { out ->
                                            var r = zis.read(buf)
                                            while (r >= 0) {
                                                if (r > 0) out.write(buf, 0, r)
                                                r = zis.read(buf)
                                            }
                                        }
                                        restoredFiles++
                                    }
                                }
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }

                    val manifest = manifestJson ?: throw IllegalStateException("Archive missing manifest.json.")

                    // 3. Re-index restored Cloud Vault files without duplicating identical paths
                    val existingCloudPaths = dao.getAllCloudFiles().map { it.relativePath.replace("\\", "/") }.toSet()
                    val vFiles = manifest.optJSONArray("vault_files") ?: JSONArray()
                    for (i in 0 until vFiles.length()) {
                        val obj = vFiles.getJSONObject(i)
                        val rel = obj.getString("relativePath").replace("\\", "/")
                        if (rel in existingCloudPaths) continue
                        val disk = runCatching { cloud.resolveSafeFile(rel) }.getOrNull() ?: continue
                        if (!disk.exists()) continue
                        dao.insertCloudFile(
                            CloudFileEntity(
                                name = obj.optString("name", disk.name),
                                relativePath = rel,
                                folder = obj.optString("folder", relParentFolder(rel)),
                                isFolder = false,
                                mimeType = obj.optString("mimeType", "application/octet-stream"),
                                sizeBytes = disk.length(),
                                sha256 = obj.optString("sha256", cloud.sha256File(disk)),
                                isPrivate = obj.optBoolean("isPrivate", true)
                            )
                        )
                    }

                    // 4. Restore custom DBs & records
                    val dbMap = mutableMapOf<Long, Long>()
                    val existingDbs = dao.getAllCustomDatabases().associateBy { it.name }
                    val dbsArr = manifest.optJSONArray("custom_databases") ?: JSONArray()
                    var dbRestored = 0
                    for (i in 0 until dbsArr.length()) {
                        val obj = dbsArr.getJSONObject(i)
                        val oldId = obj.getLong("id")
                        val dbName = obj.getString("name")
                        val targetId = existingDbs[dbName]?.id ?: dao.insertCustomDatabase(
                            CustomDatabaseEntity(
                                name = dbName,
                                description = obj.optString("description"),
                                engineLabel = obj.optString("engineLabel", "JANIVERSE-SQLITE"),
                                schemaSummary = obj.optString("schemaSummary", "key-value / json")
                            )
                        )
                        dbMap[oldId] = targetId
                        dbRestored++
                    }

                    val existingRecSet = dao.getAllCustomRecords()
                        .map { "${it.databaseId}|${it.recordKey}|${it.payload}" }.toMutableSet()
                    val recsArr = manifest.optJSONArray("custom_records") ?: JSONArray()
                    var recRestored = 0
                    for (i in 0 until recsArr.length()) {
                        val obj = recsArr.getJSONObject(i)
                        val mappedDb = dbMap[obj.getLong("databaseId")] ?: continue
                        val key = obj.getString("recordKey")
                        val payload = obj.getString("payload")
                        val sig = "$mappedDb|$key|$payload"
                        if (existingRecSet.add(sig)) {
                            dao.insertCustomRecord(
                                CustomRecordEntity(
                                    databaseId = mappedDb,
                                    recordKey = key,
                                    payload = payload,
                                    tag = obj.optString("tag", "RESTORED")
                                )
                            )
                            recRestored++
                        }
                    }

                    // 5. Restore AI memory notes (skipping exact duplicates)
                    val existingNotes = dao.getAllMemoryNotes().map { "${it.title}|${it.content}" }.toMutableSet()
                    val notesArr = manifest.optJSONArray("memory_notes") ?: JSONArray()
                    var notesRestored = 0
                    for (i in 0 until notesArr.length()) {
                        val obj = notesArr.getJSONObject(i)
                        val title = obj.getString("title")
                        val content = obj.getString("content")
                        if (existingNotes.add("$title|$content")) {
                            dao.insertMemoryNote(
                                MemoryNoteEntity(
                                    title = title,
                                    content = content,
                                    category = obj.optString("category", "KNOWLEDGE"),
                                    isPrivate = obj.optBoolean("isPrivate", true)
                                )
                            )
                            notesRestored++
                        }
                    }

                    // 6. Restore comm messages & automations & built apps metadata
                    val existingComms = dao.getAllCommMessages().map { "${it.channel}|${it.sender}|${it.body}" }.toMutableSet()
                    val commsArr = manifest.optJSONArray("comm_messages") ?: JSONArray()
                    for (i in 0 until commsArr.length()) {
                        val obj = commsArr.getJSONObject(i)
                        val ch = obj.optString("channel", "LOCAL_ADMIN")
                        val sender = obj.optString("sender", "RESTORED")
                        val body = obj.optString("body")
                        if (existingComms.add("$ch|$sender|$body")) {
                            dao.insertCommMessage(
                                CommMessageEntity(channel = ch, sender = sender, body = body, isSystem = obj.optBoolean("isSystem", false))
                            )
                        }
                    }

                    val existingAutos = dao.getAllAutomations().map { it.name }.toMutableSet()
                    val autosArr = manifest.optJSONArray("automations") ?: JSONArray()
                    for (i in 0 until autosArr.length()) {
                        val obj = autosArr.getJSONObject(i)
                        val nm = obj.getString("name")
                        if (existingAutos.add(nm)) {
                            dao.insertAutomation(
                                AutomationTaskEntity(
                                    name = nm,
                                    description = obj.optString("description"),
                                    triggerType = obj.optString("triggerType", "MANUAL"),
                                    actionType = obj.optString("actionType", "AUDIT_CHECK"),
                                    isEnabled = obj.optBoolean("isEnabled", true)
                                )
                            )
                        }
                    }

                    val existingApps = dao.getAllBuiltApps().map { it.appId }.toSet()
                    val appsArr = manifest.optJSONArray("built_apps") ?: JSONArray()
                    var appsRestored = 0
                    for (i in 0 until appsArr.length()) {
                        val obj = appsArr.getJSONObject(i)
                        val appId = obj.getString("appId")
                        if (appId in existingApps) continue
                        val linkedDb = dao.getAllCustomDatabases().firstOrNull { it.name == "${appId}_db" }?.id
                        dao.upsertBuiltApp(
                            BuiltAppEntity(
                                appId = appId,
                                name = obj.getString("name"),
                                description = obj.optString("description"),
                                platform = obj.optString("platform", "WEB"),
                                source = obj.optString("source", "AI_BUILDER"),
                                connectionStatus = obj.optString("connectionStatus", "DISCONNECTED"),
                                permissions = obj.optString("permissions"),
                                storageQuotaMb = obj.optInt("storageQuotaMb", 250),
                                storageUsedBytes = obj.optLong("storageUsedBytes", 0L),
                                dbId = linkedDb,
                                vaultFolder = obj.optString("vaultFolder", "/apps/$appId"),
                                generatedFilesFolder = obj.optString("generatedFilesFolder"),
                                developerInfo = obj.optString("developerInfo")
                            )
                        )
                        appsRestored++
                    }

                    val reqArr = manifest.optJSONArray("connection_requests") ?: JSONArray()
                    val existingReqPairs = dao.getAllConnectionRequests().map { "${it.appId}|${it.status}" }.toMutableSet()
                    for (i in 0 until reqArr.length()) {
                        val obj = reqArr.getJSONObject(i)
                        val appId = obj.getString("appId")
                        val status = obj.optString("status", "PENDING")
                        if (existingReqPairs.add("$appId|$status")) {
                            dao.insertConnectionRequest(
                                ConnectionRequestEntity(
                                    appId = appId,
                                    appName = obj.optString("appName", appId),
                                    platform = obj.optString("platform", "EXTERNAL"),
                                    developerInfo = obj.optString("developerInfo"),
                                    requestedServices = obj.optString("requestedServices"),
                                    status = status,
                                    authStatus = obj.optString("authStatus", "RESTORED")
                                )
                            )
                        }
                    }

                    dao.insertAuditLog(
                        AuditLogEntity(
                            category = "BACKUP",
                            severity = "WARN",
                            action = "ENCRYPTED_VAULT_RESTORED",
                            actor = "ADMIN",
                            details = "Recovered $restoredFiles files, $dbRestored DBs, $recRestored rows, $notesRestored notes, $appsRestored apps from encrypted .jnvault"
                        )
                    )

                    VaultRestoreSummary(
                        fileCount = restoredFiles,
                        dbCount = dbRestored,
                        recordCount = recRestored,
                        noteCount = notesRestored,
                        appCount = appsRestored
                    )
                } finally {
                    tempZip.delete()
                }
            }
        }

    private fun deriveKeyBestAvailable(password: String, salt: ByteArray, iterations: Int): Pair<Byte, SecretKeySpec> {
        return try {
            val kdf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val bytes = kdf.generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded
            KDF_SHA256 to SecretKeySpec(bytes, "AES")
        } catch (_: Exception) {
            val kdf = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1")
            val bytes = kdf.generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded
            KDF_SHA1_LEGACY to SecretKeySpec(bytes, "AES")
        }
    }

    private fun deriveKeyById(kdfId: Byte, password: String, salt: ByteArray, iterations: Int): SecretKeySpec {
        val algo = when (kdfId) {
            KDF_SHA256 -> "PBKDF2WithHmacSHA256"
            KDF_SHA1_LEGACY -> "PBKDF2WithHmacSHA1"
            else -> throw IllegalArgumentException("Unsupported encryption KDF id=$kdfId")
        }
        val kdf = SecretKeyFactory.getInstance(algo)
        val bytes = kdf.generateSecret(PBEKeySpec(password.toCharArray(), salt, iterations, 256)).encoded
        return SecretKeySpec(bytes, "AES")
    }

    private fun relParentFolder(relPath: String): String {
        val idx = relPath.lastIndexOf('/')
        return if (idx <= 0) "/" else "/" + relPath.substring(0, idx)
    }
}
