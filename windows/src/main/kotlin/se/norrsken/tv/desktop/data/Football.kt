package se.norrsken.tv.desktop.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Fliken Fotboll: matcher, tabeller och startelvor från ESPN:s öppna data.
 * Ingen nyckel behövs. Allt läses tolerant: saknas ett fält blir det tomt i
 * stället för att något går sönder.
 *
 * Utöver ligorna två lag: Malmö FF och herrlandslaget. Deras matcher hämtas
 * ur alla tävlingar de spelar i, ett halvår runt idag, så att nästa match
 * syns också när den ligger långt fram.
 */
enum class League(
    val slug: String,
    val title: String,
    val short: String,
    val accent: Long,
    /** Tävlingarna matcherna hämtas ur. En liga: sin egen. */
    val sources: List<String> = listOf(slug),
    /** Ett lag: bara dess matcher ur tävlingarna (ESPN:s id och namn). */
    val teamId: String? = null,
    val teamName: String? = null,
) {
    MALMO_FF(
        "swe.1",
        "Malmö FF",
        "MFF",
        0xFF6CB4EE,
        sources = listOf(
            "swe.1",
            "uefa.champions",
            "uefa.europa",
            "uefa.europa.conf",
            "uefa.champions_qual",
            "uefa.europa_qual",
            "uefa.europa.conf_qual",
            "club.friendly",
        ),
        teamId = "2720",
        teamName = "Malmö FF",
    ),
    SWEDEN(
        "uefa.nations",
        "Sverige",
        "SVE",
        0xFF0A6FC2,
        sources = listOf("uefa.nations", "uefa.euroq", "fifa.worldq.uefa", "fifa.friendly"),
        teamId = "466",
        // Landslagens namn skrivs på svenska när de läses (se COUNTRY_SV).
        teamName = "Sverige",
    ),
    ALLSVENSKAN("swe.1", "Allsvenskan", "Allsvenskan", 0xFF2E9BFF),
    CHAMPIONS_LEAGUE("uefa.champions", "Champions League", "CL", 0xFF3D6BFF),
    // Europa- och Conference League: Disney+ i Sverige.
    EUROPA_LEAGUE("uefa.europa", "Europa League", "EL", 0xFFFF7A1A),
    CONFERENCE_LEAGUE("uefa.europa.conf", "Conference League", "ECL", 0xFF2BD46B),
    PREMIER_LEAGUE("eng.1", "Premier League", "PL", 0xFFA24DFF),
    LA_LIGA("esp.1", "LaLiga", "LaLiga", 0xFFFF5A4E),
    ;

    /** Ett lag (Malmö FF, landslaget), inte en liga. */
    val isTeam: Boolean get() = teamId != null

    /** En vanlig liga med tabell. */
    val hasTable: Boolean get() = teamId == null
}

/**
 * Tävlingen en match spelas i, kort och på svenska, efter ESPN:s namn på den:
 * "Allsvenskan", "EL-kval", "Nations League", "Träningsmatch".
 */
fun competitionName(slug: String): String = when (slug) {
    "swe.1" -> "Allsvenskan"
    "uefa.champions" -> "Champions League"
    "uefa.europa" -> "Europa League"
    "uefa.europa.conf" -> "Conference League"
    "uefa.champions_qual" -> "CL-kval"
    "uefa.europa_qual" -> "EL-kval"
    "uefa.europa.conf_qual" -> "ECL-kval"
    "club.friendly", "fifa.friendly" -> "Träningsmatch"
    "uefa.nations" -> "Nations League"
    "uefa.euroq" -> "EM-kval"
    "fifa.worldq.uefa" -> "VM-kval"
    "uefa.euro" -> "EM"
    "fifa.world" -> "VM"
    "eng.1" -> "Premier League"
    "esp.1" -> "LaLiga"
    else -> "Match"
}

/** Malmö FF, hur ESPN än skriver namnet: "Malmö FF", "Malmo FF", "Malmö". */
fun FootballTeam.isMalmoFF(): Boolean {
    val n = normalizeName(name)
    val s = normalizeName(short)
    return n == "malmo ff" || n == "malmo" || n.startsWith("malmo ff ") || s == "malmo ff" || s == "malmo"
}

/** Malmö FF spelar. */
fun FootballMatch.isMalmoFF(): Boolean = home.isMalmoFF() || away.isMalmoFF()

class FootballTeam(
    val id: String,
    val name: String,
    val short: String,
    val abbreviation: String,
    val logo: String?,
    /** Formen i de senaste matcherna som ESPN skriver den: W, D, L. */
    val form: String?,
    /** Lagets färger som 0xFFRRGGBB, när ESPN skickar dem. */
    val color: Long? = null,
    val alternateColor: Long? = null,
)

enum class MatchState { UPCOMING, LIVE, FINISHED, POSTPONED }

class MatchGoal(val minute: String, val home: Boolean, val player: String, val penalty: Boolean, val ownGoal: Boolean)

class FootballMatch(
    val id: String,
    val league: League,
    val kickoff: Long,
    val state: MatchState,
    /** "67'", "Halvtid", "Slut", "Uppskjuten". Tomt före avspark. */
    val status: String,
    val home: FootballTeam,
    val away: FootballTeam,
    val homeScore: Int?,
    val awayScore: Int?,
    val venue: String?,
    val goals: List<MatchGoal>,
    /** Tävlingen hos ESPN, för matchens detaljer: landslagets matcher kommer från flera. */
    val slug: String = league.slug,
)

class TableRow(
    val rank: Int,
    val team: FootballTeam,
    val played: Int,
    val won: Int,
    val drawn: Int,
    val lost: Int,
    val goalDiff: Int,
    val points: Int,
    /** Vad placeringen ger, som ESPN skriver det: "Champions League", "Relegation". */
    val zone: String?,
    /** Zonens färg som 0xFFRRGGBB. */
    val zoneColor: Long?,
)

class LineupPlayer(
    val number: String,
    val name: String,
    val shortName: String,
    /** ESPN:s position: "G", "CD-L", "RB", "DM", "AM", "LW", "F" … */
    val position: String,
    val place: Int,
    val starter: Boolean,
    val subbedIn: Boolean,
    val subbedOut: Boolean,
)

class Lineup(val teamId: String, val home: Boolean, val formation: String?, val players: List<LineupPlayer>) {
    val starters: List<LineupPlayer> get() = players.filter { it.starter }
    val bench: List<LineupPlayer> get() = players.filter { !it.starter }
}

enum class EventKind { GOAL, PENALTY, OWN_GOAL, YELLOW, RED, SUB }

class MatchEvent(
    val minute: String,
    val kind: EventKind,
    /** Hemmalaget, bortalaget, eller null när det inte framgår. */
    val home: Boolean?,
    val player: String,
    /** Passningsläggaren vid mål, spelaren som går ut vid byte. */
    val other: String?,
)

class MatchStat(val label: String, val home: String, val away: String, val homeShare: Float)

class MatchDetail(
    val lineups: List<Lineup>,
    val events: List<MatchEvent>,
    val stats: List<MatchStat>,
    val venue: String?,
    val referee: String?,
    val attendance: Int?,
) {
    val lineupsReleased: Boolean get() = lineups.any { it.starters.isNotEmpty() }
}

class FootballClient {

