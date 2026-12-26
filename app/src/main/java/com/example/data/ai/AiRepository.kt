package com.example.data.ai

import com.example.data.db.BuiltAppEntity
import com.example.data.db.CloudFileEntity
import com.example.data.db.CustomRecordEntity
import com.example.data.db.JaniverseDao
import com.example.data.db.MemoryNoteEntity
import com.example.data.prefs.JaniverseSettings
import com.example.system.CloudStorageManager
import com.example.system.DeviceTelemetryProvider
import com.example.system.formatBytes
import com.example.system.formatUptime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.pow

data class ProposedAdminAction(
    val id: String,
    val title: String,
    val description: String,
    val actionType: String, // "BACKUP_DB", "PING_NODES", "CLEAN_CACHE", "START_SERVER", "STOP_SERVER", "SYSTEM_REPORT"
    val isDestructive: Boolean = false
)

data class AiReply(
    val text: String,
    val provider: String, // "local_engine" or "local_endpoint"
    val citations: List<String> = emptyList(),
    val containsPrivateContext: Boolean = false,
    val proposedAction: ProposedAdminAction? = null
)

interface AiRepository {
    suspend fun respond(
        userPrompt: String,
        settings: JaniverseSettings,
        useExternalEndpoint: Boolean,
        allowPrivateContextForThisCall: Boolean
    ): AiReply
}

/**
 * Janiverse OS v3.1 Hybrid Local Server AI Engine.
 * - Combines live server introspection (SQLite DBs, records, Cloud Vault file contents,
 *   Memory notes, Built Apps, API Keys, Connection Requests, Hardware Telemetry),
 *   safe arithmetic evaluator, live clock/date, and Roman Urdu + English intent reasoning.
 * - Also bridges seamlessly to any user-configured Ollama / OpenAI-compatible / FastAPI
 *   LLM endpoint (on PC or Cloud VPS) with full Privacy-Guarded local RAG context.
 * - Never pretends to be a cloud LLM when running offline, and never exposes raw API secrets.
 */
