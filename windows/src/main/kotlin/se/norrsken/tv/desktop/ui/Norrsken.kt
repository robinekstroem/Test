package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/*
 * Norrsken: menyns och kategoriernas utseende när Norrsken är valt
 * (Inställningar → Menyns utseende). En natthimmel där norrskenet böljar
 * långsamt, stjärnor som blinkar och fjäll längst ner. Det man står på lyser
 * som ett norrskensband: ett grönt sken, en ljuspelare till vänster och ett
 * streck under namnet där färgerna flyter.
 *
 * Allt ritas med övertoningar och en enda liten bild av en mjuk stråle som
 * sträcks ut och färgas — ingen suddning — så att det går lätt även på
 * Shield. Rörelsen läses först när det ritas: bara ritningen görs om, inget
 * mäts eller byggs om.
 */

internal val AURORA_GREEN = Color(0xFF3DFFB0)
internal val AURORA_TEAL = Color(0xFF2EE6D6)
internal val AURORA_VIOLET = Color(0xFF8B6CFF)
internal val NORRSKEN_MINT = Color(0xFF9FF5D6)
internal val NORRSKEN_ICE = Color(0xFFD6E8F5)
private val NIGHT_TOP = Color(0xFF061021)
private val NIGHT = Color(0xFF03070E)
private val FELL_FAR = Color(0xFF07101D)
private val FELL_NEAR = Color(0xFF03060C)

/** Menyns utseende där kategorierna ritas: de följer menyn (Norrsken). Sätts i Shell. */
internal val LocalMenuStyle = compositionLocalOf { MenuStyle.ORIGINAL }

/** Ett varv av norrskenets rörelse. Allt annat räknas fram ur fasen, så att det går runt utan skarv. */
private const val CYCLE_MS = 26_000

/** Norrskenets fas, 0 till 1 och runt igen. Läs värdet när det ritas. */
@Composable
internal fun rememberNorrskenPhase(): State<Float> =
    rememberInfiniteTransition(label = "norrsken").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(CYCLE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "norrsken-fas",
    )

private class AuroraStar(val x: Float, val y: Float, val radius: Float, val offset: Float, val speed: Int)

/** Stjärnorna: samma himmel varje gång. */
private val AURORA_STARS: List<AuroraStar> = run {
    val random = java.util.Random(1977)
    List(44) {
        AuroraStar(
            x = random.nextFloat(),
            y = random.nextFloat() * 0.9f,
            radius = 0.5f + random.nextFloat() * 0.9f,
            offset = random.nextFloat(),
            speed = 1 + random.nextInt(3),
        )
    }
}

/** Natthimlen: mörkblå övertoning, norrskenet upp till [auroraHeight] och stjärnorna. */
internal fun DrawScope.drawNorrskenSky(phase: Float, auroraHeight: Float) {
    drawRect(Brush.verticalGradient(listOf(NIGHT_TOP, NIGHT)))
    drawAurora(phase, auroraHeight)
    drawStars(phase)
}

/**
 * Norrskenet: två draperier av mjuka strålar, ett grönt och ett violett, som
 * böljar åt sidan, blir längre och kortare och lyser upp och ner. Strålarna
 * läggs på varandra som ljus (Screen), så att de blir ljusare där de möts.
 */
internal fun DrawScope.drawAurora(phase: Float, height: Float) {
    if (height <= 0f) return
    curtain(phase, height, GREEN_TINTS, rays = 22, seed = 0f, tilt = -8f, strength = 0.7f)
    curtain(phase, height * 0.82f, VIOLET_TINTS, rays = 15, seed = 2.3f, tilt = 7f, strength = 0.5f)
}

private val GREEN_TINTS = arrayOf(ColorFilter.tint(AURORA_GREEN), ColorFilter.tint(AURORA_TEAL), ColorFilter.tint(AURORA_GREEN), ColorFilter.tint(NORRSKEN_MINT))
private val VIOLET_TINTS = arrayOf(ColorFilter.tint(AURORA_VIOLET), ColorFilter.tint(Color(0xFFB28CFF)), ColorFilter.tint(AURORA_TEAL))

