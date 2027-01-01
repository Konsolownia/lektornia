package pl.lektornia.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import pl.lektornia.app.App
import pl.lektornia.app.console.Console
import pl.lektornia.app.dub.Voice
import pl.lektornia.app.packs.CatalogPack
import pl.lektornia.app.packs.PackProgress
import pl.lektornia.app.stream.StreamActivity

/** Covers for the first screen: well-known games from different corners of the library. */
private val SHOWCASE = listOf(
    "Grand Theft Auto VI", "Red Dead Redemption 2", "Hogwarts Legacy", "Alan Wake 2", "Far Cry 3", "SILENT HILL 2",
    "Resident Evil Requiem", "Ghostrunner", "Metro Exodus", "Baldur's Gate 3", "Assassin's Creed Valhalla", "Watch Dogs 2",
)

@Composable
fun HomeScreen(app: App, onLibrary: () -> Unit, onCamera: () -> Unit, onPack: (String) -> Unit) {
    val context = LocalContext.current
    val signedIn by app.account.signedIn.collectAsStateWithLifecycle()
    val consoles by app.consoles.list.collectAsStateWithLifecycle()
    val voice by app.picker.voice.collectAsStateWithLifecycle()
    val catalog by app.catalog.packs.collectAsStateWithLifecycle()
    val installed by app.packs.installed.collectAsStateWithLifecycle()
    var setup by rememberSaveable { mutableStateOf(false) }
    var pairing by rememberSaveable { mutableStateOf<String?>(null) }

    fun connect(c: Console) {
        val needsCode = c.paired == null && !(signedIn && c.psn?.remotePlay == true)
        if (needsCode) pairing = c.key else context.startActivity(StreamActivity.intent(context, c.key))
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        if (!signedIn && consoles.none { it.paired != null }) {
            Welcome(catalog, { setup = true }, onCamera)
        } else {
            Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                VoiceMark(false, color = Palette.AccentText)
                Spacer(Modifier.width(10.dp))
                Text("Lektornia", Modifier.semantics { heading() }, style = Type.Title)
            }
            if (consoles.isEmpty()) Looking(app) { pairing = MANUAL }
            else consoles.forEachIndexed { i, c ->
                if (i == 0) MainConsole(app, c, voice, { connect(c) }, onPack, onLibrary)
                else OtherConsole(c) { connect(c) }
                Spacer(Modifier.height(12.dp))
            }
        }
        if (installed.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("Na tym telefonie", Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = Type.Heading)
            Spacer(Modifier.height(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(installed.sortedByDescending { it.usedAt }, { it.id }) { p ->
                    Banner(p.cover, p.name, Modifier.width(188.dp).aspectRatio(BANNER).clip(Corner.Picture).clickable { onPack(p.id) })
                }
            }
        }
        Spacer(Modifier.height(28.dp))
    }
    if (setup) SetupSheet { setup = false }
    pairing?.let { key -> PairSheet(app, if (key == MANUAL) null else app.consoles.byKey(key)) { pairing = null } }
}

private const val MANUAL = "manual"

@Composable
private fun Welcome(catalog: List<CatalogPack>, onSignIn: () -> Unit, onCamera: () -> Unit) {
    val covers = remember(catalog) {
        val picked = SHOWCASE.mapNotNull { n -> catalog.firstOrNull { it.name == n } }
        picked + catalog.filter { it !in picked }.take(12 - picked.size)
    }
    Box(Modifier.fillMaxWidth().height(430.dp).clipToBounds().clearAndSetSemantics { }) {
        Column(Modifier.align(Alignment.TopCenter), Arrangement.spacedBy(10.dp)) {
            for (row in 0..3) Row(
                // Every other row starts half a cover later, like bricks.
                Modifier.requiredWidth(620.dp).offset(x = if (row % 2 == 0) (-40).dp else 40.dp), Arrangement.spacedBy(10.dp),
            ) {
                for (i in 0..2) {
                    val p = covers.getOrNull(row * 3 + i)
                    Banner(p?.cover, "", Modifier.weight(1f).aspectRatio(BANNER).clip(Corner.Picture))
                }
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color(0x55131113), 0.45f to Color.Transparent, 1f to Palette.Ground)))
    }
    Column(Modifier.padding(horizontal = 20.dp)) {
        Text("Graj na telewizorze z\u00A0polskim lektorem", Modifier.semantics { heading() }, style = Type.Display)
        Spacer(Modifier.height(12.dp))
        val n = catalog.size
        Text(
            "Połóż telefon obok siebie. Lektornia podłączy się do PlayStation, rozpozna grę i\u00A0będzie czytać jej napisy na głos." +
                if (n > 0) " W\u00A0bibliotece ${plural(n, "jest", "są", "jest")} $n ${plural(n, "gra", "gry", "gier")}." else "",
            color = Palette.Muted,
        )
        Spacer(Modifier.height(24.dp))
        AppButton("Podłącz PlayStation", onSignIn, Modifier.fillMaxWidth())
        Spacer(Modifier.height(12.dp))
        AppButton("Czytaj kamerą z telewizora", onCamera, Modifier.fillMaxWidth(), Look.QUIET, Icons.Camera)
    }
}