    /**
     * Ligans matcher mellan två dagar, båda medräknade. Sedan september 2026
     * svarar ESPN 400 på datumintervall ("20261030-20261120"), så perioden
     * hämtas som hela månader ("202610", "202611") och sållas här.
     */
    fun matches(league: League, from: LocalDate, to: LocalDate): List<FootballMatch> {
        val last = YearMonth.from(to)
        val months = generateSequence(YearMonth.from(from)) { it.plusMonths(1) }
            .takeWhile { !it.isAfter(last) }
            .map { it.format(MONTH) }
            .toList()
        return scoreboard(league, months).filter { localDay(it.kickoff) in from..to }
    }

    /**
     * Ligans matcher de här dagarna, en fråga per dag: ställningen medan matcher
     * pågår. Ett lag: bara ur [sources], tävlingarna dess matcher de dagarna hör till.
     */
    fun matchesOn(league: League, days: List<LocalDate>, sources: List<String> = league.sources): List<FootballMatch> =
        scoreboard(league, days.distinct().map { it.format(DateTimeFormatter.BASIC_ISO_DATE) }, sources)

    /**
     * En fråga per tävling och datum, "20261106" eller "202611". Samma match i
     * två svar räknas en gång. Ett lag: bara dess matcher, och en tävling som
     * inte svarar hoppas över så länge någon annan gör det.
     */
    private fun scoreboard(league: League, dates: List<String>, sources: List<String> = league.sources): List<FootballMatch> {
        val found = LinkedHashMap<String, FootballMatch>()
        val team = league.isTeam
        var failure: IOException? = null
        var answered = false
        for (source in sources) {
            for (value in dates) {
                val root = try {
                    get("$SITE/$source/scoreboard?dates=$value&limit=1000")
                } catch (error: IOException) {
                    if (!team) throw error
                    if (failure == null) failure = error
                    continue
                }
                answered = true
                if (!team) root.optJSONArray("leagues")?.optJSONObject(0)?.let { rememberLogo(league, it) }
                val events = root.optJSONArray("events") ?: continue
                for (event in objects(events)) {
                    val match = runCatching { parseMatch(league, source, event) }.getOrNull() ?: continue
                    if (team && !plays(league, match.home) && !plays(league, match.away)) continue
                    found[match.id] = match
                }
            }
        }
        if (!answered) failure?.let { throw it }
        return found.values.toList()
    }

    /** Laget som [league] följer, med ESPN:s id eller namn ("Malmö FF" och "Malmo FF" är samma). */
    private fun plays(league: League, team: FootballTeam): Boolean {
        if (team.id == league.teamId) return true
        val name = league.teamName ?: return false
        return normalizeName(team.name) == normalizeName(name)
    }

