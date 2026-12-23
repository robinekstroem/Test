package se.norrsken.tv.desktop.preview

import org.json.JSONObject
import se.norrsken.tv.desktop.data.AppDirs
import se.norrsken.tv.desktop.data.LiveChannel
import se.norrsken.tv.desktop.data.Library
import se.norrsken.tv.desktop.data.Movie
import se.norrsken.tv.desktop.data.NameCache
import se.norrsken.tv.desktop.data.SearchText
import se.norrsken.tv.desktop.data.Series
import se.norrsken.tv.desktop.data.SourceContent
import se.norrsken.tv.desktop.data.Storage
import se.norrsken.tv.desktop.data.TitleCleaner
import se.norrsken.tv.desktop.data.TmdbFacts
import se.norrsken.tv.desktop.data.TmdbStore
import se.norrsken.tv.desktop.data.VersionIndex
import se.norrsken.tv.desktop.data.titleYear
import se.norrsken.tv.desktop.ui.MovieItem
import se.norrsken.tv.desktop.ui.SeriesItem
import se.norrsken.tv.desktop.ui.buildCatalog
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.text.Normalizer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.random.Random

/**
 * Kontroller och tidmätning av starten, före förhandsbilderna: ett påhittat
 * bibliotek i storlek med ett riktigt (80 000 filmer, 20 000 serier, 30 000
 * kanaler). Tiderna är för byggdatorn; Shield är flera gånger långsammare,
 * men förhållandena syns. Ett fel här stoppar inte bilderna.
 */
internal fun runChecks() {
    println("== Kontroller av starten")
    runCatching { checkFold() }.onFailure { println("Sökningens text: fel ${it.stackTraceToString().take(600)}") }
    runCatching { checkYears() }.onFailure { println("Årtalen: fel ${it.stackTraceToString().take(600)}") }
    runCatching { benchLibrary() }.onFailure { println("Biblioteket: fel ${it.stackTraceToString().take(1200)}") }
    runCatching { checkTmdbStore() }.onFailure { println("TMDB-filen: fel ${it.stackTraceToString().take(1200)}") }
    println("== Kontroller klara")
}

private val WORDS = listOf(
    "Stormen", "Nordljus", "Kustbevakarna", "Dune", "Part", "Two", "Hämnd", "Ö", "Älvdalen", "Śnieg", "Amélie",
    "Crème", "Brûlée", "Ærø", "Straße", "Łódź", "Đorđe", "Øresund", "The", "Last", "of", "Us", "Breaking", "Bad",
    "Jul", "kalendern", "Tomten", "Fröken", "Señor", "İstanbul", "Ωmega", "Москва", "東京", "Cœur", "naïve",
)
private val TAGS = listOf("[4K]", "[MULTI-SUB]", "(Svenskt tal)", "[PRE]", "HEVC", "1080p", "- SE", "| NORDIC", "[SWE-SUB]", "Extended Edition", "(US)")

private fun randomName(random: Random): String {
    val sb = StringBuilder()
    if (random.nextInt(5) == 0) sb.append(listOf("EN", "SE", "NF", "4K").random(random)).append(" - ")
    repeat(1 + random.nextInt(4)) { sb.append(WORDS.random(random)).append(' ') }
    when (random.nextInt(4)) {
        0 -> sb.append("(").append(1950 + random.nextInt(78)).append(")")
        1 -> sb.append("[").append(1950 + random.nextInt(78)).append("]")
        2 -> sb.append(1950 + random.nextInt(78))
        else -> Unit
    }
    repeat(random.nextInt(3)) { sb.append(' ').append(TAGS.random(random)) }
    return sb.toString()
}

// --- Sökningens text: den nya, snabba, mot den gamla ---------------------------------

private fun oldFold(text: String): String {
    if (text.isEmpty()) return ""
    val decomposed = Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
    val out = StringBuilder(decomposed.length)
    var space = true
    for (ch in decomposed) {
        if (Character.getType(ch) == Character.NON_SPACING_MARK.toInt()) continue
        val mapped = when (ch) {
            'ø' -> "o"; 'æ' -> "ae"; 'œ' -> "oe"; 'ß' -> "ss"; 'đ' -> "d"; 'ł' -> "l"
            else -> null
        }
        if (mapped != null) {
            out.append(mapped); space = false
        } else if (ch.isLetterOrDigit()) {
            out.append(ch); space = false
        } else if (!space) {
            out.append(' '); space = true
        }
    }
    val end = if (out.isNotEmpty() && out[out.length - 1] == ' ') out.length - 1 else out.length
    return out.substring(0, end)
}

