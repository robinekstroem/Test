package se.norrsken.tv.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.flow.first
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/*
 * Syra, del två: temat i allt man gör, inte bara i färgerna. Djupt svart, och
 * limegult som lyser ur mörkret.
 *
 *  - Följeljuset: ett limegult sken bakom det man står på, som glider efter
 *    markeringen genom hela appen. Scenen bakom förskjuts en aning åt andra
 *    hållet, så att det blir djup.
 *  - Syrabadet: omslag och bilder ligger mörka, i svart och limegult, tills
 *    man står på dem. Då tänds de i full färg.
 *  - Ekot: titeln i jätteformat, bara konturen, bakom sidan och ut över kanten.
 *  - Löpsedeln: ett smalt band längst ner på Hem, med det som händer just nu.
 *  - Klisterlappen: betyget på film- och seriesidan, runt och limegult.
 */

// --- Syrabadet -------------------------------------------------------------------------------

/**
 * Mörkt med hård kontrast: det mörka i bilden blir svart, och bara det ljusaste
 * lyser i ett dovt limegult. Ljusstyrkan sträcks ([WASH_CONTRAST]) och
 * trycks ner ([WASH_CRUSH]), så att skuggorna går ihop till svart.
 */
private val WASH_LIGHT = floatArrayOf(0.52f, 0.68f, 0.05f)
private const val WASH_CONTRAST = 1.75f
private const val WASH_CRUSH = 0.66f

/** Så mycket av bildens egna färger som lyser igenom i mörkret. */
private const val WASH_KEEP = 0.03f

/** Hur lång tid det tar att tändas (och släckas). */
private const val WASH_MS = 300

/** Stegen mellan mörkt och full färg: lika många filter, gjorda en gång. */
private const val WASH_STEPS = 16

/**
 * Duotonen som färgmatris: ljusstyrkan (L) blir [light] gånger
 * ([contrast] · L − [crush]), och [keep] av bildens egna färger läggs till.
 */
internal fun syraDuotone(light: FloatArray, contrast: Float, crush: Float, keep: Float): ColorMatrix {
    val v = FloatArray(20)
    val wash = 1f - keep
    for (c in 0 until 3) {
        val s = wash * light[c] * contrast
        v[c * 5 + 0] = s * 0.2126f
        v[c * 5 + 1] = s * 0.7152f
        v[c * 5 + 2] = s * 0.0722f
        v[c * 5 + c] += keep
        v[c * 5 + 4] = -wash * light[c] * crush * 255f
    }
    v[18] = 1f
    return ColorMatrix(v)
}

private val WASH_FILTERS: Array<ColorFilter> = run {
    val dark = syraDuotone(WASH_LIGHT, WASH_CONTRAST, WASH_CRUSH, WASH_KEEP).values
    val identity = ColorMatrix().values
    Array(WASH_STEPS) { k ->
        val lit = k / WASH_STEPS.toFloat()
        ColorFilter.colorMatrix(ColorMatrix(FloatArray(20) { i -> dark[i] + (identity[i] - dark[i]) * lit }))
    }
}

/**
 * Syrabadet för ett omslag eller en bild: mörk i svart och limegult, och i
 * full färg när [lit] (markeringen eller musen står där). Övergången tar en
 * kort stund, som när ett ljus tänds. Null utanför Syra, och när bilden lyser.
 */
@Composable
internal fun syraWash(lit: Boolean): ColorFilter? {
    if (!syraOn()) return null
    val shown by animateFloatAsState(if (lit) 1f else 0f, tween(WASH_MS, easing = FastOutSlowInEasing), label = "syrabad")
    val step = (shown * WASH_STEPS).roundToInt()
    return if (step >= WASH_STEPS) null else WASH_FILTERS[step.coerceAtLeast(0)]
}

// --- Följeljuset -----------------------------------------------------------------------------

/**
 * Var det markerade står. Det som har Syras kant anmäler sig här medan det är
 * markerat ([syraBeacon]); ljuset ([SyraFocusLight]) glider dit.
 */
internal object SyraLight {
    /** Det markerade, i rotens bildpunkter. Null: inget med Syras kant är markerat. */
    var target by mutableStateOf<Rect?>(null)
        private set
    private var owner: Any? = null

