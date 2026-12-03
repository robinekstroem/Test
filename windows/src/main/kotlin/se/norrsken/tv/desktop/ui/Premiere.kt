package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/*
 * Premiär: menyns och kategoriernas utseende när Premiär är valt. Som när
 * filmen börjar på bio: rök i rött från höger, violett i mitten och blått nere
 * i hörnet, ridåns veck där ljuset faller, och filmkorn. Namnen står i blankt
 * rött krom med ljusa kanter och ett rött sken runt om; en ljusglimt sveper
 * över dem och en stjärnglimt blinkar till. Klockan står i en tunn blank ring.
 *
 * Inga andras loggor: bara materialet och ljuset, och appens eget Tv-märke
 * (PremiereEmblem). Allt ritas med övertoningar och två små bilder som ritas
 * en gång (ett mjukt ljusveck och filmkornet), så att det går lätt även på
 * Shield. Rörelsen läses först när det ritas.
 */

internal val PREMIERE_RED = Color(0xFFE8141E)
internal val PREMIERE_HOT = Color(0xFFFF2A2A)
internal val PREMIERE_DEEP = Color(0xFF6A0008)
internal val PREMIERE_PINK = Color(0xFFFFC8C8)
internal val PREMIERE_ROSE = Color(0xFFFF8A8A)
private val STAGE = Color(0xFF0B0308)
private val STAGE_VIOLET = Color(0xFF96208C)
private val STAGE_BLUE = Color(0xFF1C48FF)

/** Det blanka röda kromet: ljust i överkanten, djupt rött i mitten och ljusare igen nertill. */
internal val PREMIERE_CHROME: Brush = Brush.verticalGradient(
    0f to Color(0xFFFFE0E0),
    0.16f to Color(0xFFFF6464),
    0.4f to PREMIERE_RED,
    0.64f to Color(0xFFA1000B),
    0.84f to Color(0xFFE81822),
    1f to Color(0xFFFF9E9E),
)

/** Kromet längs en linje eller en ring: vitt där ljuset slår i, rött och djupt rött emellan. */
internal val PREMIERE_RIM_COLORS = listOf(Color.White, Color(0xFFFF7070), PREMIERE_RED, PREMIERE_DEEP, PREMIERE_HOT, PREMIERE_PINK, Color.White)

private const val CYCLE_MS = 20_000

/** Premiärens fas, 0 till 1 och runt igen. Läs värdet när det ritas. */
@Composable
internal fun rememberPremierePhase(): State<Float> =
    rememberInfiniteTransition(label = "premiär").animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(CYCLE_MS, easing = LinearEasing), RepeatMode.Restart),
        label = "premiär-fas",
    )

/**
 * Scenen bakom menyn och kategorierna: rök i rött från höger, violett i mitten
 * och blått nere till vänster, ridåns ljusa och mörka veck som glider sakta,
 * mörkt upptill och nertill, och filmkorn ([grain]).
 */
internal fun DrawScope.drawPremiereStage(phase: Float, grain: Boolean = true) {
    val w = size.width
    val h = size.height
    drawRect(STAGE)
    drawRect(Brush.radialGradient(listOf(PREMIERE_HOT.copy(alpha = 0.5f), Color.Transparent), center = Offset(w * 1.08f, h * 0.36f), radius = max(w, h) * 0.62f))
    drawRect(Brush.radialGradient(listOf(STAGE_VIOLET.copy(alpha = 0.34f), Color.Transparent), center = Offset(w * 0.28f, h * 0.56f), radius = w * 0.85f))
    drawRect(Brush.radialGradient(listOf(STAGE_BLUE.copy(alpha = 0.72f), Color.Transparent), center = Offset(0f, h), radius = w * 0.78f))
    drawFolds(phase)
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.5f),
            0.22f to Color.Transparent,
            0.8f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.35f),
        ),
    )
    if (grain) drawRect(GRAIN_BRUSH, alpha = 0.07f)
}

private val FOLD_LIGHT = ColorFilter.tint(PREMIERE_HOT)
private val FOLD_DARK = ColorFilter.tint(Color.Black)

