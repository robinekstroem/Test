package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.platform.WindowsIntegration
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Hur brasan visas: bakom sidorna, dämpad, eller i helskärm. */
internal enum class FireLook { BACKDROP, FULL }

/**
 * Brasan: en riktig film av en lugn brasa ([FireVideo], hämtad en gång),
 * nedsaktad och varm i tonen redan i filmen. Bilden ur filmen syns medan
 * den hämtas. Bakom sidorna ([FireLook.BACKDROP]) är den mörkare, så att
 * texten syns, och tyst om inget annat valts; i helskärm med klockan om
 * den är vald. [video] false: bara bilden, när filmen spelas någon annanstans.
 */
@Composable
internal fun FireScene(state: AppState, look: FireLook, modifier: Modifier = Modifier, video: Boolean = true) {
    val film = state.fireFilm
    LaunchedEffect(film) { state.ensureFire() }
    val settings = state.fire
    val file = state.fireFile
    if (look == FireLook.FULL) {
        // I helskärm (tänd eller som skärmsläckare) får tv:n varken somna eller visa sin
        // egen skärmsläckare — i högst fyra timmar, sedan sköter den det som vanligt.
        LaunchedEffect(Unit) {
            val until = System.currentTimeMillis() + FIRE_AWAKE_MAX_MS
            try {
                while (System.currentTimeMillis() < until) {
                    WindowsIntegration.keepAwake(true)
                    delay(FIRE_AWAKE_CHECK_MS)
                }
            } finally {
                if (state.nowPlaying == null) WindowsIntegration.keepAwake(false)
            }
        }
    }
    Box(modifier.fillMaxSize().background(FIRE_BLACK)) {
        Artwork(candidates = listOf(film.stillUrl), modifier = Modifier.fillMaxSize(), maxSide = 1920)
        // Filmen spelas bara medan appen syns: inte i bakgrunden bakom Spotify eller hemskärmen.
        if (file != null && video && state.appVisible) {
            val volume = if (look == FireLook.BACKDROP && !settings.backdropSound) 0f else settings.volume / 100f
            // Eget lager: en ny bild i filmen ritar inte om resten av brasan.
            FireVideo(file, volume, Modifier.fillMaxSize().graphicsLayer())
        }
        if (look == FireLook.BACKDROP) {
            // Sidorna ovanpå behöver lugn bakgrund: mörkare, mest upptill där rubrikerna står.
            Spacer(
                Modifier.fillMaxSize().background(
                    Brush.verticalGradient(0f to BACKDROP_DIM_TOP, 0.55f to BACKDROP_DIM, 1f to BACKDROP_DIM_BOTTOM),
                ),
            )
        } else {
            if (settings.clock) {
                // Ett mjukt mörker i hörnet bakom klockan: den syns också över de ljusaste lågorna.
                Spacer(
                    Modifier.fillMaxSize().drawWithCache {
                        val corner = Offset(size.width, 0f)
                        val shade = Brush.radialGradient(
                            0f to Color.Black.copy(alpha = CLOCK_SHADE),
                            0.55f to Color.Black.copy(alpha = CLOCK_SHADE * 0.45f),
                            1f to Color.Transparent,
                            center = corner,
                            radius = size.minDimension * 0.62f,
                        )
                        onDrawBehind { drawRect(shade) }
                    },
                )
                FireClock(Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 52.dp))
            }
            FireStatus(state, Modifier.align(Alignment.BottomEnd).padding(end = 52.dp, bottom = 36.dp))
        }
    }
}

/**
 * Brasan i helskärm, tänd från menyn (Brasa) eller Inställningar. Tonas fram
 * och bort; en tangent eller ett klick släcker den (se AppRoot).
 */
@Composable
internal fun FireOverlay(state: AppState) {
    FireScene(
        state,
        FireLook.FULL,
        Modifier.pointerInput(Unit) { detectTapGestures { state.putOutFire() } },
    )
}

