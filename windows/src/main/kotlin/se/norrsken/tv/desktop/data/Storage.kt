package se.norrsken.tv.desktop.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

data class Settings(
    val volume: Int = 80,
    val sharpScaling: Boolean = true,
    /** VLC:s språknamn, t.ex. "Swedish". Null: inget val. */
    val audioLanguage: String? = null,
    /** Som ovan; "" betyder undertexter av. */
    val subtitleLanguage: String? = null,
    /** Sorteringen i Filmer och Serier, som namnet på en SortOrder. */
    val movieSort: String? = null,
    val seriesSort: String? = null,
    /** Namnet på ett AppTheme. */
    val theme: String? = null,
    /** Omslagsväggen bakom sidorna: namnet på en WallStyle. */
    val wallStyle: String? = null,
    /** Menyns utseende: namnet på en MenuStyle. */
    val menuStyle: String? = null,
    /** Högst upp i Premiär-menyn: namnet på en MenuMark. Null: Tv-märket. */
    val menuMark: String? = null,
    /** Den egna bilden högst upp i menyn: sökvägen till appens kopia. */
    val menuLogo: String? = null,
    /** TMDB-nyckeln, DPAPI-krypterad som lösenorden. */
    val tmdbKey: String? = null,
    /** Egna bakgrundsbilder: sökvägar till appens kopior. */
    val backgrounds: List<String> = emptyList(),
    /** När appen senast öppnades: det som kommit till sedan dess är "nytt". 0: aldrig. */
    val lastVisitUtc: Long = 0L,
    /** Dölj det som bara finns på andra språk än svenska, nordiska och engelska. */
    val hideForeign: Boolean = false,
    /** Dolda kategorier, som "m|Action" (LibraryFilter.groupKey). */
    val hiddenGroups: List<String> = emptyList(),
    /** Egna Disneyval: filmens titel och år → samlingen, eller "NONE" för inte Disney. */
    val disneyChoices: Map<String, String> = emptyMap(),
    /** Brasan: var den visas, ljudet och klockan. */
    val fire: FireSettings = FireSettings(),
    /**
     * Tv:ns skärmsläckare: namnet på en SaverStyle (omslagsväggen, brasan eller en
     * scen). Null: som förr, brasan om fire.saver är på och annars väggen.
     */
    val saver: String? = null,
    /** De egna bakgrundsbilderna lever (moln, fåglar, vind, sol); annars glider de bara sakta. */
    val livingBackgrounds: Boolean = true,
    /** Fotbollssidans utseende: namnet på en FootballLook. Null: Midnatt. */
    val footballLook: String? = null,
    /** Liveresultaten överst i bilden medan en film eller kanal spelas. */
    val liveScoreBar: Boolean = true,
    /** Undertexternas storlek: namnet på en SubtitleSize. Null: Normal. */
    val subtitleSize: String? = null,
    /** Hur ofta allt hämtas på nytt av sig självt: namnet på en AutoRefresh. Null: en gång per dygn. */
    val autoRefresh: String? = null,
    /** De senaste sökningarna under Sök, nyast först. */
    val recentSearches: List<String> = emptyList(),
)

/** Brasan (se Fireplace.kt). Bakgrunden väljs bland omslagsväggarna (WallStyle.FIRE). */
data class FireSettings(
    /** Skärmsläckaren visar brasan i stället för omslagsväggen. */
    val saver: Boolean = false,
    /** I december: brasan som bakgrund och skärmsläckare, vad som än är valt annars. */
    val december: Boolean = false,
    /** Sprakets volym, 0–100. 0 är tyst. */
    val volume: Int = 35,
    /** Sprak också när brasan är bakgrund bakom sidorna. */
    val backdropSound: Boolean = false,
    /** Klockan i hörnet, i helskärm. */
    val clock: Boolean = true,
    /** Vilken brasa: namnet på en FireFilm. */
    val film: String? = null,
    /** Gnistor, glöd och värme ovanpå filmen. */
    val sparks: Boolean = true,
)

class Storage {
    private val sourcesFile: File get() = File(AppDirs.config, "sources.json")
    private val settingsFile: File get() = File(AppDirs.config, "settings.json")
    private val libraryDir: File get() = File(AppDirs.cache, "library").also { it.mkdirs() }

    // --- Källor ------------------------------------------------------------

