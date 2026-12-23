package se.norrsken.tv.desktop.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import se.norrsken.tv.desktop.AutoRefresh
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.Image
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import se.norrsken.tv.data.playlist.ImportState
import androidx.compose.ui.graphics.Color
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.data.LibraryFilter
import se.norrsken.tv.desktop.data.AppDirs
import se.norrsken.tv.desktop.data.FireFilm
import se.norrsken.tv.desktop.data.FireSettings
import se.norrsken.tv.desktop.data.SecretBox
import se.norrsken.tv.desktop.data.Source
import se.norrsken.tv.desktop.data.SourceType
import se.norrsken.tv.desktop.player.VlcRuntime
import se.norrsken.tv.desktop.player.YuvRenderer
import se.norrsken.tv.desktop.player.languageName
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val syncFormat: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM 'kl.' HH:mm", Locale.forLanguageTag("sv-SE")).withZone(ZoneId.systemDefault())

/**
 * Inställningarnas delar. Till vänster en kort lista, till höger den del man
 * står på: på tv:n räcker några tryck upp och ner för att hitta rätt, i
 * stället för en enda lång sida att bläddra igenom.
 */
private enum class SettingsPage(val title: String, val hint: String, val icon: ImageVector) {
    SOURCES("Källor", "Spellistor och hämtning", Glyphs.Live),
    LOOK("Utseende", "Meny, tema och bakgrund", Glyphs.Spark),
    FIRE("Brasa och vila", "Brasan och skärmsläckaren", Glyphs.Flame),
    LIBRARY("Bibliotek", "Språk, kategorier och filminfo", Glyphs.Stack),
    PICTURE("Bild och ljud", "Bildkvalitet, språk och undertexter", Glyphs.Subtitles),
    GUIDE("Tablå", "Hämtning av tablån", Glyphs.Guide),
    FOOTBALL("Fotboll", "Fotbollssidan", Glyphs.Football),
    ABOUT("Om appen", "Version och uppspelning", Glyphs.Info),
}

/** Delen som visades senast: står kvar när man kommer tillbaka till Inställningar. */
private var lastSettingsPage = SettingsPage.SOURCES

/** Tv: markeringen på väg från en del till listan, och om listan har markeringen. */
private class SettingsFocus {
    var leaving = false
    var inList = false
}

@Composable
fun SettingsScreen(state: AppState) {
    val palette = LocalPalette.current
    // Kategorierna väljs på en egen sida: listorna är långa. Den står i AppState,
    // så att Tillbaka på tv:n stänger den; lämnar man Inställningar stängs den.
    DisposableEffect(Unit) {
        onDispose { state.managingCategories = null }
    }
    var page by remember { mutableStateOf(if (state.sources.isEmpty()) SettingsPage.SOURCES else lastSettingsPage) }
    val rowFocus = remember { SettingsPage.entries.associateWith { FocusRequester() } }
    val focus = remember { SettingsFocus() }
    val focusManager = LocalFocusManager.current
    fun show(target: SettingsPage) {
        page = target
        lastSettingsPage = target
    }
    // Tv: tillbaka från kategorisidan hamnar markeringen på knappen som öppnade den.
    var lastManaged by remember { mutableStateOf<Char?>(null) }
    val managedFocus = remember { FocusRequester() }
    fun manage(kind: Char?) {
        if (kind != null) lastManaged = kind
        state.managingCategories = kind
    }
    state.managingCategories?.let { kind ->
        CategoryManager(state, kind, onKind = { manage(it) }, onClose = { manage(null) })
        return
    }
    if (tvLayout) {
        LaunchedEffect(Unit) {
            repeat(2) { withFrameNanos { } }
            // Menyn stängdes med Tillbaka: markeringen stannar där.
            if (TvNav.drawer == TvDrawer.MENU) return@LaunchedEffect
            if (lastManaged != null && page == SettingsPage.LIBRARY) {
                runCatching { managedFocus.requestFocus() }
            } else {
                runCatching { rowFocus.getValue(page).requestFocus() }
            }
        }
    }
    fun managedButton(kind: Char): Modifier =
        if (kind == (lastManaged ?: LibraryFilter.LIVE)) Modifier.focusRequester(managedFocus) else Modifier
    // Tv: tappas markeringen hamnar den på delens rad i listan.
    TvFocusFallback { runCatching { rowFocus.getValue(page).requestFocus() }.isSuccess }

    Row(Modifier.fillMaxSize()) {
        // Listan med delarna.
        Column(
            Modifier
                .width(if (tvLayout) 340.dp else 280.dp)
                .fillMaxHeight()
                .onFocusChanged { focus.inList = it.hasFocus }
                // Rullar om den inte får plats (telefonen); annars som förut.
                .verticalScroll(rememberScrollState())
                .padding(start = if (tvLayout) 30.dp else 20.dp, end = 12.dp, top = 28.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(syraCase("Inställningar"), style = MaterialTheme.typography.displaySmall, modifier = Modifier.padding(start = 12.dp, bottom = 14.dp))
            SettingsPage.entries.forEach { entry ->
                SettingsPageRow(
                    page = entry,
                    selected = entry == page,
                    modifier = Modifier
                        .focusRequester(rowFocus.getValue(entry))
                        // Tv: upp och ner stannar i listan.
                        .tvEdges(blockUp = entry == SettingsPage.entries.first(), blockDown = entry == SettingsPage.entries.last())
                        .onFocusChanged {
                            // Tv: delen följer markeringen, utom när den är på väg tillbaka från en del.
                            if (it.isFocused && !focus.leaving && tvLayout) show(entry)
                        },
                    onClick = {
                        show(entry)
                        // Tv: OK går in i delen.
                        if (tvLayout) focusManager.moveFocus(FocusDirection.Right)
                    },
                )
            }
        }
        // Delen man står på.
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .onKeyEvent { event ->
                    // Tv: pil vänster längst ut i delen går tillbaka till delens rad i listan,
                    // inte till den rad som råkar stå bredvid.
                    if (!tvLayout || event.type != KeyEventType.KeyDown || event.key != Key.DirectionLeft) return@onKeyEvent false
                    focus.leaving = true
                    val moved = focusManager.moveFocus(FocusDirection.Left)
                    focus.leaving = false
                    if (moved && focus.inList) runCatching { rowFocus.getValue(page).requestFocus() }
                    moved
                },
        ) {
            val scroll = remember(page) { ScrollState(0) }
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(start = 18.dp, end = 36.dp, top = 30.dp, bottom = 40.dp),
            ) {
                Column(Modifier.widthIn(max = 820.dp), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                    Text(
                        syraCase(page.title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = if (palette.syra) SYRA_TEXT else palette.textPrimary,
                    )
                    when (page) {
                        SettingsPage.SOURCES -> SourcesPage(state)
                        SettingsPage.LOOK -> LookPage(state)
                        SettingsPage.FIRE -> FirePage(state)
                        SettingsPage.LIBRARY -> LibraryPage(state, onManage = { manage(it) }, managedButton = { managedButton(it) })
                        SettingsPage.PICTURE -> PicturePage(state)
                        SettingsPage.GUIDE -> GuidePage(state)
                        SettingsPage.FOOTBALL -> Section("Fotbollssidan") { FootballSettingsCard(state) }
                        SettingsPage.ABOUT -> AboutPage(state)
                    }
                }
            }
            Scrollbar(scroll, modifier = Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(end = 6.dp))
        }
    }
}

