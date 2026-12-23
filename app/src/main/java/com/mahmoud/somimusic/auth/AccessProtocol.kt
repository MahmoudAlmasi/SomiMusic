package com.mahmoud.somimusic.auth

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Why somebody is not let in. */
internal enum class AccessFailure {
    INVALID_CREDENTIALS,
    SUBSCRIPTION_EXPIRED,
    DISABLED,
    DEVICE_MISMATCH,
    RATE_LIMITED,
    OFFLINE,
    SERVICE,
}

/** What [AccessGate] currently says about this install. */
internal sealed interface AccessGateStatus {
    /** Nothing is known yet, or a sign-in is waiting for its answer. */
    data object Checking : AccessGateStatus

    /** Nobody has signed in. */
    data object Locked : AccessGateStatus
    data object Authorized : AccessGateStatus
    data class Denied(val failure: AccessFailure) : AccessGateStatus
}

/** The body of `POST /verify`; see cloudflare-worker/worker.js for the other end. */
@Serializable
internal data class VerifyRequest(
    val username: String,
    val password: String,
    val deviceId: String,
)

@Serializable
internal data class VerifyResponse(
    val valid: Boolean = false,
    val expiresAt: Long? = null,
    val reason: String? = null,
    val serverTime: Long? = null,
)

/** What one question to the access service established. */
internal sealed interface AccessVerdict {
    /** The account is good until [expiresAt], by the server's own clock. */
    data class Granted(val expiresAt: Long, val serverTime: Long) : AccessVerdict

    /** The server looked at the account and turned it away. */
    data class Refused(val failure: AccessFailure) : AccessVerdict

    /**
     * The question went unanswered: no network, a hotel's sign-in page, a rate
     * limit, a broken deployment. That says nothing about the account, so it
     * must never cost a listener a session that was verified recently.
     */
    data class NoAnswer(val failure: AccessFailure) : AccessVerdict
}

internal val AccessJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

/**
 * Reads the service's reply.
 *
 * The body decides, not the status line: a refusal is a real answer whether it
 * arrives as a 200 or as a 401/403, and only a reply that is not this protocol
 * at all counts as no answer.
 */
internal fun readAccessVerdict(httpStatus: Int, body: String): AccessVerdict {
    if (httpStatus == 429) return AccessVerdict.NoAnswer(AccessFailure.RATE_LIMITED)
    if (httpStatus >= 500) return AccessVerdict.NoAnswer(AccessFailure.SERVICE)
    val response = try {
        AccessJson.decodeFromString<VerifyResponse>(body)
    } catch (_: IllegalArgumentException) {
        null
    }
    val serverTime = response?.serverTime ?: 0L
    if (response == null || serverTime <= 0L) return AccessVerdict.NoAnswer(AccessFailure.SERVICE)

    if (response.valid) {
        val expiresAt = response.expiresAt ?: 0L
        return if (expiresAt > serverTime) {
            AccessVerdict.Granted(expiresAt, serverTime)
        } else {
            AccessVerdict.Refused(AccessFailure.SUBSCRIPTION_EXPIRED)
        }
    }
    // Two spellings for some of these: the first is what the Worker sends, the
    // second what the version deployed before it was kept in this repository did.
    return when (response.reason?.lowercase()) {
        "invalid_credentials" -> AccessVerdict.Refused(AccessFailure.INVALID_CREDENTIALS)
        "expired", "subscription_expired" -> AccessVerdict.Refused(AccessFailure.SUBSCRIPTION_EXPIRED)
        "disabled", "account_disabled" -> AccessVerdict.Refused(AccessFailure.DISABLED)
        "device_mismatch" -> AccessVerdict.Refused(AccessFailure.DEVICE_MISMATCH)
        else -> AccessVerdict.NoAnswer(AccessFailure.SERVICE)
    }
}

/** What an account looks like to its owner. */
internal data class AccessAccount(val username: String, val expiresAt: Long)

/** A sign-in the server accepted, with everything a later launch needs to judge it offline. */
internal data class AccessSession(
    val username: String,
    val password: String,
    val expiresAt: Long,
    /** The server's clock when it accepted this. */
    val serverTime: Long,
    /** This device's monotonic clock at the same moment. */
    val verifiedElapsed: Long,
    /** Which boot that monotonic clock belongs to; it restarts with the device. */
    val bootCount: Int,
) {
    /**
     * Whether this session opens the app without an answer from the server.
     *
     * Age is read off the monotonic clock, which the listener cannot set. That
     * clock starts over at every boot, so a session only carries within the
     * boot it was verified in: after a restart the server is asked first.
     */
    fun isWithinGrace(elapsedNow: Long, bootCountNow: Int?): Boolean {
        if (bootCountNow == null || bootCountNow != bootCount || verifiedElapsed < 0L) return false
        val age = elapsedNow - verifiedElapsed
        return age in 0L..OFFLINE_GRACE_MS && serverTime + age < expiresAt
    }
}

/** How long a verified session keeps working with no answer from the server. */
internal const val OFFLINE_GRACE_MS = 3L * 24L * 60L * 60L * 1000L

/** Where the gate stands after the server was asked about a saved session. */
internal fun statusAfter(verdict: AccessVerdict, withinGrace: Boolean): AccessGateStatus = when (verdict) {
    is AccessVerdict.Granted -> AccessGateStatus.Authorized
    is AccessVerdict.Refused -> AccessGateStatus.Denied(verdict.failure)
    is AccessVerdict.NoAnswer ->
        if (withinGrace) AccessGateStatus.Authorized else AccessGateStatus.Denied(verdict.failure)
}
