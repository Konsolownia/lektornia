package pl.lektornia.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.util.Locale

enum class Look { PRIMARY, QUIET, DANGER }

@Composable
fun AppButton(
    text: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    look: Look = Look.PRIMARY, icon: ImageVector? = null, enabled: Boolean = true,
) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.975f else 1f, tween(90), label = "press")
    val ground by animateColorAsState(
        when {
            !enabled -> Palette.Raised
            look == Look.PRIMARY -> if (pressed) Color(0xFFA81A6D) else Palette.Accent
            else -> if (pressed) Palette.Line else Palette.Raised
        }, tween(90), label = "ground",
    )
    val ink = when { !enabled -> Palette.Muted; look == Look.DANGER -> Palette.Danger; else -> Color.White }
    Row(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }.clip(Corner.Control).background(ground)
            .clickable(touch, null, enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 12.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(20.dp), ink); Spacer(Modifier.width(10.dp)) }
        // One line always: a label that does not fit gets smaller instead of breaking in the middle of a word.
        Text(text, style = Type.Strong, color = ink, textAlign = TextAlign.Center, maxLines = 1, autoSize = TextAutoSize.StepBased(11.sp, Type.Strong.fontSize, 0.5.sp))
    }
}

@Composable
fun IconAction(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, ground: Color = Color.Transparent, tint: Color = Palette.Ink) {
    Box(
        modifier.size(48.dp).clip(CircleShape).background(ground).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        Alignment.Center,
    ) { Icon(icon, null, Modifier.size(22.dp), tint) }
}

/** Pack banners are all 460 x 215. */
const val BANNER = 460f / 215f

@Composable
fun Banner(url: String?, name: String, modifier: Modifier = Modifier) {
    Box(modifier.background(Palette.Raised), Alignment.Center) {
        if (url == null) Text(name, Modifier.padding(12.dp), Palette.Muted, style = Type.Strong, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        else AsyncImage(url, name, Modifier.fillMaxWidth().fillMaxHeight(), contentScale = ContentScale.Crop)
    }
}

@Composable
fun Section(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier) {
        Text(title, Modifier.padding(bottom = 10.dp).semantics { heading() }, style = Type.Heading)
        content()
    }
}

/** Rows that belong together on one panel. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(Corner.Panel).background(Palette.Surface).padding(vertical = 6.dp), content = content)

@Composable
fun SwitchRow(title: String, text: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 16.dp)) {
            Text(title, style = Type.Strong)
            if (text != null) Text(text, color = Palette.Muted, style = Type.Small)
        }
        Switch(
            on, null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Palette.Accent, checkedThumbColor = Color.White,
                uncheckedTrackColor = Palette.Raised, uncheckedThumbColor = Palette.Muted, uncheckedBorderColor = Palette.Line,
            ),
        )
    }
}

@Composable
fun SliderRow(title: String, value: Float, shown: String, range: ClosedFloatingPointRange<Float>, steps: Int, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Row {
            Text(title, Modifier.weight(1f), style = Type.Strong)
            Text(shown, color = Palette.Muted, style = Type.Strong)
        }
        Slider(
            value, onChange, Modifier.semantics { contentDescription = title }, valueRange = range, steps = steps,
            colors = SliderDefaults.colors(
                thumbColor = Color.White, activeTrackColor = Palette.Accent, inactiveTrackColor = Palette.Raised,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent,
            ),
        )
    }
}

@Composable
fun LinkRow(title: String, text: String? = null, icon: ImageVector? = null, tint: Color = Palette.Ink, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint); Spacer(Modifier.width(14.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, color = tint, style = Type.Strong)
            if (text != null) Text(text, color = Palette.Muted, style = Type.Small)
        }
        Icon(Icons.Next, null, Modifier.size(20.dp), Palette.Muted)
    }
}

/** A segmented choice between a few short options. */
@Composable
fun <T> ChoiceRow(title: String, options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) {
        Text(title, style = Type.Strong)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().clip(Corner.Control).background(Palette.Raised).padding(4.dp)) {
            for ((value, label) in options) {
                val on = value == chosen
                Box(
                    Modifier.weight(1f).clip(Corner.Picture).background(if (on) Palette.Accent else Color.Transparent)
                        .clickable(role = Role.RadioButton) { onChoose(value) }.heightIn(min = 44.dp),
                    Alignment.Center,
                ) { Text(label, color = if (on) Color.White else Palette.Muted, style = Type.Strong) }
            }
        }
    }
}

@Composable
fun ProgressLine(share: Float, modifier: Modifier = Modifier) {
    val shown by animateFloatAsState(share, tween(500, easing = LinearEasing), label = "progress")
    Canvas(modifier.fillMaxWidth().height(6.dp).semantics { contentDescription = "${(share * 100).toInt()} procent" }) {
        val r = CornerRadius(size.height / 2)
        drawRoundRect(Palette.Line, cornerRadius = r)
        drawRoundRect(Palette.Accent, size = Size(maxOf(size.width * shown, size.height), size.height), cornerRadius = r)
    }
}

/** The app's sign: a subtitle turning into a voice. Moves only while the narrator speaks. */
@Composable
fun VoiceMark(speaking: Boolean, modifier: Modifier = Modifier, color: Color = Color.White) {
    val beat = if (speaking) rememberInfiniteTransition(label = "voice").animateFloat(
        0f, 1f, infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse), label = "beat",
    ).value else 0.5f
    Canvas(modifier.size(22.dp)) {
        val rest = floatArrayOf(0.30f, 0.62f, 1f, 0.55f, 0.34f)
        val w = size.width / 9f
        rest.forEachIndexed { i, h ->
            val lively = if (speaking) h * (0.55f + 0.45f * if (i % 2 == 0) beat else 1f - beat) else h
            val tall = maxOf(size.height * lively, w)
            drawRoundRect(color, Offset(i * 2 * w, (size.height - tall) / 2), Size(w, tall), CornerRadius(w / 2))
        }
    }
}

fun sizeText(bytes: Long): String = when {
    bytes >= 1_000_000_000 -> String.format(Locale.forLanguageTag("pl"), "%.1f GB", bytes / 1e9)
    else -> "${maxOf(bytes / 1_000_000, 1)} MB"
}

/** 1 lektor, 2 lektorów: picks the form Polish needs for [n]. */
fun plural(n: Int, one: String, few: String, many: String): String = when {
    n == 1 -> one
    n % 10 in 2..4 && n % 100 !in 12..14 -> few
    else -> many
}
