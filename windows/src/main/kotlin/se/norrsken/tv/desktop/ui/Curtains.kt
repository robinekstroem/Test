package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/*
 * Ridån i Premiär: röd sammet som ser verklig ut, ritad av skuggaren rida.agsl
 * (Skia i Windows, OpenGL ES på Shield) i varje bild medan den rör sig.
 *
 * På film- och seriesidorna står ridåerna samlade i kanterna och sidan står
 * mellan dem; de ritas en gång, i två smala ytor. När man öppnar en film eller
 * serie är salongen först mörk, ridån tonar fram stängd och glider sedan isär:
 * tyget samlas i veck vid framkanten och följer med den, resten hänger stilla
 * tills samlingen når fram, och nederkanten släpar efter och gungar till när
 * ridån stannar. Den slutar precis som ridåerna i kanterna, som då tar över.
 * Med ett annat utseende för menyn är sidorna som vanligt.
 */

/** Den samlade ridåns bredd nedtill, där den är bredast. Sidan flyttas in så mycket. */
@Composable
internal fun drapeWidth(): Dp = if (tvLayout) 80.dp else 56.dp

/** Hur långt ridåns skugga når in över sidan, i sidans höjder (som i rida.agsl). */
private const val SHADOW_REACH = 0.1f

/** Salongen innan ridån syns, och under ridåerna i kanterna om de inte kan ritas. */
private val THEATRE_DARK = Color(0xFF070203)

/** Så länge salongen tonas upp när ridån syns (ms): under tiden ridån står stängd. */
private const val LIGHTS_UP_MS = 320

/** Kommer ingen bild av ridån på så här länge (ingen OpenGL) står sidan fri. */
private const val START_TIMEOUT_MS = 900L

/** Så länge den som rört sig väntar på att ridåerna i kanterna ska ritas. */
private const val STRIPS_TIMEOUT_MS = 1_200L

/**
 * Ridåns rörelse, räknad en gång (samma som ridaprov.py). Framkanten upptill
 * drivs som av en motor: kommer mjukt i gång, går jämnt och bromsar mjukt.
 * Nederkanten hänger i den som en pendel: släpar efter när ridån kommer i gång,
 * går före när den bromsar och gungar sedan till ro.
 */
internal object CurtainMotion {
    /** Stängd så här länge efter första bilden (s). */
    private const val HOLD = 0.4
    private const val MOVE = 2.6
    private const val RAMP_UP = 0.9
    private const val RAMP_DOWN = 1.0
    private const val SWING_HZ = 0.7
    /** Dämpningen mot skenan (vecken som gnider mot varandra) och mot luften. */
    private const val INNER = 0.3
    private const val AIR = 0.06
    private const val RATE = 960
    /** Var fjärde steg sparas: 240 värden i sekunden. */
    private const val KEEP = 4
    private const val SECONDS = 7.0

    private val tops: FloatArray
    private val lags: FloatArray

    /** Sekunder efter första bilden då ridån har stannat och slutat gunga. */
    val doneSeconds: Float

    init {
        val dt = 1.0 / RATE
        val moveSteps = (MOVE * RATE).toInt() + 1
        val speed = DoubleArray(moveSteps) { k -> smooth(0.0, RAMP_UP, k * dt) * (1.0 - smooth(MOVE - RAMP_DOWN, MOVE, k * dt)) }
        val total = speed.sum() * dt
        val omega = 2.0 * PI * SWING_HZ
        val count = (SECONDS * RATE).toInt()
        tops = FloatArray(count / KEEP + 1)
        lags = FloatArray(count / KEEP + 1)
        var top = 0.0
        var bottom = 0.0
        var swing = 0.0
        var last = 0
        for (k in 0 until count) {
            val t = k * dt
            val j = ((t - HOLD) * RATE).toInt()
            val v = if (t >= HOLD && j in 0 until moveSteps) speed[j] / total else 0.0
            val pull = -omega * omega * (bottom - top) - 2.0 * INNER * omega * (swing - v) - 2.0 * AIR * omega * swing
            swing += pull * dt
            bottom += swing * dt
            top = if (t >= HOLD) min(top + v * dt, 1.0) else 0.0
            if (k % KEEP == 0) {
                tops[k / KEEP] = top.toFloat()
                lags[k / KEEP] = (top - bottom).toFloat()
            }
            if (abs(top - bottom) > 0.003) last = k
        }
        tops[tops.lastIndex] = 1f
        lags[lags.lastIndex] = 0f
        doneSeconds = ((last + 1) * dt).toFloat()
    }

