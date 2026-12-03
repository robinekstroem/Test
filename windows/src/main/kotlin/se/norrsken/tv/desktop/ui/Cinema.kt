package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotateRad
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/*
 * Bion: när menyn har Premiär klär sig filmernas och seriernas sidor som en
 * biosalong, så att hela appen hänger ihop. Projektorns ljuskägla med
 * dammkorn som glittrar i ljuset över bilden överst, rök från scenen nedtill,
 * omslaget man står på i rött krom med en ljusglimt, ridån som glider isär
 * när man öppnar en film eller serie, titeln i Jost och Spela i rött. Väljs
 * ett annat utseende för menyn blir allt som vanligt.
 *
 * Allt rör sig i egna lager och läses först när det ritas; det som bara ska
 * synas en gång (svepet, ridån) slutar rita när det är klart. Projektorn
 * står still medan något spelas.
 */

/** Premiär är valt för menyn: sidorna klär sig som en biosalong. */
@Composable
internal fun cinemaOn(): Boolean = LocalMenuStyle.current == MenuStyle.PREMIERE

/** Projektorns ljus: varmt vitt. */
private val BEAM = Color(0xFFFFF1E4)
private val MOTE = Color(0xFFFFE6E6)

/** Ridåns sammet: djupt rött i vecken, ljusare där ljuset faller. */
private val DRAPE_DARK = Color(0xFF2E0005)
private val DRAPE_RED = Color(0xFF8C0812)
private val DRAPE_LIGHT = Color(0xFFD42234)

/** Spela och andra huvudknappar: rött krom. */
internal val CINEMA_BUTTON: Brush = Brush.verticalGradient(
    0f to Color(0xFFFF4A4A),
    0.45f to PREMIERE_RED,
    1f to Color(0xFF9A000E),
)

/** Titeln på film- och seriesidan när loggan saknas: Jost, med ett rött sken. */
internal fun cinemaTitleStyle(base: TextStyle): TextStyle = base.copy(
    fontFamily = premiereFont,
    fontWeight = FontWeight.SemiBold,
    letterSpacing = 1.2.sp,
    shadow = Shadow(PREMIERE_HOT.copy(alpha = 0.75f), Offset.Zero, 26f),
)

// --- Projektorn -----------------------------------------------------------------------------

/** Ett dammkorn: plats (0–1), fart per sekund (andel av ytan), storlek och när det glimmar. */
private class DustMote(val x: Float, val y: Float, val vx: Float, val vy: Float, val size: Float, val glint: Float)

private val MOTES: List<DustMote> = Random(1907).let { random ->
    List(30) {
        DustMote(
            x = random.nextFloat(),
            y = random.nextFloat(),
            vx = (random.nextFloat() - 0.35f) * 0.014f,
            vy = (random.nextFloat() - 0.62f) * 0.012f,
            size = 0.7f + random.nextFloat() * 1.3f,
            glint = random.nextFloat() * TAU,
        )
    }
}

/** Ljuskäglans lager, smalast och starkast först: tillsammans en mjuk kant. */
private val BEAM_LAYERS = floatArrayOf(0.045f, 0.075f, 0.11f, 0.15f, 0.2f)

/**
 * Projektorns ljuskägla snett uppifrån vänster in över bilden, med dammkorn
 * som driver sakta och glittrar till där ljuset faller. Ljuset fladdrar
 * knappt, som från en filmprojektor. [running]: står still annars.
 */
