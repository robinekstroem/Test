package se.norrsken.tv.desktop.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.player.VideoPlayer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.min

/*
 * Ridån i Premiär: röd sammet som ser verklig ut, ritad av skuggaren rida.agsl
 * (Skia i Windows, OpenGL ES på Shield) i varje bild medan den rör sig.
 *
 * På film- och seriesidorna står ridåerna samlade i kanterna och sidan står
 * mellan dem; de ritas en gång, i två smala ytor. När en film eller ett
 * avsnitt startas drar ridån för framför bilden medan filmen laddar, och när
 * bilden har kommit glider den isär: tyget samlas i veck vid framkanten och
 * följer med den, resten hänger stilla tills samlingen når fram, och
 * nederkanten släpar efter och gungar till när ridån stannar. Ridåerna samlas
 * utanför bilden, som på bio. Med ett annat utseende för menyn syns ingen ridå.
 */

/** Den samlade ridåns bredd nedtill, där den är bredast. Sidan flyttas in så mycket. */
@Composable
internal fun drapeWidth(): Dp = if (tvLayout) 80.dp else 56.dp

/** Hur långt ridåns skugga når in över sidan, i sidans höjder (som i rida.agsl). */
private const val SHADOW_REACH = 0.1f

/** Salongen innan ridån syns, och under ridåerna i kanterna om de inte kan ritas. */
private val THEATRE_DARK = Color(0xFF070203)

/** Så länge salongen tonas upp när ridån syns (ms): under tiden ridån står stängd. */
private const val LIGHTS_UP_MS = 320

/** Kommer ingen bild av ridån på så här länge (ingen OpenGL) går mörkret bort ändå. */
private const val START_TIMEOUT_MS = 900L


/**
 * Ridåns rörelse, räknad en gång (samma som ridaprov.py). Framkanten upptill
 * drivs som av en motor: kommer mjukt i gång, går jämnt och bromsar mjukt.
 * Nederkanten hänger i den som en pendel: släpar efter när ridån kommer i gång,
 * går före när den bromsar och gungar sedan till ro.
 */
internal object CurtainMotion {
    /** Stängd så här länge efter första bilden (s). */
    private const val HOLD = 0.4
    private const val MOVE = 2.6
    private const val RAMP_UP = 0.9
    private const val RAMP_DOWN = 1.0
    private const val SWING_HZ = 0.7
    /** Dämpningen mot skenan (vecken som gnider mot varandra) och mot luften. */
    private const val INNER = 0.3
    private const val AIR = 0.06
    private const val RATE = 960
    /** Var fjärde steg sparas: 240 värden i sekunden. */
    private const val KEEP = 4
    private const val SECONDS = 7.0

    private val tops: FloatArray
    private val lags: FloatArray

    /** Sekunder efter första bilden då ridån har stannat och slutat gunga. */
    val doneSeconds: Float

    init {
        val dt = 1.0 / RATE
        val moveSteps = (MOVE * RATE).toInt() + 1
        val speed = DoubleArray(moveSteps) { k -> smooth(0.0, RAMP_UP, k * dt) * (1.0 - smooth(MOVE - RAMP_DOWN, MOVE, k * dt)) }
        val total = speed.sum() * dt
        val omega = 2.0 * PI * SWING_HZ
        val count = (SECONDS * RATE).toInt()
        tops = FloatArray(count / KEEP + 1)
        lags = FloatArray(count / KEEP + 1)
        var top = 0.0
        var bottom = 0.0
        var swing = 0.0
        var last = 0
        for (k in 0 until count) {
            val t = k * dt
            val j = ((t - HOLD) * RATE).toInt()
            val v = if (t >= HOLD && j in 0 until moveSteps) speed[j] / total else 0.0
            val pull = -omega * omega * (bottom - top) - 2.0 * INNER * omega * (swing - v) - 2.0 * AIR * omega * swing
            swing += pull * dt
            bottom += swing * dt
            top = if (t >= HOLD) min(top + v * dt, 1.0) else 0.0
            if (k % KEEP == 0) {
                tops[k / KEEP] = top.toFloat()
                lags[k / KEEP] = (top - bottom).toFloat()
            }
            if (abs(top - bottom) > 0.003) last = k
        }
        tops[tops.lastIndex] = 1f
        lags[lags.lastIndex] = 0f
        doneSeconds = ((last + 1) * dt).toFloat()
    }

