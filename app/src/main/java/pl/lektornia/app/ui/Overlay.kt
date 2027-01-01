package pl.lektornia.app.ui

import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import pl.lektornia.app.App
import pl.lektornia.app.core.Box as Area
import pl.lektornia.app.dub.DubState
import pl.lektornia.app.dub.Dubber
import pl.lektornia.app.dub.Voice

/** What the narrator is doing, in the words of the person playing. */
fun narratorText(voice: Voice, state: DubState): String = when (voice) {
    is Voice.NotDownloaded -> "Lektor nie jest pobrany"
    is Voice.NoneForGame -> "Nie ma lektora do tej gry"
    Voice.NothingChosen -> "Nie masz jeszcze lektora"
    is Voice.Ready -> when (state) {
        DubState.PAUSED -> "Lektor wstrzymany"
        DubState.BROKEN_PACK -> "Plik lektora jest uszkodzony, pobierz go jeszcze raz"
        DubState.LISTENING -> "Lektor czyta napisy"
        else -> "Wczytuję lektora"
    }
}

/** The one control that is always on the picture. It moves while the narrator speaks. */
@Composable
fun NarratorPill(voice: Voice, state: DubState, speaking: Boolean, onClick: () -> Unit) {
    val asleep = voice !is Voice.Ready || state == DubState.PAUSED || state == DubState.BROKEN_PACK
    Box(
        Modifier.size(64.dp, 48.dp).clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "Menu. ${narratorText(voice, state)}" },
        Alignment.Center,
    ) {
        Box(Modifier.size(56.dp, 32.dp).clip(CircleShape).background(if (asleep) Color(0xB32C272A) else Palette.Accent.copy(alpha = if (speaking) 1f else 0.72f)), Alignment.Center) {
            VoiceMark(speaking, Modifier.size(18.dp), if (asleep) Palette.Muted else Color.White)
        }
    }
}

@Composable
fun ActionTile(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, on: Boolean = false, tint: Color = Palette.Ink, enabled: Boolean = true) {
    Column(
        modifier.clip(Corner.Control).background(if (on) Palette.Accent else Palette.Raised).clickable(enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 72.dp).padding(horizontal = 6.dp, vertical = 10.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        val ink = when { !enabled -> Palette.Muted.copy(alpha = 0.5f); on -> Color.White; else -> tint }
        Icon(icon, null, Modifier.size(22.dp), ink)
        Spacer(Modifier.height(6.dp))
        Text(label, color = ink, style = Type.Tab, textAlign = TextAlign.Center, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, Type.Tab.fontSize, 0.5.sp))
    }
}

/** The sentence being spoken. */
@Composable
fun Caption(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.widthIn(max = 620.dp).clip(Corner.Picture).background(Color(0xCC131113)).padding(horizontal = 16.dp, vertical = 8.dp),
    style = Type.Strong, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis,
)

/** The voice in use, and the way to get or change one. */
@Composable
fun VoiceCard(app: App, voice: Voice, state: DubState, choosing: Boolean, onChoosing: (Boolean) -> Unit) {
    val installed by app.packs.installed.collectAsStateWithLifecycle()
    val progress by app.packs.progress.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically) {
        val cover = when (voice) { is Voice.Ready -> voice.pack.cover; is Voice.NotDownloaded -> voice.pack.cover; else -> null }
        if (cover != null) { Banner(cover, "", Modifier.width(108.dp).aspectRatio(BANNER).clip(Corner.Picture)); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(
                when (voice) { is Voice.Ready -> voice.pack.name; is Voice.NotDownloaded -> voice.pack.name; else -> voice.game ?: "Lektor" },
                style = Type.Heading, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            val p = (voice as? Voice.NotDownloaded)?.let { progress[it.pack.id] }
            if (p != null) { Spacer(Modifier.height(6.dp)); PackProgressView(p) }
            else Text(narratorText(voice, state), color = Palette.Muted, style = Type.Small)
        }
        if (voice is Voice.NotDownloaded && progress[voice.pack.id] == null) {
            Spacer(Modifier.width(12.dp))
            AppButton("Pobierz, ${sizeText(voice.pack.size)}", { app.packs.download(voice.pack) })
        }
        val others = installed.filter { it.id != (voice as? Voice.Ready)?.pack?.id }
        if (others.isNotEmpty()) {
            Spacer(Modifier.width(12.dp))
            AppButton(if (choosing) "Zamknij listę" else "Zmień lektora", { onChoosing(!choosing) }, look = Look.QUIET)
        }
    }
    if (choosing) {
        Spacer(Modifier.height(14.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(0.dp)) {
            items(installed.sortedByDescending { it.usedAt }, { it.id }) { p ->
                Banner(p.cover, p.name, Modifier.width(150.dp).aspectRatio(BANNER).clip(Corner.Picture).clickable { app.picker.choose(p.id); onChoosing(false) })
            }
        }
    }
}

/** A frame the user puts around the subtitles. Fills exactly the game picture. */
@Composable
fun AreaFrame(area: Area, onChange: (Area) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val reach = with(androidx.compose.ui.platform.LocalDensity.current) { 36.dp.toPx() }
        val now by rememberUpdatedState(area)
        Canvas(
            Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .semantics { contentDescription = "Ramka na napisy. Przeciągnij róg albo całą ramkę." }
                .pointerInput(w, h) {
                    var left = false; var right = false; var top = false; var bottom = false
                    detectDragGestures(onDragStart = { p ->
                        val a = now
                        val x0 = a.left * w; val x1 = a.right * w; val y0 = a.top * h; val y1 = a.bottom * h
                        val inReach = p.x in x0 - reach..x1 + reach && p.y in y0 - reach..y1 + reach
                        // The nearer edge of each pair moves; away from all edges the whole frame does.
                        left = inReach && p.x < x0 + reach && p.x - x0 <= x1 - p.x
                        right = inReach && !left && p.x > x1 - reach
                        top = inReach && p.y < y0 + reach * 0.6f && p.y - y0 <= y1 - p.y
                        bottom = inReach && !top && p.y > y1 - reach * 0.6f
                        if (inReach && !left && !right && !top && !bottom) { left = true; right = true; top = true; bottom = true }
                    }) { change, d ->
                        change.consume()
                        val a = now
                        var dx = d.x / w; var dy = d.y / h
                        if (left && right) dx = dx.coerceIn(-a.left, 1 - a.right)
                        if (top && bottom) dy = dy.coerceIn(-a.top, 1 - a.bottom)
                        onChange(Area(
                            if (left) (a.left + dx).coerceIn(0f, if (right) 1f else a.right - MIN_W) else a.left,
                            if (top) (a.top + dy).coerceIn(0f, if (bottom) 1f else a.bottom - MIN_H) else a.top,
                            if (right) (a.right + dx).coerceIn(if (left) 0f else a.left + MIN_W, 1f) else a.right,
                            if (bottom) (a.bottom + dy).coerceIn(if (top) 0f else a.top + MIN_H, 1f) else a.bottom,
                        ))
                    }
                },
        ) {
            drawRect(Color(0xA6000000))
            val at = Offset(area.left * w, area.top * h)
            val size = Size(area.width * w, area.height * h)
            drawRect(Color.Black, at, size, blendMode = BlendMode.Clear)
            drawRect(Palette.Accent, at, size, style = Stroke(2.dp.toPx()))
            for (c in listOf(at, at + Offset(size.width, 0f), at + Offset(0f, size.height), at + Offset(size.width, size.height))) {
                drawCircle(Color.White, 9.dp.toPx(), c)
                drawCircle(Palette.Accent, 6.dp.toPx(), c)
            }
        }
    }
}

