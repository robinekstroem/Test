package se.norrsken.tv.desktop.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

class TmdbKeyException : IOException("TMDB godkände inte nyckeln.")
class TmdbBusyException : IOException("TMDB ber appen vänta en stund.")

/** Det TMDB vet om en film eller serie. id 0: sökt men inte hittad. */
data class TmdbFacts(
    val id: Int,
    /** Svenska genrenamn, kommaseparerade: "Drama, Komedi". */
    val genres: String = "",
    val rating: Double? = null,
    val votes: Int = 0,
    val popularity: Double = 0.0,
    val overview: String? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val year: Int? = null,
    val checkedUtc: Long = 0L,
    /** Vilken version av sökningen som gav svaret. Inte hittade söks om när sökningen blivit bättre. */
    val matcher: Int = 0,
    /**
     * Namn och år stämmer så väl att TMDB:s omslag visas före leverantörens.
     * En lösare träff — bara årtalet, eller samma namn men ett annat år —
     * ger fakta och betyg, men leverantörens omslag går före.
     */
    val sure: Boolean = false,
) {
    val found: Boolean get() = id > 0
}

/**
 * Betyget så som IMDb räknar sin topplista: få röster drar betyget mot
 * medel. En okänd film med 10 av 10 från tre röster hamnar då inte före
 * en känd med 8,5 från tiotusentals.
 */
fun weightedScore(rating: Double?, votes: Int): Double? {
    if (rating == null) return null
    val weight = 300.0
    val mean = 6.4
    return (votes / (votes + weight)) * rating + (weight / (votes + weight)) * mean
}

/**
 * Leverantörernas namn är fulla av taggar: "Hugo och Josefin [SE] [Multi-Sub] [1967]",
 * "SE - Dune: Part Two (2024) 4K". TMDB vill ha titel och år var för sig.
 */
object TitleCleaner {
    private val quality = Regex(
        """(?i)\b(?:4k|uhd|fhd|hdr10\+?|hdr|dolby ?vision|hevc|h\.?26[45]|x26[45]|2160p|1080p|720p|480p|blu-?ray|bdrip|brrip|web-?dl|webrip|hdrip|dvdrip|hdtv|remux|10bit|aac|ac3|dts|atmos|multi[- ]?subs?|dual[- ]audio|dubbed|dubbad)\b""",
    )
    // Språk utanför hakparentes: "Frost (Svenskt tal)", "Dune Swe Sub".
    private val language = Regex(
        """(?i)\b(?:svenskt tal|sv\.? ?tal|svensk text|sv\.? ?text|swe(?:dish)? (?:subs?|subbed|dub|dubbed|tal|text)|eng(?:lish)? subs?)\b""",
    )
    // Det som blir kvar av "(Svenskt tal)": tomma parenteser.
    private val emptyBrackets = Regex("""\(\s*\)|\[\s*\]""")
    // Utgåvor av samma film, sist i namnet: "Avatar Extended Edition". "Uncut Gems" får vara.
    private val edition = Regex(
        """(?i)\s*\b(?:extended(?: (?:cut|edition|version))?|director'?s cut|uncut(?: version)?|unrated(?: version| cut)?|theatrical (?:cut|version)|remastered|special edition|collector'?s edition|ultimate edition|(?:\d{1,3}(?:th|st|nd|rd)? )?anniversary edition|imax edition)\s*$""",
    )
    // Språkkod sist: "Dune - SE", "Frost | NORDIC".
    private val trailingTag = Regex("""\s*[-|]\s*(?:SE|SV|SWE|NO|DK|FI|EN|ENG|NORDIC|MULTI|SUBS?|DUB)\s*$""")
    // Land i parentes: "The Office (US)".
    private val countryParen = Regex("""\s*\((?:US|UK|GB|SE|NO|DK|FI|AU|CA|NZ|IE)\)\s*""")
    // Säsong i seriens namn: "Breaking Bad S01", "Bron Säsong 2".
    private val season = Regex("""(?i)\b(?:s\d{1,2}(?: ?e\d{1,3})?(?:\s*-\s*s\d{1,2})?|season \d{1,2}|säsong \d{1,2}|säs\.? ?\d{1,2})\b""")
    // ] och } som tecken skrivs \] och \}: Androids reguljära uttryck kräver det.
    private val bracketed = Regex("""\[[^\]]*\]|\{[^}]*\}|\((?:19|20)\d{2}\)""")
    private val prefix = Regex("""^\s*[A-Z]{2,4}\s*[-|:]\s+""")
    // Julkalendrar: "22/12: It's a Wonderful Life", "1.12 - Elf". Inte "9/11" eller "12/12/12".
    private val calendarDay = Regex("""^\s*\d{1,2}\s*[/.]\s*\d{1,2}\s*[:.\-–|]+\s*""")
    private val bareYear = Regex("""[\s\-–|]+(?:19|20)\d{2}\s*$""")
    private val spaces = Regex("""\s{2,}""")

    /**
     * Rensade namn, ett per namn i biblioteket: samma namn rensas annars på
     * flera ställen vid varje start (startsidan, versionerna, TMDB, genrerna),
     * och rensningen är det tyngsta i dem.
     */
    private val cleaned = java.util.concurrent.ConcurrentHashMap<String, Pair<String, Int?>>()

    fun searchTitle(name: String): Pair<String, Int?> = cleaned[name] ?: clean(name).also { cleaned[name] = it }

    /** Ett namn som rensades förra gången ([NameCache]): behöver inte rensas om. */
    internal fun remember(name: String, value: Pair<String, Int?>) {
        cleaned.putIfAbsent(name, value)
    }