    private fun smooth(a: Double, b: Double, x: Double): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    private fun sample(values: FloatArray, seconds: Float): Float {
        val p = (seconds * RATE / KEEP).coerceAtLeast(0f)
        val i = p.toInt()
        if (i >= values.lastIndex) return values[values.lastIndex]
        return values[i] + (values[i + 1] - values[i]) * (p - i)
    }

    /** Framkanten upptill [seconds] efter första bilden: 0 stängd, 1 samlad i kanten. */
    fun top(seconds: Float): Float = sample(tops, seconds)

    /** Hur långt efter nederkanten är, i samma mått (plus: efter). */
    fun lag(seconds: Float): Float = sample(lags, seconds)
}

/**
 * En ridå som öppnas ([opening]) eller står samlad i kanterna. Tiden börjar när
 * första bilden är ritad, i den tråd som ritar. [fixed]: förhandsbilderna, stilla där.
 */
internal class CurtainFx(val opening: Boolean, private val fixed: Float? = null) {
    @Volatile
    private var start = 0L

    @Volatile
    private var finished = !opening

    /** Första bilden ritas nu ([nanos], System.nanoTime). */
    fun begin(nanos: Long) {
        if (start == 0L) start = nanos
    }

    /** Hoppar till slutet: ridån står samlad i kanterna. */
    fun finish() {
        finished = true
    }

    private fun seconds(nanos: Long): Float = if (start == 0L) 0f else ((nanos - start).coerceAtLeast(0L) / 1e9).toFloat()

    fun open(nanos: Long): Float = fixed ?: if (finished) 1f else CurtainMotion.top(seconds(nanos))

    fun lag(nanos: Long): Float = if (fixed != null || finished) 0f else CurtainMotion.lag(seconds(nanos))

    fun done(nanos: Long): Boolean = fixed == null && (finished || (start != 0L && seconds(nanos) >= CurtainMotion.doneSeconds))
}

/** Var en yta med ridån ligger på sidan och hur bred den samlade ridån är nedtill, i bildpunkter. */
internal data class CurtainPage(val x: Float, val y: Float, val width: Float, val height: Float, val stack: Float)

/** Förhandsbilderna: ridån som öppnas står stilla här (0 stängd, 1 öppen). Null: den står öppen. */
@Volatile
internal var curtainPreviewOpen: Float? = null

/**
 * Premiär: sidan mellan ridåerna. Innehållet flyttas in och ridåerna står
 * samlade i kanterna. [opening]: salongen är mörk när sidan visas, ridån tonar
 * fram stängd och glider isär. [paused]: något spelas över sidan, ridån står
 * då genast öppen. Med ett annat utseende bara en vanlig ruta.
 */
@Composable
internal fun BetweenCurtains(
    modifier: Modifier = Modifier,
    opening: Boolean = false,
    paused: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!cinemaOn()) {
        Box(modifier, content = content)
        return
    }
    val drape = drapeWidth()
    BoxWithConstraints(modifier) {
        DrapeShadows(drape)
        Box(Modifier.fillMaxSize().padding(horizontal = drape), content = content)
        if (constraints.hasBoundedWidth && constraints.hasBoundedHeight && constraints.maxWidth > 0 && constraints.maxHeight > 0) {
            val stack = with(LocalDensity.current) { drape.toPx() }
            CurtainLayers(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), stack, opening, paused)
        }
    }
}