    private fun localDay(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

    /** Ligornas officiella loggor, som ESPN skickar med matcherna. */
    private val logos = ConcurrentHashMap<League, String>()

    fun logoOf(league: League): String? = logos[league]

    /** Den ljusa varianten för mörk bakgrund när den finns, annars den vanliga. */
    private fun rememberLogo(league: League, json: JSONObject) {
        val all = json.optJSONArray("logos") ?: return
        var plain: String? = null
        for (logo in objects(all)) {
            val href = logo.text("href") ?: continue
            val rel = logo.optJSONArray("rel")
            val dark = rel != null && (0 until rel.length()).any { rel.optString(it) == "dark" }
            if (dark) {
                logos[league] = href
                return
            }
            if (plain == null) plain = href
        }
        plain?.let { logos.putIfAbsent(league, it) }
    }

    /** Ligatabellen, bäst först. ESPN har den under två sökvägar; den andra är reserv. */
    fun table(league: League): List<TableRow> {
        if (!league.hasTable) return emptyList()
        val first = runCatching { parseTable(get("$STANDINGS/${league.slug}/standings")) }
        first.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        val second = runCatching { parseTable(get("$SITE/${league.slug}/standings")) }
        second.getOrNull()?.takeIf { it.isNotEmpty() }?.let { return it }
        // Inget att visa: felet från den första vägen säger mest.
        first.exceptionOrNull()?.let { throw it }
        second.exceptionOrNull()?.let { throw it }
        return emptyList()
    }

    private fun parseTable(root: JSONObject): List<TableRow> {
        val entries = ArrayList<JSONObject>()
        val groups = root.optJSONArray("children")
        if (groups != null) {
            for (group in objects(groups)) {
                group.optJSONObject("standings")?.optJSONArray("entries")?.let { entries += objects(it) }
            }
        } else {
            root.optJSONObject("standings")?.optJSONArray("entries")?.let { entries += objects(it) }
        }
        return entries.mapIndexedNotNull { index, entry -> runCatching { parseRow(entry, index + 1) }.getOrNull() }
            .sortedBy { it.rank }
    }

    /** Startelvor, händelser och statistik för en match. [slug]: matchens tävling hos ESPN. */
    fun detail(slug: String, matchId: String, homeTeamId: String): MatchDetail {
        val root = get("$SITE/$slug/summary?event=$matchId")

        val lineups = ArrayList<Lineup>()
        root.optJSONArray("rosters")?.let { rosters ->
            for (roster in objects(rosters)) {
                val players = ArrayList<LineupPlayer>()
                roster.optJSONArray("roster")?.let { list ->
                    for (p in objects(list)) {
                        val athlete = p.optJSONObject("athlete") ?: continue
                        val name = athlete.text("displayName") ?: continue
                        players += LineupPlayer(
                            number = p.text("jersey") ?: "",
                            name = name,
                            shortName = athlete.text("shortName") ?: name,
                            position = p.optJSONObject("position")?.text("abbreviation") ?: "",
                            place = p.text("formationPlace")?.toIntOrNull() ?: 0,
                            starter = p.optBoolean("starter", false),
                            subbedIn = p.optBoolean("subbedIn", false),
                            subbedOut = p.optBoolean("subbedOut", false),
                        )
                    }
                }
                lineups += Lineup(
                    teamId = roster.optJSONObject("team")?.text("id") ?: "",
                    home = roster.text("homeAway") == "home",
                    formation = roster.text("formation"),
                    players = players,
                )
            }
        }

        val events = ArrayList<MatchEvent>()
        root.optJSONArray("keyEvents")?.let { list ->
            for (k in objects(list)) {
                val type = k.optJSONObject("type")
                val what = ((type?.text("type") ?: "") + " " + (type?.text("text") ?: "")).lowercase()
                val words = what.split(' ', '-', '_', '/')
                val kind = when {
                    // VAR-beslut och bortdömda mål är inga mål.
                    "var" in words || "disallowed" in what || "cancelled" in what || "canceled" in what -> continue
                    "own" in what && "goal" in what -> EventKind.OWN_GOAL
                    "penalty" in what && ("scored" in what || "goal" in what) -> EventKind.PENALTY
                    "penalty" in what -> continue
                    "goal" in what -> EventKind.GOAL
                    "red" in what -> EventKind.RED
                    "yellow" in what -> EventKind.YELLOW
                    "substitution" in what -> EventKind.SUB
                    else -> continue
                }
                val people = k.optJSONArray("participants")?.let { array ->
                    objects(array).mapNotNull { it.optJSONObject("athlete")?.text("displayName") }
                }.orEmpty()
                var player = people.getOrNull(0) ?: ""
                var other = people.getOrNull(1)
                if (kind == EventKind.SUB) {
                    // "Substitution, Fulham. Raúl Jiménez replaces Rodrigo Muniz."
                    val text = k.text("text") ?: ""
                    val sentence = text.substringAfter(". ", text)
                    if (" replaces " in sentence) {
                        player = sentence.substringBefore(" replaces ").trim()
                        other = sentence.substringAfter(" replaces ").trim().trimEnd('.')
                    }
                }
                if (player.isEmpty()) player = k.text("shortText") ?: continue
                val teamId = k.optJSONObject("team")?.text("id")
                events += MatchEvent(
                    minute = k.optJSONObject("clock")?.text("displayValue") ?: "",
                    kind = kind,
                    home = teamId?.let { it == homeTeamId },
                    player = player,
                    other = other,
                )
            }
        }

        val byTeam = HashMap<String, Map<String, String>>()
        root.optJSONObject("boxscore")?.optJSONArray("teams")?.let { teams ->
            for (t in objects(teams)) {
                val id = t.optJSONObject("team")?.text("id") ?: continue
                val values = HashMap<String, String>()
                t.optJSONArray("statistics")?.let { list ->
                    for (s in objects(list)) {
                        val name = s.text("name") ?: continue
                        values[name] = s.text("displayValue") ?: ""
                    }
                }
                byTeam[id] = values
            }
        }
        val homeStats = byTeam[homeTeamId]
        val awayStats = byTeam.entries.firstOrNull { it.key != homeTeamId }?.value
        val stats = if (homeStats == null || awayStats == null) {
            emptyList()
        } else {
            STAT_LABELS.mapNotNull { (name, label) ->
                val h = homeStats[name]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val a = awayStats[name]?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val hv = h.toFloatOrNull() ?: 0f
                val av = a.toFloatOrNull() ?: 0f
                val share = if (hv + av > 0f) hv / (hv + av) else 0.5f
                if (name == "possessionPct") {
                    MatchStat(label, "${hv.roundToInt()} %", "${av.roundToInt()} %", share)
                } else {
                    MatchStat(label, h, a, share)
                }
            }
        }

        val info = root.optJSONObject("gameInfo")
        return MatchDetail(
            lineups = lineups,
            events = events,
            stats = stats,
            venue = info?.optJSONObject("venue")?.text("fullName"),
            referee = info?.optJSONArray("officials")?.optJSONObject(0)?.text("displayName"),
            attendance = info?.optInt("attendance", 0)?.takeIf { it > 0 },
        )
    }

    private fun parseMatch(league: League, slug: String, e: JSONObject): FootballMatch? {
        val competition = e.optJSONArray("competitions")?.optJSONObject(0) ?: return null
        val competitors = competition.optJSONArray("competitors") ?: return null
        var homeJson: JSONObject? = null
        var awayJson: JSONObject? = null
        for (c in objects(competitors)) {
            if (c.text("homeAway") == "home") homeJson = c else awayJson = c
        }
        val homeSide = homeJson ?: return null
        val awaySide = awayJson ?: return null
        val national = slug in NATIONAL_COMPETITIONS
        val home = parseTeam(homeSide.optJSONObject("team") ?: return null, homeSide.text("form"), national)
        val away = parseTeam(awaySide.optJSONObject("team") ?: return null, awaySide.text("form"), national)

        val status = e.optJSONObject("status") ?: competition.optJSONObject("status")
        val type = status?.optJSONObject("type")
        val name = (type?.text("name") ?: "").uppercase()
        val detail = (type?.text("shortDetail") ?: "").uppercase()
        val state = when {
            "POSTPON" in name || "CANCEL" in name || "ABANDON" in name || "SUSPEND" in name -> MatchState.POSTPONED
            type?.text("state") == "in" -> MatchState.LIVE
            type?.text("state") == "post" -> MatchState.FINISHED
            else -> MatchState.UPCOMING
        }
        val statusText = when (state) {
            MatchState.LIVE -> when {
                "HALFTIME" in name || detail == "HT" -> "Halvtid"
                "SHOOTOUT" in name -> "Straffar"
                else -> status?.text("displayClock") ?: type?.text("shortDetail") ?: ""
            }
            MatchState.FINISHED -> when {
                "PEN" in detail || "PENALT" in name -> "Slut, straffar"
                "AET" in detail || "EXTRA" in name -> "Slut, förlängning"
                else -> "Slut"
            }
            MatchState.POSTPONED -> if ("CANCEL" in name) "Inställd" else "Uppskjuten"
            MatchState.UPCOMING -> ""
        }
        val kickoff = parseDate(e.text("date")) ?: parseDate(competition.text("date")) ?: return null

        val goals = ArrayList<MatchGoal>()
        competition.optJSONArray("details")?.let { details ->
            for (d in objects(details)) {
                if (!d.optBoolean("scoringPlay", false)) continue
                val scorer = d.optJSONArray("athletesInvolved")?.optJSONObject(0)
                goals += MatchGoal(
                    minute = d.optJSONObject("clock")?.text("displayValue") ?: "",
                    home = d.optJSONObject("team")?.text("id") == home.id,
                    player = scorer?.text("shortName") ?: scorer?.text("displayName") ?: "",
                    penalty = d.optBoolean("penaltyKick", false),
                    ownGoal = d.optBoolean("ownGoal", false),
                )
            }
        }
        val played = state == MatchState.LIVE || state == MatchState.FINISHED
        return FootballMatch(
            id = e.text("id") ?: competition.text("id") ?: return null,
            league = league,
            kickoff = kickoff,
            state = state,
            status = statusText,
            home = home,
            away = away,
            homeScore = if (played) score(homeSide) else null,
            awayScore = if (played) score(awaySide) else null,
            venue = competition.optJSONObject("venue")?.text("fullName"),
            goals = goals,
            slug = slug,
        )
    }

    private fun parseRow(e: JSONObject, position: Int): TableRow? {
        val team = parseTeam(e.optJSONObject("team") ?: return null, null)
        val values = HashMap<String, Double>()
        e.optJSONArray("stats")?.let { list ->
            for (s in objects(list)) {
                val name = s.text("name") ?: continue
                val value = s.optDouble("value", Double.NaN)
                if (!value.isNaN()) values[name] = value
            }
        }
        fun stat(name: String): Int = values[name]?.toInt() ?: 0
        val note = e.optJSONObject("note")
        return TableRow(
            rank = stat("rank").takeIf { it > 0 } ?: position,
            team = team,
            played = stat("gamesPlayed"),
            won = stat("wins"),
            drawn = stat("ties"),
            lost = stat("losses"),
            goalDiff = stat("pointDifferential"),
            points = stat("points"),
            zone = note?.text("description"),
            zoneColor = note?.text("color")?.let { parseColor(it) },
        )
    }

    /** [national]: ett landslag, vars namn skrivs på svenska ("Estonia" → "Estland"). */
    private fun parseTeam(t: JSONObject, form: String?, national: Boolean = false): FootballTeam {
        val english = t.text("displayName") ?: t.text("name") ?: "?"
        val name = if (national) COUNTRY_SV[english] ?: english else english
        val short = (t.text("shortDisplayName") ?: english).let { if (national) COUNTRY_SV[it] ?: it else it }
        return FootballTeam(
            id = t.text("id") ?: english,
            name = name,
            short = if (national && name != english) name else short,
            abbreviation = t.text("abbreviation") ?: name.take(3).uppercase(),
            logo = t.text("logo") ?: t.optJSONArray("logos")?.optJSONObject(0)?.text("href"),
            form = form,
            color = t.text("color")?.let { parseColor(it) },
            alternateColor = t.text("alternateColor")?.let { parseColor(it) },
        )
    }

    private fun score(side: JSONObject): Int? = when (val raw = side.opt("score")) {
        is Number -> raw.toInt()
        is String -> raw.toIntOrNull()
        is JSONObject -> raw.text("displayValue")?.toIntOrNull() ?: raw.optDouble("value", Double.NaN).takeIf { !it.isNaN() }?.toInt()
        else -> null
    }

    private fun parseDate(value: String?): Long? =
        value?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }

