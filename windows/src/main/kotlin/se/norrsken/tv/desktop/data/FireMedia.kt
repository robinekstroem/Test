package se.norrsken.tv.desktop.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * Brasan: riktiga filmer av brasor, filmade i 4K (Pixabay, fri licens), med
 * riktigt sprak. Varje film är nedsaktad med mellanbilder (lugna lågor utan
 * hack), har en varm ton och går runt utan synlig skarv. De ligger i appens
 * repo, i en egen gren (brasa) som inte följer med bygget, och hämtas första
 * gången brasan används — en gång, sedan spelas den från disken. Bilden
 * ([FireFilm.stillUrl]) visas medan filmen hämtas. Filmerna görs av
 * .github/brasa/film.py.
 */
enum class FireFilm(
    val title: String,
    val description: String,
    /** Filnamnet i grenen, utan ändelse: .mp4 för filmen, .jpg för bilden. */
    val file: String,
    /**
     * Var elden är i bilden, för gnistorna: vänster och höger kant (del av
     * bredden), lågornas topp och hur högt gnistorna når (delar av höjden).
     */
    internal val fireArea: FloatArray,
    /** Filmens fart (0.5 = halv fart): gnistorna rör sig lika lugnt som lågorna. */
    val slow: Float,
) {
    CLOSE("Lågorna", "Gyllene lågor över stora vedträn, i lugn slow motion.", "lagor-2", floatArrayOf(0.33f, 0.62f, 0.42f, 0.42f), 0.6f),
    EMBERS("Glöden", "Stora vedträn över en djup bädd av glöd, med låga, stilla lågor.", "glod-1", floatArrayOf(0.35f, 0.65f, 0.45f, 0.45f), 0.75f),
    STONE("Stenspisen", "Ett stående vedträ i en gammal stenspis, med glöd och lite rök.", "stenspis-3", floatArrayOf(0.38f, 0.66f, 0.45f, 0.45f), 0.5f),
    BRICK("Tegelspisen", "Stora lågor mot tegelväggar, i långsam rörelse.", "tegel-2", floatArrayOf(0.36f, 0.66f, 0.4f, 0.4f), 0.4f),
    ;

    val videoUrl: String get() = "$BASE/$file.mp4"
    val stillUrl: String get() = "$BASE/$file.jpg"

    /** Vem som filmat och spelat in, och licensen. Visas i Inställningar. */
    val credit: String get() = CREDIT

    companion object {
        private const val BASE = "https://raw.githubusercontent.com/robinekstroem/Test/brasa"
        private const val CREDIT = "Film: Pixabay. Sprak: Mount Rainier National Park, CC BY 3.0, via Wikimedia Commons"
        val DEFAULT = CLOSE
    }
}

object FireMedia {
    private val folder: File get() = File(AppDirs.cache, "brasa")

    /** Där filmen sparas: bland bibliotekets filer, som inte rensas av sig själva. */
    fun fileOf(film: FireFilm): File = File(folder, "${film.file}.mp4")

    /**
     * Tar bort filmer som ingen brasa använder längre (från äldre versioner av
     * appen) och halvfärdiga hämtningar som blivit kvar.
     */
    fun cleanUp(downloading: File?) {
        val keep = FireFilm.entries.map { fileOf(it).name }.toSet()
        folder.listFiles()?.forEach { file ->
            val partOfCurrent = downloading != null && file.path == downloading.path + ".part"
            if (file.name !in keep && !partOfCurrent) file.delete()
        }
    }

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