private fun DrawScope.curtain(phase: Float, h: Float, tints: Array<ColorFilter>, rays: Int, seed: Float, tilt: Float, strength: Float) {
    val w = size.width
    val t = phase * TAU
    val ray = RAY
    rotate(tilt, pivot = Offset(w * 0.5f, h * 0.5f)) {
        val span = w * 1.3f
        val step = span / rays
        for (i in 0 until rays) {
            val k = i.toFloat()
            // Fasens varv går jämnt upp i alla sinus: rörelsen går runt utan skarv.
            val x = -w * 0.15f + k * step + sin(t + k * 0.55f + seed) * step * 1.5f
            val top = h * (0.04f + 0.3f * (0.5f + 0.5f * sin(2f * t + k * 1.27f + seed)))
            val bottom = h * (0.9f + 0.06f * sin(3f * t + k * 0.8f + seed))
            val glow = 0.3f + 0.7f * (0.5f + 0.5f * sin(3f * t + k * 2.1f + seed * 1.7f))
            val across = (x / w).coerceIn(0f, 1f)
            val edgeFade = 0.35f + 0.65f * sin(across * PI.toFloat()).coerceAtLeast(0f)
            val alpha = (strength * glow * edgeFade).coerceIn(0f, 1f)
            val width = step * (1.7f + 0.9f * (0.5f + 0.5f * sin(t + k * 3.3f + seed)))
            val tall = bottom - top
            if (tall <= 0f || alpha < 0.01f) continue
            withTransform({
                translate(x - width / 2f, top)
                scale(width / RAY_W, tall / RAY_H, pivot = Offset.Zero)
            }) {
                drawImage(ray, alpha = alpha, colorFilter = tints[i % tints.size], blendMode = BlendMode.Screen)
            }
        }
    }
}

private const val RAY_W = 64
private const val RAY_H = 256

/**
 * En stråle: vit, mjuk åt sidorna, ljusast nertill och tonar ut uppåt. Ritas
 * en gång; sedan sträcks den ut och färgas för varje stråle i draperiet.
 */
private val RAY: ImageBitmap by lazy {
    val image = ImageBitmap(RAY_W, RAY_H)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(RAY_W.toFloat(), RAY_H.toFloat())) {
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.35f to Color.White.copy(alpha = 0.1f),
                0.7f to Color.White.copy(alpha = 0.5f),
                0.88f to Color.White,
                0.94f to Color.White.copy(alpha = 0.65f),
                1f to Color.Transparent,
            ),
        )
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.18f to Color.White.copy(alpha = 0.07f),
                0.32f to Color.White.copy(alpha = 0.32f),
                0.42f to Color.White.copy(alpha = 0.78f),
                0.5f to Color.White,
                0.58f to Color.White.copy(alpha = 0.78f),
                0.68f to Color.White.copy(alpha = 0.32f),
                0.82f to Color.White.copy(alpha = 0.07f),
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
    image
}

/** Stjärnorna, som blinkar var i sin takt. */
private fun DrawScope.drawStars(phase: Float) {
    val w = size.width
    val h = size.height
    val unit = 1.dp.toPx()
    for (star in AURORA_STARS) {
        val twinkle = 0.25f + 0.75f * (0.5f + 0.5f * sin((phase * star.speed + star.offset) * TAU))
        drawCircle(Color.White, radius = star.radius * unit, center = Offset(star.x * w, star.y * h), alpha = 0.85f * twinkle)
    }
}

/** Fjällen längst ner: två rader toppar, den bortre med snö på kammen. */
internal class Fells(val far: Path, val ridge: Path, val near: Path)

