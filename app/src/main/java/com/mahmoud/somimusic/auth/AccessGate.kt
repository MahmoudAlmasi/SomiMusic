package com.mahmoud.somimusic.auth

import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.mahmoud.somimusic.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Whether this install may open SomiMusic, decided once for the whole process.
 *
 * Held here rather than by a screen, because the answer outlives every screen:
 * an Activity is rebuilt on a theme or language change, and music goes on with
 * no Activity at all. [com.mahmoud.somimusic.MainActivity] draws nothing but the
 * sign-in until [status] is Authorized, and the playback service stops the
 * music when it no longer is.
 *
 * A launch does not wait for the network. A session verified within the last
 * [OFFLINE_GRACE_MS] opens the app at once and the server is asked behind it;
 * a refusal then closes the app again.
 */
internal object AccessGate {

    /** How often a running app asks again. */
    private const val RECHECK_AFTER_MS = 4L * 60L * 60L * 1000L

    /** How often it looks at whether that time has come. */
    private const val RECHECK_POLL_MS = 30L * 60L * 1000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** One question at a time, so a late answer can't overwrite a newer one. */
    private val asking = Mutex()

    private val _status = MutableStateFlow<AccessGateStatus>(AccessGateStatus.Checking)
    val status: StateFlow<AccessGateStatus> = _status.asStateFlow()

    private val _account = MutableStateFlow<AccessAccount?>(null)

    /** Whose access the app is open on, for Settings to show. */
    val account: StateFlow<AccessAccount?> = _account.asStateFlow()

    /** Known to be shut, as opposed to not known yet. */
    val isShut: Boolean
        get() = _status.value.let { it is AccessGateStatus.Locked || it is AccessGateStatus.Denied }

    private lateinit var appContext: Context
    private val store by lazy { AccessSessionStore(appContext) }
    private val client by lazy { AccessClient(BuildConfig.CLOUDFLARE_AUTH_URL) }

    @Volatile private var askedAt = 0L

    /** Call once from Application.onCreate, on the main thread. */
    fun init(context: Context) {
        if (::appContext.isInitialized) return
        appContext = context.applicationContext
        scope.launch {
            restore()
            while (true) {
                delay(RECHECK_POLL_MS)
                recheckIfDue()
            }
        }
        // `delay` stands still while the phone sleeps, so coming back is checked too.
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                scope.launch { recheckIfDue() }
            }
        })
    }

    fun signIn(username: String, password: String) {
        val name = username.trim()
        if (name.isEmpty() || password.isEmpty()) return
        scope.launch {
            asking.withLock {
                _status.value = AccessGateStatus.Checking
                val verdict = ask(name, password)
                when (verdict) {
                    is AccessVerdict.Granted -> store.save(name, password, verdict)
                    is AccessVerdict.Refused -> store.clear()
                    is AccessVerdict.NoAnswer -> Unit
                }
                settle(statusAfter(verdict, withinGrace = false))
            }
        }
    }

    /** Forgets the account on this device. The account itself stays bound to it. */
    fun signOut() {
        scope.launch {
            asking.withLock {
                store.clear()
                settle(AccessGateStatus.Locked)
            }
        }
    }

    /** Asks about the saved session again, for somebody the network let down. */
    fun retry() {
        scope.launch {
            _status.value = AccessGateStatus.Checking
            restore()
        }
    }

    private suspend fun restore() = asking.withLock {
        val session = store.read()
        if (session == null) {
            settle(AccessGateStatus.Locked)
            return@withLock
        }
        if (store.isWithinGrace(session)) settle(AccessGateStatus.Authorized)
        check(session)
    }

    private suspend fun recheckIfDue() = asking.withLock {
        val due = SystemClock.elapsedRealtime() - askedAt >= RECHECK_AFTER_MS
        if (_status.value != AccessGateStatus.Authorized || !due) return@withLock
        val session = store.read()
        if (session == null) settle(AccessGateStatus.Locked) else check(session)
    }

    private suspend fun check(session: AccessSession) {
        val verdict = ask(session.username, session.password)
        when (verdict) {
            is AccessVerdict.Granted -> store.save(session.username, session.password, verdict)
            is AccessVerdict.Refused -> store.clear()
            is AccessVerdict.NoAnswer -> Unit
        }
        settle(statusAfter(verdict, store.isWithinGrace(session)))
    }

    private fun settle(status: AccessGateStatus) {
        _account.value = store.read()
            ?.takeIf { status == AccessGateStatus.Authorized }
            ?.let { AccessAccount(it.username, it.expiresAt) }
        _status.value = status
    }

    private suspend fun ask(username: String, password: String): AccessVerdict {
        askedAt = SystemClock.elapsedRealtime()
        // The password travels in the request, so nothing but HTTPS will do.
        if (!BuildConfig.CLOUDFLARE_AUTH_URL.startsWith("https://", ignoreCase = true)) {
            return AccessVerdict.NoAnswer(AccessFailure.SERVICE)
        }
        val deviceId = accessDeviceId(appContext) ?: return AccessVerdict.NoAnswer(AccessFailure.SERVICE)
        return client.verify(username, password, deviceId)
    }
}