@Composable
private fun Looking(app: App, onPair: () -> Unit) {
    val psnProblem by app.consoles.psnProblem.collectAsStateWithLifecycle()
    var slow by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(5_000); slow = true }
    Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(Corner.Panel).background(Palette.Surface).padding(24.dp)) {
        if (!slow) {
            CircularProgressIndicator(Modifier.size(28.dp), Palette.Accent, 3.dp, Palette.Raised)
            Spacer(Modifier.height(16.dp))
            Text("Szukam konsoli", style = Type.Title)
            Spacer(Modifier.height(6.dp))
            Text("Telefon i\u00A0PlayStation powinny być w\u00A0tej samej sieci.", color = Palette.Muted)
        } else {
            Text("Nie widzę konsoli", style = Type.Title)
            Spacer(Modifier.height(6.dp))
            Text(
                "Włącz PlayStation i\u00A0sprawdź na nim Ustawienia > System > Gra zdalna > Włącz grę zdalną. Telefon połącz z\u00A0tą samą siecią Wi-Fi." +
                    if (psnProblem) " Serwer PSN też teraz nie odpowiada." else "",
                color = Palette.Muted,
            )
            Spacer(Modifier.height(20.dp))
            AppButton("Szukaj ponownie", { slow = false; app.consoles.refreshPsn() }, Modifier.fillMaxWidth())
            Spacer(Modifier.height(10.dp))
            AppButton("Podaj adres konsoli", onPair, Modifier.fillMaxWidth(), Look.QUIET)
        }
        LaunchedEffect(slow) { if (!slow) { delay(5_000); slow = true } }
    }
}

private fun statusOf(c: Console): String = when {
    c.asleep -> "W trybie spoczynku"
    c.lan != null -> c.runningGame ?: "Włączona"
    c.psn?.remotePlay == true -> "Dostępna przez PSN"
    c.psn != null -> "Gra zdalna jest wyłączona na konsoli"
    else -> "Nie ma jej w tej sieci"
}

@Composable
private fun MainConsole(app: App, c: Console, voice: Voice, onConnect: () -> Unit, onPack: (String) -> Unit, onLibrary: () -> Unit) {
    val progress by app.packs.progress.collectAsStateWithLifecycle()
    val cover = when (voice) { is Voice.Ready -> voice.pack.cover; is Voice.NotDownloaded -> voice.pack.cover; else -> null }
    Column(Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(Corner.Panel).background(Palette.Surface)) {
        if (cover != null) Banner(cover, voice.game.orEmpty(), Modifier.fillMaxWidth().aspectRatio(BANNER))
        Column(Modifier.padding(20.dp)) {
            Text(c.name, style = Type.Title)
            Text(statusOf(c), color = Palette.Muted)
            Spacer(Modifier.height(18.dp))
            AppButton(
                when { c.paired == null && c.psn?.remotePlay != true -> "Sparuj konsolę"; c.asleep -> "Wybudź i\u00A0podłącz telefon"; else -> "Podłącz telefon" },
                onConnect, Modifier.fillMaxWidth(), enabled = c.reachable || c.address != null,
            )
            Spacer(Modifier.height(18.dp))
            VoiceLine(voice, progress, { app.packs.download(it) }, onPack, onLibrary)
        }
    }
}

/** What the narrator will do in the running game. */
@Composable
private fun VoiceLine(voice: Voice, progress: Map<String, PackProgress>, onDownload: (CatalogPack) -> Unit, onPack: (String) -> Unit, onLibrary: () -> Unit) {
    when (voice) {
        is Voice.Ready -> Row(Modifier.clip(Corner.Picture).clickable { onPack(voice.pack.id) }, verticalAlignment = Alignment.CenterVertically) {
            VoiceMark(false, color = Palette.AccentText)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(if (voice.game != null) "Lektor gotowy" else "Ostatnio używany lektor", style = Type.Strong)
                Text(voice.pack.name, color = Palette.Muted, style = Type.Small)
            }
        }
        is Voice.NotDownloaded -> {
            val p = progress[voice.pack.id]
            Text("Jest lektor do tej gry", style = Type.Strong)
            Text(voice.pack.name, color = Palette.Muted, style = Type.Small)
            Spacer(Modifier.height(12.dp))
            if (p != null) PackProgressView(p) else AppButton(
                "Pobierz lektora, ${sizeText(voice.pack.size)}", { onDownload(voice.pack) }, Modifier.fillMaxWidth(), Look.QUIET, Icons.Download,
            )
        }
        is Voice.NoneForGame -> {
            Text("Nie ma jeszcze lektora do tej gry", style = Type.Strong)
            Text("Zajrzyj do biblioteki, może czeka pod inną nazwą.", color = Palette.Muted, style = Type.Small)
        }
        Voice.NothingChosen -> Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Nie masz jeszcze lektora", style = Type.Strong)
                Text("Wybierz grę z\u00A0biblioteki.", color = Palette.Muted, style = Type.Small)
            }
            AppButton("Biblioteka", onLibrary, look = Look.QUIET)
        }
    }
}

@Composable
private fun OtherConsole(c: Console, onConnect: () -> Unit) {
    Row(
        Modifier.padding(horizontal = 20.dp).fillMaxWidth().clip(Corner.Panel).background(Palette.Surface).padding(20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(c.name, style = Type.Heading)
            Text(statusOf(c), color = Palette.Muted, style = Type.Small)
        }
        AppButton(if (c.paired == null && c.psn?.remotePlay != true) "Sparuj" else "Podłącz", onConnect, look = Look.QUIET, enabled = c.reachable || c.address != null)
    }
}
