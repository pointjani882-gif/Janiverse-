package com.example.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.security.MessageDigest
import java.security.SecureRandom

private val Context.dataStore by preferencesDataStore(name = "janiverse_prefs")

data class JaniverseSettings(
    val serverPort: Int = 8765,
    val requireServerToken: Boolean = true,
    val serverBearerToken: String = "",
    val localAiEndpointUrl: String = "",
    val localAiModel: String = "llama3.2",
    val allowExternalAiForPrivateFiles: Boolean = false,
    val adminPinEnabled: Boolean = false,
    val adminPinHash: String = "",
    val adminPinSalt: String = "",
    val vaultPasswordEnabled: Boolean = false,
    val vaultPasswordHash: String = "",
    val vaultPasswordSalt: String = "",
    val externalDriveUri: String = "",
    val externalDriveLabel: String = "",
    val externalDriveType: String = "",
    val autoStartServer: Boolean = false,
    val publicGatewayUrl: String = "",
    val corsAllowedOrigins: String = "*",
    val maxUploadMb: Int = 10,
    val ownerName: String = "Commander"
)

class JaniversePreferences(private val context: Context) {

    private object Keys {
        val SERVER_PORT = intPreferencesKey("server_port")
        val REQUIRE_TOKEN = booleanPreferencesKey("require_server_token")
        val BEARER_TOKEN = stringPreferencesKey("server_bearer_token")
        val LOCAL_AI_URL = stringPreferencesKey("local_ai_endpoint_url")
        val LOCAL_AI_MODEL = stringPreferencesKey("local_ai_model")
        val ALLOW_EXTERNAL_PRIVATE = booleanPreferencesKey("allow_external_private_files")
        val ADMIN_PIN_ENABLED = booleanPreferencesKey("admin_pin_enabled")
        val ADMIN_PIN_HASH = stringPreferencesKey("admin_pin_hash")
        val ADMIN_PIN_SALT = stringPreferencesKey("admin_pin_salt")
        val VAULT_PASSWORD_ENABLED = booleanPreferencesKey("vault_password_enabled")
        val VAULT_PASSWORD_HASH = stringPreferencesKey("vault_password_hash")
        val VAULT_PASSWORD_SALT = stringPreferencesKey("vault_password_salt")
        val EXTERNAL_DRIVE_URI = stringPreferencesKey("external_drive_uri")
        val EXTERNAL_DRIVE_LABEL = stringPreferencesKey("external_drive_label")
        val EXTERNAL_DRIVE_TYPE = stringPreferencesKey("external_drive_type")
        val AUTO_START_SERVER = booleanPreferencesKey("auto_start_server")
        val PUBLIC_GATEWAY_URL = stringPreferencesKey("public_gateway_url")
        val CORS_ALLOWED_ORIGINS = stringPreferencesKey("cors_allowed_origins")
        val MAX_UPLOAD_MB = intPreferencesKey("max_upload_mb")
        val OWNER_NAME = stringPreferencesKey("owner_name")
    }

    val settingsFlow: Flow<JaniverseSettings> = context.dataStore.data.map { prefs ->
        JaniverseSettings(
            serverPort = prefs[Keys.SERVER_PORT] ?: 8765,
            requireServerToken = prefs[Keys.REQUIRE_TOKEN] ?: true,
            serverBearerToken = prefs[Keys.BEARER_TOKEN].orEmpty(),
            localAiEndpointUrl = prefs[Keys.LOCAL_AI_URL].orEmpty(),
            localAiModel = prefs[Keys.LOCAL_AI_MODEL] ?: "llama3.2",
            allowExternalAiForPrivateFiles = prefs[Keys.ALLOW_EXTERNAL_PRIVATE] ?: false,
            adminPinEnabled = prefs[Keys.ADMIN_PIN_ENABLED] ?: false,
            adminPinHash = prefs[Keys.ADMIN_PIN_HASH].orEmpty(),
            adminPinSalt = prefs[Keys.ADMIN_PIN_SALT].orEmpty(),
            vaultPasswordEnabled = prefs[Keys.VAULT_PASSWORD_ENABLED] ?: false,
            vaultPasswordHash = prefs[Keys.VAULT_PASSWORD_HASH].orEmpty(),
            vaultPasswordSalt = prefs[Keys.VAULT_PASSWORD_SALT].orEmpty(),
            externalDriveUri = prefs[Keys.EXTERNAL_DRIVE_URI].orEmpty(),
            externalDriveLabel = prefs[Keys.EXTERNAL_DRIVE_LABEL].orEmpty(),
            externalDriveType = prefs[Keys.EXTERNAL_DRIVE_TYPE].orEmpty(),
            autoStartServer = prefs[Keys.AUTO_START_SERVER] ?: false,
            publicGatewayUrl = prefs[Keys.PUBLIC_GATEWAY_URL].orEmpty(),
            corsAllowedOrigins = prefs[Keys.CORS_ALLOWED_ORIGINS] ?: "*",
            maxUploadMb = (prefs[Keys.MAX_UPLOAD_MB] ?: 10).coerceIn(1, 50),
            ownerName = prefs[Keys.OWNER_NAME] ?: "Commander"
        )
    }