    private fun clean(name: String): Pair<String, Int?> {
        val withoutQuality = emptyBrackets.replace(language.replace(quality.replace(name, " "), " "), " ")
        val year = titleYear(withoutQuality.trim())
        var title = bracketed.replace(withoutQuality, " ")
        title = calendarDay.replace(title, "")
        title = prefix.replace(title, "")
        // Årtalet i slutet tas bara bort om det faktiskt var ett år: "Blade Runner 2049" behåller sitt.
        if (year != null) title = bareYear.replace(title.trimEnd(), "")
        title = spaces.replace(title, " ").trim().trim('-', '|', ':', '–').trim()
        return title to year
    }

    fun normalize(text: String): String = text.lowercase().filter { it.isLetterOrDigit() }

    private val word = Regex("""[\p{L}\p{N}]+""")
    private val romans = mapOf("ii" to "2", "iii" to "3", "iv" to "4", "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9")

    /**
     * Talen i en titel, romerska som vanliga: "Frozen II" och "Frost 2" har
     * samma, "Toy Story 2" och "Toy Story 3" inte. Uppföljare med nästan
     * samma namn blandas då inte ihop.
     */
    fun numbersOf(title: String): List<String> = word.findAll(title.lowercase()).mapNotNull { match ->
        val w = match.value
        if (w.all { it.isDigit() }) w.trimStart('0').ifEmpty { "0" } else romans[w]
    }.toList()

    /**
     * Titeln så som TMDB söks: utan utgåva ("Extended Edition"), utan
     * språkkod sist ("- SE"), utan land ("(US)") och, för serier, utan
     * säsong ("S01"). Bara för sökningen: titeln som versionerna grupperas
     * efter behåller dem.
     */
    fun queryTitle(kind: String, title: String): String {
        var t = edition.replace(title, "")
        t = trailingTag.replace(t, "")
        t = countryParen.replace(t, " ")
        if (kind == "tv") t = season.replace(t, " ")
        t = spaces.replace(t, " ").trim().trim('-', '|', ':', '–').trim()
        return t.ifBlank { title }
    }

    /**
     * Titeln pekar ut en del eller en särskild utgåva — "Bron S02", "Avatar
     * Extended Edition" — och är alltså inte samma sak som huvudtiteln, även
     * om TMDB hittar samma film eller serie för båda.
     */
    fun isPart(title: String): Boolean = season.containsMatchIn(title) || edition.containsMatchIn(title)

    /**
     * Hur lika två normaliserade titlar stavas, 0–1: andelen gemensamma
     * bokstavspar. "harrypotterochdevisessten" och "harrypotterdevisessten"
     * ligger nära, två olika filmer långt ifrån.
     */
    fun similarity(a: String, b: String): Double {
        if (a == b) return if (a.isEmpty()) 0.0 else 1.0
        if (a.length < 2 || b.length < 2) return 0.0
        val pairs = HashMap<String, Int>()
        for (i in 0 until a.length - 1) pairs.merge(a.substring(i, i + 2), 1, Int::plus)
        var shared = 0
        for (i in 0 until b.length - 1) {
            val pair = b.substring(i, i + 2)
            val left = pairs[pair] ?: 0
            if (left > 0) {
                shared++
                pairs[pair] = left - 1
            }
        }
        return 2.0 * shared / (a.length - 1 + b.length - 1)
    }
}

/**
 * TMDB:s öppna API, med användarens egen gratisnyckel. Både den korta
 * API-nyckeln och den långa läsnyckeln fungerar.
 */
class TmdbClient(private val key: String) {
    private val bearer = key.startsWith("eyJ")

    fun check() {
        get("configuration", emptyMap())
    }

    /** Genrernas id och svenska namn. kind: "movie" eller "tv". */
    fun genres(kind: String): Map<Int, String> {
        val array = get("genre/$kind/list", mapOf("language" to "sv-SE")).optJSONArray("genres") ?: return emptyMap()
        return (0 until array.length())
            .mapNotNull { index -> array.optJSONObject(index) }
            .associate { it.optInt("id") to it.optString("name", "") }
    }

    /**
     * Bästa träffen för en titel, eller en post med id 0 om ingen stämmer.
     * Hittas inget söks titelns delar för sig — huvudtiteln före ett
     * kolon eller streck, eller det efter — men då krävs att namnet verkligen
     * stämmer, så att en kort titel inte ger en annan film.
     */
    fun search(kind: String, cleaned: String, year: Int?, genreNames: Map<Int, String>): TmdbFacts {
        val title = TitleCleaner.queryTitle(kind, cleaned)
        val hit = pick(kind, query(kind, title, year), title, year, strict = false)
            ?: (if (year != null) pick(kind, query(kind, title, null), title, year, strict = false) else null)
            ?: variants(title).firstNotNullOfOrNull { alternative ->
                pick(kind, query(kind, alternative, year), alternative, year, strict = true)
                    ?: if (year != null) pick(kind, query(kind, alternative, null), alternative, year, strict = true) else null
            }
        return hit?.let { toFacts(kind, it.found, genreNames, sure = it.sure && !it.part) }
            ?: TmdbFacts(id = 0, checkedUtc = System.currentTimeMillis(), matcher = MATCHER)
    }

