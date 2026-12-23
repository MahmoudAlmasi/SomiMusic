package com.mahmoud.somimusic

import com.mahmoud.somimusic.auth.AccessFailure
import com.mahmoud.somimusic.auth.AccessGateStatus
import com.mahmoud.somimusic.auth.AccessSession
import com.mahmoud.somimusic.auth.AccessVerdict
import com.mahmoud.somimusic.auth.OFFLINE_GRACE_MS
import com.mahmoud.somimusic.auth.readAccessVerdict
import com.mahmoud.somimusic.auth.statusAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the access service's replies mean, and how long the last good one carries. */
class AccessProtocolTest {

    private val now = 1_766_500_000_000L

    private fun refused(reason: String) =
        """{"valid":false,"expiresAt":null,"reason":"$reason","serverTime":$now}"""

    @Test
    fun `a current subscription is granted`() {
        assertEquals(
            AccessVerdict.Granted(now + 1_000L, now),
            readAccessVerdict(200, """{"valid":true,"expiresAt":${now + 1_000L},"reason":"ok","serverTime":$now}"""),
        )
    }

    @Test
    fun `a subscription that ran out is refused even when the service calls it valid`() {
        assertEquals(
            AccessVerdict.Refused(AccessFailure.SUBSCRIPTION_EXPIRED),
            readAccessVerdict(200, """{"valid":true,"expiresAt":$now,"reason":"ok","serverTime":$now}"""),
        )
    }

    @Test
    fun `a refusal counts whatever status it arrives with`() {
        for (status in listOf(200, 400, 401, 403)) {
            assertEquals(
                AccessVerdict.Refused(AccessFailure.INVALID_CREDENTIALS),
                readAccessVerdict(status, refused("invalid_credentials")),
            )
            assertEquals(
                AccessVerdict.Refused(AccessFailure.DEVICE_MISMATCH),
                readAccessVerdict(status, refused("device_mismatch")),
            )
        }
    }

    @Test
    fun `both spellings of a reason are understood`() {
        for (reason in listOf("expired", "subscription_expired")) {
            assertEquals(
                AccessVerdict.Refused(AccessFailure.SUBSCRIPTION_EXPIRED),
                readAccessVerdict(403, refused(reason)),
            )
        }
        for (reason in listOf("disabled", "account_disabled")) {
            assertEquals(AccessVerdict.Refused(AccessFailure.DISABLED), readAccessVerdict(403, refused(reason)))
        }
    }

    @Test
    fun `nothing but the service's own refusal is a refusal`() {
        val service = AccessVerdict.NoAnswer(AccessFailure.SERVICE)
        // A hotel's sign-in page, an empty body, an unknown reason, a crash.
        assertEquals(service, readAccessVerdict(200, "<html>Welcome to our WiFi</html>"))
        assertEquals(service, readAccessVerdict(403, "error code: 1010"))
        assertEquals(service, readAccessVerdict(200, ""))
        assertEquals(service, readAccessVerdict(200, """{"valid":true,"expiresAt":${now + 1_000L}}"""))
        assertEquals(service, readAccessVerdict(400, refused("invalid_request")))
        assertEquals(service, readAccessVerdict(500, refused("invalid_credentials")))
        assertEquals(
            AccessVerdict.NoAnswer(AccessFailure.RATE_LIMITED),
            readAccessVerdict(429, refused("rate_limited")),
        )
    }

    private val session = AccessSession(
        username = "somi",
        password = "secret",
        expiresAt = now + 30L * 24L * 60L * 60L * 1000L,
        serverTime = now,
        verifiedElapsed = 5_000L,
        bootCount = 7,
    )

    @Test
    fun `a verified session carries for three days within one boot`() {
        assertTrue(session.isWithinGrace(elapsedNow = 5_000L, bootCountNow = 7))
        assertTrue(session.isWithinGrace(elapsedNow = 5_000L + OFFLINE_GRACE_MS, bootCountNow = 7))
        assertFalse(session.isWithinGrace(elapsedNow = 5_001L + OFFLINE_GRACE_MS, bootCountNow = 7))
    }

    @Test
    fun `a restart or a clock that ran backwards ends it`() {
        assertFalse(session.isWithinGrace(elapsedNow = 6_000L, bootCountNow = 8))
        assertFalse(session.isWithinGrace(elapsedNow = 6_000L, bootCountNow = null))
        assertFalse(session.isWithinGrace(elapsedNow = 4_999L, bootCountNow = 7))
    }

    @Test
    fun `the subscription ending ends it early`() {
        val nearlyOver = session.copy(expiresAt = now + 60_000L)
        assertTrue(nearlyOver.isWithinGrace(elapsedNow = 5_000L + 59_999L, bootCountNow = 7))
        assertFalse(nearlyOver.isWithinGrace(elapsedNow = 5_000L + 60_000L, bootCountNow = 7))
    }

    @Test
    fun `no answer keeps a recent session open and a refusal never does`() {
        val offline = AccessVerdict.NoAnswer(AccessFailure.OFFLINE)
        assertEquals(AccessGateStatus.Authorized, statusAfter(offline, withinGrace = true))
        assertEquals(AccessGateStatus.Denied(AccessFailure.OFFLINE), statusAfter(offline, withinGrace = false))
        assertEquals(
            AccessGateStatus.Denied(AccessFailure.DISABLED),
            statusAfter(AccessVerdict.Refused(AccessFailure.DISABLED), withinGrace = true),
        )
    }
}
