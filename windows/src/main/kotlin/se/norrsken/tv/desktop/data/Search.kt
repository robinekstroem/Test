package se.norrsken.tv.desktop.data

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.min

/**
 * Text som den jämförs i sökningen: små bokstäver utan accenter (é → e,
 * å/ä → a, ö → o), och allt som inte är bokstäver eller siffror blir ett
 * mellanslag. "Amélie (2001) [SE]" blir "amelie 2001 se".
 */
object SearchText {
    /**
     * Latinska bokstäver (under U+0250) utan accent, räknade en gång: "é" → "e",
     * "Å" → "a", "ø" → "o", "æ" → "ae", "ß" → "ss". Tom: inget som söks på.
     */
    private val latin: Array<String> = Array(LATIN_END) { code -> slowFold(code.toChar().toString()) }

    /** Övriga tecken (grekiska, kyrilliska …), räknade första gången de syns. */
    private val others = java.util.concurrent.ConcurrentHashMap<Char, String>()

    fun fold(text: String): String {
        if (text.isEmpty()) return ""
        val out = StringBuilder(text.length)
        var space = true
        for (ch in text) {
            val code = ch.code
            if (code < 128) {
                // Det vanliga: engelska bokstäver och siffror, direkt.
                when (ch) {
                    in 'a'..'z', in '0'..'9' -> { out.append(ch); space = false }
                    in 'A'..'Z' -> { out.append((code + 32).toChar()); space = false }
                    else -> if (!space) { out.append(' '); space = true }
                }
                continue
            }
            val mapped = if (code < LATIN_END) latin[code] else others.getOrPut(ch) { slowFold(ch.toString()) }
            when {
                mapped.isNotEmpty() -> { out.append(mapped); space = false }
                // Ett tecken som bara lägger en accent på bokstaven före: inget mellanrum.
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit
                !space -> { out.append(' '); space = true }
            }
        }
        val end = if (out.isNotEmpty() && out[out.length - 1] == ' ') out.length - 1 else out.length
        return out.substring(0, end)
    }

    /** Samma sak den långsamma vägen, ett tecken i taget: till tabellerna ovan. */
    private fun slowFold(text: String): String {
        val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
        val out = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
            when (ch) {
                'ø' -> out.append('o')
                'æ' -> out.append("ae")
                'œ' -> out.append("oe")
                'ß' -> out.append("ss")
                'đ' -> out.append('d')
                'ł' -> out.append('l')
                else -> if (ch.isLetterOrDigit()) out.append(ch)
            }
        }
        return out.toString()
    }

    private const val LATIN_END = 0x250
}

/**
 * En sökning. Varje ord i den ska finnas i namnet, i vilken ordning som helst:
 * i början av ett ord ("sist" i "Den sista vintern"), eller inuti ett ord från
 * tre bokstäver (sammansatta ord: "kalender" i "julkalendern"). Versaler,
 * accenter, å/ä/ö och skiljetecken spelar ingen roll ([SearchText]).
 *
 * [fuzzy]: ett stavfel tillåts i ord från fyra bokstäver ("stomen" hittar
 * "Stormen"), som när den vanliga sökningen inte hittar något.
 */
class SearchQuery(text: String, val fuzzy: Boolean = false) {
    val phrase: String = SearchText.fold(text)
    val words: List<String> = phrase.split(' ').filter { it.isNotEmpty() }.distinct()

    val isEmpty: Boolean get() = words.isEmpty()

    /** Ett stavfel kan tillåtas: något ord är långt nog. */
    val canFuzz: Boolean get() = !fuzzy && words.any { it.length >= FUZZY_FROM }

    /** [key] är en text vikt med [SearchText.fold]. Tom sökning: allt stämmer. */
    fun matches(key: String): Boolean = isEmpty || score(key) >= 0