    fun show(who: Any, bounds: Rect) {
        owner = who
        if (target != bounds) target = bounds
    }

    fun hide(who: Any) {
        if (owner === who) {
            owner = null
            target = null
        }
    }

    /**
     * Scenens förskjutning (uView, scenens enheter), när ljuset står åt sidan.
     * Läses av den som ritar scenen, varje bildruta, också på grafikkortets tråd.
     */
    @Volatile var shiftX = 0f
    @Volatile var shiftY = 0f
}

/** Syra: ljuset följer det här så länge det finns (det markerade). */
internal fun Modifier.syraBeacon(): Modifier = composed {
    val token = remember { Any() }
    DisposableEffect(token) { onDispose { SyraLight.hide(token) } }
    onGloballyPositioned { coordinates ->
        if (coordinates.isAttached) SyraLight.show(token, coordinates.boundsInRoot())
    }
}

/** En kritiskt dämpad fjäder, steg för steg (implicit Euler: stabil vid alla steg). */
private class LightSpring {
    var value = 0f
    var velocity = 0f

    fun step(goal: Float, dt: Float, omega: Float) {
        val f = 1f + 2f * dt * omega
        val hoo = dt * omega * omega
        val hhoo = dt * hoo
        val inv = 1f / (f + hhoo)
        val x = (f * value + dt * velocity + hhoo * goal) * inv
        velocity = (velocity + hoo * (goal - value)) * inv
        value = x
    }

    fun snap(goal: Float) {
        value = goal
        velocity = 0f
    }

    fun settled(goal: Float, eps: Float): Boolean = abs(goal - value) < eps && abs(velocity) < eps * 6f
}

/** Ljusets läge, som ritas. */
private class LightPose {
    val x = LightSpring()
    val y = LightSpring()
    val w = LightSpring()
    val h = LightSpring()
    val shiftX = LightSpring()
    val shiftY = LightSpring()
    var alpha = 0f
    var hiddenFor = 0f
}

/** Hur snabbt ljuset följer: läget, storleken och scenen bakom (lugnast). */
private const val LIGHT_OMEGA = 10f
private const val LIGHT_SIZE_OMEGA = 12f
private const val SHIFT_OMEGA = 3.2f

/** Så långt ljuset når utanför det markerade. */
private val LIGHT_REACH = 120.dp

/** Scenens förskjutning när ljuset står längst ut åt sidan, upptill eller nertill. */
private const val SHIFT_X = 0.46f
private const val SHIFT_Y = 0.32f

/** Ljuset bakom det markerade: starkast närmast kanten, och sedan ut i mörkret. */
private val LIGHT_STOPS: Array<Pair<Float, Color>> = arrayOf(
    0f to SYRA_LIME.copy(alpha = 0.36f),
    0.40f to SYRA_LIME.copy(alpha = 0.30f),
    0.52f to SYRA_LIME.copy(alpha = 0.16f),
    0.68f to SYRA_LIME.copy(alpha = 0.055f),
    0.84f to SYRA_LIME.copy(alpha = 0.014f),
    1f to Color.Transparent,
)

/**
 * Syra: ljuset bakom sidorna. Glider efter markeringen som en fjäder (också
 * när det markerade rullar), tonar bort när inget med Syras kant är markerat,
 * och förskjuter scenen bakom en aning åt andra hållet. Ritas bara när det rör
 * sig; i eget lager, så att resten av skärmen inte ritas om.
 */