/** En del i listan: symbol, namn och vad den innehåller. Den valda delen har en markering i kanten. */
@Composable
private fun SettingsPageRow(page: SettingsPage, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val accent = if (palette.syra) SYRA_LIME else palette.focus
    Pressable(onClick = onClick, modifier = modifier.fillMaxWidth(), selected = selected, shape = RoundedCornerShape(14.dp)) { active ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = if (tvLayout) 11.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .width(4.dp)
                    .height(30.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (selected) accent else Color.Transparent),
            )
            Spacer(Modifier.width(12.dp))
            Icon(
                page.icon,
                contentDescription = null,
                tint = if (selected || active) accent else palette.textTertiary,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    if (palette.syra) page.title.uppercase() else page.title,
                    style = if (palette.syra) {
                        MaterialTheme.typography.titleMedium.copy(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    } else {
                        MaterialTheme.typography.titleMedium
                    },
                    color = if (selected || active) palette.textPrimary else palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(page.hint, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

// --- Delarna ---------------------------------------------------------------------------------

@Composable
private fun SourcesPage(state: AppState) {
    val palette = LocalPalette.current
    Section("Dina spellistor") {
        if (state.sources.isEmpty()) {
            Text(
                "Inga källor än. Lägg till en spellista nedan — en M3U-länk eller ett Xtream-konto från din leverantör.",
                style = MaterialTheme.typography.bodyLarge,
                color = palette.textSecondary,
            )
        }
        state.sources.forEach { source -> SourceCard(state, source) }
    }
    Section("Hämta nytt") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AutoRefresh.entries.forEach { option ->
                Chip(option.title, selected = state.autoRefresh == option, onClick = { state.selectAutoRefresh(option) })
            }
        }
        Text(
            "Hur ofta appen hämtar nya filmer, serier, kanaler och tablå av sig själv, i bakgrunden och aldrig medan du tittar. " +
                "Bara när jag trycker: kanalerna och tablån ändå en gång per dygn, filmerna och serierna med Uppdatera ovan.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
    // Shield: källor och bilder skickas från telefonen. Windows visar inget här.
    if (remoteInputAvailable) {
        Section("Lägg till från telefonen") {
            Card { RemoteInputPanel(state) }
        }
    }
    Section("Lägg till spellista") {
        AddSourceForm(state)
    }
}

@Composable
private fun LookPage(state: AppState) {
    Section("Menyn") {
        MenuStyleChooser(state)
        // Premiär: märket eller en egen bild högst upp i menyn.
        if (state.menuStyle == MenuStyle.PREMIERE) PremiereMarkCard(state)
    }
    Section("Tema") {
        // Tre i bredd.
        AppTheme.entries.chunked(3).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { option ->
                    ThemeCard(option, selected = state.theme == option, onClick = { state.selectTheme(option) })
                }
            }
        }
        if (state.menuStyle == MenuStyle.SYRA) SyraNote("Syra är valt under Menyn och tar med sig sina egna färger. Välj ett annat utseende för menyn, så gäller temat här igen.")
        // Shield: menyernas upplösning. Windows visar inget här.
        DisplayOptions()
    }
    Section("Bakgrund") {
        if (state.menuStyle == MenuStyle.SYRA) SyraNote("Syra är valt under Menyn och visar sina klot bakom sidorna. Valet här gäller när menyn har ett annat utseende.")
        WallStyleChooser(state)
    }
    Section("Egna bakgrundsbilder") {
        BackgroundsCard(state)
    }
}

@Composable
private fun FirePage(state: AppState) {
    // Tv: skärmsläckaren kommer när ingen rört fjärrkontrollen på två minuter.
    if (tvLayout) {
        Section("Skärmsläckare") {
            SaverSettingsCard(state)
        }
    }
    Section("Brasan") {
        FireSettingsCard(state)
    }
}

@Composable
private fun LibraryPage(state: AppState, onManage: (Char) -> Unit, managedButton: (Char) -> Modifier) {
    val palette = LocalPalette.current
    Section("Språk") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("Alla", selected = !state.hideForeign, onClick = { state.updateHideForeign(false) })
            Chip("Svenska, nordiska och engelska", selected = state.hideForeign, onClick = { state.updateHideForeign(true) })
        }
        Text(
            "Döljer filmer och serier som bara finns på andra språk, som polsk speakerröst eller arabisk text. " +
                "Inget tas bort: välj Alla för att se allt igen.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
    Section("Kategorier") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SecondaryButton(
                "Live-tv" + hiddenSuffix(state.hiddenCount(LibraryFilter.LIVE)),
                onClick = { onManage(LibraryFilter.LIVE) },
                modifier = managedButton(LibraryFilter.LIVE),
            )
            SecondaryButton(
                "Filmer" + hiddenSuffix(state.hiddenCount(LibraryFilter.MOVIE)),
                onClick = { onManage(LibraryFilter.MOVIE) },
                modifier = managedButton(LibraryFilter.MOVIE),
            )
            SecondaryButton(
                "Serier" + hiddenSuffix(state.hiddenCount(LibraryFilter.SERIES)),
                onClick = { onManage(LibraryFilter.SERIES) },
                modifier = managedButton(LibraryFilter.SERIES),
            )
        }
        Text(
            "Välj vilka kategorier som syns. Dolda kategorier försvinner ur listorna, tablån och startsidan.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
    Section("Filminfo från TMDB") {
        TmdbCard(state)
    }
}

@Composable
private fun PicturePage(state: AppState) {
    val palette = LocalPalette.current
    Section("Bild") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Bildkvalitet",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textTertiary,
                modifier = Modifier.width(140.dp),
            )
            Chip("Max", selected = state.sharpScaling, onClick = { state.updateSharpScaling(true) })
            Chip("Sparsam", selected = !state.sharpScaling, onClick = { state.updateSharpScaling(false) })
        }
        Text(
            "Max skalar upp bilden bikubiskt och ger skarpast bild. Välj Sparsam om bilden hackar på en äldre dator.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
        InfoRow(
            "Bildbehandling",
            if (YuvRenderer.available) {
                "På grafikkortet: full upplösning upp till 4K, rätt färger för HD och SD, avflätning med dubbel bildfrekvens."
            } else {
                "Kompatibilitetsläge: VLC gör om bilden till RGB. Avflätning är på."
            },
        )
    }
    Section("Språk och undertexter") {
        InfoRow("Språk", languageSummary(state))
        if (state.preferredAudio != null || state.preferredSubtitle != null) {
            SecondaryButton("Glöm språkval", onClick = { state.forgetLanguages() })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Undertexter",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textTertiary,
                modifier = Modifier.width(140.dp),
            )
            SubtitleSize.entries.forEach { size ->
                Chip(size.title, selected = state.subtitleSize == size, onClick = { state.selectSubtitleSize(size) })
            }
        }
        Text(
            "Storleken på undertexterna i filmer, serier och kanaler. Går också att ändra medan du tittar, under Ljud och undertext." +
                if (VlcRuntime.needsRestartFor(state.subtitleSize.vlcScale)) " Den nya storleken gäller när appen startats om." else "",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
}

@Composable
private fun GuidePage(state: AppState) {
    val palette = LocalPalette.current
    Section("Hämtning") {
        if (state.sources.isEmpty()) {
            Text("Tablån hämtas från källorna när de är tillagda.", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
        }
        state.sources.forEach { source ->
            InfoRow(source.name, state.guideStatus[source.id] ?: "Inte hämtad än")
        }
        if (state.sources.isNotEmpty()) {
            SecondaryButton(
                text = if (state.guideLoading) "Hämtar tablån…" else "Hämta tablån nu",
                icon = Glyphs.Refresh,
                enabled = !state.guideLoading,
                onClick = { state.refreshGuides() },
            )
        }
    }
}

@Composable
private fun AboutPage(state: AppState) {
    Section("Appen") {
        // Tv: rader utan knappar går ändå att nå med pilarna.
        TvFocusBox {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoRow("Version", System.getProperty("tv.version") ?: "Utvecklingsversion")
                // Hur fort den här starten gick: går att ta ett foto av och skicka.
                state.startSummary?.let { InfoRow("Start", it) }
                state.factsProgress?.let { (done, total) ->
                    InfoRow(
                        "Filmgenrer",
                        if (done < total) "Hämtas i bakgrunden: ${done.grouped()} av ${total.grouped()} filmer" else "Klara för ${total.grouped()} filmer",
                    )
                }
                InfoRow("Data", AppDirs.config.absolutePath)
                InfoRow("Bibliotek", AppDirs.cache.absolutePath)
                state.coverStatus?.let { InfoRow("Omslag", it) }
            }
        }
    }
    Section("Uppspelning") {
        TvFocusBox {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                InfoRow("Spelarmotor", VlcRuntime.description)
                InfoRow("User-Agent", state.userAgent)
                InfoRow("Lösenord", SecretBox.description)
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (palette.syra) {
            SyraSectionTitle(title, size = 19f)
        } else {
            Text(title.uppercase(), style = MaterialTheme.typography.labelSmall, color = palette.textTertiary)
        }
        content()
    }
}

@Composable
private fun Card(content: @Composable ColumnScope.() -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.surface)
            .border(1.dp, palette.hairline, shape)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content,
    )
}