    private fun parseColor(value: String): Long? {
        val hex = value.trim().removePrefix("#")
        if (hex.length != 6) return null
        return hex.toLongOrNull(16)?.let { 0xFF000000L or it }
    }

    /**
     * Sedan augusti 2026 spärrar ESPN ofta site.api.espn.com ("You don't have
     * permission"), särskilt för program som utger sig för att vara en
     * webbläsare. site.web.api.espn.com svarar på samma frågor. Adressen som
     * svarade senast provas först, den andra är reserv.
     */
    private fun get(path: String): JSONObject {
        val first = preferredHost
        var failure: IOException? = null
        for (host in listOf(first) + HOSTS.filter { it != first }) {
            try {
                val result = fetch("https://$host$path")
                preferredHost = host
                return result
            } catch (error: IOException) {
                if (failure == null) failure = error
            }
        }
        throw failure ?: IOException("ESPN svarade inte")
    }

    private fun fetch(url: String): JSONObject {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 15_000
        // Inte "Mozilla": ESPN spärrar program som säger sig vara en webbläsare utan att vara det.
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "application/json")
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IOException("ESPN svarade $code")
            val text = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            // En spärrsida i stället för data räknas som ett fel, så att reservadressen provas.
            if (!text.trimStart().startsWith("{")) throw IOException("ESPN svarade utan data")
            return JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }

    /** Adressen som svarade senast. Läses och skrivs från flera hämtningar samtidigt. */
    @Volatile
    private var preferredHost: String = HOSTS[0]

    private companion object {
        const val SITE = "/apis/site/v2/sports/soccer"
        const val STANDINGS = "/apis/v2/sports/soccer"
        val HOSTS = listOf("site.web.api.espn.com", "site.api.espn.com")
        const val USER_AGENT = "Tv/1.0 (fotboll)"
        val MONTH: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMM")

        val STAT_LABELS = listOf(
            "possessionPct" to "Bollinnehav",
            "totalShots" to "Skott",
            "shotsOnTarget" to "Skott på mål",
            "wonCorners" to "Hörnor",
            "foulsCommitted" to "Regelbrott",
            "offsides" to "Offside",
            "yellowCards" to "Gula kort",
            "redCards" to "Röda kort",
            "saves" to "Räddningar",
        )
    }
}

/** Objekten i en JSON-lista; annat hoppas över. */
private fun objects(array: JSONArray): List<JSONObject> = (0 until array.length()).mapNotNull { array.optJSONObject(it) }

/** Texten under nyckeln, eller null om den saknas, är tom eller JSON-null (Android skriver "null"). */
private fun JSONObject.text(key: String): String? {
    if (!has(key) || isNull(key)) return null
    return optString(key, "").trim().takeIf { it.isNotEmpty() && it != "null" }
}

// --- Visas på: matchen i tablån -------------------------------------------------------

/**
 * Kanalerna som enligt tablån visar matchen: ett program som pågår vid
 * avspark och nämner båda lagen, eller ett av dem och ligan. Bäst först.
 *
 * Kan gå igenom tusentals kanaler, så det mesta görs en gång: lagens namn
 * per match, programmen per kanal och avspark, och programmens text per
 * program (kanaler i flera kvaliteter delar samma tablå).
 */
fun findBroadcasts(matches: List<FootballMatch>, channels: List<LiveChannel>, guide: GuideIndex): Map<String, List<LiveChannel>> {
    if (matches.isEmpty()) return emptyMap()
    val withGuide = channels.filter { guide.hasSchedule(it) }
    // Ett ord som flera lag har i namnet säger inte vilket lag det är: "madrid", "manchester".
    val teams = matches.flatMap { listOf(it.home, it.away) }.distinctBy { it.id }
    val shared = teams
        .flatMap { team -> nameWords(team).map { it to team.id } }
        .distinct()
        .groupingBy { it.first }
        .eachCount()
        .filterValues { it > 1 }
        .keys
    val names = HashMap<String, Pair<List<String>, List<String>>>()
    val loose = HashMap<String, LooseNames>()
    for (match in matches) {
        // Med mellanslag runt om: "inter" ska inte träffa "winterstudion".
        val home = teamKeys(match.home, shared).map { " $it " }
        val away = teamKeys(match.away, shared).map { " $it " }
        if (home.isEmpty() || away.isEmpty()) continue
        names[match.id] = home to away
        loose[match.id] = LooseNames(
            homeSure = home.filter { it.length >= 7 },
            awaySure = away.filter { it.length >= 7 },
            homeWords = looseWords(match.home, shared),
            awayWords = looseWords(match.away, shared),
        )
    }
    val byKickoff = matches.filter { it.id in names }.groupBy { it.kickoff }
    // Ligans namn och ett av lagen räcker. Inte för lagens egna matcher: "Sverige"
    // eller "Malmö FF" i ett program säger inte vilken match det är.
    val leagues = League.entries.associateWith { if (it.isTeam) null else " " + normalizeName(it.title) + " " }
    val texts = IdentityHashMap<Programme, String>()
    val found = HashMap<String, MutableList<Pair<Int, LiveChannel>>>()
    // Streamingtjänsterna (Disney+, Prime Video, TV4 Play, Viaplay) ligger ofta
    // som evenemangskanaler med matchen i namnet, och sällan med tablå.
    findEventChannels(matches, channels, names, loose, found)
    for (channel in withGuide) {
        val schedule = guide.schedule(channel)
        for ((kickoff, group) in byKickoff) {
            val around = programmesAround(schedule, kickoff)
            if (around.isEmpty()) continue
            val programmeTexts = around.map { p ->
                texts.getOrPut(p) {
                    " " + normalizeName(p.title + " " + (p.subtitle ?: "") + " " + (p.description ?: "").take(400)) + " "
                }
            }
            for (match in group) {
                val (home, away) = names[match.id] ?: continue
                val league = leagues[match.league]
                var best = 0
                for (text in programmeTexts) {
                    val h = home.any { it in text }
                    val a = away.any { it in text }
                    val score = when {
                        h && a -> 3
                        (h || a) && league != null && league in text -> 2
                        else -> 0
                    }
                    if (score > best) best = score
                }
                if (best >= 2) found.getOrPut(match.id) { ArrayList() }.add(best to channel)
            }
        }
    }
    return found.mapValues { (_, list) -> rankBroadcasts(list) }
}

/**
 * Evenemangskanaler: "SE: Disney+ 03 | Malmö FF vs Lyon 18:45". Båda lagen
 * ska stå i kanalens namn, och står ett klockslag där ska det stämma med
 * avsparken. Säkrare än tablån, så de går före den.
 *
 * Leverantören skriver ofta motståndaren på sitt eget språk: "Mjällby - Rapid
 * Wien" när ESPN skriver "Rapid Vienna", "AEK Larnaka" för "AEK Larnaca". Står
 * det ena laget tydligt i namnet räcker det därför att det andra nästan gör
 * det, när namnet ser ut som en match.
 */
