package pl.lektornia.app.core

/**
 * Finds the voice pack for the title a console reports, e.g. "Grand Theft Auto V (PlayStation®5)".
 * Numbers must agree exactly, because "Resident Evil 2" and "Resident Evil 3" are otherwise nearly equal.
 */
object GameMatcher {
    private val NOISE = setOf(
        "the", "a", "an", "of", "and", "or", "dlc", "ps4", "ps5", "playstation", "playstation5", "playstation4", "edition",
        "definitive", "remastered", "remaster", "remake", "goty", "complete", "deluxe", "ultimate",
        "gold", "standard", "digital", "enhanced", "legacy", "classic", "version", "series", "game", "year", "director", "directors", "cut",
    )
    /** Roman numbers, and the Polish words pack authors use for editions. */
    private val SAME = mapOf(
        "edycja" to "edition", "ostateczna" to "definitive",
        "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9",
    )
    private val YEAR = Regex("(19|20)\\d\\d")
    private val SEPARATOR = Regex("[^a-z0-9]+")
    private val MARKS = Regex("[®™©'’`.]")

    private class Title(val all: Set<String>) {
        val core = all.filterTo(LinkedHashSet()) { it !in NOISE && !YEAR.matches(it) }.ifEmpty { all }
        val numbers = core.filterTo(HashSet()) { it[0].isDigit() }
    }

    private fun title(s: String): Title = Title(
        TextFold.fold(s.replace(MARKS, "")).split(SEPARATOR).filter { it.isNotEmpty() }.mapTo(LinkedHashSet()) { SAME[it] ?: it },
    )

    /** One pack may cover two games: "Metro 2033 / Last Light". */
    private fun variants(name: String): List<Title> {
        // "Mafia II Definitive Edition/Classic" names two editions of one game, so "Classic" is no title of its own.
        val parts = name.split('/').map(String::trim).filter { p -> title(p).all.any { it !in NOISE } }
        if (parts.size < 2) return listOf(title(name))
        val firstWord = parts[0].substringBefore(' ')
        return (listOf(name) + parts + parts.drop(1).map { "$firstWord $it" }).map(::title)
    }

    private fun share(a: Set<String>, b: Set<String>): Double = a.count { it in b }.toDouble() / (a + b).size

    /** 0..1; 0 means a different game. */
    fun score(running: String, pack: String): Double {
        val r = title(running)
        return variants(pack).maxOf { p ->
            when {
                r.numbers != p.numbers -> 0.0
                r.core == p.core -> 0.9 + 0.1 * share(r.all, p.all)
                // A longer title on one side, such as a subtitle, is fine; two different subtitles are not.
                r.core.size > 1 && p.core.size > 1 && (r.core.containsAll(p.core) || p.core.containsAll(r.core)) ->
                    0.9 * share(r.core, p.core)
                else -> 0.0
            }
        }
    }

    fun <T> best(running: String, packs: List<T>, name: (T) -> String): T? =
        packs.map { it to score(running, name(it)) }.filter { it.second >= 0.55 }.maxByOrNull { it.second }?.first
}