/** Explains the frame, shows what is read inside it, and saves it. While it is on the screen nothing is spoken. */
@Composable
fun AreaPanel(dubber: Dubber, area: Area, modifier: Modifier = Modifier, wide: Boolean = false, onSave: () -> Unit, onReset: () -> Unit, onClose: () -> Unit) {
    val seen by dubber.seen.collectAsStateWithLifecycle()
    LaunchedEffect(area) { dubber.trial = area }
    DisposableEffect(Unit) { onDispose { dubber.trial = null } }
    Column(modifier.fillMaxWidth().clip(Corner.Panel).background(Palette.Surface).padding(18.dp)) {
        Text("Obejmij ramką napisy gry", style = Type.Heading)
        Text(
            if (seen.isBlank()) "Na razie nie widzę w\u00A0niej tekstu." else "Widzę: ${seen.replace('\n', ' ')}",
            color = if (seen.isBlank()) Palette.Muted else Palette.AccentText, style = Type.Small, maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(14.dp))
        // Beside the picture there is room for a second row; over the picture (camera) there is not.
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
            if (wide) AppButton("Przywróć domyślny", onReset, Modifier.weight(1.4f), Look.QUIET)
            AppButton("Anuluj", onClose, Modifier.weight(1f), Look.QUIET)
            AppButton("Zapisz", onSave, Modifier.weight(1f))
        }
        if (!wide) {
            Spacer(Modifier.height(8.dp))
            AppButton("Przywróć domyślny obszar", onReset, Modifier.fillMaxWidth(), Look.QUIET)
        }
    }
}

/**
 * A black screen at the lowest brightness: on an OLED phone the pixels are then off, while the picture keeps coming.
 * The power button would stop the app from seeing the game, so the hint says to leave it alone.
 */
@Composable
fun ComponentActivity.DarkScreen(onWake: () -> Unit) {
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(4_000); hint = false }
    DisposableEffect(Unit) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val before = ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(WindowInsetsCompat.Type.statusBars()) ?: true
        fun brightness(v: Float) { window.attributes = window.attributes.apply { screenBrightness = v } }
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        brightness(0.01f)
        onDispose {
            if (before) bars.show(WindowInsetsCompat.Type.systemBars())
            brightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE)
        }
    }
    BackHandler { onWake() }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(null, null, onClick = onWake).semantics { contentDescription = "Włącz ekran" }, Alignment.Center) {
        if (hint) Text("Lektor czyta dalej.\nDotknij, żeby włączyć ekran.\nNie używaj przycisku zasilania.", color = Palette.Muted, textAlign = TextAlign.Center)
    }
}

/** The reading area to start from when the user wants to move it. */
fun startArea(app: App, dubber: Dubber, packId: String): Area =
    app.settings.region(packId) ?: dubber.area.value.firstOrNull()?.box ?: Area(0.2f, 0.72f, 0.8f, 0.92f)

private const val MIN_W = 0.12f
private const val MIN_H = 0.05f
