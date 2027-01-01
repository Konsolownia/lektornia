package pl.lektornia.app

import android.content.Intent
import android.graphics.Bitmap
import kotlinx.coroutines.CoroutineScope
import pl.lektornia.app.stream.VideoLink

/** Does nothing here. The debug build uses it to try the app without a console. */
@Suppress("UNUSED_PARAMETER")
object DebugHooks {
    fun onMain(app: App, intent: Intent?) {}
    fun onCameraFrame(frame: Bitmap, about: String) {}
    fun link(app: App, scope: CoroutineScope): VideoLink? = null
}
