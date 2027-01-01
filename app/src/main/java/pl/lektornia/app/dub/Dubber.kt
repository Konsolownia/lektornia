package pl.lektornia.app.dub

import android.content.Context
import android.graphics.Bitmap
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.google.mlkit.common.MlKitException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.lektornia.app.App
import pl.lektornia.app.BuildConfig
import pl.lektornia.app.R
import pl.lektornia.app.TAG
import pl.lektornia.app.core.Box
import pl.lektornia.app.core.Layout
import pl.lektornia.app.core.LineIndex
import pl.lektornia.app.core.PackFile
import pl.lektornia.app.core.PackInfo
import pl.lektornia.app.core.Region
import pl.lektornia.app.core.SubtitleTracker
import pl.lektornia.app.packs.InstalledPack
import java.io.FileInputStream
import java.io.IOException

/** One picture to read. [game] is where the game picture sits in [bitmap], in pixels. */
class Frame(val bitmap: Bitmap, val game: Box)

interface FrameSource {
    /** The newest picture, or null when there is none yet. Valid until the next call. */
    suspend fun next(): Frame?
    /** Extra room around the reading area, for pictures that cannot be aligned exactly. */
    val slack: Float get() = 0f
}

enum class DubState { OFF, LOADING, LISTENING, PAUSED, BROKEN_PACK }

/** Reads subtitles from a [FrameSource] and speaks the matching lines of the chosen pack. */
class Dubber(private val context: Context, private val scope: CoroutineScope, private val source: FrameSource) {
    private val app = context.applicationContext as App

    private val _state = MutableStateFlow(DubState.OFF)
    val state: StateFlow<DubState> = _state
    private val _line = MutableStateFlow<String?>(null)
    /** The line being spoken now. */
    val line: StateFlow<String?> = _line
    private val _area = MutableStateFlow<List<Region>>(emptyList())
    /** Where the current pack expects subtitles. */
    val area: StateFlow<List<Region>> = _area
    private val _seen = MutableStateFlow("")
    /** The text read last, to check the reading area while it is being moved. */
    val seen: StateFlow<String> = _seen

    private val narrator = Narrator(context, { app.settings.now }) { text -> _line.value = text }
    @Volatile private var paused = false
    /** While set, text is read from here and nothing is spoken. */
    @Volatile var trial: Box? = null

    fun start() = scope.launch {
        app.picker.voice.map { (it as? Voice.Ready)?.pack }.distinctUntilChanged { a, b -> a?.id == b?.id && a?.source == b?.source }
            .collectLatest { pack ->
                narrator.silence()
                _area.value = emptyList()
                if (pack == null) { _state.value = DubState.OFF; return@collectLatest }
                _state.value = DubState.LOADING
                try {
                    val (info, index) = app.packs.load(pack)
                    app.packs.open(pack).use { file ->
                        app.packs.markUsed(pack.id)
                        _state.value = if (paused) DubState.PAUSED else DubState.LISTENING
                        try {
                            withContext(Dispatchers.Default) { read(pack, info, index, file) }
                        } finally {
                            narrator.silenceNow() // It still reads from the file that closes next.
                        }
                    }
                } catch (e: IOException) {
                    Log.w(TAG, "Cannot open ${pack.name}", e)
                    _state.value = DubState.BROKEN_PACK
                }
            }
    }

    fun setPaused(value: Boolean) {
        paused = value
        if (value) narrator.silence()
        if (_state.value == DubState.LISTENING || _state.value == DubState.PAUSED) {
            _state.value = if (value) DubState.PAUSED else DubState.LISTENING
            playSound(context, if (value) R.raw.reader_off else R.raw.reader_on)
        }
    }

    fun skip() = narrator.skip()

    fun release() = narrator.release()

    private suspend fun read(pack: InstalledPack, info: PackInfo, index: LineIndex, file: ParcelFileDescriptor) {
        val channel = FileInputStream(file.fileDescriptor).channel
        val ocr = TextReader()
        val tracker = SubtitleTracker(index, info.forgetFrames)
        var quiet = 0
        try {
            while (currentCoroutineContext().isActive) {
                val began = SystemClock.elapsedRealtime()
                val trial = trial
                val regions = trial?.let { listOf(Region(it)) }
                    ?: app.settings.region(pack.id)?.let { listOf(Region(it)) } ?: info.regions
                if (trial == null) _area.value = regions
                if (paused) { tracker.reset(); delay(200); continue }

                val frame = source.next()
                if (frame == null) { delay(100); continue }
                val lines = regions.flatMap { readRegion(ocr, frame, it) }
                if (trial != null || BuildConfig.DEBUG) _seen.value = lines.joinToString("\n")

                if (trial != null) tracker.reset() else {
                    val found = tracker.onFrame(lines)
                    for (m in found) if (index.hasClip(m.line)) {
                        val at = PackFile.clipDataOffset(channel, index.clipHeaderOffset(m.line))
                        narrator.say(Clip(file.fileDescriptor, at, index.clipSize(m.line).toLong(), index.text(m.line)))
                    }
                    if (BuildConfig.DEBUG && lines.isNotEmpty()) {
                        Log.d(TAG, "${SystemClock.elapsedRealtime() - began} ms $lines -> ${found.map { "${it.score.toInt()} ${index.text(it.line)}" }}")
                    }
                }

                quiet = if (lines.isEmpty()) quiet + 1 else 0
                val pause = if (quiet > QUIET_FRAMES) maxOf(QUIET_INTERVAL, info.captureIntervalMs) else info.captureIntervalMs
                delay((pause - (SystemClock.elapsedRealtime() - began)).coerceAtLeast(20))
            }
        } finally {
            ocr.close()
            _seen.value = ""
        }
    }

    private suspend fun readRegion(ocr: TextReader, frame: Frame, region: Region): List<String> {
        val px = region.box.grown(source.slack).within(frame.game)
        val x = px.left.toInt().coerceIn(0, frame.bitmap.width - 2)
        val y = px.top.toInt().coerceIn(0, frame.bitmap.height - 2)
        val w = px.width.toInt().coerceIn(1, frame.bitmap.width - x)
        val h = px.height.toInt().coerceIn(1, frame.bitmap.height - y)
        if (w < 32 || h < 16) return emptyList()
        // Small subtitles are too thin to read at stream size, so the cut-out is enlarged first.
        val scale = (READ_HEIGHT / frame.game.height).coerceIn(1f, 3f)
        val pieces = try {
            ocr.read(frame.bitmap, x, y, w, h, scale)
        } catch (e: MlKitException) {
            Log.w(TAG, "Text recognition failed", e)
            return emptyList()
        }
        return Layout.rows(pieces, (w * scale).toInt(), if (source.slack > 0f) emptyList() else region.bands)
    }

    private companion object {
        const val READ_HEIGHT = 1620f
        const val QUIET_FRAMES = 12
        const val QUIET_INTERVAL = 500
    }
}