    /**
     * Filmen med TMDB-id [id], med samma fakta som en sökning ger. Säker,
     * eftersom id:t redan är känt (regissörernas filmer i Samlingar).
     */
    fun movie(id: Int, genreNames: Map<Int, String>): TmdbFacts {
        val o = get("movie/$id", mapOf("language" to "sv-SE"))
        // Detaljerna har genrerna som id och namn; sökningens svar bara id:n, som toFacts läser.
        if (!o.has("genre_ids")) {
            val ids = JSONArray()
            val genres = o.optJSONArray("genres")
            if (genres != null) for (i in 0 until genres.length()) genres.optJSONObject(i)?.let { ids.put(it.optInt("id")) }
            o.put("genre_ids", ids)
        }
        return toFacts("movie", o, genreNames, sure = true)
    }

    /**
     * Säsongens avsnitt hos TMDB: namn, handling, bild, datum och längd, på
     * svenska. Saknas namn eller handling på svenska tas de engelska.
     */
    fun season(tvId: Int, season: Int): List<TmdbEpisode> {
        val swedish = episodesOf(get("tv/$tvId/season/$season", mapOf("language" to "sv-SE")), season)
        if (swedish.none { it.overview == null || it.name == null }) return swedish
        val english = runCatching { episodesOf(get("tv/$tvId/season/$season", mapOf("language" to "en-US")), season) }
            .getOrDefault(emptyList())
            .associateBy { it.number }
        return swedish.map { episode ->
            val other = english[episode.number] ?: return@map episode
            episode.copy(name = episode.name ?: other.name, overview = episode.overview ?: other.overview)
        }
    }

