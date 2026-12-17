package se.norrsken.tv.desktop.preview

import se.norrsken.tv.desktop.data.FootballMatch
import se.norrsken.tv.desktop.data.FootballTeam
import se.norrsken.tv.desktop.data.GuideIndex
import se.norrsken.tv.desktop.data.League
import se.norrsken.tv.desktop.data.LiveChannel
import se.norrsken.tv.desktop.data.MatchState
import se.norrsken.tv.desktop.data.Programme
import se.norrsken.tv.desktop.data.findBroadcasts
import se.norrsken.tv.desktop.data.footballEventGroups
import java.io.File
import java.time.LocalDate
import java.time.ZoneId

/**
 * Kontroll av "Visas på" i fotbollen: påhittade matcher och kanaler genom
 * samma kod som i appen, med svaret i kanalkoll.txt bredvid bilderna.
 * Kanalnamnen är skrivna som leverantörerna skriver dem.
 */
internal fun writeChannelCheck(out: File) {
    val zone = ZoneId.of("Europe/Stockholm")
    val kickoff = LocalDate.now(zone).atTime(21, 0).atZone(zone).toInstant().toEpochMilli()
    fun team(id: String, name: String, short: String, abbreviation: String) = FootballTeam(id, name, short, abbreviation, null, null)
    fun match(id: String, home: FootballTeam, away: FootballTeam, time: Long = kickoff) = FootballMatch(
        id = id,
        league = League.CONFERENCE_LEAGUE,
        kickoff = time,
        state = MatchState.UPCOMING,
        status = "",
        home = home,
        away = away,
        homeScore = null,
        awayScore = null,
        venue = null,
        goals = emptyList(),
    )
    val matches = listOf(
        match("m1", team("1", "Mjällby AIF", "Mjällby", "MJA"), team("2", "AEK Larnaca", "AEK Larnaca", "AEK")),
        match("m2", team("3", "Rapid Vienna", "Rapid Vienna", "RAP"), team("4", "BK Häcken", "Häcken", "HAC")),
        match("m3", team("5", "Malmö FF", "Malmö FF", "MFF"), team("6", "Rosenborg", "Rosenborg", "ROS"), kickoff - 2 * 3_600_000L),
        match("m4", team("7", "FC Noah", "FC Noah", "NOA"), team("8", "Shamrock Rovers", "Shamrock Rovers", "SHA")),
    )
    var next = 0
    fun channel(name: String, group: String) = LiveChannel("k${next++}", "s", name, group, null, null, null, null, next)
    val channels = listOf(
        channel("AR| beIN SPORTS 3 HD", "AR| BEIN SPORTS"),
        channel("SE| DISNEY+ 05 | Mjällby AIF - Larnaka 21:00", "SE| DISNEY+"),
        channel("SE| DISNEY+ 06 | SK Rapid Wien vs BK Häcken 21:00", "SE| DISNEY+"),
        channel("SE| DISNEY+ 07 | Noah - Shamrock Rovers 21:00", "SE| DISNEY+"),
        channel("SE| DISNEY+ 08 | Mjällby AIF - Larnaca 18:00", "SE| DISNEY+"),
        channel("SE| TV4 PLAY 03 | Malmö - Rögle 19:00", "SE| TV4 PLAY"),
        channel("SE| TV4 PLAY 04 | Mjällby AIF (dam) - Larnaca 21:00", "SE| TV4 PLAY"),
        channel("SE| C MORE HOCKEY 2 | Malmö Redhawks - Rosenborg 19:00", "SE| C MORE"),
        channel("SE| V SPORT FOOTBALL HD", "SE| SPORT"),
    )
    val bein = channels[0]
    val guide = GuideIndex(
        mapOf(
            bein.key to listOf(
                Programme(kickoff - 15 * 60_000L, kickoff + 2 * 3_600_000L, "UEFA Conference League: Mjällby AIF - AEK Larnaca", null, null, null),
            ),
        ),
    )
    val found = findBroadcasts(matches, channels, guide)
    val expected = mapOf(
        "m1" to listOf("SE| DISNEY+ 05 | Mjällby AIF - Larnaka 21:00", "AR| beIN SPORTS 3 HD"),
        "m2" to listOf("SE| DISNEY+ 06 | SK Rapid Wien vs BK Häcken 21:00"),
        "m3" to emptyList(),
        "m4" to listOf("SE| DISNEY+ 07 | Noah - Shamrock Rovers 21:00"),
    )
    val report = StringBuilder()
    var failures = 0
    for (match in matches) {
        val got = found[match.id].orEmpty().map { it.name }
        val want = expected[match.id].orEmpty()
        if (got != want) failures++
        report.append(if (got == want) "OK   " else "FEL  ")
            .append(match.home.name).append(" – ").append(match.away.name).append(": ").append(got)
        if (got != want) report.append("   väntat: ").append(want)
        report.append('\n')
    }
    // Kategorierna som hämtas om medan Fotboll visas: också nya och tomma.
    val categories = listOf(
        "AR| BEIN SPORTS", "SE| DISNEY+", "SE| TV4 PLAY", "SE| C MORE", "SE| SPORT", "SE| DISNEY+ EVENTS",
        "US| PEACOCK", "UK| EPL PPV", "DE| SPORT",
    )
    val groups = footballEventGroups(channels, categories, found.values.flatten(), 14)
    val wantGroups = listOf("SE| DISNEY+", "SE| TV4 PLAY", "SE| DISNEY+ EVENTS", "UK| EPL PPV", "US| PEACOCK", "SE| SPORT")
    if (groups != wantGroups) failures++
    report.append(if (groups == wantGroups) "OK   " else "FEL  ").append("Kategorier: ").append(groups)
    if (groups != wantGroups) report.append("   väntat: ").append(wantGroups)
    report.append('\n')
    report.append(if (failures == 0) "Alla rätt\n" else "$failures fel\n")
    File(out, "kanalkoll.txt").writeText(report.toString())
    print("Kanalkoll:\n$report")
}