/** Ridåns veck: mjuka ljusa och mörka band uppifrån och ner, som glider sakta åt sidan. */
private fun DrawScope.drawFolds(phase: Float) {
    val w = size.width
    val h = size.height
    val t = phase * TAU
    val band = BAND
    val folds = 7
    val step = w * 1.2f / folds
    for (i in 0 until folds) {
        val k = i.toFloat()
        val x = -w * 0.1f + (k + 0.5f) * step + sin(t + k * 1.9f) * step * 0.45f
        val width = step * (0.7f + 0.4f * (0.5f + 0.5f * sin(2f * t + k * 2.7f)))
        val light = 0.1f + 0.14f * (0.5f + 0.5f * sin(t + k * 1.3f))
        drawBand(band, x - width / 2f, 0f, width, h, light, FOLD_LIGHT, BlendMode.Screen)
        val shadowX = x + step * 0.5f
        drawBand(band, shadowX - width * 0.45f, 0f, width * 0.9f, h, 0.34f, FOLD_DARK, BlendMode.SrcOver)
    }
}

private fun DrawScope.drawBand(band: ImageBitmap, left: Float, top: Float, width: Float, height: Float, alpha: Float, tint: ColorFilter, blend: BlendMode) {
    withTransform({
        translate(left, top)
        scale(width / BAND_W, height / BAND_H, pivot = Offset.Zero)
    }) {
        drawImage(band, alpha = alpha, colorFilter = tint, blendMode = blend)
    }
}

private const val BAND_W = 32
private const val BAND_H = 128

/** Ett veck: vitt, mjukt åt sidorna och tonar ut upptill och nertill. Ritas en gång. */
private val BAND: ImageBitmap by lazy {
    val image = ImageBitmap(BAND_W, BAND_H)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(BAND_W.toFloat(), BAND_H.toFloat())) {
        drawRect(
            Brush.verticalGradient(
                0f to Color.Transparent,
                0.18f to Color.White,
                0.78f to Color.White,
                1f to Color.Transparent,
            ),
        )
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.25f to Color.White.copy(alpha = 0.3f),
                0.5f to Color.White,
                0.75f to Color.White.copy(alpha = 0.3f),
                1f to Color.Transparent,
            ),
            blendMode = BlendMode.DstIn,
        )
    }
    image
}

private const val GRAIN_SIZE = 128

/** Filmkornet: ljusa och mörka prickar, upprepade över hela ytan. Ritas en gång. */
private val GRAIN_BRUSH: Brush by lazy {
    val image = ImageBitmap(GRAIN_SIZE, GRAIN_SIZE)
    val random = java.util.Random(35)
    CanvasDrawScope().draw(Density(1f), LayoutDirection.Ltr, Canvas(image), Size(GRAIN_SIZE.toFloat(), GRAIN_SIZE.toFloat())) {
        repeat(3600) {
            drawRect(
                if (random.nextBoolean()) Color.White else Color.Black,
                topLeft = Offset(random.nextInt(GRAIN_SIZE).toFloat(), random.nextInt(GRAIN_SIZE).toFloat()),
                size = Size(1f, 1f),
                alpha = 0.3f + random.nextFloat() * 0.7f,
            )
        }
    }
    ShaderBrush(ImageShader(image, TileMode.Repeated, TileMode.Repeated))
}

/**
 * Glimten, som en lampa i kameran: en ljus punkt med en lång stråle åt
 * sidorna och en kortare upp och ner. [strength]: 0 till 1.
 */
internal fun DrawScope.drawFlare(center: Offset, length: Float, strength: Float) {
    if (strength <= 0.01f) return
    val core = length * 0.07f
    drawCircle(
        Brush.radialGradient(listOf(Color.White, PREMIERE_PINK.copy(alpha = 0.75f), PREMIERE_HOT.copy(alpha = 0f)), center = center, radius = core * 2.6f),
        radius = core * 2.6f,
        center = center,
        alpha = strength,
    )
    val thin = 1.6.dp.toPx()
    val half = length / 2f
    drawRect(
        Brush.horizontalGradient(listOf(Color.Transparent, Color(0xFFFFECEC), Color.Transparent), startX = center.x - half, endX = center.x + half),
        topLeft = Offset(center.x - half, center.y - thin / 2f),
        size = Size(length, thin),
        alpha = strength,
    )
    val tall = length * 0.34f
    drawRect(
        Brush.verticalGradient(listOf(Color.Transparent, Color(0xFFFFECEC), Color.Transparent), startY = center.y - tall / 2f, endY = center.y + tall / 2f),
        topLeft = Offset(center.x - thin / 2f, center.y - tall / 2f),
        size = Size(thin, tall),
        alpha = strength,
    )
}

