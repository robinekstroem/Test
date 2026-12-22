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
import androidx.compose.ui.graphics.drawscope.withTransform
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
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Syra, ur Polarnatt (temat med samma namn på telefonen): mörkt och limegult.
 * En mörk aura, som fotbollens kväll: limegula sken som faller in snett
 * uppifrån och andas sakta, och damm som stiger sakta i ljuset och glimmar.
 * Inget annat rör sig.
 *
 * Bakom sidorna ritar grafikkortet auran (syra.agsl, LiveScene.SYRA). Menyn
 * och kategorierna ritar sin egen här, med Compose: ett sken och ett trettiotal
 * dammkorn, lätt att rita varje bildruta. Raden man står på ligger i ett rent
 * limegult piller med svart text, utan sken och utan ljus runt.
 */

internal val SYRA_LIME = Color(0xFFC8FF00)
internal val SYRA_HOT = Color(0xFFEEFF3A)
internal val SYRA_PALE = Color(0xFFF2FFC2)
internal val SYRA_TEXT = Color(0xFFF6FFE2)
internal val SYRA_MUTED = Color(0xFFA3AD86)
internal val SYRA_INK = Color(0xFF0A0C00)
internal val SYRA_NIGHT = Color(0xFF030400)
private val SYRA_DEEP = Color(0xFF1C2600)

/** Klockan i menyn börjar här (sekunder), så att dammet redan svävar när menyn kommer fram. */
private const val SYRA_START_S = 13.4f

/**
 * Syras tempo: allt som rör sig i temat (dammet, skenet som andas och scenen
 * bakom sidorna) går så här fort. Lugnt.
 */
internal const val SYRA_TEMPO = 0.72f

/** Sekunder sedan menyn kom fram (plus [SYRA_START_S]), en gång per bildruta. */
@Composable
internal fun rememberSyraClock(): State<Float> = produceState(SYRA_START_S) {
    val start = withFrameNanos { it }
    while (true) {
        withFrameNanos { now -> value = SYRA_START_S + (now - start) / 1e9f * SYRA_TEMPO }
    }
}

// --- Auran ----------------------------------------------------------------------------------

/**
 * Ett dammkorn i auran: var det börjar (del av ytans bredd och höjd), radie
 * (dp), hur fort det stiger (dp per sekund), hur starkt det är, och när och
 * hur fort det glimmar.
 */
private class AuraMote(
    val x: Float,
    val y: Float,
    val radius: Float,
    val speed: Float,
    val bright: Float,
    val phase: Float,
    val rate: Float,
)

/** Dammet i menyn och kategorierna: samma korn varje gång. */
private val MOTES: List<AuraMote> = run {
    val random = java.util.Random(26L)
    List(34) {
        AuraMote(
            x = random.nextFloat(),
            y = random.nextFloat(),
            radius = 0.7f + 1.4f * random.nextFloat(),
            speed = 4f + 8f * random.nextFloat(),
            bright = 0.35f + 0.65f * random.nextFloat(),
            phase = random.nextFloat() * 6.2832f,
            rate = 0.3f + 0.5f * random.nextFloat(),
        )
    }
}

/** Skenet i auran: vinkeln (grader, snett ner mot höger) och var det kommer in (del av bredden). */
private const val AURA_ANGLE = 15f
private const val AURA_FROM = 0.2f

private val SYRA_DUST = lerp(SYRA_PALE, SYRA_LIME, 0.35f)

/**
 * Syra: auran bakom menyn och kategorierna, som scenen bakom sidorna
 * (syra.agsl). Nästan svart, med ett limegult sken som faller in snett
 * uppifrån och andas sakta, och damm som stiger sakta i ljuset och glimmar.
 * Utanför skenet syns dammet knappt. [t]: sekunder.
 */
