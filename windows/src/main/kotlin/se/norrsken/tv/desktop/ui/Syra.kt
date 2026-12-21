package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Syra, ur Polarnatt (temat med samma namn på telefonen): minimalism i mörkt
 * och limegult. Stora mörka, matta klot som överlappar, och bara tunna
 * limegula linjer längs kanterna, starkast där ljuset faller bakifrån. Ljuset
 * vandrar sakta runt kanterna, och var fjortonde sekund springer ett ljus ett
 * varv runt varje klot, ett i taget, så att kanterna ritas upp.
 *
 * Bakom sidorna ritar grafikkortet scenen (syra.agsl, LiveScene.SYRA). Menyn
 * ritar sina egna klot här, med Compose: samma bild, skarp i alla storlekar
 * och lätt att rita varje bildruta. Raden man står på ligger i ett limegult
 * piller med svart text, och när pillret kommer fram springer ett ljus ett
 * varv runt det.
 */

internal val SYRA_LIME = Color(0xFFC8FF00)
internal val SYRA_HOT = Color(0xFFEEFF3A)
internal val SYRA_PALE = Color(0xFFF2FFC2)
internal val SYRA_TEXT = Color(0xFFF6FFE2)
internal val SYRA_MUTED = Color(0xFFA3AD86)
internal val SYRA_INK = Color(0xFF0A0C00)
internal val SYRA_NIGHT = Color(0xFF030400)
private val SYRA_DEEP = Color(0xFF1C2600)
private val BODY_LIT = Color(0xFF2B3024)
private val BODY_DARK = Color(0xFF0A0B08)

/** Klockan i menyn börjar här: kanterna ritas upp en kort stund efter att menyn kommit fram. */
private const val SYRA_START_S = 13.4f

/** Varvet runt kloten: så ofta, och så länge ljuset springer runt ett klot. */
private const val LAP_EVERY_S = 14f
private const val LAP_RUN_S = 2.7f
private const val LAP_STAGGER_S = 0.45f

/** Ljuset runt pillret när det kommit fram. */
internal const val SYRA_TRACE_S = 0.85f

/** Sekunder sedan menyn kom fram (plus [SYRA_START_S]), en gång per bildruta. */
@Composable
internal fun rememberSyraClock(): State<Float> = produceState(SYRA_START_S) {
    val start = withFrameNanos { it }
    while (true) {
        withFrameNanos { now -> value = SYRA_START_S + (now - start) / 1e9f }
    }
}

/** Ett klot: mitt (x från mitten, y uppåt från mitten) och radie, i ytans höjder. */
internal class SyraOrb(val x: Float, val y: Float, val r: Float)

/** Menyns klot, utlagda för en smal och hög yta. Det bakersta först. */
internal val SYRA_MENU_ORBS = listOf(
    SyraOrb(0.20f, 0.36f, 0.27f),
    SyraOrb(-0.21f, 0.07f, 0.31f),
    SyraOrb(0.25f, -0.21f, 0.24f),
    SyraOrb(-0.07f, -0.48f, 0.30f),
)

/** Ljusets riktning bakom klot nr [i] i radianer (moturs, y uppåt), som vandrar sakta runt. */
private fun rimDir(i: Float, t: Float): Float = -0.75f + 0.25f * sin(i * 2.3f) + 0.4f * sin(t * 0.07f + i * 2.1f)

private fun degrees(radians: Float): Float = (radians * 180.0 / PI).toFloat()

