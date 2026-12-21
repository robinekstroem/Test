package se.norrsken.tv.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max

/*
 * Syra, del två: temat i allt man gör, inte bara i färgerna. Djupt svart, och
 * limegult som lyser ur mörkret.
 *
 *  - Ekot: titeln i jätteformat, bara konturen, bakom sidan och ut över kanten.
 *  - Löpsedeln: ett smalt band längst ner på Hem, med det som händer just nu.
 *  - Klisterlappen: betyget på film- och seriesidan, runt och limegult.
 */

// --- Ekot ------------------------------------------------------------------------------------

/** Övertoningen när ekot byter titel. */
private const val ECHO_MS = 950

/** Antons versaler är så här höga, delat med teckenstorleken. */
private const val ANTON_CAP = 0.74f

/**
 * Syra: [text] som ett eko i jätteformat bakom sidan. Bara konturen, i
 * limegult som tonar ut åt höger, från [start] (del av bredden) och ut över
 * kanten; versalerna [capHeight] höga, med mitten på [centerY] (del av höjden).
 * Byts med en mjuk övertoning. Ritas en gång, i eget lager.
 */
@Composable
internal fun SyraEcho(
    text: String?,
    modifier: Modifier = Modifier,
    capHeight: Dp = 210.dp,
    start: Float = 0.5f,
    centerY: Float = 0.5f,
    alpha: Float = 0.3f,
) {
    Crossfade(targetState = text?.trim()?.uppercase()?.ifEmpty { null }, animationSpec = tween(ECHO_MS), modifier = modifier, label = "syraeko") { shown ->
        if (shown != null) EchoText(shown, capHeight, start, centerY, alpha)
    }
}

@Composable
private fun EchoText(text: String, capHeight: Dp, start: Float, centerY: Float, alpha: Float) {
    val measurer = rememberTextMeasurer(cacheSize = 2)
    Spacer(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fontPx = capHeight.toPx() / ANTON_CAP
                val style = TextStyle(fontFamily = menuDisplayFont, fontSize = fontPx.toSp(), letterSpacing = (fontPx * 0.02f).toSp())
                val layout = measurer.measure(text, style = style, softWrap = false, maxLines = 1)
                val left = size.width * start
                // Versalernas mitt: under textradens mitt, där versalerna står.
                val top = size.height * centerY - layout.firstBaseline + capHeight.toPx() / 2f
                val reach = max(layout.size.width.toFloat(), size.width - left)
                val brush = Brush.horizontalGradient(
                    0f to SYRA_LIME.copy(alpha = alpha),
                    0.45f to SYRA_LIME.copy(alpha = alpha * 0.6f),
                    1f to SYRA_LIME.copy(alpha = 0f),
                    startX = 0f,
                    endX = reach,
                )
                val stroke = Stroke(width = 1.6.dp.toPx())
                onDrawBehind {
                    drawText(layout, brush = brush, topLeft = Offset(left, top), drawStyle = stroke)
                }
            },
    )
}

// --- Löpsedeln -------------------------------------------------------------------------------

/** En nyhet i löpsedeln: [label] i limegult, [text] efter i ljust. */
internal class TickerItem(val label: String, val text: String)

/** Löpsedelns höjd, och hur fort texten går (per sekund). */
internal val TICKER_HEIGHT = 38.dp
private val TICKER_SPEED = 34.dp

private val TICKER_LABEL = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 2.2.sp)
private val TICKER_TEXT = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 1.4.sp)

/**
 * Syra: löpsedeln, ett smalt svart band med limegul kant upptill, där det som
 * händer just nu glider förbi från höger till vänster. Rör sig bara när
 * [running]; flyttas som ett lager, så att texten aldrig ritas om.
 */
