package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.max
import kotlin.math.sin

/*
 * Premiär: menyns och kategoriernas utseende när Premiär är valt. Som en kväll
 * på bio: salongen nästan svart, ett varmt rött sken som från ridån, ridåns
 * mjuka veck som glider sakta och ett fint filmkorn. Matt, utan blank yta:
 * namnen står i elfenben med glesa versaler, och det man står på får en tunn
 * linje i mässing. Inga glimtar, inget krom.
 *
 * Inga andras loggor: bara materialet och ljuset, och appens eget Tv-märke
 * (PremiereEmblem). Allt ritas med övertoningar och två små bilder som ritas
 * en gång (ett mjukt ljusveck och filmkornet), så att det går lätt även på
 * Shield. Rörelsen läses först när det ritas.
 */

/** Röd sammet: Spela, och små röda prickar. */
internal val PREMIERE_RED = Color(0xFFA8131C)
/** Det varma röda skenet, svagt: bakom det man står på och i salongens ljus. */
internal val PREMIERE_HOT = Color(0xFFB0222B)
internal val PREMIERE_DEEP = Color(0xFF3A0509)
/** Elfenben: namnen man står på, titlar och skyltar. */
internal val PREMIERE_IVORY = Color(0xFFF1E6D3)
/** Dämpad champagne: de andra raderna och det som står i bakgrunden. */
internal val PREMIERE_STONE = Color(0xFFC7B49A)
/** Mässing: tunna linjer, ramar och små rubriker. */
internal val PREMIERE_GOLD = Color(0xFFC9A266)
private val STAGE = Color(0xFF0A0506)
private val STAGE_WARM = Color(0xFF5C0A13)

/** Mässingen längs en linje eller en ram: nästan jämn, bara lite ljusare där ljuset faller. */
internal val PREMIERE_RIM_COLORS = listOf(Color(0xFFDCC08D), PREMIERE_GOLD, Color(0xFFA8864F), PREMIERE_GOLD, Color(0xFFDCC08D))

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
 * Scenen bakom menyn och kategorierna: salongen nästan svart, ett varmt rött
 * sken från höger som från ridån, ridåns mjuka veck som glider sakta, mörkare
 * upptill och nertill, och filmkorn ([grain]).
 */
internal fun DrawScope.drawPremiereStage(phase: Float, grain: Boolean = true) {
    val w = size.width
    val h = size.height
    drawRect(STAGE)
    drawRect(Brush.radialGradient(listOf(STAGE_WARM.copy(alpha = 0.62f), Color.Transparent), center = Offset(w * 1.1f, h * 0.4f), radius = max(w, h) * 0.72f))
    drawRect(Brush.radialGradient(listOf(STAGE_WARM.copy(alpha = 0.22f), Color.Transparent), center = Offset(w * 0.1f, h * 0.95f), radius = w * 0.9f))
    drawFolds(phase)
    drawRect(
        Brush.verticalGradient(
            0f to Color.Black.copy(alpha = 0.55f),
            0.24f to Color.Transparent,
            0.78f to Color.Transparent,
            1f to Color.Black.copy(alpha = 0.45f),
        ),
    )
    if (grain) drawRect(GRAIN_BRUSH, alpha = 0.05f)
}

private val FOLD_LIGHT = ColorFilter.tint(Color(0xFF8A1A22))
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
        val light = 0.06f + 0.08f * (0.5f + 0.5f * sin(t + k * 1.3f))
        drawBand(band, x - width / 2f, 0f, width, h, light, FOLD_LIGHT, BlendMode.Screen)
        val shadowX = x + step * 0.5f
        drawBand(band, shadowX - width * 0.45f, 0f, width * 0.9f, h, 0.3f, FOLD_DARK, BlendMode.SrcOver)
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
 * Det man står på: ett svagt varmt sken som tonar ut åt höger, och en tunn
 * linje i mässing under namnet som tonar ut i ändarna. [lit]: 0 till 1.
 */
internal fun DrawScope.drawPremiereSpot(centerY: Float, height: Float, width: Float, lit: Float, line: Boolean = true) {
    if (lit <= 0.001f) return
    val radius = height * 0.9f
    withTransform({ scale(width / radius, 1f, pivot = Offset(0f, centerY)) }) {
        drawCircle(
            Brush.radialGradient(listOf(PREMIERE_HOT.copy(alpha = 0.2f), PREMIERE_HOT.copy(alpha = 0.06f), Color.Transparent), center = Offset(0f, centerY), radius = radius),
            radius = radius,
            center = Offset(0f, centerY),
            alpha = lit,
        )
    }
    if (!line) return
    val y = centerY + height * 0.36f
    val length = width * 0.82f
    drawRect(
        Brush.horizontalGradient(0f to PREMIERE_GOLD, 0.55f to PREMIERE_GOLD.copy(alpha = 0.7f), 1f to Color.Transparent, startX = 0f, endX = length),
        topLeft = Offset(0f, y),
        size = Size(length, 1.5.dp.toPx()),
        alpha = lit,
    )
}

/**
 * Text i Premiär: matt elfenben med en mjuk mörk skugga, så att den står
 * stilla och läsbar mot salongen. Inget sken och ingen blank yta.
 */
@Composable
internal fun PremiereText(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = PREMIERE_IVORY) {
    Text(
        text,
        style = style.copy(color = color, shadow = Shadow(Color.Black.copy(alpha = 0.55f), Offset(0f, 1f), 6f)),
        maxLines = 1,
        softWrap = false,
        modifier = modifier,
    )
}

/**
 * Tv-märket: appens namn i elfenben med glesa bokstäver, och en tunn linje i
 * mässing under som tonar ut i ändarna. Appens eget märke, i samma material
 * som resten av Premiär.
 */
@Composable
internal fun PremiereEmblem(fontSize: TextUnit, modifier: Modifier = Modifier) {
    Box(
        modifier.drawWithContent {
            drawContent()
            // Jost: versalerna står mellan 0,37 och 1,07 av storleken från radens topp.
            val em = fontSize.toPx()
            val w = size.width
            val y = em * 1.24f
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.12f to PREMIERE_GOLD,
                    0.88f to PREMIERE_GOLD,
                    1f to Color.Transparent,
                    startX = 0f,
                    endX = w,
                ),
                topLeft = Offset(0f, y),
                size = Size(w, 1.5.dp.toPx()),
            )
        },
    ) {
        PremiereText(
            "TV",
            TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = fontSize, letterSpacing = fontSize * 0.2f),
        )
    }
}
