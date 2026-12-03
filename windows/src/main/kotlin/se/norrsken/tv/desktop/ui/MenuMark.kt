package se.norrsken.tv.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import se.norrsken.tv.desktop.AppState
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/*
 * Det som står högst upp i Premiär-menyn, bredvid klockan: Tv-märket (appens
 * eget, i rött krom, se PremiereEmblem), en egen bild eller inget.
 *
 * Den egna bilden anpassas en gång när den läses in, så att den smälter in i
 * menyn i stället för att ligga som en ruta ovanpå: en svart eller mörk
 * bakgrund blir genomskinlig så att det ljusa lyser som på bioduken och diset
 * tonar ut runt loggan, en enfärgad bakgrund runt loggan tas bort (samma färg
 * inne i loggan blir kvar), mörk text direkt mot menyn ljusas upp, ett foto
 * tonar ut mot kanterna, och tomma kanter klipps bort så att bilden fyller
 * sin plats.
 */

/** Högst upp i Premiär-menyn. */
enum class MenuMark(val label: String) {
    TV("Tv-märket"),
    OWN("Egen bild"),
    NONE("Inget"),
}

internal object MenuLogo {
    /** Längsta sidan när bilden läses in: skarpt i menyn och lätt att räkna på, även på Shield. */
    private const val MAX_SIDE = 720

    @Volatile private var cache: Pair<String, ImageBitmap>? = null

    /** Bilden om den redan är framräknad, annars null. */
    fun cached(path: String): ImageBitmap? = cache?.takeIf { it.first == path }?.second

    /** Den anpassade bilden, eller null om filen inte går att läsa. Körs på en bakgrundstråd. */
    fun load(path: String): ImageBitmap? {
        cached(path)?.let { return it }
        val image = runCatching { prepare(File(path).readBytes()) }.getOrNull() ?: return null
        cache = path to image
        return image
    }

    fun prepare(bytes: ByteArray): ImageBitmap = prepare(Images.decodeFile(bytes, MAX_SIDE))

    fun prepare(image: ImageBitmap): ImageBitmap {
        val width = image.width
        val height = image.height
        val pixels = IntArray(width * height)
        image.readPixels(pixels)
        val melted = meltIntoMenu(pixels, width, height)
        return imageFromArgb(melted.pixels, melted.width, melted.height)
    }
}

/** Den egna bilden medan den läses in ([loading]), och sedan bilden eller null om den inte gick. */
internal class MenuLogoState(val image: ImageBitmap?, val loading: Boolean)

private val NO_LOGO = MenuLogoState(null, loading = false)

private fun logoNow(path: String?): MenuLogoState = when (path) {
    null -> NO_LOGO
    else -> MenuLogo.cached(path)?.let { MenuLogoState(it, loading = false) } ?: MenuLogoState(null, loading = true)
}

/** Den egna bilden för [path], framräknad i bakgrunden. Null: ingen bild. */
@Composable
internal fun rememberMenuLogo(path: String?): MenuLogoState {
    val logo by produceState(logoNow(path), path) {
        val now = logoNow(path)
        value = now
        if (path != null && now.loading) {
            value = MenuLogoState(withContext(Dispatchers.IO) { MenuLogo.load(path) }, loading = false)
        }
    }
    return logo
}

/**
 * Märket i sin ruta, mot vänsterkanten: den egna bilden om den finns, annars
 * Tv-märket. Medan bilden läses in står rutan tom, så att märket inte blinkar förbi.
 */
@Composable
internal fun PremiereMarkBox(logo: MenuLogoState, phase: State<Float>, emblemSize: TextUnit, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        val image = logo.image
        when {
            image != null -> MenuLogoImage(image, phase, Modifier.fillMaxSize())
            logo.loading -> Unit
            else -> PremiereEmblem(phase, emblemSize)
        }
    }
}

/**
 * Den egna bilden, så stor den får plats utan att beskäras. Samma ljusglimt
 * som över menyns namn sveper över den då och då; bara där bilden syns.
 */