private fun checkFold() {
    val random = Random(7)
    val names = List(200_000) { randomName(random) } + listOf("", " ", "A", "Amélie (2001) [SE]", "e\u0301clair", "ÅÄÖ åäö", "Ærø Øst", "İnci", "a--b", "😀 Film 😀")
    var differ = 0
    for (n in names) {
        val a = oldFold(n)
        val b = SearchText.fold(n)
        if (a != b) {
            if (differ < 8) println("  Olika: \"$n\" → gammal \"$a\", ny \"$b\"")
            differ++
        }
    }
    println("Sökningens text: ${names.size} namn, $differ olika mot förut")
    val t0 = System.nanoTime()
    for (n in names) oldFold(n)
    val t1 = System.nanoTime()
    for (n in names) SearchText.fold(n)
    val t2 = System.nanoTime()
    println("  gammal ${(t1 - t0) / 1_000_000} ms, ny ${(t2 - t1) / 1_000_000} ms (${names.size} namn)")
}

// --- Årtalen: utan reguljärt uttryck, mot det gamla ----------------------------------

private val oldYear = Regex("""(?:^|[\s(\[\-–|])((?:19|20)\d{2})[)\]]?\s*$""")

private fun oldTitleYear(name: String): Int? {
    val year = oldYear.find(name)?.groupValues?.get(1)?.toIntOrNull() ?: return null
    return year.takeIf { it <= java.time.Year.now().value + 1 }
}

private fun checkYears() {
    val random = Random(11)
    val names = List(200_000) { randomName(random) } + listOf(
        "Dune (2024)", "Dune [2024]", "Dune - 2024", "Dune 2024", "Dune 2024 ", "Dune (2024) ", "Dune(2024)", "2024",
        "Blade Runner 2049", "1917", "Film (2024 )", "Film ((2024))", "Film x2024", "Film –2020", "Film |2019", "Film\t2018\n",
    )
    var differ = 0
    for (n in names) {
        val a = oldTitleYear(n)
        val b = titleYear(n)
        if (a != b) {
            if (differ < 8) println("  Olika årtal: \"$n\" → gammal $a, ny $b")
            differ++
        }
    }
    println("Årtalen: ${names.size} namn, $differ olika mot förut")
    val t0 = System.nanoTime()
    for (n in names) oldTitleYear(n)
    val t1 = System.nanoTime()
    for (n in names) titleYear(n)
    val t2 = System.nanoTime()
    println("  gammal ${(t1 - t0) / 1_000_000} ms, ny ${(t2 - t1) / 1_000_000} ms")
}

// --- Biblioteket: läsa från disken, och det som räknas fram efteråt -----------------

private fun syntheticContent(sourceId: String): SourceContent {
    val random = Random(3)
    val movieGroups = List(300) { "Filmer ${it + 1} ${WORDS.random(random)}" }
    val seriesGroups = List(120) { "Serier ${it + 1}" }
    val liveGroups = List(400) { "Kanaler ${it + 1}" }
    val now = System.currentTimeMillis()
    val channels = List(30_000) { i ->
        LiveChannel("$sourceId:c$i", sourceId, "SE: Kanal ${WORDS.random(random)} $i HD", liveGroups.random(random), "http://bild/$i.png", i, "kanal$i.se", null, i)
    }
    val movies = List(80_000) { i ->
        Movie("$sourceId:m$i", sourceId, 100_000 + i, randomName(random), movieGroups.random(random), "http://bild/m$i.jpg", random.nextDouble(1.0, 9.5), now - random.nextLong(0, 400L * 86_400_000L), "mkv")
    }
    val series = List(20_000) { i ->
        Series("$sourceId:s$i", sourceId, 200_000 + i, randomName(random), seriesGroups.random(random), "http://bild/s$i.jpg", null, "Handling ${WORDS.random(random)}", "Drama", "2019-01-01", 7.1, null, now - random.nextLong(0, 400L * 86_400_000L))
    }
    return SourceContent(channels, movies, series, liveGroups, movieGroups, seriesGroups, "http://epg")
}

private inline fun <T> timed(label: String, block: () -> T): T {
    val start = System.nanoTime()
    val result = block()
    println("  $label: ${(System.nanoTime() - start) / 1_000_000} ms")
    return result
}

