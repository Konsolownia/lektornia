package pl.lektornia.app.camera

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.lektornia.app.App
import pl.lektornia.app.dub.Voice
import pl.lektornia.app.packs.PackProgress
import pl.lektornia.app.ui.AppButton
import pl.lektornia.app.ui.BANNER
import pl.lektornia.app.ui.Banner
import pl.lektornia.app.ui.Corner
import pl.lektornia.app.ui.Icons
import pl.lektornia.app.ui.Look
import pl.lektornia.app.ui.PackProgressView
import pl.lektornia.app.ui.Palette
import pl.lektornia.app.ui.Type
import pl.lektornia.app.ui.sizeText

@Composable
fun CameraIntro(app: App, onLibrary: () -> Unit) {
    val context = LocalContext.current
    val voice by app.picker.voice.collectAsStateWithLifecycle()
    val installed by app.packs.installed.collectAsStateWithLifecycle()
    val progress by app.packs.progress.collectAsStateWithLifecycle()
    val cover = when (val v = voice) { is Voice.Ready -> v.pack.cover; is Voice.NotDownloaded -> v.pack.cover; else -> null }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(top = 16.dp, bottom = 28.dp)) {
        Text("Kamera", Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = Type.Display)
        Spacer(Modifier.height(18.dp))
        Box(
            Modifier.padding(horizontal = 20.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(Corner.Panel).background(Palette.Surface),
            Alignment.Center,
        ) {
            if (cover != null) Banner(cover, "", Modifier.padding(26.dp).aspectRatio(BANNER).clip(Corner.Picture))
            Corners(0.05f)
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(20.dp))
            Text("Telefon przeczyta napisy z\u00A0telewizora", style = Type.Title)
            Spacer(Modifier.height(6.dp))
            Text(
                "Ustaw go poziomo naprzeciw ekranu, tak żeby cały obraz zmieścił się w\u00A0ramce. Najlepiej oprzyj go o\u00A0coś albo użyj statywu. Gra może działać na dowolnej konsoli lub komputerze.",
                color = Palette.Muted,
            )
            Spacer(Modifier.height(20.dp))
            when (val v = voice) {
                is Voice.Ready -> AppButton("Uruchom kamerę", { context.startActivity(Intent(context, CameraActivity::class.java)) }, Modifier.fillMaxWidth(), icon = Icons.Camera)
                is Voice.NotDownloaded -> {
                    val p: PackProgress? = progress[v.pack.id]
                    Text("Teraz działa ${v.game}", style = Type.Strong)
                    Spacer(Modifier.height(10.dp))
                    if (p != null) PackProgressView(p)
                    else AppButton("Pobierz lektora, ${sizeText(v.pack.size)}", { app.packs.download(v.pack) }, Modifier.fillMaxWidth(), icon = Icons.Download)
                }
                else -> AppButton("Wybierz lektora z\u00A0biblioteki", onLibrary, Modifier.fillMaxWidth())
            }
        }
        if (installed.isNotEmpty()) {
            Spacer(Modifier.height(28.dp))
            Text("Który lektor ma czytać", Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = Type.Heading)
            Spacer(Modifier.height(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(installed.sortedByDescending { it.usedAt }, { it.id }) { p ->
                    val on = (voice as? Voice.Ready)?.pack?.id == p.id
                    Box(
                        Modifier.clip(Corner.Control).background(if (on) Palette.Accent else Palette.Ground).clickable { app.picker.choose(p.id) }.padding(4.dp),
                    ) { Banner(p.cover, p.name, Modifier.width(180.dp).aspectRatio(BANNER).clip(Corner.Picture)) }
                }
            }
            Spacer(Modifier.height(14.dp))
            AppButton("Inna gra", onLibrary, Modifier.padding(horizontal = 20.dp), Look.QUIET)
        }
    }
}
