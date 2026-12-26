package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.JaniverseRepository
import com.example.system.ApiSecurityManager
import com.example.system.AppBuilderEngine
import com.example.system.SdkGenerator
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JaniverseV3Test {

    @Test
    fun `api security manager hashes verifies scopes and enforces rate limits`() {
        val secret = ApiSecurityManager.generateApiKey("APP_AUTH")
        assertTrue(secret.rawKey.startsWith("jnv_app_"))
        assertFalse(secret.keyHash.contains(secret.rawKey))
        assertTrue(ApiSecurityManager.verifyKey(secret.rawKey, secret.keySalt, secret.keyHash))
        assertFalse(ApiSecurityManager.verifyKey("wrong_key", secret.keySalt, secret.keyHash))

        assertTrue(ApiSecurityManager.hasScope("STORAGE,DATABASE", "storage"))
        assertFalse(ApiSecurityManager.hasScope("STORAGE,DATABASE", "AI"))
        assertTrue(ApiSecurityManager.hasScope("ALL", "NOTIFICATIONS"))

        val keyId = 9001L
        assertTrue(ApiSecurityManager.checkRateLimit(keyId, 2))
        assertTrue(ApiSecurityManager.checkRateLimit(keyId, 2))
        assertFalse(ApiSecurityManager.checkRateLimit(keyId, 2))
    }

    @Test
    fun `sdk generator covers all supported languages without leaking secrets`() {
        for (lang in SdkGenerator.SUPPORTED_LANGUAGES) {
            val code = SdkGenerator.generateSdk(lang, "http://127.0.0.1:8765", "app_demo", listOf("STORAGE", "DATABASE"))
            assertTrue("$lang SDK must mention /api/v1/apps/test", code.contains("/api/v1/apps/test"))
            assertFalse("$lang SDK must not leak raw app key", code.contains("jnv_app_"))
        }
    }

    @Test
    fun `ai app builder generates files auto-registers isolated app and hides plaintext key`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        val prompt = "Create a messaging application with registration, login, profiles, private messaging, file sharing and notifications."
        val bundle = repo.apps.buildAndRegisterApp(
            appName = "Pulse Chat",
            description = prompt,
            platform = "WEB",
            serverUrl = "http://127.0.0.1:8765"
        ).getOrThrow()

        assertTrue("All build checks must pass", bundle.buildResult.allChecksPassed)
        assertTrue(bundle.buildResult.detectedFeatures.any { it.contains("Messaging") })
        assertTrue(bundle.buildResult.detectedFeatures.any { it.contains("Notification") })
        assertTrue(bundle.buildResult.files.any { it.relativeSubPath == "config/janiverse.config.json" })
        assertTrue(bundle.buildResult.files.any { it.relativeSubPath.startsWith("sdk/") })
        assertNotNull(bundle.app.dbId)

        // Confirm generated files exist on disk in isolated vault folder
        val cfgPath = "${bundle.app.generatedFilesFolder}/config/janiverse.config.json".removePrefix("/")
        val cfgText = repo.cloud.readTextFile(cfgPath)
        val cfgJson = JSONObject(cfgText)
        assertEquals(bundle.app.appId, cfgJson.getString("app_id"))

        // Confirm DB never stores plaintext key
        val storedKeys = repo.dao.getApiKeysForApp(bundle.app.appId)
        assertEquals(1, storedKeys.size)
        assertFalse(storedKeys.first().keyHash.contains(bundle.oneTimeApiKey))
        assertTrue(ApiSecurityManager.verifyKey(bundle.oneTimeApiKey, storedKeys.first().keySalt, storedKeys.first().keyHash))
    }

    @Test
    fun `external connector approval workflow and live gateway round trip enforce auth revocation and rate limit`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        val port = ServerSocket(0).use { it.localPort }
        repo.localServer.start(port)
        var waited = 0
        while (!repo.localServer.state.value.isRunning && waited < 40) {
            delay(50)
            waited++
        }
        assertTrue("Embedded NodeALocalServer must start on ephemeral port $port", repo.localServer.state.value.isRunning)

        val baseUrl = "http://127.0.0.1:$port"
        val http = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build()
        val jsonType = "application/json".toMediaType()

        try {
            // 1. Register external app -> PENDING
            val (extApp, issued) = repo.apps.createExternalConnection(
                appName = "External AI Studio App",
                platform = "GOOGLE_AI_STUDIO",
                developerInfo = "QA Suite",
                selectedServices = listOf("STORAGE", "DATABASE"),
                credentialType = "APP_AUTH",
                rateLimitPerMin = 4
            ).getOrThrow()
            assertEquals("PENDING", extApp.connectionStatus)

            // 2. While PENDING, live test MUST return PENDING (never CONNECTED)
            val pendingOutcome = repo.apps.testLiveGatewayConnection(baseUrl, extApp.appId, issued.oneTimeRawKey)
            assertEquals("PENDING", pendingOutcome.status)

            // 3. Approve request -> CONNECTED
            val reqEntity = repo.dao.getAllConnectionRequests().first { it.appId == extApp.appId }
            repo.apps.reviewRequest(reqEntity, "APPROVED")

            // 4. Live test now returns CONNECTED
            val connectedOutcome = repo.apps.testLiveGatewayConnection(baseUrl, extApp.appId, issued.oneTimeRawKey)
            assertEquals("CONNECTED", connectedOutcome.status)

            // 5. Write & read isolated database record via /api/v1/apps/me/database
            val postRec = Request.Builder()
                .url("$baseUrl/api/v1/apps/me/database")
                .header("Authorization", "Bearer ${issued.oneTimeRawKey}")
                .header("X-Janiverse-App-Id", extApp.appId)
                .post("""{"key":"greeting","payload":"hello_v3"}""".toRequestBody(jsonType))
                .build()
            http.newCall(postRec).execute().use { assertEquals(201, it.code) }

            val getRec = Request.Builder()
                .url("$baseUrl/api/v1/apps/me/database")
                .header("Authorization", "Bearer ${issued.oneTimeRawKey}")
                .header("X-Janiverse-App-Id", extApp.appId)
                .get()
                .build()
            http.newCall(getRec).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(resp.body?.string().orEmpty().contains("hello_v3"))
            }

            // 6. Rate limit enforcement (4 allowed per minute; 5th request hits HTTP 429)
            val fifthReq = Request.Builder()
                .url("$baseUrl/api/v1/apps/me")
                .header("Authorization", "Bearer ${issued.oneTimeRawKey}")
                .header("X-Janiverse-App-Id", extApp.appId)
                .get()
                .build()
            http.newCall(fifthReq).execute().use { assertEquals(429, it.code) }

            // 7. Revoke key -> immediate HTTP 403 enforcement
            val currentKey = repo.dao.getApiKeysForApp(extApp.appId).first()
            repo.apps.revokeApiKey(currentKey)
            val revokedReq = Request.Builder()
                .url("$baseUrl/api/v1/apps/me")
                .header("Authorization", "Bearer ${issued.oneTimeRawKey}")
                .header("X-Janiverse-App-Id", extApp.appId)
                .get()
                .build()
            http.newCall(revokedReq).execute().use { assertEquals(403, it.code) }

            // 8. Usage logs recorded real calls
            assertTrue(repo.dao.countApiUsageLogs() >= 4)
        } finally {
            repo.localServer.stop()
        }
    }

    @Test
    fun `database integrity check passes with all 14 tables and migration 1 to 2 preserves v1 rows`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        val stats = repo.inspectDatabase()
        assertEquals("ok", stats.integrityResult.lowercase())
        assertEquals("WAL", stats.journalMode.uppercase())
        assertEquals(14, stats.tableCounts.size)
        val tableNames = stats.tableCounts.map { it.first }.toSet()
        assertTrue(tableNames.containsAll(listOf("built_apps", "api_keys", "connection_requests", "api_usage_logs")))

        // Exercise MIGRATION_1_2 directly on a raw v1 SQLite database containing a row
        val tempDbFile = context.getDatabasePath("migration_test_v1.db")
        if (tempDbFile.exists()) tempDbFile.delete()
        val raw = android.database.sqlite.SQLiteDatabase.openOrCreateDatabase(tempDbFile, null)
        raw.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `custom_databases` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL,
                `description` TEXT NOT NULL,
                `engineLabel` TEXT NOT NULL,
                `schemaSummary` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        raw.execSQL(
            "INSERT INTO custom_databases (name, description, engineLabel, schemaSummary, createdAt) VALUES ('v1_keep_me', 'old data', 'JANIVERSE-SQLITE', 'kv', 12345)"
        )
        val supportDb = androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(tempDbFile.absolutePath)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {}
                    override fun onUpgrade(db: androidx.sqlite.db.SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        ).writableDatabase
        raw.close()

        com.example.data.db.JaniverseDatabase.MIGRATION_1_2.migrate(supportDb)

        supportDb.query("SELECT name FROM custom_databases WHERE name = 'v1_keep_me'").use { c ->
            assertTrue("Existing v1 data must survive MIGRATION_1_2", c.moveToFirst())
            assertEquals("v1_keep_me", c.getString(0))
        }
        listOf("built_apps", "api_keys", "connection_requests", "api_usage_logs").forEach { tbl ->
            supportDb.query("SELECT COUNT(*) FROM $tbl").use { c ->
                assertTrue("$tbl must exist after MIGRATION_1_2", c.moveToFirst())
            }
        }
        supportDb.query("PRAGMA integrity_check;").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("ok", c.getString(0).lowercase())
        }
        supportDb.close()
        tempDbFile.delete()
    }

    @Test
    fun `encrypted jnvault exports compresses rejects wrong password and recovers deleted data`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        // 1. Set & change recovery password in preferences (hashed only)
        repo.prefs.setVaultRecoveryPassword("OldVaultPass#1")
        assertTrue(repo.prefs.verifyVaultRecoveryPassword("OldVaultPass#1"))
        assertFalse(repo.prefs.verifyVaultRecoveryPassword("WrongPass#99"))
        repo.prefs.setVaultRecoveryPassword("NewVaultPass#2")
        assertFalse(repo.prefs.verifyVaultRecoveryPassword("OldVaultPass#1"))
        assertTrue(repo.prefs.verifyVaultRecoveryPassword("NewVaultPass#2"))

        // 2. Seed a vault file and custom DB record
        val savedFile = repo.saveTextToVault("/secret_docs", "diary.txt", "My private data repeated ".repeat(20)).getOrThrow()
        val dbId = repo.dao.insertCustomDatabase(
            com.example.data.db.CustomDatabaseEntity(name = "recovery_test_db", description = "Test recovery")
        )
        repo.dao.insertCustomRecord(
            com.example.data.db.CustomRecordEntity(databaseId = dbId, recordKey = "user.1", payload = "recovered_ok", tag = "VAULT")
        )

        // 3. Export compressed & AES-256-GCM encrypted .jnvault to temp file
        val archiveFile = java.io.File.createTempFile("jnv_test_", ".jnvault", context.cacheDir)
        val exportSum = repo.encryptedVault.exportEncryptedVault("NewVaultPass#2", archiveFile.outputStream()).getOrThrow()
        assertTrue(exportSum.fileCount >= 1)
        assertTrue("Encrypted archive must exist and be non-empty", archiveFile.length() > 64)
        val rawHeader = archiveFile.readBytes().take(8).toByteArray().toString(Charsets.US_ASCII)
        assertEquals("JNVLT001", rawHeader)
        assertFalse("Archive must not contain plaintext file content", archiveFile.readBytes().toString(Charsets.ISO_8859_1).contains("My private data"))

        // 4. Wrong password MUST fail cleanly
        val badRes = repo.encryptedVault.restoreEncryptedVault("WrongPassword!", archiveFile.inputStream())
        assertTrue(badRes.isFailure)

        // 5. Simulate uninstall/loss by deleting the vault file and DB record
        repo.cloud.deleteRelative(savedFile.relativePath)
        repo.dao.deleteCloudFile(savedFile)
        repo.dao.deleteRecordsForDatabase(dbId)
        assertTrue(repo.dao.getRecordsForDatabase(dbId).isEmpty())

        // 6. Recover with correct password
        val restoreSum = repo.encryptedVault.restoreEncryptedVault("NewVaultPass#2", archiveFile.inputStream()).getOrThrow()
        assertTrue(restoreSum.fileCount >= 1)
        assertEquals("My private data repeated ".repeat(20), repo.cloud.readTextFile(savedFile.relativePath))
        assertEquals("recovered_ok", repo.dao.getRecordsForDatabase(dbId).first().payload)

        archiveFile.delete()
    }

    @Test
    fun `external drive settings persist mount info and clear cleanly`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)

        repo.prefs.setExternalDrive(
            uri = "content://com.android.externalstorage.documents/tree/primary%3AJaniverseBackup",
            label = "SD Card (JaniverseBackup)",
            type = "SD_CARD"
        )
        val saved = repo.prefs.settingsFlow.first()
        assertEquals("SD Card (JaniverseBackup)", saved.externalDriveLabel)
        assertEquals("SD_CARD", saved.externalDriveType)
        assertTrue(saved.externalDriveUri.contains("JaniverseBackup"))

        repo.prefs.clearExternalDrive()
        val cleared = repo.prefs.settingsFlow.first()
        assertEquals("", cleared.externalDriveUri)
        assertEquals("", cleared.externalDriveType)
    }
}