    private fun episodesOf(o: JSONObject, season: Int): List<TmdbEpisode> {
        val array = o.optJSONArray("episodes") ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }.map { e ->
            TmdbEpisode(
                season = season,
                number = e.optInt("episode_number"),
                // "Avsnitt 3" säger inget: hellre ett riktigt namn på engelska.
                name = e.optString("name", "").trim().takeUnless { it.isEmpty() || GENERIC_EPISODE.matches(it) },
                overview = e.optString("overview", "").trim().ifEmpty { null },
                still = e.optString("still_path", "").ifBlank { null }?.let { IMAGES + "w300" + it },
                airDate = e.optString("air_date", "").ifBlank { null },
                runtimeMinutes = e.optInt("runtime", 0).takeIf { it > 0 },
            )
        }
    }

    /** [part]: hittad på en del av titeln. Då räknas träffen aldrig som säker. */
    private class Match(val found: JSONObject, val sure: Boolean, val part: Boolean)

    /** Andra sätt att skriva titeln: delarna kring ett kolon eller streck, "&" som "and" och "och". */
    private fun variants(title: String): List<String> {
        val list = ArrayList<String>(3)
        Regex("""\s+[-–]\s+|:\s+""").find(title)?.let { separator ->
            title.substring(0, separator.range.first).trim().takeIf { it.length >= 4 }?.let { list += it }
            title.substring(separator.range.last + 1).trim().takeIf { it.length >= 4 }?.let { list += it }
        }
        if ('&' in title) {
            list += title.replace("&", "and")
            list += title.replace("&", "och")
        }
        return list.distinct().filter { it != title }
    }

    private fun query(kind: String, title: String, year: Int?): List<JSONObject> {
        val params = linkedMapOf("query" to title, "language" to "sv-SE", "include_adult" to "false")
        if (year != null) params[if (kind == "movie") "year" else "first_air_date_year"] = year.toString()
        val results = get("search/$kind", params).optJSONArray("results") ?: return emptyList()
        return (0 until minOf(results.length(), 10)).mapNotNull { results.optJSONObject(it) }
    }

    /**
     * Samma år och titel först, sedan året ±1, sedan samma titel; sedan den
     * titel som stavas mest likt (skiljetecken, "och", en undertitel), och
     * sist bara om träffen är ensam. [strict]: bara när namnet stämmer.
     */
    private fun pick(kind: String, candidates: List<JSONObject>, title: String, year: Int?, strict: Boolean): Match? {
        if (candidates.isEmpty()) return null
        val wanted = TitleCleaner.normalize(title)
        if (wanted.isEmpty()) return null
        val wantedNumbers = TitleCleaner.numbersOf(title)
        fun yearOf(o: JSONObject): Int? = o.optString(if (kind == "movie") "release_date" else "first_air_date", "").take(4).toIntOrNull()
        fun rawNames(o: JSONObject): List<String> = listOf(
            o.optString(if (kind == "movie") "title" else "name", ""),
            o.optString(if (kind == "movie") "original_title" else "original_name", ""),
        )
        fun names(o: JSONObject): List<String> = rawNames(o).map { TitleCleaner.normalize(it) }
        fun alike(o: JSONObject): Double = names(o).maxOf { TitleCleaner.similarity(wanted, it) }
        fun sameTitle(o: JSONObject): Boolean = wanted in names(o)
        fun sameNumbers(o: JSONObject): Boolean = rawNames(o).any { TitleCleaner.numbersOf(it) == wantedNumbers }
        fun closeYear(o: JSONObject): Boolean = year == null || yearOf(o)?.let { abs(it - year) <= 1 } != false
        fun match(o: JSONObject, sure: Boolean) = Match(o, sure, part = strict)

        candidates.firstOrNull { year != null && yearOf(it) == year && sameTitle(it) }?.let { return match(it, sure = true) }
        if (!strict) {
            // Sökt med årtalet: TMDB:s första träff det året, även när den heter något annat här.
            candidates.firstOrNull { o -> year != null && yearOf(o)?.let { abs(it - year) <= 1 } == true }
                ?.let { return match(it, sure = alike(it) >= 0.6 && sameNumbers(it)) }
        }
        // Leverantörens årtal kan vara fel: samma titel räcker, utom när bara en del av titeln söktes.
        candidates.firstOrNull { sameTitle(it) && (!strict || closeYear(it)) }?.let { o ->
            // Utan årtal och med flera filmer med samma namn (nyinspelningar) vet man inte vilken.
            val alone = year != null || candidates.count { sameTitle(it) } == 1
            return match(o, sure = closeYear(o) && alone)
        }
        // Mest lika stavning, med året och TMDB:s egen ordning som avgörande. Talen måste
        // stämma: "Toy Story 3" blir aldrig "Toy Story 2".
        var best: JSONObject? = null
        var bestScore = 0.0
        candidates.forEachIndexed { index, o ->
            if (!sameNumbers(o)) return@forEachIndexed
            val similar = alike(o)
            val found = yearOf(o)
            val yearScore = if (year == null || found == null) {
                0.0
            } else {
                when (abs(found - year)) {
                    0 -> 0.15
                    1 -> 0.08
                    else -> -0.4
                }
            }
            val score = similar + yearScore + 0.04 * (candidates.size - index) / candidates.size
            if (similar >= (if (strict) 0.86 else 0.72) && score > bestScore) {
                best = o
                bestScore = score
            }
        }
        val chosen = best
        if (chosen != null && bestScore >= (if (strict) 0.9 else 0.78)) return match(chosen, sure = true)
        if (strict) return null
        return candidates.singleOrNull()?.takeIf { closeYear(it) }?.let { match(it, sure = alike(it) >= 0.6 && sameNumbers(it)) }
    }

    private fun toFacts(kind: String, o: JSONObject, genreNames: Map<Int, String>, sure: Boolean): TmdbFacts {
        val ids = o.optJSONArray("genre_ids")
        val genres = ids?.let { array -> (0 until array.length()).mapNotNull { genreNames[array.optInt(it)] } }.orEmpty()
        val id = o.optInt("id")
        val ownChoice = o.optString("poster_path", "").ifBlank { null }?.let { IMAGES + "w342" + it }
        return TmdbFacts(
            id = id,
            genres = genres.joinToString(", "),
            rating = o.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
            votes = o.optInt("vote_count", 0),
            popularity = o.optDouble("popularity", 0.0),
            overview = o.optString("overview", "").ifBlank { null },
            poster = preferredPoster(kind, id, ownChoice),
            backdrop = o.optString("backdrop_path", "").ifBlank { null }?.let { IMAGES + "w1280" + it },
            year = o.optString(if (kind == "movie") "release_date" else "first_air_date", "").take(4).toIntOrNull(),
            checkedUtc = System.currentTimeMillis(),
            matcher = MATCHER,
            sure = sure,
        )
    }

    /**
     * Omslaget i den ordning man vill ha det: på svenska om det finns, annars
     * på engelska, annars [ownChoice] — TMDB:s eget val, på något annat språk
     * — och sist ett omslag utan text. Bland flera på samma språk vinner det
     * som fått bäst betyg hos TMDB.
     */
    private fun preferredPoster(kind: String, id: Int, ownChoice: String?): String? {
        if (id <= 0) return ownChoice
        val posters = try {
            get("$kind/$id/images", mapOf("include_image_language" to "sv,en,null")).optJSONArray("posters")
        } catch (busy: TmdbBusyException) {
            throw busy
        } catch (refused: TmdbKeyException) {
            throw refused
        } catch (error: Exception) {
            // Bilderna gick inte att hämta just nu: TMDB:s eget val duger tills vidare.
            null
        } ?: return ownChoice
        fun rank(o: JSONObject): Int = when (o.optString("iso_639_1", "")) {
            "sv" -> 0
            "en" -> 1
            else -> 2
        }
        val sorted = (0 until posters.length())
            .mapNotNull { posters.optJSONObject(it) }
            .filter { it.optString("file_path", "").isNotBlank() }
            .sortedWith(
                compareBy<JSONObject> { rank(it) }
                    .thenByDescending { it.optDouble("vote_average", 0.0) }
                    .thenByDescending { it.optInt("vote_count", 0) },
            )
        val best = sorted.firstOrNull()
        return when {
            best != null && rank(best) < 2 -> IMAGES + "w342" + best.optString("file_path")
            ownChoice != null -> ownChoice
            best != null -> IMAGES + "w342" + best.optString("file_path")
            else -> null
        }
    }

    /**
     * En titel som hittades med förra sökningen: bara omslaget väljs om, i
     * ordningen svenska, engelska, annat — allt annat stämmer redan.
     */
    fun withPreferredPoster(kind: String, facts: TmdbFacts): TmdbFacts = facts.copy(
        poster = preferredPoster(kind, facts.id, facts.poster),
        matcher = MATCHER,
        checkedUtc = System.currentTimeMillis(),
    )

    /**
     * Titeln som bild — filmens eller seriens logga — helst på svenska, annars
     * engelska eller utan text. Bara PNG: SVG går inte att visa. Null: ingen finns.
     */
    fun logo(kind: String, id: Int): String? {
        val logos = get("$kind/$id/images", mapOf("include_image_language" to "sv,en,null")).optJSONArray("logos") ?: return null
        fun language(o: JSONObject): Int = when (o.optString("iso_639_1", "")) {
            "sv" -> 0
            "en" -> 1
            "", "null" -> 2
            else -> 3
        }
        val best = (0 until logos.length())
            .mapNotNull { logos.optJSONObject(it) }
            .filter { it.optString("file_path", "").endsWith(".png", ignoreCase = true) }
            .sortedWith(compareBy<JSONObject> { language(it) }.thenByDescending { it.optDouble("vote_average", 0.0) })
            .firstOrNull() ?: return null
        return IMAGES + "w500" + best.optString("file_path")
    }

    /** Det som trendar i dag hos TMDB, filmer och serier blandat, mest omtalat först. */
    fun trending(): List<TrendingTitle> {
        val result = ArrayList<TrendingTitle>()
        for (page in 1..2) {
            val array = get("trending/all/day", mapOf("language" to "sv-SE", "page" to page.toString())).optJSONArray("results") ?: break
            for (index in 0 until array.length()) {
                val o = array.optJSONObject(index) ?: continue
                val kind = o.optString("media_type", "")
                if (kind != "movie" && kind != "tv") continue
                val movie = kind == "movie"
                result += TrendingTitle(
                    kind = kind,
                    id = o.optInt("id"),
                    title = o.optString(if (movie) "title" else "name", ""),
                    original = o.optString(if (movie) "original_title" else "original_name", ""),
                    year = o.optString(if (movie) "release_date" else "first_air_date", "").take(4).toIntOrNull(),
                )
            }
        }
        return result
    }

    /**
     * Veckans populäraste filmer hos TMDB, de [count] första: TMDB:s egen
     * lista över det som setts, sökts och betygsatts mest de senaste sju
     * dagarna, mest först. Svenska titlar och beskrivningar där de finns,
     * annars den engelska beskrivningen.
     */
    fun weeklyMovies(count: Int = 10): List<WeeklyTitle> {
        val swedish = get("trending/movie/week", mapOf("language" to "sv-SE")).optJSONArray("results") ?: return emptyList()
        val names = runCatching { genres("movie") }.getOrDefault(emptyMap())
        val english = HashMap<Int, String>()
        runCatching {
            val array = get("trending/movie/week", mapOf("language" to "en-US")).optJSONArray("results")
            if (array != null) {
                for (index in 0 until array.length()) {
                    val o = array.optJSONObject(index) ?: continue
                    val text = o.optString("overview", "")
                    if (text.isNotBlank()) english[o.optInt("id")] = text
                }
            }
        }
        val result = ArrayList<WeeklyTitle>(count)
        for (index in 0 until swedish.length()) {
            if (result.size >= count) break
            val o = swedish.optJSONObject(index) ?: continue
            val id = o.optInt("id")
            if (id <= 0) continue
            val ids = o.optJSONArray("genre_ids")
            val genres = ids?.let { array -> (0 until array.length()).mapNotNull { names[array.optInt(it)] } }.orEmpty()
            result += WeeklyTitle(
                id = id,
                title = o.optString("title", "").ifBlank { o.optString("original_title", "") },
                original = o.optString("original_title", ""),
                year = o.optString("release_date", "").take(4).toIntOrNull(),
                poster = o.optString("poster_path", "").ifBlank { null }?.let { IMAGES + "w342" + it },
                backdrop = o.optString("backdrop_path", "").ifBlank { null }?.let { IMAGES + "w1280" + it },
                overview = o.optString("overview", "").ifBlank { null } ?: english[id],
                rating = o.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
                genres = genres.take(2).joinToString(", "),
            )
        }
        return result
    }

    /** Nyckelorden hos TMDB, sökta med [query], som heter precis något av [names] (små bokstäver). */
    fun keywordIds(query: String, names: Set<String>): List<Int> {
        val array = get("search/keyword", mapOf("query" to query)).optJSONArray("results") ?: return emptyList()
        return (0 until array.length())
            .mapNotNull { array.optJSONObject(it) }
            .filter { it.optString("name", "").lowercase() in names }
            .map { it.optInt("id") }
            .filter { it > 0 }
    }

    /**
     * Filmer ([kind] "movie") eller serier ("tv") med något av nyckelorden,
     * populärast först, högst [pages] sidor om 20. [extra]: fler villkor.
     */
    fun discover(kind: String, keywords: List<Int>, pages: Int, extra: Map<String, String> = emptyMap()): List<TmdbListTitle> {
        if (keywords.isEmpty()) return emptyList()
        val result = ArrayList<TmdbListTitle>()
        val seen = HashSet<Int>()
        for (page in 1..pages) {
            val params = mapOf(
                "with_keywords" to keywords.distinct().joinToString("|"),
                "sort_by" to "popularity.desc",
                "language" to "sv-SE",
                "include_adult" to "false",
                "page" to page.toString(),
            ) + extra
            val o = get("discover/$kind", params)
            val array = o.optJSONArray("results") ?: break
            for (index in 0 until array.length()) {
                val item = listTitle(kind, array.optJSONObject(index) ?: continue) ?: continue
                if (seen.add(item.id)) result += item
            }
            if (page >= o.optInt("total_pages", 1)) break
        }
        return result
    }

    /** Personen som heter [name], helst någon som är känd för regi: id och namnet hos TMDB. */
    fun findDirector(name: String): Pair<Int, String>? {
        val array = get("search/person", mapOf("query" to name, "include_adult" to "false")).optJSONArray("results") ?: return null
        val people = (0 until array.length()).mapNotNull { array.optJSONObject(it) }
        val wanted = TitleCleaner.normalize(name)
        val same = people.filter { TitleCleaner.normalize(it.optString("name", "")) == wanted }
        val pick = same.firstOrNull { it.optString("known_for_department") == "Directing" } ?: same.firstOrNull() ?: return null
        val id = pick.optInt("id")
        return if (id > 0) id to pick.optString("name", name) else null
    }

    /**
     * Filmerna [personId] regisserat, äldst först: bara det som kommit ut,
     * och inte det nästan ingen sett (färre än [minVotes] röster), som
     * studentfilmerna.
     */
    fun directedFilms(personId: Int, minVotes: Int = 10): List<TmdbListTitle> {
        val array = get("person/$personId/movie_credits", mapOf("language" to "sv-SE")).optJSONArray("crew") ?: return emptyList()
        val seen = HashSet<Int>()
        return (0 until array.length())
            .mapNotNull { array.optJSONObject(it) }
            .filter { it.optString("job") == "Director" && !it.optBoolean("video", false) }
            .mapNotNull { listTitle("movie", it) }
            .filter { it.year != null && it.votes >= minVotes && seen.add(it.id) }
            .sortedBy { it.year }
    }

    private fun listTitle(kind: String, o: JSONObject): TmdbListTitle? {
        val id = o.optInt("id")
        if (id <= 0) return null
        val tv = kind == "tv"
        val original = o.optString(if (tv) "original_name" else "original_title", "")
        return TmdbListTitle(
            id = id,
            title = o.optString(if (tv) "name" else "title", "").ifBlank { original },
            original = original,
            year = o.optString(if (tv) "first_air_date" else "release_date", "").take(4).toIntOrNull(),
            rating = o.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
            votes = o.optInt("vote_count", 0),
        )
    }

    private fun get(path: String, params: Map<String, String>): JSONObject {
        val query = buildString {
            for ((name, value) in params) {
                if (isNotEmpty()) append('&')
                append(name).append('=').append(URLEncoder.encode(value, "UTF-8"))
            }
            if (!bearer) {
                if (isNotEmpty()) append('&')
                append("api_key=").append(URLEncoder.encode(key, "UTF-8"))
            }
        }
        val connection = URL("https://api.themoviedb.org/3/$path?$query").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        connection.setRequestProperty("Accept", "application/json")
        if (bearer) connection.setRequestProperty("Authorization", "Bearer $key")
        when (val code = connection.responseCode) {
            401 -> throw TmdbKeyException()
            429 -> throw TmdbBusyException()
            !in 200..299 -> throw IOException("TMDB svarade $code")
        }
        return connection.inputStream.use { JSONObject(String(it.readBytes(), Charsets.UTF_8)) }
    }

    companion object {
        private const val IMAGES = "https://image.tmdb.org/t/p/"

        /**
         * Sökningens version: höjs när den hittar mer, så att det som inte hittades
         * söks om. 3: omslagen på svenska först, sedan engelska — det som hittades med
         * version 2 får bara omslaget valt om, och det som inte hittades söks inte om.
         */
        const val MATCHER = 3

        /** Versionen före svenska omslag först: sådant behöver bara omslaget valt om. */
        const val BEFORE_POSTER_LANGUAGE = 2

        /** Den senaste versionen som hittade mer: det som inte hittades före den söks om. */
        const val NOT_FOUND_MATCHER = 2

        /** TMDB:s omslag i större storlek, för en stor yta. Null: inte ett TMDB-omslag i vanlig storlek. */
        fun largePoster(url: String): String? {
            val normal = IMAGES + "w342/"
            return if (url.startsWith(normal)) IMAGES + "w780/" + url.substring(normal.length) else null
        }
    }
}