@Composable
internal fun MenuLogoImage(image: ImageBitmap, phase: State<Float>, modifier: Modifier = Modifier) {
    Image(
        bitmap = image,
        contentDescription = null,
        alignment = Alignment.CenterStart,
        contentScale = ContentScale.Fit,
        filterQuality = FilterQuality.High,
        modifier = modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val p = (phase.value * 4f + 0.15f) % 1f
                val x = (p * 2.4f - 0.7f) * size.width
                val slant = size.height
                drawRect(
                    Brush.linearGradient(
                        listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                        start = Offset(x - slant, 0f),
                        end = Offset(x + slant * 0.3f, size.height),
                    ),
                    blendMode = BlendMode.SrcAtop,
                )
            },
    )
}

/**
 * Toppen av Premiär-menyn i liten skala, för Inställningar: klockan och märket
 * eller den egna bilden på scenen, så att man ser hur bilden lägger sig.
 * Står still, så att inget ritas om i onödan.
 */
@Composable
internal fun PremiereMarkPreview(state: AppState, modifier: Modifier = Modifier) {
    // Här står ljusglimtarna utanför bilden och namnet, och klockans stjärnglimt lyser.
    val phase = remember { mutableFloatStateOf(0.22f) }
    val logo = rememberMenuLogo(if (state.menuMark == MenuMark.OWN) state.menuLogo else null)
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .drawBehind { drawPremiereStage(0.3f) }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            PremiereRingClock("20:45", phase, size = 88.dp, fontSize = 17f)
            Spacer(Modifier.width(12.dp))
            if (state.menuMark == MenuMark.NONE) {
                ChromeText(
                    "TORSDAG",
                    TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = 17.sp, letterSpacing = 3.6.sp),
                    glow = 0.75f,
                    sweep = phase,
                )
            } else {
                PremiereMarkBox(logo, phase, 34.sp, Modifier.width(196.dp).height(72.dp))
            }
        }
        if (state.menuMark == MenuMark.OWN && state.menuLogo == null) {
            Text(
                "Ingen bild vald än",
                style = TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.6.sp),
                color = PREMIERE_ROSE.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

// --- Anpassningen -------------------------------------------------------------------------

/** Bildpunkter som ARGB utan förmultiplicerad alfa, rad för rad. */
internal class LogoPixels(val pixels: IntArray, val width: Int, val height: Int)

/** Kantens bredd, av den kortaste sidan. */
private const val EDGE_BAND = 0.03f

/** Så lite får kantens färger skilja sig för att räknas som en enda färg. */
private const val FLAT_SPREAD = 0.05

/** En ljus kant som skiljer sig lite mer (en mjuk övertoning) räknas också som bakgrund att ta bort. */
private const val LIGHT_SPREAD = 0.12

/** Under så här ljus kant (den starkaste färgen i snitt) räknas bakgrunden som mörk. */
private const val DARK_EDGE = 0.6

/** Över så här ljus kant kan en mjuk övertoning tas bort som bakgrund. */
private const val LIGHT_EDGE = 0.75

/** En enfärgad bakgrund mörkare än så här behandlas som mörk: sken runt loggan får lysa. */
private const val DARK_KEY = 0.15

/** Hur nära bakgrundsfärgen en punkt ska vara för att höra till bakgrunden (största skillnaden i en kanal). */
private const val FLAT_TOLERANCE = 0.12f

/** Det svagaste som blir kvar av en mörk bakgrund; svagare blir genomskinligt (brus i jpeg). */
private const val DARK_FLOOR = 0.04f

/** Dis och sken dämpas lite mer än det som lyser starkt, så att loggan står ut. */
private const val HAZE_GAMMA = 1.3

/** Det som syns räknas från så här mycket täckning, när tomma kanter klipps bort. */
private const val KEEP_ALPHA = 0.06f

/** Ovalen i mitten där inget tonar ut, av halva bredden och höjden: mörk bild och foto. */
private const val OVAL_DARK = 0.4f
private const val OVAL_PHOTO = 0.42f

/** Starkt ljus skyddas mot uttoningen ända ut hit; sedan tonar allt ut mot kanten. */
private const val GUARD = 0.82f

/** Mörkare än så här är svårt att se mot menyns mörka scen. */
private const val DARK_CONTENT = 0.3f

/** Hur mycket mörka delar direkt mot menyn ljusas upp. */
private const val LIFT = 0.85f

/**
 * Anpassar bilden efter menyns mörka scen (se början av filen). Ren räkning:
 * samma bild ger alltid samma resultat.
 */
internal fun meltIntoMenu(src: IntArray, width: Int, height: Int): LogoPixels {
    val n = width * height
    val r = FloatArray(n)
    val g = FloatArray(n)
    val b = FloatArray(n)
    val a = FloatArray(n)
    for (i in 0 until n) {
        val c = src[i]
        a[i] = ((c ushr 24) and 0xFF) / 255f
        r[i] = ((c shr 16) and 0xFF) / 255f
        g[i] = ((c shr 8) and 0xFF) / 255f
        b[i] = (c and 0xFF) / 255f
    }
    val band = max(1, (min(width, height) * EDGE_BAND).roundToInt())
    fun onEdge(x: Int, y: Int) = x < band || y < band || x >= width - band || y >= height - band

    // Kanten: genomskinlig, en enda färg, mörk eller ljus.
    var count = 0
    var clear = 0
    var sr = 0.0
    var sg = 0.0
    var sb = 0.0
    var qr = 0.0
    var qg = 0.0
    var qb = 0.0
    var sv = 0.0
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (!onEdge(x, y)) continue
            val i = y * width + x
            count++
            if (a[i] < 0.5f) {
                clear++
                continue
            }
            sr += r[i]
            sg += g[i]
            sb += b[i]
            qr += r[i] * r[i]
            qg += g[i] * g[i]
            qb += b[i] * b[i]
            sv += max(r[i], max(g[i], b[i]))
        }
    }
    val opaque = count - clear
    if (opaque <= 0 || clear * 2 >= count) {
        // Redan utklippt.
        liftExposedDark(r, g, b, a, width, height)
        return trimmed(r, g, b, a, width, height)
    }
    val mr = sr / opaque
    val mg = sg / opaque
    val mb = sb / opaque
    val spread = maxOf(deviation(qr, mr, opaque), deviation(qg, mg, opaque), deviation(qb, mb, opaque))
    val value = sv / opaque
    val flat = spread < FLAT_SPREAD && maxOf(mr, mg, mb) >= DARK_KEY
    val gradient = !flat && value > LIGHT_EDGE && spread < LIGHT_SPREAD
    when {
        flat || gradient -> {
            val tolerance = if (flat) FLAT_TOLERANCE else min(0.3f, (0.06 + 2.5 * spread).toFloat())
            removeBackground(r, g, b, a, width, height, mr.toFloat(), mg.toFloat(), mb.toFloat(), tolerance)
            liftExposedDark(r, g, b, a, width, height)
        }
        value < DARK_EDGE -> {
            // Som på bioduken: svart blir genomskinligt, det ljusa lyser och diset dämpas lite.
            for (i in 0 until n) {
                keyOutPixel(r, g, b, a, i, 0f, 0f, 0f, DARK_FLOOR)
                if (a[i] > 0f) a[i] = a[i].toDouble().pow(HAZE_GAMMA).toFloat()
            }
            var edgeAlpha = 0.0
            for (y in 0 until height) {
                for (x in 0 until width) {
                    if (onEdge(x, y)) edgeAlpha += a[y * width + x]
                }
            }
            if (edgeAlpha / count > 0.04) vignette(a, width, height, OVAL_DARK, protectLight = true)
        }
        else -> vignette(a, width, height, OVAL_PHOTO, protectLight = false)
    }
    return trimmed(r, g, b, a, width, height)
}

