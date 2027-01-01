package pl.lektornia.app.stream

import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.metallic.chiaki.lib.Codec
import com.metallic.chiaki.lib.ConnectInfo
import com.metallic.chiaki.lib.ConnectVideoProfile
import com.metallic.chiaki.lib.ConnectedEvent
import com.metallic.chiaki.lib.CreateError
import com.metallic.chiaki.lib.DiscoveryHost
import com.metallic.chiaki.lib.Event
import com.metallic.chiaki.lib.LoginPinRequestEvent
import com.metallic.chiaki.lib.QuitEvent
import com.metallic.chiaki.lib.RegistEventInSession
import com.metallic.chiaki.lib.RegistHost
import com.metallic.chiaki.lib.Session
import com.metallic.chiaki.lib.VideoFPSPreset
import com.metallic.chiaki.lib.VideoResolutionPreset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.lektornia.app.App
import pl.lektornia.app.TAG
import pl.lektornia.app.console.Console
import pl.lektornia.app.psn.SignedOutException
import java.io.File
import java.io.IOException

enum class Step { LOOKING, WAKING, PAIRING, REACHING, OPENING, RETURNING }
enum class Failure { NOT_FOUND, NOT_PAIRED, PAIRING, NO_WAKE, PSN, SIGNED_OUT, BUSY, REFUSED, VERSION, LOST, OTHER }

sealed interface LinkState {
    data class Connecting(val step: Step) : LinkState
    data object Live : LinkState
    /** The console user is protected with a passcode. */
    data class Passcode(val wrong: Boolean) : LinkState
    data class Failed(val why: Failure) : LinkState
    data object Ended : LinkState
}

/** Where the game picture comes from. */
interface VideoLink {
    val state: StateFlow<LinkState>
    fun start(surface: Surface)
    fun surfaceLost()
    fun stop()
    fun enterPasscode(code: String)
}

/**
 * Joins a console as a second user who only watches: directly on the home network, or through PSN.
 * It never sends any buttons and leaves the sound to the TV.
 */
