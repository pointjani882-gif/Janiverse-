package com.example.system

object SdkGenerator {
    val SUPPORTED_LANGUAGES = listOf("JavaScript", "TypeScript", "Python", "Kotlin", "Flutter")

    fun generateSdk(
        language: String,
        serverUrl: String,
        appId: String,
        services: List<String>
    ): String = when (language) {
        "TypeScript" -> typeScriptSdk(serverUrl, appId, services)
        "Python" -> pythonSdk(serverUrl, appId, services)
        "Kotlin" -> kotlinSdk(serverUrl, appId, services)
        "Flutter" -> flutterSdk(serverUrl, appId, services)
        else -> javaScriptSdk(serverUrl, appId, services)
    }

    private fun javaScriptSdk(serverUrl: String, appId: String, services: List<String>) = """
        // JANIVERSE OS v3.0 Official JavaScript SDK
        // Never hardcode your API key in frontend code! Read from server env or secure prompt.
        export class JaniverseClient {
          constructor({ serverUrl = "$serverUrl", appId = "$appId", apiKey = "" } = {}) {
            this.serverUrl = serverUrl.replace(/\/$/, "");
            this.appId = appId;
            this.apiKey = apiKey;
          }

          async _request(path, options = {}) {
            const res = await fetch(`${'$'}{this.serverUrl}${'$'}{path}`, {
              ...options,
              headers: {
                "Content-Type": "application/json",
                "Authorization": `Bearer ${'$'}{this.apiKey}`,
                "X-Janiverse-App-Id": this.appId,
                ...(options.headers || {}),
              },
            });
            const data = await res.json();
            if (!res.ok) throw new Error(data.error || `HTTP ${'$'}{res.status}`);
            return data;
          }

          connect(appName, platform = "WEB", developerInfo = "") {
            return this._request("/api/v1/apps/connect", {
              method: "POST",
              body: JSON.stringify({
                app_id: this.appId,
                name: appName,
                platform,
                developer_info: developerInfo,
                requested_services: ${services.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }},
              }),
            });
          }

          testConnection() { return this._request("/api/v1/apps/test", { method: "POST" }); }
          getAppStatus()   { return this._request("/api/v1/apps/me"); }
          listFiles()      { return this._request("/api/v1/apps/me/storage"); }
          saveFile(name, content) {
            return this._request("/api/v1/apps/me/storage", {
              method: "POST",
              body: JSON.stringify({ name, content }),
            });
          }
          listRecords()    { return this._request("/api/v1/apps/me/database"); }
          saveRecord(key, payload, tag = "DATA") {
            return this._request("/api/v1/apps/me/database", {
              method: "POST",
              body: JSON.stringify({ key, payload: typeof payload === "string" ? payload : JSON.stringify(payload), tag }),
            });
          }
          notify(message)  {
            return this._request("/api/v1/apps/me/notify", {
              method: "POST",
              body: JSON.stringify({ message }),
            });
          }
        }
    """.trimIndent()

    private fun typeScriptSdk(serverUrl: String, appId: String, services: List<String>) = """
        // JANIVERSE OS v3.0 Official TypeScript SDK
        export interface JaniverseConfig {
          serverUrl?: string;
          appId?: string;
          apiKey: string;
        }

        export class JaniverseClient {
          private readonly baseUrl: string;
          private readonly appId: string;
          private readonly apiKey: string;

          constructor(cfg: JaniverseConfig) {
            this.baseUrl = (cfg.serverUrl ?? "$serverUrl").replace(/\/$/, "");
            this.appId = cfg.appId ?? "$appId";
            this.apiKey = cfg.apiKey;
          }

          private async call<T>(path: string, method = "GET", body?: unknown): Promise<T> {
            const resp = await fetch(`${'$'}{this.baseUrl}${'$'}{path}`, {
              method,
              headers: {
                "Content-Type": "application/json",
                "Authorization": `Bearer ${'$'}{this.apiKey}`,
                "X-Janiverse-App-Id": this.appId,
              },
              body: body ? JSON.stringify(body) : undefined,
            });
            const json = await resp.json();
            if (!resp.ok) throw new Error(json?.error ?? `HTTP ${'$'}{resp.status}`);
            return json as T;
          }

          requestConnect(name: string, platform = "NEXTJS") {
            return this.call("/api/v1/apps/connect", "POST", {
              app_id: this.appId,
              name,
              platform,
              requested_services: ${services.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }},
            });
          }
          testConnection() { return this.call("/api/v1/apps/test", "POST"); }
          me()             { return this.call("/api/v1/apps/me"); }
          saveRecord(key: string, payload: string, tag = "APP") {
            return this.call("/api/v1/apps/me/database", "POST", { key, payload, tag });
          }
          saveFile(name: string, content: string) {
            return this.call("/api/v1/apps/me/storage", "POST", { name, content });
          }
        }
    """.trimIndent()