    fun loadSources(): List<Source> = runCatching {
        val file = sourcesFile
        if (!file.isFile) return emptyList()
        val array = JSONArray(file.readText(Charsets.UTF_8))
        (0 until array.length()).mapNotNull { index -> array.optJSONObject(index)?.let(::sourceFromJson) }
    }.getOrDefault(emptyList())

    fun saveSources(sources: List<Source>) {
        val array = JSONArray()
        sources.forEach { array.put(it.toJson()) }
        writeAtomically(sourcesFile, array.toString(2).toByteArray(Charsets.UTF_8))
    }

    private fun Source.toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("type", type.name)
        .put("displayUrl", displayUrl)
        .put("username", username)
        .put("secret", secret)
        .put("liveExtension", liveExtension)
        .put("lastSyncUtc", lastSyncUtc)
        .put("channelsSyncUtc", channelsSyncUtc)

    private fun sourceFromJson(o: JSONObject): Source? {
        val id = o.optString("id", "").ifEmpty { return null }
        val type = runCatching { SourceType.valueOf(o.optString("type", "")) }.getOrNull() ?: return null
        return Source(
            id = id,
            name = o.optString("name", "").ifEmpty { "Källa" },
            type = type,
            displayUrl = o.optString("displayUrl", ""),
            username = o.optString("username", "").ifEmpty { null },
            secret = o.optString("secret", "").ifEmpty { null },
            liveExtension = o.optString("liveExtension", "").ifEmpty { "ts" },
            lastSyncUtc = if (o.has("lastSyncUtc")) o.optLong("lastSyncUtc", 0L) else null,
            channelsSyncUtc = if (o.has("channelsSyncUtc")) o.optLong("channelsSyncUtc", 0L) else null,
        )
    }

    // --- Inställningar -----------------------------------------------------