private fun benchLibrary() {
    println("Biblioteket (80 000 filmer, 20 000 serier, 30 000 kanaler):")
    val storage = Storage()
    val write = Storage::class.java.getDeclaredMethod("writeContent", DataOutputStream::class.java, SourceContent::class.java).apply { isAccessible = true }
    val read = Storage::class.java.getDeclaredMethod("readContent", DataInputStream::class.java, String::class.java).apply { isAccessible = true }
    val content = syntheticContent("bench")
    val raw = ByteArrayOutputStream(1 shl 22)
    timed("skriva (med buffert)") {
        DataOutputStream(BufferedOutputStream(GZIPOutputStream(raw, 1 shl 16), 1 shl 16)).use { write.invoke(storage, it, content) }
    }
    val bytes = raw.toByteArray()
    println("  filen: ${bytes.size / 1024} kB")
    repeat(2) { round ->
        timed("läsa som förut, utan buffert (${round + 1})") {
            DataInputStream(GZIPInputStream(ByteArrayInputStream(bytes))).use { read.invoke(storage, it, "bench") as SourceContent }
        }
        timed("läsa nu, med buffert (${round + 1})") {
            DataInputStream(BufferedInputStream(GZIPInputStream(ByteArrayInputStream(bytes), 1 shl 16), 1 shl 16)).use { read.invoke(storage, it, "bench") as SourceContent }
        }
    }
    val loaded = DataInputStream(BufferedInputStream(GZIPInputStream(ByteArrayInputStream(bytes), 1 shl 16), 1 shl 16)).use { read.invoke(storage, it, "bench") as SourceContent }
    val library = timed("slå ihop (Library.merge)") { Library.merge(listOf(loaded)) }
    // Var tiden går, med titelrensningen kall som vid en riktig start.
    profile("första startsidan (utan TMDB och versioner), 3 gånger") { buildCatalog(library, emptyMap(), emptyMap(), VersionIndex.EMPTY) }
    val first = timed("första startsidan (utan TMDB och versioner)") { buildCatalog(library, emptyMap(), emptyMap(), VersionIndex.EMPTY) }
    // Raderna som förut, när allt sorterades: samma filmer i samma ordning?
    val rows = first.leading + first.trailing
    val recent = rows.firstOrNull { it.title == "Nyligen tillagda filmer" }?.items?.map { (it as MovieItem).movie.key }
    val recentBefore = library.movies.sortedByDescending { it.addedUtc }.asSequence().distinctBy { VersionIndex.EMPTY.identityOf(it) }.take(30).map { it.key }.toList()
    val newSeries = rows.firstOrNull { it.title == "Nya serier" }?.items?.map { (it as SeriesItem).series.key }
    val newSeriesBefore = library.series.sortedByDescending { it.addedUtc }.asSequence().distinctBy { VersionIndex.EMPTY.identityOf(it) }.take(30).map { it.key }.toList()
    println("  raderna: ${rows.size}; Nyligen tillagda som förut: ${recent == recentBefore}; Nya serier som förut: ${newSeries == newSeriesBefore}")
    timed("titlarna rensade, första gången") { for (m in library.movies) TitleCleaner.searchTitle(m.name); for (s in library.series) TitleCleaner.searchTitle(s.name) }
    timed("titlarna rensade, igen (sparade)") { for (m in library.movies) TitleCleaner.searchTitle(m.name); for (s in library.series) TitleCleaner.searchTitle(s.name) }
    profile("versionerna, första gången", rounds = 1) { VersionIndex.build(library, emptyMap(), mapOf("bench" to "Källa")) }
    val versions = timed("versionerna (VersionIndex.build)") { VersionIndex.build(library, emptyMap(), mapOf("bench" to "Källa")) }
    timed("versionerna igen (som vid nästa start, med namnen från disken)") { VersionIndex.build(library, emptyMap(), mapOf("bench" to "Källa")) }
    val parsedList = VersionIndex.parsedFor(library)
    timed("namnen till disken (NameCache.save)") { NameCache.save(parsedList) }
    val back = timed("namnen från disken (NameCache.load)") { NameCache.load() }
    println("  ${parsedList.size} namn sparade, ${back.size} lästa, samma: ${parsedList.map { it.title + it.tags.label + it.year } == back.map { it.title + it.tags.label + it.year }}, filen ${File(AppDirs.cache, "namn.bin").length() / 1024} kB")
    File(AppDirs.cache, "namn.bin").delete()
    timed("startsidan med versioner") { buildCatalog(library, emptyMap(), emptyMap(), versions) }
    timed("sökningens nycklar") { for (m in library.movies) m.searchKey; for (s in library.series) s.searchKey; for (c in library.channels) c.searchKey }
}