private fun smooth(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * Kloten i en viss storlek, med penslarna framräknade en gång (i drawWithCache):
 * varje bildruta flyttas och vrids de bara.
 */
internal class SyraOrbs(orbs: List<SyraOrb>, size: Size, private val px: Float) {
    internal class Item(
        val center: Offset,
        val radius: Float,
        val shade: Brush,
        val body: Brush,
        val rim: Brush,
        val lead: Brush,
        val trail: Brush,
        val lap: Brush,
    )

    val height = size.height
    private val shadeWidth = 0.05f * size.height

    val items: List<Item> = orbs.map { orb ->
        val center = Offset(size.width / 2f + orb.x * size.height, (0.5f - orb.y) * size.height)
        val radius = orb.r * size.height
        Item(
            center = center,
            radius = radius,
            // Det som ligger bakom skuggas av klotets kant.
            shade = Brush.radialGradient(
                0f to Color.Black.copy(alpha = 0.55f),
                radius / (radius + shadeWidth) to Color.Black.copy(alpha = 0.55f),
                1f to Color.Transparent,
                center = center,
                radius = radius + shadeWidth,
            ),
            // Matt och mörkt, ljusast snett uppifrån till vänster.
            body = Brush.radialGradient(
                0f to BODY_LIT,
                0.55f to Color(0xFF15170F),
                1f to BODY_DARK,
                center = center + Offset(-0.48f * radius, -0.52f * radius),
                radius = radius * 1.75f,
            ),
            rim = Brush.sweepGradient(*RIM_STOPS, center = center),
            lead = Brush.sweepGradient(*COMET_LEAD, center = center),
            trail = Brush.sweepGradient(*COMET_TRAIL, center = center),
            lap = Brush.sweepGradient(*LAP_STOPS, center = center),
        )
    }

    fun shadeRadius(item: Item): Float = item.radius + shadeWidth

    /** Linjens bredd och skenen, i bildpunkter. */
    val line = max(1f, 1.0f * px)
    val glowIn = 5f * px * 0.5f
    val glowOut = 6f * px * 0.5f
}

/** Kantlinjen runt ett klot: full styrka där ljuset faller bakifrån (vinkel 0), svagt runt resten. */
private val RIM_STOPS: Array<Pair<Float, Color>> = Array(25) { k ->
    val f = k / 24f
    val a = 0.5f + 0.5f * cos(f * 2f * PI.toFloat())
    val a3 = a * a * a
    val strength = 0.04f + 0.96f * a3 * a3
    f to lerp(SYRA_LIME, SYRA_PALE, 0.35f * strength).copy(alpha = strength)
}

/** Ljuset som vandrar längs kanten: huvudet först (vinkel 0) och svansen efter. */
private const val COMET_DEG = 70f
private val COMET_LEAD: Array<Pair<Float, Color>> = arrayOf(
    0f to SYRA_PALE,
    0.02f to SYRA_LIME,
    COMET_DEG / 360f * 0.45f to SYRA_LIME.copy(alpha = 0.35f),
    COMET_DEG / 360f to SYRA_LIME.copy(alpha = 0f),
    1f to SYRA_LIME.copy(alpha = 0f),
)
private val COMET_TRAIL: Array<Pair<Float, Color>> = arrayOf(
    0f to SYRA_LIME.copy(alpha = 0f),
    COMET_DEG / 360f * 0.55f to SYRA_LIME.copy(alpha = 0.35f),
    COMET_DEG / 360f - 0.02f to SYRA_LIME,
    COMET_DEG / 360f to SYRA_PALE,
    1f to SYRA_LIME.copy(alpha = 0f),
)

/** Varvet: ett starkt huvud med lång svans. */
private const val LAP_TAIL_DEG = 140f
private val LAP_STOPS: Array<Pair<Float, Color>> = arrayOf(
    0f to Color.White,
    0.015f to SYRA_PALE,
    0.05f to SYRA_LIME,
    LAP_TAIL_DEG / 360f * 0.5f to SYRA_LIME.copy(alpha = 0.32f),
    LAP_TAIL_DEG / 360f to SYRA_LIME.copy(alpha = 0f),
    1f to SYRA_LIME.copy(alpha = 0f),
)

/** Kloten, och de levande ljusen längs kanterna, vid tiden [t] (sekunder). Inget ritas utanför ytan. */
internal fun DrawScope.drawSyraOrbs(orbs: SyraOrbs, t: Float) = clipRect { drawOrbs(orbs, t) }

private fun DrawScope.drawOrbs(orbs: SyraOrbs, t: Float) {
    drawRect(SYRA_NIGHT)
    // Ett svagt sken i djupet, nere till vänster.
    drawRect(
        Brush.radialGradient(
            listOf(SYRA_DEEP.copy(alpha = 0.32f), Color.Transparent),
            center = Offset(size.width * 0.15f, size.height * 1.02f),
            radius = max(size.width, size.height) * 0.75f,
        ),
    )
    val h = orbs.height
    orbs.items.forEachIndexed { k, item ->
        val i = k.toFloat()
        val dx = sin(t * 0.11f + i * 1.7f) * 0.012f * h
        val dy = -sin(t * 0.083f + i * 2.9f) * 0.012f * h
        translate(dx, dy) {
            drawCircle(item.shade, radius = orbs.shadeRadius(item), center = item.center)
            // Klotet täcker det bakom, men inte helt: linjerna bakom lyser igenom svagt.
            drawCircle(item.body, radius = item.radius, center = item.center, alpha = 0.9f)
            val r = item.radius
            val c = item.center
            rotate(-degrees(rimDir(i, t)), pivot = c) {
                // Innanför kanten där ljuset faller: ett mjukt sken, som ljus som sprids i glaset.
                drawCircle(item.rim, radius = r - 0.012f * h, center = c, style = Stroke(0.024f * h), alpha = 0.07f)
                drawCircle(item.rim, radius = r - orbs.glowIn, center = c, style = Stroke(orbs.glowIn * 2f), alpha = 0.24f)
                drawCircle(item.rim, radius = r + orbs.glowOut, center = c, style = Stroke(orbs.glowOut * 2f), alpha = 0.09f)
                drawCircle(item.rim, radius = r, center = c, style = Stroke(orbs.line))
            }
            // Ljus som vandrar längs kanten, åt olika håll på olika klot.
            val speed = if (k == 1 || k == 3) -0.23f else 0.19f
            val head = -degrees(t * speed + i * 1.9f)
            val moving = Stroke(orbs.line * 1.4f, cap = StrokeCap.Round)
            if (speed > 0f) {
                // Moturs: svansen ligger medurs om huvudet.
                rotate(head, pivot = c) {
                    drawArc(item.lead, 0f, COMET_DEG, false, topLeft = c - Offset(r, r), size = Size(2f * r, 2f * r), style = moving, alpha = 0.85f)
                }
            } else {
                rotate(head - COMET_DEG, pivot = c) {
                    drawArc(item.trail, 0f, COMET_DEG, false, topLeft = c - Offset(r, r), size = Size(2f * r, 2f * r), style = moving, alpha = 0.85f)
                }
            }
            // Var fjortonde sekund: ett ljus springer ett varv runt kanten, ett klot i taget.
            val tt = (t % LAP_EVERY_S) - LAP_STAGGER_S * i
            if (tt > 0f && tt < LAP_RUN_S * 1.45f) {
                val g = tt / LAP_RUN_S
                val start = -degrees(rimDir(i, t) + 1.2f)
                val swept = min(g, 1f) * 360f
                val lapHead = start - swept
                val fade = 1f - smooth(1f, 1.45f, g)
                val tail = min(swept, LAP_TAIL_DEG)
                if (fade > 0.01f && tail > 0.5f) {
                    rotate(lapHead, pivot = c) {
                        drawArc(item.lap, 0f, tail, false, topLeft = c - Offset(r, r), size = Size(2f * r, 2f * r), style = Stroke(orbs.glowIn * 2.2f), alpha = 0.25f * fade)
                        drawArc(item.lap, 0f, tail, false, topLeft = c - Offset(r, r), size = Size(2f * r, 2f * r), style = Stroke(orbs.line * 1.6f, cap = StrokeCap.Round), alpha = fade)
                    }
                }
            }
        }
    }
}

// --- Pillret ---------------------------------------------------------------------------------

/** Skenet runt pillret: hur långt ut och hur starkt, i tre lager. */
private val PILL_GLOW = listOf(16f to 0.035f, 9f to 0.06f, 4f to 0.11f)

/**
 * Det limegula pillret bakom raden man står på: mitt på [centerY], [height]
 * högt, från [left] till [right], med ett grönt sken runt. [lit] under 1:
 * menyn har inte markeringen (tv), och pillret lyser svagare.
 */
internal fun DrawScope.drawSyraPill(centerY: Float, height: Float, left: Float, right: Float, lit: Float) {
    val top = centerY - height / 2f
    val width = right - left
    val radius = height / 2f
    for ((grow, alpha) in PILL_GLOW) {
        val g = grow.dp.toPx()
        drawRoundRect(
            SYRA_LIME.copy(alpha = alpha * lit),
            topLeft = Offset(left - g, top - g),
            size = Size(width + 2f * g, height + 2f * g),
            cornerRadius = CornerRadius(radius + g),
        )
    }
    drawRoundRect(
        Brush.verticalGradient(0f to SYRA_HOT, 0.5f to SYRA_LIME, 1f to Color(0xFFB4E600), startY = top, endY = top + height),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius),
        alpha = 0.45f + 0.55f * lit,
    )
}