@Composable
internal fun SyraFocusLight(modifier: Modifier = Modifier) {
    val pose = remember { LightPose() }
    var frame by remember { mutableLongStateOf(0L) }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var area by remember { mutableStateOf(Size.Zero) }
    DisposableEffect(Unit) {
        onDispose {
            SyraLight.shiftX = 0f
            SyraLight.shiftY = 0f
        }
    }
    LaunchedEffect(Unit) {
        var last = 0L
        while (true) {
            val target = SyraLight.target
            val space = area
            val shiftGoalX = if (target != null && space.width > 0f) ((target.center.x - origin.x) / space.width - 0.5f) * SHIFT_X else pose.shiftX.value
            val shiftGoalY = if (target != null && space.height > 0f) -((target.center.y - origin.y) / space.height - 0.5f) * SHIFT_Y else pose.shiftY.value
            val resting = if (target == null) {
                pose.alpha <= 0f && pose.shiftX.settled(shiftGoalX, 0.002f) && pose.shiftY.settled(shiftGoalY, 0.002f)
            } else {
                pose.alpha >= 1f &&
                    pose.x.settled(target.center.x, 0.5f) && pose.y.settled(target.center.y, 0.5f) &&
                    pose.w.settled(target.width, 0.5f) && pose.h.settled(target.height, 0.5f) &&
                    pose.shiftX.settled(shiftGoalX, 0.002f) && pose.shiftY.settled(shiftGoalY, 0.002f)
            }
            if (resting) {
                // Stilla: vänta tills markeringen flyttas (eller rullar).
                snapshotFlow { SyraLight.target to area }.first { (t, a) -> t != target || a != space }
                last = 0L
                continue
            }
            withFrameNanos { now ->
                // Fjädern är stabil vid alla steg: ett långt steg (en hackande bildruta) tar ikapp direkt.
                val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0.001f, 0.25f)
                last = now
                if (target == null) {
                    // Markeringen kan vara på väg till något annat: vänta en stund innan ljuset tonar bort.
                    pose.hiddenFor += dt
                    if (pose.hiddenFor > 0.16f) pose.alpha = (pose.alpha - dt / 0.45f).coerceAtLeast(0f)
                } else {
                    pose.hiddenFor = 0f
                    if (pose.alpha <= 0.02f) {
                        // Ljuset tänds där markeringen står, i stället för att glida dit från förra stället.
                        pose.x.snap(target.center.x)
                        pose.y.snap(target.center.y)
                        pose.w.snap(target.width)
                        pose.h.snap(target.height)
                    }
                    pose.alpha = (pose.alpha + dt / 0.28f).coerceAtMost(1f)
                    pose.x.step(target.center.x, dt, LIGHT_OMEGA)
                    pose.y.step(target.center.y, dt, LIGHT_OMEGA)
                    pose.w.step(target.width, dt, LIGHT_SIZE_OMEGA)
                    pose.h.step(target.height, dt, LIGHT_SIZE_OMEGA)
                }
                pose.shiftX.step(shiftGoalX, dt, SHIFT_OMEGA)
                pose.shiftY.step(shiftGoalY, dt, SHIFT_OMEGA)
                SyraLight.shiftX = pose.shiftX.value
                SyraLight.shiftY = pose.shiftY.value
                frame++
            }
        }
    }
    Spacer(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                origin = it.positionInRoot()
                area = it.size.toSize()
            }
            .graphicsLayer()
            .drawBehind {
                // Läses här, så att bara ljuset ritas om när det rör sig.
                if (frame < 0L) return@drawBehind
                val alpha = pose.alpha
                if (alpha <= 0.003f) return@drawBehind
                val center = Offset(pose.x.value - origin.x, pose.y.value - origin.y)
                val reach = LIGHT_REACH.toPx()
                val rx = max(pose.w.value, 1f) / 2f + reach
                val ry = max(pose.h.value, 1f) / 2f + reach
                val r = max(rx, ry)
                withTransform({ scale(rx / r, ry / r, center) }) {
                    drawCircle(Brush.radialGradient(*LIGHT_STOPS, center = center, radius = r), radius = r, center = center, alpha = alpha)
                }
                // Långt ut: ett svagt sken, som ljus i rök.
                val far = r * 2.4f
                drawCircle(
                    Brush.radialGradient(0f to SYRA_LIME.copy(alpha = 0.06f), 1f to Color.Transparent, center = center, radius = far),
                    radius = far,
                    center = center,
                    alpha = alpha,
                )
            },
    )
}

// --- Ekot ------------------------------------------------------------------------------------

/** Övertoningen när ekot byter titel. */
private const val ECHO_MS = 650

/** Antons versaler är så här höga, delat med teckenstorleken. */
private const val ANTON_CAP = 0.74f

/**
 * Syra: [text] som ett eko i jätteformat bakom sidan. Bara konturen, i
 * limegult som tonar ut åt höger, från [start] (del av bredden) och ut över
 * kanten; versalerna [capHeight] höga, med mitten på [centerY] (del av höjden).
 * Byts med en mjuk övertoning. Ritas en gång, i eget lager.
 */
