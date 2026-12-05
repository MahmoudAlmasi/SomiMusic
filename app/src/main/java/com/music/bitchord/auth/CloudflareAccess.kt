package com.music.bitchord.auth

import android.content.Context
import android.provider.Settings
import android.os.SystemClock
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.music.bitchord.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.contentType
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.MessageDigest

private const val OFFLINE_GRACE_MS = 3L * 24L * 60L * 60L * 1000L

internal enum class AccessFailure {
    INVALID_CREDENTIALS,
    SUBSCRIPTION_EXPIRED,
    DISABLED,
    DEVICE_MISMATCH,
    OFFLINE,
    SERVICE,
}

internal sealed interface AccessGateStatus {
    data object Checking : AccessGateStatus
    data object Locked : AccessGateStatus
    data object Authorized : AccessGateStatus
    data class Denied(val failure: AccessFailure) : AccessGateStatus
}

@Serializable
private data class VerifyRequest(
    val username: String,
    val password: String,
    val deviceId: String,
)

@Serializable
private data class VerifyResponse(
    val valid: Boolean = false,
    val expiresAt: Long = 0L,
    val reason: String = "invalid_credentials",
    val serverTime: Long = 0L,
)

private data class CachedAccessSession(
    val username: String,
    val password: String,
    val expiresAt: Long,
    val serverTime: Long,
    val verifiedElapsedRealtime: Long,
    val bootCount: Int,
)

private class AccessNetworkException(cause: Throwable) : IOException(cause)

private class CloudflareAccessClient {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = HttpClient(OkHttp) {
        install(ContentNegotiation) { json(json) }
        install(HttpTimeout) {
            connectTimeoutMillis = 8_000
            requestTimeoutMillis = 12_000
            socketTimeoutMillis = 8_000
        }
    }