    private fun smooth(a: Double, b: Double, x: Double): Double {
        val t = ((x - a) / (b - a)).coerceIn(0.0, 1.0)
        return t * t * (3.0 - 2.0 * t)
    }

    private fun sample(values: FloatArray, seconds: Float): Float {
        val p = (seconds * RATE / KEEP).coerceAtLeast(0f)
        val i = p.toInt()
        if (i >= values.lastIndex) return values[values.lastIndex]
        return values[i] + (values[i + 1] - values[i]) * (p - i)
    }

    /** Framkanten upptill [seconds] efter första bilden: 0 stängd, 1 samlad i kanten. */
    fun top(seconds: Float): Float = sample(tops, seconds)

    /** Hur långt efter nederkanten är, i samma mått (plus: efter). */
    fun lag(seconds: Float): Float = sample(lags, seconds)
}

/**
 * En ridå som öppnas ([opening]) eller står samlad i kanterna. [gated]: ridån
 * står stängd tills [release] (filmen har börjat), och glider sedan isär.
 * [fixed]: förhandsbilderna, stilla där.
 *
 * Rörelsen har sin egen tid, som går fram med bilderna som ritas ([advance]):
 * stannar bilden en stund — tv:n byter till HDR, eller systemet tar en paus —
 * står ridån still och fortsätter sedan mjukt, i stället för att hoppa.
 */
internal class CurtainFx(val opening: Boolean, private val fixed: Float? = null, gated: Boolean = false) {
    @Volatile
    private var start = 0L

    /** -1: går av sig själv från första bilden. 0: väntar på [release]. Annars: när den släpptes. */
    @Volatile
    private var go = if (gated) 0L else -1L

    @Volatile
    private var finished = !opening

    /** Sekunder in i rörelsen. Bara tråden som ritar ändrar den. */
    @Volatile
    private var clock = 0f

    @Volatile
    private var lastFrame = 0L

    /** Första bilden ritas nu ([nanos], System.nanoTime). */
    fun begin(nanos: Long) {
        if (start == 0L) start = nanos
    }

    /** Filmen har börjat: ridån går upp nu. */
    fun release(nanos: Long) {
        if (go == 0L) go = nanos
    }

    /** Hoppar till slutet: ridån står samlad i kanterna. */
    fun finish() {
        finished = true
    }

    /** En bild ritas vid [nanos]: rörelsen går fram så långt, men högst [MAX_STEP_SECONDS] per bild. */
    fun advance(nanos: Long) {
        val from = when {
            go > 0L -> go
            go == 0L -> return
            else -> start
        }
        if (from == 0L) return
        val last = lastFrame
        if (last != 0L && nanos > last) clock += min((nanos - last) / 1e9f, MAX_STEP_SECONDS)
        if (nanos > last) lastFrame = nanos
    }

    fun open(): Float = fixed ?: if (finished) 1f else CurtainMotion.top(clock)

    fun lag(): Float = if (fixed != null || finished) 0f else CurtainMotion.lag(clock)

    /**
     * Har stannat och slutat gunga. Ritas inga bilder alls (något har gått fel)
     * räknas den som klar en stund efter att den borde ha varit det.
     */
    fun done(now: Long): Boolean = fixed == null && (
        finished ||
            clock >= CurtainMotion.doneSeconds ||
            (go > 0L && (now - go) / 1e9f > CurtainMotion.doneSeconds + SAFETY_SECONDS)
        )
}

/** Mest så här mycket av rörelsen per ritad bild (s): en tjugondels sekund. */
private const val MAX_STEP_SECONDS = 0.05f

/** Så länge efter den borde ha stannat räknas ridån som klar även om inget ritas (s). */
private const val SAFETY_SECONDS = 6f

/** Var en yta med ridån ligger på sidan och hur bred den samlade ridån är nedtill, i bildpunkter. */
internal data class CurtainPage(val x: Float, val y: Float, val width: Float, val height: Float, val stack: Float)

/** Förhandsbilderna: ridån som öppnas står stilla här (0 stängd, 1 öppen). Null: den står öppen. */
@Volatile
internal var curtainPreviewOpen: Float? = null

/**
 * Premiär: sidan mellan ridåerna. Innehållet flyttas in och ridåerna står
 * samlade i kanterna. Med ett annat utseende bara en vanlig ruta.
 */