@Composable
private fun SourceCard(state: AppState, source: Source) {
    val palette = LocalPalette.current
    val content = state.contentFor(source.id)
    val busy = state.importingId != null
    var confirmRemove by remember(source.id) { mutableStateOf(false) }
    // Ta bort kräver två klick. Andra klicket måste komma inom fyra sekunder.
    LaunchedEffect(confirmRemove) {
        if (confirmRemove) {
            delay(4_000)
            confirmRemove = false
        }
    }

    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(source.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Tag(source.type.label, palette.textSecondary)
                }
                val address = if (source.username != null) "${source.displayUrl}  ·  ${source.username}" else source.displayUrl
                Text(
                    address,
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val summary = buildList {
                    if (content != null) {
                        add("${content.channels.size.grouped()} kanaler")
                        if (source.type == SourceType.XTREAM) {
                            add("${content.movies.size.grouped()} filmer")
                            add("${content.series.size.grouped()} serier")
                        }
                    } else if (state.importingId != source.id) {
                        add("Inte hämtad")
                    }
                    source.lastSyncUtc?.let { add("uppdaterad " + syncFormat.format(Instant.ofEpochMilli(it))) }
                    // Kanallistan hämtas av sig själv en gång per dygn, mellan Uppdatera.
                    val channelsAt = source.channelsSyncUtc
                    if (channelsAt != null && channelsAt > (source.lastSyncUtc ?: 0L) + 60_000L) {
                        add("kanaler " + syncFormat.format(Instant.ofEpochMilli(channelsAt)))
                    }
                }.joinToString("  ·  ")
                if (summary.isNotEmpty()) {
                    Text(summary, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                }
            }
            Spacer(Modifier.width(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton(
                    text = if (state.importingId == source.id) "Hämtar…" else "Uppdatera",
                    icon = Glyphs.Refresh,
                    enabled = !busy,
                    onClick = { state.refresh(source) },
                )
                SecondaryButton(
                    text = if (confirmRemove) "Bekräfta" else "Ta bort",
                    icon = Glyphs.Delete,
                    color = if (confirmRemove) palette.alert else palette.textPrimary,
                    enabled = state.importingId != source.id,
                    onClick = {
                        if (confirmRemove) state.remove(source) else confirmRemove = true
                    },
                )
            }
        }

        Text(
            when (val every = state.autoRefresh.hours) {
                null -> "Kanallistan och tablån hämtas av sig själva en gång per dygn, filmerna och serierna när du trycker Uppdatera."
                24 -> "Allt hämtas av sig självt en gång per dygn: kanaler, filmer, serier och tablå. Uppdatera hämtar allt nu."
                else -> "Allt hämtas av sig självt var $every:e timme: kanaler, filmer, serier och tablå. Uppdatera hämtar allt nu."
            },
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )

        if (source.type == SourceType.XTREAM) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Live-format", style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
                Spacer(Modifier.width(4.dp))
                Chip("TS", selected = source.liveExtension == "ts", onClick = { state.setLiveExtension(source, "ts") })
                Chip("HLS", selected = source.liveExtension == "m3u8", onClick = { state.setLiveExtension(source, "m3u8") })
                Text(
                    "Byt om kanaler hackar eller inte startar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textTertiary,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
        }

        if (state.importingId == source.id || (state.importingId == null && isResultFor(state, source))) {
            ImportLine(state.importState)
        }
    }
}

