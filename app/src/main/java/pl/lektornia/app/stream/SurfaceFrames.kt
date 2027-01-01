package pl.lektornia.app.stream

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.SurfaceView
import kotlinx.coroutines.suspendCancellableCoroutine
import pl.lektornia.app.core.Box
import pl.lektornia.app.dub.Frame
import pl.lektornia.app.dub.FrameSource
import kotlin.coroutines.resume

/** Takes pictures straight from the video, so nothing drawn over it gets in the way and no screen sharing is needed. */
class SurfaceFrames(private val view: SurfaceView, private val ready: () -> Boolean) : FrameSource {
    // The system scales the video to this size, whatever resolution the console settled on.
    private val bitmap = Bitmap.createBitmap(1920, 1080, Bitmap.Config.ARGB_8888)
    private val frame = Frame(bitmap, Box(0f, 0f, 1920f, 1080f))
    private val handler = Handler(Looper.getMainLooper())

    override suspend fun next(): Frame? {
        if (!ready()) return null
        val ok = suspendCancellableCoroutine { c ->
            handler.post {
                try {
                    if (!view.holder.surface.isValid) c.resume(false)
                    else PixelCopy.request(view, bitmap, { c.resume(it == PixelCopy.SUCCESS) }, handler)
                } catch (_: IllegalArgumentException) {
                    c.resume(false) // The surface went away in between.
                }
            }
        }
        return if (ok) frame else null
    }
}
