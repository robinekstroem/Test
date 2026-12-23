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
 * Syra, ur Polarnatt (temat med samma namn på telefonen): svart och limegult,
 * stilrent. Bakom sidorna en mörk aura, som fotbollens kväll: limegula sken
 * som faller in snett uppifrån och andas sakta, och damm som stiger sakta i
 * ljuset (syra.agsl, LiveScene.SYRA). Menyn och kategorierna är bara svarta,
 * med text: raden man står på i limegult med en tunn limegul linje framför.
 */

internal val SYRA_LIME = Color(0xFFC8FF00)
internal val SYRA_HOT = Color(0xFFEEFF3A)
internal val SYRA_PALE = Color(0xFFF2FFC2)
internal val SYRA_TEXT = Color(0xFFF6FFE2)
internal val SYRA_MUTED = Color(0xFFA3AD86)
internal val SYRA_INK = Color(0xFF0A0C00)
internal val SYRA_NIGHT = Color(0xFF030400)
private val SYRA_DEEP = Color(0xFF1C2600)

/**
 * Syras tempo: allt som rör sig i temat (dammet, skenet som andas och scenen
 * bakom sidorna) går så här fort. Lugnt.
 */
internal const val SYRA_TEMPO = 0.72f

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
