package se.norrsken.tv.desktop.data

import org.json.JSONArray
import se.norrsken.tv.data.playlist.ImportState
import se.norrsken.tv.data.playlist.XtreamCredentials
import se.norrsken.tv.data.playlist.parseM3u
import se.norrsken.tv.data.remote.PlaylistDownloader
import se.norrsken.tv.data.xtream.XtreamClient
import java.net.URLEncoder

/**
 * Hämtar en källa och gör om den till [SourceContent].
 *
 * Själva arbetet — nedladdning med omdirigeringar och gzip, M3U-parsning
 * rad för rad, Xtream-API:ts slarviga typer — görs av exakt samma kod som i
 * Android-appen. Det här är bara översättningen till Windows-modellerna.
 *
 * Blockerande: anropas från Dispatchers.IO.
 */
class Importer(
    private val downloader: PlaylistDownloader,
    private val xtream: XtreamClient,
) {

    fun importM3u(
        sourceId: String,
        url: String,
        userAgent: String,
        report: (ImportState) -> Unit,
    ): SourceContent {
        report(ImportState.Fetching("spellistan"))
        val playlist = downloader.open(url, userAgent) { reader ->
            parseM3u(reader) { parsed -> report(ImportState.Parsing("kanaler", parsed)) }
        }

        val channels = playlist.entries.mapIndexed { index, entry ->
            LiveChannel(
                key = "$sourceId:c$index",
                sourceId = sourceId,
                name = entry.name,
                group = entry.group ?: UNCATEGORIZED,
                logo = entry.logoUrl,
                number = entry.channelNumber,
                epgId = entry.tvgId,
                url = entry.url,
                streamId = null,
            )
        }

        return SourceContent(
            channels = channels,
            movies = emptyList(),
            series = emptyList(),
            liveGroups = channels.map { it.group }.distinct(),
            movieGroups = emptyList(),
            seriesGroups = emptyList(),
            epgUrl = playlist.epgUrl,
        )
    }

    fun importXtream(
        sourceId: String,
        credentials: XtreamCredentials,
        report: (ImportState) -> Unit,
    ): SourceContent {
        // Kontrollen först: är uppgifterna fel finns ingen anledning att
        // hämta tiotusen kanaler.
        report(ImportState.Fetching("kontot"))
        xtream.authenticate(credentials)

        report(ImportState.Fetching("kanaler"))
        val (channels, liveGroups) = importXtreamLive(sourceId, credentials)
        report(ImportState.Parsing("kanaler", channels.size))

        report(ImportState.Fetching("filmer"))
        val vodCategories = xtream.vodCategories(credentials)
        val vodNames = vodCategories.associate { it.id to it.name }
        val movies = xtream.vodStreams(credentials).mapIndexed { index, vod ->
            Movie(
                key = "$sourceId:m$index",
                sourceId = sourceId,
                streamId = vod.streamId,
                name = vod.name,
                group = vod.categoryId?.let(vodNames::get) ?: UNCATEGORIZED,
                poster = vod.icon,
                rating = vod.rating,
                addedUtc = vod.addedUtc,
                extension = vod.containerExtension,
            )
        }
        report(ImportState.Parsing("filmer", movies.size))

        // Bara serielistan. Avsnitten hämtas när serien öppnas — ett anrop per
        // serie gånger tusentals serier får paneler att strypa kontot.
        report(ImportState.Fetching("serier"))
        val seriesCategories = xtream.seriesCategories(credentials)
        val seriesNames = seriesCategories.associate { it.id to it.name }
        val series = xtream.seriesList(credentials).mapIndexed { index, s ->
            Series(
                key = "$sourceId:s$index",
                sourceId = sourceId,
                seriesId = s.seriesId,
                name = s.name,
                group = s.categoryId?.let(seriesNames::get) ?: UNCATEGORIZED,
                cover = s.cover,
                backdrop = s.backdrop,
                plot = s.plot,
                genre = s.genre,
                releaseDate = s.releaseDate,
                rating = s.rating,
                trailer = s.trailer,
                addedUtc = s.lastModifiedUtc,
            )
        }
        report(ImportState.Parsing("serier", series.size))

        return SourceContent(
            channels = channels,
            movies = movies,
            series = series,
            liveGroups = liveGroups,
            movieGroups = vodCategories.map { it.name },
            seriesGroups = seriesCategories.map { it.name },
            // Tablån kommer i en senare fas. Adressen bär lösenordet och
            // sparas därför inte i onödan.
            epgUrl = null,
        )
    }

    /**
     * Bara kanalerna och deras kategorier. Vid varje start hämtas de om, så
     * att evenemangskanalerna har dagens namn; filmerna och serierna står kvar.
     */
    fun importXtreamLive(sourceId: String, credentials: XtreamCredentials): Pair<List<LiveChannel>, List<String>> {
        val liveCategories = xtream.liveCategories(credentials)
        val liveNames = liveCategories.associate { it.id to it.name }
        val channels = xtream.liveStreams(credentials).mapIndexed { index, stream ->
            LiveChannel(
                key = "$sourceId:c$index",
                sourceId = sourceId,
                name = stream.name,
                group = stream.categoryId?.let(liveNames::get) ?: UNCATEGORIZED,
                logo = stream.icon,
                number = stream.number,
                epgId = stream.epgChannelId,
                url = null,
                streamId = stream.streamId,
            )
        }
        return channels to liveCategories.map { it.name }
    }

    /**
     * Fotboll: bara kanalerna i några kategorier — evenemangskanalerna, som
     * byter namn under dagen — utan att hämta hela listan. [choose] väljer
     * bland leverantörens kategorier som de ser ut nu, så att också nya och
     * tidigare tomma kategorier kommer med. Kategorier som inte gick att hämta
     * saknas i svaret. Nycklarna sätts när kanalerna läggs in i listan.
     */
    fun importXtreamGroups(
        sourceId: String,
        credentials: XtreamCredentials,
        choose: (categories: List<String>) -> List<String>,
    ): XtreamGroups {
        val all = xtream.liveCategories(credentials)
        val allNames = all.map { it.name }
        val wanted = choose(allNames).toSet()
        val categories = all.filter { it.name in wanted }
        if (categories.isEmpty()) return XtreamGroups(emptyMap(), allNames)
        val names = categories.associate { it.id to it.name }
        val result = LinkedHashMap<String, MutableList<LiveChannel>>()
        for (category in categories) {
            val url = buildString {
                append(credentials.baseUrl)
                append("/player_api.php?username=").append(enc(credentials.username))
                append("&password=").append(enc(credentials.password))
                append("&action=get_live_streams&category_id=").append(enc(category.id))
            }
            val array = runCatching { JSONArray(downloader.readText(url, credentials.userAgent)) }.getOrNull() ?: continue
            var foreign = false
            for (index in 0 until array.length()) {
                val o = array.optJSONObject(index) ?: continue
                val categoryId = o.optString("category_id")
                // Paneler som inte bryr sig om category_id skickar hela listan:
                // då räcker det svaret för alla kategorierna.
                val group = if (categoryId.isEmpty()) category.name else names[categoryId]
                if (categoryId.isNotEmpty() && categoryId != category.id) foreign = true
                if (group == null) continue
                result.getOrPut(group) { ArrayList() } += LiveChannel(
                    key = "",
                    sourceId = sourceId,
                    name = o.optString("name").ifEmpty { "Namnlös kanal" },
                    group = group,
                    logo = o.optString("stream_icon").ifEmpty { null },
                    number = o.optString("num").toIntOrNull(),
                    epgId = o.optString("epg_channel_id").ifEmpty { null },
                    url = null,
                    streamId = o.optInt("stream_id"),
                )
            }
            // En tom kategori är tom: evenemangen är slut för dagen.
            result.getOrPut(category.name) { ArrayList() }
            if (foreign) {
                // Hela listan kom: alla kategorier som efterfrågades finns i den.
                categories.forEach { result.getOrPut(it.name) { ArrayList() } }
                break
            }
        }
        return XtreamGroups(result, allNames)
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
}

/** Kategorierna som hämtades på nytt, med sina kanaler, och alla leverantörens kategorier som de ser ut nu. */
class XtreamGroups(val channels: Map<String, List<LiveChannel>>, val categories: List<String>)