internal fun DrawScope.drawSyraAura(t: Float) = clipRect {
    val w = size.width
    val h = size.height
    drawRect(SYRA_NIGHT)
    // Ett svagt mörkgrönt dis högst upp, där ljuset kommer in.
    drawRect(
        Brush.radialGradient(
            0f to SYRA_DEEP.copy(alpha = 0.7f),
            1f to Color.Transparent,
            center = Offset(w * 0.35f, -h * 0.05f),
            radius = max(w, h) * 0.75f,
        ),
    )
    val breathe = 0.82f + 0.18f * sin(t * 0.35f)
    val from = Offset(w * AURA_FROM, -h * 0.06f)
    val beam = w * 0.95f
    withTransform({ rotate(-AURA_ANGLE, from) }) {
        drawRect(
            Brush.horizontalGradient(
                0f to Color.Transparent,
                0.5f to SYRA_LIME.copy(alpha = 0.085f * breathe),
                1f to Color.Transparent,
                startX = from.x - beam / 2f,
                endX = from.x + beam / 2f,
            ),
            topLeft = Offset(from.x - beam / 2f, from.y),
            size = Size(beam, h * 1.5f),
        )
    }
    // Skenet tonar ut nedåt.
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 0.45f to SYRA_NIGHT.copy(alpha = 0.3f), 1f to SYRA_NIGHT.copy(alpha = 0.85f)))
    // Dammet: starkast i skenet, och glimmar sakta.
    val angle = Math.toRadians(AURA_ANGLE.toDouble())
    val down = Offset(sin(angle).toFloat(), cos(angle).toFloat())
    val across = Offset(down.y, -down.x)
    val unit = 1.dp.toPx()
    for (mote in MOTES) {
        val rise = mote.speed * unit * t
        val y = (mote.y * h - rise).mod(h + 20f * unit) - 10f * unit
        val x = mote.x * w + 4f * unit * sin(t * 0.2f + mote.phase)
        val d = Offset(x - from.x, y - from.y)
        val u = (d.x * across.x + d.y * across.y) / (beam * 0.32f)
        val s = (d.x * down.x + d.y * down.y) / h
        val lit = exp(-u * u) * (1f - s * 0.75f).coerceIn(0f, 1f)
        val glint = 0.4f + 0.6f * (0.5f + 0.5f * sin(t * mote.rate + mote.phase))
        val alpha = mote.bright * glint * (0.12f + 0.88f * lit) * 0.75f
        drawCircle(SYRA_DUST.copy(alpha = alpha.coerceIn(0f, 1f)), radius = mote.radius * unit, center = Offset(x, y))
    }
}

// --- Pillret ---------------------------------------------------------------------------------

/**
 * Det limegula pillret bakom raden man står på: mitt på [centerY], [height]
 * högt, från [left] till [right]. Rent, utan sken runt. [lit] under 1: menyn
 * har inte markeringen (tv), och pillret lyser svagare.
 */
internal fun DrawScope.drawSyraPill(centerY: Float, height: Float, left: Float, right: Float, lit: Float) {
    val top = centerY - height / 2f
    val width = right - left
    val radius = height / 2f
    drawRoundRect(
        Brush.verticalGradient(0f to SYRA_HOT, 0.5f to SYRA_LIME, 1f to Color(0xFFB4E600), startY = top, endY = top + height),
        topLeft = Offset(left, top),
        size = Size(width, height),
        cornerRadius = CornerRadius(radius),
        alpha = 0.45f + 0.55f * lit,
    )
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

/** Filmernas loggor i Syra: i ett ljust limegult, som all annan text. */
internal val SYRA_LOGO_TINT: ColorFilter = ColorFilter.tint(SYRA_TEXT, BlendMode.SrcIn)

/**
 * Syra: kanten kring det markerade. En tunn limegul linje i formens kant,
 * stilla, utan sken. [alpha]: svagare kant (musen över).
 */
internal fun Modifier.syraEdge(width: Dp, shape: Shape, alpha: Float = 1f): Modifier = drawWithCache {
    val line = width.toPx()
    // Innanför kanten, som en vanlig ram: linjen klipps inte bort.
    val inner = Size((size.width - line).coerceAtLeast(1f), (size.height - line).coerceAtLeast(1f))
    val path = Path().apply {
        addOutline(shape.createOutline(inner, layoutDirection, this@drawWithCache))
        translate(Offset(line / 2f, line / 2f))
    }
    val edge = SYRA_LIME.copy(alpha = alpha)
    val stroke = Stroke(line)
    onDrawWithContent {
        drawContent()
        drawPath(path, edge, style = stroke)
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
    val fill by animateFloatAsState(if (lit) 1f else 0f, tween(240), label = "syra-knapp")
    val shape = RoundedCornerShape(50)
    val rest = when {
        !enabled -> SYRA_MUTED.copy(alpha = 0.5f)
        primary || selected -> SYRA_LIME
        else -> SYRA_TEXT
    }
    val color = androidx.compose.ui.graphics.lerp(rest, SYRA_INK, fill)
    Box(
        modifier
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