@Composable
internal fun SyraEcho(
    text: String?,
    modifier: Modifier = Modifier,
    capHeight: Dp = 210.dp,
    start: Float = 0.5f,
    centerY: Float = 0.5f,
    alpha: Float = 0.3f,
) {
    Crossfade(targetState = text?.trim()?.uppercase()?.ifEmpty { null }, animationSpec = tween(ECHO_MS), modifier = modifier, label = "syraeko") { shown ->
        if (shown != null) EchoText(shown, capHeight, start, centerY, alpha)
    }
}

@Composable
private fun EchoText(text: String, capHeight: Dp, start: Float, centerY: Float, alpha: Float) {
    val measurer = rememberTextMeasurer(cacheSize = 2)
    Spacer(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithCache {
                val fontPx = capHeight.toPx() / ANTON_CAP
                val style = TextStyle(fontFamily = menuDisplayFont, fontSize = fontPx.toSp(), letterSpacing = (fontPx * 0.02f).toSp())
                val layout = measurer.measure(text, style = style, softWrap = false, maxLines = 1)
                val left = size.width * start
                // Versalernas mitt: under textradens mitt, där versalerna står.
                val top = size.height * centerY - layout.firstBaseline + capHeight.toPx() / 2f
                val reach = max(layout.size.width.toFloat(), size.width - left)
                val brush = Brush.horizontalGradient(
                    0f to SYRA_LIME.copy(alpha = alpha),
                    0.45f to SYRA_LIME.copy(alpha = alpha * 0.6f),
                    1f to SYRA_LIME.copy(alpha = 0f),
                    startX = 0f,
                    endX = reach,
                )
                val stroke = Stroke(width = 1.6.dp.toPx())
                onDrawBehind {
                    drawText(layout, brush = brush, topLeft = Offset(left, top), drawStyle = stroke)
                }
            },
    )
}

// --- Löpsedeln -------------------------------------------------------------------------------

/** En nyhet i löpsedeln: [label] i limegult, [text] efter i ljust. */
internal class TickerItem(val label: String, val text: String)

/** Löpsedelns höjd, och hur fort texten går (per sekund). */
internal val TICKER_HEIGHT = 38.dp
private val TICKER_SPEED = 46.dp

private val TICKER_LABEL = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 2.2.sp)
private val TICKER_TEXT = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Medium, fontSize = 15.sp, letterSpacing = 1.4.sp)

/**
 * Syra: löpsedeln, ett smalt svart band med limegul kant upptill, där det som
 * händer just nu glider förbi från höger till vänster. Rör sig bara när
 * [running]; flyttas som ett lager, så att texten aldrig ritas om.
 */
@Composable
internal fun SyraTicker(items: List<TickerItem>, running: Boolean, modifier: Modifier = Modifier) {
    if (items.isEmpty()) return
    var span by remember(items) { mutableFloatStateOf(0f) }
    var width by remember { mutableIntStateOf(0) }
    val offset = remember { mutableFloatStateOf(0f) }
    val speed = with(LocalDensity.current) { TICKER_SPEED.toPx() }
    LaunchedEffect(running, span) {
        if (!running || span <= 0f) return@LaunchedEffect
        var last = 0L
        while (true) {
            withFrameNanos { now ->
                if (last != 0L) {
                    val dt = ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                    offset.floatValue = (offset.floatValue + speed * dt) % span
                }
                last = now
            }
        }
    }
    // Så många varv av texten att bandet alltid är fullt, också när ett varv går ut till vänster.
    val copies = if (span <= 0f || width <= 0) 2 else (ceil(width / span).toInt() + 1).coerceIn(2, 12)
    Box(
        modifier
            .fillMaxWidth()
            .height(TICKER_HEIGHT)
            .onSizeChanged { width = it.width }
            .clipToBounds()
            .drawBehind {
                drawRect(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.86f), 1f to Color.Black.copy(alpha = 0.96f)))
                val line = 1.dp.toPx()
                drawRect(SYRA_LIME.copy(alpha = 0.55f), size = Size(size.width, line))
                drawRect(
                    Brush.verticalGradient(0f to SYRA_LIME.copy(alpha = 0.10f), 1f to Color.Transparent, startY = line, endY = size.height * 0.7f),
                    topLeft = Offset(0f, line),
                    size = Size(size.width, size.height * 0.7f),
                )
            },
    ) {
        Row(
            Modifier
                .align(Alignment.CenterStart)
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .graphicsLayer { translationX = -offset.floatValue },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(copies) { copy ->
                Row(
                    if (copy == 0) Modifier.onSizeChanged { span = it.width.toFloat() } else Modifier,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items.forEach { item -> TickerEntry(item) }
                }
            }
        }
    }
}