private fun findEventChannels(
    matches: List<FootballMatch>,
    channels: List<LiveChannel>,
    names: Map<String, Pair<List<String>, List<String>>>,
    loose: Map<String, LooseNames>,
    found: HashMap<String, MutableList<Pair<Int, LiveChannel>>>,
) {
    if (names.isEmpty()) return
    // Orden i lagens namn. En kanal med färre än två av dem kan inte nämna en match,
    // så de allra flesta kanaler släpps efter en snabb koll. Ett eget, långt ord
    // ("mjallby", "hammarby") räcker för att titta närmare på en kanal som ser ut som en match.
    val anchors = HashSet<String>()
    val strong = HashSet<String>()
    for ((home, away) in names.values) {
        for (key in home + away) {
            for (word in key.trim().split(' ')) {
                if (word.length >= 3) anchors += word
                if (word.length >= 5 && word !in COMMON_WORDS) strong += word
            }
        }
    }
    val byId = matches.associateBy { it.id }
    for (channel in channels) {
        val words = normalizeName(channel.name)
        if (words.length < 8) continue
        val list = words.split(' ')
        var hits = 0
        var strongHits = 0
        for (word in list) {
            if (word in anchors) hits++
            if (word in strong) strongHits++
        }
        if (hits < 2 && strongHits == 0) continue
        val lookClose = strongHits > 0 && LOOSE_EVENT.containsMatchIn(channel.name)
        if (hits < 2 && !lookClose) continue
        // Damlag, ungdomslag och andra sporter heter ofta som fotbollslagen: "Malmö Redhawks", "Hammarby (dam)".
        if (NOT_OURS.containsMatchIn(channel.name)) continue
        val name = " $words "
        for ((id, sides) in names) {
            val (home, away) = sides
            val h = home.any { it in name }
            val a = away.any { it in name }
            val score = when {
                h && a -> EVENT_SCORE
                lookClose && (h || a) -> {
                    val other = loose[id] ?: continue
                    val sure = if (h) other.homeSure.any { it in name } else other.awaySure.any { it in name }
                    if (!sure || !nearlyNamed(if (h) other.awayWords else other.homeWords, list)) continue
                    EVENT_SCORE - 1
                }
                else -> continue
            }
            val match = byId[id] ?: continue
            if (!clockFits(channel.name, match.kickoff)) continue
            found.getOrPut(id) { ArrayList() }.add(score to channel)
        }
    }
}

/** Lagens namn för de lösare träffarna: långa namn som säkert är laget, och orden att jämföra nästan-lika. */
private class LooseNames(
    val homeSure: List<String>,
    val awaySure: List<String>,
    val homeWords: List<String>,
    val awayWords: List<String>,
)

/** Orden i lagets namn som går att känna igen också stavade på ett annat språk: "larnaca", "noah", "warsaw". */
private fun looseWords(team: FootballTeam, shared: Set<String>): List<String> =
    listOf(team.name, team.short)
        .flatMap { normalizeName(it).split(' ') }
        .filter { it.length >= 4 && it !in COMMON_WORDS && it !in shared && it.any { c -> c in 'a'..'z' } }
        .distinct()

/** Något av lagets ord står nästan likadant bland kanalnamnets ord. */
private fun nearlyNamed(teamWords: List<String>, channelWords: List<String>): Boolean =
    teamWords.any { word -> channelWords.any { nearlySame(word, it) } }

/**
 * Samma ord, eller nästan: "larnaca"/"larnaka", "warsaw"/"warszawa",
 * "olympiacos"/"olympiakos". Korta ord ska vara exakt lika, och första
 * bokstaven ska stämma.
 */
private fun nearlySame(a: String, b: String): Boolean {
    if (a == b) return true
    if (a.length < 5 || b.length < 5 || a[0] != b[0]) return false
    val limit = if (maxOf(a.length, b.length) >= 8) 2 else 1
    if (abs(a.length - b.length) > limit) return false
    // Levenshtein med två rader.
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
        if (best > limit) return false
        val swap = previous
        previous = current
        current = swap
    }
    return previous[b.length] <= limit
}

/** Ett kanalnamn som ser ut som en match: "A - B", "A vs B", "A x B", ett klockslag. */
private val LOOSE_EVENT = Regex("""(?i)(\s(vs\.?|v|x|[-–])\s|(?<!\d)\d{1,2}:\d{2}(?!\d)|@)""")

/**
 * Damlag, ungdomslag och andra sporter, där lagen ofta heter som
 * fotbollslagen. Fotbollsfliken visar bara herrlagen.
 */
private val NOT_OURS = Regex(
    """(?i)(\bwom[ae]n'?s?\b|\(w\)|\bdam(er|lag)?\b|\bdamallsvenskan\b|\bdff\b|\bwfc\b|\bfrauen\b|\bfemenin[oa]\b|""" +
        """\bf[eé]minine\b|\bladies\b|\bwsl\b|\bu-?(1[5-9]|2[0-3])\b|\byouth\b|\bjuniors?\b|\bprimavera\b|""" +
        """\b(is)?hockey\b|\bshl\b|\bnhl\b|\bkhl\b|\bhandboll\b|\bhandball\b|\bbasket(ball)?\b|\bnba\b|""" +
        """\b(inne)?bandy\b|\bfloorball\b|\bfutsal\b)""",
)

/**
 * Klockslag i kanalnamnet: "18:45", "12:30:00", "3:00 PM", "20:00 CET",
 * "7:45pm ET". Bara med kolon, så att datum som "07.11" inte tas för tider.
 * Grupp 3: am/pm. Grupp 4: tidszonen, om den står.
 */
private val CLOCK = Regex(
    """(?i)(?<!\d)([01]?\d|2[0-3]):([0-5]\d)(?!\d)(?::[0-5]\d)?\s*(am|pm|a\.m\.|p\.m\.)?\s*\(?(et|est|edt|ct|cst|cdt|mt|mst|mdt|pt|pst|pdt|uk|gmt|bst|cet|cest|utc)?(?![a-z])""",
)
private val LONDON: ZoneId = ZoneId.of("Europe/London")
private val NEW_YORK: ZoneId = ZoneId.of("America/New_York")

/** Tidszonerna kanalnamnen skriver ut. */
private val CLOCK_ZONES: Map<String, ZoneId> = buildMap {
    listOf("et", "est", "edt").forEach { put(it, NEW_YORK) }
    listOf("ct", "cst", "cdt").forEach { put(it, ZoneId.of("America/Chicago")) }
    listOf("mt", "mst", "mdt").forEach { put(it, ZoneId.of("America/Denver")) }
    listOf("pt", "pst", "pdt").forEach { put(it, ZoneId.of("America/Los_Angeles")) }
    listOf("uk", "gmt", "bst").forEach { put(it, LONDON) }
    listOf("cet", "cest").forEach { put(it, ZoneId.of("Europe/Paris")) }
    put("utc", ZoneOffset.UTC)
}
private const val EVENT_SCORE = 4
private const val CLOCK_SLACK_MIN = 100

/**
 * Står ett klockslag i namnet ska det ligga nära avsparken: i tidszonen som
 * står efter det, annars i svensk, brittisk eller UTC-tid — och med am/pm
 * även i New York-tid, som amerikanska kanalnamn brukar använda.
 */
private fun clockFits(name: String, kickoff: Long): Boolean {
    val instant = Instant.ofEpochMilli(kickoff)
    var anyTime = false
    for (found in CLOCK.findAll(name)) {
        var hour = found.groupValues[1].toInt()
        val minute = found.groupValues[2].toInt()
        val half = found.groupValues[3].lowercase()
        if (half.isNotEmpty()) {
            // "15:00 pm" är inget klockslag att lita på.
            if (hour !in 1..12) continue
            hour = hour % 12 + if (half.startsWith("p")) 12 else 0
        }
        anyTime = true
        val zones = CLOCK_ZONES[found.groupValues[4].lowercase()]?.let { listOf(it) }
            ?: if (half.isNotEmpty()) listOf(ZoneId.systemDefault(), LONDON, ZoneOffset.UTC, NEW_YORK)
            else listOf(ZoneId.systemDefault(), LONDON, ZoneOffset.UTC)
        val time = hour * 60 + minute
        val fits = zones.any { zone ->
            val local = instant.atZone(zone)
            val difference = abs(time - (local.hour * 60 + local.minute))
            minOf(difference, 1440 - difference) <= CLOCK_SLACK_MIN
        }
        if (fits) return true
    }
    return !anyTime
}

