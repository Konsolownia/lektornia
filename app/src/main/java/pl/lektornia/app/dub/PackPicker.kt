package pl.lektornia.app.dub

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import pl.lektornia.app.console.Consoles
import pl.lektornia.app.core.GameMatcher
import pl.lektornia.app.packs.Catalog
import pl.lektornia.app.packs.CatalogPack
import pl.lektornia.app.packs.InstalledPack
import pl.lektornia.app.packs.PackStore

/** Which voice belongs to what is on the screen right now. */
sealed interface Voice {
    val game: String?

    /** [game] is null when the console did not say what is running and the last used pack is assumed. */
    data class Ready(val pack: InstalledPack, override val game: String?) : Voice
    data class NotDownloaded(val pack: CatalogPack, override val game: String) : Voice
    data class NoneForGame(override val game: String) : Voice
    data object NothingChosen : Voice { override val game: String? = null }
}

/** Follows the running game and keeps the matching voice pack selected. */
class PackPicker(scope: CoroutineScope, consoles: Consoles, catalog: Catalog, packs: PackStore) {
    private val game = MutableStateFlow<String?>(null)
    /** The user's own choice. It holds until another game starts. */
    private val manual = MutableStateFlow<String?>(null)

    val voice: StateFlow<Voice> = combine(game, manual, packs.installed, catalog.packs) { game, manual, installed, all ->
        choose(game, manual, installed, all)
    }.stateIn(scope, SharingStarted.Eagerly, Voice.NothingChosen)

    init {
        scope.launch {
            consoles.list.collect { list ->
                // Null while the console shows its home screen; the last game is then still the best guess.
                list.firstNotNullOfOrNull { it.runningGame }?.let(::gameStarted)
            }
        }
    }

    fun gameStarted(name: String) {
        if (name == game.value) return
        game.value = name
        manual.value = null
    }

    fun choose(packId: String) { manual.value = packId }

    companion object {
        fun choose(game: String?, manual: String?, installed: List<InstalledPack>, all: List<CatalogPack>): Voice {
            installed.firstOrNull { it.id == manual }?.let { return Voice.Ready(it, game) }
            if (game != null) {
                val own = GameMatcher.best(game, installed) { it.name }
                val offered = GameMatcher.best(game, all) { it.name }
                // The catalogue may know a closer match than the best of the few packs on the phone.
                if (own != null && (offered == null || GameMatcher.score(game, own.name) >= GameMatcher.score(game, offered.name))) {
                    return Voice.Ready(own, game)
                }
                return offered?.let { Voice.NotDownloaded(it, game) } ?: Voice.NoneForGame(game)
            }
            return installed.maxByOrNull { it.usedAt }?.let { Voice.Ready(it, null) } ?: Voice.NothingChosen
        }
    }
}
