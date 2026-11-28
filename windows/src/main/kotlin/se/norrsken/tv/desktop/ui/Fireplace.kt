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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.data.FireSettings
import se.norrsken.tv.desktop.data.adventCandlesLit
import se.norrsken.tv.desktop.platform.WindowsIntegration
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
    // Bakom sidorna bara det pynt som valts för det: inget, bara snön (som stör minst) eller allt.
    val decor = if (look == FireLook.FULL) FireSettings.DECOR_ALL else settings.backdropDecor
    val snow = settings.snow && decor != FireSettings.DECOR_NONE
    val lights = settings.lights && decor == FireSettings.DECOR_ALL
    val advent = settings.advent && decor == FireSettings.DECOR_ALL
    val pynt = snow || lights || advent
    // Pyntets tid: varje bild i helskärm, var annan bakom sidorna (som omslagsväggen).
    val time = if (pynt) rememberFireTime(if (look == FireLook.FULL) 0L else BACKDROP_FRAME_MS) else null
    if (look == FireLook.FULL) {
        // I helskärm (tänd eller som skärmsläckare) får tv:n varken somna eller visa sin
        // egen skärmsläckare — i högst fyra timmar, sedan sköter den det som vanligt.
        LaunchedEffect(Unit) {
            val until = System.currentTimeMillis() + FIRE_AWAKE_MAX_MS
            try {
                while (System.currentTimeMillis() < until) {
                    WindowsIntegration.keepAwake(true)
                    delay(FIRE_AWAKE_CHECK_MS)
                }
            } finally {
                if (state.nowPlaying == null) WindowsIntegration.keepAwake(false)
            }
        }
    }
    Box(modifier.fillMaxSize().background(FIRE_BLACK)) {
        Artwork(candidates = listOf(film.stillUrl), modifier = Modifier.fillMaxSize(), maxSide = 1920)
        // Filmen spelas bara medan appen syns: inte i bakgrunden bakom Spotify eller hemskärmen.
        if (file != null && video && state.appVisible) {
            val volume = if (look == FireLook.BACKDROP && !settings.backdropSound) 0f else settings.volume / 100f
            // Eget lager: en ny bild i filmen ritar inte om resten av brasan.
            FireVideo(file, volume, Modifier.fillMaxSize().graphicsLayer())
        }
        // Mörkare ut mot kanterna: blicken dras till elden.
        Spacer(
            Modifier.fillMaxSize().drawWithCache {
                val vignette = Brush.radialGradient(
                    0.5f to Color.Transparent,
                    1f to Color.Black.copy(alpha = 0.42f),
                    center = Offset(size.width / 2f, size.height * 0.56f),
                    radius = max(size.width, size.height) * 0.72f,
                )
                onDrawBehind { drawRect(vignette) }
            },
        )
        if (time != null) {
            if (lights) Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind { drawTreeLights(time.value) })
            if (advent) {
                val lit = adventCandlesLit(state.fireToday())
                Spacer(
                    Modifier.fillMaxSize().graphicsLayer().drawWithCache {
                        val candles = AdventCandles(size, lit)
                        onDrawBehind { with(candles) { draw(time.value / 1_000f) } }
                    },
                )
            }
            if (snow) Spacer(Modifier.fillMaxSize().graphicsLayer().drawBehind { drawSnow(time.value) })
        }
        if (look == FireLook.BACKDROP) {
            // Sidorna ovanpå behöver lugn bakgrund: mörkare, mest upptill där rubrikerna står.
            Spacer(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to BACKDROP_DIM_TOP, 0.55f to BACKDROP_DIM, 1f to BACKDROP_DIM_BOTTOM),
                ),
            )
        } else {
            if (settings.clock) {
                // Ett mjukt mörker i hörnet bakom klockan: den syns också över de ljusaste lågorna.
                Spacer(
                    Modifier.fillMaxSize().drawWithCache {
                        val corner = Offset(size.width, 0f)
                        val shade = Brush.radialGradient(
                            0f to Color.Black.copy(alpha = CLOCK_SHADE),
                            0.55f to Color.Black.copy(alpha = CLOCK_SHADE * 0.45f),
                            1f to Color.Transparent,
                            center = corner,
                            radius = size.minDimension * 0.62f,
                        )
                        onDrawBehind { drawRect(shade) }
                    },
                )
                FireClock(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 52.dp))
            }
            FireStatus(state, Modifier.align(Alignment.BottomEnd).padding(end = 52.dp, bottom = 36.dp))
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

/**
 * Penslarna för pyntet ritas en gång, kring origo med radien [UNIT], och
 * flyttas och förstoras sedan dit de ska: inget nytt skapas för varje bild,
 * så att pyntet går lika jämnt som brasan bakom.
 */
private const val UNIT = 100f

/** Ett suddigt ljus: plats (andel av bredd och höjd), storlek (andel av höjden), färg och blinkande. */
private class FireBokeh(val x: Float, val y: Float, val radius: Float, val brush: Brush, val period: Float, val phase: Float, val base: Float)