    private fun pythonSdk(serverUrl: String, appId: String, services: List<String>) = """
        # JANIVERSE OS v3.0 Official Python SDK (pip install requests)
        import os, json, requests

        class JaniverseClient:
            def __init__(self, server_url=None, app_id=None, api_key=None):
                self.server_url = (server_url or os.getenv("JANIVERSE_SERVER_URL", "$serverUrl")).rstrip("/")
                self.app_id = app_id or os.getenv("JANIVERSE_APP_ID", "$appId")
                self.api_key = api_key or os.getenv("JANIVERSE_API_KEY", "")

            def _headers(self):
                return {
                    "Content-Type": "application/json",
                    "Authorization": f"Bearer {self.api_key}",
                    "X-Janiverse-App-Id": self.app_id,
                }

            def connect(self, name, platform="PYTHON", developer_info=""):
                r = requests.post(f"{self.server_url}/api/v1/apps/connect", headers=self._headers(), json={
                    "app_id": self.app_id,
                    "name": name,
                    "platform": platform,
                    "developer_info": developer_info,
                    "requested_services": ${services.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }},
                }, timeout=8)
                r.raise_for_status()
                return r.json()

            def test_connection(self):
                r = requests.post(f"{self.server_url}/api/v1/apps/test", headers=self._headers(), timeout=8)
                r.raise_for_status()
                return r.json()

            def save_record(self, key, payload, tag="DATA"):
                body = {"key": key, "payload": payload if isinstance(payload, str) else json.dumps(payload), "tag": tag}
                r = requests.post(f"{self.server_url}/api/v1/apps/me/database", headers=self._headers(), json=body, timeout=8)
                r.raise_for_status()
                return r.json()

            def save_file(self, name, content):
                r = requests.post(f"{self.server_url}/api/v1/apps/me/storage", headers=self._headers(), json={"name": name, "content": content}, timeout=8)
                r.raise_for_status()
                return r.json()
    """.trimIndent()

    private fun kotlinSdk(serverUrl: String, appId: String, services: List<String>) = """
        // JANIVERSE OS v3.0 Official Kotlin SDK (OkHttp)
        import okhttp3.MediaType.Companion.toMediaType
        import okhttp3.OkHttpClient
        import okhttp3.Request
        import okhttp3.RequestBody.Companion.toRequestBody
        import org.json.JSONArray
        import org.json.JSONObject

        class JaniverseClient(
            private val serverUrl: String = "$serverUrl",
            private val appId: String = "$appId",
            private val apiKey: String // Supply securely via BuildConfig / EncryptedSharedPreferences
        ) {
            private val http = OkHttpClient()
            private val jsonType = "application/json; charset=utf-8".toMediaType()

            fun testConnection(): String {
                val req = Request.Builder()
                    .url("${'$'}{serverUrl.trimEnd('/')}/api/v1/apps/test")
                    .header("Authorization", "Bearer ${'$'}apiKey")
                    .header("X-Janiverse-App-Id", appId)
                    .post("{}".toRequestBody(jsonType))
                    .build()
                return http.newCall(req).execute().use { it.body?.string().orEmpty() }
            }

            fun requestConnect(name: String, platform: String = "ANDROID"): String {
                val body = JSONObject()
                    .put("app_id", appId)
                    .put("name", name)
                    .put("platform", platform)
                    .put("requested_services", JSONArray(listOf(${services.joinToString { "\"$it\"" }})))
                    .toString()
                val req = Request.Builder()
                    .url("${'$'}{serverUrl.trimEnd('/')}/api/v1/apps/connect")
                    .header("Authorization", "Bearer ${'$'}apiKey")
                    .header("X-Janiverse-App-Id", appId)
                    .post(body.toRequestBody(jsonType))
                    .build()
                return http.newCall(req).execute().use { it.body?.string().orEmpty() }
            }
        }
    """.trimIndent()

    private fun flutterSdk(serverUrl: String, appId: String, services: List<String>) = """
        // JANIVERSE OS v3.0 Official Flutter/Dart SDK (package:http)
        import 'dart:convert';
        import 'package:http/http.dart' as http;

        class JaniverseClient {
          final String serverUrl;
          final String appId;
          final String apiKey;

          JaniverseClient({
            this.serverUrl = '$serverUrl',
            this.appId = '$appId',
            required this.apiKey,
          });

          Map<String, String> get _headers => {
            'Content-Type': 'application/json',
            'Authorization': 'Bearer ${'$'}apiKey',
            'X-Janiverse-App-Id': appId,
          };

          Future<Map<String, dynamic>> testConnection() async {
            final res = await http.post(Uri.parse('${'$'}serverUrl/api/v1/apps/test'), headers: _headers);
            return jsonDecode(res.body) as Map<String, dynamic>;
          }

          Future<Map<String, dynamic>> requestConnect(String name) async {
            final res = await http.post(
              Uri.parse('${'$'}serverUrl/api/v1/apps/connect'),
              headers: _headers,
              body: jsonEncode({
                'app_id': appId,
                'name': name,
                'platform': 'FLUTTER',
                'requested_services': [${services.joinToString { "'$it'" }}],
              }),
            );
            return jsonDecode(res.body) as Map<String, dynamic>;
          }

          Future<Map<String, dynamic>> saveRecord(String key, String payload) async {
            final res = await http.post(
              Uri.parse('${'$'}serverUrl/api/v1/apps/me/database'),
              headers: _headers,
              body: jsonEncode({'key': key, 'payload': payload}),
            );
            return jsonDecode(res.body) as Map<String, dynamic>;
          }
        }
    """.trimIndent()
}
