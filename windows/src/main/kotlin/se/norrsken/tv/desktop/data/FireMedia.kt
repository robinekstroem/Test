package se.norrsken.tv.desktop.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Brasan: riktiga filmer av brasor, med fri licens från Wikimedia Commons.
 * De ligger i appens repo, i en egen gren (brasa) som inte följer med
 * bygget, och hämtas första gången brasan används — en gång, sedan spelas
 * den från disken. Bilden ([FireFilm.stillUrl]) visas medan filmen hämtas.
 */
enum class FireFilm(
    val title: String,
    val description: String,
    /** Filnamnet i grenen, utan ändelse: .mp4 för filmen, .jpg för bilden. */
    val file: String,
    /** Vem som filmat, och licensen. Visas i Inställningar. */
    val credit: String,
) {
    HEARTH(
        "Stenspisen",
        "En lugn brasa i en gammal stenspis, med riktigt sprak.",
        "stenspis-1",
        "Film: Mount Rainier National Park, CC BY 3.0, via Wikimedia Commons",
    ),
    FLAMES(
        "Öppen brasa",
        "Stora, livliga lågor i en spis av tegel.",
        "oppen-brasa-1",
        "Film: Free Video Library, CC BY 3.0, via Wikimedia Commons",
    ),
    ;

    val videoUrl: String get() = "$BASE/$file.mp4"
    val stillUrl: String get() = "$BASE/$file.jpg"

    companion object {
        private const val BASE = "https://raw.githubusercontent.com/robinekstroem/Test/brasa"
        val DEFAULT = HEARTH
    }
}

object FireMedia {
    /** Där filmen sparas: bland bibliotekets filer, som inte rensas av sig själva. */
    fun fileOf(film: FireFilm): File = File(File(AppDirs.cache, "brasa"), "${film.file}.mp4")

    /**
     * Hämtar filmen till [target], via en .part-fil som byter namn först när
     * allt kommit: en avbruten hämtning lämnar aldrig en halv film efter sig.
     * [progress] får hämtat och totalt, i byte (totalt 0 om servern inte sa det).
     */
    fun download(film: FireFilm, target: File, progress: (Long, Long) -> Unit) {
        target.parentFile?.mkdirs()
        val part = File(target.path + ".part")
        val connection = (URL(film.videoUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Tv")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw IOException("Servern svarade $code")
            val total = connection.contentLengthLong.coerceAtLeast(0L)
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        progress(done, total)
                    }
                }
            }
            if (total > 0L && part.length() != total) throw IOException("Hämtningen blev inte hel")
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
        } catch (error: IOException) {
            part.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }
}

/**
 * Hur många adventsljus som är tända [day]: ett för varje adventssöndag
 * som varit, från första advent till tjugondag Knut (13 januari). Från
 * november fram till första advent inga, och resten av året alla fyra —
 * då är ljusstaken bara pynt.
 */
fun adventCandlesLit(day: LocalDate): Int {
    fun firstAdvent(year: Int): LocalDate =
        LocalDate.of(year, 12, 25).with(TemporalAdjusters.previous(DayOfWeek.SUNDAY)).minusWeeks(3)
    if (day.monthValue == 1 && day.dayOfMonth <= 13) return 4
    val first = firstAdvent(day.year)
    if (day.monthValue >= 11 && day.isBefore(first)) return 0
    if (day.isBefore(first)) return 4
    val weeks = ((day.toEpochDay() - first.toEpochDay()) / 7).toInt()
    return (weeks + 1).coerceIn(1, 4)
}