@Composable
internal fun SyraTicker(items: List<TickerItem>, running: Boolean, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    var span by remember(items) { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    val offset = remember { mutableFloatStateOf(0f) }
    val speed = with(LocalDensity.current) { TICKER_SPEED.toPx() }
    LaunchedEffect(running, span) {
        if (!running || span <= 0f) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                    offset.floatValue = (offset.floatValue + speed * dt) % span
                }
                last = now
            }
        }
    }
    // Så många varv av texten att bandet alltid är fullt, också när ett varv går ut till vänster.
    val copies = if (span <= 0f || width <= 0) 2 else (ceil(width / span).toInt() + 1).coerceIn(2, 12)
    Box(
        modifier
            .fillMaxWidth()
            .height(TICKER_HEIGHT)
            .onSizeChanged { width = it.width }
            .clipToBounds()
            .drawBehind {
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.86f), 1f to Color.Black.copy(alpha = 0.96f)))
                val line = 1.dp.toPx()
                drawRect(SYRA_LIME.copy(alpha = 0.55f), size = Size(size.width, line))
                drawRect(
                    Brush.verticalGradient(0f to SYRA_LIME.copy(alpha = 0.10f), 1f to Color.Transparent, startY = line, endY = size.height * 0.7f),
                    topLeft = Offset(0f, line),
                    size = Size(size.width, size.height * 0.7f),
                )
            },
    ) {
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer { translationX = -offset.floatValue },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(copies) { copy ->
                Row(
                    if (copy == 0) Modifier.onSizeChanged { span = it.width.toFloat() } else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { item -> TickerEntry(item) }
                }
            }
        }
    }
}

@Composable
private fun TickerEntry(item: TickerItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Etiketten som en limegul skylt med svarta versaler, som i en sportsändning.
        Text(
            item.label.uppercase(),
            style = TICKER_LABEL,
            color = SYRA_INK,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(SYRA_LIME)
                .padding(horizontal = 9.dp, vertical = 2.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(item.text.uppercase(), style = TICKER_TEXT, color = SYRA_TEXT, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        Spacer(Modifier.width(28.dp))
        // En liten limegul romb mellan nyheterna.
        Box(Modifier.rotate(45f).size(6.dp).background(SYRA_LIME))
        Spacer(Modifier.width(28.dp))
    }
}

// --- Klisterlappen och fakta -----------------------------------------------------------------

/** Fakta i Syra: smala, feta versaler. */
internal val SYRA_FACTS_STYLE = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 1.6.sp)

/**
 * Syra: en rad med fakta som "2015  ·  ★ 7,0  ·  Drama" i versaler, med
 * limegula snedstreck emellan och stjärnan i limegult.
 */
internal fun syraFactsLine(text: String): AnnotatedString = buildAnnotatedString {
    text.split('·').map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { index, part ->
        if (index > 0) withStyle(SpanStyle(color = SYRA_LIME)) { append("   /   ") }
        val star = part.indexOf('★')
        if (star >= 0) {
            append(part.substring(0, star).uppercase())
            withStyle(SpanStyle(color = SYRA_LIME)) { append("★") }
            append(part.substring(star + 1).uppercase())
        } else {
            append(part.uppercase())
        }
    }
}

/**
 * Syra: betyget som en rund limegul klisterlapp, lite snett, med svart text
 * och ett grönt sken runt. Sedan år, genre och längd i smala versaler, med
 * limegula snedstreck emellan.
 */
@Composable
internal fun SyraFacts(parts: List<String>, score: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (score != null) {
            SyraRatingSticker(score)
            Spacer(Modifier.width(18.dp))
        }
        if (parts.isNotEmpty()) {
            Text(
                buildAnnotatedString {
                    parts.forEachIndexed { index, part ->
                        if (index > 0) withStyle(SpanStyle(color = SYRA_LIME)) { append("   /   ") }
                        append(part.uppercase())
                    }
                },
                style = SYRA_FACTS_STYLE.copy(fontSize = 18.sp, letterSpacing = 1.8.sp),
                color = SYRA_TEXT,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SyraRatingSticker(score: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .rotate(-9f)
            .size(66.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(0f to SYRA_HOT, 1f to SYRA_LIME)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Glyphs.Star, contentDescription = "Betyg", tint = SYRA_INK, modifier = Modifier.size(13.dp))
            Text(
                score,
                style = TextStyle(fontFamily = menuDisplayFont, fontSize = 24.sp, lineHeight = 25.sp),
                color = SYRA_INK,
                maxLines = 1,
            )
        }
    }
}