/**
 * Ljuset som springer ett varv runt pillret när det kommit fram ([progress]
 * 0–1), en bit utanför kanten, med en svans efter sig.
 */
internal fun DrawScope.drawSyraTrace(centerY: Float, height: Float, left: Float, right: Float, progress: Float) {
    if (progress <= 0f || progress >= 1f) return
    val gap = 5.dp.toPx()
    val outline = Path().apply {
        addRoundRect(
            RoundRect(
                left = left - gap,
                top = centerY - height / 2f - gap,
                right = right + gap,
                bottom = centerY + height / 2f + gap,
                cornerRadius = CornerRadius(height / 2f + gap),
            ),
        )
    }
    val measure = PathMeasure()
    measure.setPath(outline, true)
    val length = measure.length
    if (length <= 0f) return
    // Mjukt i början och slutet av varvet.
    val eased = progress * progress * (3f - 2f * progress)
    val head = eased * length
    val fade = 1f - smooth(0.78f, 1f, progress)
    val width = 1.6.dp.toPx()
    val parts = listOf(0.30f to 0.12f, 0.16f to 0.35f, 0.06f to 1f)
    for ((back, alpha) in parts) {
        val from = max(0f, head - back * length)
        if (head - from < 0.5f) continue
        val piece = Path()
        measure.getSegment(from, head, piece, true)
        drawPath(piece, SYRA_LIME.copy(alpha = 0.25f * alpha * fade), style = Stroke(width * 4f, cap = StrokeCap.Round))
        drawPath(piece, SYRA_PALE.copy(alpha = alpha * fade), style = Stroke(width, cap = StrokeCap.Round))
    }
}

