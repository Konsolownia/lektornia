package pl.lektornia.app.camera

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.util.Size
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import java.util.concurrent.Executors
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import pl.lektornia.app.App
import pl.lektornia.app.TAG
import pl.lektornia.app.core.Box as Area
import pl.lektornia.app.dub.DubState
import pl.lektornia.app.dub.Dubber
import pl.lektornia.app.dub.Voice
import pl.lektornia.app.ui.ActionTile
import pl.lektornia.app.ui.AppButton
import pl.lektornia.app.ui.AreaFrame
import pl.lektornia.app.ui.AreaPanel
import pl.lektornia.app.ui.Caption
import pl.lektornia.app.ui.Corner
import pl.lektornia.app.ui.DarkScreen
import pl.lektornia.app.ui.Icons
import pl.lektornia.app.ui.LektorniaTheme
import pl.lektornia.app.ui.Look
import pl.lektornia.app.ui.NarratorPill
import pl.lektornia.app.ui.Palette
import pl.lektornia.app.ui.Type
import pl.lektornia.app.ui.VoiceCard
import pl.lektornia.app.ui.startArea

/** Reads the subtitles of whatever plays on the TV in front of the phone. */
class CameraActivity : ComponentActivity() {
    private val app get() = application as App
    private val frames = CameraFrames { @Suppress("DEPRECATION") camera.cameraInfo?.getSensorRotationDegrees(windowManager.defaultDisplay.rotation) }
    private val analysis = Executors.newSingleThreadExecutor()
    private lateinit var dubber: Dubber
    private lateinit var camera: LifecycleCameraController
    private var reading: Job? = null
    private var allowed by mutableStateOf(false)
    private var refused by mutableStateOf(false)
    private var broken by mutableStateOf(false)
    private val ask = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) begin() else refused = true
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        volumeControlStream = AudioManager.STREAM_MUSIC
        dubber = Dubber(this, lifecycleScope, frames)

        val wide = AspectRatioStrategy(AspectRatio.RATIO_16_9, AspectRatioStrategy.FALLBACK_RULE_AUTO)
        camera = LifecycleCameraController(this).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
            previewResolutionSelector = ResolutionSelector.Builder().setAspectRatioStrategy(wide).build()
            imageAnalysisResolutionSelector = ResolutionSelector.Builder().setAspectRatioStrategy(wide)
                .setResolutionStrategy(ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
            imageAnalysisOutputImageFormat = ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888
            imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
            setImageAnalysisAnalyzer(analysis, frames)
            initializationFuture.addListener({
                broken = runCatching { initializationFuture.get(); !hasCamera(CameraSelector.DEFAULT_BACK_CAMERA) }
                    .onFailure { Log.w(TAG, "No camera", it) }.getOrDefault(true)
            }, mainExecutor)
        }
        setContent { LektorniaTheme { Screen() } }
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) begin() else ask.launch(Manifest.permission.CAMERA)
    }

    private fun begin() {
        if (allowed) return
        allowed = true
        refused = false
        camera.bindToLifecycle(this)
    }

    override fun onStart() {
        super.onStart()
        app.consoles.watch() // The console may tell which game is running.
        reading = dubber.start()
        if (checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) begin()
    }

    override fun onStop() {
        super.onStop()
        reading?.cancel()
        app.consoles.unwatch()
    }

    override fun onDestroy() {
        dubber.release()
        analysis.shutdown()
        super.onDestroy()
    }

    @Composable
    private fun Screen() {
        val voice by app.picker.voice.collectAsStateWithLifecycle()
        val dub by dubber.state.collectAsStateWithLifecycle()
        val line by dubber.line.collectAsStateWithLifecycle()
        var menu by remember { mutableStateOf(false) }
        var choosing by remember { mutableStateOf(false) }
        var editing by remember { mutableStateOf(false) }
        var dark by remember { mutableStateOf(false) }
        var hint by remember { mutableStateOf(true) }
        LaunchedEffect(line) { if (line != null) hint = false }
        LaunchedEffect(allowed) { if (allowed) { delay(12_000); hint = false } }
        BackHandler(menu || editing) { if (editing) editing = false else menu = false }

        Box(Modifier.fillMaxSize().background(Color.Black), Alignment.Center) {
            if (refused) { Refused(); return@Box }
            if (broken) { Broken(); return@Box }
            Box(Modifier.aspectRatio(16f / 9f, matchHeightConstraintsFirst = true)) {
                if (allowed) AndroidView({
                    PreviewView(it).apply {
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
                        controller = camera
                    }
                }, Modifier.fillMaxSize())
                val pack = (voice as? Voice.Ready)?.pack
                if (editing && pack != null) {
                    var area by remember { mutableStateOf(startArea(app, dubber, pack.id)) }
                    Box(Modifier.fillMaxSize(1 - 2 * GUIDE_INSET).align(Alignment.Center)) { AreaFrame(area) { area = it } }
                    // The panel keeps away from the frame.
                    val low = (area.top + area.bottom) / 2 > 0.5f
                    AreaPanel(
                        dubber, area, Modifier.align(if (low) Alignment.TopCenter else Alignment.BottomCenter).padding(16.dp), wide = true,
                        onSave = { app.settings.setRegion(pack.id, area); editing = false },
                        onReset = { app.settings.setRegion(pack.id, null); editing = false },
                        onClose = { editing = false },
                    )
                } else {
                    Corners(GUIDE_INSET)
                    val spoken = line
                    if (spoken != null) Caption(spoken, Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
                    else if (hint && !menu) Caption("Ustaw cały ekran telewizora w\u00A0ramce. Uszczypnij, aby przybliżyć, dotknij, aby ustawić ostrość.", Modifier.align(Alignment.TopCenter).padding(top = 64.dp))
                }
            }
            if (!editing) {
                if (menu) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { menu = false } })
                else Box(Modifier.align(Alignment.TopCenter).padding(top = 10.dp)) { NarratorPill(voice, dub, line != null) { menu = true } }
                AnimatedVisibility(menu, Modifier.align(Alignment.TopCenter), fadeIn(tween(120)), fadeOut(tween(100))) {
                    Column(
                        Modifier.padding(12.dp).widthIn(max = 680.dp).fillMaxWidth().clip(Corner.Panel).background(Palette.Surface)
                            .pointerInput(Unit) { detectTapGestures { } }.padding(18.dp),
                    ) {
                        VoiceCard(app, voice, dub, choosing) { choosing = it }
                        Spacer(Modifier.height(16.dp))
                        val works = dub == DubState.LISTENING || dub == DubState.PAUSED
                        val paused = dub == DubState.PAUSED
                        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                            val cell = Modifier.weight(1f)
                            ActionTile(if (paused) Icons.Resume else Icons.Pause, if (paused) "Wznów" else "Wstrzymaj", { dubber.setPaused(!paused) }, cell, enabled = works)
                            ActionTile(Icons.Skip, "Pomiń zdanie", { dubber.skip(); menu = false }, cell, enabled = works)
                            ActionTile(Icons.Area, "Obszar napisów", { editing = true; menu = false }, cell, enabled = works)
                            ActionTile(Icons.Moon, "Wygaś ekran", { dark = true; menu = false }, cell)
                            ActionTile(Icons.Power, "Zakończ", ::finish, cell, tint = Palette.Danger)
                        }
                    }
                }
            }
            if (dark) DarkScreen { dark = false }
        }
    }

    @Composable
    private fun Refused() = Notice("Kamera jest zablokowana", "Bez niej telefon nie zobaczy napisów na telewizorze. Zezwól na aparat w\u00A0ustawieniach aplikacji.") {
        AppButton("Otwórz ustawienia", {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
        }, it)
    }

    @Composable
    private fun Broken() = Notice("Nie mogę uruchomić aparatu", "Zamknij inne aplikacje, które z\u00A0niego korzystają, i\u00A0spróbuj ponownie.") {
        AppButton("Spróbuj ponownie", ::recreate, it)
    }

    @Composable
    private fun Notice(title: String, text: String, action: @Composable (Modifier) -> Unit) = Box(Modifier.fillMaxSize().background(Palette.Ground), Alignment.Center) {
        Column(Modifier.widthIn(max = 460.dp).padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = Type.Title, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            Text(text, color = Palette.Muted, textAlign = TextAlign.Center)
            Spacer(Modifier.height(24.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
                AppButton("Wróć", ::finish, Modifier.weight(1f), Look.QUIET)
                action(Modifier.weight(1f))
            }
        }
    }
}

/** Corner marks that show where the TV belongs. */
@Composable
fun Corners(inset: Float) = Canvas(Modifier.fillMaxSize()) {
    val x0 = size.width * inset; val x1 = size.width - x0
    val y0 = size.height * inset; val y1 = size.height - y0
    val arm = size.height * 0.11f
    val path = Path().apply {
        moveTo(x0, y0 + arm); lineTo(x0, y0); lineTo(x0 + arm, y0)
        moveTo(x1 - arm, y0); lineTo(x1, y0); lineTo(x1, y0 + arm)
        moveTo(x1, y1 - arm); lineTo(x1, y1); lineTo(x1 - arm, y1)
        moveTo(x0 + arm, y1); lineTo(x0, y1); lineTo(x0, y1 - arm)
    }
    drawPath(path, Palette.AccentText, style = Stroke(4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}
