package com.example.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

data class SavedVaultFile(
    val name: String,
    val relativePath: String,
    val folder: String,
    val mimeType: String,
    val sizeBytes: Long,
    val sha256: String
)

class CloudStorageManager(private val context: Context) {
    val rootDir: File = File(context.filesDir, "janiverse_cloud").apply { mkdirs() }
    val backupsDir: File = File(rootDir, "backups").apply { mkdirs() }
    val exportCacheDir: File = File(context.cacheDir, "exports").apply { mkdirs() }

    fun ensureFolder(folderPath: String): File {
        val clean = sanitizeFolder(folderPath)
        val dir = if (clean == "/") rootDir else File(rootDir, clean.removePrefix("/"))
        if (!dir.canonicalPath.startsWith(rootDir.canonicalPath)) {
            throw SecurityException("Invalid folder path")
        }
        dir.mkdirs()
        return dir
    }

    suspend fun saveTextFile(folder: String, rawName: String, content: String, mimeType: String = "text/plain"): SavedVaultFile =
        withContext(Dispatchers.IO) {
            val cleanFolder = sanitizeFolder(folder)
            val safeName = sanitizeFileName(rawName)
            val dir = ensureFolder(cleanFolder)
            val target = uniqueFile(dir, safeName)
            val bytes = content.toByteArray(Charsets.UTF_8)
            target.writeBytes(bytes)
            val rel = target.relativeTo(rootDir).path
            SavedVaultFile(
                name = target.name,
                relativePath = rel,
                folder = cleanFolder,
                mimeType = mimeType,
                sizeBytes = target.length(),
                sha256 = sha256Hex(bytes)
            )
        }

    suspend fun importFromUri(uri: Uri, folder: String): SavedVaultFile = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val displayName = resolveDisplayName(uri) ?: "vault_item_${System.currentTimeMillis()}"
        val mime = resolver.getType(uri) ?: guessMimeFromName(displayName)
        val cleanFolder = sanitizeFolder(folder)
        val dir = ensureFolder(cleanFolder)
        val target = uniqueFile(dir, sanitizeFileName(displayName))
        val digest = MessageDigest.getInstance("SHA-256")
        resolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output ->
                val buf = ByteArray(8192)
                var read = input.read(buf)
                while (read >= 0) {
                    if (read > 0) {
                        output.write(buf, 0, read)
                        digest.update(buf, 0, read)
                    }
                    read = input.read(buf)
                }
            }
        } ?: throw IllegalStateException("Could not open selected file.")

        SavedVaultFile(
            name = target.name,
            relativePath = target.relativeTo(rootDir).path,
            folder = cleanFolder,
            mimeType = mime,
            sizeBytes = target.length(),
            sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        )
    }

    suspend fun saveBackupJson(fileName: String, json: String): SavedVaultFile {
        return saveTextFile("/backups", fileName, json, "application/json")
    }

    suspend fun readTextFile(relativePath: String, maxBytes: Int = 256_000): String = withContext(Dispatchers.IO) {
        val file = resolveSafeFile(relativePath)
        if (!file.exists()) throw IllegalArgumentException("File missing on disk")
        val bytes = file.readBytes()
        if (bytes.size <= maxBytes) {
            bytes.toString(Charsets.UTF_8)
        } else {
            bytes.copyOf(maxBytes).toString(Charsets.UTF_8) + "\n\n[Truncated preview at ${formatBytes(maxBytes.toLong())}]"
        }
    }

    suspend fun overwriteTextFile(relativePath: String, newContent: String): SavedVaultFile =
        withContext(Dispatchers.IO) {
            val file = resolveSafeFile(relativePath)
            if (!file.exists() || file.isDirectory) throw IllegalArgumentException("File does not exist")
            val bytes = newContent.toByteArray(Charsets.UTF_8)
            file.writeBytes(bytes)
            val rel = file.relativeTo(rootDir).path
            val parent = file.parentFile?.relativeTo(rootDir)?.path?.let {
                if (it.isEmpty() || it == ".") "/" else "/$it"
            } ?: "/"
            SavedVaultFile(
                name = file.name,
                relativePath = rel,
                folder = parent,
                mimeType = guessMimeFromName(file.name),
                sizeBytes = file.length(),
                sha256 = sha256Hex(bytes)
            )
        }

    suspend fun renameRelative(relativePath: String, rawNewName: String): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val src = resolveSafeFile(relativePath)
            if (!src.exists()) throw IllegalArgumentException("Item does not exist")
            val safeName = sanitizeFileName(rawNewName)
            val dest = File(src.parentFile, safeName)
            if (!dest.canonicalPath.startsWith(rootDir.canonicalPath)) {
                throw SecurityException("Invalid destination path")
            }
            if (dest.exists()) throw IllegalStateException("A file or folder named '$safeName' already exists")
            if (!src.renameTo(dest)) throw IllegalStateException("Failed to rename item")
            dest.name to dest.relativeTo(rootDir).path
        }

    fun resolveSafeFile(relativePath: String): File {
        val file = File(rootDir, relativePath)
        if (!file.canonicalPath.startsWith(rootDir.canonicalPath)) {
            throw SecurityException("Path traversal blocked")
        }
        return file
    }

    suspend fun deleteRelative(relativePath: String): Boolean = withContext(Dispatchers.IO) {
        val file = resolveSafeFile(relativePath)
        if (file.isDirectory) file.deleteRecursively() else file.delete()
    }

    suspend fun verifySha256(relativePath: String, expectedHex: String): Boolean = withContext(Dispatchers.IO) {
        val file = resolveSafeFile(relativePath)
        if (!file.exists()) return@withContext false
        val actual = sha256File(file)
        actual.equals(expectedHex, ignoreCase = true)
    }

    suspend fun totalVaultBytes(): Long = withContext(Dispatchers.IO) {
        rootDir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    suspend fun clearExportCache(): Long = withContext(Dispatchers.IO) {
        var cleared = 0L
        exportCacheDir.walkTopDown().filter { it.isFile }.forEach {
            cleared += it.length()
            it.delete()
        }
        cleared
    }

    fun buildShareIntent(relativePath: String, mimeType: String): Intent {
        val file = resolveSafeFile(relativePath)
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        if (!candidate.exists()) return candidate
        val base = name.substringBeforeLast(".", name)
        val ext = if (name.contains(".")) "." + name.substringAfterLast(".") else ""
        var i = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$i$ext")
            i++
        }
        return candidate
    }

    private fun sanitizeFolder(folder: String): String {
        val trimmed = folder.trim().replace("\\", "/")
            .split("/")
            .filter { it.isNotBlank() && it != "." && it != ".." }
            .joinToString("/")
        return if (trimmed.isEmpty()) "/" else "/$trimmed"
    }

    private fun sanitizeFileName(name: String): String {
        val clean = name.replace(Regex("[^a-zA-Z0-9._ -]"), "_").trim()
        return clean.ifBlank { "file_${System.currentTimeMillis()}.txt" }
    }

    private fun guessMimeFromName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "mp4", "mkv", "mov" -> "video/mp4"
            "mp3", "wav", "m4a", "ogg" -> "audio/mpeg"
            "json" -> "application/json"
            "txt", "md", "log", "py", "kt", "yml", "yaml", "sh" -> "text/plain"
            "pdf" -> "application/pdf"
            else -> "application/octet-stream"
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun sha256File(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8192)
            var r = input.read(buf)
            while (r >= 0) {
                if (r > 0) digest.update(buf, 0, r)
                r = input.read(buf)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