/** Det som ritas i pillret blir mörkt, som utstansat ur det limegula. */
private val KNOCKOUT = Paint().apply { colorFilter = ColorFilter.tint(SYRA_INK, BlendMode.SrcIn) }

/**
 * En rad i menyn med pillret: där pillret ligger över raden ritas den mörk,
 * annars som vanligt. Följer pillret när det glider, punkt för punkt, så att
 * texten aldrig försvinner mot det limegula.
 */
internal fun Modifier.syraKnockout(nav: StyledNav, index: Int, pillHeight: Dp): Modifier = drawWithContent {
    val center = nav.centers[index]
    if (nav.target < 0 || center.isNaN()) {
        drawContent()
        return@drawWithContent
    }
    val pill = pillHeight.toPx()
    val rowTop = center - size.height / 2f
    val top = nav.markerY.value - pill / 2f - rowTop
    val bottom = top + pill
    if (bottom <= 0f || top >= size.height) {
        drawContent()
        return@drawWithContent
    }
    val wide = size.width * 2f + 200f
    if (top > 0f) clipRect(left = -wide, top = -wide, right = wide, bottom = top) { this@drawWithContent.drawContent() }
    if (bottom < size.height) clipRect(left = -wide, top = bottom, right = wide, bottom = wide) { this@drawWithContent.drawContent() }
    drawIntoCanvas { canvas ->
        canvas.saveLayer(Rect(-wide, max(top, -wide), wide, min(bottom, wide)), KNOCKOUT)
        drawContent()
        canvas.restore()
    }
}

// --- Formspråket i hela appen ------------------------------------------------------------------