/** En titel på TMDB:s trendlista. kind: "movie" eller "tv". */
/** Ett avsnitt hos TMDB: det leverantören ofta saknar. */
data class TmdbEpisode(
    val season: Int,
    val number: Int,
    val name: String?,
    val overview: String?,
    val still: String?,
    /** Datumet det sändes, "1991-12-01", eller null. */
    val airDate: String?,
    val runtimeMinutes: Int?,
)

/** Avsnittsnamn som bara är numret, på några språk: "Avsnitt 3", "Episode 3". */
private val GENERIC_EPISODE = Regex("""(?i)^(avsnitt|episode|episod|afsnit|jakso|folge|épisode|episodio|del|part|ep\.?)\s*\d+$""")

data class TrendingTitle(
    val kind: String,
    val id: Int,
    val title: String,
    val original: String,
    val year: Int?,
)

/**
 * En film på TMDB:s topplista för veckan (Veckans topp 10), med det som
 * behövs för att visa den också när den inte finns i biblioteket. Bilderna
 * är hela adresser; [genres] svenska namn, kommaseparerade.
 */
data class WeeklyTitle(
    val id: Int,
    val title: String,
    val original: String,
    val year: Int?,
    val poster: String?,
    val backdrop: String?,
    val overview: String?,
    val rating: Double?,
    val genres: String = "",
)

