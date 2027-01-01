package pl.lektornia.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import pl.lektornia.app.camera.CameraIntro
import pl.lektornia.app.packs.PackProblem
import pl.lektornia.app.ui.Corner
import pl.lektornia.app.ui.HomeScreen
import pl.lektornia.app.ui.Icons
import pl.lektornia.app.ui.LektorniaTheme
import pl.lektornia.app.ui.LibraryScreen
import pl.lektornia.app.ui.PackSheet
import pl.lektornia.app.ui.Palette
import pl.lektornia.app.ui.SettingsScreen
import pl.lektornia.app.ui.Type
import pl.lektornia.app.ui.sizeText

enum class Tab(val label: String, val icon: ImageVector) {
    PLAY("Graj", Icons.Play), VOICES("Lektorzy", Icons.Voice), CAMERA("Kamera", Icons.Camera), SETTINGS("Ustawienia", Icons.Sliders),
}

class MainActivity : ComponentActivity() {
    private val app get() = application as App

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.App)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.Transparent.toArgb()), SystemBarStyle.dark(Color.Transparent.toArgb()))
        DebugHooks.onMain(app, intent)
        setContent { LektorniaTheme { Main(app) } }
    }

    override fun onStart() {
        super.onStart()
        app.consoles.watch()
        app.consoles.refreshPsn()
    }

    override fun onStop() {
        super.onStop()
        app.consoles.unwatch()
    }
}

@Composable
private fun Main(app: App) {
    var tab by rememberSaveable { mutableStateOf(Tab.PLAY) }
    var openPack by rememberSaveable { mutableStateOf<String?>(null) }
    val messages = remember { SnackbarHostState() }
    val kept = rememberSaveableStateHolder()

    LaunchedEffect(Unit) {
        app.packs.failures.collect { f ->
            messages.showSnackbar(
                when (f.problem) {
                    PackProblem.NO_SPACE -> "Za mało miejsca na telefonie. Potrzeba ${sizeText(f.needed)}."
                    PackProblem.DOWNLOAD -> "Nie udało się pobrać lektora ${f.pack}. Spróbuj jeszcze raz."
                    PackProblem.BROKEN -> "Tego pliku nie da się otworzyć. To nie jest paczka GameReadera albo jest uszkodzona."
                },
            )
        }
    }
    BackHandler(tab != Tab.PLAY) { tab = Tab.PLAY }

    Column(Modifier.fillMaxSize().background(Palette.Ground)) {
        Box(Modifier.weight(1f)) {
            Crossfade(tab, animationSpec = tween(160), label = "tab") { t ->
                kept.SaveableStateProvider(t) {
                    when (t) {
                        Tab.PLAY -> HomeScreen(app, { tab = Tab.VOICES }, { tab = Tab.CAMERA }, { openPack = it })
                        Tab.VOICES -> LibraryScreen(app) { openPack = it }
                        Tab.CAMERA -> CameraIntro(app) { tab = Tab.VOICES }
                        Tab.SETTINGS -> SettingsScreen(app)
                    }
                }
            }
            // Keeps the clock readable over what scrolls below it. The first screen has its own picture there.
            if (tab != Tab.PLAY) Box(Modifier.fillMaxWidth().background(Palette.Ground.copy(alpha = 0.9f)).statusBarsPadding())
            SnackbarHost(messages, Modifier.align(Alignment.BottomCenter).padding(12.dp)) {
                Snackbar(it, shape = Corner.Control, containerColor = Palette.Ink, contentColor = Palette.Ground)
            }
        }
        TabBar(tab) { tab = it }
    }
    openPack?.let { id -> PackSheet(app, id) { openPack = null } }
}

@Composable
private fun TabBar(current: Tab, onTab: (Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Palette.Surface).navigationBarsPadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
        for (t in Tab.entries) {
            val on = t == current
            Column(
                Modifier.weight(1f).clip(Corner.Control).selectable(on, role = Role.Tab) { onTab(t) }.padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.clip(CircleShape).background(if (on) Palette.Accent else Color.Transparent).padding(horizontal = 18.dp, vertical = 5.dp)) {
                    Icon(t.icon, null, Modifier.size(22.dp), if (on) Color.White else Palette.Muted)
                }
                Spacer(Modifier.height(4.dp))
                Text(t.label, color = if (on) Palette.Ink else Palette.Muted, style = Type.Tab)
            }
        }
    }
}
