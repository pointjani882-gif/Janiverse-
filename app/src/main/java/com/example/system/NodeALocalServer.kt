package com.example.system

import com.example.data.db.ApiKeyEntity
import com.example.data.db.ApiUsageLogEntity
import com.example.data.db.AuditLogEntity
import com.example.data.db.BuiltAppEntity
import com.example.data.db.CloudFileEntity
import com.example.data.db.CommMessageEntity
import com.example.data.db.ConnectionRequestEntity
import com.example.data.db.CustomDatabaseEntity
import com.example.data.db.CustomRecordEntity
import com.example.data.db.JaniverseDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class ServerAccessLog(
    val method: String,
    val path: String,
    val statusCode: Int,
    val latencyMs: Long,
    val bytesOut: Long,
    val remoteIp: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class ServerRuntimeConfig(
    val corsAllowedOrigins: String = "*",
    val maxUploadBytes: Int = 10 * 1024 * 1024
)

data class LocalServerState(
    val isRunning: Boolean = false,
    val port: Int = 8765,
    val serverVersion: String = "3.1",
    val startedAtMs: Long? = null,
    val requestCount: Int = 0,
    val total2xx: Int = 0,
    val total4xx: Int = 0,
    val total5xx: Int = 0,
    val bytesIn: Long = 0L,
    val bytesOut: Long = 0L,
    val activeConnections: Int = 0,
    val avgLatencyMs: Long = 0L,
    val rateLimitHits: Int = 0,
    val recentRequests: List<ServerAccessLog> = emptyList(),
    val lastRequestInfo: String = "No requests yet",
    val error: String? = null
)

private sealed interface GatewayAuth {
    data object MasterAdmin : GatewayAuth
    data class ScopedApp(val key: ApiKeyEntity, val app: BuiltAppEntity?) : GatewayAuth
    data class Denied(val code: Int, val error: String, val message: String) : GatewayAuth
}

private data class HttpResponse(
    val statusCode: Int,
    val contentType: String,
    val bodyBytes: ByteArray,
    val appId: String = "",
    val keyPrefix: String = ""
)

/**
 * Central JANIVERSE OS v3.1 Universal API Gateway & Node A Production REST Server.
 * Features:
 * - CORS preflight (OPTIONS -> 204) & configurable origins
 * - Security headers (X-Content-Type-Options, X-Frame-Options, X-Janiverse-Gateway)
 * - REST verbs (GET, POST, PUT, DELETE, OPTIONS, HEAD)
 * - Live /api/ready (readiness probe) & /api/metrics (telemetry & traffic counters)
 * - Static web hosting at /sites/<site>/<path> with MIME types & path-traversal protection
 * - Scoped hashed API keys, instant approval/rejection handshake, rate limiting (429),
 *   strict per-app DB & Cloud Vault isolation, and local AI proxy (/api/v1/apps/me/ai)
 */
class NodeALocalServer(
    private val dao: JaniverseDao,
    private val telemetryProvider: DeviceTelemetryProvider,
    private val cloudStorage: CloudStorageManager,
    private val tokenProvider: suspend () -> Pair<Boolean, String>,
    private val configProvider: suspend () -> ServerRuntimeConfig = { ServerRuntimeConfig() },
    private val readinessCheck: (suspend () -> Boolean)? = null,
    private val aiHandler: (suspend (prompt: String, allowPrivate: Boolean) -> String)? = null
) {
    private val _state = MutableStateFlow(LocalServerState())
    val state: StateFlow<LocalServerState> = _state.asStateFlow()

    private var serverSocket: ServerSocket? = null
    private var serverJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.IO)
    private val activeConnections = AtomicInteger(0)
    private val totalLatencyMs = AtomicLong(0L)
    private val completedRequests = AtomicLong(0L)

    companion object {
        private const val MAX_ACCESS_LOG_SIZE = 100
        private const val ABSOLUTE_MAX_BODY_BYTES = 50 * 1024 * 1024 // 50 MB hard ceiling
        private val RECORDS_ROUTE = Regex("^/api/databases/(\\d+)/records$")
    }

    fun start(port: Int) {
        if (_state.value.isRunning) stop()
        totalLatencyMs.set(0L)
        completedRequests.set(0L)
        activeConnections.set(0)
        serverJob = scope.launch {
            try {
                val socket = ServerSocket()
                socket.reuseAddress = true
                socket.bind(InetSocketAddress("0.0.0.0", port))
                serverSocket = socket
                _state.value = LocalServerState(
                    isRunning = true,
                    port = port,
                    startedAtMs = System.currentTimeMillis(),
                    lastRequestInfo = "Listening on 0.0.0.0:$port"
                )
                dao.insertAuditLog(
                    AuditLogEntity(
                        category = "SERVER",
                        severity = "INFO",
                        action = "NODE_A_SERVER_START",
                        actor = "NODE_A",
                        details = "Universal Gateway v3.1 bound to 0.0.0.0:$port"
                    )
                )
                while (isActive && !socket.isClosed) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch { handleClient(client) }
                }
            } catch (e: Exception) {
                _state.value = _state.value.copy(
                    isRunning = false,
                    error = e.localizedMessage ?: "Failed to bind port $port"
                )
                dao.insertAuditLog(
                    AuditLogEntity(
                        category = "SERVER",
                        severity = "ALERT",
                        action = "NODE_A_SERVER_ERROR",
                        actor = "NODE_A",
                        details = e.localizedMessage ?: "Socket bind failed on port $port"
                    )
                )
            }
        }
    }

    suspend fun restart(port: Int) {
        stop()
        delay(180L)
        start(port)
    }

    fun stop() {
        val wasRunning = _state.value.isRunning
        val prevPort = _state.value.port
        try { serverSocket?.close() } catch (_: Exception) {}
        serverSocket = null
        serverJob?.cancel()
        serverJob = null
        activeConnections.set(0)
        _state.value = _state.value.copy(
            isRunning = false,
            port = prevPort,
            activeConnections = 0,
            lastRequestInfo = "Stopped"
        )
        if (wasRunning) {
            scope.launch {
                dao.insertAuditLog(
                    AuditLogEntity(
                        category = "SERVER",
                        severity = "INFO",
                        action = "NODE_A_SERVER_STOP",
                        actor = "NODE_A",
                        details = "Stopped Universal Gateway on port $prevPort"
                    )
                )
            }
        }
    }

    private suspend fun handleClient(client: Socket) {
        val connCount = activeConnections.incrementAndGet()
        _state.update { it.copy(activeConnections = connCount) }
        val startedNs = System.nanoTime()
        var method = "GET"
        var rawPath = "/"
        var remoteIp = "local"
        var reqBytes = 0L
        var respBytes = 0L
        var finalCode = 500
        var loggedAppId = ""
        var loggedPrefix = ""
        try {
            client.use { sock ->
                sock.soTimeout = 10_000
                val config = runCatching { configProvider() }.getOrDefault(ServerRuntimeConfig())
                val maxBody = config.maxUploadBytes.coerceIn(1_048_576, ABSOLUTE_MAX_BODY_BYTES)

                val input = BufferedInputStream(sock.getInputStream())
                val requestLine = readAsciiLine(input) ?: return
                val parts = requestLine.split(" ")
                method = parts.getOrNull(0)?.uppercase() ?: "GET"
                val target = parts.getOrNull(1) ?: "/"
                rawPath = target.substringBefore("?")
                val rawQuery = target.substringAfter("?", "")
                val queryParams = parseQuery(rawQuery)

                val headers = mutableMapOf<String, String>()
                while (true) {
                    val line = readAsciiLine(input) ?: break
                    if (line.isEmpty()) break
                    val idx = line.indexOf(':')
                    if (idx > 0) {
                        headers[line.substring(0, idx).trim().lowercase()] = line.substring(idx + 1).trim()
                    }
                }

                remoteIp = sock.inetAddress?.hostAddress ?: "local"
                val originHeader = headers["origin"]
                val corsOrigin = resolveCorsOrigin(config.corsAllowedOrigins, originHeader)

                // Handle CORS preflight immediately
                if (method == "OPTIONS") {
                    finalCode = 204
                    writeHttp(sock, 204, "text/plain", ByteArray(0), corsOrigin, headOnly = false)
                    recordAccess(method, rawPath, 204, startedNs, 0L, 0L, remoteIp)
                    return
                }

                val contentLength = (headers["content-length"]?.toIntOrNull() ?: 0).coerceAtLeast(0)
                if (contentLength > maxBody) {
                    val payload = JSONObject()
                        .put("error", "payload_too_large")
                        .put("max_bytes", maxBody)
                        .toString(2)
                        .toByteArray(Charsets.UTF_8)
                    finalCode = 413
                    respBytes = payload.size.toLong()
                    writeHttp(sock, 413, "application/json; charset=utf-8", payload, corsOrigin, method == "HEAD")
                    recordAccess(method, rawPath, 413, startedNs, contentLength.toLong(), respBytes, remoteIp)
                    return
                }

                val requestBody = if (contentLength > 0 && (method == "POST" || method == "PUT")) {
                    val raw = readExactBytes(input, contentLength)
                    reqBytes = raw.size.toLong()
                    raw.toString(Charsets.UTF_8)
                } else ""

                val bearer = headers["authorization"].orEmpty().removePrefix("Bearer ").trim()
                val headerAppId = headers["x-janiverse-app-id"].orEmpty().trim()
                val effectiveMethod = if (method == "HEAD") "GET" else method

                val response = when {
                    // Public health, readiness, metrics & docs
                    effectiveMethod == "GET" && (rawPath == "/" || rawPath == "/api/health") ->
                        jsonResponse(
                            200,
                            JSONObject()
                                .put("status", "ok")
                                .put("service", "JANIVERSE OS v3.1 UNIVERSAL GATEWAY")
                                .put("version", "3.1")
                                .put("own_database", true)
                                .put("own_cloud", true)
                                .put("timestamp", System.currentTimeMillis())
                                .toString(2)
                        )

                    effectiveMethod == "GET" && rawPath == "/api/ready" -> handleReadiness()

                    effectiveMethod == "GET" && rawPath == "/api/metrics" -> handleMetrics()

                    effectiveMethod == "GET" && rawPath == "/api/v1/docs" ->
                        jsonResponse(200, buildApiDocsJson())

                    // Static web hosting: /sites/<site>/<path>
                    effectiveMethod == "GET" && rawPath.startsWith("/sites/") ->
                        handleStaticSite(rawPath)

                    // --- V3.1 CENTRAL UNIVERSAL API GATEWAY ---
                    rawPath.startsWith("/api/v1/") ->
                        handleGatewayV1(effectiveMethod, rawPath, queryParams, bearer, headerAppId, requestBody, remoteIp)

                    // --- NODE A ADMIN ENDPOINTS ---
                    else ->
                        handleAdminApi(effectiveMethod, rawPath, headers["authorization"].orEmpty(), requestBody, remoteIp)
                }

                finalCode = response.statusCode
                loggedAppId = response.appId
                loggedPrefix = response.keyPrefix
                respBytes = response.bodyBytes.size.toLong()

                writeHttp(
                    sock = sock,
                    statusCode = response.statusCode,
                    contentType = response.contentType,
                    bodyBytes = response.bodyBytes,
                    corsOrigin = corsOrigin,
                    headOnly = (method == "HEAD")
                )

                val latencyMs = (System.nanoTime() - startedNs) / 1_000_000L
                if (loggedAppId.isNotBlank() || rawPath.startsWith("/api/v1/")) {
                    dao.insertApiUsageLog(
                        ApiUsageLogEntity(
                            appId = loggedAppId.ifBlank { "gateway" },
                            keyPrefix = loggedPrefix,
                            method = method,
                            endpoint = rawPath,
                            statusCode = finalCode,
                            latencyMs = latencyMs,
                            remoteIp = remoteIp
                        )
                    )
                }
                recordAccess(method, rawPath, finalCode, startedNs, reqBytes, respBytes, remoteIp)
            }
        } catch (_: Exception) {
            // Ignore abrupt client disconnects
        } finally {
            val remaining = activeConnections.decrementAndGet().coerceAtLeast(0)
            _state.update { it.copy(activeConnections = remaining) }
        }
    }

    private fun recordAccess(
        method: String,
        path: String,
        code: Int,
        startedNs: Long,
        bytesIn: Long,
        bytesOut: Long,
        remoteIp: String
    ) {
        val latencyMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(0L)
        val totalLat = totalLatencyMs.addAndGet(latencyMs)
        val done = completedRequests.incrementAndGet()
        val avg = if (done > 0) totalLat / done else 0L
        val logEntry = ServerAccessLog(
            method = method,
            path = path,
            statusCode = code,
            latencyMs = latencyMs,
            bytesOut = bytesOut,
            remoteIp = remoteIp
        )
        _state.update { s ->
            s.copy(
                requestCount = s.requestCount + 1,
                total2xx = if (code in 200..299) s.total2xx + 1 else s.total2xx,
                total4xx = if (code in 400..499) s.total4xx + 1 else s.total4xx,
                total5xx = if (code >= 500) s.total5xx + 1 else s.total5xx,
                rateLimitHits = if (code == 429) s.rateLimitHits + 1 else s.rateLimitHits,
                bytesIn = s.bytesIn + bytesIn,
                bytesOut = s.bytesOut + bytesOut,
                avgLatencyMs = avg,
                recentRequests = (listOf(logEntry) + s.recentRequests).take(MAX_ACCESS_LOG_SIZE),
                lastRequestInfo = "$method $path → $code (${latencyMs}ms • $remoteIp)"
            )
        }
    }

    private fun resolveCorsOrigin(allowedCsv: String, requestOrigin: String?): String {
        val trimmed = allowedCsv.trim()
        if (trimmed.isBlank() || trimmed == "*") return "*"
        if (requestOrigin.isNullOrBlank()) return trimmed.substringBefore(",").trim()
        val list = trimmed.split(",").map { it.trim().trimEnd('/') }
        return if (list.any { it.equals(requestOrigin.trimEnd('/'), ignoreCase = true) }) {
            requestOrigin
        } else {
            list.firstOrNull().orEmpty()
        }
    }

    private suspend fun handleReadiness(): HttpResponse {
        val vaultOk = runCatching {
            cloudStorage.rootDir.exists() && cloudStorage.rootDir.canWrite()
        }.getOrDefault(false)
        val dbOk = runCatching {
            readinessCheck?.invoke() ?: run {
                dao.countNodes()
                true
            }
        }.getOrDefault(false)
        val ready = vaultOk && dbOk
        return jsonResponse(
            if (ready) 200 else 503,
            JSONObject()
                .put("ready", ready)
                .put("database_ok", dbOk)
                .put("vault_writable", vaultOk)
                .put("version", "3.1")
                .put("timestamp", System.currentTimeMillis())
                .toString(2)
        )
    }

    private suspend fun handleMetrics(): HttpResponse {
        val s = _state.value
        val t = telemetryProvider.snapshot()
        val uptimeSec = s.startedAtMs?.let { ((System.currentTimeMillis() - it) / 1000L).coerceAtLeast(0L) } ?: 0L
        val obj = JSONObject()
            .put("version", s.serverVersion)
            .put("uptime_seconds", uptimeSec)
            .put("requests_total", s.requestCount)
            .put("responses_2xx", s.total2xx)
            .put("responses_4xx", s.total4xx)
            .put("responses_5xx", s.total5xx)
            .put("rate_limit_hits", s.rateLimitHits)
            .put("active_connections", s.activeConnections)
            .put("avg_latency_ms", s.avgLatencyMs)
            .put("bytes_in", s.bytesIn)
            .put("bytes_out", s.bytesOut)
            .put("ram_used_bytes", t.ramUsedBytes)
            .put("ram_total_bytes", t.ramTotalBytes)
            .put("storage_free_bytes", t.storageFreeBytes)
            .put("storage_total_bytes", t.storageTotalBytes)
            .put("battery_percent", t.batteryPercent)
            .put("built_apps", dao.countBuiltApps())
            .put("api_keys", dao.countApiKeys())
            .put("pending_requests", dao.getAllConnectionRequests().count { it.status.equals("PENDING", true) })
            .put("cloud_files", dao.countCloudFiles())
            .put("custom_records", dao.countCustomRecords())
        return jsonResponse(200, obj.toString(2))
    }

    private fun handleStaticSite(rawPath: String): HttpResponse {
        val sitesRoot = File(cloudStorage.rootDir, "sites").apply { mkdirs() }
        val relativeRaw = rawPath.removePrefix("/sites/").trimStart('/')
        val decoded = runCatching { URLDecoder.decode(relativeRaw, "UTF-8") }.getOrDefault(relativeRaw)
        if (decoded.contains("..") || decoded.contains('\\')) {
            return jsonResponse(403, JSONObject().put("error", "forbidden_path").toString(2))
        }
        val candidate = File(sitesRoot, decoded.ifBlank { "index.html" })
        val canonicalRoot = sitesRoot.canonicalPath
        val resolved = if (candidate.isDirectory) File(candidate, "index.html") else candidate
        val canonicalTarget = runCatching { resolved.canonicalPath }.getOrNull()
            ?: return jsonResponse(400, JSONObject().put("error", "invalid_path").toString(2))
        if (canonicalTarget != canonicalRoot && !canonicalTarget.startsWith(canonicalRoot + File.separator)) {
            return jsonResponse(403, JSONObject().put("error", "path_traversal_blocked").toString(2))
        }
        if (!resolved.exists() || !resolved.isFile) {
            return jsonResponse(
                404,
                JSONObject()
                    .put("error", "site_file_not_found")
                    .put("hint", "Place static files in filesDir/janiverse_cloud/sites/<site>/index.html")
                    .toString(2)
            )
        }
        val maxStaticBytes = 25 * 1024 * 1024L
        if (resolved.length() > maxStaticBytes) {
            return jsonResponse(413, JSONObject().put("error", "file_too_large").toString(2))
        }
        val bytes = resolved.readBytes()
        return HttpResponse(200, guessStaticMime(resolved.name), bytes)
    }

    private fun guessStaticMime(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase()) {
            "html", "htm" -> "text/html; charset=utf-8"
            "css" -> "text/css; charset=utf-8"
            "js", "mjs" -> "application/javascript; charset=utf-8"
            "json" -> "application/json; charset=utf-8"
            "txt", "md", "log" -> "text/plain; charset=utf-8"
            "svg" -> "image/svg+xml"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "ico" -> "image/x-icon"
            "wasm" -> "application/wasm"
            "woff2" -> "font/woff2"
            else -> "application/octet-stream"
        }
    }

    private suspend fun authenticateGateway(bearer: String, headerAppId: String): GatewayAuth {
        if (bearer.isBlank()) return GatewayAuth.Denied(401, "missing_token", "Authorization: Bearer <api_key> required")
        val (_, masterToken) = tokenProvider()
        if (masterToken.isNotBlank() && bearer == masterToken) return GatewayAuth.MasterAdmin

        val allKeys = dao.getAllApiKeys()
        val matched = allKeys.firstOrNull { key ->
            ApiSecurityManager.verifyKey(bearer, key.keySalt, key.keyHash)
        } ?: return GatewayAuth.Denied(401, "invalid_api_key", "API key not recognized")

        if (matched.isRevoked) return GatewayAuth.Denied(403, "key_revoked", "API key has been revoked by administrator")
        if (matched.expiresAt != null && System.currentTimeMillis() > matched.expiresAt) {
            return GatewayAuth.Denied(403, "key_expired", "API key has expired")
        }
        if (headerAppId.isNotBlank() && headerAppId != matched.appId) {
            return GatewayAuth.Denied(403, "app_id_mismatch", "X-Janiverse-App-Id does not match credential")
        }
        if (!ApiSecurityManager.checkRateLimit(matched.id, matched.rateLimitPerMin)) {
            return GatewayAuth.Denied(429, "rate_limited", "Rate limit of ${matched.rateLimitPerMin}/min exceeded")
        }

        dao.updateApiKey(matched.copy(usageCount = matched.usageCount + 1, lastUsedAt = System.currentTimeMillis()))
        val app = dao.getBuiltAppById(matched.appId)
        if (app != null) {
            dao.upsertBuiltApp(app.copy(apiRequestCount = app.apiRequestCount + 1))
        }
        return GatewayAuth.ScopedApp(matched, app)
    }

    private suspend fun createPendingConnectionRequest(
        appId: String,
        appName: String,
        platform: String,
        devInfo: String,
        servicesCsv: String,
        remoteIp: String
    ): BuiltAppEntity {
        val existing = dao.getBuiltAppById(appId)
        val app = existing ?: run {
            val dbId = dao.insertCustomDatabase(
                CustomDatabaseEntity(
                    name = "${appId}_db",
                    description = "Isolated DB for $appName ($platform)"
                )
            )
            cloudStorage.ensureFolder("/apps/$appId")
            BuiltAppEntity(
                appId = appId,
                name = appName,
                description = "External $platform app connected via API key.",
                platform = platform,
                source = "EXTERNAL",
                connectionStatus = "PENDING",
                permissions = servicesCsv,
                dbId = dbId,
                vaultFolder = "/apps/$appId",
                developerInfo = devInfo
            ).also { dao.upsertBuiltApp(it) }
        }
        val alreadyPending = dao.getAllConnectionRequests().any {
            it.appId == appId && it.status.equals("PENDING", true)
        }
        if (!alreadyPending) {
            dao.insertConnectionRequest(
                ConnectionRequestEntity(
                    appId = appId,
                    appName = appName,
                    platform = platform,
                    developerInfo = devInfo,
                    requestedServices = servicesCsv,
                    status = "PENDING",
                    authStatus = "AUTHENTICATED",
                    remoteIp = remoteIp
                )
            )
            dao.insertCommMessage(
                CommMessageEntity(
                    channel = "ALERTS",
                    sender = "GATEWAY",
                    body = "New connection request from '$appName' ($appId) requesting [$servicesCsv]. Open Connection Requests to Accept or Reject.",
                    isSystem = true
                )
            )
        }
        return app
    }

    private suspend fun handleGatewayV1(
        method: String,
        path: String,
        query: Map<String, String>,
        bearer: String,
        headerAppId: String,
        body: String,
        remoteIp: String
    ): HttpResponse {
        val auth = authenticateGateway(bearer, headerAppId)
        if (auth is GatewayAuth.Denied) {
            return jsonResponse(auth.code, JSONObject().put("error", auth.error).put("message", auth.message).toString(2))
        }
        val appId = when (auth) {
            is GatewayAuth.ScopedApp -> auth.key.appId
            else -> headerAppId.ifBlank { "admin_gateway" }
        }
        val prefix = (auth as? GatewayAuth.ScopedApp)?.key?.keyPrefix ?: "master"
        var app = (auth as? GatewayAuth.ScopedApp)?.app ?: dao.getBuiltAppById(appId)
        val scopesCsv = (auth as? GatewayAuth.ScopedApp)?.key?.permissions ?: "ALL"

        // Handshake endpoint: external app sends API key + requirements -> admin receives Accept/Reject request
        if (method == "POST" && path == "/api/v1/apps/connect") {
            return try {
                val json = JSONObject(body.ifBlank { "{}" })
                val reqAppId = (auth as? GatewayAuth.ScopedApp)?.key?.appId
                    ?: json.optString("app_id", appId).ifBlank { appId }
                val reqName = json.optString("name", app?.name ?: reqAppId).ifBlank { reqAppId }
                val reqPlatform = json.optString("platform", app?.platform ?: "EXTERNAL").ifBlank { "EXTERNAL" }
                val devInfo = json.optString("developer_info", app?.developerInfo ?: "")
                val reqServicesArr = json.optJSONArray("requested_services")
                val reqServices = if (reqServicesArr != null && reqServicesArr.length() > 0) {
                    (0 until reqServicesArr.length()).map { reqServicesArr.getString(it).uppercase() }.joinToString(",")
                } else scopesCsv

                val existing = dao.getBuiltAppById(reqAppId)
                if (existing?.connectionStatus == "REJECTED") {
                    return jsonResponse(
                        403,
                        JSONObject()
                            .put("app_id", reqAppId)
                            .put("status", "REJECTED")
                            .put("error", "app_rejected")
                            .put("message", "Administrator rejected this connection request.")
                            .toString(2),
                        reqAppId,
                        prefix
                    )
                }
                if (existing?.connectionStatus == "CONNECTED") {
                    return jsonResponse(
                        200,
                        JSONObject()
                            .put("app_id", reqAppId)
                            .put("status", "CONNECTED")
                            .put("message", "Already accepted & connected to Janiverse OS.")
                            .put("storage_folder", existing.vaultFolder)
                            .put("database_id", existing.dbId ?: -1)
                            .toString(2),
                        reqAppId,
                        prefix
                    )
                }
                createPendingConnectionRequest(reqAppId, reqName, reqPlatform, devInfo, reqServices, remoteIp)
                jsonResponse(
                    202,
                    JSONObject()
                        .put("app_id", reqAppId)
                        .put("status", "PENDING")
                        .put("requested_services", reqServices)
                        .put("message", "Connection request delivered to Janiverse Server; awaiting admin Accept/Reject.")
                        .toString(2),
                    reqAppId,
                    prefix
                )
            } catch (e: Exception) {
                jsonResponse(400, JSONObject().put("error", "invalid_json").put("message", e.localizedMessage).toString(2), appId, prefix)
            }
        }

        // If a standalone API key hits /api/v1/apps/test before calling /connect, auto-create the PENDING request
        if (auth is GatewayAuth.ScopedApp && app == null) {
            app = createPendingConnectionRequest(
                appId = auth.key.appId,
                appName = auth.key.name.ifBlank { auth.key.appId },
                platform = "EXTERNAL",
                devInfo = "Auto-registered via API key",
                servicesCsv = auth.key.permissions.ifBlank { "STORAGE,DATABASE" },
                remoteIp = remoteIp
            )
            return jsonResponse(
                403,
                JSONObject()
                    .put("error", "approval_pending")
                    .put("connection_status", "PENDING")
                    .put("app_id", appId)
                    .put("message", "Request sent to Janiverse Server! Please Accept it in Connection Requests.")
                    .toString(2),
                appId,
                prefix
            )
        }

        // Enforce real approval / rejection / suspension on every protected route
        if (auth is GatewayAuth.ScopedApp) {
            val st = app?.connectionStatus ?: "DISCONNECTED"
            if (st == "SUSPENDED" || st == "REJECTED" || st == "DISCONNECTED") {
                return jsonResponse(
                    403,
                    JSONObject()
                        .put("error", "app_${st.lowercase()}")
                        .put("connection_status", st)
                        .put("message", "Connection is $st by server administrator.")
                        .toString(2),
                    appId,
                    prefix
                )
            }
            if (st == "PENDING" && path != "/api/v1/apps/me") {
                return jsonResponse(
                    403,
                    JSONObject()
                        .put("error", "approval_pending")
                        .put("connection_status", "PENDING")
                        .put("app_id", appId)
                        .put("message", "Administrator must accept this connection request first.")
                        .toString(2),
                    appId,
                    prefix
                )
            }
        }

        return when {
            method == "POST" && path == "/api/v1/apps/test" -> jsonResponse(
                200,
                JSONObject()
                    .put("connection_status", app?.connectionStatus ?: "CONNECTED")
                    .put("app_id", appId)
                    .put("server_reachable", true)
                    .put("auth_valid", true)
                    .put("permissions", JSONArray(scopesCsv.split(",").filter { it.isNotBlank() }))
                    .put("api_version", "v1")
                    .put("gateway_version", "3.1")
                    .put("timestamp", System.currentTimeMillis())
                    .toString(2),
                appId,
                prefix
            )

            method == "GET" && path == "/api/v1/apps/me" -> jsonResponse(
                200,
                JSONObject()
                    .put("app_id", appId)
                    .put("name", app?.name ?: appId)
                    .put("platform", app?.platform ?: "UNKNOWN")
                    .put("connection_status", app?.connectionStatus ?: "CONNECTED")
                    .put("permissions", JSONArray(scopesCsv.split(",").filter { it.isNotBlank() }))
                    .put("storage_folder", app?.vaultFolder ?: "/apps/$appId")
                    .put("storage_quota_mb", app?.storageQuotaMb ?: 250)
                    .put("database_id", app?.dbId ?: -1)
                    .put("api_requests", app?.apiRequestCount ?: 0)
                    .toString(2),
                appId,
                prefix
            )

            path == "/api/v1/apps/me/storage" -> {
                if (!ApiSecurityManager.hasScope(scopesCsv, "STORAGE")) {
                    return jsonResponse(403, JSONObject().put("error", "scope_denied").put("required", "STORAGE").toString(2), appId, prefix)
                }
                val appFolder = app?.vaultFolder ?: "/apps/$appId"
                if (method == "GET") {
                    val items = dao.getAllCloudFiles().filter { it.folder == appFolder || it.folder.startsWith("$appFolder/") }
                    val arr = JSONArray()
                    items.forEach {
                        arr.put(JSONObject().put("id", it.id).put("name", it.name).put("folder", it.folder).put("size_bytes", it.sizeBytes).put("sha256", it.sha256))
                    }
                    jsonResponse(200, JSONObject().put("app_id", appId).put("folder", appFolder).put("files", arr).toString(2), appId, prefix)
                } else if (method == "POST") {
                    try {
                        val json = JSONObject(body)
                        val name = json.optString("name").ifBlank { "file_${System.currentTimeMillis()}.txt" }
                        val content = json.optString("content")
                        val saved = cloudStorage.saveTextFile(appFolder, name, content, "text/plain")
                        dao.insertCloudFile(
                            CloudFileEntity(
                                name = saved.name, relativePath = saved.relativePath, folder = saved.folder,
                                mimeType = saved.mimeType, sizeBytes = saved.sizeBytes, sha256 = saved.sha256, isPrivate = true
                            )
                        )
                        if (app != null) dao.upsertBuiltApp(app.copy(storageUsedBytes = app.storageUsedBytes + saved.sizeBytes))
                        jsonResponse(201, JSONObject().put("saved", saved.name).put("sha256", saved.sha256).put("folder", appFolder).toString(2), appId, prefix)
                    } catch (e: Exception) {
                        jsonResponse(400, JSONObject().put("error", "invalid_json").put("message", e.localizedMessage).toString(2), appId, prefix)
                    }
                } else jsonResponse(405, JSONObject().put("error", "method_not_allowed").toString(2), appId, prefix)
            }

            path == "/api/v1/apps/me/database" -> {
                if (!ApiSecurityManager.hasScope(scopesCsv, "DATABASE")) {
                    return jsonResponse(403, JSONObject().put("error", "scope_denied").put("required", "DATABASE").toString(2), appId, prefix)
                }
                val dbId = app?.dbId ?: return jsonResponse(404, JSONObject().put("error", "no_isolated_db").toString(2), appId, prefix)
                when (method) {
                    "GET" -> {
                        val arr = JSONArray()
                        dao.getRecordsForDatabase(dbId).forEach {
                            arr.put(JSONObject().put("id", it.id).put("key", it.recordKey).put("tag", it.tag).put("payload", it.payload))
                        }
                        jsonResponse(200, JSONObject().put("app_id", appId).put("database_id", dbId).put("records", arr).toString(2), appId, prefix)
                    }
                    "POST" -> {
                        val reply = handleInsertRecord(dbId, body, remoteIp)
                        jsonResponse(reply.first, reply.second, appId, prefix)
                    }
                    "DELETE" -> {
                        val recId = query["id"]?.toLongOrNull()
                            ?: return jsonResponse(400, JSONObject().put("error", "id_query_param_required").toString(2), appId, prefix)
                        val deleted = dao.deleteCustomRecordByIdAndDb(recId, dbId)
                        if (deleted > 0) {
                            dao.insertAuditLog(AuditLogEntity(category = "DATABASE", severity = "WARN", action = "API_RECORD_DELETE", actor = remoteIp, details = "App $appId deleted record #$recId from DB#$dbId"))
                            jsonResponse(200, JSONObject().put("deleted", true).put("id", recId).put("database_id", dbId).toString(2), appId, prefix)
                        } else {
                            jsonResponse(404, JSONObject().put("error", "record_not_found_in_app_db").toString(2), appId, prefix)
                        }
                    }
                    else -> jsonResponse(405, JSONObject().put("error", "method_not_allowed").toString(2), appId, prefix)
                }
            }

            method == "POST" && path == "/api/v1/apps/me/ai" -> {
                if (!ApiSecurityManager.hasScope(scopesCsv, "AI")) {
                    return jsonResponse(403, JSONObject().put("error", "scope_denied").put("required", "AI").toString(2), appId, prefix)
                }
                val handler = aiHandler
                    ?: return jsonResponse(503, JSONObject().put("error", "ai_engine_unavailable").toString(2), appId, prefix)
                try {
                    val json = JSONObject(body)
                    val prompt = json.optString("prompt").trim()
                    if (prompt.isBlank()) return jsonResponse(400, JSONObject().put("error", "prompt_required").toString(2), appId, prefix)
                    val replyText = handler(prompt, false)
                    jsonResponse(200, JSONObject().put("app_id", appId).put("reply", replyText).put("engine", "JANIVERSE_HYBRID_LOCAL").toString(2), appId, prefix)
                } catch (e: Exception) {
                    jsonResponse(400, JSONObject().put("error", "invalid_json").put("message", e.localizedMessage).toString(2), appId, prefix)
                }
            }

            method == "POST" && path == "/api/v1/apps/me/notify" -> {
                if (!ApiSecurityManager.hasScope(scopesCsv, "NOTIFICATIONS")) {
                    return jsonResponse(403, JSONObject().put("error", "scope_denied").put("required", "NOTIFICATIONS").toString(2), appId, prefix)
                }
                try {
                    val msg = JSONObject(body).optString("message").trim()
                    if (msg.isBlank()) return jsonResponse(400, JSONObject().put("error", "message_required").toString(2), appId, prefix)
                    dao.insertCommMessage(
                        CommMessageEntity(channel = "ALERTS", sender = app?.name ?: appId, body = msg, isSystem = true)
                    )
                    jsonResponse(201, JSONObject().put("status", "sent").put("channel", "ALERTS").toString(2), appId, prefix)
                } catch (e: Exception) {
                    jsonResponse(400, JSONObject().put("error", "invalid_json").put("message", e.localizedMessage).toString(2), appId, prefix)
                }
            }

            else -> jsonResponse(404, JSONObject().put("error", "gateway_route_not_found").put("docs", "/api/v1/docs").toString(2), appId, prefix)
        }
    }

    private suspend fun handleAdminApi(
        method: String,
        rawPath: String,
        authHeader: String,
        requestBody: String,
        remoteIp: String
    ): HttpResponse {
        val (requireAuth, token) = tokenProvider()
        val isAuthorized = !requireAuth || (token.isNotBlank() && authHeader == "Bearer $token")
        if (!isAuthorized) {
            return jsonResponse(401, JSONObject().put("error", "unauthorized").put("message", "Bearer token required").toString(2))
        }
        val (code, body) = when {
            method == "GET" && rawPath == "/api/status" -> {
                val t = telemetryProvider.snapshot()
                200 to JSONObject()
                    .put("node", "node_a").put("version", "3.1").put("device", t.deviceModel).put("android", t.androidVersion)
                    .put("cpu_cores", t.cpuCores).put("ram_used_bytes", t.ramUsedBytes).put("ram_total_bytes", t.ramTotalBytes)
                    .put("storage_free_bytes", t.storageFreeBytes).put("storage_total_bytes", t.storageTotalBytes)
                    .put("battery_percent", t.batteryPercent).put("network_type", t.networkType).put("ipv4", t.localIpv4)
                    .put("uptime_ms", t.uptimeMs).put("connected_apps", dao.countBuiltApps()).toString(2)
            }
            method == "GET" && rawPath == "/api/database" -> {
                val arr = JSONArray()
                dao.getAllCustomDatabases().forEach { db ->
                    arr.put(JSONObject().put("id", db.id).put("name", db.name).put("engine", db.engineLabel))
                }
                200 to JSONObject().put("engine", "SQLite (Room WAL)").put("external_db", false)
                    .put("custom_databases", arr).put("cloud_files", dao.countCloudFiles())
                    .put("custom_records", dao.countCustomRecords()).put("audit_logs", dao.countAuditLogs()).toString(2)
            }
            method == "GET" && rawPath == "/api/cloud" -> {
                val arr = JSONArray()
                dao.getAllCloudFiles().forEach { f ->
                    arr.put(JSONObject().put("id", f.id).put("name", f.name).put("folder", f.folder).put("size_bytes", f.sizeBytes).put("is_private", f.isPrivate))
                }
                200 to JSONObject().put("storage", "LOCAL_FILESDIR_VAULT").put("total_bytes", cloudStorage.totalVaultBytes()).put("items", arr).toString(2)
            }
            method == "GET" && rawPath == "/api/automations" -> {
                val arr = JSONArray()
                dao.getAllAutomations().forEach { a ->
                    arr.put(JSONObject().put("id", a.id).put("name", a.name).put("action_type", a.actionType).put("enabled", a.isEnabled).put("run_count", a.runCount))
                }
                200 to JSONObject().put("automations", arr).toString(2)
            }
            method == "GET" && RECORDS_ROUTE.matches(rawPath) -> {
                val dbId = RECORDS_ROUTE.find(rawPath)!!.groupValues[1].toLong()
                val arr = JSONArray()
                dao.getRecordsForDatabase(dbId).forEach { r ->
                    arr.put(JSONObject().put("id", r.id).put("key", r.recordKey).put("tag", r.tag).put("payload", r.payload))
                }
                200 to JSONObject().put("database_id", dbId).put("records", arr).toString(2)
            }
            method == "POST" && RECORDS_ROUTE.matches(rawPath) -> handleInsertRecord(RECORDS_ROUTE.find(rawPath)!!.groupValues[1].toLong(), requestBody, remoteIp)
            method == "POST" && rawPath == "/api/cloud/notes" -> handleSaveCloudNote(requestBody, remoteIp)
            method == "GET" && rawPath == "/api/nodes" -> {
                val arr = JSONArray()
                dao.getAllNodes().forEach { n ->
                    arr.put(JSONObject().put("id", n.id).put("name", n.name).put("status", n.status).put("latency_ms", n.lastLatencyMs))
                }
                200 to JSONObject().put("nodes", arr).toString(2)
            }
            method == "GET" && rawPath == "/api/logs" -> {
                val arr = JSONArray()
                dao.getRecentAuditLogs().take(30).forEach { l ->
                    arr.put(JSONObject().put("category", l.category).put("severity", l.severity).put("action", l.action).put("details", l.details))
                }
                200 to JSONObject().put("logs", arr).toString(2)
            }
            else -> 404 to JSONObject().put("error", "not_found").put("v1_docs", "/api/v1/docs").toString(2)
        }
        return jsonResponse(code, body)
    }

    private fun buildApiDocsJson(): String = JSONObject()
        .put("gateway", "JANIVERSE OS v3.1 Universal API Gateway")
        .put("auth", "Authorization: Bearer <scoped_api_key> + optional X-Janiverse-App-Id: <app_id>")
        .put(
            "endpoints",
            JSONArray()
                .put(JSONObject().put("method", "GET").put("path", "/api/health").put("auth", "public").put("desc", "Server reachability check"))
                .put(JSONObject().put("method", "GET").put("path", "/api/ready").put("auth", "public").put("desc", "DB & Vault readiness probe"))
                .put(JSONObject().put("method", "GET").put("path", "/api/metrics").put("auth", "public").put("desc", "Live traffic & hardware metrics"))
                .put(JSONObject().put("method", "GET").put("path", "/sites/<site>/<file>").put("auth", "public").put("desc", "Static web hosting from Cloud Vault /sites/"))
                .put(JSONObject().put("method", "GET").put("path", "/api/v1/docs").put("auth", "public").put("desc", "Interactive API schema catalog"))
                .put(JSONObject().put("method", "POST").put("path", "/api/v1/apps/connect").put("auth", "api_key").put("desc", "Send connection request (Admin Accept/Reject)"))
                .put(JSONObject().put("method", "POST").put("path", "/api/v1/apps/test").put("auth", "api_key").put("desc", "Verify server, credential, scope & approval status"))
                .put(JSONObject().put("method", "GET").put("path", "/api/v1/apps/me").put("auth", "api_key").put("desc", "Get isolated app status, quota & DB ID"))
                .put(JSONObject().put("method", "GET/POST").put("path", "/api/v1/apps/me/storage").put("auth", "STORAGE scope").put("desc", "Isolated per-app Cloud Vault storage"))
                .put(JSONObject().put("method", "GET/POST/DELETE").put("path", "/api/v1/apps/me/database").put("auth", "DATABASE scope").put("desc", "Isolated per-app SQLite records (?id=<id> for DELETE)"))
                .put(JSONObject().put("method", "POST").put("path", "/api/v1/apps/me/ai").put("auth", "AI scope").put("desc", "Query Janiverse OS local hybrid AI engine"))
                .put(JSONObject().put("method", "POST").put("path", "/api/v1/apps/me/notify").put("auth", "NOTIFICATIONS scope").put("desc", "Send notification to Admin ALERTS channel"))
        )
        .toString(2)

    private suspend fun handleInsertRecord(dbId: Long, body: String, remoteIp: String): Pair<Int, String> {
        return try {
            val exists = dao.getAllCustomDatabases().any { it.id == dbId }
            if (!exists) return 404 to JSONObject().put("error", "database_not_found").toString(2)
            val json = JSONObject(body)
            val key = json.optString("key").trim()
            val payload = json.optString("payload").trim()
            val tag = json.optString("tag", "API").trim().ifBlank { "API" }
            if (key.isBlank()) return 400 to JSONObject().put("error", "key_required").toString(2)
            val id = dao.insertCustomRecord(CustomRecordEntity(databaseId = dbId, recordKey = key, payload = payload, tag = tag))
            dao.insertAuditLog(AuditLogEntity(category = "DATABASE", severity = "INFO", action = "API_RECORD_INSERT", actor = remoteIp, details = "Inserted '$key' into DB#$dbId"))
            201 to JSONObject().put("id", id).put("database_id", dbId).put("key", key).put("status", "saved").toString(2)
        } catch (e: Exception) {
            400 to JSONObject().put("error", "invalid_json").put("message", e.localizedMessage).toString(2)
        }
    }

    private suspend fun handleSaveCloudNote(body: String, remoteIp: String): Pair<Int, String> {
        return try {
            val json = JSONObject(body)
            val name = json.optString("name").trim().ifBlank { "api_note_${System.currentTimeMillis()}.txt" }
            val folder = json.optString("folder", "/api_uploads").trim().ifBlank { "/api_uploads" }
            val content = json.optString("content")
            val isPrivate = json.optBoolean("is_private", true)
            val saved = cloudStorage.saveTextFile(folder, name, content, "text/plain")
            val id = dao.insertCloudFile(
                CloudFileEntity(name = saved.name, relativePath = saved.relativePath, folder = saved.folder, mimeType = saved.mimeType, sizeBytes = saved.sizeBytes, sha256 = saved.sha256, isPrivate = isPrivate)
            )
            dao.insertAuditLog(AuditLogEntity(category = "CLOUD", severity = "INFO", action = "API_FILE_SAVED", actor = remoteIp, details = "Saved '${saved.name}' via API"))
            201 to JSONObject().put("id", id).put("name", saved.name).put("folder", saved.folder).put("sha256", saved.sha256).toString(2)
        } catch (e: Exception) {
            400 to JSONObject().put("error", "invalid_json").put("message", e.localizedMessage).toString(2)
        }
    }

    private fun jsonResponse(code: Int, body: String, appId: String = "", keyPrefix: String = ""): HttpResponse =
        HttpResponse(code, "application/json; charset=utf-8", body.toByteArray(Charsets.UTF_8), appId, keyPrefix)

    private fun parseQuery(rawQuery: String): Map<String, String> {
        if (rawQuery.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        rawQuery.split("&").forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrDefault(pair.substring(0, idx))
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrDefault(pair.substring(idx + 1))
                map[k] = v
            }
        }
        return map
    }

    private fun readAsciiLine(input: BufferedInputStream): String? {
        val baos = ByteArrayOutputStream()
        var prev = -1
        while (true) {
            val b = input.read()
            if (b == -1) return if (baos.size() == 0) null else baos.toString("ISO_8859_1")
            if (b == '\n'.code) {
                val str = baos.toString("ISO_8859_1")
                return if (prev == '\r'.code && str.endsWith("\r")) str.dropLast(1) else str
            }
            baos.write(b)
            prev = b
            if (baos.size() > 8192) return baos.toString("ISO_8859_1")
        }
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == length) out else out.copyOf(offset)
    }

    private fun writeHttp(
        sock: Socket,
        statusCode: Int,
        contentType: String,
        bodyBytes: ByteArray,
        corsOrigin: String,
        headOnly: Boolean
    ) {
        val statusText = when (statusCode) {
            200 -> "OK"; 201 -> "Created"; 202 -> "Accepted"; 204 -> "No Content"
            400 -> "Bad Request"; 401 -> "Unauthorized"; 403 -> "Forbidden"; 404 -> "Not Found"
            405 -> "Method Not Allowed"; 413 -> "Payload Too Large"; 429 -> "Too Many Requests"
            503 -> "Service Unavailable"; else -> "Error"
        }
        val sb = StringBuilder()
        sb.append("HTTP/1.1 ").append(statusCode).append(' ').append(statusText).append("\r\n")
        if (statusCode != 204) {
            sb.append("Content-Type: ").append(contentType).append("\r\n")
            sb.append("Content-Length: ").append(bodyBytes.size).append("\r\n")
        }
        sb.append("X-Content-Type-Options: nosniff\r\n")
        sb.append("X-Frame-Options: DENY\r\n")
        sb.append("X-Janiverse-Gateway: v3.1\r\n")
        if (corsOrigin.isNotBlank()) {
            sb.append("Access-Control-Allow-Origin: ").append(corsOrigin).append("\r\n")
            sb.append("Access-Control-Allow-Methods: GET, POST, PUT, DELETE, OPTIONS, HEAD\r\n")
            sb.append("Access-Control-Allow-Headers: Authorization, Content-Type, X-Janiverse-App-Id\r\n")
        }
        sb.append("Connection: close\r\n\r\n")
        val out = sock.getOutputStream()
        out.write(sb.toString().toByteArray(Charsets.UTF_8))
        if (!headOnly && statusCode != 204 && bodyBytes.isNotEmpty()) {
            out.write(bodyBytes)
        }
        out.flush()
    }
}