/** Kategorier med evenemangskanaler: "SE | PPV", "Live Events", "DAZN PPV". */
private val EVENT_GROUP = Regex("""(?i)(\bppv\b|\bevents?\b|evenemang|\blive\s*sports?\b|\bmatch\s*(day|center|centre)\b)""")

/** Kanaler med en match i namnet: "Arsenal vs Chelsea", "Benfica x Porto", "Malmö FF - AIK 19:00". */
private val EVENT_NAME = Regex("""(?i)(\s(vs\.?|v|x)\s|\s[-–]\s.*\d{1,2}:\d{2}|@\s*\d{1,2}:\d{2})""")

/** Fotboll i kategorins namn, eller tjänster som visar mycket fotboll. */
private val FOOTBALL_GROUP = Regex(
    """(?i)(fotboll|football|soccer|\bepl\b|premier|la\s?liga|serie\s?a|bundesliga|ligue\s?1|champions|uefa|europa|allsvensk|""" +
        """superettan|fa\s?cup|\befl\b|viaplay|v\s?sport|\btv4\b|dazn|sky\s?sports?|tnt\s?sports?|canal|bein|eleven|disney|prime|\bmax\b)""",
)

/**
 * Streamingtjänsterna: där lägger leverantörerna evenemangskanalerna för
 * matcherna tjänsterna sänder ("SE| Disney+", "SE| Prime Video", "Viaplay",
 * "TV4 Play"), ofta utan PPV eller Event i kategorins namn.
 */
private val STREAMING_GROUP = Regex(
    """(?i)(disney|prime\s*video|amazon|viaplay|tv4\s*play|\bmax\b|hbo|dazn|apple\s*tv|paramount|discovery\s*(\+|plus)|peacock|espn\s*(\+|plus))""",
)

/** Sport i kategorins namn: "SE| SPORT", "NORDIC SPORTS". */
private val SPORT_GROUP = Regex("""(?i)\bsports?\b""")

/**
 * Fotboll: kategorierna med evenemangskanaler, som får dagens matcher i
 * namnet under dagen och därför hämtas om oftare än resten. Först de där en
 * kanal nu visar en match ([showing]), sedan de som heter något med PPV,
 * Event eller en streamingtjänst, och kategorier där flera kanaler bär en
 * match i namnet. Sist svenska och nordiska sportkategorier, om det finns
 * plats. Svenska och nordiska före andra, fotboll före annan sport. Högst [limit].
 *
 * [categories] är leverantörens kategorier som de ser ut nu: också nya, och
 * de som var tomma vid förra hämtningen (evenemangen läggs ofta in under dagen).
 */
internal fun footballEventGroups(
    channels: List<LiveChannel>,
    categories: List<String>,
    showing: Collection<LiveChannel>,
    limit: Int,
): List<String> {
    val showingGroups = showing.mapTo(HashSet()) { it.group }
    // Kategorins namn räknas en gång: -1 när namnet inte säger något.
    val byName = HashMap<String, Int>()
    fun nameRank(group: String): Int? = byName.getOrPut(group) {
        val region = VersionTags.regionRank(group)
        when {
            EVENT_GROUP.containsMatchIn(group) || STREAMING_GROUP.containsMatchIn(group) -> 1
            region != null && region <= 1 && (FOOTBALL_GROUP.containsMatchIn(group) || SPORT_GROUP.containsMatchIn(group)) -> 3
            else -> -1
        }
    }.takeIf { it >= 0 }
    val priority = LinkedHashMap<String, Int>()
    val named = HashMap<String, Int>()
    for (channel in channels) {
        val group = channel.group
        val now = priority[group]
        if (now == 0) continue
        val eventName = EVENT_NAME.containsMatchIn(channel.name)
        val rank = nameRank(group)
        if (group in showingGroups && (eventName || rank == 1)) {
            priority[group] = 0
            continue
        }
        if (rank == 1) {
            priority[group] = 1
            continue
        }
        if (eventName && (now == null || now > 2)) {
            val count = (named[group] ?: 0) + 1
            named[group] = count
            if (count >= 3) {
                priority[group] = 2
                continue
            }
        }
        if (now == null && rank != null) priority[group] = rank
    }
    for (group in categories) {
        if (group in priority) continue
        nameRank(group)?.let { priority[group] = it }
    }
    val exists = if (categories.isEmpty()) null else categories.toHashSet()
    return priority.entries
        .filter { exists == null || it.key in exists }
        .sortedWith(
            compareBy<Map.Entry<String, Int>>(
                { it.value },
                { if ((VersionTags.regionRank(it.key) ?: 4) <= 1) 0 else 1 },
                { if (FOOTBALL_GROUP.containsMatchIn(it.key)) 0 else 1 },
                { VersionTags.regionRank(it.key) ?: 4 },
            ),
        )
        .take(limit)
        .map { it.key }
}

/**
 * Kanalerna som visar en match, bäst först: svenska först (V Sport, Viaplay,
 * TV4 och de andra svenska), sedan norska och danska, finska, engelska, de
 * som inte säger något och sist andra språk. Inom samma land går säkrare
 * träffar i tablån före, och reservkanaler ("[B]", "Backup"), tidsförskjutna
 * ("+1", "-2H") och låg kvalitet hamnar sist. Samma kanal i flera versioner
 * (HD, FHD, 4K, reserv, andra länder) visas en gång: den bästa.
 */
internal fun rankBroadcasts(found: List<Pair<Int, LiveChannel>>): List<LiveChannel> =
    found
        .sortedWith(
            compareBy<Pair<Int, LiveChannel>>(
                { broadcastRegion(it.second) },
                { -it.first },
                { broadcastPenalty(it.second.name) },
                { qualityRank(it.second.name) },
                { it.second.name.length },
            ),
        )
        .map { it.second }
        .distinctBy { channelBase(it.name) }
        .take(4)

/** 0 svensk, 1 trolig svensk (V Sport, Viaplay utan landskod), 2 norsk/dansk, 3 finsk, 4 engelsk, 5 okänd, 6 annat språk. */
private fun broadcastRegion(channel: LiveChannel): Int {
    // Namnets landskod går före kategorins: "NORDIC" kan rymma både SE och NO.
    val byName = VersionTags.regionRank(channel.name)
    val rank = byName ?: VersionTags.regionRank(channel.group)
    if (rank != null) {
        return when (rank) {
            0 -> 0
            1 -> 2
            2 -> 3
            3 -> 4
            else -> 6
        }
    }
    val name = " " + normalizeName(channel.name) + " "
    return when {
        SWEDISH_BRANDS.any { it in name } -> 0
        NORDIC_BRANDS.any { it in name } -> 1
        else -> 5
    }
}

/**
 * Kanaler som bara finns i Sverige. Med mellanslag runt, mot normaliserade namn.
 * TV4 (Allsvenskan, LaLiga, Serie A) och Telia (Allsvenskan).
 */
private val SWEDISH_BRANDS = listOf(
    " tv4 ", " tv4 sport", " tv4 fotboll", " tv4 play", " c more", " cmore", " svt", " sportkanalen", " kanal 5", " kanal5",
    " tv12 ", " telia",
)

