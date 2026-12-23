package se.norrsken.tv.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.OnAirHit
import se.norrsken.tv.desktop.SearchResults
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Sök: allt på ett ställe. Ett stort sökfält överst, och under det filmerna,
 * serierna, kanalerna och programmen som sänds nu och härnäst, i rader med de
 * bästa träffarna först. Sökningen tål stavfel, accenter och ordningen på
 * orden (SearchQuery). Tomt fält: de senaste sökningarna.
 *
 * Tv: markeringen står i fältet när man kommer hit, och utan sökning kommer
 * tangentbordet direkt (annars med OK). Sök på tangentbordet, eller pil ner,
 * går till träffarna.
 */
@Composable
fun SearchScreen(state: AppState) {
    val palette = LocalPalette.current
    val text = state.searchQuery
    // En kort paus, så att träffarna inte räknas om för varje bokstav.
    var settled by remember { mutableStateOf(text) }
    LaunchedEffect(text) {
        if (text.isNotBlank()) delay(SEARCH_PAUSE_MS)
        settled = text
    }
    val results = rememberInBackground(settled, state.library, state.versions, state.guide, state.hiddenGroups) {
        state.searchAll(settled)
    }
    val field = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    // In i fältet. Tv: utan sökning kommer tangentbordet också (man valde ju Sök),
    // en stund efter markeringen, när fältet tagit emot den.
    val enterField: () -> Boolean = {
        val entered = runCatching { field.requestFocus() }.isSuccess
        if (entered && tvLayout && state.searchQuery.isBlank()) {
            scope.launch {
                repeat(2) { withFrameNanos { } }
                keyboard?.show()
            }
        }
        entered
    }
    LaunchedEffect(Unit) {
        repeat(2) { withFrameNanos { } }
        // Tv: menyn är framme (man bläddrar i den): markeringen stannar där tills man går in.
        if (tvLayout && TvNav.drawer == TvDrawer.MENU) return@LaunchedEffect
        enterField()
    }
    // Från menyn in till sidan (OK på Sök, eller pil höger).
    TvFocusFallback { enterField() }
    // Valde man något i träffarna sparas sökningen bland de senaste.
    val chose: () -> Unit = { state.rememberSearch(settled) }
    val side = if (tvLayout) 46.dp else 28.dp

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = side, end = side, top = 26.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Text(syraCase("Sök"), style = MaterialTheme.typography.headlineMedium)
            BigSearchField(
                value = text,
                onValueChange = { state.searchQuery = it },
                modifier = Modifier.weight(1f).widthIn(max = 980.dp).focusRequester(field),
                onSearch = {
                    keyboard?.hide()
                    focusManager.moveFocus(FocusDirection.Down)
                },
            )
        }
        when {
            settled.isBlank() -> RecentSearches(state, side)
            results == null -> Box(Modifier.fillMaxWidth().padding(top = 60.dp), contentAlignment = Alignment.TopCenter) { Spinner() }
            results.isEmpty -> EmptyState(
                title = "Inga träffar",
                body = "Inget heter något med \"${settled.trim()}\". Prova ett annat ord, eller färre bokstäver.",
            )
            else -> SearchResultRows(state, results, side, chose)
        }
    }
}

/** Det stora sökfältet: tydlig kant när markeringen står där, och en symbol i temats färg. */
@Composable
private fun BigSearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier, onSearch: () -> Unit) {
    val palette = LocalPalette.current
    val shape = RoundedCornerShape(30.dp)
    var focused by remember { mutableStateOf(false) }
    val accent = if (palette.syra) SYRA_LIME else palette.focus
    Row(
        modifier
            .height(if (tvLayout) 60.dp else 48.dp)
            .clip(shape)
            .background(palette.surfaceRaised)
            .border(if (focused) 2.dp else 1.dp, if (focused) accent else palette.hairline, shape)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(Glyphs.Search, contentDescription = null, tint = if (focused) accent else palette.textTertiary, modifier = Modifier.size(24.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            val style = MaterialTheme.typography.titleLarge.copy(fontSize = if (tvLayout) 22.sp else 18.sp)
            if (value.isEmpty()) {
                Text("Filmer, serier, kanaler och program", style = style, color = palette.textTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = style.copy(color = palette.textPrimary),
                cursorBrush = SolidColor(accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search, showKeyboardOnFocus = !tvLayout),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focused = it.isFocused }
                    .keyboardOnOk(),
            )
        }
        if (value.isNotEmpty()) {
            Chip("Rensa", selected = false, onClick = { onValueChange("") })
        }
    }
}

/** Utan sökning: de senaste sökningarna att välja igen, och vad man kan söka på. */
@Composable
private fun RecentSearches(state: AppState, side: androidx.compose.ui.unit.Dp) {
    val palette = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = side), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (state.recentSearches.isNotEmpty()) {
            SearchSectionTitle("Senaste sökningar", null)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                state.recentSearches.forEach { recent ->
                    Chip(recent, selected = false, onClick = { state.searchQuery = recent })
                }
                // Lite avstånd: det här är ingen sökning.
                Spacer(Modifier.width(18.dp))
                Chip("Glöm sökningarna", selected = false, onClick = { state.forgetSearches() })
            }
        }
        Text(
            "Sök på en film, en serie, en kanal eller ett program i tablån. Det räcker med början av orden, i vilken ordning som helst, " +
                "och små stavfel gör inget.",
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textTertiary,
            modifier = Modifier.padding(top = 6.dp).widthIn(max = 760.dp),
        )
    }
}