private fun deviation(sumSquares: Double, mean: Double, n: Int): Double = sqrt(max(0.0, sumSquares / n - mean * mean))

/**
 * Bakgrunden runt loggan tas bort: allt i bakgrundsfärgen som hänger ihop med
 * bildens kant. Samma färg inne i loggan (vitt i ett märke) blir kvar. Kanten
 * mot loggan blir halvgenomskinlig i loggans egen färg, inte ljus (keyOutPixel).
 */
private fun removeBackground(
    r: FloatArray,
    g: FloatArray,
    b: FloatArray,
    a: FloatArray,
    width: Int,
    height: Int,
    kr: Float,
    kg: Float,
    kb: Float,
    tolerance: Float,
) {
    val n = width * height
    val background = BooleanArray(n)
    val queue = IntArray(n)
    var tail = 0
    fun visit(i: Int) {
        if (background[i]) return
        val near = a[i] < 0.5f || (abs(r[i] - kr) <= tolerance && abs(g[i] - kg) <= tolerance && abs(b[i] - kb) <= tolerance)
        if (!near) return
        background[i] = true
        queue[tail++] = i
    }
    for (x in 0 until width) {
        visit(x)
        visit((height - 1) * width + x)
    }
    for (y in 0 until height) {
        visit(y * width)
        visit(y * width + width - 1)
    }
    var head = 0
    while (head < tail) {
        val i = queue[head++]
        val x = i % width
        val y = i / width
        if (x > 0) visit(i - 1)
        if (x < width - 1) visit(i + 1)
        if (y > 0) visit(i - width)
        if (y < height - 1) visit(i + width)
    }
    // Loggans kant: två punkter in från bakgrunden.
    val edge = grow(grow(background, width, height), width, height)
    for (i in 0 until n) {
        if (background[i]) {
            a[i] = 0f
        } else if (edge[i]) {
            keyOutPixel(r, g, b, a, i, kr, kg, kb, 0.06f)
        }
    }
}