    fun loadSettings(): Settings = runCatching {
        val file = settingsFile
        if (!file.isFile) return Settings()
        val o = JSONObject(file.readText(Charsets.UTF_8))
        Settings(
            volume = o.optInt("volume", 80).coerceIn(0, 100),
            sharpScaling = o.optBoolean("sharpScaling", true),
            audioLanguage = if (o.has("audioLanguage")) o.optString("audioLanguage", "") else null,
            subtitleLanguage = if (o.has("subtitleLanguage")) o.optString("subtitleLanguage", "") else null,
            movieSort = o.optString("movieSort", "").ifEmpty { null },
            seriesSort = o.optString("seriesSort", "").ifEmpty { null },
            theme = o.optString("theme", "").ifEmpty { null },
            wallStyle = o.optString("wallStyle", "").ifEmpty { null },
            menuStyle = o.optString("menuStyle", "").ifEmpty { null },
            menuMark = o.optString("menuMark", "").ifEmpty { null },
            menuLogo = o.optString("menuLogo", "").ifEmpty { null },
            tmdbKey = o.optString("tmdbKey", "").ifEmpty { null },
            backgrounds = o.optJSONArray("backgrounds")?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it, "").ifEmpty { null } }
            }.orEmpty(),
            lastVisitUtc = o.optLong("lastVisitUtc", 0L),
            hideForeign = o.optBoolean("hideForeign", false),
            hiddenGroups = o.optJSONArray("hiddenGroups")?.let { array ->
                (0 until array.length()).mapNotNull { array.optString(it, "").ifEmpty { null } }
            }.orEmpty(),
            disneyChoices = o.optJSONObject("disneyChoices")?.let { choices ->
                choices.keys().asSequence().mapNotNull { key -> choices.optString(key, "").ifEmpty { null }?.let { key to it } }.toMap()
            }.orEmpty(),
            fire = o.optJSONObject("fire")?.let { f ->
                FireSettings(
                    saver = f.optBoolean("saver", false),
                    december = f.optBoolean("december", false),
                    volume = f.optInt("volume", 35).coerceIn(0, 100),
                    backdropSound = f.optBoolean("backdropSound", false),
                    clock = f.optBoolean("clock", true),
                    film = f.optString("film", "").ifEmpty { null },
                    sparks = f.optBoolean("sparks", true),
                )
            } ?: FireSettings(),
            saver = o.optString("saver", "").ifEmpty { null },
            livingBackgrounds = o.optBoolean("livingBackgrounds", true),
            footballLook = o.optString("footballLook", "").ifEmpty { null },
            liveScoreBar = o.optBoolean("liveScoreBar", true),
            subtitleSize = o.optString("subtitleSize", "").ifEmpty { null },
            autoRefresh = o.optString("autoRefresh", "").ifEmpty { null },
            recentSearches = o.optJSONArray("recentSearches")?.let { array ->
                List(array.length()) { array.optString(it) }.filter { it.isNotBlank() }
            }.orEmpty(),
        )
    }.getOrDefault(Settings())

    fun saveSettings(settings: Settings) {
        runCatching {
            val o = JSONObject()
                .put("volume", settings.volume)
                .put("sharpScaling", settings.sharpScaling)
                .put("audioLanguage", settings.audioLanguage)
                .put("subtitleLanguage", settings.subtitleLanguage)
                .put("movieSort", settings.movieSort)
                .put("seriesSort", settings.seriesSort)
                .put("theme", settings.theme)
                .put("wallStyle", settings.wallStyle)
                .put("menuStyle", settings.menuStyle)
                .put("menuMark", settings.menuMark)
                .put("menuLogo", settings.menuLogo)
                .put("tmdbKey", settings.tmdbKey)
                .put("backgrounds", JSONArray(settings.backgrounds))
                .put("lastVisitUtc", settings.lastVisitUtc)
                .put("hideForeign", settings.hideForeign)
                .put("hiddenGroups", JSONArray(settings.hiddenGroups))
                .put("disneyChoices", JSONObject(settings.disneyChoices))
                .put(
                    "fire",
                    JSONObject()
                        .put("saver", settings.fire.saver)
                        .put("december", settings.fire.december)
                        .put("volume", settings.fire.volume)
                        .put("backdropSound", settings.fire.backdropSound)
                        .put("clock", settings.fire.clock)
                        .put("sparks", settings.fire.sparks)
                        .put("film", settings.fire.film),
                )
                .put("saver", settings.saver)
                .put("livingBackgrounds", settings.livingBackgrounds)
                .put("footballLook", settings.footballLook)
                .put("liveScoreBar", settings.liveScoreBar)
                .put("subtitleSize", settings.subtitleSize)
                .put("autoRefresh", settings.autoRefresh)
                .put("recentSearches", JSONArray(settings.recentSearches))
            writeAtomically(settingsFile, o.toString(2).toByteArray(Charsets.UTF_8))
        }
    }

    // --- Biblioteket -------------------------------------------------------

    /**
     * Biblioteket sparas komprimerat och DPAPI-krypterat i sin helhet.
     *
     * M3U-adresser bär ofta inloggningen i klartext (…/live/robin/hemligt/1.ts),
     * så cachen är lika känslig som lösenordet. Utan DPAPI cachas ingenting;
     * då hämtas biblioteket om vid start i stället.
     */
    fun saveContent(sourceId: String, content: SourceContent): Boolean = runCatching {
        val raw = ByteArrayOutputStream(1 shl 20)
        // Med en buffert: annars går varje tal (fyra-åtta byte) en och en genom
        // komprimeringen, och ett stort bibliotek tar flera gånger så lång tid.
        DataOutputStream(BufferedOutputStream(GZIPOutputStream(raw, 1 shl 16), 1 shl 16)).use { writeContent(it, content) }
        val sealed = SecretBox.seal(raw.toByteArray()) ?: return false
        writeAtomically(cacheFile(sourceId), sealed)
        true
    }.getOrDefault(false)

    fun loadContent(sourceId: String): SourceContent? = runCatching {
        val file = cacheFile(sourceId)
        if (!file.isFile) return null
        val raw = SecretBox.unseal(file.readBytes()) ?: return null
        // Med en buffert: annars läses varje tal byte för byte ur uppackningen,
        // vilket var det mesta av tiden det tog att läsa biblioteket vid start.
        DataInputStream(BufferedInputStream(GZIPInputStream(ByteArrayInputStream(raw), 1 shl 16), 1 shl 16)).use { readContent(it, sourceId) }
    }.getOrNull()

    fun deleteContent(sourceId: String) {
        runCatching { cacheFile(sourceId).delete() }
    }

    private fun cacheFile(sourceId: String): File =
        File(libraryDir, sourceId.filter { it.isLetterOrDigit() || it == '-' } + ".bin")

    private fun writeContent(out: DataOutputStream, c: SourceContent) {
        out.writeInt(MAGIC)
        out.writeInt(FORMAT)
        out.writeText(c.epgUrl)
        out.writeStrings(c.liveGroups)
        out.writeStrings(c.movieGroups)
        out.writeStrings(c.seriesGroups)

        out.writeInt(c.channels.size)
        for (ch in c.channels) {
            out.writeText(ch.name)
            out.writeText(ch.group)
            out.writeText(ch.logo)
            out.writeInt(ch.number ?: NONE)
            out.writeText(ch.epgId)
            out.writeText(ch.url)
            out.writeInt(ch.streamId ?: NONE)
        }

        out.writeInt(c.movies.size)
        for (m in c.movies) {
            out.writeInt(m.streamId)
            out.writeText(m.name)
            out.writeText(m.group)
            out.writeText(m.poster)
            out.writeDouble(m.rating ?: Double.NaN)
            out.writeLong(m.addedUtc)
            out.writeText(m.extension)
        }

        out.writeInt(c.series.size)
        for (s in c.series) {
            out.writeInt(s.seriesId)
            out.writeText(s.name)
            out.writeText(s.group)
            out.writeText(s.cover)
            out.writeText(s.backdrop)
            out.writeText(s.plot)
            out.writeText(s.genre)
            out.writeText(s.releaseDate)
            out.writeDouble(s.rating ?: Double.NaN)
            out.writeText(s.trailer)
            out.writeLong(s.addedUtc)
        }
    }

    private fun readContent(input: DataInputStream, sourceId: String): SourceContent? {
        if (input.readInt() != MAGIC || input.readInt() != FORMAT) return null
        val epgUrl = input.readText()
        val liveGroups = input.readStrings()
        val movieGroups = input.readStrings()
        val seriesGroups = input.readStrings()

        val channels = List(input.readCount()) { index ->
            LiveChannel(
                key = "$sourceId:c$index",
                sourceId = sourceId,
                name = input.readText().orEmpty(),
                group = input.readText() ?: UNCATEGORIZED,
                logo = input.readText(),
                number = input.readInt().takeIf { it != NONE },
                epgId = input.readText(),
                url = input.readText(),
                streamId = input.readInt().takeIf { it != NONE },
            )
        }

        val movies = List(input.readCount()) { index ->
            Movie(
                key = "$sourceId:m$index",
                sourceId = sourceId,
                streamId = input.readInt(),
                name = input.readText().orEmpty(),
                group = input.readText() ?: UNCATEGORIZED,
                poster = input.readText(),
                rating = input.readDouble().takeUnless { it.isNaN() },
                addedUtc = input.readLong(),
                extension = input.readText() ?: "mp4",
            )
        }

        val series = List(input.readCount()) { index ->
            Series(
                key = "$sourceId:s$index",
                sourceId = sourceId,
                seriesId = input.readInt(),
                name = input.readText().orEmpty(),
                group = input.readText() ?: UNCATEGORIZED,
                cover = input.readText(),
                backdrop = input.readText(),
                plot = input.readText(),
                genre = input.readText(),
                releaseDate = input.readText(),
                rating = input.readDouble().takeUnless { it.isNaN() },
                trailer = input.readText(),
                addedUtc = input.readLong(),
            )
        }

        return SourceContent(channels, movies, series, liveGroups, movieGroups, seriesGroups, epgUrl)
    }

    private fun writeAtomically(target: File, bytes: ByteArray) {
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeBytes(bytes)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        const val MAGIC = 0x4E545631 // "NTV1"
        // Höjs när formatet ändras. En cache i gammalt format läses inte, och
        // källan hämtas då om automatiskt vid start.
        const val FORMAT = 3
        const val NONE = Int.MIN_VALUE
        const val MAX_ITEMS = 2_000_000
    }

    // Egen längdprefixad UTF-8 i stället för writeUTF: den har ett tak på
    // 64 kB per sträng, och handlingar kan vara långa.
    private fun DataOutputStream.writeText(value: String?) {
        if (value == null) {
            writeInt(-1)
            return
        }
        val bytes = value.toByteArray(Charsets.UTF_8)
        writeInt(bytes.size)
        write(bytes)
    }

    private fun DataInputStream.readText(): String? {
        val size = readInt()
        if (size < 0) return null
        if (size > 16 shl 20) throw IOException("Trasig cache")
        val bytes = ByteArray(size)
        readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }

    private fun DataOutputStream.writeStrings(values: List<String>) {
        writeInt(values.size)
        values.forEach { writeText(it) }
    }

    private fun DataInputStream.readStrings(): List<String> =
        List(readCount()) { readText().orEmpty() }

    private fun DataInputStream.readCount(): Int {
        val count = readInt()
        if (count < 0 || count > MAX_ITEMS) throw IOException("Trasig cache")
        return count
    }
}