    /**
     * Hur väl [key] (vikt med [SearchText.fold]) stämmer: högre är bättre,
     * under 0 inte alls. Hela namnet först, sedan namn som börjar med
     * sökningen, sedan ord för ord: hela ord före början av ord före inuti ord,
     * och orden i samma ordning som i sökningen före en annan ordning.
     */
    fun score(key: String): Int {
        if (isEmpty) return 0
        if (key.isEmpty()) return -1
        if (key == phrase) return 2000
        val starts = key.startsWith(phrase) && (key.length == phrase.length || key[phrase.length] == ' ')
        if (starts) return 1600 - min(key.length - phrase.length, 200)
        var total = 0
        var lastAt = -1
        var inOrder = true
        for (word in words) {
            val at = wordStart(key, word)
            val points = when {
                at >= 0 -> {
                    if (at < lastAt) inOrder = false
                    lastAt = at
                    val end = at + word.length
                    if (end == key.length || key[end] == ' ') 100 else 70
                }
                word.length >= INSIDE_FROM && key.indexOf(word) >= 0 -> {
                    val inside = key.indexOf(word)
                    if (inside < lastAt) inOrder = false
                    lastAt = inside
                    35
                }
                fuzzy && word.length >= FUZZY_FROM && nearWord(key, word) -> 15
                else -> return -1
            }
            total += points
        }
        val phraseBonus = if (words.size > 1 && key.contains(phrase)) 300 else 0
        val startBonus = if (key.startsWith(words[0])) 120 else 0
        return 500 + total + phraseBonus + startBonus + (if (inOrder) 60 else 0) - min(key.length / 4, 60)
    }

    /**
     * De som stämmer med sökningen, i listans ordning. Hittar den vanliga
     * sökningen inget tillåts ett stavfel. [key]: namnet vikt med [SearchText.fold].
     */
    fun <T> filter(list: List<T>, key: (T) -> String): List<T> {
        if (isEmpty) return list
        val found = list.filter { score(key(it)) >= 0 }
        if (found.isNotEmpty() || !canFuzz) return found
        val loose = SearchQuery(phrase, fuzzy = true)
        return list.filter { loose.score(key(it)) >= 0 }
    }

    /**
     * Listan med de bästa träffarna först; lika bra behåller sin ordning (den
     * valda sorteringen). [title]: det rena namnet ("Pressure", utan
     * leverantörens taggar), [key]: hela namnet vikt med [SearchText.fold].
     */
    fun <T> rank(list: List<T>, title: (T) -> String, key: (T) -> String): List<T> {
        if (isEmpty || list.size < 2) return list
        val loose = if (fuzzy) this else SearchQuery(phrase, fuzzy = true)
        // Väldigt många träffar (en bokstav): bara hela namnet, så att det går fort.
        val byTitles = list.size <= RANK_TITLES_UP_TO
        val scores = IntArray(list.size)
        for ((index, item) in list.withIndex()) {
            val byName = loose.score(key(item)).let { if (it >= 0) it - 40 else it }
            scores[index] = if (byTitles) maxOf(loose.score(SearchText.fold(title(item))), byName) else byName
        }
        return list.indices.sortedByDescending { scores[it] }.map { list[it] }
    }

    private companion object {
        /** Inuti ord från så här många bokstäver. */
        const val INSIDE_FROM = 3

        /** Ett stavfel i ord från så här många bokstäver. */
        const val FUZZY_FROM = 4

        /** Upp till så här många träffar jämförs också med det rena namnet. */
        const val RANK_TITLES_UP_TO = 3000
    }
}

/** Var [word] börjar ett ord i [key], eller -1. */
private fun wordStart(key: String, word: String): Int {
    var from = 0
    while (true) {
        val at = key.indexOf(word, from)
        if (at < 0) return -1
        if (at == 0 || key[at - 1] == ' ') return at
        from = at + 1
    }
}

/** Något ord i [key] är [word] med ett stavfel (två i långa ord): en bokstav fel, för mycket eller saknas. */
private fun nearWord(key: String, word: String): Boolean {
    val limit = if (word.length >= 9) 2 else 1
    var start = 0
    while (start <= key.length) {
        var end = key.indexOf(' ', start)
        if (end < 0) end = key.length
        if (end > start) {
            val candidate = key.substring(start, end)
            if (abs(candidate.length - word.length) <= limit && candidate[0] == word[0] && editDistance(candidate, word, limit) <= limit) return true
            // Också början av ett längre ord: "stomen" i "stormens".
            if (candidate.length > word.length + limit) {
                val head = candidate.substring(0, word.length)
                if (head[0] == word[0] && editDistance(head, word, limit) <= limit) return true
            }
        }
        start = end + 1
    }
    return false
}

/** Levenshteinavståndet, men slutar räkna när det blir större än [limit]. */
private fun editDistance(a: String, b: String, limit: Int): Int {
    if (a == b) return 0
    var previous = IntArray(b.length + 1) { it }
    var current = IntArray(b.length + 1)
    for (i in 1..a.length) {
        current[0] = i
        var best = current[0]
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
            if (current[j] < best) best = current[j]
        }
        if (best > limit) return limit + 1
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length]
}