/** Ett ljus ur fokus i en färg: ljust i mitten, mjukt mot kanten. */
private fun bokehBrush(color: Color): Brush = Brush.radialGradient(
    0f to color,
    0.55f to color.copy(alpha = 0.7f),
    0.85f to color.copy(alpha = 0.25f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = UNIT,
)

/**
 * Ljusen hänger i en båge längs överkanten och ner längs sidorna, ur fokus
 * som om de satt närmast kameran. Mest varmvita och gula, några röda,
 * gröna och blå.
 */
private val BOKEH: List<FireBokeh> = Random(11).let { random ->
    val brushes = listOf(
        Color(0xFFFFE2B0), Color(0xFFFFE2B0), Color(0xFFFFE2B0), Color(0xFFFFC46B), Color(0xFFFFC46B),
        Color(0xFFFF6A55), Color(0xFF7FE0A0), Color(0xFF8FB8FF),
    ).map { bokehBrush(it) }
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
            brush = brushes[random.nextInt(brushes.size)],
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
        drawUnit(b.brush, b.x * size.width + sin(t * 0.4f + b.phase) * r * 0.08f, b.y * size.height, r, alpha)
    }
}

/** En av pyntets penslar, flyttad till ([x], [y]) och förstorad till radien [radius]. */
private fun DrawScope.drawUnit(brush: Brush, x: Float, y: Float, radius: Float, alpha: Float = 1f) {
    withTransform({
        translate(x, y)
        scale(radius / UNIT, radius / UNIT, pivot = Offset.Zero)
    }) {
        drawCircle(brush, radius = UNIT, center = Offset.Zero, alpha = alpha)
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

/** De närmaste flingorna: ur fokus, utan kant. */
private val SOFT_FLAKE: Brush = Brush.radialGradient(
    0f to Color.White.copy(alpha = 0.5f),
    0.4f to Color.White.copy(alpha = 0.32f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = UNIT,
)

private fun DrawScope.drawSnow(timeMs: Long) {
    val t = timeMs / 1_000f
    val h = size.height
    for (f in FLAKES) {
        val y = ((f.y + t * f.speed) % 1.1f) - 0.05f
        val x = f.x * size.width + sin(t * 0.7f + f.phase) * f.sway * h
        val r = f.size * h
        if (f.near) {
            drawUnit(SOFT_FLAKE, x, y * h, r * 1.9f)
        } else {
            drawCircle(Color.White.copy(alpha = if (f.size < 0.002f) 0.55f else 0.75f), radius = r, center = Offset(x, y * h))
        }
    }
}

// --- Adventsljusen ------------------------------------------------------------------

/**
 * Adventsljusstaken på härden, till vänster om brasan: en låg stake av mörkt
 * trä med fyra vita ljus. [lit] tänds från vänster; ljusen som brunnit flest söndagar är
 * kortast, som på riktigt. Allt utom lågorna räknas ut en gång för
 * storleken ([size]); lågorna fladdrar och ritas varje bild ([draw]).
 */
private class AdventCandles(size: Size, private val lit: Int) {
    private val u = min(size.width * CANDLES_WIDTH, size.height * CANDLES_HEIGHT) / 100f
    // Till vänster på härden, så att elden mitt i bilden syns hel.
    private val left = size.width * CANDLES_LEFT
    private val bottom = size.height * 0.965f
    private fun px(x: Float) = left + x * u
    private fun py(y: Float) = bottom - (60f - y) * u

    /** Varmt sken på staken från lågorna: en tillplattad cirkel, utan kant. */
    private val glowCenter = Offset(px(50f), py(46f))
    private val glow: Brush = Brush.radialGradient(
        0f to Color(0xFFFFB45A).copy(alpha = 0.16f + 0.03f * lit),
        1f to Color.Transparent,
        center = glowCenter,
        radius = 62f * u,
    )

    /** Staken: en låg list av mörkt trä, ljusare överkant. */
    private val base = Path().apply {
        addRoundRect(RoundRect(px(2f), py(49f), px(98f), py(59f), radiusX = 3f * u, radiusY = 3f * u))
    }
    private val baseBrush = Brush.verticalGradient(listOf(WOOD_TOP, WOOD, WOOD_DARK), startY = py(49f), endY = py(59f))

    private class Candle(val x: Float, val top: Float, val brass: Brush, val wax: Brush)

    private val candles = List(4) { i ->
        val cx = 16f + i * 22.67f
        val burned = max(0, lit - i)
        val top = 49f - 4f - (40f - burned * 6.5f)
        Candle(
            x = cx,
            top = top,
            brass = Brush.horizontalGradient(listOf(BRASS_DARK, BRASS, BRASS_DARK), startX = px(cx - 6f), endX = px(cx + 6f)),
            wax = Brush.horizontalGradient(
                0f to WAX_SHADE, 0.3f to WAX, 0.42f to WAX_LIGHT, 0.75f to WAX, 1f to WAX_SHADE,
                startX = px(cx - 4.4f), endX = px(cx + 4.4f),
            ),
        )
    }

    /** Lågans form, byggd om varje bild i samma Path. */
    private val flame = Path()

    fun DrawScope.draw(t: Float) {
        if (lit > 0) {
            withTransform({ scale(1f, 0.5f, pivot = glowCenter) }) {
                drawCircle(glow, radius = 62f * u, center = glowCenter)
            }
        }
        drawPath(base, baseBrush)
        drawRect(WOOD_EDGE, topLeft = Offset(px(3f), py(49f)), size = Size(94f * u, 0.9f * u))
        candles.forEachIndexed { i, c ->
            val cx = c.x
            // Ljushållaren: en liten mässingskopp.
            drawRect(c.brass, topLeft = Offset(px(cx - 6f), py(45f)), size = Size(12f * u, 4.2f * u))
            // Ljuset: vitt, rundat som en cylinder, skuggat i kanterna.
            drawRect(c.wax, topLeft = Offset(px(cx - 4.4f), py(c.top)), size = Size(8.8f * u, (45f - c.top) * u))
            drawOval(WAX_TOP, topLeft = Offset(px(cx - 4.4f), py(c.top - 1.1f)), size = Size(8.8f * u, 2.2f * u))
            // Veken.
            drawRect(WICK, topLeft = Offset(px(cx - 0.35f), py(c.top - 2.6f)), size = Size(0.7f * u, 2.2f * u))
            if (i < lit) drawFlame(Offset(px(cx), py(c.top - 2.4f)), t, i)
        }
    }

    /**
     * En låga: droppformad, vit-gul kärna och orange kant, som fladdrar, och
     * glöden runt omkring. Ritas kring veken med lågans höjd som [UNIT].
     */
    private fun DrawScope.drawFlame(wick: Offset, t: Float, seed: Int) {
        val s = seed * 1.7f
        val flicker = 1f + 0.07f * sin(t * 9.1f + s) + 0.05f * sin(t * 13.7f + s * 2f) + 0.03f * sin(t * 23.3f + s * 3f)
        val sway = (0.5f * sin(t * 2.3f + s) + 0.25f * sin(t * 5.9f + s * 1.3f)) * u
        val h = 13f * u * flicker
        val w = 3.6f * u * (2f - flicker) * 0.95f
        // Glöden.
        drawUnit(FLAME_GLOW, wick.x, wick.y - h * 0.45f, 26f * u, alpha = flicker.coerceAtMost(1f))
        // Lågan, i lågans egna mått: höjden är UNIT, veken i origo.
        val k = UNIT / h
        val wl = w * k
        val foot = 0.6f * u * k
        flame.reset()
        flame.moveTo(0f, foot)
        flame.cubicTo(-wl * 1.15f, -UNIT * 0.08f, -wl * 0.9f, -UNIT * 0.55f, sway * k, -UNIT)
        flame.cubicTo(wl * 0.9f, -UNIT * 0.55f, wl * 1.15f, -UNIT * 0.08f, 0f, foot)
        flame.close()
        withTransform({
            translate(wick.x, wick.y)
            scale(1f / k, 1f / k, pivot = Offset.Zero)
        }) {
            drawPath(flame, FLAME_BODY)
        }
        // Den blå foten närmast veken.
        drawCircle(FLAME_FOOT, radius = w * 0.45f, center = Offset(wick.x, wick.y - 0.2f * u))
    }
}

/** Glöden kring en låga. */
private val FLAME_GLOW: Brush = Brush.radialGradient(
    0f to Color(0xFFFFC56B).copy(alpha = 0.32f),
    0.4f to Color(0xFFFF9A3C).copy(alpha = 0.1f),
    1f to Color.Transparent,
    center = Offset.Zero,
    radius = UNIT,
)

/** Lågan: vit kärna, gul, orange kant. I lågans mått (höjden UNIT, veken i origo). */
private val FLAME_BODY: Brush = Brush.radialGradient(
    0f to Color(0xFFFFFBEA),
    0.35f to Color(0xFFFFE08A),
    0.7f to Color(0xFFFFA234),
    1f to Color(0xFFFF6A1A).copy(alpha = 0.6f),
    center = Offset(0f, -UNIT * 0.28f),
    radius = UNIT * 0.75f,
)

private val FLAME_FOOT = Color(0xFF5B8CFF).copy(alpha = 0.28f)

/** Staken tar högst så här mycket av bredden, och av höjden, och står så här långt in från vänster. */
private const val CANDLES_WIDTH = 0.27f
private const val CANDLES_HEIGHT = 0.49f
private const val CANDLES_LEFT = 0.045f

private val FIRE_BLACK = Color(0xFF0B0604)
private val BACKDROP_DIM_TOP = Color.Black.copy(alpha = 0.72f)
private val BACKDROP_DIM = Color.Black.copy(alpha = 0.61f)
private val BACKDROP_DIM_BOTTOM = Color.Black.copy(alpha = 0.53f)
/** Hur mörkt det är i hörnet bakom klockan. */
private const val CLOCK_SHADE = 0.55f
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
/** Så länge brasan i helskärm håller tv:n vaken: fyra timmar, som tv:ns egen energisparfunktion. */
private const val FIRE_AWAKE_MAX_MS = 4L * 60L * 60L * 1_000L
private const val FIRE_AWAKE_CHECK_MS = 30_000L