/** En enkel profil: var tråden står, tusen gånger i sekunden, i appens kod och överst. */
private fun profile(label: String, rounds: Int = 3, block: () -> Unit) {
    val own = HashMap<String, Int>()
    val top = HashMap<String, Int>()
    var samples = 0
    val start = System.nanoTime()
    val worker = Thread { repeat(rounds) { block() } }
    worker.start()
    while (worker.isAlive) {
        val stack = worker.stackTrace
        if (stack.isNotEmpty()) {
            samples++
            stack[0].let { top.merge("${it.className.substringAfterLast('.')}.${it.methodName}", 1, Int::plus) }
            stack.firstOrNull { it.className.startsWith("se.norrsken") }?.let { f ->
                own.merge("${f.className.substringAfterLast('.')}.${f.methodName}:${f.lineNumber}", 1, Int::plus)
            }
        }
        Thread.sleep(1)
    }
    println("Profil: $label, ${(System.nanoTime() - start) / 1_000_000} ms, $samples prov")
    if (samples == 0) return
    own.entries.sortedByDescending { it.value }.take(14).forEach { println("   ${it.value * 100 / samples}%  ${it.key}") }
    top.entries.sortedByDescending { it.value }.take(8).forEach { println("   överst ${it.value * 100 / samples}%  ${it.key}") }
}

// --- TMDB-filen: den nya binära, mot JSON som förut ---------------------------------

private fun checkTmdbStore() {
    val random = Random(5)
    val now = System.currentTimeMillis()
    val facts = HashMap<String, TmdbFacts>()
    repeat(60_000) { i ->
        val key = TmdbStore.keyOf(if (i % 4 == 0) "tv" else "movie", "Titel ${WORDS.random(random)} $i", 1950 + i % 75)
        facts[key] = if (i % 7 == 0) {
            TmdbFacts(id = 0, checkedUtc = now - random.nextLong(0, 20L * 86_400_000L), matcher = 99)
        } else {
            TmdbFacts(
                id = 1000 + i,
                genres = "Drama, Komedi",
                rating = if (i % 5 == 0) null else random.nextDouble(1.0, 9.0),
                votes = random.nextInt(0, 50_000),
                popularity = random.nextDouble(0.0, 400.0),
                overview = if (i % 9 == 0) null else "En handling om ${WORDS.random(random)} och ${WORDS.random(random)}, ".repeat(6),
                poster = "/p$i.jpg",
                backdrop = if (i % 3 == 0) null else "/b$i.jpg",
                year = if (i % 11 == 0) null else 1950 + i % 75,
                checkedUtc = now - random.nextLong(0, 20L * 86_400_000L),
                matcher = 7,
                sure = i % 2 == 0,
            )
        }
    }
    val store = TmdbStore()
    val dir = AppDirs.cache
    val bin = File(dir, "tmdb.bin")
    val json = File(dir, "tmdb.json")
    bin.delete(); json.delete()
    // Den gamla JSON-filen, som förut sparad, läses (och flyttas till den binära när den sparas).
    timed("TMDB som JSON, skriva (förut)") { json.writeText(oldJson(facts).toString()) }
    println("  JSON-filen: ${json.length() / 1024} kB")
    val fromJson = timed("TMDB som JSON, läsa (förut)") { store.load() }
    println("  lästes från den gamla filen: ${store.fromOldFile}, ${fromJson.size} titlar")
    timed("TMDB binärt, skriva") { store.save(fromJson) }
    println("  binära filen: ${bin.length() / 1024} kB, JSON-filen kvar: ${json.exists()}")
    val fromBin = timed("TMDB binärt, läsa") { store.load() }
    println("  lästes från den gamla filen: ${store.fromOldFile}, ${fromBin.size} titlar, lika: ${fromBin == fromJson}")
    // Förhandsbilderna ska inte se det här.
    bin.delete(); json.delete()
}

private fun oldJson(facts: Map<String, TmdbFacts>): JSONObject {
    val o = JSONObject()
    for ((key, f) in facts) {
        val e = JSONObject().put("i", f.id).put("t", f.checkedUtc).put("m", f.matcher)
        if (f.found) {
            e.put("g", f.genres).put("v", f.votes).put("p", f.popularity)
            f.rating?.let { e.put("r", it) }
            f.overview?.let { e.put("o", it) }
            f.poster?.let { e.put("ps", it) }
            f.backdrop?.let { e.put("b", it) }
            f.year?.let { e.put("y", it) }
            if (f.sure) e.put("s", 1)
        }
        o.put(key, e)
    }
    return o
}