    suspend fun verify(username: String, password: String, deviceId: String): VerifyResponse {
        val endpoint = BuildConfig.CLOUDFLARE_AUTH_URL.trimEnd('/')
        if (!endpoint.startsWith("https://", ignoreCase = true)) {
            throw IllegalStateException("CLOUDFLARE_AUTH_URL must use HTTPS")
        }
        val response = try {
            client.post("$endpoint/verify") {
                contentType(ContentType.Application.Json)
                setBody(VerifyRequest(username, password, deviceId))
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (timeout: HttpRequestTimeoutException) {
            throw AccessNetworkException(timeout)
        } catch (io: IOException) {
            throw AccessNetworkException(io)
        }

        if (response.status.value >= 500) {
            throw AccessNetworkException(IOException("Access service returned HTTP ${response.status.value}"))
        }
        if (!response.status.isSuccess()) {
            throw IllegalStateException("Access service returned HTTP ${response.status.value}")
        }

        val body = try {
            response.bodyAsText()
        } catch (io: IOException) {
            throw AccessNetworkException(io)
        }
        val result = try {
            json.decodeFromString<VerifyResponse>(body)
        } catch (error: SerializationException) {
            throw IllegalStateException("Access service returned malformed JSON", error)
        }
        if (result.serverTime <= 0L || result.expiresAt < 0L) {
            throw IllegalStateException("Access service returned an invalid verification response")
        }
        return result
    }

    fun close() = client.close()
}

internal class CloudflareAccess(context: Context) {
    private val appContext = context.applicationContext
    private val store = try {
        AccessSessionStore(appContext)
    } catch (_: GeneralSecurityException) {
        null
    } catch (_: IOException) {
        null
    }
    private val client = CloudflareAccessClient()

    fun close() = client.close()

    suspend fun restore(): AccessGateStatus {
        val sessionStore = store ?: return AccessGateStatus.Denied(AccessFailure.SERVICE)
        val cached = sessionStore.read() ?: return AccessGateStatus.Locked
        return verifyCached(cached)
    }

    suspend fun login(username: String, password: String): AccessGateStatus {
        val sessionStore = store ?: return AccessGateStatus.Denied(AccessFailure.SERVICE)
        val normalizedUsername = username.trim()
        if (normalizedUsername.isEmpty() || password.isEmpty()) {
            return AccessGateStatus.Denied(AccessFailure.INVALID_CREDENTIALS)
        }
        return try {
            val response = client.verify(normalizedUsername, password, deviceId())
            if (!response.valid) {
                sessionStore.clear()
                AccessGateStatus.Denied(response.reason.toFailure())
            } else if (response.expiresAt <= response.serverTime) {
                sessionStore.clear()
                AccessGateStatus.Denied(AccessFailure.SUBSCRIPTION_EXPIRED)
            } else {
                sessionStore.save(normalizedUsername, password, response.expiresAt, response.serverTime)
                AccessGateStatus.Authorized
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AccessNetworkException) {
            AccessGateStatus.Denied(AccessFailure.OFFLINE)
        } catch (_: IllegalStateException) {
            AccessGateStatus.Denied(AccessFailure.SERVICE)
        }
    }

    suspend fun reverify(): AccessGateStatus {
        val sessionStore = store ?: return AccessGateStatus.Denied(AccessFailure.SERVICE)
        val cached = sessionStore.read() ?: return AccessGateStatus.Locked
        return verifyCached(cached)
    }

    private suspend fun verifyCached(cached: CachedAccessSession): AccessGateStatus {
        val sessionStore = store ?: return AccessGateStatus.Denied(AccessFailure.SERVICE)
        return try {
            val response = client.verify(cached.username, cached.password, deviceId())
            if (!response.valid) {
                sessionStore.clear()
                AccessGateStatus.Denied(response.reason.toFailure())
            } else if (response.expiresAt <= response.serverTime) {
                sessionStore.clear()
                AccessGateStatus.Denied(AccessFailure.SUBSCRIPTION_EXPIRED)
            } else {
                sessionStore.save(cached.username, cached.password, response.expiresAt, response.serverTime)
                AccessGateStatus.Authorized
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: AccessNetworkException) {
            if (sessionStore.isWithinOfflineGrace(cached)) {
                AccessGateStatus.Authorized
            } else {
                AccessGateStatus.Denied(AccessFailure.OFFLINE)
            }
        } catch (_: IllegalStateException) {
            AccessGateStatus.Denied(AccessFailure.SERVICE)
        }
    }

    private fun deviceId(): String {
        val androidId = Settings.Secure.getString(appContext.contentResolver, Settings.Secure.ANDROID_ID)
            ?: throw IllegalStateException("This device does not provide an Android ID")
        val scopedId = "${appContext.packageName}:$androidId".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256")
            .digest(scopedId)
            .take(32)
            .joinToString("") { "%02x".format(it) }
    }

    private fun String.toFailure(): AccessFailure = when (lowercase()) {
        "invalid_credentials" -> AccessFailure.INVALID_CREDENTIALS
        "expired" -> AccessFailure.SUBSCRIPTION_EXPIRED
        "disabled" -> AccessFailure.DISABLED
        "device_mismatch" -> AccessFailure.DEVICE_MISMATCH
        else -> AccessFailure.SERVICE
    }

    private class AccessSessionStore(context: Context) {
        private val appContext = context.applicationContext
        private val prefs = EncryptedSharedPreferences.create(
            appContext,
            "somimusic_access_session",
            MasterKey.Builder(appContext).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )

        fun read(): CachedAccessSession? {
            val username = prefs.getString("username", null) ?: return null
            val password = prefs.getString("password", null) ?: return null
            val expiresAt = prefs.getLong("expires_at", 0L)
            val serverTime = prefs.getLong("server_time", 0L)
            val verifiedElapsed = prefs.getLong("verified_elapsed", -1L)
            val bootCount = prefs.getInt("boot_count", -1)
            if (username.isBlank() || password.isBlank() || expiresAt <= 0L || serverTime <= 0L) return null
            return CachedAccessSession(username, password, expiresAt, serverTime, verifiedElapsed, bootCount)
        }

        fun save(username: String, password: String, expiresAt: Long, serverTime: Long) {
            val bootCount = currentBootCount() ?: -1
            val saved = prefs.edit()
                .putString("username", username)
                .putString("password", password)
                .putLong("expires_at", expiresAt)
                .putLong("server_time", serverTime)
                .putLong("verified_elapsed", SystemClock.elapsedRealtime())
                .putInt("boot_count", bootCount)
                .commit()
            if (!saved) throw IllegalStateException("Could not save the encrypted access session")
        }

        fun clear() {
            if (!prefs.edit().clear().commit()) {
                throw IllegalStateException("Could not clear the encrypted access session")
            }
        }

        fun isWithinOfflineGrace(session: CachedAccessSession): Boolean {
            val bootCount = currentBootCount() ?: return false
            if (session.bootCount != bootCount || session.verifiedElapsedRealtime < 0L) return false
            val elapsed = SystemClock.elapsedRealtime() - session.verifiedElapsedRealtime
            if (elapsed < 0L || elapsed > OFFLINE_GRACE_MS) return false
            return session.serverTime + elapsed < session.expiresAt
        }

        private fun currentBootCount(): Int? = try {
            Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT)
        } catch (_: Settings.SettingNotFoundException) {
            null
        }
    }
}
