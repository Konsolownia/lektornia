package pl.lektornia.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Who made the app and where to find them. */
@Composable
fun MakerCard(version: String) {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().clip(Corner.Panel).background(Palette.Surface).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Image(Brands.Konsolownia, null, Modifier.size(68.dp))
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Stworzona przez konsolownia.pl", style = Type.Title)
                Text("Lektornia $version", color = Palette.Muted, style = Type.Small)
            }
        }
        Spacer(Modifier.height(20.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            SocialTile(Brands.TikTok, "TikTok", Modifier.weight(1f)) { uri.openUri("https://www.tiktok.com/@rav_konsolownia") }
            SocialTile(Brands.YouTube, "YouTube", Modifier.weight(1f)) { uri.openUri("https://youtube.com/@konsolownia") }
            SocialTile(Brands.Facebook, "Facebook", Modifier.weight(1f)) { uri.openUri("https://www.facebook.com/konsolowniapl/") }
        }
    }
}

@Composable
private fun SocialTile(logo: ImageVector, name: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(Corner.Control).background(Palette.Raised).clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 84.dp).padding(horizontal = 6.dp, vertical = 12.dp),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Image(logo, null, Modifier.size(30.dp))
        Spacer(Modifier.height(8.dp))
        Text(name, style = Type.Tab, maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, Type.Tab.fontSize, 0.5.sp))
    }
}

/** Logos in their own colours. The social ones come from Simple Icons (CC0). */
private object Brands {
    private const val KONSOLOWNIA = 0xFFC9027F
    private const val WHITE = 0xFFFFFFFF

    val Konsolownia = logo(
        288f,
        KONSOLOWNIA to "M0.5 144a143.5 143.5 0 1 0 287.0 0a143.5 143.5 0 1 0 -287.0 0z",
        WHITE to "M103.4 144a40.6 40.6 0 1 0 81.2 0a40.6 40.6 0 1 0 -81.2 0z",
        KONSOLOWNIA to "M123.8 144a20.2 20.2 0 1 0 40.4 0a20.2 20.2 0 1 0 -40.4 0z",
        WHITE to "M161.0 24.9A120.3 120.3 0 0 1 161.0 263.1Q155.0 263.8 155.0 257.8L155.0 250.4Q155.0 244.4 160.9 243.6A101 101 0 0 0 160.9 44.4Q155.0 43.6 155.0 37.6L155.0 30.2Q155.0 24.2 161.0 24.9Z",
        WHITE to "M127.0 263.1A120.3 120.3 0 0 1 127.0 24.9Q133.0 24.2 133.0 30.2L133.0 37.6Q133.0 43.6 127.1 44.4A101 101 0 0 0 127.1 243.6Q133.0 244.4 133.0 250.4L133.0 257.8Q133.0 263.8 127.0 263.1Z",
        WHITE to "M223.4 160.9A81.2 81.2 0 0 1 64.6 160.9Q63.5 155.0 69.5 155.0L77.2 155.0Q83.2 155.0 84.5 160.8A61.8 61.8 0 0 0 203.5 160.8Q204.8 155.0 210.8 155.0L218.5 155.0Q224.5 155.0 223.4 160.9Z",
        WHITE to "M64.6 127.1A81.2 81.2 0 0 1 223.4 127.1Q224.5 133.0 218.5 133.0L210.8 133.0Q204.8 133.0 203.5 127.2A61.8 61.8 0 0 0 84.5 127.2Q83.2 133.0 77.2 133.0L69.5 133.0Q63.5 133.0 64.6 127.1Z",
    )

    private const val NOTE = "M12.525.02c1.31-.02 2.61-.01 3.91-.02.08 1.53.63 3.09 1.75 4.17 1.12 1.11 2.7 1.62 4.24 1.79v4.03c-1.44-.05-2.89-.35-4.2-.97-.57-.26-1.1-.59-1.62-.93-.01 2.92.01 5.84-.02 8.75-.08 1.4-.54 2.79-1.35 3.94-1.31 1.92-3.58 3.17-5.91 3.21-1.43.08-2.86-.31-4.08-1.03-2.02-1.19-3.44-3.37-3.65-5.71-.02-.5-.03-1-.01-1.49.18-1.9 1.12-3.72 2.58-4.96 1.66-1.44 3.98-2.13 6.15-1.72.02 1.48-.04 2.96-.04 4.44-.99-.32-2.15-.23-3.02.37-.63.41-1.11 1.04-1.36 1.75-.21.51-.15 1.07-.14 1.61.24 1.64 1.82 3.02 3.5 2.87 1.12-.01 2.19-.66 2.77-1.61.19-.33.4-.67.41-1.06.1-1.79.06-3.57.07-5.36.01-4.03-.01-8.05.02-12.07z"
    /** The note three times: cyan and red behind it, a little to the sides. */
    val TikTok = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 26f, viewportHeight = 26f).apply {
        for ((color, x, y) in listOf(Triple(0xFF25F4EE, 0.3f, 0.4f), Triple(0xFFFE2C55, 1.7f, 1.6f), Triple(WHITE, 1f, 1f))) {
            addGroup(translationX = x, translationY = y)
            addPath(PathParser().parsePathString(NOTE).toNodes(), fill = SolidColor(Color(color)))
            clearGroup()
        }
    }.build()
    val YouTube = logo(24f, WHITE to "M8 7h9v10H8z", 0xFFFF0000 to "M23.498 6.186a3.016 3.016 0 0 0-2.122-2.136C19.505 3.545 12 3.545 12 3.545s-7.505 0-9.377.505A3.017 3.017 0 0 0 .502 6.186C0 8.07 0 12 0 12s0 3.93.502 5.814a3.016 3.016 0 0 0 2.122 2.136c1.871.505 9.376.505 9.376.505s7.505 0 9.377-.505a3.015 3.015 0 0 0 2.122-2.136C24 15.93 24 12 24 12s0-3.93-.502-5.814zM9.545 15.568V8.432L15.818 12l-6.273 3.568z")
    val Facebook = logo(24f, WHITE to "M6.4 4.2h11.2V17h-2.8v6.4H9V17H6.4z", 0xFF0866FF to "M9.101 23.691v-7.98H6.627v-3.667h2.474v-1.58c0-4.085 1.848-5.978 5.858-5.978.401 0 .955.042 1.468.103a8.68 8.68 0 0 1 1.141.195v3.325a8.623 8.623 0 0 0-.653-.036 26.805 26.805 0 0 0-.733-.009c-.707 0-1.259.096-1.675.309a1.686 1.686 0 0 0-.679.622c-.258.42-.374.995-.374 1.752v1.297h3.919l-.386 2.103-.287 1.564h-3.246v8.245C19.396 23.238 24 18.179 24 12.044c0-6.627-5.373-12-12-12s-12 5.373-12 12c0 5.628 3.874 10.35 9.101 11.647Z")

    private fun logo(side: Float, vararg layers: Pair<Long, String>): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = side, viewportHeight = side).apply {
            for ((color, path) in layers) addPath(PathParser().parsePathString(path).toNodes(), fill = SolidColor(Color(color)))
        }.build()
}
