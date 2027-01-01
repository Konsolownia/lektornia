package pl.lektornia.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.lektornia.app.R

object Palette {
    val Ground = Color(0xFF131113)
    val Surface = Color(0xFF1E1A1D)
    val Raised = Color(0xFF2C272A)
    val Line = Color(0xFF3B3539)
    val Ink = Color(0xFFF8F3F5)
    val Muted = Color(0xFFB0A6AB)
    val Accent = Color(0xFFCB2285)
    /** The accent for text and thin strokes: the plain one is too dark to read on [Ground]. */
    val AccentText = Color(0xFFFF8AC6)
    val Danger = Color(0xFFFF9A8F)
}

/** The only three corner sizes in the app: pictures, controls, panels. */
object Corner {
    val Picture = RoundedCornerShape(12.dp)
    val Control = RoundedCornerShape(16.dp)
    val Panel = RoundedCornerShape(24.dp)
}

private val Nunito = FontFamily(
    Font(R.font.nunito_regular, FontWeight.Normal),
    Font(R.font.nunito_semibold, FontWeight.SemiBold),
    Font(R.font.nunito_bold, FontWeight.Bold),
)

object Type {
    val Display = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 37.sp, letterSpacing = (-0.5).sp)
    val Title = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp)
    val Heading = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Bold, fontSize = 17.sp, lineHeight = 23.sp)
    val Body = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp)
    val Strong = Body.copy(fontWeight = FontWeight.SemiBold)
    val Small = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp)
    val Tab = TextStyle(fontFamily = Nunito, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp)
}

@Composable
fun LektorniaTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = Palette.Accent, onPrimary = Color.White,
            secondaryContainer = Palette.Raised, onSecondaryContainer = Palette.Ink,
            background = Palette.Ground, onBackground = Palette.Ink,
            surface = Palette.Ground, onSurface = Palette.Ink, onSurfaceVariant = Palette.Muted,
            surfaceContainerLow = Palette.Surface, surfaceContainer = Palette.Surface, surfaceContainerHigh = Palette.Raised,
            surfaceContainerHighest = Palette.Raised, outline = Palette.Line, outlineVariant = Palette.Line, error = Palette.Danger,
        ),
        typography = Typography(bodyLarge = Type.Body, bodyMedium = Type.Small, titleLarge = Type.Title, labelLarge = Type.Strong, labelMedium = Type.Tab),
    ) {
        CompositionLocalProvider(LocalContentColor provides Palette.Ink, LocalTextStyle provides Type.Body, content = content)
    }
}
