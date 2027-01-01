package pl.lektornia.app.dub

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.LoudnessEnhancer
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import pl.lektornia.app.Options
import pl.lektornia.app.TAG
import java.io.FileDescriptor
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.log10

class Clip(val fd: FileDescriptor, val offset: Long, val size: Long, val text: String)

/** Plays clips one after another on its own thread and lowers other apps while it speaks. */
class Narrator(
    context: Context,
    private val options: () -> Options,
    /** The line that starts now, or null when the narrator falls silent. */
    private val onLine: (String?) -> Unit,
) {
    private val audio = context.getSystemService(AudioManager::class.java)
    private val thread = HandlerThread("narrator").apply { start() }
    private val handler = Handler(thread.looper)
    private val queue = ArrayDeque<Clip>()
    private var player: MediaPlayer? = null
    private var boost: LoudnessEnhancer? = null
    private var focused = false

    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ }, handler)
        .build()
    private val releaseFocus = Runnable {
        if (focused) audio.abandonAudioFocusRequest(focus)
        focused = false
    }

    fun say(clip: Clip) = handler.post {
        // In a fast exchange an old line is worth less than the newest one.
        while (queue.size >= MAX_WAITING) queue.removeFirst()
        queue += clip
        if (player == null) next()
    }

    fun skip() = handler.post { next() }

    fun silence() = handler.post {
        queue.clear()
        next()
    }

    /** Like [silence], but returns only when the current file is no longer read. */
    fun silenceNow() {
        val done = CountDownLatch(1)
        if (handler.post { queue.clear(); next(); done.countDown() }) done.await(1, TimeUnit.SECONDS)
    }

    fun release() {
        handler.post {
            queue.clear()
            stopPlayer()
            handler.removeCallbacks(releaseFocus)
            releaseFocus.run()
            thread.quitSafely()
        }
    }

    private fun next() {
        stopPlayer()
        val clip = queue.removeFirstOrNull() ?: run {
            onLine(null)
            handler.removeCallbacks(releaseFocus)
            handler.postDelayed(releaseFocus, 400)
            return
        }
        val o = options()
        handler.removeCallbacks(releaseFocus)
        if (!focused) {
            focused = audio.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
        val p = MediaPlayer()
        player = p
        try {
            p.setAudioAttributes(attributes)
            p.setDataSource(clip.fd, clip.offset, clip.size)
            p.setOnCompletionListener { next() }
            p.setOnErrorListener { _, what, extra -> Log.w(TAG, "Clip failed: $what/$extra"); next(); true }
            p.prepare()
            applyVolume(p, o.voiceVolume)
            val speed = if (queue.isEmpty()) o.voiceSpeed else maxOf(o.voiceSpeed, CATCH_UP)
            if (speed != 1f) p.playbackParams = PlaybackParams().setSpeed(speed)
            p.start()
            onLine(clip.text)
        } catch (e: Exception) {
            Log.w(TAG, "Cannot play clip", e)
            handler.post { next() }
        }
    }

    private fun applyVolume(p: MediaPlayer, percent: Int) {
        val v = percent.coerceAtMost(100) / 100f
        p.setVolume(v, v)
        if (percent > 100) boost = try {
            LoudnessEnhancer(p.audioSessionId).apply {
                setTargetGain((2000 * log10(percent / 100.0)).toInt())
                enabled = true
            }
        } catch (_: RuntimeException) { null } // Not every device offers the effect.
    }

    private fun stopPlayer() {
        boost?.release()
        boost = null
        player?.release()
        player = null
    }

    private companion object {
        const val MAX_WAITING = 2
        /** Speed while another line is already waiting. */
        const val CATCH_UP = 1.2f
    }
}

fun playSound(context: Context, resource: Int) {
    MediaPlayer.create(context, resource)?.apply {
        setOnCompletionListener { it.release() }
        start()
    }
}