class ConsoleLink(
    private val app: App,
    private val scope: CoroutineScope,
    private val consoleKey: String,
) : VideoLink {
    private val _state = MutableStateFlow<LinkState>(LinkState.Connecting(Step.LOOKING))
    override val state: StateFlow<LinkState> = _state

    private val lock = Any()
    private var session: Session? = null
    private var surface: Surface? = null
    private var job: Job? = null
    private var closing: Job? = null
    private var throughPsn = false

    override fun start(surface: Surface) {
        synchronized(lock) {
            this.surface = surface
            session?.setSurface(surface)
        }
        if (job?.isActive == true) return
        _state.value = LinkState.Connecting(Step.LOOKING)
        val previous = closing
        job = scope.launch(Dispatchers.IO) {
            previous?.join() // The console refuses a new session while the old one is still closing.
            _state.value = stay()
        }
    }

    /** Connects, and keeps coming back while the console drops a phone that only watches. */
    private suspend fun stay(): LinkState {
        var misses = 0
        while (true) {
            val began = SystemClock.elapsedRealtime()
            val end = try {
                connect(returning = misses > 0)
            } catch (_: SignedOutException) {
                LinkState.Failed(Failure.SIGNED_OUT)
            } catch (e: IOException) {
                Log.w(TAG, "PSN", e)
                LinkState.Failed(Failure.PSN)
            } catch (e: CreateError) {
                Log.w(TAG, "Session", e)
                LinkState.Failed(Failure.OTHER)
            }
            val dropped = end === DROPPED
            if (!dropped && (misses == 0 || end == LinkState.Ended)) return end
            if (!app.settings.now.reconnect) return LinkState.Failed(Failure.LOST)
            if (dropped && SystemClock.elapsedRealtime() - began > 60_000) misses = 0
            if (++misses > RETRIES) return LinkState.Failed(Failure.LOST)
            _state.value = LinkState.Connecting(Step.RETURNING)
            delay(3_000L + 2_000L * misses) // Time for a console that is going to sleep to say so.
        }
    }

    override fun surfaceLost() = synchronized(lock) {
        surface = null
        session?.setSurface(null)
        Unit
    }

    override fun stop() {
        job?.let { it.cancel(); closing = it }
        job = null
    }
    override fun enterPasscode(code: String) = synchronized(lock) { session?.setLoginPin(code); Unit }

    private fun find(): Console? = app.consoles.byKey(consoleKey)

    private suspend fun connect(returning: Boolean): LinkState {
        fun show(step: Step) { _state.value = LinkState.Connecting(if (returning) Step.RETURNING else step) }
        // The network answers within about a second; PSN alone is used only when it stays silent.
        withTimeoutOrNull(4_000) { app.consoles.list.first { l -> l.any { it.key == consoleKey && it.lan != null } } }
        var c = find() ?: return LinkState.Failed(Failure.NOT_FOUND)

        if (c.lan == null) {
            // Silent because it is falling asleep? Asking through PSN would wake it again.
            if (returning && !throughPsn) return LinkState.Failed(Failure.NOT_FOUND)
            if (c.psn?.remotePlay == true && app.account.signedIn.value) {
                show(Step.REACHING)
                return overPsn(c)
            }
            // A VPN or a fixed address: discovery stays silent there, but the console may still answer.
            if (c.paired?.lastAddress == null) return LinkState.Failed(Failure.NOT_FOUND)
        } else if (c.paired == null) {
            if (c.psn?.remotePlay != true || !app.account.signedIn.value) return LinkState.Failed(Failure.NOT_PAIRED)
            val mac = c.lan?.hostId
            show(Step.PAIRING)
            val host = pairOverPsn(c) ?: return LinkState.Failed(Failure.PAIRING)
            val paired = app.consoles.savePairing(host, c.address)
            c = app.consoles.list.first { l -> l.any { it.paired?.mac == paired.mac } }
                .first { it.paired?.mac == paired.mac || it.lan?.hostId == mac }
        }

        var woken = false
        var tries = 4
        if (c.asleep) {
            if (returning) return LinkState.Ended // It was put to sleep on purpose.
            show(Step.WAKING)
            c = wake(c) ?: return LinkState.Failed(Failure.NO_WAKE)
            woken = true
            tries = 12 // It announces itself a few seconds before it accepts a session.
        }
        val address = c.address ?: return LinkState.Failed(Failure.NOT_FOUND)
        val p = c.paired ?: return LinkState.Failed(Failure.NOT_PAIRED)
        app.consoles.rememberAddress(p.mac, address)
        throughPsn = false
        show(Step.OPENING)
        val info = ConnectInfo(p.ps5, address, p.registKey, p.sessionKey, profile(p.ps5), audioEnabled = false)
        while (true) {
            val (quit, wasLive) = play(info)
            // An awake console refuses for a moment while it is still closing the previous session.
            val again = !wasLive && quit.reason.isError && (woken || quit.reason.value == REFUSED)
            if (!again || --tries <= 0) return ended(quit, wasLive)
            delay(1_500)
        }
    }

    private suspend fun wake(c: Console): Console? = withTimeoutOrNull(60_000) {
        val waker = launch { while (true) { app.consoles.wake(c); delay(2_500) } }
        app.consoles.list.mapNotNull { l -> l.firstOrNull { it.key == c.key && it.lan?.state == DiscoveryHost.State.READY } }
            .first().also { waker.cancel() }
    }

    private suspend fun overPsn(c: Console): LinkState {
        throughPsn = true
        val (quit, wasLive) = play(psnInfo(registOnly = false), c.psn!!.duidBytes) ?: return LinkState.Failed(Failure.PSN)
        // From afar a console going to sleep looks the same as one that threw the phone out, so the user decides.
        return if (wasLive && quit.reason.value == 12) LinkState.Failed(Failure.LOST) else ended(quit, wasLive)
    }

    /** Lets PSN vouch for this phone, so that nobody has to type a code from the TV. */
    private suspend fun pairOverPsn(c: Console): RegistHost? {
        var host: RegistHost? = null
        play(psnInfo(registOnly = true), c.psn!!.duidBytes) { host = it }
        return host
    }

    private suspend fun psnInfo(registOnly: Boolean) = ConnectInfo(
        ps5 = true, host = "", registKey = ByteArray(16), morning = ByteArray(16), videoProfile = profile(true),
        audioEnabled = false, psnToken = app.account.accessToken(), psnAccountId = app.account.accountId, registOnly = registOnly,
    )

    private fun profile(ps5: Boolean): ConnectVideoProfile {
        val o = app.settings.now
        return ConnectVideoProfile.preset(
            VideoResolutionPreset.entries.first { it.value == o.quality.resolution },
            VideoFPSPreset.FPS_30, // Subtitles stay for seconds; anything faster only warms up the phone.
            if (ps5) Codec.CODEC_H265 else Codec.CODEC_H264,
        )
    }

    private suspend fun play(info: ConnectInfo): Pair<QuitEvent, Boolean> = play(info, null)!!

    /** Runs one session to its end. Null when PSN could not reach the console. */
    private suspend fun play(info: ConnectInfo, duid: ByteArray?, onRegist: (RegistHost) -> Unit = {}): Pair<QuitEvent, Boolean>? = coroutineScope {
        val events = Channel<Event>(Channel.UNLIMITED)
        val log = File(app.cacheDir, "session.log").apply { delete() }
        val s = Session(info, log.path, false)
        s.eventCallback = { events.trySend(it) }
        var started = false
        var live = false
        try {
            if (duid != null) {
                val reach = async(Dispatchers.IO) { s.connectPsn(duid) }
                val result = try { reach.await() } catch (e: CancellationException) {
                    s.cancelPsn()
                    withContext(NonCancellable) { reach.join() }
                    throw e
                }
                if (!result.isSuccess) {
                    Log.w(TAG, "PSN connection: $result")
                    return@coroutineScope null
                }
            }
            if (!s.start().isSuccess) throw IOException("Cannot start the session")
            started = true
            if (!info.registOnly) synchronized(lock) {
                session = s
                surface?.let(s::setSurface)
            }
            for (e in events) when (e) {
                is ConnectedEvent -> { live = true; _state.value = LinkState.Live }
                is LoginPinRequestEvent -> _state.value = LinkState.Passcode(e.pinIncorrect)
                is RegistEventInSession -> onRegist(e.host)
                is QuitEvent -> {
                    Log.i(TAG, "Session quit: ${e.reason.value} ${e.reason} ${e.reasonString.orEmpty()}")
                    return@coroutineScope e to live
                }
                else -> {}
            }
            error("unreachable")
        } finally {
            withContext(NonCancellable + Dispatchers.IO) {
                synchronized(lock) { if (session === s) session = null }
                if (started) s.stop()
                s.dispose(started)
            }
        }
    }

    private fun ended(quit: QuitEvent, wasLive: Boolean): LinkState = when (quit.reason.value) {
        // The console also says "shutting down" when it only throws out the idle user (chiaki-ng issue 449).
        10, 11, 12 -> if (wasLive) DROPPED else LinkState.Failed(Failure.LOST)
        1 -> LinkState.Ended
        3, 8, 9 -> LinkState.Failed(Failure.REFUSED)
        4 -> LinkState.Failed(Failure.BUSY)
        6 -> LinkState.Failed(Failure.VERSION)
        13 -> LinkState.Failed(Failure.PAIRING)
        else -> LinkState.Failed(Failure.OTHER)
    }

    private companion object {
        /** A session that worked and was closed by the console. */
        val DROPPED = LinkState.Failed(Failure.LOST)
        const val RETRIES = 5
        /** chiaki: the console refused the connection. */
        const val REFUSED = 3
    }
}
