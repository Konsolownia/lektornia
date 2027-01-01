package pl.lektornia.app.ui

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import pl.lektornia.app.App
import pl.lektornia.app.console.Console
import pl.lektornia.app.console.pairWithCode
import pl.lektornia.app.psn.LoginActivity
import pl.lektornia.app.stream.StreamActivity

/** Pairing with the code from the TV. Without [console] the user also types its network address. [onPaired] gets the key of the new pairing. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PairSheet(
    app: App, console: Console?,
    onPaired: (Context, String) -> Unit = { context, key -> context.startActivity(StreamActivity.intent(context, key)) },
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val signedIn by app.account.signedIn.collectAsStateWithLifecycle()
    var address by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Palette.Surface, dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(20.dp).navigationBarsPadding().imePadding()) {
            Text(if (console != null) "Sparuj ${console.name}" else "Dodaj konsolę", style = Type.Title)
            Spacer(Modifier.height(8.dp))
            if (!signedIn) {
                SecondAccountSteps()
                Spacer(Modifier.height(20.dp))
                AppButton("Zaloguj drugie konto", { context.startActivity(Intent(context, LoginActivity::class.java)) }, Modifier.fillMaxWidth())
                return@Column
            }
            Text("Na PlayStation przełącz się na drugie konto, otwórz Ustawienia > System > Gra zdalna > Połącz urządzenie i\u00A0przepisz kod z\u00A0telewizora.", color = Palette.Muted)
            Spacer(Modifier.height(20.dp))
            if (console == null) {
                InputField(address, "Adres IP konsoli", KeyboardType.Decimal) { v -> address = v.filter { it.isDigit() || it == '.' }.take(15); problem = null }
                Spacer(Modifier.height(12.dp))
            }
            CodeField(code) { code = it; problem = null }
            problem?.let { Spacer(Modifier.height(12.dp)); Text(it, color = Palette.Danger) }
            Spacer(Modifier.height(20.dp))
            val target = console?.address ?: address
            AppButton(
                if (busy) "Paruję" else "Sparuj i\u00A0podłącz",
                {
                    busy = true
                    scope.launch {
                        val host = app.account.accountId?.let { pairWithCode(target, console?.ps5 ?: true, it, code) }
                        busy = false
                        if (host == null) {
                            problem = "Konsola nie przyjęła kodu. Sprawdź, czy kod jest nadal na ekranie i\u00A0czy na PlayStation jest teraz włączone drugie konto, to samo co w\u00A0telefonie."
                            code = ""
                        } else {
                            val paired = app.consoles.savePairing(host, target)
                            onClose()
                            onPaired(context, paired.mac)
                        }
                    }
                },
                Modifier.fillMaxWidth(), enabled = !busy && code.length == CODE && target.isNotBlank(),
            )
        }
    }
}

private const val CODE = 8

@Composable
private fun CodeField(code: String, onChange: (String) -> Unit) {
    BasicTextField(
        code, { v -> onChange(v.filter(Char::isDigit).take(CODE)) },
        Modifier.fillMaxWidth().semantics { contentDescription = "Kod z telewizora, 8 cyfr" },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, cursorBrush = SolidColor(Palette.AccentText),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
            for (i in 0 until CODE) {
                if (i == CODE / 2) Spacer(Modifier.padding(horizontal = 2.dp))
                Box(
                    Modifier.weight(1f).height(56.dp).clip(Corner.Picture).background(if (i == code.length) Palette.Line else Palette.Raised),
                    Alignment.Center,
                ) { Text(code.getOrNull(i)?.toString().orEmpty(), style = Type.Title.copy(fontSize = 24.sp), textAlign = TextAlign.Center) }
            }
        }
    }
}

@Composable
fun InputField(value: String, label: String, keyboard: KeyboardType, onChange: (String) -> Unit) {
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = label },
        textStyle = Type.Body.copy(color = Palette.Ink), singleLine = true, cursorBrush = SolidColor(Palette.AccentText),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    ) { field ->
        Box(Modifier.clip(Corner.Control).background(Palette.Raised).heightIn(min = 56.dp).padding(horizontal = 16.dp), Alignment.CenterStart) {
            if (value.isEmpty()) Text(label, color = Palette.Muted)
            field()
        }
    }
}