@Composable
internal fun ProjectorBeam(running: Boolean, modifier: Modifier = Modifier) {
    // Trettio gånger i sekunden räcker för damm som driver.
    val seconds = rememberSeconds(running, fps = 30)
    Spacer(
        modifier
            .fillMaxSize()
            .graphicsLayer()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val source = Offset(w * 0.02f, -h * 0.18f)
                val target = Offset(w * 0.7f, h * 0.66f)
                val angle = atan2(target.y - source.y, target.x - source.x)
                val length = (target - source).getDistance() * 1.3f
                val cones = BEAM_LAYERS.map { spread ->
                    Path().apply {
                        moveTo(source.x, source.y)
                        lineTo(source.x + length, source.y - length * spread)
                        lineTo(source.x + length, source.y + length * spread)
                        close()
                    }
                }
                val light = Brush.horizontalGradient(
                    0f to BEAM.copy(alpha = 0.05f),
                    0.55f to BEAM.copy(alpha = 0.022f),
                    1f to Color.Transparent,
                    startX = source.x,
                    endX = source.x + length,
                )
                val cosA = cos(angle)
                val sinA = sin(angle)
                val dot = 1.dp.toPx()
                onDrawBehind {
                    val t = seconds.floatValue
                    val flicker = 0.9f + 0.05f * sin(t * 9.1f) * sin(t * 2.3f) + 0.05f * sin(t * 23.7f)
                    rotateRad(angle, pivot = source) {
                        for (cone in cones) drawPath(cone, light, alpha = flicker)
                    }
                    for (mote in MOTES) {
                        val x = frac(mote.x + mote.vx * t) * w
                        val y = frac(mote.y + mote.vy * t + 0.015f * sin(t * 0.6f + mote.glint)) * h
                        // Hur långt in i ljuset: avståndet från strålens mitt mot hur bred den är där.
                        val px = x - source.x
                        val py = y - source.y
                        val along = px * cosA + py * sinA
                        val across = abs(-px * sinA + py * cosA)
                        val lit = if (along <= 0f) 0f else (1f - across / (along * 0.2f)).coerceIn(0f, 1f)
                        val glint = 0.5f + 0.5f * sin(t * 1.6f + mote.glint * 3f)
                        val alpha = ((0.08f + 0.85f * lit) * (0.5f + 0.5f * glint) * flicker).coerceIn(0f, 1f)
                        val radius = mote.size * dot * (1f + 0.6f * lit)
                        val at = Offset(x, y)
                        drawCircle(MOTE, radius = radius * 2.6f, center = at, alpha = alpha * 0.22f)
                        drawCircle(MOTE, radius = radius, center = at, alpha = alpha)
                    }
                }
            },
    )
}

private fun frac(v: Float): Float = v - floor(v)

// --- Scenens rök -------------------------------------------------------------------------------

/**
 * Röken från scenen nedtill, som i Premiär-menyn: rött till höger, violett i
 * mitten och blått i vänstra hörnet. Står still och kostar inget.
 */
internal fun DrawScope.drawCinemaHaze(strength: Float = 1f) {
    val w = size.width
    val h = size.height
    drawRect(
        Brush.radialGradient(listOf(PREMIERE_HOT.copy(alpha = 0.3f * strength), Color.Transparent), center = Offset(w * 0.96f, h * 1.02f), radius = maxOf(w, h) * 0.55f),
    )
    drawRect(
        Brush.radialGradient(listOf(Color(0xFF96208C).copy(alpha = 0.16f * strength), Color.Transparent), center = Offset(w * 0.5f, h * 1.08f), radius = w * 0.55f),
    )
    drawRect(
        Brush.radialGradient(listOf(Color(0xFF1C48FF).copy(alpha = 0.3f * strength), Color.Transparent), center = Offset(0f, h * 1.02f), radius = maxOf(w, h) * 0.42f),
    )
}

/** Scenens rök bakom en hel sida. */
@Composable
internal fun CinemaHaze(modifier: Modifier = Modifier, strength: Float = 1f) {
    Spacer(modifier.fillMaxSize().drawBehind { drawCinemaHaze(strength) })
}

// --- Omslaget man står på --------------------------------------------------------------------

/** Ljussvepet över omslaget man står på; går en gång när det blir markerat. */
@Stable
internal class ChromeShine {
    internal val sweep = Animatable(0f)
}