private fun languageSummary(state: AppState): String {
    val audio = state.preferredAudio
    val subtitle = state.preferredSubtitle
    if (audio == null && subtitle == null) {
        return "Väljs i spelaren under Ljud och undertext. Det du väljer där gäller sedan även nästa kanal och film."
    }
    val parts = buildList {
        if (audio != null) add("Ljud: " + languageName(audio))
        if (subtitle != null) add("Undertext: " + if (subtitle.isEmpty()) "av" else languageName(subtitle))
    }
    return parts.joinToString("  ·  ") + " — väljs automatiskt när det finns."
}

/** Visar resultatet på kortet det gäller, inte på alla. */
private fun isResultFor(state: AppState, source: Source): Boolean =
    state.lastImportedId == source.id && state.importState !is ImportState.Idle

@Composable
private fun AddSourceForm(state: AppState) {
    val palette = LocalPalette.current
    var xtreamTab by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var server by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val busy = state.importingId != null

    // Formuläret töms först när källan faktiskt är tillagd — misslyckas
    // hämtningen ska ingen behöva skriva in allt igen.
    LaunchedEffect(state.addedCount) {
        if (state.addedCount > 0) {
            name = ""
            url = ""
            server = ""
            username = ""
            password = ""
        }
    }

    Card {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip("M3U-länk", selected = !xtreamTab, onClick = { xtreamTab = false })
            Chip("Xtream-konto", selected = xtreamTab, onClick = { xtreamTab = true })
        }
        Text(
            if (xtreamTab) "Server, användarnamn och lösenord från leverantören. Ger kanaler, filmer och serier."
            else "Klistra in länken från leverantören. En get.php-länk känns igen som ett Xtream-konto och ger då även filmer och serier.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        LabeledField("Namn (valfritt)", name, { name = it }, placeholder = "T.ex. Hemma", enabled = !busy)
        if (xtreamTab) {
            LabeledField("Server", server, { server = it }, placeholder = "http://leverantor.se:8080", enabled = !busy)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                LabeledField("Användarnamn", username, { username = it }, Modifier.weight(1f), enabled = !busy)
                LabeledField("Lösenord", password, { password = it }, Modifier.weight(1f), password = true, enabled = !busy)
            }
        } else {
            LabeledField("Adress", url, { url = it }, placeholder = "http://…/get.php?username=…", enabled = !busy)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PrimaryButton(
                text = if (busy) "Hämtar…" else "Lägg till",
                icon = Glyphs.Add,
                enabled = !busy,
                onClick = {
                    if (xtreamTab) state.addXtream(name, server, username, password) else state.addM3u(name, url)
                },
            )
            val notice = state.notice
            if (notice != null) {
                Text(notice, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary, modifier = Modifier.weight(1f))
            }
        }
        if (state.lastImportedId == null || state.sources.none { it.id == state.lastImportedId }) {
            val importState = state.importState
            if (importState !is ImportState.Idle && (busy || importState is ImportState.Failed)) {
                ImportLine(importState)
            }
        }
    }
}