/** Syra gäller: färgerna och formspråket (Palette.syra), via menyn eller valt som tema. */
@Composable
@ReadOnlyComposable
internal fun syraOn(): Boolean = LocalPalette.current.syra

/**
 * Bakgrundsbilderna i Syra: i svart och limegult, som en duoton med hård
 * kontrast. Skuggorna går ihop till svart, och bara det ljusaste lyser i ett
 * dovt limegult, så att filmernas egna färger aldrig slåss med temat och
 * knapparna och markeringen lyser ur mörkret.
 */
private val SYRA_DUOTONE: ColorFilter =
    ColorFilter.colorMatrix(syraDuotone(floatArrayOf(0.44f, 0.58f, 0.045f), contrast = 1.6f, crush = 0.52f, keep = 0f))

/** Filtret för bakgrundsbilderna: duotonen i Syra, annars inget. */
@Composable
@ReadOnlyComposable
internal fun syraBackdropFilter(): ColorFilter? = if (syraOn()) SYRA_DUOTONE else null

/** Filmernas loggor i Syra: i ett ljust limegult, som all annan text. */
internal val SYRA_LOGO_TINT: ColorFilter = ColorFilter.tint(SYRA_TEXT, BlendMode.SrcIn)

/** Ljuset som springer runt kanten när markeringen kommer. */
private const val EDGE_TRACE_MS = 900

/** Svansen bakom ljuset: hur långt bak (del av varvet) och hur starkt, i tre bitar. */
private val TRACE_PARTS = listOf(0.30f to 0.14f, 0.15f to 0.4f, 0.05f to 1f)

/**
 * Syra: kanten kring det markerade. En limegul linje i formens kant, och ett
 * ljus som springer ett varv runt den när markeringen kommer dit, så att
 * kanten ritas upp, som runt kloten. [alpha]: svagare kant (musen över).
 */
internal fun Modifier.syraEdge(width: Dp, shape: Shape, alpha: Float = 1f): Modifier = composed {
    val trace = remember { Animatable(0f) }
    LaunchedEffect(Unit) { trace.animateTo(1f, tween(EDGE_TRACE_MS, easing = LinearEasing)) }
    // Följeljuset (SyraFx.kt) glider hit.
    syraBeacon().drawWithCache {
        val line = width.toPx()
        // Innanför kanten, som en vanlig ram: linjen klipps inte bort.
        val inner = Size((size.width - line).coerceAtLeast(1f), (size.height - line).coerceAtLeast(1f))
        val path = Path().apply {
            addOutline(shape.createOutline(inner, layoutDirection, this@drawWithCache))
            translate(Offset(line / 2f, line / 2f))
        }
        val measure = PathMeasure().apply { setPath(path, true) }
        val length = measure.length
        val edge = SYRA_LIME.copy(alpha = alpha)
        val stroke = Stroke(line)
        onDrawWithContent {
            drawContent()
            drawPath(path, edge, style = stroke)
            val progress = trace.value
            if (progress < 1f && length > 0f) drawTraceAlong(measure, length, progress, line)
        }
    }
}

/** Ljuset längs [measure]: huvudet vid [progress] av varvet, med en svans, som tonar ut på slutet. */
private fun DrawScope.drawTraceAlong(measure: PathMeasure, length: Float, progress: Float, width: Float) {
    val eased = progress * progress * (3f - 2f * progress)
    val head = eased * length
    val fade = 1f - smooth(0.8f, 1f, progress)
    for ((back, alpha) in TRACE_PARTS) {
        val from = max(0f, head - back * length)
        if (head - from < 0.5f) continue
        val piece = Path()
        measure.getSegment(from, head, piece, true)
        drawPath(piece, SYRA_PALE.copy(alpha = alpha * fade), style = Stroke(width * 1.7f, cap = StrokeCap.Round))
    }
}

/** Text i knappar och skyltar: smala, feta versaler. */
private val SYRA_BUTTON_TEXT = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 1.3.sp)

/**
 * Syra: en knapp som ett piller. Mörk med en limegul kant (den viktigaste
 * knappen med limegul text), och helt limegul med svart text där
 * markeringen står, med ett grönt sken och ljuset som springer runt kanten.
 * [selected]: valt bland flera (som sorteringen), med kanten och texten i limegult.
 */
