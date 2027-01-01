package pl.lektornia.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import pl.lektornia.app.App
import pl.lektornia.app.core.TextFold
import pl.lektornia.app.packs.PackProgress
import pl.lektornia.app.packs.PackStore

@Composable
fun LibraryScreen(app: App, onPack: (String) -> Unit) {
    val catalog by app.catalog.packs.collectAsStateWithLifecycle()
    val failed by app.catalog.failed.collectAsStateWithLifecycle()
    val installed by app.packs.installed.collectAsStateWithLifecycle()
    val progress by app.packs.progress.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.packs.import(uri, catalog)
    }
    val own = remember(installed) { installed.associateBy { it.id } }
    val words = TextFold.fold(query).split(' ').filter { it.isNotEmpty() }
    fun fits(name: String) = TextFold.fold(name).let { n -> words.all { it in n } }
    val mine = installed.filter { fits(it.name) }.sortedByDescending { it.usedAt }
    val others = catalog.filter { it.id !in own && fits(it.name) }

    LazyVerticalGrid(
        GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item("head", { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.statusBarsPadding().padding(top = 16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Lektorzy", Modifier.weight(1f).semantics { heading() }, style = Type.Display)
                    IconAction(Icons.Folder, "Dodaj paczkę z pliku", { pick.launch(arrayOf("application/zip", "application/octet-stream")) }, ground = Palette.Surface)
                }
                Spacer(Modifier.height(14.dp))
                SearchField(query) { query = it }
            }
        }
        progress[PackStore.IMPORT]?.let { p ->
            item("import", { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.clip(Corner.Panel).background(Palette.Surface).padding(20.dp)) { PackProgressView(p) }
            }
        }
        if (mine.isNotEmpty()) {
            item("mine", { GridItemSpan(maxLineSpan) }) { Text("Na tym telefonie", Modifier.semantics { heading() }, style = Type.Heading) }
            items(mine, { "own-" + it.id }) { PackTile(it.name, it.cover, sizeText(it.size), true, null) { onPack(it.id) } }
        }
        if (others.isNotEmpty()) {
            item("all", { GridItemSpan(maxLineSpan) }) { Text("Do pobrania", Modifier.semantics { heading() }, style = Type.Heading) }
            items(others, { it.id }) { PackTile(it.name, it.cover, sizeText(it.size), false, progress[it.id]) { onPack(it.id) } }
        }
        if (mine.isEmpty() && others.isEmpty()) item("none", { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.padding(top = 24.dp)) {
                if (query.isNotBlank()) {
                    Text("Nie ma lektora do „${query.trim()}”", style = Type.Heading)
                    Text("Paczki przygotowuje zespół GameReadera. Nowe gry pojawiają się tu same.", color = Palette.Muted)
                } else if (failed) {
                    Text("Nie udało się wczytać biblioteki", style = Type.Heading)
                    Text("Sprawdź połączenie z\u00A0internetem.", color = Palette.Muted)
                    Spacer(Modifier.height(16.dp))
                    AppButton("Spróbuj ponownie", { app.catalog.refresh() }, look = Look.QUIET)
                } else Text("Wczytuję bibliotekę", color = Palette.Muted)
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit) {
    val focus = LocalFocusManager.current
    BasicTextField(
        value, onChange, Modifier.fillMaxWidth().semantics { contentDescription = "Szukaj gry" },
        textStyle = Type.Body.copy(color = Palette.Ink), singleLine = true, cursorBrush = SolidColor(Palette.AccentText),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { focus.clearFocus() },
    ) { field ->
        Row(
            Modifier.clip(Corner.Control).background(Palette.Surface).heightIn(min = 52.dp).padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Search, null, Modifier.size(20.dp), Palette.Muted)
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text("Szukaj gry", color = Palette.Muted)
                field()
            }
            if (value.isNotEmpty()) IconAction(Icons.Close, "Wyczyść", { onChange("") }, tint = Palette.Muted)
        }
    }
}

@Composable
private fun PackTile(name: String, cover: String?, size: String, ready: Boolean, progress: PackProgress?, onClick: () -> Unit) {
    Column(Modifier.clip(Corner.Picture).clickable(onClick = onClick)) {
        Box {
            Banner(cover, name, Modifier.fillMaxWidth().aspectRatio(BANNER).clip(Corner.Picture))
            if (ready) Box(Modifier.align(Alignment.TopEnd).padding(8.dp).size(24.dp).clip(CircleShape).background(Palette.Accent), Alignment.Center) {
                Icon(Icons.Check, "Pobrany", Modifier.size(15.dp), Color.White)
            }
        }
        Spacer(Modifier.height(8.dp))
        if (progress != null) { ProgressLine(shareOf(progress)); Spacer(Modifier.height(6.dp)) }
        Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = Type.Small.copy(fontWeight = Type.Strong.fontWeight))
        Text(if (progress != null) progressText(progress) else size, color = Palette.Muted, maxLines = 1, style = Type.Small)
    }
}

