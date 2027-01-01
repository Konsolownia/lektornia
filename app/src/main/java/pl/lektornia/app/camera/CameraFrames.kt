package pl.lektornia.app.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.lektornia.app.DebugHooks
import pl.lektornia.app.core.Box
import pl.lektornia.app.dub.Frame
import pl.lektornia.app.dub.FrameSource

/** Room left between the edge of the camera picture and the guide corners. */
const val GUIDE_INSET = 0.05f

/** Hands out camera pictures one at a time, and copies only those that will be read. */
class CameraFrames(
    /**
     * How far to turn a picture so that it stands as the preview shows it; null before the camera runs.
     * The value CameraX attaches to a picture follows the tilt of the phone, which is wrong in a stand or on a table.
     */
    private val turn: () -> Int?,
) : FrameSource, ImageAnalysis.Analyzer {
    @Volatile private var wanted: CompletableDeferred<Bitmap>? = null
    private var last: Bitmap? = null

    /** A hand-held phone never lines up exactly with the TV. */
    override val slack = 0.05f

    override fun analyze(image: ImageProxy) = image.use {
        val w = wanted ?: return@use
        wanted = null
        val b = it.toBitmap()
        DebugHooks.onCameraFrame(b, "${it.width}x${it.height} crop ${it.cropRect} tilt ${it.imageInfo.rotationDegrees}")
        w.complete(b)
    }

    /** Held the other way round, the phone delivers its pictures upside down. */
    private fun upright(b: Bitmap, degrees: Int): Bitmap {
        if (degrees == 0) return b
        val turned = Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(degrees.toFloat()) }, false)
        b.recycle()
        return turned
    }

    override suspend fun next(): Frame? {
        last?.recycle()
        last = null
        val w = CompletableDeferred<Bitmap>()
        wanted = w
        val taken = withTimeoutOrNull(1_000) { w.await() } ?: return null
        val b = upright(taken, withContext(Dispatchers.Main) { turn() } ?: return null)
        last = b
        // The preview is 16:9. Should the camera only offer a taller picture, its middle is what the preview shows.
        val h = minOf(b.height.toFloat(), b.width * 9f / 16f)
        val w16 = h * 16f / 9f
        val x = (b.width - w16) / 2
        val y = (b.height - h) / 2
        return Frame(b, Box(x + w16 * GUIDE_INSET, y + h * GUIDE_INSET, x + w16 * (1 - GUIDE_INSET), y + h * (1 - GUIDE_INSET)))
    }
}