@Composable
internal fun SyraButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    primary: Boolean = false,
    selected: Boolean = false,
    compact: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val lit = enabled && (focused || hovered)
    val fill by animateFloatAsState(if (lit) 1f else 0f, tween(170), label = "syra-knapp")
    val shape = RoundedCornerShape(50)
    val rest = when {
        !enabled -> SYRA_MUTED.copy(alpha = 0.5f)
        primary || selected -> SYRA_LIME
        else -> SYRA_TEXT
    }
    val color = androidx.compose.ui.graphics.lerp(rest, SYRA_INK, fill)
    Box(
        modifier
            .glow(if (lit) SYRA_LIME.copy(alpha = 0.34f) else Color.Transparent, shape, 22.dp)
            .clip(shape)
            .drawBehind {
                drawRect(SYRA_NIGHT.copy(alpha = 0.55f))
                if (fill > 0.001f) drawRect(SYRA_LIME, alpha = fill)
            }
            .border(
                1.dp,
                when {
                    !enabled -> SYRA_MUTED.copy(alpha = 0.25f)
                    primary || selected -> SYRA_LIME.copy(alpha = 0.8f)
                    else -> SYRA_LIME.copy(alpha = 0.3f)
                },
                shape,
            )
            .then(if (focused && enabled) Modifier.syraEdge(2.dp, shape) else Modifier)
            .hoverable(interaction, enabled)
            .clickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .then(if (enabled) Modifier.pointerHoverIcon(PointerIcon.Hand) else Modifier)
            .heightIn(min = if (compact) 34.dp else 42.dp)
            .padding(horizontal = if (compact) 16.dp else 22.dp, vertical = if (compact) 7.dp else 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(if (compact) 16.dp else 18.dp))
            Text(
                text.uppercase(),
                style = if (compact) SYRA_BUTTON_TEXT.copy(fontSize = 13.sp, letterSpacing = 1.1.sp) else SYRA_BUTTON_TEXT,
                color = color,
                maxLines = 1,
            )
        }
    }
}

/**
 * Syra: en rubrik över en rad eller en del av sidan. Ett kort limegult
 * streck, och rubriken i Anton med versaler.
 */
@Composable
internal fun SyraSectionTitle(text: String, modifier: Modifier = Modifier, size: Float = 24f) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(width = 5.dp, height = (size * 0.86f).dp)
                .clip(RoundedCornerShape(3.dp))
                .background(SYRA_LIME),
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text.uppercase(),
            style = TextStyle(fontFamily = menuDisplayFont, fontSize = size.sp, lineHeight = (size * 1.15f).sp, letterSpacing = 0.6.sp),
            color = SYRA_TEXT,
            maxLines = 1,
        )
    }
}

/** Syra: en liten skylt, som "Ny" på omslagen: limegul med svarta, smala versaler. */
@Composable
internal fun SyraBadge(text: String, modifier: Modifier = Modifier, lime: Boolean = true, accent: Boolean = false) {
    val shape = RoundedCornerShape(50)
    Box(
        modifier
            .clip(shape)
            .background(if (lime) SYRA_LIME else Color.Black.copy(alpha = 0.78f))
            // [accent] men inte [lime]: mörk med limegul text och en tunn limegul kant.
            .then(if (!lime && accent) Modifier.border(1.dp, SYRA_LIME.copy(alpha = 0.5f), shape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text.uppercase(),
            style = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, fontSize = 11.sp, letterSpacing = 1.1.sp),
            color = when {
                lime -> SYRA_INK
                accent -> SYRA_LIME
                else -> SYRA_TEXT
            },
            maxLines = 1,
        )
    }
}

/** Text i versaler i Syra, som den är annars: sidornas rubriker. */
@Composable
@ReadOnlyComposable
internal fun syraCase(text: String): String = if (syraOn()) text.uppercase() else text

/** Betygets stjärna: limegul i Syra, annars [gold]. */
@Composable
@ReadOnlyComposable
internal fun starColor(gold: Color): Color = if (syraOn()) SYRA_LIME else gold