@Composable
private fun TickerEntry(item: TickerItem) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        // Etiketten som en limegul skylt med svarta versaler, som i en sportsändning.
        Text(
            item.label.uppercase(),
            style = TICKER_LABEL,
            color = SYRA_INK,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .clip(RoundedCornerShape(4.dp))
                .background(SYRA_LIME)
                .padding(horizontal = 9.dp, vertical = 2.dp),
        )
        Spacer(Modifier.width(14.dp))
        Text(item.text.uppercase(), style = TICKER_TEXT, color = SYRA_TEXT, maxLines = 1, softWrap = false, overflow = TextOverflow.Clip)
        Spacer(Modifier.width(28.dp))
        // En liten limegul romb mellan nyheterna.
        Box(Modifier.rotate(45f).size(6.dp).background(SYRA_LIME))
        Spacer(Modifier.width(28.dp))
    }
}

// --- Klisterlappen och fakta -----------------------------------------------------------------

/** Fakta i Syra: smala, feta versaler. */
internal val SYRA_FACTS_STYLE = TextStyle(fontFamily = menuCondensedFont, fontWeight = FontWeight.Bold, fontSize = 17.sp, letterSpacing = 1.6.sp)

/**
 * Syra: en rad med fakta som "2015  ·  ★ 7,0  ·  Drama" i versaler, med
 * limegula snedstreck emellan och stjärnan i limegult.
 */
internal fun syraFactsLine(text: String): AnnotatedString = buildAnnotatedString {
    text.split('·').map { it.trim() }.filter { it.isNotEmpty() }.forEachIndexed { index, part ->
        if (index > 0) withStyle(SpanStyle(color = SYRA_LIME)) { append("   /   ") }
        val star = part.indexOf('★')
        if (star >= 0) {
            append(part.substring(0, star).uppercase())
            withStyle(SpanStyle(color = SYRA_LIME)) { append("★") }
            append(part.substring(star + 1).uppercase())
        } else {
            append(part.uppercase())
        }
    }
}

/**
 * Syra: betyget som en rund limegul klisterlapp, lite snett, med svart text
 * och ett grönt sken runt. Sedan år, genre och längd i smala versaler, med
 * limegula snedstreck emellan.
 */
@Composable
internal fun SyraFacts(parts: List<String>, score: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (score != null) {
            SyraRatingSticker(score)
            Spacer(Modifier.width(18.dp))
        }
        if (parts.isNotEmpty()) {
            Text(
                buildAnnotatedString {
                    parts.forEachIndexed { index, part ->
                        if (index > 0) withStyle(SpanStyle(color = SYRA_LIME)) { append("   /   ") }
                        append(part.uppercase())
                    }
                },
                style = SYRA_FACTS_STYLE.copy(fontSize = 18.sp, letterSpacing = 1.8.sp),
                color = SYRA_TEXT,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
internal fun SyraRatingSticker(score: String, modifier: Modifier = Modifier) {
    Box(
        modifier
            .rotate(-9f)
            .size(66.dp)
            .glow(SYRA_LIME.copy(alpha = 0.42f), CircleShape, 26.dp)
            .clip(CircleShape)
            .background(Brush.verticalGradient(0f to SYRA_HOT, 1f to SYRA_LIME)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            Icon(Glyphs.Star, contentDescription = "Betyg", tint = SYRA_INK, modifier = Modifier.size(13.dp))
            Text(
                score,
                style = TextStyle(fontFamily = menuDisplayFont, fontSize = 24.sp, lineHeight = 25.sp),
                color = SYRA_INK,
                maxLines = 1,
            )
        }
    }
}