/**
 * Tjänster i hela Norden, oftast den svenska när inget land står: Viaplay och
 * V Sport (Premier League, Champions League, Bundesliga), Disney+ (Europa- och
 * Conference League) och Prime Video (utvalda Premier League-matcher).
 */
private val NORDIC_BRANDS = listOf(
    " v sport", " vsport", " viaplay", " disney", " prime video", " amazon prime", " eurosport", " max sport", " discovery",
)

/** Reservkanaler och tidsförskjutna kanaler sist. */
private fun broadcastPenalty(name: String): Int {
    var penalty = 0
    if (BACKUP.containsMatchIn(name)) penalty += 2
    if (TIMESHIFT.containsMatchIn(name)) penalty += 3
    return penalty
}

private val BACKUP = Regex("""(?i)(\[\s*b\s*\]|\(\s*b\s*\)|\bbackup\d*\b|\bbkp\b|\bbak\b|\balt\b)""")
private val TIMESHIFT = Regex("""(?i)((^|[\s\[(|])[+-]\s?\d{1,2}\s?(h|hr|hrs|t)?($|[\s\])|])|\btimeshift\b)""")

/** Full HD först, sedan 4K, sedan utan märkning, sist SD och låg kvalitet. */
private fun qualityRank(name: String): Int {
    val upper = name.uppercase()
    return when {
        LOW.containsMatchIn(upper) -> 3
        FULL_HD.containsMatchIn(upper) -> 0
        UHD.containsMatchIn(upper) -> 1
        else -> 2
    }
}

private val FULL_HD = Regex("""(FHD|\bHD\b|1080|ᴴᴰ|ᶠᴴᴰ|HEVC)""")
private val UHD = Regex("""(\b4K\b|UHD|2160|ᵁᴴᴰ)""")
private val LOW = Regex("""(\bSD\b|\bLQ\b|\bLOW\b|480|360)""")

/** Kanalen utan land, kvalitet, reservmärkning och tidsförskjutning: "SE: V Sport Premium FHD [B]" → "v sport premium". */
private fun channelBase(name: String): String {
    var text = name
    text = TIMESHIFT.replace(text, " ")
    text = BACKUP.replace(text, " ")
    val words = normalizeName(text).split(' ').filter { word ->
        word.isNotEmpty() && word !in BASE_NOISE && VersionTags.regionRank(word.uppercase()) == null
    }
    return words.joinToString(" ").ifEmpty { normalizeName(name) }
}

private val BASE_NOISE = setOf(
    "hd", "fhd", "uhd", "4k", "sd", "lq", "hq", "hevc", "h265", "h264", "50fps", "60fps", "raw", "1080", "1080p", "720", "720p",
    "2160", "2160p", "vip", "plus", "tv",
)

/** Programmen som pågår vid avspark: börjar högst två timmar före och slutar en bit in i matchen. */
private fun programmesAround(schedule: List<Programme>, kickoff: Long): List<Programme> {
    // Programmen sorteras efter start: börja två timmar före avspark.
    var low = 0
    var high = schedule.size
    val from = kickoff - 2 * HOUR_MS
    while (low < high) {
        val mid = (low + high) ushr 1
        if (schedule[mid].start < from) low = mid + 1 else high = mid
    }
    if (low >= schedule.size || schedule[low].start > kickoff + 20 * MINUTE_MS) return emptyList()
    val result = ArrayList<Programme>(3)
    var index = low
    while (index < schedule.size) {
        val p = schedule[index]
        if (p.start > kickoff + 20 * MINUTE_MS) break
        if (p.stop > kickoff + 10 * MINUTE_MS) result.add(p)
        index++
    }
    return result
}

/** Orden i lagets namn, så som de står i tablån. */
private fun nameWords(team: FootballTeam): Set<String> =
    listOf(team.name, team.short).flatMap { normalizeName(it).split(' ') }.filter { it.length >= 5 }.toSet()

/**
 * Namnen laget kan stå under i tablån: "manchester united", "man utd",
 * "arsenal". Ett ord som flera av lagen har ([shared]) räknas bara i hela namnet.
 */
private fun teamKeys(team: FootballTeam, shared: Set<String>): List<String> {
    val keys = LinkedHashSet<String>()
    for (name in listOf(team.name, team.short)) {
        val n = normalizeName(name)
        if (n.length >= 3) keys += n
        if ("united" in n) keys += n.replace("united", "utd")
        // Ett eget ord räcker när det säger vem det är: "Liverpool", "Hammarby", "Bayern".
        for (word in n.split(' ')) {
            if (word.length >= 5 && word !in COMMON_WORDS && word !in shared) {
                keys += word
                if (word.length >= 7 && word.endsWith("s")) keys += word.dropLast(1)
            }
        }
        // Namnen svenska tablåer brukar använda: "Athletic Bilbao", "Inter", "Köpenhamn".
        ALIASES[n]?.let { keys += it }
        // Landslagen står på svenska ("Estland"); engelska kanalnamn skriver "Estonia".
        COUNTRY_ALIASES[n]?.let { keys += it }
    }
    val abbreviation = normalizeName(team.abbreviation)
    if (abbreviation.length >= 3 && abbreviation !in COMMON_WORDS && abbreviation !in shared) keys += abbreviation
    return keys.toList()
}

/** ESPN:s namn → andra namn på laget i tablåer. Allt i små bokstäver utan accenter. */
private val ALIASES: Map<String, List<String>> = mapOf(
    "athletic club" to listOf("athletic bilbao", "bilbao"),
    "atletico madrid" to listOf("atletico de madrid", "atletico"),
    "internazionale" to listOf("inter", "inter milan", "inter milano"),
    "fc copenhagen" to listOf("fc kobenhavn", "kopenhamn", "fc kopenhamn"),
    "sporting cp" to listOf("sporting lissabon", "sporting lisbon"),
    "bayern munich" to listOf("bayern munchen", "bayern"),
    "paris saint germain" to listOf("psg", "paris sg", "paris saint germain"),
    "tottenham hotspur" to listOf("tottenham", "spurs"),
    "wolverhampton wanderers" to listOf("wolves", "wolverhampton"),
    "brighton hove albion" to listOf("brighton"),
    "nottingham forest" to listOf("nottingham", "nottm forest"),
    "newcastle united" to listOf("newcastle"),
    "west ham united" to listOf("west ham"),
    "manchester united" to listOf("man united", "man utd", "manchester utd"),
    "manchester city" to listOf("man city"),
    "real betis" to listOf("betis"),
    "real sociedad" to listOf("sociedad"),
    "celta vigo" to listOf("celta"),
    "rayo vallecano" to listOf("rayo"),
    "borussia dortmund" to listOf("dortmund", "bvb"),
    "borussia monchengladbach" to listOf("gladbach", "monchengladbach", "m gladbach"),
    "bayer leverkusen" to listOf("leverkusen"),
    "ajax amsterdam" to listOf("ajax"),
    "afc ajax" to listOf("ajax"),
    "psv eindhoven" to listOf("psv"),
    "olympique marseille" to listOf("marseille"),
    "olympique lyonnais" to listOf("lyon"),
    "as roma" to listOf("roma"),
    "fc barcelona" to listOf("barcelona", "barca"),
    "afc bournemouth" to listOf("bournemouth"),
    "leeds united" to listOf("leeds"),
    "leicester city" to listOf("leicester"),
    "ipswich town" to listOf("ipswich"),
    // Europa- och Conference League: lagen som svenska och engelska kanaler skriver annorlunda.
    "rapid vienna" to listOf("rapid wien"),
    "sparta prague" to listOf("sparta prag", "sparta praha"),
    "slavia prague" to listOf("slavia prag", "slavia praha"),
    "dynamo kyiv" to listOf("dynamo kiev", "dynamo kijev", "dinamo kiev", "dynamo kiew"),
    "red star belgrade" to listOf("crvena zvezda", "roda stjarnan", "red star"),
    "legia warsaw" to listOf("legia warszawa", "legia"),
    "lech poznan" to listOf("lech"),
    "aek athens" to listOf("aek aten", "aek athen"),
    "paok salonika" to listOf("paok"),
    "paok thessaloniki" to listOf("paok"),
    "olympiacos" to listOf("olympiakos"),
    "shakhtar donetsk" to listOf("sjachtar donetsk", "sjachtar", "shakhtar"),
    "fcsb" to listOf("steaua", "steaua bukarest"),
    "club brugge" to listOf("brugge"),
    "sporting braga" to listOf("braga"),
    "bodo glimt" to listOf("glimt"),
    "az alkmaar" to listOf("az"),
    "fc noah" to listOf("noah"),
    "cfr cluj" to listOf("cluj"),
    "hjk helsinki" to listOf("hjk"),
    "fc midtjylland" to listOf("midtjylland", "fc mittjylland"),
    "fc nordsjaelland" to listOf("nordsjaelland", "nordsjalland"),
)

