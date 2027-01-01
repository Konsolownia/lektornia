package pl.lektornia.app.stream

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pl.lektornia.app.App
import pl.lektornia.app.DebugHooks
import pl.lektornia.app.dub.DubState
import pl.lektornia.app.dub.Dubber
import pl.lektornia.app.dub.Voice
import pl.lektornia.app.psn.LoginActivity
import pl.lektornia.app.ui.ActionTile
import pl.lektornia.app.ui.AppButton
import pl.lektornia.app.ui.AreaFrame
import pl.lektornia.app.ui.AreaPanel
import pl.lektornia.app.ui.Corner
import pl.lektornia.app.ui.DarkScreen
import pl.lektornia.app.ui.IconAction
import pl.lektornia.app.ui.Icons
import pl.lektornia.app.ui.InputField
import pl.lektornia.app.ui.LektorniaTheme
import pl.lektornia.app.ui.Look
import pl.lektornia.app.ui.PairSheet
import pl.lektornia.app.ui.Palette
import pl.lektornia.app.ui.SliderRow
import pl.lektornia.app.ui.Type
import pl.lektornia.app.ui.VoiceCard
import pl.lektornia.app.ui.VoiceMark
import pl.lektornia.app.ui.startArea

/** The phone beside the player: it watches the game on the console and reads the subtitles aloud. */
class StreamActivity : ComponentActivity() {
    private val app get() = application as App
    private lateinit var link: VideoLink
    private lateinit var dubber: Dubber
    private lateinit var video: SurfaceView
    private var reading: Job? = null
    private var visible = false
    private var surfaceReady = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(Color.Transparent.toArgb()), SystemBarStyle.dark(Color.Transparent.toArgb()))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        volumeControlStream = AudioManager.STREAM_MUSIC

        link = DebugHooks.link(app, lifecycleScope) ?: ConsoleLink(app, lifecycleScope, intent.getStringExtra(CONSOLE).orEmpty())
        video = SurfaceView(this)
        video.holder.setFixedSize(1920, 1080) // Keeps the full picture for reading, however small the preview is.
        video.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) { surfaceReady = true; connect() }
            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {}
            override fun surfaceDestroyed(holder: SurfaceHolder) { surfaceReady = false; link.surfaceLost() }
        })
        dubber = Dubber(this, lifecycleScope, SurfaceFrames(video) { link.state.value == LinkState.Live })
        lifecycleScope.launch { link.state.collect { if (it == LinkState.Ended) finish() } }
        setContent { LektorniaTheme { Screen() } }
    }

    override fun onStart() {
        super.onStart()
        visible = true
        app.consoles.watch()
        reading = dubber.start()
        connect()
    }

    override fun onStop() {
        super.onStop()
        visible = false
        reading?.cancel()
        link.stop()
        app.consoles.unwatch()
    }

    override fun onDestroy() {
        dubber.release()
        super.onDestroy()
    }

    private fun connect() { if (visible && surfaceReady && !isFinishing) link.start(video.holder.surface) }

    @Composable
    private fun Screen() {
        val state by link.state.collectAsStateWithLifecycle()
        val voice by app.picker.voice.collectAsStateWithLifecycle()
        val dub by dubber.state.collectAsStateWithLifecycle()
        val line by dubber.line.collectAsStateWithLifecycle()
        val pack = (voice as? Voice.Ready)?.pack
        val live = state == LinkState.Live
        var editing by remember { mutableStateOf(false) }
        var dark by remember { mutableStateOf(false) }
        var switchBack by rememberSaveable { mutableStateOf(false) }
        var area by remember { mutableStateOf(pl.lektornia.app.core.Box(0f, 0f, 1f, 1f)) }
        LaunchedEffect(live, pack) { if (!live || pack == null) editing = false }
        LaunchedEffect(live) { if (!live) dark = false else if (app.consoles.firstSession()) switchBack = true }
        BackHandler(editing) { editing = false }

        Box(Modifier.fillMaxSize().background(Palette.Ground)) {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(Icons.Close, "Odłącz telefon", ::finish)
                    Text(
                        (voice.game ?: pack?.name).orEmpty(), Modifier.weight(1f).padding(start = 4.dp).semantics { heading() },
                        style = Type.Heading, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), Alignment.Center) {
                    AndroidView({ video }, Modifier.fillMaxSize())
                    if (!live) Box(Modifier.fillMaxSize().background(Palette.Surface), Alignment.Center) {
                        if (state is LinkState.Connecting) CircularProgressIndicator(Modifier.size(36.dp), Palette.Accent, trackColor = Palette.Raised)
                    }
                    if (editing && pack != null) AreaFrame(area) { area = it }
                }
                Column(Modifier.weight(1f).imePadding().verticalScroll(rememberScrollState()).padding(20.dp)) {
                    when (val s = state) {
                        is LinkState.Connecting -> Connecting(s.step)
                        is LinkState.Passcode -> Passcode(s.wrong)
                        is LinkState.Failed -> Failed(s.why)
                        else -> if (editing && pack != null) AreaPanel(
                            dubber, area,
                            onSave = { app.settings.setRegion(pack.id, area); editing = false },
                            onReset = { app.settings.setRegion(pack.id, null); editing = false },
                            onClose = { editing = false },
                        ) else {
                            if (switchBack) { SwitchBack { switchBack = false }; Spacer(Modifier.height(20.dp)) }
                            Reading(voice, dub, line, { dark = true }) { if (pack != null) { area = startArea(app, dubber, pack.id); editing = true } }
                        }
                    }
                }
            }
            if (dark) DarkScreen { dark = false }
        }
    }

    /** After a pairing the console shows the phone's account; the player has to take it back. Later sessions leave the player's own. */
    @Composable
    private fun SwitchBack(onDone: () -> Unit) {
        Column(Modifier.fillMaxWidth().clip(Corner.Panel).background(Palette.Accent).padding(20.dp)) {
            Text("Wróć padem na swoje konto", color = Color.White, style = Type.Title)
            Spacer(Modifier.height(4.dp))
            Text("Naciśnij przycisk PS, wybierz zdjęcie profilowe i\u00A0przełącz użytkownika. Potem graj na telewizorze jak zwykle.", color = Color.White)
            Spacer(Modifier.height(16.dp))
            AppButton("Gotowe, gram", onDone, Modifier.fillMaxWidth(), Look.QUIET)
        }
    }

    @Composable
    private fun Reading(voice: Voice, dub: DubState, line: String?, onDark: () -> Unit, onEdit: () -> Unit) {
        val options by app.settings.options.collectAsStateWithLifecycle()
        var choosing by remember { mutableStateOf(false) }
        VoiceCard(app, voice, dub, choosing) { choosing = it }
        if (voice !is Voice.Ready) return
        val works = dub == DubState.LISTENING || dub == DubState.PAUSED
        val paused = dub == DubState.PAUSED
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth().clip(Corner.Panel).background(Palette.Surface).padding(18.dp).height(84.dp), verticalAlignment = Alignment.CenterVertically) {
            VoiceMark(line != null, Modifier.size(30.dp), if (line != null) Palette.AccentText else Palette.Muted)
            Spacer(Modifier.width(16.dp))
            Text(
                line ?: if (paused) "Lektor czeka, aż go wznowisz." else "Odezwę się przy następnym zdaniu.",
                color = if (line != null) Palette.Ink else Palette.Muted, style = if (line != null) Type.Heading else Type.Body, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) {
            ActionTile(if (paused) Icons.Resume else Icons.Pause, if (paused) "Wznów" else "Wstrzymaj", { dubber.setPaused(!paused) }, Modifier.weight(1f), enabled = works)
            ActionTile(Icons.Skip, "Pomiń zdanie", dubber::skip, Modifier.weight(1f), enabled = works && line != null)
            ActionTile(Icons.Area, "Obszar napisów", onEdit, Modifier.weight(1f), enabled = works)
        }
        Spacer(Modifier.height(12.dp))
        Box(Modifier.clip(Corner.Panel).background(Palette.Surface).padding(vertical = 8.dp)) {
            SliderRow("Głośność lektora", options.voiceVolume.toFloat(), "${options.voiceVolume}%", 20f..200f, 17) { v -> app.settings.update { it.copy(voiceVolume = (v / 10).roundToInt() * 10) } }
        }
        Spacer(Modifier.height(12.dp))
        AppButton("Wygaś ekran", onDark, Modifier.fillMaxWidth(), Look.QUIET, Icons.Moon)
    }

    @Composable
    private fun Connecting(step: Step) {
        Text(
            when (step) {
                Step.LOOKING -> "Szukam konsoli"
                Step.WAKING -> "Wybudzam konsolę"
                Step.PAIRING -> "Paruję telefon z\u00A0konsolą"
                Step.REACHING -> "Łączę się przez PSN"
                Step.OPENING -> "Podłączam telefon"
                Step.RETURNING -> "Konsola rozłączyła telefon, wracam"
            }, style = Type.Title,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            when (step) {
                Step.WAKING -> "To może potrwać do minuty."
                Step.PAIRING -> "Dzieje się to tylko za pierwszym razem."
                Step.RETURNING -> "Graj dalej. Lektor odezwie się sam, gdy połączenie wróci."
                else -> "To potrwa kilka sekund."
            }, color = Palette.Muted,
        )
    }

    @Composable
    private fun Passcode(wrong: Boolean) {
        var code by remember(wrong) { mutableStateOf("") }
        Text("Podaj kod drugiego konta", style = Type.Title)
        Spacer(Modifier.height(6.dp))
        Text(
            if (wrong) "Ten kod się nie zgadza. Spróbuj jeszcze raz." else "To 4 cyfry, którymi to konto loguje się na PlayStation.",
            color = if (wrong) Palette.Danger else Palette.Muted,
        )
        Spacer(Modifier.height(20.dp))
        InputField(code, "Kod", KeyboardType.NumberPassword) { v -> code = v.filter(Char::isDigit).take(4) }
        Spacer(Modifier.height(12.dp))
        AppButton("Dalej", { link.enterPasscode(code) }, Modifier.fillMaxWidth(), enabled = code.length == 4)
    }

    @Composable
    private fun Failed(why: Failure) {
        val (title, help) = when (why) {
            Failure.NOT_FOUND -> "Nie widzę konsoli" to "Włącz ją i\u00A0sprawdź, czy telefon jest w\u00A0tej samej sieci Wi-Fi."
            Failure.NOT_PAIRED -> "Ta konsola nie jest sparowana" to "Wróć i\u00A0sparuj ją kodem z\u00A0telewizora."
            Failure.PAIRING -> "Nie udało się sparować konsoli" to "Sprawdź, czy drugie konto jest dodane na PlayStation i\u00A0czy ma włączoną grę zdalną. Jeśli to nie pomaga, sparuj ją kodem z\u00A0telewizora."
            Failure.NO_WAKE -> "Konsola się nie wybudziła" to "Włącz ją padem i\u00A0spróbuj ponownie."
            Failure.PSN -> "Nie udało się połączyć przez PSN" to "Połącz telefon z\u00A0tą samą siecią Wi-Fi co konsola, wtedy PSN nie jest potrzebne."
            Failure.SIGNED_OUT -> "Logowanie drugiego konta wygasło" to "Zaloguj je jeszcze raz."
            Failure.BUSY -> "Ktoś już korzysta z\u00A0gry zdalnej" to "Konsola przyjmuje tylko jedno takie połączenie. Zakończ je na drugim urządzeniu i\u00A0spróbuj ponownie."
            Failure.REFUSED -> "Konsola odrzuciła połączenie" to "Sprawdź, czy drugie konto ma na niej włączoną grę zdalną. Jeśli to nie pomoże, zapomnij konsolę w\u00A0ustawieniach i\u00A0sparuj ją od nowa."
            Failure.VERSION -> "Konsola ma inną wersję systemu" to "Zaktualizuj oprogramowanie PlayStation i\u00A0spróbuj ponownie."
            Failure.LOST -> "Telefon został rozłączony" to "Gra na konsoli działa dalej. Podłącz telefon jeszcze raz, żeby lektor wrócił."
            Failure.OTHER -> "Nie udało się podłączyć telefonu" to "Spróbuj ponownie. Jeśli to się powtarza, uruchom konsolę od nowa."
        }
        Text(title, Modifier.semantics { heading() }, style = Type.Title)
        Spacer(Modifier.height(8.dp))
        Text(help, color = Palette.Muted)
        Spacer(Modifier.height(24.dp))
        when (why) {
            Failure.NOT_PAIRED, Failure.VERSION -> {}
            Failure.SIGNED_OUT -> AppButton("Zaloguj drugie konto", { startActivity(Intent(this, LoginActivity::class.java)) }, Modifier.fillMaxWidth())
            else -> AppButton("Spróbuj ponownie", ::connect, Modifier.fillMaxWidth())
        }
        if (why == Failure.PAIRING) {
            // The home screen always tries PSN first, so this is the only way to the code while PSN does not work.
            var code by remember { mutableStateOf(false) }
            val console = remember(code) { app.consoles.byKey(intent.getStringExtra(CONSOLE).orEmpty()) }
            Spacer(Modifier.height(10.dp))
            AppButton("Sparuj kodem z\u00A0telewizora", { code = true }, Modifier.fillMaxWidth(), Look.QUIET)
            if (code) PairSheet(app, console, { _, key -> startActivity(intent(this, key)); finish() }) { code = false }
        }
        Spacer(Modifier.height(10.dp))
        AppButton("Wróć", ::finish, Modifier.fillMaxWidth(), Look.QUIET)
    }

    companion object {
        private const val CONSOLE = "console"
        fun intent(context: Context, consoleKey: String): Intent = Intent(context, StreamActivity::class.java).putExtra(CONSOLE, consoleKey)
    }
}