class HybridJaniverseAiRepository(
    private val dao: JaniverseDao,
    private val telemetryProvider: DeviceTelemetryProvider,
    private val cloudStorage: CloudStorageManager
) : AiRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val romanUrduHints = setOf(
        "bhai", "kya", "kaise", "kaisa", "kaisi", "hai", "hain", "hy", "hoon", "hun",
        "mera", "meri", "mere", "tum", "aap", "mujhe", "batao", "btao", "karo", "kro",
        "nahi", "nhi", "kitna", "kitni", "kitne", "kaun", "kaha", "kahan", "kab",
        "salam", "assalam", "slam", "shukriya", "theek", "thik", "accha", "acha",
        "banao", "chal", "chalu", "band", "dikhao", "dekho", "wala", "wali", "wale",
        "hota", "hoti", "hote", "aur", "par", "mein", "se", "ka", "ki", "ko", "ne",
        "waqt", "samay", "din", "tareekh", "saf", "saaf", "jawab", "madad", "rakho"
    )

    private val stopWords = setOf(
        "the", "and", "for", "with", "that", "this", "from", "are", "was", "were",
        "have", "has", "had", "not", "but", "what", "when", "where", "how", "who",
        "why", "can", "will", "you", "your", "about", "tell", "give", "show", "me",
        "hai", "hain", "kya", "mera", "meri", "mere", "bhai", "batao", "karo", "aur",
        "mein", "par", "hota", "hoti", "ko", "ka", "ki", "se"
    )

    override suspend fun respond(
        userPrompt: String,
        settings: JaniverseSettings,
        useExternalEndpoint: Boolean,
        allowPrivateContextForThisCall: Boolean
    ): AiReply = withContext(Dispatchers.IO) {
        val query = userPrompt.trim()
        val lower = query.lowercase(Locale.US)
        val isUrdu = detectRomanUrdu(lower)

        val notes = dao.getAllMemoryNotes()
        val files = dao.getAllCloudFiles().filter { !it.isFolder }
        val records = dao.getAllCustomRecords()
        val apps = dao.getAllBuiltApps()

        val matchedNotes = searchNotes(notes, lower)
        val matchedFiles = searchFiles(files, lower)
        val matchedRecords = searchRecords(records, lower)
        val matchedApps = searchApps(apps, lower)

        val wantsExternal = useExternalEndpoint && settings.localAiEndpointUrl.isNotBlank()
        val canSharePrivate = allowPrivateContextForThisCall || settings.allowExternalAiForPrivateFiles

        val safeNotes = if (wantsExternal && !canSharePrivate) matchedNotes.filter { !it.isPrivate } else matchedNotes
        val safeFiles = if (wantsExternal && !canSharePrivate) matchedFiles.filter { !it.isPrivate } else matchedFiles
        val blockedPrivateCount = (matchedNotes.size - safeNotes.size) + (matchedFiles.size - safeFiles.size)

        val proposed = detectAdminAction(lower, isUrdu)

        if (wantsExternal) {
            val contextBlock = buildContextBlock(safeNotes, safeFiles, matchedRecords, matchedApps)
            val endpointReply = callCustomSelfHostedEndpoint(
                endpoint = settings.localAiEndpointUrl,
                model = settings.localAiModel,
                prompt = query,
                contextBlock = contextBlock
            )
            if (endpointReply != null) {
                val guardNotice = if (blockedPrivateCount > 0) {
                    "\n\n[Privacy Guard: $blockedPrivateCount private local item(s) withheld from external endpoint.]"
                } else ""
                val cites = safeNotes.map { "Memory: ${it.title}" } +
                    safeFiles.map { "Cloud: ${it.name}" } +
                    matchedRecords.take(3).map { "DB: ${it.recordKey}" }
                return@withContext AiReply(
                    text = endpointReply + guardNotice,
                    provider = "local_endpoint",
                    citations = cites,
                    containsPrivateContext = canSharePrivate && (safeNotes.any { it.isPrivate } || safeFiles.any { it.isPrivate }),
                    proposedAction = proposed
                )
            }
            return@withContext buildLocalEngineReply(
                rawQuery = query,
                lower = lower,
                isUrdu = isUrdu,
                settings = settings,
                matchedNotes = matchedNotes,
                matchedFiles = matchedFiles,
                matchedRecords = matchedRecords,
                matchedApps = matchedApps,
                proposed = proposed,
                prefixNotice = if (isUrdu) {
                    "[Aapka custom AI endpoint (${settings.localAiEndpointUrl}) abhi unreachable hai. Local Server AI se jawab diya gaya hai.]\n\n"
                } else {
                    "[Custom AI endpoint unreachable at ${settings.localAiEndpointUrl}. Answered via Janiverse Local Server AI.]\n\n"
                }
            )
        }

        buildLocalEngineReply(
            rawQuery = query,
            lower = lower,
            isUrdu = isUrdu,
            settings = settings,
            matchedNotes = matchedNotes,
            matchedFiles = matchedFiles,
            matchedRecords = matchedRecords,
            matchedApps = matchedApps,
            proposed = proposed,
            prefixNotice = ""
        )
    }

    private suspend fun buildLocalEngineReply(
        rawQuery: String,
        lower: String,
        isUrdu: Boolean,
        settings: JaniverseSettings,
        matchedNotes: List<MemoryNoteEntity>,
        matchedFiles: List<CloudFileEntity>,
        matchedRecords: List<CustomRecordEntity>,
        matchedApps: List<BuiltAppEntity>,
        proposed: ProposedAdminAction?,
        prefixNotice: String
    ): AiReply {
        val citations = mutableListOf<String>()

        // 1. Check real math / unit calculation first
        val mathAnswer = tryEvaluateMath(lower)
        if (mathAnswer != null) {
            val reply = if (isUrdu) "Hisaab ka jawab:\n${mathAnswer}" else "Calculated result:\n${mathAnswer}"
            return AiReply(prefixNotice + reply, "local_engine", citations, false, proposed)
        }

        // 2. Check data-size unit conversion (e.g., "500 mb in gb", "2 gb to mb")
        val unitAnswer = tryUnitConversion(lower)
        if (unitAnswer != null) {
            return AiReply(prefixNotice + unitAnswer, "local_engine", citations, false, proposed)
        }

        val body = when {
            // Greetings & casual chat
            matchesAnyWord(lower, setOf("salam", "assalam", "assalamualaikum", "slam", "aoa", "hello", "hi", "hey")) &&
                lower.split(Regex("\\s+")).size <= 5 -> {
                val pending = dao.getAllConnectionRequests().count { it.status.equals("PENDING", true) }
                val appsCount = dao.countBuiltApps()
                if (isUrdu) {
                    "Wa Alaikum Assalam ${settings.ownerName} bhai! Main Janiverse Local Server AI hoon (100% aapke server ke andar).\n" +
                        "Live haalat: $appsCount app(s) registered • $pending pending connection request(s) • Port ${settings.serverPort}.\n" +
                        "Aaj kya check karna ya banana hai?"
                } else {
                    "Hello ${settings.ownerName}! Janiverse Local Server AI is online.\n" +
                        "Live status: $appsCount registered app(s) • $pending pending request(s) • Gateway port ${settings.serverPort}.\n" +
                        "What would you like to inspect or run?"
                }
            }

            // "How are you?"
            lower.contains("kaise ho") || lower.contains("kya hal") || lower.contains("kya haal") ||
                lower.contains("how are you") || lower.contains("who are you") || lower.contains("kaun ho") -> {
                val t = telemetryProvider.snapshot()
                if (isUrdu) {
                    "Main bilkul theek aur active hoon bhai! Main Janiverse OS ka apna Local Server AI hoon — aapke ${t.deviceModel} ke andar chal raha hoon.\n" +
                        "RAM ${(t.ramUsedFraction * 100).toInt()}% used hai aur ${formatBytes(t.storageFreeBytes)} storage khali hai. Koi bhi sawaal, hisaab, app, API key, backup ya VPS ke bare mein pooch sakte ho."
                } else {
                    "I'm running smoothly on ${t.deviceModel}. I'm the built-in Janiverse Local Server AI with live access to your databases, Cloud Vault, apps, API keys, and telemetry.\n" +
                        "RAM: ${(t.ramUsedFraction * 100).toInt()}% used • Storage free: ${formatBytes(t.storageFreeBytes)}. Ask me anything about your server, math, VPS, backups, or saved notes!"
                }
            }

            // Thanks / ack
            matchesAnyWord(lower, setOf("shukriya", "thanks", "thank", "thx", "jazakallah", "ok", "okay", "great", "good")) &&
                lower.split(Regex("\\s+")).size <= 4 -> {
                if (isUrdu) "Koi baat nahi bhai! Aur koi kaam ho to batao." else "Anytime! Let me know if you need anything else."
            }

            // Live Time / Date
            lower.contains("time") || lower.contains("waqt") || lower.contains("date") ||
                lower.contains("tareekh") || lower.contains("tarikh") || lower.contains("aaj kya din") -> {
                val now = Date()
                val timeStr = SimpleDateFormat("hh:mm:ss a (HH:mm)", Locale.US).format(now)
                val dateStr = SimpleDateFormat("EEEE, dd MMMM yyyy", Locale.US).format(now)
                val up = formatUptime(telemetryProvider.snapshot().uptimeMs)
                if (isUrdu) {
                    "Abhi ka waqt: $timeStr\nTareekh: $dateStr\nDevice Uptime: $up"
                } else {
                    "Current Time: $timeStr\nDate: $dateStr\nDevice Uptime: $up"
                }
            }

            // Cloud VPS explanation
            (lower.contains("vps") || lower.contains("virtual private")) &&
                (lower.contains("kya") || lower.contains("what") || lower.contains("matlab") || lower.contains("explain") || lower.contains("how")) -> {
                if (isUrdu) {
                    "CLOUD VPS (Virtual Private Server) ka matlab:\n" +
                        "Socho ek PC jo data center mein 24 ghante ON rehta hai, usay fast internet aur apna public IP milta hai — aap usay online rent (kiraye) par lete ho.\n" +
                        "• Android (Node A): Aapka phone — hamesha haath mein, par battery/internet band ho to server offline.\n" +
                        "• PC (Node C): Ghar ka computer — zyada power/hard drive, par PC band to server band.\n" +
                        "• Cloud VPS (Node B): Internet par 24/7 ON rehne wala server (jaise Hostinger, Hetzner, DigitalOcean, Oracle Free Tier). Isse duniya ki har app kahin se bhi connect ho sakti hai.\n\n" +
                        "Aap Server Control Console mein 'Public Gateway URL' mein apne VPS ya Tailscale ka link daal kar ise global online bana sakte ho."
                } else {
                    "What is a Cloud VPS (Virtual Private Server)?\n" +
                        "It's a dedicated virtual computer hosted in a data center that stays online 24/7 with a public IP and high-speed internet.\n" +
                        "• Android (Node A): Portable, sleeps when battery/network drops.\n" +
                        "• PC (Node C): Powerful with large HDDs, offline when powered off.\n" +
                        "• Cloud VPS (Node B): Always-on internet server so any app worldwide can reach your Janiverse API anytime.\n\n" +
                        "Configure its URL in the Server Control Console under 'Public Gateway URL'."
                }
            }

            // Pending Connection Requests / Accept / Reject workflow
            lower.contains("request") || lower.contains("pending") || lower.contains("accept") ||
                lower.contains("reject") || lower.contains("approve") || lower.contains("rukhast") || lower.contains("darkhwast") -> {
                val allReqs = dao.getAllConnectionRequests()
                val pending = allReqs.filter { it.status.equals("PENDING", true) }
                val approved = allReqs.count { it.status.equals("APPROVED", true) }
                val rejected = allReqs.count { it.status.equals("REJECTED", true) }
                val listStr = if (pending.isEmpty()) {
                    if (isUrdu) "Abhi koi pending request nahi hai." else "No pending connection requests right now."
                } else {
                    pending.take(6).joinToString("\n") {
                        "• ${it.appName} (${it.appId}) — Scopes: ${it.requestedServices} • IP: ${it.remoteIp}"
                    }
                }
                if (isUrdu) {
                    "CONNECTION REQUESTS:\n• Pending: ${pending.size} • Accepted: $approved • Rejected: $rejected\n\n$listStr\n\n" +
                        "Modules → MOD 19 (Connection Requests) ya Dashboard banner se Accept ya Reject karo."
                } else {
                    "CONNECTION REQUESTS:\n• Pending: ${pending.size} • Accepted: $approved • Rejected: $rejected\n\n$listStr\n\n" +
                        "Open MOD 19 (Connection Requests) or the Dashboard banner to Accept or Reject."
                }
            }

            // API Keys & Connector
            lower.contains("api key") || lower.contains("apikey") || lower.contains("token") ||
                lower.contains("key ") || lower.endsWith("key") || lower.contains("connect") -> {
                val keys = dao.getAllApiKeys()
                val active = keys.filter { !it.isRevoked && (it.expiresAt == null || it.expiresAt > System.currentTimeMillis()) }
                val revoked = keys.count { it.isRevoked }
                val summary = if (active.isEmpty()) {
                    if (isUrdu) "Abhi koi active API key nahi hai. MOD 18 (API Key Manager) mein '+' daba kar nayi key banao." else "No active API keys yet. Open MOD 18 (API Key Manager) to issue one."
                } else {
                    active.take(6).joinToString("\n") {
                        "• ${it.name} [${it.keyPrefix}] → ${it.appId} (${it.permissions}) • ${it.usageCount} req"
                    }
                }
                if (isUrdu) {
                    "API KEYS (Salted SHA-256 — raw key kabhi store nahi hoti):\n• Active: ${active.size} • Revoked: $revoked\n\n$summary\n\n" +
                        "Tareeka: Key banao → app mein paste karo → Connect bhejo (POST /api/v1/apps/connect) → server mein Accept/Reject request aayegi!"
                } else {
                    "API KEYS (Salted SHA-256 hashed):\n• Active: ${active.size} • Revoked: $revoked\n\n$summary\n\n" +
                        "Flow: Issue key → paste in external app → call POST /api/v1/apps/connect → Accept/Reject inside Connection Requests."
                }
            }

            // Built / Registered Apps
            lower.contains("app") && !lower.contains("whatsapp") -> {
                val apps = dao.getAllBuiltApps()
                val preview = if (apps.isEmpty()) {
                    if (isUrdu) "Abhi koi app registered nahi hai. AI App Builder (MOD 15) ya Universal Connector (MOD 17) use karo." else "No registered apps yet. Try AI App Builder (MOD 15) or Universal Connector (MOD 17)."
                } else {
                    apps.take(8).joinToString("\n") {
                        "• ${it.name} [${it.connectionStatus}] — ${it.platform} • DB#${it.dbId ?: "-"} • ${it.apiRequestCount} req"
                    }
                }
                if (isUrdu) {
                    "REGISTERED APPS (${apps.size}):\n$preview"
                } else {
                    "REGISTERED APPLICATIONS (${apps.size}):\n$preview"
                }
            }

            // Password / .jnvault / Backup / Recovery
            lower.contains("password") || lower.contains("jnvault") || lower.contains("backup") ||
                lower.contains("restore") || lower.contains("recover") || lower.contains("snapshot") -> {
                val backups = dao.getManagedItemsByType("BACKUP")
                val pwState = if (settings.vaultPasswordEnabled) "ACTIVE (salted SHA-256)" else "NOT SET"
                if (isUrdu) {
                    "BACKUP & RECOVERY (.jnvault):\n" +
                        "• Vault Recovery Password: $pwState\n" +
                        "• Local Snapshots: ${backups.size}\n" +
                        "• Encryption: AES-256-GCM + ZIP compression\n\n" +
                        "Modules → Backup & Recovery (MOD 13) se encrypted .jnvault export ya SD Card/USB/Google Drive par save karo. App delete hone ke baad wahi password laga kar data recover ho sakta hai!"
                } else {
                    "BACKUP & RECOVERY (.jnvault):\n" +
                        "• Vault Recovery Password: $pwState\n" +
                        "• Local Snapshots: ${backups.size}\n" +
                        "• Format: ZIP-compressed AES-256-GCM archive\n\n" +
                        "Open MOD 13 (Backup & Recovery) to export/recover your encrypted vault, or change your recovery password anytime."
                }
            }

            // SD Card / Hard Drive / USB
            lower.contains("sd card") || lower.contains("hard drive") || lower.contains("usb") ||
                lower.contains("hdd") || lower.contains("drive") -> {
                val connected = if (settings.externalDriveUri.isNotBlank()) {
                    "${settings.externalDriveLabel} (${settings.externalDriveType})"
                } else {
                    if (isUrdu) "Koi external drive connect nahi hai" else "No external drive mounted"
                }
                if (isUrdu) {
                    "EXTERNAL DRIVE / SD CARD:\n• Status: $connected\n" +
                        "Cloud tab → 'SD / Drive' ya Backup & Recovery (MOD 13) mein ja kar SD card, USB hard drive, ya PC folder mount karo. Data wahan export hoga aur dobara lagane par files wapas show hongi."
                } else {
                    "EXTERNAL DRIVE / SD CARD:\n• Status: $connected\n" +
                        "Mount any SD card, USB drive, or PC folder from Cloud → 'SD / Drive' or MOD 13 (Backup & Recovery)."
                }
            }

            // System Status / Telemetry
            lower.contains("status") || lower.contains("report") || lower.contains("health") ||
                lower.contains("ram") || lower.contains("cpu") || lower.contains("battery") ||
                lower.contains("memory") || lower.contains("haalat") || lower.contains("system") -> {
                val t = telemetryProvider.snapshot()
                val dbCount = dao.countCustomDatabases()
                val recCount = dao.countCustomRecords()
                val fileCount = dao.countCloudFiles()
                val vaultBytes = cloudStorage.totalVaultBytes()
                val pending = dao.getAllConnectionRequests().count { it.status.equals("PENDING", true) }
                """
                SYSTEM REPORT — NODE A (${t.deviceModel})
                • Android: ${t.androidVersion} (SDK ${t.sdkLevel}) • Uptime: ${formatUptime(t.uptimeMs)}
                • CPU Cores: ${t.cpuCores} • Load: ${t.cpuLoadPercent?.let { "$it%" } ?: "Restricted by Android SELinux"}
                • RAM: ${formatBytes(t.ramUsedBytes)} / ${formatBytes(t.ramTotalBytes)} (${(t.ramUsedFraction * 100).toInt()}%)
                • Storage: ${formatBytes(t.storageFreeBytes)} free of ${formatBytes(t.storageTotalBytes)}
                • Battery: ${t.batteryPercent}% (${if (t.isCharging) "Charging" else "Discharging"}, ${t.batteryTempC}°C)
                • Network: ${t.networkType} • IPv4: ${t.localIpv4}
                • Own Database: $dbCount DB(s), $recCount record(s)
                • Cloud Vault: $fileCount item(s), ${formatBytes(vaultBytes)}
                • Pending Requests: $pending
                """.trimIndent()
            }

            // Database & Records
            lower.contains("database") || lower.contains("db") || lower.contains("sql") ||
                lower.contains("table") || lower.contains("record") -> {
                val dbs = dao.getAllCustomDatabases()
                val listText = if (dbs.isEmpty()) "None created yet." else dbs.take(10).joinToString("\n") { "• ${it.name} — ${it.description}" }
                val recHits = if (matchedRecords.isNotEmpty()) {
                    "\n\nMatching Records:\n" + matchedRecords.take(5).joinToString("\n") {
                        citations.add("DB: ${it.recordKey}")
                        "• [${it.tag}] ${it.recordKey}: ${it.payload.take(120)}"
                    }
                } else ""
                """
                JANIVERSE BUILT-IN DATABASE (SQLite WAL)
                • Custom Databases: ${dbs.size}
                • Total Records: ${dao.countCustomRecords()}
                • Built Apps: ${dao.countBuiltApps()} • API Keys: ${dao.countApiKeys()}
                • Cloud Files: ${dao.countCloudFiles()} • Memory Notes: ${dao.countMemoryNotes()}

                Databases:
                $listText$recHits
                """.trimIndent()
            }

            // Cloud Vault
            lower.contains("cloud") || lower.contains("file") || lower.contains("vault") ||
                lower.contains("storage") || lower.contains("space") -> {
                val all = dao.getAllCloudFiles()
                val files = all.filter { !it.isFolder }
                val folders = all.filter { it.isFolder }
                val vaultBytes = cloudStorage.totalVaultBytes()
                val free = telemetryProvider.snapshot().storageFreeBytes
                val preview = if (files.isEmpty()) {
                    if (isUrdu) "Cloud Vault abhi khali hai. Cloud tab se file upload karo." else "Your Cloud Vault is empty. Upload files in the Cloud tab."
                } else {
                    files.take(10).joinToString("\n") {
                        "• ${it.folder.trimEnd('/')}/${it.name} (${formatBytes(it.sizeBytes)})${if (it.isPrivate) " [PRIVATE]" else ""}"
                    }
                }
                """
                JANIVERSE CLOUD VAULT
                • Folders: ${folders.size} • Files: ${files.size} • Used: ${formatBytes(vaultBytes)}
                • Device Free Space: ${formatBytes(free)}
                • External Drive: ${if (settings.externalDriveUri.isNotBlank()) settings.externalDriveLabel else "Not connected"}

                Files:
                $preview
                """.trimIndent()
            }

            // Nodes / Network / IP
            lower.contains("node") || lower.contains("ping") || lower.contains("network") ||
                lower.contains("internet") || lower.contains("ip ") || lower.endsWith("ip") || lower.contains("pc") -> {
                val t = telemetryProvider.snapshot()
                val nodes = dao.getAllNodes()
                val gw = settings.publicGatewayUrl.ifBlank { "http://${t.localIpv4}:${settings.serverPort}" }
                "Active Gateway: $gw\nNetwork: ${t.networkType} • Online: ${t.isOnline}\n\n" +
                    nodes.joinToString("\n\n") { n ->
                        "${n.name}\n  Status: ${n.status} • Latency: ${if (n.lastLatencyMs >= 0) "${n.lastLatencyMs}ms" else "N/A"}\n  Endpoint: ${n.endpointUrl.ifBlank { "Not configured" }}"
                    }
            }

            // Audit / Security Logs
            lower.contains("log") || lower.contains("audit") || lower.contains("security") || lower.contains("pin") -> {
                val logs = dao.getRecentAuditLogs().take(8)
                val pinInfo = if (settings.adminPinEnabled) "PIN Lock: ON" else "PIN Lock: OFF"
                if (logs.isEmpty()) "$pinInfo\nNo audit log entries recorded yet."
                else "$pinInfo\nRECENT SECURITY & SYSTEM LOGS:\n" + logs.joinToString("\n") {
                    "• [${it.severity}] ${it.category}/${it.action}: ${it.details}"
                }
            }

            // Server controls & endpoints
            lower.contains("server") || lower.contains("port") || lower.contains("cors") ||
                lower.contains("hosting") || lower.contains("site") || lower.contains("metric") -> {
                val t = telemetryProvider.snapshot()
                val gw = settings.publicGatewayUrl.ifBlank { "http://${t.localIpv4}:${settings.serverPort}" }
                if (isUrdu) {
                    "JANIVERSE NODE A SERVER v3.1:\n" +
                        "• Gateway URL: $gw (Port ${settings.serverPort})\n" +
                        "• Auto-Start: ${if (settings.autoStartServer) "ON" else "OFF"} • Max Upload: ${settings.maxUploadMb} MB\n" +
                        "• CORS Origins: ${settings.corsAllowedOrigins}\n" +
                        "• Endpoints: /api/health, /api/ready, /api/metrics, /sites/<name>/, /api/v1/apps/connect, /api/v1/apps/me/database, /api/v1/apps/me/storage, /api/v1/apps/me/ai\n\n" +
                        "Server Start/Stop/Restart karne ke liye neeche action card ya Developer Center → Server Control Console use karo."
                } else {
                    "JANIVERSE NODE A SERVER v3.1:\n" +
                        "• Gateway URL: $gw (Port ${settings.serverPort})\n" +
                        "• Auto-Start: ${if (settings.autoStartServer) "ON" else "OFF"} • Max Upload: ${settings.maxUploadMb} MB\n" +
                        "• CORS Origins: ${settings.corsAllowedOrigins}\n" +
                        "• Routes: /api/health, /api/ready, /api/metrics, /sites/<name>/, /api/v1/apps/connect, /api/v1/apps/me/database, /api/v1/apps/me/storage, /api/v1/apps/me/ai"
                }
            }

            // Cache clean
            lower.contains("cache") || lower.contains("clean") || lower.contains("saf") || lower.contains("saaf") -> {
                if (isUrdu) {
                    "Main temporary export cache saaf kar sakta hoon — aapka database aur Cloud Vault bilkul mehfooz rahenge. Neeche action confirm karo."
                } else {
                    "I can safely purge temporary export cache files while preserving your SQLite database and Cloud Vault. Confirm the action below."
                }
            }

            // RAG Matches across Memory Notes, Cloud Vault files (+ file contents), Custom DB Records, and Apps!
            matchedNotes.isNotEmpty() || matchedFiles.isNotEmpty() || matchedRecords.isNotEmpty() || matchedApps.isNotEmpty() -> {
                val sb = StringBuilder(
                    if (isUrdu) "Aapke server data mein \"$rawQuery\" se milne wali cheezein mil gayi hain:\n"
                    else "Found matching data in your Janiverse server for \"$rawQuery\":\n"
                )
                matchedNotes.take(4).forEach {
                    citations.add("Memory: ${it.title}")
                    sb.append("\n[Memory] ${it.title}\n${it.content.take(300)}\n")
                }
                matchedRecords.take(4).forEach {
                    citations.add("DB: ${it.recordKey}")
                    sb.append("\n[Database • ${it.tag}] ${it.recordKey}: ${it.payload.take(240)}\n")
                }
                matchedApps.take(3).forEach {
                    citations.add("App: ${it.name}")
                    sb.append("\n[App • ${it.connectionStatus}] ${it.name} (${it.platform}) — ${it.description.take(160)}\n")
                }
                matchedFiles.take(4).forEach {
                    citations.add("Cloud: ${it.name}")
                    val snippet = if (it.mimeType.startsWith("text/") || it.name.endsWith(".json") || it.name.endsWith(".md") || it.name.endsWith(".txt")) {
                        runCatching { cloudStorage.readTextFile(it.relativePath, maxBytes = 220) }.getOrNull()
                            ?.replace("\n", " ")?.take(180)
                    } else null
                    sb.append("\n[Cloud] ${it.folder.trimEnd('/')}/${it.name} (${formatBytes(it.sizeBytes)})")
                    if (!snippet.isNullOrBlank()) sb.append("\n  Preview: $snippet")
                    sb.append("\n")
                }
                sb.toString().trim()
            }

            // Honest, contextual, non-repeating fallback mentioning the exact question & live AI options
            else -> {
                val hasEndpoint = settings.localAiEndpointUrl.isNotBlank()
                val noteCount = dao.countMemoryNotes()
                val recCount = dao.countCustomRecords()
                if (isUrdu) {
                    "\"$rawQuery\" ke bare mein mere local server data ($noteCount memory note(s), $recCount DB record(s)) mein direct jawab nahi mila.\n\n" +
                        "Main bilkul sach bataunga: is waqt yeh built-in Local Server Engine hai (koi fake/external cloud AI nahi). " +
                        "Isliye main ye kaam real data ke sath kar sakta hoon:\n" +
                        "• Live system report, storage, RAM, battery, network\n" +
                        "• Aapke databases, records, Cloud Vault files, notes ki search\n" +
                        "• Apps, API keys, pending requests (Accept/Reject), backups, VPS info\n" +
                        "• Math/hisaab (e.g. 25 * 48) aur MB/GB conversion\n" +
                        "• Actions (backup banao, server start/stop karo, ping nodes, cache saaf karo)\n\n" +
                        if (hasEndpoint) {
                            "Aapne custom AI endpoint (${settings.localAiEndpointUrl}) set kiya hai — Settings icon (⚙️) se 'Use Custom Endpoint' ON karein taake har aam sawaal ka ChatGPT-jaisa jawab mil sake!"
                        } else {
                            "Har open-ended sawaal ke ChatGPT-jaise jawab ke liye, upar Settings icon (⚙️) mein apna khud ka private Ollama / LM Studio / FastAPI URL (PC ya Cloud VPS par) connect karein — phir yahi Core AI puri neural power ke sath jawab dega!"
                        }
                } else {
                    "I couldn't find a direct match for \"$rawQuery\" in your local server ($noteCount memory notes, $recCount DB records).\n\n" +
                        "Right now I'm running on the built-in Janiverse Local Server Engine (no cloud AI or fake replies). I accurately handle:\n" +
                        "• Live telemetry, databases, records, Cloud Vault & note search\n" +
                        "• Apps, API keys, pending connection requests, backups & VPS info\n" +
                        "• Math expressions (e.g. 25 * 48), unit conversions & live date/time\n" +
                        "• Safe server actions (backup, ping nodes, start/stop server, clean cache)\n\n" +
                        if (hasEndpoint) {
                            "Enable 'Use Custom Endpoint' in AI Settings (⚙️) to route open-ended prompts to ${settings.localAiEndpointUrl}."
                        } else {
                            "For full neural LLM conversation on every topic, attach your own Ollama / LM Studio / FastAPI server URL in AI Settings (⚙️)."
                        }
                }
            }
        }

        return AiReply(
            text = prefixNotice + body,
            provider = "local_engine",
            citations = citations,
            containsPrivateContext = matchedNotes.any { it.isPrivate } || matchedFiles.any { it.isPrivate },
            proposedAction = proposed
        )
    }

    private fun detectRomanUrdu(lower: String): Boolean {
        val tokens = lower.split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        return tokens.any { it in romanUrduHints }
    }

    private fun matchesAnyWord(lower: String, words: Set<String>): Boolean {
        val tokens = lower.split(Regex("[^a-z0-9]+")).toSet()
        return tokens.any { it in words }
    }

    private fun extractTerms(queryLower: String): List<String> =
        queryLower.split(Regex("[^a-z0-9._-]+"))
            .filter { it.length >= 3 && it !in stopWords }
            .distinct()

    private fun searchNotes(notes: List<MemoryNoteEntity>, queryLower: String): List<MemoryNoteEntity> {
        val terms = extractTerms(queryLower)
        if (terms.isEmpty()) return emptyList()
        return notes.filter { n ->
            val hay = "${n.title} ${n.content} ${n.category}".lowercase(Locale.US)
            terms.any { it in hay }
        }
    }

    private suspend fun searchFiles(files: List<CloudFileEntity>, queryLower: String): List<CloudFileEntity> {
        val terms = extractTerms(queryLower)
        if (terms.isEmpty()) return emptyList()
        return files.filter { f ->
            val hay = "${f.name} ${f.folder} ${f.mimeType}".lowercase(Locale.US)
            if (terms.any { it in hay }) return@filter true
            // Light content search on small text files for real RAG answers
            if (f.sizeBytes in 1..65_536 && (f.mimeType.startsWith("text/") || f.name.endsWith(".txt") || f.name.endsWith(".md") || f.name.endsWith(".json"))) {
                val txt = runCatching { cloudStorage.readTextFile(f.relativePath, maxBytes = 16_384).lowercase(Locale.US) }.getOrNull()
                if (txt != null && terms.any { it in txt }) return@filter true
            }
            false
        }
    }

    private fun searchRecords(records: List<CustomRecordEntity>, queryLower: String): List<CustomRecordEntity> {
        val terms = extractTerms(queryLower)
        if (terms.isEmpty()) return emptyList()
        return records.filter { r ->
            val hay = "${r.recordKey} ${r.payload} ${r.tag}".lowercase(Locale.US)
            terms.any { it in hay }
        }
    }

    private fun searchApps(apps: List<BuiltAppEntity>, queryLower: String): List<BuiltAppEntity> {
        val terms = extractTerms(queryLower)
        if (terms.isEmpty()) return emptyList()
        return apps.filter { a ->
            val hay = "${a.name} ${a.appId} ${a.description} ${a.platform}".lowercase(Locale.US)
            terms.any { it in hay }
        }
    }

    private fun detectAdminAction(lower: String, isUrdu: Boolean): ProposedAdminAction? = when {
        lower.contains("backup") || lower.contains("snapshot") -> ProposedAdminAction(
            id = "act_backup_${System.currentTimeMillis()}",
            title = if (isUrdu) "Local Backup Snapshot Banao" else "Create Local DB Backup Snapshot",
            description = "Export all Janiverse SQLite tables & custom databases to /backups/ with SHA-256 checksum.",
            actionType = "BACKUP_DB",
            isDestructive = false
        )
        (lower.contains("clean") || lower.contains("saf") || lower.contains("saaf")) && lower.contains("cache") -> ProposedAdminAction(
            id = "act_clean_${System.currentTimeMillis()}",
            title = if (isUrdu) "Export Cache Saaf Karo" else "Clean Export Cache",
            description = "Delete temporary export files from cacheDir. Your database and Cloud Vault stay untouched.",
            actionType = "CLEAN_CACHE",
            isDestructive = true
        )
        lower.contains("ping") -> ProposedAdminAction(
            id = "act_ping_${System.currentTimeMillis()}",
            title = "Ping All Configured Nodes",
            description = "Probe live HTTP latency for Node A, Node B (VPS), and Node C (PC).",
            actionType = "PING_NODES",
            isDestructive = false
        )
        (lower.contains("start") || lower.contains("chalu") || lower.contains("chalao") || lower.contains("on ")) && lower.contains("server") -> ProposedAdminAction(
            id = "act_srv_start_${System.currentTimeMillis()}",
            title = "Start Node A HTTP Server",
            description = "Bind the embedded REST API server to your configured port.",
            actionType = "START_SERVER",
            isDestructive = false
        )
        (lower.contains("stop") || lower.contains("band") || lower.contains("rok")) && lower.contains("server") -> ProposedAdminAction(
            id = "act_srv_stop_${System.currentTimeMillis()}",
            title = "Stop Node A HTTP Server",
            description = "Close the embedded HTTP socket immediately.",
            actionType = "STOP_SERVER",
            isDestructive = true
        )
        else -> null
    }

    private fun tryEvaluateMath(lower: String): String? {
        val cleaned = lower
            .replace("calculate", "")
            .replace("calc", "")
            .replace("what is", "")
            .replace("kitna", "")
            .replace("hota hai", "")
            .replace("batao", "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("x", "*")
            .replace("=", "")
            .replace("?", "")
            .trim()
        if (cleaned.isBlank()) return null
        if (!cleaned.any { it.isDigit() } || !cleaned.any { it in "+-*/^%" }) return null
        if (!cleaned.all { it.isDigit() || it in "+-*/^%(). " }) return null
        val expr = cleaned.replace(" ", "")
        return runCatching {
            val result = MathParser(expr).parse()
            if (result.isNaN() || result.isInfinite()) return null
            val fmt = DecimalFormat("#.######")
            "$expr = ${fmt.format(result)}"
        }.getOrNull()
    }

    private fun tryUnitConversion(lower: String): String? {
        val regex = Regex("(\\d+(?:\\.\\d+)?)\\s*(kb|mb|gb|tb)\\s*(?:to|in|=|kitne|kitna)?\\s*(kb|mb|gb|tb)")
        val m = regex.find(lower) ?: return null
        val value = m.groupValues[1].toDoubleOrNull() ?: return null
        val from = m.groupValues[2].uppercase(Locale.US)
        val to = m.groupValues[3].uppercase(Locale.US)
        val factor = mapOf("KB" to 1.0, "MB" to 1024.0, "GB" to 1024.0 * 1024.0, "TB" to 1024.0 * 1024.0 * 1024.0)
        val kb = value * (factor[from] ?: return null)
        val out = kb / (factor[to] ?: return null)
        val fmt = DecimalFormat("#.####")
        return "${fmt.format(value)} $from = ${fmt.format(out)} $to"
    }

    private class MathParser(private val str: String) {
        private var pos = -1
        private var ch = 0

        private fun nextChar() {
            ch = if (++pos < str.length) str[pos].code else -1
        }

        private fun eat(charToEat: Int): Boolean {
            if (ch == charToEat) {
                nextChar()
                return true
            }
            return false
        }

        fun parse(): Double {
            nextChar()
            val x = parseExpression()
            if (pos < str.length) throw IllegalArgumentException("Unexpected char")
            return x
        }

        private fun parseExpression(): Double {
            var x = parseTerm()
            while (true) {
                x = when {
                    eat('+'.code) -> x + parseTerm()
                    eat('-'.code) -> x - parseTerm()
                    else -> return x
                }
            }
        }

        private fun parseTerm(): Double {
            var x = parseFactor()
            while (true) {
                x = when {
                    eat('*'.code) -> x * parseFactor()
                    eat('/'.code) -> x / parseFactor()
                    eat('%'.code) -> x % parseFactor()
                    else -> return x
                }
            }
        }

        private fun parseFactor(): Double {
            if (eat('+'.code)) return parseFactor()
            if (eat('-'.code)) return -parseFactor()
            val startPos = pos
            var x: Double
            if (eat('('.code)) {
                x = parseExpression()
                if (!eat(')'.code)) throw IllegalArgumentException("Missing ')'")
            } else if ((ch in '0'.code..'9'.code) || ch == '.'.code) {
                while ((ch in '0'.code..'9'.code) || ch == '.'.code) nextChar()
                x = str.substring(startPos, pos).toDouble()
            } else {
                throw IllegalArgumentException("Unexpected token")
            }
            if (eat('^'.code)) x = x.pow(parseFactor())
            return x
        }
    }

    private fun buildContextBlock(
        notes: List<MemoryNoteEntity>,
        files: List<CloudFileEntity>,
        records: List<CustomRecordEntity>,
        apps: List<BuiltAppEntity>
    ): String {
        if (notes.isEmpty() && files.isEmpty() && records.isEmpty() && apps.isEmpty()) return ""
        val sb = StringBuilder("Local Janiverse Context:\n")
        notes.take(4).forEach { sb.append("- [Memory] ${it.title}: ${it.content}\n") }
        records.take(4).forEach { sb.append("- [DB ${it.tag}] ${it.recordKey}: ${it.payload}\n") }
        apps.take(3).forEach { sb.append("- [App ${it.connectionStatus}] ${it.name} (${it.platform})\n") }
        files.take(4).forEach { sb.append("- [Vault] ${it.name} (${it.mimeType}, ${formatBytes(it.sizeBytes)})\n") }
        return sb.toString()
    }

    private fun callCustomSelfHostedEndpoint(
        endpoint: String,
        model: String,
        prompt: String,
        contextBlock: String
    ): String? {
        return try {
            val base = endpoint.trim().trimEnd('/')
            val isOllama = base.contains("11434") || base.endsWith("/api/generate") || base.endsWith("/api/chat")
            val fullPrompt = if (contextBlock.isNotBlank()) "$contextBlock\nUser: $prompt" else prompt
            val url: String
            val payload: String

            if (isOllama) {
                url = if (base.endsWith("/api/generate") || base.endsWith("/api/chat")) base else "$base/api/generate"
                payload = if (url.endsWith("/api/chat")) {
                    JSONObject()
                        .put("model", model.ifBlank { "llama3.2" })
                        .put("stream", false)
                        .put(
                            "messages",
                            JSONArray()
                                .put(JSONObject().put("role", "system").put("content", "You are Janiverse OS local server administrator. Answer accurately in the user's language (Roman Urdu or English)."))
                                .put(JSONObject().put("role", "user").put("content", fullPrompt))
                        )
                        .toString()
                } else {
                    JSONObject()
                        .put("model", model.ifBlank { "llama3.2" })
                        .put("prompt", fullPrompt)
                        .put("stream", false)
                        .toString()
                }
            } else {
                url = if (base.endsWith("/chat/completions")) base else "$base/v1/chat/completions"
                payload = JSONObject()
                    .put("model", model.ifBlank { "local-model" })
                    .put(
                        "messages",
                        JSONArray()
                            .put(JSONObject().put("role", "system").put("content", "You are Janiverse OS local server administrator. Answer accurately in the user's language (Roman Urdu or English)."))
                            .put(JSONObject().put("role", "user").put("content", fullPrompt))
                    )
                    .toString()
            }

            val req = Request.Builder()
                .url(url)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                when {
                    json.has("response") -> json.optString("response").takeIf { it.isNotBlank() }
                    json.has("message") -> json.optJSONObject("message")?.optString("content")?.takeIf { it.isNotBlank() }
                    json.has("choices") -> json.optJSONArray("choices")
                        ?.optJSONObject(0)
                        ?.optJSONObject("message")
                        ?.optString("content")
                        ?.takeIf { it.isNotBlank() }
                    json.has("reply") -> json.optString("reply").takeIf { it.isNotBlank() }
                    else -> null
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