internal fun fellsFor(size: Size): Fells {
    val w = size.width
    val h = size.height
    val farTop = h - w * 0.36f
    val farPoints = listOf(0f to 0.32f, 0.12f to 0.12f, 0.21f to 0.27f, 0.34f to 0f, 0.47f to 0.24f, 0.57f to 0.1f, 0.7f to 0.3f, 0.81f to 0.15f, 0.93f to 0.34f, 1f to 0.27f)
    val span = w * 0.34f
    val far = Path()
    val ridge = Path()
    farPoints.forEachIndexed { index, (fx, fy) ->
        val x = fx * w
        val y = farTop + fy * span
        if (index == 0) {
            far.moveTo(x, y)
            ridge.moveTo(x, y)
        } else {
            far.lineTo(x, y)
            ridge.lineTo(x, y)
        }
    }
    far.lineTo(w, h)
    far.lineTo(0f, h)
    far.close()
    val nearTop = h - w * 0.16f
    val nearPoints = listOf(0f to 0.4f, 0.17f to 0.05f, 0.32f to 0.35f, 0.48f to 0f, 0.62f to 0.32f, 0.77f to 0.12f, 1f to 0.45f)
    val near = Path()
    nearPoints.forEachIndexed { index, (fx, fy) ->
        val x = fx * w
        val y = nearTop + fy * w * 0.12f
        if (index == 0) near.moveTo(x, y) else near.lineTo(x, y)
    }
    near.lineTo(w, h)
    near.lineTo(0f, h)
    near.close()
    return Fells(far, ridge, near)
}

internal fun DrawScope.drawFells(fells: Fells) {
    drawPath(fells.far, FELL_FAR)
    drawPath(fells.ridge, Color(0xFFC8F0FF).copy(alpha = 0.22f), style = Stroke(width = 1.2.dp.toPx()))
    drawPath(fells.near, FELL_NEAR)
}

/**
 * Norrskenets färger som flyter längs en linje: grönt, turkos och violett, om
 * och om igen. [length]: hur lång en omgång färger är, i bildpunkter.
 */
internal fun auroraFlow(phase: Float, length: Float, vertical: Boolean = false): Brush {
    val shift = phase * length * 4f
    val start = if (vertical) Offset(0f, -shift) else Offset(-shift, 0f)
    val end = if (vertical) Offset(0f, length - shift) else Offset(length - shift, 0f)
    return Brush.linearGradient(
        listOf(AURORA_GREEN, AURORA_TEAL, AURORA_VIOLET, AURORA_GREEN),
        start = start,
        end = end,
        tileMode = TileMode.Repeated,
    )
}

/**
 * Skenet bakom det man står på: grönt till vänster, turkos i mitten och ut
 * mot genomskinligt, med en ljuspelare längst till vänster. [lit]: 0 till 1.
 */
internal fun DrawScope.drawNorrskenRibbon(phase: Float, top: Float, height: Float, width: Float, lit: Float, pillar: Boolean = true) {
    if (lit <= 0.001f) return
    drawRect(
        Brush.horizontalGradient(
            0f to AURORA_GREEN.copy(alpha = 0.26f),
            0.5f to AURORA_TEAL.copy(alpha = 0.13f),
            1f to AURORA_VIOLET.copy(alpha = 0f),
            startX = 0f,
            endX = width,
        ),
        topLeft = Offset(0f, top),
        size = Size(width, height),
        alpha = lit,
    )
    if (!pillar) return
    val bar = 4.dp.toPx()
    val inset = 4.dp.toPx()
    // Pelarens sken, och pelaren själv där färgerna flyter uppåt.
    drawRect(
        Brush.horizontalGradient(listOf(AURORA_GREEN.copy(alpha = 0.45f), Color.Transparent), startX = 0f, endX = bar * 5f),
        topLeft = Offset(0f, top + inset),
        size = Size(bar * 5f, height - inset * 2f),
        alpha = lit,
    )
    drawRect(
        auroraFlow(phase, height * 2.4f, vertical = true),
        topLeft = Offset(0f, top + inset),
        size = Size(bar, height - inset * 2f),
        alpha = lit,
    )
}
