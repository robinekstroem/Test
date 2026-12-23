package se.norrsken.tv.desktop.data

/** Grupp för allt leverantören inte satt någon kategori på. */
const val UNCATEGORIZED = "Okategoriserat"

enum class SourceType(val label: String) {
    M3U("M3U"),
    XTREAM("Xtream"),
}

/**
 * En källa användaren lagt till. Motsvarar PlaylistEntity i Android-appen.
 *
 * Inloggningsuppgifter ligger aldrig i klartext på disk: [secret] är
 * krypterad med Windows DPAPI, se [SecretBox].
 */
data class Source(
    val id: String,
    val name: String,
    val type: SourceType,
    /** M3U: adressen med inloggningen maskerad, bara för visning. Xtream: serverns bas-URL. */
    val displayUrl: String,
    val username: String? = null,
    /** Krypterat: Xtream-lösenordet, eller hela M3U-adressen. */
    val secret: String? = null,
    /**
     * Filändelse för Xtream-live, "ts" eller "m3u8". TS som standard här:
     * VLC spelar rå TS stabilare än HLS — tvärtom mot ExoPlayer på Android,
     * där m3u8 är standard.
     */
    val liveExtension: String = "ts",
    /** När allt (kanaler, filmer, serier) senast hämtades: Uppdatera, eller när källan lades till. */
    val lastSyncUtc: Long? = null,
    /** När kanallistan senast hämtades, av sig själv en gång per dygn eller med allt det andra. */
    val channelsSyncUtc: Long? = null,
)

data class LiveChannel(
    val key: String,
    val sourceId: String,
    val name: String,
    val group: String,
    val logo: String?,
    val number: Int?,
    val epgId: String?,
    /** M3U: hela adressen. Xtream: null — byggs vid uppspelning ur [streamId]. */
    val url: String?,
    val streamId: Int?,
) {
    /**
     * Namnet som sökningen jämför med ([SearchText.fold]). Räknas fram första
     * gången det behövs (oftast i bakgrunden efter starten), inte när
     * biblioteket läses: då går starten fortare.
     */
    private var folded: String? = null
    val searchKey: String
        get() = folded ?: SearchText.fold(name).also { folded = it }
}

data class Movie(
    val key: String,
    val sourceId: String,
    val streamId: Int,
    val name: String,
    val group: String,
    val poster: String?,
    val rating: Double?,
    val addedUtc: Long,
    val extension: String,
) {
    /**
     * Namnet som sökningen jämför med ([SearchText.fold]). Räknas fram första
     * gången det behövs (oftast i bakgrunden efter starten), inte när
     * biblioteket läses: då går starten fortare.
     */
    private var folded: String? = null
    val searchKey: String
        get() = folded ?: SearchText.fold(name).also { folded = it }

    private var yearCache: Int = YEAR_UNKNOWN

    /** Årtalet ur namnet, där leverantören satt ett: "Dune: Part Two (2024)". Räknas första gången. */
    val year: Int?
        get() {
            var y = yearCache
            if (y == YEAR_UNKNOWN) {
                y = titleYear(name) ?: YEAR_NONE
                yearCache = y
            }
            return if (y == YEAR_NONE) null else y
        }
}

private const val YEAR_UNKNOWN = Int.MIN_VALUE
private const val YEAR_NONE = Int.MIN_VALUE + 1

/** Senaste året som räknas som ett årtal i ett namn: nästa år ("Blade Runner 2049" är ingen framtidsfilm). */
private val latestYear = java.time.Year.now().value + 1

/**
 * Årtalet sist i namnet: "Dune (2024)", "Dune [2024]", "Dune - 2024", "Dune 2024".
 * Fyra siffror som börjar med 19 eller 20, efter början, ett mellanslag eller
 * något av ( [ - – |, och bara en hake och mellanslag efter. Utan reguljära
 * uttryck: det körs för varje film.
 */