/** Hur starkt glimten lyser: blinkar till fem gånger per varv, fort upp och långsamt ner. */
internal fun flarePulse(phase: Float, offset: Float = 0f): Float {
    val p = (phase * 5f + offset) % 1f
    return if (p < 0.1f) p / 0.1f else (1f - (p - 0.1f) / 0.45f).coerceAtLeast(0f)
}

/**
 * Skenet bakom det man står på: rött rök som tonar ut åt höger, och ett tunt
 * krom­streck under namnet, vitt i mitten där ljuset slår i. [lit]: 0 till 1.
 */
internal fun DrawScope.drawPremiereSpot(centerY: Float, height: Float, width: Float, lit: Float, line: Boolean = true) {
    if (lit <= 0.001f) return
    val radius = height * 0.9f
    withTransform({ scale(width / radius, 1f, pivot = Offset(0f, centerY)) }) {
        drawCircle(
            Brush.radialGradient(listOf(PREMIERE_HOT.copy(alpha = 0.36f), PREMIERE_HOT.copy(alpha = 0.1f), Color.Transparent), center = Offset(0f, centerY), radius = radius),
            radius = radius,
            center = Offset(0f, centerY),
            alpha = lit,
        )
    }
    if (!line) return
    val y = centerY + height * 0.34f
    val length = width * 0.9f
    drawRect(
        Brush.horizontalGradient(0f to Color.Transparent, 0.5f to PREMIERE_HOT.copy(alpha = 0.55f), 1f to Color.Transparent, startX = 0f, endX = length),
        topLeft = Offset(0f, y - 3.dp.toPx()),
        size = Size(length, 8.dp.toPx()),
        alpha = lit * 0.6f,
    )
    drawRect(
        Brush.horizontalGradient(0f to PREMIERE_DEEP, 0.36f to PREMIERE_HOT, 0.5f to Color.White, 0.64f to PREMIERE_HOT, 1f to Color.Transparent, startX = 0f, endX = length),
        topLeft = Offset(0f, y),
        size = Size(length, 2.dp.toPx()),
        alpha = lit,
    )
}

/**
 * Text i blankt rött krom: ett rött sken runt om, kromets övertoning i
 * bokstäverna och en ljus kant runt dem. [sweep]: en ljusglimt sveper över
 * bokstäverna då och då (fasen läses när det ritas, i ett eget lager).
 */
@Composable
internal fun ChromeText(text: String, style: TextStyle, modifier: Modifier = Modifier, glow: Float = 1f, sweep: State<Float>? = null) {
    val rim = with(LocalDensity.current) { 1.1.dp.toPx() }
    Box(modifier) {
        // Skenet.
        Text(
            text,
            style = style.copy(color = PREMIERE_RED, shadow = Shadow(PREMIERE_HOT.copy(alpha = 0.85f * glow), blurRadius = 26f)),
            maxLines = 1,
            softWrap = false,
        )
        Box(
            Modifier
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val phase = sweep ?: return@drawWithContent
                    // Glimten sveper förbi en gång var femte sekund.
                    val p = (phase.value * 4f) % 1f
                    val x = (p * 2.4f - 0.7f) * size.width
                    val slant = size.height
                    drawRect(
                        Brush.linearGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.85f), Color.Transparent),
                            start = Offset(x - slant, 0f),
                            end = Offset(x + slant * 0.3f, size.height),
                        ),
                        blendMode = BlendMode.SrcAtop,
                    )
                },
        ) {
            Text(text, style = style.copy(brush = PREMIERE_CHROME), maxLines = 1, softWrap = false)
            Text(text, style = style.copy(color = PREMIERE_PINK.copy(alpha = 0.9f), drawStyle = Stroke(width = rim)), maxLines = 1, softWrap = false)
        }
    }
}

