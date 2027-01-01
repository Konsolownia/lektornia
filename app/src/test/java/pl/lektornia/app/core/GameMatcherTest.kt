package pl.lektornia.app.core

import com.google.gson.JsonParser
import org.junit.Assert.assertEquals
import org.junit.Test

/** Uses the names of the real catalogue (test/resources/pack_names.json). */
class GameMatcherTest {
    private val names = javaClass.getResourceAsStream("/pack_names.json")!!.reader()
        .use { r -> JsonParser.parseReader(r).asJsonArray.map { it.asString } }

    private fun check(running: String, expected: String?) =
        assertEquals("for \"$running\"", expected, GameMatcher.best(running, names) { it })

    @Test fun everyPackFindsItself() = names.forEach { check(it, it) }

    @Test fun storeTitles() {
        check("Grand Theft Auto VI", "Grand Theft Auto VI")
        check("Grand Theft Auto V (PlayStation®5)", "Grand Theft Auto V")
        check("Grand Theft Auto V", "Grand Theft Auto V")
        check("Grand Theft Auto: San Andreas – The Definitive Edition", "Grand Theft Auto: San Andreas – The Definitive Edition")
        check("Red Dead Redemption 2", "Red Dead Redemption 2")
        check("Red Dead Redemption", "Red Dead Redemption")
        check("Hogwarts Legacy", "Hogwarts Legacy")
        check("Hogwarts Legacy Digital Deluxe Edition PS5", "Hogwarts Legacy")
        check("Mafia: Definitive Edition", "Mafia: Edycja Ostateczna")
        check("Mafia III: Definitive Edition", "Mafia 3: Edycja Ostateczna")
        check("Resident Evil 2", "Resident Evil 2 Remake")
        check("RESIDENT EVIL 7 biohazard", "Resident Evil 7 Biohazard")
        check("Resident Evil Village", "Resident Evil Village")
        check("SILENT HILL 2", "SILENT HILL 2")
        check("Assassin's Creed® Valhalla", "Assassin's Creed Valhalla")
        check("Assassin’s Creed Shadows", "Assassin’s Creed Shadows")
        check("Watch_Dogs® 2", "Watch Dogs 2")
        check("Metro Exodus", "Metro Exodus")
        check("Metro Last Light Redux", "Metro 2033 / Last Light")
        check("The Callisto Protocol™ for PS5™", "The Callisto Protocol™")
        check("Baldur's Gate 3", "Baldur's Gate 3")
        check("S.T.A.L.K.E.R. 2: Heart of Chornobyl", "S.T.A.L.K.E.R. 2: Heart of Chornobyl + dlc")
        check("Kingdom Come: Deliverance II", "Kingdom Come: Deliverance II")
        check("Kingdom Come: Deliverance", "Kingdom Come: Deliverance")
    }

    @Test fun gamesWithoutPack() {
        check("EA SPORTS FC™ 27", null)
        check("Fortnite", null)
        check("Resident Evil 9", null)
        check("Marvel's Spider-Man 2", null)
        check("Ghost of Yōtei", null)
        check("Assassin's Creed Codename Hexe", null)
        check("Call of Duty®", null)
    }
}