/** En film eller serie ur en lista hos TMDB: julfilmerna, julkalendrarna, en regissörs filmer. */
data class TmdbListTitle(
    val id: Int,
    val title: String,
    val original: String,
    val year: Int?,
    val rating: Double?,
    val votes: Int,
)

/** En regissör hos TMDB och filmerna hen regisserat, äldst först. */
data class DirectorFilms(val personId: Int, val name: String, val films: List<TmdbListTitle>)

/**
 * Loggor, dagens trendlista, veckans topp 10, julens listor och regissörerna
 * från TMDB, sparade mellan körningar så att appen har dem direkt. Loggorna
 * per "movie:id" eller "tv:id"; tom text betyder att titeln saknar logga.
 */
class TmdbExtrasStore {
    private val file: File get() = File(AppDirs.cache, "tmdb-extra.json")

    class Saved(
        val logos: Map<String, String>,
        val trending: List<TrendingTitle>,
        val trendingAt: Long,
        val weekly: List<WeeklyTitle> = emptyList(),
        val weeklyAt: Long = 0L,
        val christmasFilms: List<TmdbListTitle> = emptyList(),
        val christmasShows: List<TmdbListTitle> = emptyList(),
        val christmasAt: Long = 0L,
        val directors: List<DirectorFilms> = emptyList(),
        val directorsAt: Long = 0L,
    )