/**
 * Klockan i en tunn blank ring av rött krom, med ett rött sken innanför och
 * utanför och en glimt som blinkar till uppe till höger på ringen.
 */
@Composable
internal fun PremiereRingClock(time: String, phase: State<Float>, size: Dp, fontSize: Float) {
    Box(
        Modifier
            .size(size)
            .drawWithCache {
                val radius = this.size.minDimension / 2f - 8.dp.toPx()
                val mid = Offset(this.size.width / 2f, this.size.height / 2f)
                val ring = Brush.sweepGradient(PREMIERE_RIM_COLORS, center = mid)
                val inner = Brush.radialGradient(listOf(PREMIERE_HOT.copy(alpha = 0.22f), Color.Transparent), center = mid, radius = radius)
                onDrawBehind {
                    drawCircle(PREMIERE_HOT.copy(alpha = 0.14f), radius = radius, center = mid, style = Stroke(16.dp.toPx()))
                    drawCircle(PREMIERE_HOT.copy(alpha = 0.26f), radius = radius, center = mid, style = Stroke(7.dp.toPx()))
                    drawCircle(inner, radius = radius, center = mid)
                    drawCircle(ring, radius = radius, center = mid, style = Stroke(2.6.dp.toPx()))
                }
            }
            .graphicsLayer()
            .drawWithContent {
                drawContent()
                val radius = this.size.minDimension / 2f - 8.dp.toPx()
                val angle = -0.85f
                val at = Offset(center.x + radius * cos(angle), center.y + radius * sin(angle))
                drawFlare(at, this.size.width * 0.95f, flarePulse(phase.value))
            },
        contentAlignment = Alignment.Center,
    ) {
        ChromeText(
            time,
            TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = fontSize.sp, letterSpacing = 0.5.sp),
            glow = 0.8f,
            sweep = phase,
        )
    }
}

/**
 * Tv-märket: appens namn i blankt rött krom, med ett tunt kromstreck under
 * bokstäverna, vitt där ljuset slår i, och en glimt som blinkar till uppe vid
 * V:et. Appens eget märke, ritat av samma material som resten av Premiär.
 */
@Composable
internal fun PremiereEmblem(phase: State<Float>, fontSize: TextUnit, modifier: Modifier = Modifier) {
    Box(
        modifier
            // Eget lager: glimten blinkar utan att resten av menyn ritas om.
            .graphicsLayer()
            .drawWithContent {
                drawContent()
                // Jost: versalerna står mellan 0,37 och 1,07 av storleken från radens topp.
                val em = fontSize.toPx()
                val w = size.width
                val y = em * 1.2f
                val start = -w * 0.08f
                val length = w * 1.16f
                drawRect(
                    Brush.horizontalGradient(0f to Color.Transparent, 0.5f to PREMIERE_HOT.copy(alpha = 0.55f), 1f to Color.Transparent, startX = start, endX = start + length),
                    topLeft = Offset(start, y - 3.dp.toPx()),
                    size = Size(length, 8.dp.toPx()),
                    alpha = 0.7f,
                )
                drawRect(
                    Brush.horizontalGradient(
                        0f to Color.Transparent,
                        0.16f to PREMIERE_DEEP,
                        0.4f to PREMIERE_HOT,
                        0.5f to Color.White,
                        0.6f to PREMIERE_HOT,
                        0.84f to PREMIERE_DEEP,
                        1f to Color.Transparent,
                        startX = start,
                        endX = start + length,
                    ),
                    topLeft = Offset(start, y),
                    size = Size(length, 2.dp.toPx()),
                )
                drawFlare(Offset(w - em * 0.14f, em * 0.42f), w * 1.15f, flarePulse(phase.value, 0.6f))
            },
    ) {
        ChromeText(
            "TV",
            TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.SemiBold, fontSize = fontSize, letterSpacing = fontSize * 0.16f),
            glow = 1f,
            sweep = phase,
        )
    }
}