    suspend fun ensureServerToken(): String {
        val current = settingsFlow.first().serverBearerToken
        if (current.isNotBlank()) return current
        return regenerateServerToken()
    }

    suspend fun regenerateServerToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val token = "jnv_" + bytes.joinToString("") { "%02x".format(it) }
        context.dataStore.edit { it[Keys.BEARER_TOKEN] = token }
        return token
    }

    suspend fun updateServerPort(port: Int) {
        val safePort = port.coerceIn(1024, 65535)
        context.dataStore.edit { it[Keys.SERVER_PORT] = safePort }
    }

    suspend fun setRequireServerToken(required: Boolean) {
        context.dataStore.edit { it[Keys.REQUIRE_TOKEN] = required }
    }

    suspend fun updateLocalAiConfig(url: String, model: String) {
        context.dataStore.edit {
            it[Keys.LOCAL_AI_URL] = url.trim()
            it[Keys.LOCAL_AI_MODEL] = model.trim().ifBlank { "llama3.2" }
        }
    }

    suspend fun setAllowExternalPrivateFiles(allow: Boolean) {
        context.dataStore.edit { it[Keys.ALLOW_EXTERNAL_PRIVATE] = allow }
    }

    suspend fun setOwnerName(name: String) {
        context.dataStore.edit { it[Keys.OWNER_NAME] = name.trim().ifBlank { "Commander" } }
    }

    suspend fun setAdminPin(pin: String) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        val hash = hashSecret(pin, salt, "janiverse")
        context.dataStore.edit {
            it[Keys.ADMIN_PIN_SALT] = salt
            it[Keys.ADMIN_PIN_HASH] = hash
            it[Keys.ADMIN_PIN_ENABLED] = true
        }
    }

    suspend fun disableAdminPin() {
        context.dataStore.edit {
            it[Keys.ADMIN_PIN_ENABLED] = false
            it[Keys.ADMIN_PIN_HASH] = ""
            it[Keys.ADMIN_PIN_SALT] = ""
        }
    }

    suspend fun verifyPin(pin: String): Boolean {
        val s = settingsFlow.first()
        if (!s.adminPinEnabled || s.adminPinHash.isBlank()) return true
        return constantTimeEquals(hashSecret(pin, s.adminPinSalt, "janiverse"), s.adminPinHash)
    }

    suspend fun setVaultRecoveryPassword(password: String) {
        val saltBytes = ByteArray(16)
        SecureRandom().nextBytes(saltBytes)
        val salt = saltBytes.joinToString("") { "%02x".format(it) }
        val hash = hashSecret(password, salt, "janiverse_vault_v1")
        context.dataStore.edit {
            it[Keys.VAULT_PASSWORD_SALT] = salt
            it[Keys.VAULT_PASSWORD_HASH] = hash
            it[Keys.VAULT_PASSWORD_ENABLED] = true
        }
    }

    suspend fun verifyVaultRecoveryPassword(password: String): Boolean {
        val s = settingsFlow.first()
        if (!s.vaultPasswordEnabled || s.vaultPasswordHash.isBlank()) return false
        return constantTimeEquals(hashSecret(password, s.vaultPasswordSalt, "janiverse_vault_v1"), s.vaultPasswordHash)
    }

    suspend fun setExternalDrive(uri: String, label: String, type: String) {
        context.dataStore.edit {
            it[Keys.EXTERNAL_DRIVE_URI] = uri
            it[Keys.EXTERNAL_DRIVE_LABEL] = label
            it[Keys.EXTERNAL_DRIVE_TYPE] = type
        }
    }

    suspend fun clearExternalDrive() {
        context.dataStore.edit {
            it[Keys.EXTERNAL_DRIVE_URI] = ""
            it[Keys.EXTERNAL_DRIVE_LABEL] = ""
            it[Keys.EXTERNAL_DRIVE_TYPE] = ""
        }
    }

    suspend fun updateServerConfig(
        port: Int,
        autoStart: Boolean,
        publicUrl: String,
        corsOrigins: String,
        maxUploadMb: Int
    ) {
        context.dataStore.edit {
            it[Keys.SERVER_PORT] = port.coerceIn(1024, 65535)
            it[Keys.AUTO_START_SERVER] = autoStart
            it[Keys.PUBLIC_GATEWAY_URL] = publicUrl.trim().trimEnd('/')
            it[Keys.CORS_ALLOWED_ORIGINS] = corsOrigins.trim().ifBlank { "*" }
            it[Keys.MAX_UPLOAD_MB] = maxUploadMb.coerceIn(1, 50)
        }
    }

    suspend fun setAutoStartServer(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_START_SERVER] = enabled }
    }

    private fun hashSecret(secret: String, salt: String, domain: String): String {
        val md = MessageDigest.getInstance("SHA-256")
        val digest = md.digest("$salt:$secret:$domain".toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(a.toByteArray(Charsets.UTF_8), b.toByteArray(Charsets.UTF_8))
    }
}