/** Rubriken över en rad med träffar, och hur många. */
@Composable
private fun SearchSectionTitle(title: String, count: Int?) {
    val palette = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (palette.syra) {
            SyraSectionTitle(title, size = 20f)
        } else {
            Text(title, style = MaterialTheme.typography.titleLarge)
        }
        if (count != null) {
            Text(
                count.toString(),
                style = MaterialTheme.typography.labelLarge,
                color = if (palette.syra) SYRA_LIME else palette.textTertiary,
            )
        }
    }
}

/** Träffarna i rader: filmer, serier, kanaler och vad som sänds. */
@Composable
private fun SearchResultRows(state: AppState, results: SearchResults, side: androidx.compose.ui.unit.Dp, chose: () -> Unit) {
    val poster = if (tvLayout) 184.dp else 156.dp
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 48.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        if (results.programmes.isNotEmpty()) {
            item(key = "program") {
                ResultRow("På tv nu och härnäst", results.programmes.size, side) {
                    items(results.programmes, key = { "${it.channel.key}|${it.programme.start}" }) { hit ->
                        ProgrammeCard(state, hit, onClick = {
                            chose()
                            state.playChannel(hit.channel, results.programmes.map { it.channel }.distinctBy { it.key })
                        })
                    }
                }
            }
        }
        if (results.movies.isNotEmpty()) {
            item(key = "filmer") {
                ResultRow("Filmer", results.movies.size, side) {
                    items(results.movies, key = { it.key }) { movie ->
                        Box(Modifier.width(poster)) {
                            PosterCard(
                                title = state.titleOf(movie),
                                images = state.posterCandidates(movie),
                                meta = movieMeta(state, movie),
                                onClick = {
                                    chose()
                                    state.showMovie(movie)
                                },
                                badge = state.badgeFor(movie),
                                watched = state.watchedOf(movie),
                            )
                        }
                    }
                }
            }
        }
        if (results.series.isNotEmpty()) {
            item(key = "serier") {
                ResultRow("Serier", results.series.size, side) {
                    items(results.series, key = { it.key }) { series ->
                        Box(Modifier.width(poster)) {
                            PosterCard(
                                title = state.titleOf(series),
                                images = state.posterCandidates(series),
                                meta = seriesMeta(state, series),
                                onClick = {
                                    chose()
                                    state.showSeries(series)
                                },
                                badge = state.badgeFor(series),
                                watched = state.watchedOf(series),
                            )
                        }
                    }
                }
            }
        }
        if (results.channels.isNotEmpty()) {
            item(key = "kanaler") {
                ResultRow("Kanaler", results.channels.size, side) {
                    items(results.channels, key = { it.key }) { channel ->
                        ChannelCard(
                            channel = channel,
                            now = state.guide.current(channel, state.clock),
                            clock = state.clock,
                            modifier = Modifier,
                            onClick = {
                                chose()
                                state.playChannel(channel, results.channels)
                            },
                            onActive = {},
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultRow(
    title: String,
    count: Int,
    side: androidx.compose.ui.unit.Dp,
    content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(start = side)) { SearchSectionTitle(title, count) }
        LazyRow(
            contentPadding = PaddingValues(start = side, end = side, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(if (tvLayout) 20.dp else 14.dp),
            content = content,
        )
    }
}

private val SEARCH_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

/** Ett program i träffarna: kanalens logga, programmet, och när. Sänds det nu: hur långt det kommit. */
@Composable
private fun ProgrammeCard(state: AppState, hit: OnAirHit, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val programme = hit.programme
    val now = state.clock
    val on = programme.isOn(now)
    val zone = ZoneId.systemDefault()
    val time = SEARCH_TIME.format(Instant.ofEpochMilli(programme.start).atZone(zone)) + "–" +
        SEARCH_TIME.format(Instant.ofEpochMilli(programme.stop).atZone(zone))
    val accent = if (palette.syra) SYRA_LIME else palette.focus
    Pressable(onClick = onClick, modifier = Modifier.width(if (tvLayout) 330.dp else 290.dp), shape = RoundedCornerShape(14.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceRaised)
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(width = 78.dp, height = 50.dp).clip(RoundedCornerShape(8.dp)).background(palette.surface),
                contentAlignment = Alignment.Center,
            ) {
                val logo = hit.channel.logo
                if (logo != null) {
                    RemoteImage(url = logo, modifier = Modifier.fillMaxSize().padding(6.dp), maxSide = 160, contentScale = ContentScale.Fit)
                } else {
                    Text(hit.channel.name.take(3).uppercase(), style = MaterialTheme.typography.labelLarge, color = palette.textSecondary)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(programme.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    (if (on) "Nu · " else "") + time + " · " + hit.channel.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (on) accent else palette.textTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (on) {
                    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(palette.hairline)) {
                        Box(Modifier.fillMaxWidth(programme.progress(now)).height(3.dp).background(accent))
                    }
                }
            }
        }
    }
}

/** Så länge sökningen väntar efter sista bokstaven innan träffarna räknas om. */
private const val SEARCH_PAUSE_MS = 220L