@Composable
internal fun rememberChromeShine(active: Boolean): ChromeShine {
    val shine = remember { ChromeShine() }
    androidx.compose.runtime.LaunchedEffect(active) {
        shine.sweep.snapTo(0f)
        if (active) shine.sweep.animateTo(1f, tween(CHROME_SWEEP_MS, easing = FastOutSlowInEasing))
    }
    return shine
}

/**
 * Ramen i rött krom och ljussvepet, innanför kortet (läggs efter clip).
 * Ramen står still; svepet ritas bara medan det går.
 */
internal fun Modifier.chromeFrame(shine: ChromeShine, width: Dp, shape: Shape): Modifier = drawWithContent {
    drawContent()
    val w = size.width
    val h = size.height
    val p = shine.sweep.value
    if (p > 0f && p < 1f) {
        val middle = Offset(-0.3f * w + p * 1.6f * w, -0.3f * h + p * 1.6f * h)
        val reach = Offset(w * 0.16f, h * 0.16f)
        drawRect(
            Brush.linearGradient(
                0f to Color.Transparent,
                0.5f to PREMIERE_PINK.copy(alpha = 0.42f),
                1f to Color.Transparent,
                start = middle - reach,
                end = middle + reach,
            ),
        )
    }
    drawOutline(
        shape.createOutline(size, layoutDirection, this),
        Brush.linearGradient(PREMIERE_RIM_COLORS, start = Offset.Zero, end = Offset(w, h)),
        // Halva strecket hamnar utanför kortet och klipps bort.
        style = Stroke(width.toPx() * 2f),
    )
}

/** Stjärnglimten i omslagets övre hörn medan svepet går, ut över kanten (läggs före clip). */
internal fun Modifier.chromeGlint(shine: ChromeShine): Modifier = drawWithContent {
    drawContent()
    val p = shine.sweep.value
    if (p <= 0f || p >= 1f) return@drawWithContent
    drawFlare(Offset(size.width - 7.dp.toPx(), 7.dp.toPx()), size.width * 0.95f, sin(p * PI.toFloat()))
}

private const val CHROME_SWEEP_MS = 900

// --- Ridån ----------------------------------------------------------------------------------------

/**
 * Ridån som glider isär när film- eller seriesidan visas: två sammetsridåer
 * som samlas i veck mot sidorna medan de drar sig undan, kappan upptill som
 * lyfts sist, och ljuset från scenen som slår ut i mitten. Ritas inte alls
 * när den är öppen.
 */
@Composable
internal fun CurtainReveal(modifier: Modifier = Modifier) {
    val open = remember { Animatable(0f) }
    val done by remember { derivedStateOf { open.value >= 1f } }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // Sidan hinner rita sin första bild bakom ridån.
        delay(CURTAIN_DELAY_MS)
        open.animateTo(1f, tween(CURTAIN_MS, easing = CURTAIN_EASING))
    }
    if (done) return
    Canvas(modifier.fillMaxSize().graphicsLayer()) { drawCurtains(open.value) }
}

private const val CURTAIN_DELAY_MS = 160L
private const val CURTAIN_MS = 1_250

/** Tungt i början, som sammet som kommer i gång, och mjukt ut mot sidorna. */
private val CURTAIN_EASING = CubicBezierEasing(0.62f, 0f, 0.22f, 1f)

