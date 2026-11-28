package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.data.adventCandlesLit
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Hur brasan visas: bakom sidorna, dämpad, eller i helskärm. */
internal enum class FireLook { BACKDROP, FULL }

/**
 * Brasan: en riktig film av en brasa ([FireVideo], hämtad en gång), med
 * julpyntet framför — adventsljusstaken tänd efter datumet, suddiga
 * julgransljus och snöfall — när det är valt. Bilden ur filmen syns medan
 * den hämtas. Bakom sidorna ([FireLook.BACKDROP]) är den mörkare, så att
 * texten syns, och tyst om inget annat valts; i helskärm med klockan.
 * [video] false: bara bilden, när filmen spelas någon annanstans.
 */
@Composable
internal fun FireScene(state: AppState, look: FireLook, modifier: Modifier = Modifier, video: Boolean = true) {
    val film = state.fireFilm
    LaunchedEffect(film) { state.ensureFire() }
    val settings = state.fire
    val file = state.fireFile
    val pynt = settings.snow || settings.lights || settings.advent
    // Pyntets tid: varje bild i helskärm, var annan bakom sidorna (som omslagsväggen).
    val time = if (pynt) rememberFireTime(if (look == FireLook.FULL) 0L else BACKDROP_FRAME_MS) else null
    Box(modifier.fillMaxSize().background(FIRE_BLACK)) {
        Artwork(candidates = listOf(film.stillUrl), modifier = Modifier.fillMaxSize(), maxSide = 1920)
        if (file != null && video) {
            val volume = if (look == FireLook.BACKDROP && !settings.backdropSound) 0f else settings.volume / 100f
            FireVideo(file, volume, Modifier.fillMaxSize())
        }
        // Mörkare ut mot kanterna: blicken dras till elden.
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.radialGradient(
                        0.45f to Color.Transparent,
                        1f to Color.Black.copy(alpha = 0.55f),
                        center = Offset(size.width / 2f, size.height * 0.56f),
                        radius = max(size.width, size.height) * 0.72f,
                    ),
                )
            },
        )
        if (time != null) {
            if (settings.lights) Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind { drawTreeLights(time.value) })
            if (settings.advent) {
                val lit = adventCandlesLit(state.fireToday())
                Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind { drawAdventCandles(lit, time.value) })
            }
            if (settings.snow) Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind { drawSnow(time.value) })
        }
        if (look == FireLook.BACKDROP) {
            // Sidorna ovanpå behöver lugn bakgrund: mörkare, mest upptill där rubrikerna står.
            Spacer(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to BACKDROP_DIM_TOP, 0.55f to BACKDROP_DIM, 1f to BACKDROP_DIM_BOTTOM),
                ),
            )
        } else {
            if (settings.clock) FireClock(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 52.dp))
            FireStatus(state, Modifier.align(Alignment.BottomStart).padding(start = 48.dp, bottom = 36.dp))
        }
    }
}

/**
 * Brasan i helskärm, tänd från menyn (Brasa) eller Inställningar. Tonas fram
 * och bort; en tangent eller ett klick släcker den (se AppRoot).
 */
@Composable
internal fun FireOverlay(state: AppState) {
    FireScene(
        state,
        FireLook.FULL,
        Modifier.pointerInput(Unit) { detectTapGestures { state.putOutFire() } },
    )
}

/**
 * Skärmsläckaren med brasan i stället för omslagsväggen: tonas fram över
 * sidan, och när den täcker allt slutar sidan bakom att ritas. En knapp
 * tonar bort den igen, och gör inget annat.
 */
@Composable
internal fun FireSaver(state: AppState, saver: SaverControl) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val quietSince = state.lastInputAt
        fun awake() = saver.wake || state.lastInputAt != quietSince
        try {
            val fadeIn = launch { shown.animateTo(1f, tween(SAVER_FIRE_IN_MS)) }
            while (fadeIn.isActive && !awake()) delay(50)
            if (!awake()) {
                saver.covering = true
                while (!awake() && state.appVisible) delay(50)
            }
            fadeIn.cancel()
            saver.covering = false
            if (state.appVisible) shown.animateTo(0f, tween(SAVER_FIRE_OUT_MS))
        } finally {
            saver.stop()
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
        FireScene(state, FireLook.FULL)
    }
}

