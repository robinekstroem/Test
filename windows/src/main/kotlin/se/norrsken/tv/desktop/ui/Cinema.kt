package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

/*
 * Bion: när menyn har Premiär klär sig filmernas och seriernas sidor som en
 * biosalong, så att hela appen hänger ihop: ridåerna samlade i kanterna och
 * ridån som glider isär när man öppnar en film eller serie (Curtains.kt),
 * omslaget man står på i rött krom med en ljusglimt, titeln i Jost och Spela
 * i rött. Väljs ett annat utseende för menyn blir allt som vanligt.
 */

/** Premiär är valt för menyn: sidorna klär sig som en biosalong. */
@Composable
internal fun cinemaOn(): Boolean = LocalMenuStyle.current == MenuStyle.PREMIERE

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
