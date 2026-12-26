package com.example.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import com.example.data.db.CloudFileEntity
import com.example.data.db.JaniverseDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ExternalDriveFile(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isDirectory: Boolean
)

/**
 * Zero-permission Storage Access Framework (SAF) manager for SD Cards, USB OTG Hard Drives,
 * and PC shared folders. Persists URI grants across restarts so unplugging & re-inserting
 * the drive automatically detects status and re-lists all saved data.
 */
class ExternalDriveManager(private val context: Context) {

    fun persistTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
    }

    fun releaseTreePermission(treeUri: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching {
            context.contentResolver.releasePersistableUriPermission(treeUri, flags)
        }
    }

    fun deriveFriendlyLabel(treeUri: Uri, driveType: String): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrDefault("")
        val suffix = docId.substringAfterLast('/').substringAfterLast(':').ifBlank { docId }
        val base = when (driveType) {
            "SD_CARD" -> "SD Card"
            "HARD_DRIVE" -> "Hard Drive / USB"
            "PC_FOLDER" -> "PC Drive Folder"
            else -> "External Storage"
        }
        return if (suffix.isNotBlank()) "$base ($suffix)" else base
    }

    suspend fun isDriveAccessible(treeUri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            val rootDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
            context.contentResolver.query(
                rootDocUri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { cursor ->
                cursor.moveToFirst()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun listDriveFiles(treeUri: Uri): List<ExternalDriveFile> = withContext(Dispatchers.IO) {
        val results = mutableListOf<ExternalDriveFile>()
        try {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { c ->
                val idIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_SIZE)
                val modIdx = c.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                while (c.moveToNext()) {
                    val docId = c.getString(idIdx) ?: continue
                    val name = c.getString(nameIdx) ?: docId
                    val mime = c.getString(mimeIdx) ?: "application/octet-stream"
                    val size = if (c.isNull(sizeIdx)) 0L else c.getLong(sizeIdx)
                    val mod = if (c.isNull(modIdx)) 0L else c.getLong(modIdx)
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    results += ExternalDriveFile(
                        uri = docUri,
                        name = name,
                        mimeType = mime,
                        sizeBytes = size,
                        lastModified = mod,
                        isDirectory = mime == DocumentsContract.Document.MIME_TYPE_DIR
                    )
                }
            }
        } catch (_: Exception) {
            return@withContext emptyList()
        }
        results.sortedWith(compareByDescending<ExternalDriveFile> { it.isDirectory }.thenByDescending { it.lastModified })
    }

    suspend fun copyStreamToDrive(
        treeUri: Uri,
        displayName: String,
        mimeType: String,
        source: InputStream
    ): Result<Uri> = runCatching {
        withContext(Dispatchers.IO) {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                mimeType.ifBlank { "application/octet-stream" },
                displayName
            ) ?: throw IllegalStateException("Drive is unavailable or read-only.")

            context.contentResolver.openOutputStream(createdUri)?.use { out ->
                val buf = ByteArray(8192)
                source.use { input ->
                    var r = input.read(buf)
                    while (r >= 0) {
                        if (r > 0) out.write(buf, 0, r)
                        r = input.read(buf)
                    }
                }
            } ?: throw IllegalStateException("Could not write to selected drive.")
            createdUri
        }
    }

    suspend fun syncCloudVaultToDrive(
        treeUri: Uri,
        cloud: CloudStorageManager
    ): Result<Pair<Int, Long>> = runCatching {
        withContext(Dispatchers.IO) {
            val existingNames = listDriveFiles(treeUri).map { it.name }.toMutableSet()
            var copiedCount = 0
            var copiedBytes = 0L

            val diskFiles = cloud.rootDir.walkTopDown().filter { file ->
                if (!file.isFile) return@filter false
                val rel = file.relativeTo(cloud.rootDir).path.replace("\\", "/")
                !rel.startsWith("backups/")
            }.toList()

            diskFiles.forEach { file ->
                val safeName = file.name
                if (safeName in existingNames) return@forEach
                val res = copyStreamToDrive(treeUri, safeName, guessMime(safeName), file.inputStream())
                if (res.isSuccess) {
                    existingNames += safeName
                    copiedCount++
                    copiedBytes += file.length()
                }
            }
            copiedCount to copiedBytes
        }
    }

    suspend fun exportEncryptedVaultToDrive(
        treeUri: Uri,
        password: String,
        encryptedVault: EncryptedVaultManager
    ): Result<Pair<String, VaultExportSummary>> = runCatching {
        withContext(Dispatchers.IO) {
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val fileName = "janiverse_vault_$stamp.jnvault"
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val createdUri = DocumentsContract.createDocument(
                context.contentResolver,
                parentDocUri,
                "application/octet-stream",
                fileName
            ) ?: throw IllegalStateException("Drive is unplugged or read-only.")

            val out = context.contentResolver.openOutputStream(createdUri)
                ?: throw IllegalStateException("Could not open drive file stream.")
            val summary = encryptedVault.exportEncryptedVault(password, out).getOrThrow()
            fileName to summary
        }
    }

    suspend fun importFileToCloudVault(
        file: ExternalDriveFile,
        folder: String,
        dao: JaniverseDao,
        cloud: CloudStorageManager
    ): Result<CloudFileEntity> = runCatching {
        withContext(Dispatchers.IO) {
            val saved = cloud.importFromUri(file.uri, folder)
            val entity = CloudFileEntity(
                name = saved.name,
                relativePath = saved.relativePath,
                folder = saved.folder,
                isFolder = false,
                mimeType = saved.mimeType,
                sizeBytes = saved.sizeBytes,
                sha256 = saved.sha256,
                isPrivate = true
            )
            val id = dao.insertCloudFile(entity)
            entity.copy(id = id)
        }
    }

    private fun guessMime(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "mp4" -> "video/mp4"
        "mp3", "wav" -> "audio/mpeg"
        "json" -> "application/json"
        "pdf" -> "application/pdf"
        "txt", "md", "log" -> "text/plain"
        else -> "application/octet-stream"
    }
}