/** Klockan i hörnet: tiden stort och tunt, dagen under. */
@Composable
private fun FireClock(modifier: Modifier) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000L - System.currentTimeMillis() % 1_000L)
        }
    }
    val shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 12f)
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            now.format(CLOCK_FORMAT),
            style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Light, fontSize = 84.sp, shadow = shadow),
            color = Color.White.copy(alpha = 0.9f),
        )
        Text(
            now.format(DAY_FORMAT).replaceFirstChar { it.uppercase(SWEDISH_LOCALE) },
            style = MaterialTheme.typography.titleMedium.copy(shadow = shadow),
            color = Color.White.copy(alpha = 0.75f),
        )
    }
}

/** Medan filmen hämtas: hur långt den kommit. Gick det inte, varför. */
@Composable
private fun FireStatus(state: AppState, modifier: Modifier) {
    val progress = state.fireProgress
    val text = when {
        state.fireFile != null -> null
        state.fireError != null -> state.fireError
        progress != null -> "Brasan hämtas … ${(progress * 100).toInt()} %"
        else -> null
    }
    if (text != null) {
        Text(
            text,
            modifier = modifier,
            style = MaterialTheme.typography.bodyLarge.copy(shadow = Shadow(Color.Black, Offset(0f, 1f), 8f)),
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

/** Tiden för pyntet i millisekunder, en gång per bild — eller högst var [stepMs]. */
@Composable
private fun rememberFireTime(stepMs: Long): State<Long> {
    val time = remember { mutableLongStateOf(0L) }
    LaunchedEffect(stepMs) {
        val start = withFrameMillis { it }
        var last = start
        while (true) {
            withFrameMillis { now ->
                if (now - last >= stepMs) {
                    time.longValue = now - start
                    last = now
                }
            }
        }
    }
    return time
}

// --- Julgransljusen ----------------------------------------------------------------

/** Ett suddigt ljus: plats (andel av bredd och höjd), storlek (andel av höjden), färg och blinkande. */
private class FireBokeh(val x: Float, val y: Float, val radius: Float, val color: Color, val period: Float, val phase: Float, val base: Float)

/**
 * Ljusen hänger i en båge längs överkanten och ner längs sidorna, ur fokus
 * som om de satt närmast kameran. Mest varmvita och gula, några röda,
 * gröna och blå.
 */
private val BOKEH: List<FireBokeh> = Random(11).let { random ->
    val colors = listOf(
        Color(0xFFFFE2B0), Color(0xFFFFE2B0), Color(0xFFFFE2B0), Color(0xFFFFC46B), Color(0xFFFFC46B),
        Color(0xFFFF6A55), Color(0xFF7FE0A0), Color(0xFF8FB8FF),
    )
    List(34) { i ->
        val along = i / 33f
        // Bågen: tre slingor som hänger ner mellan fästena.
        val x = (along * 1.08f - 0.04f) + (random.nextFloat() - 0.5f) * 0.03f
        val sag = sin(along * 3f * PI.toFloat()).let { it * it }
        val y = 0.035f + sag * 0.11f + (random.nextFloat() - 0.5f) * 0.035f
        FireBokeh(
            x = x,
            y = y,
            radius = 0.022f + random.nextFloat() * 0.03f,
            color = colors[random.nextInt(colors.size)],
            period = 2.6f + random.nextFloat() * 4f,
            phase = random.nextFloat() * 2f * PI.toFloat(),
            base = 0.42f + random.nextFloat() * 0.3f,
        )
    }
}

private fun DrawScope.drawTreeLights(timeMs: Long) {
    val t = timeMs / 1_000f
    for (b in BOKEH) {
        val twinkle = 0.62f + 0.38f * sin(t * 2f * PI.toFloat() / b.period + b.phase)
        val alpha = (b.base * twinkle).coerceIn(0f, 1f)
        val r = b.radius * size.height
        val center = Offset(b.x * size.width + sin(t * 0.4f + b.phase) * r * 0.08f, b.y * size.height)
        drawCircle(
            Brush.radialGradient(
                0f to b.color.copy(alpha = alpha),
                0.55f to b.color.copy(alpha = alpha * 0.7f),
                0.85f to b.color.copy(alpha = alpha * 0.25f),
                1f to Color.Transparent,
                center = center,
                radius = r,
            ),
            radius = r,
            center = center,
        )
    }
}

// --- Snön -----------------------------------------------------------------------------

/** En snöflinga: startplats, fart (höjder per sekund), storlek (andel av höjden) och svaj. */
private class FireFlake(val x: Float, val y: Float, val speed: Float, val size: Float, val sway: Float, val phase: Float, val near: Boolean)

/** Tre lager: små och långsamma långt bort, större och snabbare nära, och några stora och suddiga närmast. */
private val FLAKES: List<FireFlake> = Random(5).let { random ->
    List(150) { i ->
        val layer = when {
            i < 70 -> 0
            i < 130 -> 1
            else -> 2
        }
        FireFlake(
            x = random.nextFloat(),
            y = random.nextFloat(),
            speed = floatArrayOf(0.028f, 0.05f, 0.085f)[layer] * (0.8f + random.nextFloat() * 0.4f),
            size = floatArrayOf(0.0016f, 0.0028f, 0.0065f)[layer] * (0.7f + random.nextFloat() * 0.6f),
            sway = floatArrayOf(0.006f, 0.01f, 0.018f)[layer] * (0.5f + random.nextFloat()),
            phase = random.nextFloat() * 2f * PI.toFloat(),
            near = layer == 2,
        )
    }
}

private fun DrawScope.drawSnow(timeMs: Long) {
    val t = timeMs / 1_000f
    val h = size.height
    for (f in FLAKES) {
        val y = ((f.y + t * f.speed) % 1.1f) - 0.05f
        val x = f.x * size.width + sin(t * 0.7f + f.phase) * f.sway * h
        val r = f.size * h
        val center = Offset(x, y * h)
        if (f.near) {
            // Närmast: mjuk i kanten, som ur fokus.
            drawCircle(Color.White.copy(alpha = 0.16f), radius = r * 1.6f, center = center)
            drawCircle(Color.White.copy(alpha = 0.32f), radius = r, center = center)
        } else {
            drawCircle(Color.White.copy(alpha = if (f.size < 0.002f) 0.55f else 0.75f), radius = r, center = center)
        }
    }
}

// --- Adventsljusen ------------------------------------------------------------------

/**
 * Adventsljusstaken framför brasan: en låg stake av mörkt trä med fyra vita
 * ljus. [lit] tänds från vänster; ljusen som brunnit flest söndagar är
 * kortast, som på riktigt. Lågorna fladdrar och lyser upp ljusen och staken.
 */
private fun DrawScope.drawAdventCandles(lit: Int, timeMs: Long) {
    val t = timeMs / 1_000f
    val width = min(size.width * 0.4f, size.height * 0.74f)
    val u = width / 100f
    val left = (size.width - width) / 2f
    val bottom = size.height - size.height * 0.035f
    fun px(x: Float) = left + x * u
    fun py(y: Float) = bottom - (60f - y) * u
    // Varmt sken på staken från lågorna.
    if (lit > 0) {
        drawOval(
            Brush.radialGradient(
                0f to Color(0xFFFFB45A).copy(alpha = 0.16f + 0.03f * lit),
                1f to Color.Transparent,
                center = Offset(px(50f), py(46f)),
                radius = 62f * u,
            ),
            topLeft = Offset(px(-12f), py(14f)),
            size = Size(124f * u, 64f * u),
        )
    }
    // Staken: en låg list av mörkt trä, ljusare överkant.
    val base = Path().apply {
        addRoundRect(
            androidx.compose.ui.geometry.RoundRect(
                left = px(2f), top = py(49f), right = px(98f), bottom = py(59f),
                radiusX = 3f * u, radiusY = 3f * u,
            ),
        )
    }
    drawPath(base, Brush.verticalGradient(listOf(WOOD_TOP, WOOD, WOOD_DARK), startY = py(49f), endY = py(59f)))
    drawRect(WOOD_EDGE, topLeft = Offset(px(3f), py(49f)), size = Size(94f * u, 0.9f * u))
    for (i in 0 until 4) {
        val cx = 16f + i * 22.67f
        val burned = max(0, lit - i)
        val height = 40f - burned * 6.5f
        val top = 49f - 4f - height
        // Ljushållaren: en liten mässingskopp.
        drawRect(
            Brush.horizontalGradient(listOf(BRASS_DARK, BRASS, BRASS_DARK), startX = px(cx - 6f), endX = px(cx + 6f)),
            topLeft = Offset(px(cx - 6f), py(45f)),
            size = Size(12f * u, 4.2f * u),
        )
        // Ljuset: vitt, rundat som en cylinder, skuggat i kanterna.
        drawRect(
            Brush.horizontalGradient(
                0f to WAX_SHADE, 0.3f to WAX, 0.42f to WAX_LIGHT, 0.75f to WAX, 1f to WAX_SHADE,
                startX = px(cx - 4.4f), endX = px(cx + 4.4f),
            ),
            topLeft = Offset(px(cx - 4.4f), py(top)),
            size = Size(8.8f * u, (45f - top) * u),
        )
        drawOval(WAX_TOP, topLeft = Offset(px(cx - 4.4f), py(top - 1.1f)), size = Size(8.8f * u, 2.2f * u))
        // Veken.
        drawRect(WICK, topLeft = Offset(px(cx - 0.35f), py(top - 2.6f)), size = Size(0.7f * u, 2.2f * u))
        if (i < lit) drawFlame(Offset(px(cx), py(top - 2.4f)), u, t, i)
    }
}

/** En låga: droppformad, vit-gul kärna och orange kant, som fladdrar. Glöden runt omkring. */
private fun DrawScope.drawFlame(wick: Offset, u: Float, t: Float, seed: Int) {
    val s = seed * 1.7f
    val flicker = 1f + 0.07f * sin(t * 9.1f + s) + 0.05f * sin(t * 13.7f + s * 2f) + 0.03f * sin(t * 23.3f + s * 3f)
    val sway = (0.5f * sin(t * 2.3f + s) + 0.25f * sin(t * 5.9f + s * 1.3f)) * u
    val h = 13f * u * flicker
    val w = 3.6f * u * (2f - flicker) * 0.95f
    // Glöden.
    drawCircle(
        Brush.radialGradient(
            0f to Color(0xFFFFC56B).copy(alpha = 0.32f * flicker),
            0.4f to Color(0xFFFF9A3C).copy(alpha = 0.1f),
            1f to Color.Transparent,
            center = Offset(wick.x, wick.y - h * 0.45f),
            radius = 26f * u,
        ),
        radius = 26f * u,
        center = Offset(wick.x, wick.y - h * 0.45f),
    )
    val tip = Offset(wick.x + sway, wick.y - h)
    val flame = Path().apply {
        moveTo(wick.x, wick.y + 0.6f * u)
        cubicTo(wick.x - w * 1.15f, wick.y - h * 0.08f, wick.x - w * 0.9f, wick.y - h * 0.55f, tip.x, tip.y)
        cubicTo(wick.x + w * 0.9f, wick.y - h * 0.55f, wick.x + w * 1.15f, wick.y - h * 0.08f, wick.x, wick.y + 0.6f * u)
        close()
    }
    drawPath(
        flame,
        Brush.radialGradient(
            0f to Color(0xFFFFFBEA),
            0.35f to Color(0xFFFFE08A),
            0.7f to Color(0xFFFFA234),
            1f to Color(0xFFFF6A1A).copy(alpha = 0.6f),
            center = Offset(wick.x, wick.y - h * 0.28f),
            radius = h * 0.75f,
        ),
    )
    // Den blå foten närmast veken.
    drawCircle(Color(0xFF5B8CFF).copy(alpha = 0.28f), radius = w * 0.45f, center = Offset(wick.x, wick.y - 0.2f * u))
}

private val FIRE_BLACK = Color(0xFF0B0604)
private val BACKDROP_DIM_TOP = Color.Black.copy(alpha = 0.62f)
private val BACKDROP_DIM = Color.Black.copy(alpha = 0.5f)
private val BACKDROP_DIM_BOTTOM = Color.Black.copy(alpha = 0.42f)
private val WOOD_TOP = Color(0xFF5A3420)
private val WOOD = Color(0xFF3A2014)
private val WOOD_DARK = Color(0xFF1C0E08)
private val WOOD_EDGE = Color(0xFF8A5A3A).copy(alpha = 0.55f)
private val BRASS = Color(0xFFD9A84E)
private val BRASS_DARK = Color(0xFF6E4C1C)
private val WAX = Color(0xFFF1E6D2)
private val WAX_LIGHT = Color(0xFFFFF8EC)
private val WAX_SHADE = Color(0xFFB9A88E)
private val WAX_TOP = Color(0xFFFFF1D6)
private val WICK = Color(0xFF2A1A12)

private val SWEDISH_LOCALE: Locale = Locale.forLanguageTag("sv-SE")
private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", SWEDISH_LOCALE)
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", SWEDISH_LOCALE)

/** Bakom sidorna rör sig pyntet med högst trettio bilder i sekunden, som omslagsväggen. */
private const val BACKDROP_FRAME_MS = 33L
/** Skärmsläckaren: brasan tonas fram långsamt och bort fort. */
private const val SAVER_FIRE_IN_MS = 1_600
private const val SAVER_FIRE_OUT_MS = 500