/** Masken ett steg större åt alla håll. */
private fun grow(mask: BooleanArray, width: Int, height: Int): BooleanArray {
    val out = mask.copyOf()
    for (y in 0 until height) {
        for (x in 0 until width) {
            val i = y * width + x
            if (mask[i]) continue
            var hit = false
            for (dy in -1..1) {
                val yy = y + dy
                if (yy < 0 || yy >= height) continue
                for (dx in -1..1) {
                    val xx = x + dx
                    if (xx < 0 || xx >= width) continue
                    if (mask[yy * width + xx]) {
                        hit = true
                        break
                    }
                }
                if (hit) break
            }
            out[i] = hit
        }
    }
    return out
}

/**
 * Färgen (kr, kg, kb) blir genomskinlig i punkten [i], och det som blandats
 * med den får tillbaka sin egen färg: en kant mot vitt blir halvgenomskinlig i
 * loggans färg i stället för ljusrosa. [floor]: det svagaste som blir kvar.
 */
private fun keyOutPixel(r: FloatArray, g: FloatArray, b: FloatArray, a: FloatArray, i: Int, kr: Float, kg: Float, kb: Float, floor: Float) {
    if (a[i] <= 0f) return
    val alpha = max(channelAlpha(r[i], kr), max(channelAlpha(g[i], kg), channelAlpha(b[i], kb)))
    if (alpha <= 0.0001f) {
        a[i] = 0f
        return
    }
    r[i] = ((r[i] - kr) / alpha + kr).coerceIn(0f, 1f)
    g[i] = ((g[i] - kg) / alpha + kg).coerceIn(0f, 1f)
    b[i] = ((b[i] - kb) / alpha + kb).coerceIn(0f, 1f)
    a[i] *= ((alpha - floor) / (1f - floor)).coerceIn(0f, 1f)
}

/** Hur mycket av en kanal som inte är bakgrundsfärgen. */
private fun channelAlpha(c: Float, k: Float): Float = when {
    c > k -> (c - k) / (1f - k)
    c < k -> (k - c) / k
    else -> 0f
}

/**
 * Tonar ut mot kanterna i en mjuk oval, så att ingen rak kant syns i menyn.
 * [protectLight]: det som lyser starkt (loggan) får stå kvar längre ut än
 * diset runt den; ytterst mot kanten tonar allt ut.
 */