@Composable
private fun ImportLine(importState: ImportState) {
    val palette = LocalPalette.current
    val text = importState.describe()
    if (text.isEmpty()) return
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = when (importState) {
            is ImportState.Failed -> palette.alert
            is ImportState.Done -> palette.secondary
            else -> palette.textSecondary
        },
    )
}

@Composable
private fun InfoRow(label: String, value: String) {
    val palette = LocalPalette.current
    Row(Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary, modifier = Modifier.width(140.dp))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary, modifier = Modifier.weight(1f))
    }
}

/** Syra i menyn bestämmer färgerna och bakgrunden: det står vid valen som inte gäller just nu. */
@Composable
private fun SyraNote(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.focus)
}

/** Ett tema, med en liten förhandsvisning i temats egna färger. */
@Composable
private fun ThemeCard(theme: AppTheme, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val preview = paletteFor(theme)
    val shape = RoundedCornerShape(14.dp)
    val small = RoundedCornerShape(4.dp)
    Pressable(
        onClick = onClick,
        selected = selected,
        shape = shape,
        modifier = Modifier.width(240.dp).border(1.dp, if (selected) palette.focus else palette.hairline, shape),
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Miniatyr av appen: sidomeny med vald rad, rubrik, text och en knapp.
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(76.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(preview.background)
                    .border(1.dp, preview.hairline, RoundedCornerShape(10.dp))
                    .drawWithContent {
                        drawContent()
                        decorationHint(preview)
                    },
            ) {
                Column(
                    Modifier.width(62.dp).fillMaxHeight().background(preview.ambient).padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Box(Modifier.fillMaxWidth().height(9.dp).glow(preview.glowOf(0.6f), small, 10.dp).clip(small).background(preview.focus.copy(alpha = 0.35f)))
                    Box(Modifier.fillMaxWidth(0.8f).height(6.dp).clip(small).background(preview.textTertiary))
                    Box(Modifier.fillMaxWidth(0.6f).height(6.dp).clip(small).background(preview.textTertiary))
                }
                Column(
                    Modifier.weight(1f).fillMaxHeight().padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Box(Modifier.fillMaxWidth(0.7f).height(9.dp).glow(preview.glowOf(0.5f), small, 12.dp).clip(small).background(preview.textPrimary))
                    Box(Modifier.fillMaxWidth(0.9f).height(6.dp).clip(small).background(preview.textSecondary))
                    Box(
                        Modifier.width(56.dp).height(15.dp)
                            .glow(preview.glowOf(0.7f), RoundedCornerShape(8.dp), 14.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(preview.focus),
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(theme.label, style = MaterialTheme.typography.titleMedium)
                if (theme == AppTheme.CRYSTAL) Tag("NYTT", preview.signal)
            }
            Text(theme.description, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        }
    }
}

/**
 * Bakgrunden bakom sidorna: Filmväggen, Filmsiden med sidenbandet bakom
 * omslagen i lila och rosa, isblått eller guld, väggen i 3D — Fodral, Djup
 * eller Böjd vägg — brasan, eller en levande scen: Våg, Vatten eller Lava.
 * Fyra kort i rad, med en liten bild av var och en (scenerna rör sig).
 */
@Composable
internal fun WallStyleChooser(state: AppState) {
    val palette = LocalPalette.current
    // Fyra i bredd: väggen och sidenbanden, sedan de tre i 3D.
    WallStyle.entries.chunked(4).forEach { row ->
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            row.forEach { option ->
                WallStyleCard(option, selected = state.wallStyle == option, onClick = { state.selectWallStyle(option) })
            }
        }
    }
    if (state.backgrounds.isNotEmpty()) {
        Text(
            "Dina egna bakgrundsbilder visas i stället för väggen. Ta bort dem nedan för att se den.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
}

@Composable
private fun WallStyleCard(style: WallStyle, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    val band = remember { SilkBand() }
    Pressable(
        onClick = onClick,
        selected = selected,
        shape = shape,
        modifier = Modifier.width(188.dp).border(1.dp, if (selected) palette.focus else palette.hairline, shape),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            // De nya i 3D har märket på bilden: namnen är för långa för det bredvid.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .drawBehind {
                        when {
                            style == WallStyle.FIRE -> drawRect(FIRE_MINI_BACK)
                            // Scenen ritar sig själv, levande, i hela bilden.
                            style.scene != null -> Unit
                            style.depth == WallDepth.FLAT -> wallMiniature(style.silk, band)
                            else -> wallMiniature3D(style.depth)
                        }
                    },
            ) {
                // Brasan: en bild ur filmen.
                if (style == WallStyle.FIRE) {
                    Artwork(candidates = listOf(FireFilm.DEFAULT.stillUrl), modifier = Modifier.fillMaxSize(), maxSide = 400)
                }
                style.scene?.let { scene ->
                    LiveSceneView(scene, SceneLook.MINI, Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.TopEnd).padding(6.dp)) { Tag("NYTT", palette.signal) }
                }
            }
            Text(style.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(style.description, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        }
    }
}

/**
 * Menyns utseende: Original, eller någon av de nya — Minimal, Multiversum,
 * Stark och Norrsken. Korten i rad med en liten bild av var och en; får de
 * inte plats rullar raden i sidled. Gäller direkt.
 */
@Composable
internal fun MenuStyleChooser(state: AppState) {
    val palette = LocalPalette.current
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        MenuStyle.entries.forEach { option ->
            MenuStyleCard(option, selected = state.menuStyle == option, onClick = { state.selectMenuStyle(option) })
        }
    }
    Text(
        if (tvLayout) "Syns när du går till menyn med pil vänster." else "Gäller menyn till vänster direkt.",
        style = MaterialTheme.typography.bodySmall,
        color = palette.textTertiary,
    )
}

/**
 * Premiär: det som står högst upp i menyn. Tv-märket, en
 * egen bild (som en logga) eller inget. Den egna bilden väljs med fildialogen
 * i Windows; på Shield skickas den från telefonen eller väljs bland bilderna
 * på Shield. Rutan visar direkt hur den lägger sig.
 */
@Composable
internal fun PremiereMarkCard(state: AppState) {
    val palette = LocalPalette.current
    val choose = {
        pickImage("Välj en bild till menyn")?.let { state.setMenuLogo(it) }
        Unit
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Högst upp i menyn", style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary, modifier = Modifier.width(170.dp))
            MenuMark.entries.forEach { option ->
                Chip(
                    option.label,
                    selected = state.menuMark == option,
                    onClick = {
                        state.selectMenuMark(option)
                        // Ingen bild än: fildialogen direkt.
                        if (option == MenuMark.OWN && state.menuLogo == null && canPickFiles) choose()
                    },
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PremiereMarkPreview(state, Modifier.width(340.dp).height(112.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canPickFiles) {
                    SecondaryButton(if (state.menuLogo == null) "Välj bild…" else "Byt bild…", onClick = choose, icon = Glyphs.Add)
                }
                if (state.menuLogo != null) {
                    SecondaryButton("Ta bort bilden", onClick = { state.removeMenuLogo() }, icon = Glyphs.Close)
                }
            }
        }
        Text(
            "Tv-märket står i blankt rött krom. En egen bild, till exempel en logga, visas precis som den är, skarp " +
                "och stilla. En png med genomskinlig bakgrund lägger sig direkt på menyn.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
        // Shield: bilden skickas från telefonen eller datorn, eller väljs bland bilderna på Shield.
        MenuLogoUploadHint(state)
        DeviceImagePicker(state, forMenu = true)
        state.menuLogoMessage?.let { message ->
            Text(message, style = MaterialTheme.typography.bodyMedium, color = palette.alert)
        }
    }
}

@Composable
private fun MenuStyleCard(style: MenuStyle, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(14.dp)
    Pressable(
        onClick = onClick,
        selected = selected,
        shape = shape,
        modifier = Modifier.width(188.dp).border(1.dp, if (selected) palette.focus else palette.hairline, shape),
    ) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(104.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .drawBehind { menuMiniature(style) },
            ) {
                // Märket i bildens hörn: namnen får plats på en rad bredvid.
                if (style.fresh) Tag("NYTT", palette.signal, Modifier.align(Alignment.TopEnd).padding(6.dp))
            }
            Text(style.label, style = MaterialTheme.typography.titleMedium, maxLines = 1)
            Text(style.description, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        }
    }
}

/** Nyckeln till TMDB och hur långt hämtningen kommit. */
@Composable
private fun TmdbCard(state: AppState) {
    val palette = LocalPalette.current
    var key by remember { mutableStateOf("") }
    LaunchedEffect(state.tmdbConnected) {
        if (state.tmdbConnected) key = ""
    }
    Card {
        Text(
            "Med en gratis nyckel från themoviedb.org hämtar appen genrer, betyg med antal röster, popularitet, " +
                "svenska beskrivningar och omslag som saknas. Det sker i bakgrunden, några titlar i sekunden, " +
                "och sparas så att bara nya titlar behöver hämtas nästa gång.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        if (state.tmdbConnected) {
            val progress = state.tmdbProgress
            val text = when {
                progress == null -> "Ansluten."
                progress.first < progress.second -> "Ansluten · hämtar ${progress.first.grouped()} av ${progress.second.grouped()} titlar"
                else -> "Ansluten · klart för ${progress.second.grouped()} titlar"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                SecondaryButton("Ta bort nyckeln", onClick = { state.disconnectTmdb() }, icon = Glyphs.Delete)
            }
            // Omslagen: hämtas av sig själva, och knappen letar igen — också efter det som inte hittades förra gången.
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    coversText(state.collectionCoversProgress),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    modifier = Modifier.weight(1f),
                )
                SecondaryButton("Hämta omslag igen", onClick = { state.refreshCovers() }, icon = Glyphs.Refresh)
            }
        } else {
            LabeledField("API-nyckel", key, { key = it }, placeholder = "32 tecken från themoviedb.org → Inställningar → API", password = true)
            PrimaryButton("Anslut", onClick = { state.connectTmdb(key) }, icon = Glyphs.Add)
            // Shield: nyckeln kan klistras in från telefonen i stället.
            TmdbPhoneHint(state)
        }
        state.tmdbStatus?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (message.startsWith("TMDB")) palette.alert else palette.textSecondary,
            )
        }
        // TMDB:s villkor: tjänsten ska nämnas, och att den inte står bakom appen.
        Text(
            "Den här appen använder TMDB:s API men är inte godkänd eller certifierad av TMDB.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
}