internal fun titleYear(name: String): Int? {
    var end = name.length
    while (end > 0 && isRegexSpace(name[end - 1])) end--
    if (end > 0 && (name[end - 1] == ')' || name[end - 1] == ']')) end--
    val start = end - 4
    if (start < 0) return null
    val c0 = name[start]
    val c1 = name[start + 1]
    if (!((c0 == '1' && c1 == '9') || (c0 == '2' && c1 == '0'))) return null
    val c2 = name[start + 2]
    val c3 = name[start + 3]
    if (c2 !in '0'..'9' || c3 !in '0'..'9') return null
    if (start > 0) {
        val before = name[start - 1]
        if (!(isRegexSpace(before) || before == '(' || before == '[' || before == '-' || before == '–' || before == '|')) return null
    }
    val year = (c0 - '0') * 1000 + (c1 - '0') * 100 + (c2 - '0') * 10 + (c3 - '0')
    return year.takeIf { it <= latestYear }
}

/** Som \s i ett reguljärt uttryck: mellanslag, tabb, radbrytningar. */
private fun isRegexSpace(c: Char): Boolean =
    c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == '\u000B' || c == '\u000C'

data class Series(
    val key: String,
    val sourceId: String,
    val seriesId: Int,
    val name: String,
    val group: String,
    val cover: String?,
    val backdrop: String?,
    val plot: String?,
    val genre: String?,
    val releaseDate: String?,
    val rating: Double?,
    /** YouTube-id eller adress, som leverantören anger den. */
    val trailer: String? = null,
    /** När leverantören senast ändrade serien. 0: okänt. */
    val addedUtc: Long = 0L,
) {
    /**
     * Namnet som sökningen jämför med ([SearchText.fold]). Räknas fram första
     * gången det behövs (oftast i bakgrunden efter starten), inte när
     * biblioteket läses: då går starten fortare.
     */
    private var folded: String? = null
    val searchKey: String
        get() = folded ?: SearchText.fold(name).also { folded = it }

    val year: String?
        get() = releaseDate?.take(4)?.takeIf { it.length == 4 && it.all { c -> c.isDigit() } }
}

/** Allt en källa gav vid senaste importen, i leverantörens ordning. */
class SourceContent(
    val channels: List<LiveChannel>,
    val movies: List<Movie>,
    val series: List<Series>,
    val liveGroups: List<String>,
    val movieGroups: List<String>,
    val seriesGroups: List<String>,
    val epgUrl: String?,
)

/**
 * Alla källor ihopslagna — det skärmarna ser.
 *
 * Vanlig klass, inte data class, med flit: Compose jämför nycklar och
 * state med equals, och en data class med 20 000 kanaler skulle då jämföras
 * element för element vid varje tangenttryckning i sökfältet.
 */
class Library(
    val channels: List<LiveChannel> = emptyList(),
    val movies: List<Movie> = emptyList(),
    val series: List<Series> = emptyList(),
    val liveGroups: List<String> = emptyList(),
    val movieGroups: List<String> = emptyList(),
    val seriesGroups: List<String> = emptyList(),
    val liveCounts: Map<String, Int> = emptyMap(),
    val movieCounts: Map<String, Int> = emptyMap(),
    val seriesCounts: Map<String, Int> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = channels.isEmpty() && movies.isEmpty() && series.isEmpty()

    companion object {
        fun merge(contents: List<SourceContent>): Library {
            val channels = contents.flatMap { it.channels }
            val movies = contents.flatMap { it.movies }
            val series = contents.flatMap { it.series }
            val liveCounts = channels.groupingBy { it.group }.eachCount()
            val movieCounts = movies.groupingBy { it.group }.eachCount()
            val seriesCounts = series.groupingBy { it.group }.eachCount()
            return Library(
                channels = channels,
                movies = movies,
                series = series,
                liveGroups = orderedGroups(contents.flatMap { it.liveGroups }, liveCounts),
                movieGroups = orderedGroups(contents.flatMap { it.movieGroups }, movieCounts),
                seriesGroups = orderedGroups(contents.flatMap { it.seriesGroups }, seriesCounts),
                liveCounts = liveCounts,
                movieCounts = movieCounts,
                seriesCounts = seriesCounts,
            )
        }

        /**
         * Leverantörens ordning först. Grupper som bara finns på objekten —
         * t.ex. ett category_id som inte stod i kategorilistan — hamnar sist.
         * Tomma grupper visas inte: en kategori utan innehåll är en återvändsgränd.
         */
        private fun orderedGroups(declared: List<String>, counts: Map<String, Int>): List<String> {
            val result = LinkedHashSet<String>()
            declared.forEach { if ((counts[it] ?: 0) > 0) result += it }
            result += counts.keys
            return result.toList()
        }
    }
}