/** Landslagens tävlingar hos ESPN: där är lagen länder. */
private val NATIONAL_COMPETITIONS = setOf("uefa.nations", "uefa.euroq", "fifa.worldq.uefa", "fifa.friendly", "uefa.euro", "fifa.world")

/** Länderna på svenska, som tablåerna skriver dem. ESPN skriver på engelska. */
private val COUNTRY_SV: Map<String, String> = mapOf(
    "Sweden" to "Sverige",
    "Denmark" to "Danmark",
    "Norway" to "Norge",
    "Finland" to "Finland",
    "Iceland" to "Island",
    "Faroe Islands" to "Färöarna",
    "Estonia" to "Estland",
    "Latvia" to "Lettland",
    "Lithuania" to "Litauen",
    "Germany" to "Tyskland",
    "France" to "Frankrike",
    "Spain" to "Spanien",
    "Italy" to "Italien",
    "Portugal" to "Portugal",
    "England" to "England",
    "Scotland" to "Skottland",
    "Wales" to "Wales",
    "Northern Ireland" to "Nordirland",
    "Republic of Ireland" to "Irland",
    "Ireland" to "Irland",
    "Switzerland" to "Schweiz",
    "Austria" to "Österrike",
    "Netherlands" to "Nederländerna",
    "Belgium" to "Belgien",
    "Luxembourg" to "Luxemburg",
    "Poland" to "Polen",
    "Czechia" to "Tjeckien",
    "Czech Republic" to "Tjeckien",
    "Slovakia" to "Slovakien",
    "Slovenia" to "Slovenien",
    "Hungary" to "Ungern",
    "Croatia" to "Kroatien",
    "Serbia" to "Serbien",
    "Bosnia-Herzegovina" to "Bosnien-Hercegovina",
    "Bosnia and Herzegovina" to "Bosnien-Hercegovina",
    "Montenegro" to "Montenegro",
    "Kosovo" to "Kosovo",
    "Albania" to "Albanien",
    "North Macedonia" to "Nordmakedonien",
    "Greece" to "Grekland",
    "Bulgaria" to "Bulgarien",
    "Romania" to "Rumänien",
    "Moldova" to "Moldavien",
    "Ukraine" to "Ukraina",
    "Belarus" to "Belarus",
    "Turkey" to "Turkiet",
    "Türkiye" to "Turkiet",
    "Cyprus" to "Cypern",
    "Malta" to "Malta",
    "Georgia" to "Georgien",
    "Armenia" to "Armenien",
    "Azerbaijan" to "Azerbajdzjan",
    "Kazakhstan" to "Kazakstan",
    "Israel" to "Israel",
    "Andorra" to "Andorra",
    "San Marino" to "San Marino",
    "Liechtenstein" to "Liechtenstein",
    "Gibraltar" to "Gibraltar",
    "United States" to "USA",
    "USA" to "USA",
    "Canada" to "Kanada",
    "Mexico" to "Mexiko",
    "Brazil" to "Brasilien",
    "Argentina" to "Argentina",
    "Uruguay" to "Uruguay",
    "Colombia" to "Colombia",
    "Chile" to "Chile",
    "Japan" to "Japan",
    "South Korea" to "Sydkorea",
    "Australia" to "Australien",
    "Morocco" to "Marocko",
    "Egypt" to "Egypten",
    "Algeria" to "Algeriet",
    "Tunisia" to "Tunisien",
    "Saudi Arabia" to "Saudiarabien",
    "Ivory Coast" to "Elfenbenskusten",
    "Cameroon" to "Kamerun",
    "South Africa" to "Sydafrika",
)

/** Svenska landsnamn → de engelska, för kanaler som skriver på engelska. */
private val COUNTRY_ALIASES: Map<String, List<String>> by lazy {
    COUNTRY_SV.entries.filter { (english, swedish) -> english != swedish }
        .associate { (english, swedish) -> normalizeName(swedish) to listOf(normalizeName(english)) }
}

/**
 * Gemener utan accenter, bara bokstäver och siffror med ett mellanslag
 * emellan: "Atlético Madrid" → "atletico madrid", "Malmö FF" → "malmo ff".
 * Går igenom långa programtexter, så tecknen viks ett och ett i stället
 * för med Normalizer och reguljära uttryck på hela texten.
 */
private fun normalizeName(value: String): String {
    val out = StringBuilder(value.length)
    var gap = false
    for (raw in value) {
        val c = raw.lowercaseChar()
        val piece = when {
            c in 'a'..'z' || c in '0'..'9' -> null
            c.code < 128 -> ""
            // Ett fristående accenttecken hör till bokstaven före.
            c.category == CharCategory.NON_SPACING_MARK -> continue
            else -> folded(c)
        }
        if (piece != null && piece.isEmpty()) {
            gap = true
            continue
        }
        if (gap && out.isNotEmpty()) out.append(' ')
        gap = false
        if (piece == null) out.append(c) else out.append(piece)
    }
    return out.toString()
}

private val foldedChars = ConcurrentHashMap<Char, String>()

/** Ett tecken utanför a–z: "é" → "e", "ø" → "o", "ß" → "ss". Annat blir mellanrum (""). */
private fun folded(c: Char): String = foldedChars.getOrPut(c) {
    SPECIAL_LETTERS[c] ?: Normalizer.normalize(c.toString(), Normalizer.Form.NFD).filter { it in 'a'..'z' || it in '0'..'9' }
}

private val SPECIAL_LETTERS = mapOf(
    'ø' to "o", 'æ' to "ae", 'œ' to "oe", 'ß' to "ss", 'ł' to "l", 'đ' to "d", 'ð' to "d", 'þ' to "th", 'ı' to "i",
)

private val COMMON_WORDS = setOf(
    "united", "city", "town", "real", "club", "sporting", "athletic", "olympique", "borussia",
    "rovers", "wanderers", "albion", "county", "saint", "football", "calcio", "inter", "internacional",
    "deportivo", "union", "dynamo", "racing", "hotspur", "national", "fotboll", "fotbollsforening",
    "sport", "sports", "dinamo", "lokomotiv",
)

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