private fun vignette(a: FloatArray, width: Int, height: Int, inner: Float, protectLight: Boolean) {
    val cx = (width - 1) / 2f
    val cy = (height - 1) / 2f
    val rx = max(1f, width / 2f)
    val ry = max(1f, height / 2f)
    for (y in 0 until height) {
        val dy = (y - cy) / ry
        for (x in 0 until width) {
            val i = y * width + x
            if (a[i] <= 0f) continue
            val dx = (x - cx) / rx
            val d = sqrt(dx * dx + dy * dy)
            val keep = 1f - smooth((d - inner) / (1f - inner))
            a[i] *= if (protectLight) {
                val guard = 1f - smooth((d - GUARD) / (1f - GUARD))
                keep + (1f - keep) * a[i] * a[i] * guard
            } else {
                keep
            }
        }
    }
}

private fun smooth(t: Float): Float {
    val c = t.coerceIn(0f, 1f)
    return c * c * (3f - 2f * c)
}

/**
 * Mörka delar som ligger direkt mot menyn (svart text på en utklippt logga)
 * ljusas upp, annars syns de inte mot den mörka scenen. Mörkt inne i ett ljust
 * märke rörs inte: det har sin egen bakgrund runt sig.
 */
private fun liftExposedDark(r: FloatArray, g: FloatArray, b: FloatArray, a: FloatArray, width: Int, height: Int) {
    val n = width * height
    val dark = BooleanArray(n) { i -> a[i] > 0.02f && 0.2126f * r[i] + 0.7152f * g[i] + 0.0722f * b[i] < DARK_CONTENT }
    val exposed = BooleanArray(n)
    val queue = IntArray(n)
    var tail = 0
    fun open(i: Int) = a[i] < 0.1f
    for (y in 0 until height) {
        for (x in 0 until width) {
            val i = y * width + x
            if (!dark[i]) continue
            val touches = x == 0 || y == 0 || x == width - 1 || y == height - 1 ||
                open(i - 1) || open(i + 1) || open(i - width) || open(i + width)
            if (touches) {
                exposed[i] = true
                queue[tail++] = i
            }
        }
    }
    fun reach(j: Int) {
        if (!dark[j] || exposed[j]) return
        exposed[j] = true
        queue[tail++] = j
    }
    var head = 0
    while (head < tail) {
        val i = queue[head++]
        val x = i % width
        val y = i / width
        if (x > 0) reach(i - 1)
        if (x < width - 1) reach(i + 1)
        if (y > 0) reach(i - width)
        if (y < height - 1) reach(i + width)
    }
    for (i in 0 until n) {
        if (!exposed[i]) continue
        val lum = 0.2126f * r[i] + 0.7152f * g[i] + 0.0722f * b[i]
        val t = LIFT * (DARK_CONTENT - lum) / DARK_CONTENT
        r[i] += (1f - r[i]) * t
        g[i] += (1f - g[i]) * t
        b[i] += (1f - b[i]) * t
    }
}

/** Klipper bort tomma kanter, med lite luft kvar runt det som syns. */
private fun trimmed(r: FloatArray, g: FloatArray, b: FloatArray, a: FloatArray, width: Int, height: Int): LogoPixels {
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height) {
        for (x in 0 until width) {
            if (a[y * width + x] < KEEP_ALPHA) continue
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
    }
    if (right < left || bottom < top) {
        left = 0
        top = 0
        right = width - 1
        bottom = height - 1
    } else {
        val pad = max(2, (max(width, height) * 0.03f).roundToInt())
        left = max(0, left - pad)
        top = max(0, top - pad)
        right = min(width - 1, right + pad)
        bottom = min(height - 1, bottom + pad)
    }
    val w = right - left + 1
    val h = bottom - top + 1
    val out = IntArray(w * h)
    for (y in 0 until h) {
        for (x in 0 until w) {
            val i = (top + y) * width + left + x
            val alpha = (a[i] * 255f).roundToInt().coerceIn(0, 255)
            out[y * w + x] = if (alpha == 0) 0 else (alpha shl 24) or (channel(r[i]) shl 16) or (channel(g[i]) shl 8) or channel(b[i])
        }
    }
    return LogoPixels(out, w, h)
}

private fun channel(v: Float): Int = (v * 255f).roundToInt().coerceIn(0, 255)
