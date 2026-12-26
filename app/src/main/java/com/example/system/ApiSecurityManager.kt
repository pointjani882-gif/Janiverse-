package com.example.system

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

object ApiSecurityManager {
    val ALL_SERVICES = listOf(
        "STORAGE", "DATABASE", "AI", "AUTH", "FILES",
        "NOTIFICATIONS", "MESSAGING", "MEDIA", "AUTOMATION",
        "CONFIG", "ANALYTICS", "BACKUP"
    )

    val CREDENTIAL_TYPES = listOf(
        "APP_REGISTRATION",
        "APP_AUTH",
        "SERVER_TO_SERVER",
        "DEVELOPER",
        "READ_ONLY",
        "SERVICE_SCOPED"
    )

    private val random = SecureRandom()
    // Sliding 60-second window per keyId
    private val rateBuckets = ConcurrentHashMap<Long, ArrayDeque<Long>>()

    data class GeneratedSecret(
        val rawKey: String,
        val keyPrefix: String,
        val keySalt: String,
        val keyHash: String
    )

    fun generateAppId(name: String): String {
        val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(16).ifBlank { "app" }
        val suffixBytes = ByteArray(3)
        random.nextBytes(suffixBytes)
        val suffix = suffixBytes.joinToString("") { "%02x".format(it) }
        return "app_${slug}_$suffix"
    }

    fun generateApiKey(credentialType: String): GeneratedSecret {
        val typeTag = when (credentialType) {
            "READ_ONLY" -> "ro"
            "SERVER_TO_SERVER" -> "s2s"
            "DEVELOPER" -> "dev"
            "APP_REGISTRATION" -> "reg"
            "SERVICE_SCOPED" -> "svc"
            else -> "app"
        }
        val rawBytes = ByteArray(24)
        random.nextBytes(rawBytes)
        val rawKey = "jnv_${typeTag}_" + rawBytes.joinToString("") { "%02x".format(it) }
        val saltBytes = ByteArray(16)
        random.nextBytes(saltBytes)
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        val hash = sha256("$salt:$rawKey:janiverse_v3")
        val prefix = rawKey.take(14) + "…"
        return GeneratedSecret(rawKey = rawKey, keyPrefix = prefix, keySalt = salt, keyHash = hash)
    }

    fun verifyKey(rawKey: String, salt: String, expectedHash: String): Boolean {
        val actual = sha256("$salt:$rawKey:janiverse_v3")
        return MessageDigest.isEqual(
            actual.toByteArray(Charsets.UTF_8),
            expectedHash.toByteArray(Charsets.UTF_8)
        )
    }

    fun checkRateLimit(keyId: Long, limitPerMinute: Int): Boolean {
        if (limitPerMinute <= 0) return true
        val now = System.currentTimeMillis()
        val windowStart = now - 60_000L
        val bucket = rateBuckets.getOrPut(keyId) { ArrayDeque() }
        synchronized(bucket) {
            while (bucket.isNotEmpty() && bucket.first() < windowStart) {
                bucket.removeFirst()
            }
            if (bucket.size >= limitPerMinute) return false
            bucket.addLast(now)
            return true
        }
    }

    fun hasScope(grantedCsv: String, requiredScope: String): Boolean {
        val scopes = grantedCsv.split(",").map { it.trim().uppercase() }.toSet()
        return "*" in scopes || "ALL" in scopes || requiredScope.uppercase() in scopes
    }

    private fun sha256(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
