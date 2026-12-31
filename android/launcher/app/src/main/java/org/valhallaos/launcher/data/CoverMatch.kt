package org.valhallaos.launcher.data

import java.text.Normalizer
import kotlin.math.ln

/** One picture offered by a source: what it is called and how to fetch it. */
data class CoverEntry(val name: String, val ref: String)

/**
 * Finds the box art of a ROM by name. File names in the wild carry languages,
 * groups and sites, so words are compared, rare ones weighing more. A wrong
 * cover is worse than none: numbers must agree and weak matches are refused.
 * Pure Kotlin, so it can be tested without Android.
 */
class CoverMatch(entries: List<CoverEntry>) {

    private class Known(val entry: CoverEntry, val words: List<String>, val set: Set<String>, val numbers: Set<String>) {
        val glued = words.joinToString("")
    }

    private val known = entries.map {
        val words = words(it.name)
        Known(it, words, words.toSet(), numbers(words))
    }.filter { it.words.isNotEmpty() }
    private val byWord = HashMap<String, MutableList<Known>>().apply {
        known.forEach { k -> k.set.forEach { getOrPut(it) { mutableListOf() } += k } }
    }

    private fun weight(word: String) = ln(1.0 + known.size / (1.0 + (byWord[word]?.size ?: 0)))

    fun find(title: String): CoverEntry? {
        val words = words(title)
        if (words.isEmpty()) return null
        // Some files are only called by the code of the game: "hr-bbnga".
        words.singleOrNull()?.let { code -> known.firstOrNull { it.entry.ref.equals(code, ignoreCase = true) } }
            ?.let { return it.entry }
        // "Little Big Planet" and "LittleBigPlanet".
        val glued = words.joinToString("")
        known.filter { it.words != words && it.glued == glued }.maxByOrNull { region(it.entry.name) }
            ?.takeIf { known.none { k -> k.words == words } }?.let { return it.entry }
        val set = words.toSet()
        val numbers = numbers(words)
        val total = set.sumOf(::weight)
        return set.flatMap { byWord[it].orEmpty() }.distinct()
            .filter { it.numbers == numbers }
            .map { k ->
                val shared = k.set.filter { it in set }.sumOf(::weight)
                var score = 2 * shared / (total + k.set.sumOf(::weight))
                // "Crash Bandicoot 2" for "Crash Bandicoot 2 - Cortex Strikes Back", and the reverse.
                if (minOf(words.size, k.words.size) >= 2 && (starts(words, k.words) || starts(k.words, words))) {
                    score = maxOf(score, ENOUGH)
                }
                if (k.words == words) score = 2.0
                k to score
            }
            .filter { it.second >= ENOUGH }
            .maxWithOrNull(
                compareBy<Pair<Known, Double>> { it.second }.thenBy { -it.first.set.size }
                    .thenBy { region(it.first.entry.name) }.thenBy { -it.first.entry.name.length },
            )?.first?.entry
    }

    /** The game's own name for a file called by its code or by exactly these words; a near match is no name. */
    fun official(title: String): String? {
        val words = words(title)
        val code = words.singleOrNull()
        val name = known.firstOrNull { code != null && it.entry.ref.equals(code, ignoreCase = true) }?.entry?.name
            ?: known.filter { it.words == words }.minByOrNull { it.entry.name.length }?.entry?.name
            ?: return null
        if (name.any(Char::isLowerCase)) return name
        return name.split(' ').joinToString(" ") { if (it.length > 3) it.take(1) + it.drop(1).lowercase() else it }
    }

    private fun starts(long: List<String>, short: List<String>) =
        long.size >= short.size && long.subList(0, short.size) == short

    companion object {
        private const val ENOUGH = 0.75
        private val tags = Regex("""[(\[][^)\]]*[)\]]""")
        private val sites = Regex("""\S+\.(?:com|net|org)\b""")
        private val group = Regex("^(?:v|hr|sxs)-") // release groups: "v-hades_ii"
        private val accents = Regex("\\p{M}+")
        private val quotes = Regex("['’`´]")
        private val other = Regex("[^a-z0-9]+")
        private val noise = setOf("the", "a", "an", "of", "and", "eshop", "nsp", "xci", "base", "dub", "dublado", "psp")
        private val roman = mapOf(
            "2nd" to "2", "second" to "2", "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9",
        )
        private val short = mapOf(
            "re" to listOf("resident", "evil"), "pes" to listOf("pro", "evolution", "soccer"),
            "gta" to listOf("grand", "theft", "auto"), "nfs" to listOf("need", "for", "speed"),
        )
        private val glued = Regex("^(re|pes|gta)(\\d+)$") // "RE1"

        fun words(title: String): List<String> {
            val plain = Normalizer.normalize(title.substringBefore(" · Disco "), Normalizer.Form.NFD)
                .replace(accents, "").lowercase()
            return plain.replace(tags, " ").replace(sites, " ").trim().replace(group, "")
                .replace(quotes, "").split(other)
                .flatMap { w -> glued.find(w)?.destructured?.toList() ?: listOf(w) }
                .flatMap { short[it] ?: listOf(roman[it] ?: it) }
                .filter { it.isNotEmpty() && it !in noise && it != "1" }
        }

        private fun numbers(words: List<String>) = words.filter { w -> w.all(Char::isDigit) }.toSet()

        private fun region(name: String): Int = when {
            Regex("""\((?:[^)]*, )?(?:Demo|Beta|Proto|Sample)""").containsMatchIn(name) -> -1
            "USA" in name -> 3
            "World" in name -> 2
            "Europe" in name -> 1
            else -> 0
        }
    }
}
