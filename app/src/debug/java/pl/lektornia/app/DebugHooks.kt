package pl.lektornia.app

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import com.metallic.chiaki.lib.RegistHost
import com.metallic.chiaki.lib.Target
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.lektornia.app.dub.Voice
import pl.lektornia.app.stream.Failure
import pl.lektornia.app.stream.LinkState
import pl.lektornia.app.stream.Step
import pl.lektornia.app.stream.VideoLink
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import kotlin.concurrent.thread
import kotlin.math.sin

/**
 * Lets the app be tried without a console:
 * `am start -n pl.lektornia.app/.MainActivity --es demo "Resident Evil 2 Remake"`.
 * A pretend PlayStation then answers discovery with that running game, and the stream shows lines of the game's pack.
 * With `--es demoAddress 10.0.2.2` the pretend PlayStation is a program on the computer, which hears no broadcasts.
 * `--es demoState` may be standby, connecting, passcode or one of the [Failure] names.
 */
object DebugHooks {
    private var game: String? = null
    private var state = "ready"
    private var socket: DatagramSocket? = null

    fun onMain(app: App, intent: Intent?) {
        game = intent?.getStringExtra("demo") ?: return
        state = intent.getStringExtra("demoState") ?: "ready"
        if (!intent.getBooleanExtra("unpaired", false)) app.consoles.savePairing(
            RegistHost(Target.PS5_1, "", "", "", "", byteArrayOf(2, 0, 0, 0, 0, 1), "PS5", ByteArray(16) { '1'.code.toByte() }, 0u, ByteArray(16)), intent.getStringExtra("demoAddress"),
        )
        if (socket == null && !intent.hasExtra("demoAddress")) answerDiscovery()
    }

    private var savedAt = 0L

    /** Keeps the newest camera picture where `adb shell run-as` can get it. */
    fun onCameraFrame(frame: Bitmap, about: String) {
        val now = SystemClock.elapsedRealtime()
        if (now - savedAt < 5_000) return
        savedAt = now
        Log.d(TAG, "Camera: bitmap ${frame.width}x${frame.height}, image $about")
        File("/data/data/pl.lektornia.app/cache/camera.jpg").outputStream().use { frame.compress(Bitmap.CompressFormat.JPEG, 80, it) }
    }

    fun link(app: App, scope: CoroutineScope): VideoLink? = if (game == null || state == "native") null else DemoLink(app, scope, state)

    private fun answerDiscovery() {
        val s = DatagramSocket(null).apply { reuseAddress = true; broadcast = true; bind(InetSocketAddress("0.0.0.0", 9302)) }
        socket = s
        thread(isDaemon = true, name = "demo-console") {
            val buffer = ByteArray(2048)
            while (true) {
                val p = DatagramPacket(buffer, buffer.size).also(s::receive)
                val text = String(buffer, 0, p.length)
                if (!text.startsWith("SRCH")) { Log.d(TAG, "Demo console got: ${text.lineSequence().first()}"); continue }
                val awake = state != "standby"
                val answer = buildString {
                    append(if (awake) "HTTP/1.1 200 Ok\n" else "HTTP/1.1 620 Server Standby\n")
                    append("host-id:020000000001\nhost-type:PS5\nhost-name:PS5\nhost-request-port:997\n")
                    append("device-discovery-protocol-version:00030010\nsystem-version:10000000\n")
                    if (awake) append("running-app-name:$game\nrunning-app-titleid:PPSA00000\n")
                }.toByteArray()
                s.send(DatagramPacket(answer, answer.size, p.socketAddress))
            }
        }
    }
}

/** Draws a picture with subtitles from the chosen pack, as a game would. */
private class DemoLink(private val app: App, private val scope: CoroutineScope, private val how: String) : VideoLink {
    override val state = MutableStateFlow<LinkState>(LinkState.Connecting(Step.LOOKING))
    private var surface: Surface? = null
    private var job: Job? = null

    override fun start(surface: Surface) {
        this.surface = surface
        if (job?.isActive == true) return
        job = scope.launch(Dispatchers.Default) {
            state.value = LinkState.Connecting(Step.LOOKING)
            delay(400)
            Failure.entries.firstOrNull { it.name == how }?.let { state.value = LinkState.Failed(it); return@launch }
            if (how == "connecting") { state.value = LinkState.Connecting(Step.REACHING); return@launch }
            if (how == "passcode") { state.value = LinkState.Passcode(false); return@launch }
            state.value = LinkState.Live
            play()
        }
    }

    private suspend fun CoroutineScope.play() {
        val pack = (app.picker.voice.value as? Voice.Ready)?.pack
        val index = pack?.let { app.packs.load(it).second }
        val spoken = index?.let { i -> (0 until i.size).filter { i.hasClip(it) && i.text(it).length in 20..70 } }.orEmpty()
        val sky = Paint().apply { shader = LinearGradient(0f, 0f, 0f, 1080f, Color.rgb(38, 52, 68), Color.rgb(12, 14, 18), Shader.TileMode.CLAMP) }
        val hills = Paint().apply { color = Color.rgb(20, 27, 33) }
        val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 42f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD; setShadowLayer(6f, 0f, 2f, Color.BLACK) }
        val began = SystemClock.elapsedRealtime()
        var shown = -1
        while (isActive) {
            val t = SystemClock.elapsedRealtime() - began
            val n = (t / 6000).toInt()
            val line = if (spoken.isNotEmpty() && t % 6000 < 4500) index!!.text(spoken[(n * 37 + 5) % spoken.size]) else null
            if (line != null && n != shown) { shown = n; Log.i(TAG, "DEMO shows: $line") }
            val s = surface
            if (s != null && s.isValid) try {
                val c: Canvas = s.lockHardwareCanvas()
                try {
                    c.scale(c.width / 1920f, c.height / 1080f)
                    c.drawRect(0f, 0f, 1920f, 1080f, sky)
                    for (i in 0..7) c.drawCircle(i * 280f + 40f * sin(t / 3000f + i), 1180f, 420f, hills)
                    if (line != null) c.drawText(line, 960f, 930f, text)
                } finally { s.unlockCanvasAndPost(c) }
            } catch (_: IllegalStateException) { } catch (_: IllegalArgumentException) { }
            delay(33)
        }
    }

    override fun surfaceLost() { surface = null }
    override fun stop() { job?.cancel(); job = null }
    override fun enterPasscode(code: String) { state.value = LinkState.Passcode(true) }
}
