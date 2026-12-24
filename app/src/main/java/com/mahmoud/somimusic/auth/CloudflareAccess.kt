package com.mahmoud.somimusic.auth

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import com.mahmoud.somimusic.data.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** Asks the access service (cloudflare-worker/) about one account. */
internal class AccessClient(
    baseUrl: String,
    transport: OkHttpClient = Http.transportClient,
) {
    private val verifyUrl = "${baseUrl.trimEnd('/')}/verify"

    private val client by lazy {
        transport.newBuilder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun verify(username: String, password: String, deviceId: String): AccessVerdict =
        withContext(Dispatchers.IO) {
            try {
                val body = AccessJson.encodeToString(VerifyRequest(username, password, deviceId))
                val request = Request.Builder().url(verifyUrl).post(body.toRequestBody(JSON_TYPE)).build()
                client.newCall(request).execute().use { response ->
                    readAccessVerdict(response.code, response.body.string())
                }
            } catch (_: IOException) {
                AccessVerdict.NoAnswer(AccessFailure.OFFLINE)
            } catch (_: IllegalArgumentException) {
                // CLOUDFLARE_AUTH_URL is not an address at all.
                AccessVerdict.NoAnswer(AccessFailure.SERVICE)
            }
        }

    private companion object {
        val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

/**
 * The signed-in account, kept across launches.
 *
 * In [EncryptedPrefs], like every other credential here: a keyset that no longer
 * matches the device's Keystore is rebuilt instead of locking the listener out
 * for good.
 */
internal class AccessSessionStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = EncryptedPrefs.open(appContext, "somimusic_access_session", "somimusic_access_session_plain")

    fun read(): AccessSession? = runCatching {
        AccessSession(
            username = prefs.getString("username", null).orEmpty(),
            password = prefs.getString("password", null).orEmpty(),
            expiresAt = prefs.getLong("expires_at", 0L),
            serverTime = prefs.getLong("server_time", 0L),
            verifiedElapsed = prefs.getLong("verified_elapsed", -1L),
            bootCount = prefs.getInt("boot_count", -1),
        )
    }.getOrNull()?.takeIf { it.username.isNotBlank() && it.password.isNotEmpty() && it.expiresAt > 0L }

    /** A Keystore that refuses the write costs the next launch a sign-in, not this one the app. */
    fun save(username: String, password: String, granted: AccessVerdict.Granted) {
        runCatching {
            prefs.edit()
                .putString("username", username)
                .putString("password", password)
                .putLong("expires_at", granted.expiresAt)
                .putLong("server_time", granted.serverTime)
                .putLong("verified_elapsed", SystemClock.elapsedRealtime())
                .putInt("boot_count", bootCount() ?: -1)
                .commit()
        }
    }

    fun clear() {
        runCatching { prefs.edit().clear().commit() }
    }

    fun isWithinGrace(session: AccessSession): Boolean =
        session.isWithinGrace(SystemClock.elapsedRealtime(), bootCount())

    private fun bootCount(): Int? = try {
        Settings.Global.getInt(appContext.contentResolver, Settings.Global.BOOT_COUNT)
    } catch (_: Settings.SettingNotFoundException) {
        null
    }
}

/**
 * What the service binds an account to: this app, on this device, for this user.
 *
 * Android hands out a different ANDROID_ID per signing key, so an APK signed
 * with another key is another device here and needs its binding reset. The
 * recipe itself must not change, or every bound account would be.
 */
@SuppressLint("HardwareIds")
internal fun accessDeviceId(context: Context): String? {
    val androidId = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID) ?: return null
    return MessageDigest.getInstance("SHA-256")
        .digest("${context.packageName}:$androidId".toByteArray(Charsets.UTF_8))
        .joinToString("") { "%02x".format(it) }
}
