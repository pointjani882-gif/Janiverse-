package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.JaniverseRepository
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
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.net.ServerSocket
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JaniverseServerTest {

    private suspend fun startServerOnFreePort(repo: JaniverseRepository): String {
        val port = ServerSocket(0).use { it.localPort }
        repo.localServer.start(port)
        var waited = 0
        while (!repo.localServer.state.value.isRunning && waited < 40) {
            delay(50)
            waited++
        }
        assertTrue("NodeALocalServer failed to start on port $port", repo.localServer.state.value.isRunning)
        return "http://127.0.0.1:$port"
    }

    @Test
    fun `cors preflight readiness metrics static hosting and path traversal guard work`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)
        repo.prefs.updateServerConfig(
            port = 8765,
            autoStart = false,
            publicUrl = "https://my-node.example",
            corsOrigins = "https://app.example.com",
            maxUploadMb = 10
        )

        val baseUrl = startServerOnFreePort(repo)
        val http = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build()

        try {
            // 1. CORS Preflight OPTIONS -> 204 + matching origin header
            val preflight = Request.Builder()
                .url("$baseUrl/api/v1/apps/me")
                .header("Origin", "https://app.example.com")
                .method("OPTIONS", null)
                .build()
            http.newCall(preflight).execute().use { resp ->
                assertEquals(204, resp.code)
                assertEquals("https://app.example.com", resp.header("Access-Control-Allow-Origin"))
                assertEquals("v3.1", resp.header("X-Janiverse-Gateway"))
                assertEquals("nosniff", resp.header("X-Content-Type-Options"))
            }

            // 2. Readiness probe -> 200 ready=true
            http.newCall(Request.Builder().url("$baseUrl/api/ready").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val json = JSONObject(resp.body?.string().orEmpty())
                assertTrue(json.getBoolean("ready"))
                assertTrue(json.getBoolean("database_ok"))
                assertTrue(json.getBoolean("vault_writable"))
            }

            // 3. Static web hosting -> 200 text/html + path traversal blocked
            val siteDir = File(repo.cloud.rootDir, "sites/demo").apply { mkdirs() }
            File(siteDir, "index.html").writeText("<h1>Janiverse Site OK</h1>")
            http.newCall(Request.Builder().url("$baseUrl/sites/demo/").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(resp.header("Content-Type").orEmpty().contains("text/html"))
                assertTrue(resp.body?.string().orEmpty().contains("Janiverse Site OK"))
            }
            http.newCall(Request.Builder().url("$baseUrl/sites/demo/../../secret.txt").get().build()).execute().use { resp ->
                assertTrue("Traversal must be blocked with 401/403/404, got ${resp.code}", resp.code in listOf(401, 403, 404))
            }
            // Send raw unnormalized request over TCP Socket to directly verify server-side guard returns 403
            val portNum = baseUrl.substringAfterLast(":").toInt()
            val rawStatus = java.net.Socket("127.0.0.1", portNum).use { s ->
                s.soTimeout = 3000
                s.getOutputStream().write("GET /sites/demo/%2e%2e/%2e%2e/secret.txt HTTP/1.1\r\nHost: 127.0.0.1\r\nConnection: close\r\n\r\n".toByteArray())
                s.getOutputStream().flush()
                s.getInputStream().bufferedReader().readLine().orEmpty()
            }
            assertTrue("Raw encoded traversal must return 403 Forbidden, got: $rawStatus", rawStatus.contains("403"))

            // 4. Metrics & live access log updated
            http.newCall(Request.Builder().url("$baseUrl/api/metrics").get().build()).execute().use { resp ->
                assertEquals(200, resp.code)
                val m = JSONObject(resp.body?.string().orEmpty())
                assertEquals("3.1", m.getString("version"))
                assertTrue(m.getInt("requests_total") >= 4)
            }

            val st = repo.localServer.state.value
            assertTrue("Access log should contain recent entries", st.recentRequests.isNotEmpty())
            assertTrue(st.bytesOut > 0L)
        } finally {
            repo.localServer.stop()
        }
    }

    @Test
    fun `core ai answers distinct real queries including roman urdu math unit conversion vps and vault search`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)
        val settings = repo.prefs.settingsFlow.first()

        // Seed a DB record and text file
        val dbId = repo.dao.insertCustomDatabase(
            com.example.data.db.CustomDatabaseEntity(name = "ai_search_db", description = "Search test")
        )
        repo.dao.insertCustomRecord(
            com.example.data.db.CustomRecordEntity(databaseId = dbId, recordKey = "wifi_office", payload = "floor_2_fiber", tag = "NET")
        )

        val greeting = repo.ai.respond("salam bhai kaise ho", settings, false, false).text
        val math = repo.ai.respond("25 * 48 kitna hota hai", settings, false, false).text
        val unit = repo.ai.respond("2 gb to mb", settings, false, false).text
        val vps = repo.ai.respond("cloud vps kya hota hai", settings, false, false).text
        val recordHit = repo.ai.respond("wifi_office", settings, false, false).text
        val keysInfo = repo.ai.respond("mere api keys batao", settings, false, false).text

        assertTrue("Greeting should reply warmly in Roman Urdu", greeting.contains("Wa Alaikum", ignoreCase = true) || greeting.contains("theek", ignoreCase = true))
        assertTrue("Math should calculate 1200, got: $math", math.contains("1200"))
        assertTrue("Unit conversion should calculate 2048 MB, got: $unit", unit.contains("2048"))
        assertTrue("VPS answer should explain data center / 24/7, got: $vps", vps.contains("24/7"))
        assertTrue("RAG search should find DB record, got: $recordHit", recordHit.contains("floor_2_fiber"))
        assertTrue("API key query should mention SHA-256 or active keys, got: $keysInfo", keysInfo.contains("API KEYS", ignoreCase = true))
        // Ensure replies are actually distinct (not repeating a single canned message)
        assertEquals(6, setOf(greeting, math, unit, vps, recordHit, keysInfo).size)
    }

    @Test
    fun `standalone api key paste connect request accept fulfills services and reject blocks`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = JaniverseRepository(context)
        val baseUrl = startServerOnFreePort(repo)
        val http = OkHttpClient.Builder().connectTimeout(3, TimeUnit.SECONDS).readTimeout(5, TimeUnit.SECONDS).build()
        val jsonType = "application/json".toMediaType()

        try {
            // --- Flow A: Create standalone key -> app connects -> admin ACCEPTS -> server fulfills DB/DELETE/AI ---
            val issuedA = repo.apps.issueApiKey(
                name = "Shop App Key",
                appId = "app_my_shop",
                credentialType = "APP_AUTH",
                permissions = listOf("STORAGE", "DATABASE"),
                rateLimitPerMin = 60,
                expiresInDays = 30
            )
            // External app pastes key and hits /api/v1/apps/connect requesting DATABASE + AI + STORAGE
            val connectReqA = Request.Builder()
                .url("$baseUrl/api/v1/apps/connect")
                .header("Authorization", "Bearer ${issuedA.oneTimeRawKey}")
                .post(
                    """{"name":"My Shop App","platform":"ANDROID_STUDIO","requested_services":["STORAGE","DATABASE","AI"]}"""
                        .toRequestBody(jsonType)
                )
                .build()
            http.newCall(connectReqA).execute().use { resp ->
                assertEquals(202, resp.code)
                assertTrue(resp.body?.string().orEmpty().contains("PENDING"))
            }

            // While pending, data endpoints must stay blocked
            val blockedPending = Request.Builder()
                .url("$baseUrl/api/v1/apps/me/database")
                .header("Authorization", "Bearer ${issuedA.oneTimeRawKey}")
                .get()
                .build()
            http.newCall(blockedPending).execute().use { assertEquals(403, it.code) }

            // Admin sees PENDING request and ACCEPTS it
            val reqA = repo.dao.getAllConnectionRequests().first { it.appId == "app_my_shop" }
            assertEquals("PENDING", reqA.status)
            repo.apps.reviewRequest(reqA, "APPROVED")

            // Now server fulfills DATABASE (POST -> GET -> DELETE) & AI
            val postRec = Request.Builder()
                .url("$baseUrl/api/v1/apps/me/database")
                .header("Authorization", "Bearer ${issuedA.oneTimeRawKey}")
                .post("""{"key":"order_1","payload":"paid"}""".toRequestBody(jsonType))
                .build()
            val createdId = http.newCall(postRec).execute().use { resp ->
                assertEquals(201, resp.code)
                JSONObject(resp.body?.string().orEmpty()).getLong("id")
            }

            val delRec = Request.Builder()
                .url("$baseUrl/api/v1/apps/me/database?id=$createdId")
                .header("Authorization", "Bearer ${issuedA.oneTimeRawKey}")
                .delete()
                .build()
            http.newCall(delRec).execute().use { resp ->
                assertEquals(200, resp.code)
                assertTrue(JSONObject(resp.body?.string().orEmpty()).getBoolean("deleted"))
            }

            // AI scope was requested & auto-synced on Accept!
            val aiReq = Request.Builder()
                .url("$baseUrl/api/v1/apps/me/ai")
                .header("Authorization", "Bearer ${issuedA.oneTimeRawKey}")
                .post("""{"prompt":"server status"}""".toRequestBody(jsonType))
                .build()
            http.newCall(aiReq).execute().use { resp ->
                assertEquals(200, resp.code)
                assertFalse(JSONObject(resp.body?.string().orEmpty()).getString("reply").isBlank())
            }

            // --- Flow B: Standalone key -> app hits /test -> auto PENDING request -> admin REJECTS -> blocked 403 ---
            val issuedB = repo.apps.issueApiKey(
                name = "Untrusted App Key",
                appId = "app_untrusted",
                credentialType = "APP_AUTH",
                permissions = listOf("STORAGE"),
                rateLimitPerMin = 60,
                expiresInDays = 30
            )
            val testReqB = Request.Builder()
                .url("$baseUrl/api/v1/apps/test")
                .header("Authorization", "Bearer ${issuedB.oneTimeRawKey}")
                .post("{}".toRequestBody(jsonType))
                .build()
            http.newCall(testReqB).execute().use { assertEquals(403, it.code) }

            val reqB = repo.dao.getAllConnectionRequests().first { it.appId == "app_untrusted" }
            assertEquals("PENDING", reqB.status)
            repo.apps.reviewRequest(reqB, "REJECTED")

            val reconnectB = Request.Builder()
                .url("$baseUrl/api/v1/apps/connect")
                .header("Authorization", "Bearer ${issuedB.oneTimeRawKey}")
                .post("""{"name":"Untrusted App"}""".toRequestBody(jsonType))
                .build()
            http.newCall(reconnectB).execute().use { resp ->
                assertEquals(403, resp.code)
                assertTrue(resp.body?.string().orEmpty().contains("app_rejected"))
            }
        } finally {
            repo.localServer.stop()
        }
    }
}