/** Under ridåerna i kanterna: mörkt, som om de inte kan ritas eller inte hunnit. */
@Composable
private fun BoxScope.DrapeShadows(drape: Dp) {
    Box(
        Modifier.matchParentSize().drawBehind {
            val w = drape.toPx()
            val brush = Brush.verticalGradient(0f to THEATRE_DARK, 1f to Color(0xFF1E0306))
            drawRect(brush, topLeft = Offset.Zero, size = Size(w, size.height))
            drawRect(brush, topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
        },
    )
}

@Composable
private fun BoxScope.CurtainLayers(width: Float, height: Float, stack: Float, opening: Boolean, paused: Boolean) {
    val whole = CurtainPage(0f, 0f, width, height, stack)
    // Förhandsbilderna: ridån stilla mitt i rörelsen.
    val preview = if (SceneClock.frozen && opening) curtainPreviewOpen else null
    if (preview != null) {
        val fx = remember { CurtainFx(opening = true, fixed = preview) }
        CurtainView(fx, whole, Modifier.matchParentSize(), running = false, onDrawn = {})
        return
    }
    val moving = remember { opening && !SceneClock.frozen }
    val fx = remember { CurtainFx(opening = moving) }
    // Ridån har stannat (eller får inte röra sig): ridåerna i kanterna tar över.
    var settled by remember { mutableStateOf(!moving) }
    var movingDrawn by remember { mutableStateOf(false) }
    var stripsDrawn by remember { mutableIntStateOf(0) }
    // Den som rörde sig är borta: bara ridåerna i kanterna är kvar.
    var gone by remember { mutableStateOf(!moving) }

    LaunchedEffect(paused) {
        if (paused && !settled) {
            fx.finish()
            settled = true
        }
    }
    if (moving) {
        LaunchedEffect(Unit) {
            val started = withTimeoutOrNull(START_TIMEOUT_MS) {
                while (!movingDrawn) withFrameNanos { }
                true
            }
            if (started == null) {
                fx.finish()
                settled = true
                gone = true
                return@LaunchedEffect
            }
            while (!fx.done(System.nanoTime())) withFrameNanos { }
            settled = true
        }
        LaunchedEffect(settled) {
            if (!settled || gone) return@LaunchedEffect
            withTimeoutOrNull(STRIPS_TIMEOUT_MS) {
                while (stripsDrawn < 2) withFrameNanos { }
            }
            // En bild till, så att ridåerna i kanterna säkert syns innan den andra försvinner.
            withFrameNanos { }
            gone = true
        }
    }

    if (settled) {
        val still = remember { CurtainFx(opening = false) }
        val strip = min(ceil(stack + SHADOW_REACH * height + 2f), ceil(width / 2f))
        val stripWidth = with(LocalDensity.current) { strip.toDp() }
        CurtainView(
            still,
            CurtainPage(0f, 0f, width, height, stack),
            Modifier.align(Alignment.CenterStart).width(stripWidth).fillMaxHeight(),
            running = false,
            onDrawn = { stripsDrawn++ },
        )
        CurtainView(
            still,
            CurtainPage(width - strip, 0f, width, height, stack),
            Modifier.align(Alignment.CenterEnd).width(stripWidth).fillMaxHeight(),
            running = false,
            onDrawn = { stripsDrawn++ },
        )
    }
    if (!gone) {
        CurtainView(fx, whole, Modifier.matchParentSize(), running = !settled, onDrawn = { movingDrawn = true })
    }
    if (moving) {
        // Salongen är mörk tills ridån syns, och tonas sedan upp.
        val dark = remember { Animatable(1f) }
        LaunchedEffect(movingDrawn, gone) {
            if (movingDrawn || gone) dark.animateTo(0f, tween(LIGHTS_UP_MS))
        }
        val shown by remember { derivedStateOf { dark.value > 0f } }
        if (shown) {
            Box(Modifier.matchParentSize().graphicsLayer { alpha = dark.value }.background(THEATRE_DARK))
        }
    }
}