/**
 * Skärmsläckaren med brasan i stället för omslagsväggen: tonas fram över
 * sidan, och när den täcker allt slutar sidan bakom att ritas. En knapp
 * tonar bort den igen, och gör inget annat.
 */
@Composable
internal fun FireSaver(state: AppState, saver: SaverControl) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val quietSince = state.lastInputAt
        fun awake() = saver.wake || state.lastInputAt != quietSince
        try {
            val fadeIn = launch { shown.animateTo(1f, tween(SAVER_FIRE_IN_MS)) }
            while (fadeIn.isActive && !awake()) delay(50)
            if (!awake()) {
                saver.covering = true
                while (!awake() && state.appVisible) delay(50)
            }
            fadeIn.cancel()
            saver.covering = false
            if (state.appVisible) shown.animateTo(0f, tween(SAVER_FIRE_OUT_MS))
        } finally {
            saver.stop()
        }
    }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }) {
        FireScene(state, FireLook.FULL)
    }
}

/** Klockan i hörnet: tiden stort och tunt, dagen under. */
@Composable
private fun FireClock(modifier: Modifier) {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000L - System.currentTimeMillis() % 1_000L)
        }
    }
    val shadow = Shadow(Color.Black.copy(alpha = 0.6f), Offset(0f, 2f), 12f)
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            now.format(CLOCK_FORMAT),
            style = MaterialTheme.typography.displayLarge.copy(fontWeight = FontWeight.Light, fontSize = 84.sp, shadow = shadow),
            color = CLOCK_WARM.copy(alpha = 0.88f),
        )
        Text(
            now.format(DAY_FORMAT).replaceFirstChar { it.uppercase(SWEDISH_LOCALE) },
            style = MaterialTheme.typography.titleMedium.copy(shadow = shadow),
            color = CLOCK_WARM.copy(alpha = 0.72f),
        )
    }
}

/** Medan filmen hämtas: hur långt den kommit. Gick det inte, varför. */
@Composable
private fun FireStatus(state: AppState, modifier: Modifier) {
    val progress = state.fireProgress
    val text = when {
        state.fireFile != null -> null
        state.fireError != null -> state.fireError
        progress != null -> "Brasan hämtas … ${(progress * 100).toInt()} %"
        else -> null
    }
    if (text != null) {
        Text(
            text,
            modifier = modifier,
            style = MaterialTheme.typography.bodyLarge.copy(shadow = Shadow(Color.Black, Offset(0f, 1f), 8f)),
            color = CLOCK_WARM.copy(alpha = 0.8f),
        )
    }
}

private val FIRE_BLACK = Color(0xFF0B0604)
private val BACKDROP_DIM_TOP = Color.Black.copy(alpha = 0.72f)
private val BACKDROP_DIM = Color.Black.copy(alpha = 0.61f)
private val BACKDROP_DIM_BOTTOM = Color.Black.copy(alpha = 0.53f)
/** Hur mörkt det är i hörnet bakom klockan. */
private const val CLOCK_SHADE = 0.55f
/** Klockans vita, lite varmt: den hör till brasan. */
private val CLOCK_WARM = Color(0xFFFFF1E2)

private val SWEDISH_LOCALE: Locale = Locale.forLanguageTag("sv-SE")
private val CLOCK_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", SWEDISH_LOCALE)
private val DAY_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE d MMMM", SWEDISH_LOCALE)

/** Skärmsläckaren: tonas fram långsamt, bort fort. */
private const val SAVER_FIRE_IN_MS = 1_600
private const val SAVER_FIRE_OUT_MS = 500
/** Så länge brasan i helskärm håller tv:n vaken: fyra timmar, som tv:ns egen energisparfunktion. */
private const val FIRE_AWAKE_MAX_MS = 4L * 60L * 60L * 1_000L
private const val FIRE_AWAKE_CHECK_MS = 30_000L