/**
 * Brasan: vilken, var den visas, julpyntet, ljudet och klockan — allt går
 * att välja. Som bakgrund väljs den bland omslagsväggarna (Brasa); i
 * helskärm tänds den här eller från menyn.
 */
@Composable
internal fun FireSettingsCard(state: AppState) {
    val palette = LocalPalette.current
    val fire = state.fire
    fun set(change: (FireSettings) -> FireSettings) = state.updateFire(change)
    // Finns filmen redan på disken står det så, utan att något hämtas.
    LaunchedEffect(state.fireFilm) { state.checkFire() }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FireRow("Brasa") {
            FireFilm.entries.forEach { film ->
                Chip(film.title, selected = state.fireFilm == film, onClick = { set { it.copy(film = film.name) } })
            }
        }
        Text(state.fireFilm.description, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        FireRow("I december") {
            Chip("Som vanligt", selected = !fire.december, onClick = { set { it.copy(december = false) } })
            Chip(
                if (tvLayout) "Brasan som bakgrund och skärmsläckare" else "Brasan som bakgrund",
                selected = fire.december,
                onClick = { set { it.copy(december = true) } },
            )
        }
        FireRow("Sprak") {
            FIRE_VOLUMES.forEach { (label, level) ->
                Chip(label, selected = fire.volume == level, onClick = { set { it.copy(volume = level) } })
            }
        }
        FireRow("Ljud bakom sidorna") {
            Chip("Tyst", selected = !fire.backdropSound, onClick = { set { it.copy(backdropSound = false) } })
            Chip("Med sprak", selected = fire.backdropSound, onClick = { set { it.copy(backdropSound = true) } })
        }
        FireRow("Gnistor och glöd") {
            Chip("Av", selected = !fire.sparks, onClick = { set { it.copy(sparks = false) } })
            Chip("På", selected = fire.sparks, onClick = { set { it.copy(sparks = true) } })
        }
        // Tv: klockan väljs under Skärmsläckare, och gäller också brasan.
        if (!tvLayout) {
            FireRow("Klocka") {
                Chip("Av", selected = !fire.clock, onClick = { set { it.copy(clock = false) } })
                Chip("På", selected = fire.clock, onClick = { set { it.copy(clock = true) } })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Tänd brasan", onClick = { state.lightFire() }, icon = Glyphs.Flame)
            if (state.fireError != null) SecondaryButton("Försök igen", onClick = { state.ensureFire() }, icon = Glyphs.Refresh)
            Text(fireStatusText(state), style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary)
        }
        Text(
            (if (tvLayout) "Tryck på valfri knapp för att släcka den. " else "Tryck på en tangent eller klicka för att släcka den. ") +
                state.fireFilm.credit + ".",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
}

/**
 * Tv:ns skärmsläckare: omslagsväggen, brasan eller en scen (Våg, Vatten, Lava),
 * klockan, och en knapp som visar den med en gång.
 */
@Composable
internal fun SaverSettingsCard(state: AppState) {
    val palette = LocalPalette.current
    val fire = state.fire
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FireRow("Visar") {
            // De egna bilderna går att välja när det finns några (Egna bakgrundsbilder nedan).
            SaverStyle.entries.filter { it != SaverStyle.PICTURES || state.backgrounds.isNotEmpty() }.forEach { option ->
                Chip(option.label, selected = state.saverStyle == option, onClick = { state.selectSaver(option) })
            }
        }
        Text(saverDescription(state), style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        FireRow("Klocka") {
            Chip("Av", selected = !fire.clock, onClick = { state.updateFire { it.copy(clock = false) } })
            Chip("På", selected = fire.clock, onClick = { state.updateFire { it.copy(clock = true) } })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PrimaryButton("Visa nu", onClick = { state.showSaverNow() }, icon = Glyphs.Play)
            Text(
                "Kommer av sig själv efter två minuter utan knapptryck. Valfri knapp tar bort den.",
                style = MaterialTheme.typography.bodyMedium,
                color = palette.textSecondary,
            )
        }
    }
}

/** Vad skärmsläckaren visar, i en mening. */
private fun saverDescription(state: AppState): String {
    val style = state.saverStyle
    val base = when (style) {
        SaverStyle.WALL -> "Filmerna på väggen i djupet, som i starten."
        SaverStyle.FIRE -> "Brasan i helskärm, med sprak om du vill (se Brasan)."
        SaverStyle.PICTURES -> if (state.backgrounds.isEmpty()) {
            "Lägg till egna bilder under Egna bakgrundsbilder först. Tills dess visas omslagsväggen."
        } else {
            "Dina egna bilder, levande. Ett panorama syns i sin helhet, och har bilden en himmel driver moln och fåglar förbi."
        }
        else -> style.scene?.description.orEmpty()
    }
    // Julbrasan går före allt annat i december.
    return if (state.fireSaver && style != SaverStyle.FIRE) "$base I december visar den brasan (se Brasan)." else base
}

/** En rad i brasans kort: namnet till vänster, valen bredvid. */
@Composable
private fun FireRow(label: String, content: @Composable () -> Unit) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary, modifier = Modifier.width(170.dp))
        content()
    }
}