    private fun listToJson(list: List<TmdbListTitle>): JSONArray {
        val array = JSONArray()
        for (t in list) {
            val e = JSONObject().put("i", t.id).put("t", t.title).put("o", t.original).put("v", t.votes)
            t.year?.let { e.put("y", it) }
            t.rating?.let { e.put("r", it) }
            array.put(e)
        }
        return array
    }

    private fun listFromJson(array: JSONArray?): List<TmdbListTitle> {
        if (array == null) return emptyList()
        return (0 until array.length()).mapNotNull { index ->
            val e = array.optJSONObject(index) ?: return@mapNotNull null
            TmdbListTitle(
                id = e.optInt("i"),
                title = e.optString("t", ""),
                original = e.optString("o", ""),
                year = if (e.has("y")) e.optInt("y") else null,
                rating = if (e.has("r")) e.optDouble("r") else null,
                votes = e.optInt("v", 0),
            ).takeIf { it.id > 0 }
        }
    }

    fun load(): Saved = runCatching {
        val current = file
        if (!current.isFile) return Saved(emptyMap(), emptyList(), 0L)
        val o = JSONObject(current.readText(Charsets.UTF_8))
        val logos = HashMap<String, String>()
        o.optJSONObject("logos")?.let { saved -> for (key in saved.keys()) logos[key] = saved.optString(key, "") }
        val list = o.optJSONArray("trending")
        val trending = if (list == null) {
            emptyList()
        } else {
            (0 until list.length()).mapNotNull { index ->
                val e = list.optJSONObject(index) ?: return@mapNotNull null
                TrendingTitle(
                    kind = e.optString("k", "movie"),
                    id = e.optInt("i"),
                    title = e.optString("t", ""),
                    original = e.optString("o", ""),
                    year = if (e.has("y")) e.optInt("y") else null,
                )
            }
        }
        val week = o.optJSONArray("weekly")
        val weekly = if (week == null) {
            emptyList()
        } else {
            (0 until week.length()).mapNotNull { index ->
                val e = week.optJSONObject(index) ?: return@mapNotNull null
                WeeklyTitle(
                    id = e.optInt("i"),
                    title = e.optString("t", ""),
                    original = e.optString("o", ""),
                    year = if (e.has("y")) e.optInt("y") else null,
                    poster = e.optString("p", "").ifEmpty { null },
                    backdrop = e.optString("b", "").ifEmpty { null },
                    overview = e.optString("d", "").ifEmpty { null },
                    rating = if (e.has("r")) e.optDouble("r") else null,
                    genres = e.optString("g", ""),
                ).takeIf { it.id > 0 }
            }
        }
        val people = o.optJSONArray("directors")
        val directors = if (people == null) {
            emptyList()
        } else {
            (0 until people.length()).mapNotNull { index ->
                val e = people.optJSONObject(index) ?: return@mapNotNull null
                DirectorFilms(e.optInt("p"), e.optString("n", ""), listFromJson(e.optJSONArray("f")))
                    .takeIf { it.personId > 0 && it.name.isNotBlank() }
            }
        }
        Saved(
            logos = logos,
            trending = trending,
            trendingAt = o.optLong("at", 0L),
            weekly = weekly,
            weeklyAt = o.optLong("weeklyAt", 0L),
            christmasFilms = listFromJson(o.optJSONArray("julFilms")),
            christmasShows = listFromJson(o.optJSONArray("julShows")),
            christmasAt = o.optLong("julAt", 0L),
            directors = directors,
            directorsAt = o.optLong("directorsAt", 0L),
        )
    }.getOrDefault(Saved(emptyMap(), emptyList(), 0L))

    fun save(saved: Saved) {
        runCatching {
            val logos = JSONObject()
            for ((key, url) in saved.logos) logos.put(key, url)
            val list = JSONArray()
            for (t in saved.trending) {
                val e = JSONObject().put("k", t.kind).put("i", t.id).put("t", t.title).put("o", t.original)
                t.year?.let { e.put("y", it) }
                list.put(e)
            }
            val week = JSONArray()
            for (t in saved.weekly) {
                val e = JSONObject().put("i", t.id).put("t", t.title).put("o", t.original).put("g", t.genres)
                t.year?.let { e.put("y", it) }
                t.poster?.let { e.put("p", it) }
                t.backdrop?.let { e.put("b", it) }
                t.overview?.let { e.put("d", it) }
                t.rating?.let { e.put("r", it) }
                week.put(e)
            }
            val people = JSONArray()
            for (d in saved.directors) people.put(JSONObject().put("p", d.personId).put("n", d.name).put("f", listToJson(d.films)))
            val o = JSONObject().put("logos", logos).put("trending", list).put("at", saved.trendingAt)
                .put("weekly", week).put("weeklyAt", saved.weeklyAt)
                .put("julFilms", listToJson(saved.christmasFilms)).put("julShows", listToJson(saved.christmasShows))
                .put("julAt", saved.christmasAt)
                .put("directors", people).put("directorsAt", saved.directorsAt)
            writeFileSafely(file, o.toString().toByteArray(Charsets.UTF_8))
        }
    }
}

/**
 * Det som hämtats från TMDB, per rensad titel och år. Missar prövas igen efter en månad.
 *
 * Sparas som en egen binär fil (tmdb.bin), som läses och skrivs i ett svep:
 * med tiotusentals titlar tog JSON flera sekunder att läsa vid start på
 * Shield, och att skriva den medan TMDB gicks igenom gjorde appen seg.
 * Den gamla tmdb.json läses en gång om den binära inte finns, och tas bort
 * när den binära sparats.
 */
