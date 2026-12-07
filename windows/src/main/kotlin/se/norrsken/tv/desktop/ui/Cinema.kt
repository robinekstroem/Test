package se.norrsken.tv.desktop.ui

import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.sp

/*
 * Bion: när menyn har Premiär klär sig filmernas och seriernas sidor som en
 * biosalong, så att hela appen hänger ihop: ridåerna samlade i kanterna och
 * ridån som glider isär när man öppnar en film eller serie (Curtains.kt).
 * Matt och lugnt: omslaget man står på får en tunn ram i elfenben, titlarna
 * står i Jost i elfenben och Spela i matt röd sammet. Väljs ett annat
 * utseende för menyn blir allt som vanligt.
 */

/** Premiär är valt för menyn: sidorna klär sig som en biosalong. */
@Composable
internal fun cinemaOn(): Boolean = LocalMenuStyle.current == MenuStyle.PREMIERE

/** Spela och andra huvudknappar: matt röd sammet, svagt ljusare upptill. */
internal val CINEMA_BUTTON: Brush = Brush.verticalGradient(
    0f to Color(0xFFB21A24),
    1f to Color(0xFF8E0F18),
)

/** Samma knapp markerad: lite ljusare, som när ljuset faller på den. */
internal val CINEMA_BUTTON_LIT: Brush = Brush.verticalGradient(
    0f to Color(0xFFCB2530),
    1f to Color(0xFFA3141E),
)

/** Titeln på film- och seriesidan när loggan saknas: Jost i elfenben, med en mjuk skugga. */
internal fun cinemaTitleStyle(base: TextStyle): TextStyle = base.copy(
    fontFamily = premiereFont,
    fontWeight = FontWeight.Medium,
    letterSpacing = 1.4.sp,
    color = PREMIERE_IVORY,
    shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 12f),
)

// --- Omslaget man står på --------------------------------------------------------------------

/** Ramen runt omslaget man står på: tunn och jämn, i elfenben (läggs efter clip). */
internal fun Modifier.cinemaFrame(width: Dp, shape: Shape): Modifier = drawWithContent {
    drawContent()
    drawOutline(
        shape.createOutline(size, layoutDirection, this),
        PREMIERE_IVORY,
        // Halva strecket hamnar utanför kortet och klipps bort.
        style = Stroke(width.toPx() * 2f),
    )
}