@Composable
internal fun BetweenCurtains(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    if (!cinemaOn()) {
        Box(modifier, content = content)
        return
    }
    val drape = drapeWidth()
    BoxWithConstraints(modifier) {
        DrapeShadows(drape)
        Box(Modifier.fillMaxSize().padding(horizontal = drape), content = content)
        if (constraints.hasBoundedWidth && constraints.hasBoundedHeight && constraints.maxWidth > 0 && constraints.maxHeight > 0) {
            val stack = with(LocalDensity.current) { drape.toPx() }
            EdgeDrapes(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat(), stack)
        }
    }
}

/** Under ridåerna i kanterna: mörkt, som om de inte kan ritas eller inte hunnit. */
@Composable
private fun BoxScope.DrapeShadows(drape: Dp) {
    Box(
        Modifier.matchParentSize().drawBehind {
            val w = drape.toPx()
            val brush = Brush.verticalGradient(0f to THEATRE_DARK, 1f to Color(0xFF1E0306))
            drawRect(brush, topLeft = Offset.Zero, size = Size(w, size.height))
            drawRect(brush, topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
        },
    )
}

/** Ridåerna samlade i kanterna, i två smala ytor som ritas en gång. */
@Composable
private fun BoxScope.EdgeDrapes(width: Float, height: Float, stack: Float) {
    val still = remember { CurtainFx(opening = false) }
    val strip = min(ceil(stack + SHADOW_REACH * height + 2f), ceil(width / 2f))
    val stripWidth = with(LocalDensity.current) { strip.toDp() }
    CurtainView(
        still,
        CurtainPage(0f, 0f, width, height, stack),
        Modifier.align(Alignment.CenterStart).width(stripWidth).fillMaxHeight(),
        running = false,
        light = false,
        onDrawn = {},
    )
    CurtainView(
        still,
        CurtainPage(width - strip, 0f, width, height, stack),
        Modifier.align(Alignment.CenterEnd).width(stripWidth).fillMaxHeight(),
        running = false,
        light = false,
        onDrawn = {},
    )
}

/** Den tomma spelaren när förhandsbilderna inte har någon. */
private val NO_STATUS = kotlinx.coroutines.flow.MutableStateFlow(VideoPlayer.Status())

/**
 * Premiär: ridån framför bilden när en film eller ett avsnitt startas (se
 * AppState.curtainCall). Läggs ovanpå spelaren. Inget när spelaren ligger i
 * hörnet, eller när ridån redan gått upp.
 */
@Composable
internal fun PlayerCurtain(state: AppState) {
    val call = state.curtainCall
    if (call == 0 || state.curtainDone >= call || state.nowPlaying == null || state.miniPlayer) return
    key(call) { CurtainCall(state, call) }
}

/**
 * Ridån för en start: salongen mörk tills ridån syns, ridån stängd medan
 * filmen laddar (titeln tonar fram på den om det dröjer), och isär när bilden
 * har kommit — eller när filmen inte gick att starta, så att felet syns.
 * Ridåerna samlas utanför bilden; när de stannat tonas det sista bort.
 */
@Composable
private fun CurtainCall(state: AppState, call: Int) {
    val density = LocalDensity.current
    val stackDp = drapeWidth()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (!constraints.hasBoundedWidth || !constraints.hasBoundedHeight || constraints.maxWidth <= 0 || constraints.maxHeight <= 0) return@BoxWithConstraints
        val width = constraints.maxWidth.toFloat()
        val height = constraints.maxHeight.toFloat()
        val stack = with(density) { stackDp.toPx() }
        // Scenen är bredare än bilden: ridåerna samlas utanför, med skuggan.
        val margin = stack + 0.05f * height
        val page = CurtainPage(margin, 0f, width + 2f * margin, height, stack)
        val preview = if (SceneClock.frozen) curtainPreviewOpen else null
        val fx = remember { CurtainFx(opening = true, fixed = preview, gated = true) }
        var drawn by remember { mutableStateOf(false) }
        var released by remember { mutableStateOf(preview != null) }
        var stopped by remember { mutableStateOf(false) }
        val fade = remember { Animatable(1f) }

        val raw by (state.videoPlayer?.status ?: NO_STATUS).collectAsState()
        val status = raw.takeIf { it.session == state.playbackSession }
        val ready = status != null && status.hasVideo && (status.phase == VideoPlayer.Phase.PLAYING || status.phase == VideoPlayer.Phase.PAUSED)
        val failed = state.playerError != null || status?.phase == VideoPlayer.Phase.ERROR || status?.phase == VideoPlayer.Phase.ENDED
        // HDR och Dolby Vision: tv:n byter läge när bilden kommer och kan bli svart en stund.
        val hdr = status?.hdr == true
        LaunchedEffect(ready, failed, hdr) {
            if (released || !(ready || failed)) return@LaunchedEffect
            // Ridån väntar tills tv:n bytt läge, så att den går upp mjukt när bilden syns igen.
            if (ready && !failed && hdr) delay(HDR_SETTLE_MS)
            fx.release(System.nanoTime())
            released = true
        }
        if (preview == null) {
            LaunchedEffect(Unit) {
                // Kommer filmen aldrig i gång går ridån upp ändå efter en stund.
                withTimeoutOrNull(MAX_CLOSED_MS) { while (!released) withFrameNanos { } }
                if (!released) {
                    fx.release(System.nanoTime())
                    released = true
                }
                while (!fx.done(System.nanoTime())) withFrameNanos { }
                stopped = true
                fade.animateTo(0f, tween(FADE_OUT_MS))
                state.curtainFinished(call)
            }
        }
        // Försvinner ridån av något annat skäl (Tillbaka, bilden till hörnet, helskärm
        // i ett annat fönster) kommer den inte tillbaka för samma start.
        DisposableEffect(call) {
            onDispose { state.curtainFinished(call) }
        }
        Box(Modifier.matchParentSize().graphicsLayer { alpha = fade.value }) {
            // Stängd ritas den en gång; den ritas i varje bild först när den rör sig.
            CurtainView(fx, page, Modifier.matchParentSize(), running = preview == null && released && !stopped, light = hdr, onDrawn = { drawn = true })
            // Titeln på ridån medan filmen laddar, om det dröjer.
            val title = state.nowPlaying?.title
            if (preview == null && title != null) CurtainTitle(title, waiting = !released)
            // Salongen är mörk tills ridån syns, och tonas sedan upp.
            val dark = remember { Animatable(if (preview != null) 0f else 1f) }
            LaunchedEffect(drawn) {
                if (drawn) dark.animateTo(0f, tween(LIGHTS_UP_MS))
            }
            LaunchedEffect(Unit) {
                // Ingen bild av ridån (ingen OpenGL): mörkret går bort ändå.
                delay(START_TIMEOUT_MS)
                dark.animateTo(0f, tween(LIGHTS_UP_MS))
            }
            val shown by remember { derivedStateOf { dark.value > 0f } }
            if (shown) {
                Box(Modifier.matchParentSize().graphicsLayer { alpha = dark.value }.background(THEATRE_DARK))
            }
        }
    }
}