class TmdbStore {
    private val file: File get() = File(AppDirs.cache, "tmdb.bin")
    private val oldFile: File get() = File(AppDirs.cache, "tmdb.json")

    /** Senast lästes den gamla JSON-filen: spara om, binärt, när det passar. */
    @Volatile
    var fromOldFile = false
        private set

    fun load(): Map<String, TmdbFacts> = runCatching {
        val stale = System.currentTimeMillis() - 30L * 24 * 60 * 60 * 1000
        val current = file
        if (current.isFile) readBinary(current, stale)?.let { return it }
        loadOld(stale)
    }.getOrDefault(emptyMap())

    /** Inte hittad: söks om efter en månad, eller direkt när sökningen blivit bättre. */
    private fun keep(facts: TmdbFacts, stale: Long): Boolean =
        facts.found || (facts.checkedUtc >= stale && facts.matcher >= TmdbClient.NOT_FOUND_MATCHER)

    private fun readBinary(source: File, stale: Long): Map<String, TmdbFacts>? = runCatching {
        DataInputStream(BufferedInputStream(FileInputStream(source), 1 shl 16)).use { input ->
            if (input.readInt() != MAGIC || input.readInt() != FORMAT) return@use null
            val count = input.readInt()
            if (count < 0 || count > MAX_ITEMS) return@use null
            val result = HashMap<String, TmdbFacts>(count * 2)
            repeat(count) {
                val key = input.readStr() ?: ""
                val id = input.readInt()
                val checked = input.readLong()
                val matcher = input.readInt()
                val facts = if (id > 0) {
                    TmdbFacts(
                        id = id,
                        genres = input.readStr() ?: "",
                        rating = input.readDouble().takeUnless { it.isNaN() },
                        votes = input.readInt(),
                        popularity = input.readDouble(),
                        overview = input.readStr(),
                        poster = input.readStr(),
                        backdrop = input.readStr(),
                        year = input.readInt().takeIf { it != NONE },
                        checkedUtc = checked,
                        matcher = matcher,
                        sure = input.readBoolean(),
                    )
                } else {
                    TmdbFacts(id = id, checkedUtc = checked, matcher = matcher)
                }
                if (keep(facts, stale)) result[key] = facts
            }
            result
        }
    }.getOrNull()

    /** Den gamla JSON-filen, från versioner före den binära. */
    private fun loadOld(stale: Long): Map<String, TmdbFacts> {
        val current = oldFile
        if (!current.isFile) return emptyMap()
        fromOldFile = true
        val o = JSONObject(current.readText(Charsets.UTF_8))
        val result = HashMap<String, TmdbFacts>(o.length() * 2)
        for (key in o.keys()) {
            val e = o.optJSONObject(key) ?: continue
            val facts = TmdbFacts(
                id = e.optInt("i", 0),
                genres = e.optString("g", ""),
                rating = if (e.has("r")) e.optDouble("r") else null,
                votes = e.optInt("v", 0),
                popularity = e.optDouble("p", 0.0),
                overview = e.optString("o", "").ifEmpty { null },
                poster = e.optString("ps", "").ifEmpty { null },
                backdrop = e.optString("b", "").ifEmpty { null },
                year = if (e.has("y")) e.optInt("y") else null,
                checkedUtc = e.optLong("t", 0L),
                matcher = e.optInt("m", 0),
                sure = e.optInt("s", 0) == 1,
            )
            if (keep(facts, stale)) result[key] = facts
        }
        return result
    }

    fun save(facts: Map<String, TmdbFacts>) {
        runCatching {
            val target = file
            target.parentFile?.mkdirs()
            val temp = File(target.parentFile, target.name + ".tmp")
            DataOutputStream(BufferedOutputStream(FileOutputStream(temp), 1 shl 16)).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(FORMAT)
                out.writeInt(facts.size)
                for ((key, f) in facts) {
                    out.writeStr(key)
                    out.writeInt(f.id)
                    out.writeLong(f.checkedUtc)
                    out.writeInt(f.matcher)
                    if (f.id > 0) {
                        out.writeStr(f.genres)
                        out.writeDouble(f.rating ?: Double.NaN)
                        out.writeInt(f.votes)
                        out.writeDouble(f.popularity)
                        out.writeStr(f.overview)
                        out.writeStr(f.poster)
                        out.writeStr(f.backdrop)
                        out.writeInt(f.year ?: NONE)
                        out.writeBoolean(f.sure)
                    }
                }
            }
            try {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (e: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            // Den gamla behövs inte längre.
            oldFile.delete()
            fromOldFile = false
        }
    }

    private fun DataOutputStream.writeStr(value: String?) {
        if (value == null) {
            writeInt(-1)
            return
        }
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readStr(): String? {
        val size = readInt()
        if (size < 0) return null
        if (size > 1 shl 20) throw IOException("Trasig fil")
        val bytes = ByteArray(size)
        readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    companion object {
        fun keyOf(kind: String, title: String, year: Int?): String = "$kind|${TitleCleaner.normalize(title)}|${year ?: ""}"

        private const val MAGIC = 0x4E544D31 // "NTM1"
        // Höjs när formatet ändras: en fil i gammalt format läses inte (och TMDB söks om).
        private const val FORMAT = 1
        private const val NONE = Int.MIN_VALUE
        private const val MAX_ITEMS = 5_000_000
    }
}