private fun shareOf(p: PackProgress) = when (p) { is PackProgress.Downloading -> p.share; is PackProgress.Preparing -> p.share }

private fun progressText(p: PackProgress) = when (p) {
    is PackProgress.Downloading -> if (p.waiting) "Czeka na Wi-Fi" else "${sizeText(p.done)} z\u00A0${sizeText(p.total)}"
    is PackProgress.Preparing -> "Przygotowuję"
}

@Composable
fun PackProgressView(p: PackProgress) {
    ProgressLine(shareOf(p))
    Spacer(Modifier.height(8.dp))
    Text(progressText(p), color = Palette.Muted, style = Type.Small)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PackSheet(app: App, id: String, onClose: () -> Unit) {
    val catalog by app.catalog.packs.collectAsStateWithLifecycle()
    val installed by app.packs.installed.collectAsStateWithLifecycle()
    val progress by app.packs.progress.collectAsStateWithLifecycle()
    val options by app.settings.options.collectAsStateWithLifecycle()
    val pack = catalog.firstOrNull { it.id == id }
    val own = installed.firstOrNull { it.id == id }
    val uri = LocalUriHandler.current
    if (pack == null && own == null) return onClose()

    ModalBottomSheet(
        onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Palette.Surface, dragHandle = null,
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Banner(pack?.cover ?: own?.cover, pack?.name ?: own!!.name, Modifier.fillMaxWidth().aspectRatio(BANNER))
            Column(Modifier.padding(20.dp).navigationBarsPadding()) {
                Text(pack?.name ?: own!!.name, Modifier.semantics { heading() }, style = Type.Title)
                val facts = listOfNotNull(pack?.author?.ifEmpty { null }, sizeText(pack?.size ?: own!!.size))
                Text(facts.joinToString(", "), color = Palette.Muted, style = Type.Small)
                Spacer(Modifier.height(18.dp))

                val p = progress[id]
                when {
                    p != null -> {
                        PackProgressView(p)
                        if (p is PackProgress.Downloading) {
                            Spacer(Modifier.height(12.dp))
                            AppButton("Przerwij pobieranie", { app.packs.cancel(id) }, Modifier.fillMaxWidth(), Look.QUIET)
                        }
                    }
                    own != null -> {
                        AppButton("Czytaj tym lektorem", { app.picker.choose(id); onClose() }, Modifier.fillMaxWidth())
                        if (pack != null && pack.version != own.version) {
                            Spacer(Modifier.height(10.dp))
                            AppButton("Pobierz nowszą wersję", { app.packs.download(pack) }, Modifier.fillMaxWidth(), Look.QUIET, Icons.Download)
                        }
                        Spacer(Modifier.height(10.dp))
                        AppButton("Usuń z\u00A0telefonu", { app.packs.remove(id); onClose() }, Modifier.fillMaxWidth(), Look.DANGER, Icons.Trash)
                    }
                    else -> {
                        AppButton("Pobierz, ${sizeText(pack!!.size)}", { app.packs.download(pack) }, Modifier.fillMaxWidth(), icon = Icons.Download)
                        if (options.wifiOnly && pack.size > 200_000_000) {
                            Spacer(Modifier.height(8.dp))
                            Text("Pobieranie ruszy tylko przez Wi-Fi.", color = Palette.Muted, style = Type.Small)
                        }
                    }
                }
                if (pack != null && pack.requirements.isNotEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("Ustawienia w\u00A0grze", Modifier.semantics { heading() }, style = Type.Heading)
                    for (r in pack.requirements) {
                        Spacer(Modifier.height(8.dp))
                        Text(r.text.ifEmpty { r.name }, color = Palette.Muted)
                        if (r.url != null) Text(
                            "Otwórz stronę", Modifier.clip(Corner.Picture).clickable { uri.openUri(r.url) }.padding(vertical = 12.dp),
                            Palette.AccentText, style = Type.Strong,
                        )
                    }
                }
                if (!pack?.description.isNullOrEmpty()) {
                    Spacer(Modifier.height(24.dp))
                    Text("O\u00A0grze", Modifier.semantics { heading() }, style = Type.Heading)
                    Spacer(Modifier.height(8.dp))
                    Text(pack.description, color = Palette.Muted)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