/**
 * Fotbollen: sidans utseende (Midnatt eller Klassisk), och raden med
 * liveresultat överst i bilden medan en film eller kanal spelas.
 */
@Composable
private fun FootballSettingsCard(state: AppState) {
    val palette = LocalPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FireRow("Fotbollssidan") {
            FootballLook.entries.forEach { look ->
                Chip(look.title, selected = state.footballLook == look, onClick = { state.selectFootballLook(look) })
            }
        }
        Text(state.footballLook.description, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        FireRow("Liveresultat i bild") {
            Chip("Av", selected = !state.liveScoreBar, onClick = { state.selectLiveScoreBar(false) })
            Chip("På", selected = state.liveScoreBar, onClick = { state.selectLiveScoreBar(true) })
        }
        Text(
            "Medan du tittar på en kanal eller film rullar ställningen i matcherna som pågår förbi överst i bilden — " +
                "Malmö FF och Sverige först. Raden syns bara när något pågår, och går undan när knapparna eller kanallistan är framme.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
    }
}

/** Hur filmen mår: hämtad, hämtas, eller inte hämtad än. */
private fun fireStatusText(state: AppState): String {
    val progress = state.fireProgress
    return when {
        state.fireFile != null -> "Hämtad, spelas från disken."
        state.fireError != null -> state.fireError ?: ""
        progress != null -> "Hämtas … ${(progress * 100).toInt()} %"
        else -> "Hämtas första gången den tänds."
    }
}

/** Sprakets nivåer: tyst, lågt, mellan och högt. */
private val FIRE_VOLUMES = listOf("Tyst" to 0, "Lågt" to 20, "Mellan" to 35, "Högt" to 60)

/** Brasans kort innan bilden kommit. */
private val FIRE_MINI_BACK = Color(0xFF1A0C06)

/** Raden om omslagen i TMDB-kortet: hur långt samlingarnas filmer kommit, eller vad knappen gör. */
private fun coversText(progress: Pair<Int, Int>?): String = when {
    progress == null ->
        "Omslag som saknas hämtas av sig själva, också till filmerna du saknar i Samlingar. " +
            "Knappen letar igen, även efter det som inte hittades förra gången."
    progress.second == 0 -> "Samlingarna: inget nytt att hämta. Titlar utan omslag letas efter igen."
    progress.first < progress.second -> "Samlingarna: hämtar omslag, ${progress.first} av ${progress.second} filmer."
    else -> "Samlingarna: klart, ${progress.second} filmer uppslagna."
}

/** Egna bilder bakom appen, upp till tre. */
@Composable
private fun BackgroundsCard(state: AppState) {
    val palette = LocalPalette.current
    val thumbnails = rememberBackgroundImages(state.backgrounds, maxSide = 360)
    Card {
        Text(
            "Lägg till upp till tre egna bilder. De visas bakom appen och byter av varandra med en långsam övertoning. " +
                "Temats färger läggs över, så bilderna passar vilket tema du än väljer — och snö, stjärnstoft och dimma ligger kvar ovanpå.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        // Shield: bilderna skickas från telefonen eller datorn, eller väljs bland bilderna
        // på Shield (Send Files to TV). Windows visar inget här.
        BackgroundUploadHint(state)
        DeviceImagePicker(state)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Levande", style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary, modifier = Modifier.width(170.dp))
            Chip("Av", selected = !state.livingBackgrounds, onClick = { state.selectLivingBackgrounds(false) })
            Chip("På", selected = state.livingBackgrounds, onClick = { state.selectLivingBackgrounds(true) })
        }
        Text(
            "Levande: bilden glider eller står i sin helhet, med sol och pollen i luften. Har den en enfärgad himmel " +
                "driver moln och fåglar förbi bakom det som står framför den, och grönt gräs vajar i vinden.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.textTertiary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            for (path in state.backgrounds) {
                Box(
                    Modifier
                        .size(width = 176.dp, height = 99.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(palette.surfaceRaised),
                ) {
                    thumbnails[path]?.let { bitmap ->
                        Image(
                            bitmap = bitmap,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    }
                    IconAction(
                        Glyphs.Close,
                        "Ta bort bilden",
                        onClick = { state.removeBackground(path) },
                        modifier = Modifier.align(Alignment.TopEnd).padding(4.dp),
                        size = 30.dp,
                        iconSize = 16.dp,
                        emphasized = true,
                    )
                }
            }
            if (state.backgrounds.size < 3 && canPickFiles) {
                val shape = RoundedCornerShape(10.dp)
                Pressable(
                    onClick = { state.addBackgrounds(pickImages()) },
                    shape = shape,
                    modifier = Modifier.size(width = 176.dp, height = 99.dp).border(1.dp, palette.hairline, shape),
                ) {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(Glyphs.Add, contentDescription = null, tint = palette.textSecondary, modifier = Modifier.size(22.dp))
                        Text("Lägg till bild", style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
                    }
                }
            }
        }
        state.backgroundMessage?.let { message ->
            Text(message, style = MaterialTheme.typography.bodyMedium, color = palette.alert)
        }
    }
}

/** " · 3 dolda" efter knappens namn, eller inget. */
private fun hiddenSuffix(count: Int): String = if (count > 0) " · $count dolda" else ""