/** Ridåerna vid [p] (0 stängd, 1 helt öppen). */
internal fun DrawScope.drawCurtains(p: Float) {
    val w = size.width
    val h = size.height
    val half = w / 2f
    // Ljuset från scenen slår ut i mitten när ridån just glider isär.
    val bloom = sin(p * PI.toFloat())
    if (bloom > 0.01f) {
        drawRect(
            Brush.radialGradient(
                listOf(Color(0xFFFFE2D2).copy(alpha = 0.26f * bloom), PREMIERE_HOT.copy(alpha = 0.08f * bloom), Color.Transparent),
                center = Offset(half, h * 0.46f),
                radius = w * 0.42f,
            ),
        )
    }
    // Varje ridå samlas i veck (smalare) medan den drar sig ut över kanten.
    val width = half * (1f - 0.55f * p)
    val shift = half * p
    drawDrape(left = -shift, width = width, height = h, openingRight = true, p = p)
    drawDrape(left = w - width + shift, width = width, height = h, openingRight = false, p = p)
    // Kappan upptill lyfts sist.
    val lift = ((p - 0.5f) / 0.5f).coerceIn(0f, 1f)
    val valance = h * 0.1f
    drawValance(top = -valance * 1.25f * lift * lift, height = valance, width = w)
}

/** En ridå: lodräta veck, mörkare upptill och nedtill, skugga och en ljus kant där den öppnar sig. */
private fun DrawScope.drawDrape(left: Float, width: Float, height: Float, openingRight: Boolean, p: Float) {
    if (width <= 1f || left > size.width || left + width < 0f) return
    val folds = 9
    val band = width / folds
    for (k in 0 until folds) {
        val x = left + k * band
        // Vecken gungar lite medan ridån rör sig.
        val sway = 0.08f * sin(p * PI.toFloat() * 3f + k * 1.3f)
        drawRect(
            Brush.horizontalGradient(
                0f to DRAPE_DARK,
                (0.42f + sway).coerceIn(0.1f, 0.6f) to DRAPE_RED,
                (0.6f + sway).coerceIn(0.3f, 0.85f) to DRAPE_LIGHT,
                1f to DRAPE_DARK,
                startX = x,
                endX = x + band,
            ),
            topLeft = Offset(x, 0f),
            size = Size(band + 1f, height),
        )
    }
    drawRect(
        Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.5f), 0.22f to Color.Transparent, 0.78f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.55f)),
        topLeft = Offset(left, 0f),
        size = Size(width, height),
    )
    val edge = if (openingRight) left + width else left
    val shadow = 56.dp.toPx()
    // Skuggan ut över sidan bakom.
    drawRect(
        Brush.horizontalGradient(
            listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent),
            startX = edge,
            endX = if (openingRight) edge + shadow else edge - shadow,
        ),
        topLeft = Offset(if (openingRight) edge else edge - shadow, 0f),
        size = Size(shadow, height),
    )
    // Den ljusa kanten i rött krom.
    val trim = 2.5.dp.toPx()
    drawRect(
        Brush.verticalGradient(PREMIERE_RIM_COLORS),
        topLeft = Offset(if (openingRight) edge - trim else edge, 0f),
        size = Size(trim, height),
        alpha = 0.75f,
    )
}

/** Kappan upptill: korta veck, en kromkant nedtill och en skugga under. */
private fun DrawScope.drawValance(top: Float, height: Float, width: Float) {
    if (top + height < -2f) return
    val folds = 22
    val band = width / folds
    for (k in 0 until folds) {
        val x = k * band
        drawRect(
            Brush.horizontalGradient(0f to DRAPE_DARK, 0.5f to DRAPE_LIGHT, 1f to DRAPE_DARK, startX = x, endX = x + band),
            topLeft = Offset(x, top),
            size = Size(band + 1f, height),
        )
    }
    drawRect(
        Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.45f), 1f to Color.Transparent, startY = top, endY = top + height),
        topLeft = Offset(0f, top),
        size = Size(width, height),
    )
    drawRect(
        Brush.horizontalGradient(PREMIERE_RIM_COLORS),
        topLeft = Offset(0f, top + height - 2.dp.toPx()),
        size = Size(width, 2.5.dp.toPx()),
    )
    drawRect(
        Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.5f), Color.Transparent), startY = top + height, endY = top + height + 30.dp.toPx()),
        topLeft = Offset(0f, top + height),
        size = Size(width, 30.dp.toPx()),
    )
}
