package pl.lektornia.app.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.lektornia.app.App
import pl.lektornia.app.BuildConfig
import pl.lektornia.app.Quality
import pl.lektornia.app.psn.LoginActivity
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(app: App) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val o by app.settings.options.collectAsStateWithLifecycle()
    val signedIn by app.account.signedIn.collectAsStateWithLifecycle()
    val consoles by app.consoles.list.collectAsStateWithLifecycle()
    var setup by rememberSaveable { mutableStateOf(false) }
    var asking by rememberSaveable { mutableStateOf<String?>(null) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 20.dp, vertical = 16.dp),
        Arrangement.spacedBy(24.dp),
    ) {
        Text("Ustawienia", Modifier.semantics { heading() }, style = Type.Display)

        Section("Głos lektora") {
            Group {
                SliderRow("Głośność", o.voiceVolume.toFloat(), "${o.voiceVolume}%", 20f..200f, 17) { v -> app.settings.update { it.copy(voiceVolume = (v / 10).roundToInt() * 10) } }
                SliderRow("Tempo", o.voiceSpeed, String.format(Locale.forLanguageTag("pl"), "%.2f×", o.voiceSpeed), 0.8f..1.5f, 13) { v ->
                    app.settings.update { it.copy(voiceSpeed = (v * 20).roundToInt() / 20f) }
                }
            }
        }
        Section("Połączenie z\u00A0konsolą") {
            Group {
                ChoiceRow("Obraz do czytania napisów", Quality.entries.map { it to it.label }, o.quality) { q -> app.settings.update { it.copy(quality = q) } }
                SwitchRow("Łącz ponownie", "PlayStation czasem samo rozłącza telefon w\u00A0trakcie gry", o.reconnect) { v -> app.settings.update { it.copy(reconnect = v) } }
            }
        }
        Section("Pobieranie") {
            Group { SwitchRow("Tylko przez Wi-Fi", "Paczki mają od 6\u00A0MB do ponad 3\u00A0GB", o.wifiOnly) { v -> app.settings.update { it.copy(wifiOnly = v) } } }
        }
        Section("PlayStation") {
            Group {
                if (signedIn) LinkRow("Wyloguj z\u00A0konta PlayStation", app.account.onlineId, icon = Icons.Person) { asking = SIGN_OUT }
                else LinkRow("Połącz drugie konto PlayStation", icon = Icons.Person) { setup = true }
                for (p in consoles.mapNotNull { it.paired }) LinkRow("Zapomnij: ${p.name}", "Następnym razem trzeba będzie sparować ją od nowa", Icons.Play) { asking = p.mac }
            }
        }
        Section("O\u00A0aplikacji") {
            MakerCard(BuildConfig.VERSION_NAME)
            Spacer(Modifier.height(12.dp))
            Group {
                LinkRow("Paczki lektorskie: GameReader", "gamereader.pl") { uri.openUri("https://gamereader.pl/") }
                LinkRow("Połączenie z\u00A0konsolą: chiaki-ng", "Wolne oprogramowanie, licencja AGPL-3.0") { uri.openUri("https://github.com/streetpea/chiaki-ng") }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Aplikacja nieoficjalna, niezwiązana z\u00A0Sony Interactive Entertainment ani zespołem GameReadera. " +
                    "PlayStation jest znakiem towarowym Sony.",
                color = Palette.Muted, style = Type.Small,
            )
        }
    }

    if (setup) SetupSheet { setup = false }
    asking?.let { what ->
        val name = consoles.firstOrNull { it.paired?.mac == what }?.name
        ModalBottomSheet({ asking = null }, sheetState = rememberModalBottomSheetState(true), containerColor = Palette.Surface, dragHandle = null) {
            Column(Modifier.padding(20.dp).navigationBarsPadding()) {
                Text(if (what == SIGN_OUT) "Wylogować z\u00A0konta PlayStation?" else "Zapomnieć konsolę ${name.orEmpty()}?", style = Type.Title)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (what == SIGN_OUT) "Sparowane konsole dalej będą działać w\u00A0domowej sieci."
                    else "Telefon usunie klucze tej konsoli.",
                    color = Palette.Muted,
                )
                Spacer(Modifier.height(20.dp))
                AppButton(if (what == SIGN_OUT) "Wyloguj" else "Zapomnij konsolę", {
                    if (what == SIGN_OUT) app.account.signOut() else app.consoles.forget(what)
                    asking = null
                }, Modifier.fillMaxWidth(), Look.DANGER)
                Spacer(Modifier.height(10.dp))
                AppButton("Anuluj", { asking = null }, Modifier.fillMaxWidth(), Look.QUIET)
            }
        }
    }
}

private const val SIGN_OUT = "sign-out"