/** Filmens namn mitt på ridån medan den laddar: tonar fram om det dröjer, och bort när ridån går upp. */
@Composable
private fun BoxScope.CurtainTitle(title: String, waiting: Boolean) {
    var late by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(TITLE_AFTER_MS)
        late = true
    }
    val alpha by animateFloatAsState(if (waiting && late) 1f else 0f, tween(420), label = "ridå-titel")
    if (alpha <= 0.001f) return
    Column(
        Modifier.align(Alignment.Center).graphicsLayer { this.alpha = alpha },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        PremiereText(
            title.uppercase(java.util.Locale.forLanguageTag("sv-SE")),
            TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = if (tvLayout) 30.sp else 24.sp, letterSpacing = 6.sp),
        )
        Spacer(Modifier.height(14.dp))
        Box(Modifier.width(120.dp).height(1.dp).background(Brush.horizontalGradient(listOf(Color.Transparent, PREMIERE_GOLD, Color.Transparent))))
    }
}

/** HDR och Dolby Vision: så länge efter första bilden ridån väntar medan tv:n byter läge (ms). */
private const val HDR_SETTLE_MS = 2_800L

/** Så länge ridån står stängd som längst om filmen inte kommer i gång (ms). */
private const val MAX_CLOSED_MS = 15_000L

/** Titeln tonar fram på ridån om filmen inte börjat så här snabbt (ms). */
private const val TITLE_AFTER_MS = 900L

/** Det sista av ridån och skuggan tonas bort så här fort när den stannat (ms). */
private const val FADE_OUT_MS = 380
