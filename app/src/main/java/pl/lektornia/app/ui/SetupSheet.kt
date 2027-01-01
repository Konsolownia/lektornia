package pl.lektornia.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import pl.lektornia.app.psn.LoginActivity

/** Why the phone needs an account of its own, and how to prepare it. */
@Composable
fun SecondAccountSteps() {
    Text(
        "Telefon dołącza do konsoli jako drugi gracz, który tylko patrzy. Gdyby użył konta, na którym grasz, PlayStation odłączyłoby Ci pada.",
        color = Palette.Muted,
    )
    Spacer(Modifier.height(22.dp))
    Step(1, "Dodaj drugie konto na konsoli", "Na ekranie wyboru użytkownika wybierz Dodaj użytkownika i\u00A0zaloguj lub załóż darmowe konto PSN.")
    Step(2, "Włącz na nim grę zdalną", "Przełącz się na to konto i\u00A0otwórz Ustawienia > System > Gra zdalna > Włącz grę zdalną.")
    Step(3, "Zaloguj je w\u00A0telefonie", "Podłącz telefon, a\u00A0potem weź pada, wróć na swoje konto i\u00A0graj jak zwykle.")
}

@Composable
private fun Step(n: Int, title: String, text: String) {
    Row(Modifier.padding(bottom = 18.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(Palette.Accent), Alignment.Center) { Text("$n", color = Color.White, style = Type.Strong) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f).padding(top = 4.dp)) {
            Text(title, style = Type.Strong)
            Text(text, color = Palette.Muted, style = Type.Small)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetupSheet(onClose: () -> Unit) {
    val context = LocalContext.current
    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Palette.Surface, dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp).navigationBarsPadding()) {
            Text("Potrzebne jest drugie konto", Modifier.semantics { heading() }, style = Type.Title)
            Spacer(Modifier.height(8.dp))
            SecondAccountSteps()
            Spacer(Modifier.height(6.dp))
            AppButton("Zaloguj drugie konto", { onClose(); context.startActivity(Intent(context, LoginActivity::class.java)) }, Modifier.fillMaxWidth())
        }
    }
}
