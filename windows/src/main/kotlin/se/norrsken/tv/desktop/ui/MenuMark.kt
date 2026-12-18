package se.norrsken.tv.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import se.norrsken.tv.desktop.AppState
import java.io.File
import kotlin.math.roundToInt

/*
 * Det som står högst upp i Premiär-menyn: Tv-märket (appens
 * eget, i rött krom, se PremiereEmblem), en egen bild eller inget.
 *
 * Den egna bilden visas orörd: precis som den är, med sina egna färger och
 * sin egen bakgrund, och utan något som rör sig. Bara helt genomskinliga
 * kanter runt den klipps bort, så att den fyller sin plats (en png med
 * genomskinlig bakgrund lägger sig direkt på menyn). Den läses in i god
 * upplösning och krymps i halva steg till exakt den storlek den ritas i,
 * så att kanterna blir skarpa och släta, och ritas sedan punkt för punkt.
 */

/** Högst upp i Premiär-menyn. */
enum class MenuMark(val label: String) {
    TV("Tv-märket"),
    OWN("Egen bild"),
    NONE("Inget"),
}

internal object MenuLogo {
    /** Längsta sidan när bilden läses in: skarp även på en stor skärm. Krymps till sin plats när den ritas. */
    private const val MAX_SIDE = 1600

    @Volatile private var cache: Pair<String, ImageBitmap>? = null

    /** De senaste bilderna i exakt den storlek de ritas i (menyn och rutan i Inställningar). */
    private val sizes = LinkedHashMap<Pair<ImageBitmap, IntSize>, ImageBitmap>()

    /** Bilden om den redan är inläst, annars null. */
    fun cached(path: String): ImageBitmap? = cache?.takeIf { it.first == path }?.second

    /** Bilden, eller null om filen inte går att läsa. Körs på en bakgrundstråd. */
    fun load(path: String): ImageBitmap? {
        cached(path)?.let { return it }
        val image = runCatching { prepare(File(path).readBytes()) }.getOrNull() ?: return null
        cache = path to image
        return image
    }

    /** Orörd: bara de helt genomskinliga kanterna klipps bort. */
    fun prepare(bytes: ByteArray): ImageBitmap = trimClearEdges(Images.decodeFile(bytes, MAX_SIDE))

    /** [image] i storleken [size], om den redan är framräknad. */
    fun sizedNow(image: ImageBitmap, size: IntSize): ImageBitmap? = synchronized(sizes) { sizes[image to size] }

    /** [image] i exakt storleken [size], krympt i halva steg. Körs på en bakgrundstråd. */
    fun sized(image: ImageBitmap, size: IntSize): ImageBitmap {
        sizedNow(image, size)?.let { return it }
        val result = freezeImage(smoothScale(image, size.width, size.height))
        synchronized(sizes) {
            sizes[image to size] = result
            while (sizes.size > 3) sizes.remove(sizes.keys.first())
        }
        return result
    }
}

/** Den egna bilden medan den läses in ([loading]), och sedan bilden eller null om den inte gick. */
internal class MenuLogoState(val image: ImageBitmap?, val loading: Boolean)

private val NO_LOGO = MenuLogoState(null, loading = false)

private fun logoNow(path: String?): MenuLogoState = when (path) {
    null -> NO_LOGO
    else -> MenuLogo.cached(path)?.let { MenuLogoState(it, loading = false) } ?: MenuLogoState(null, loading = true)
}

/** Den egna bilden för [path], inläst i bakgrunden. Null: ingen bild. */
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
internal fun PremiereMarkBox(logo: MenuLogoState, emblemSize: TextUnit, modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        val image = logo.image
        when {
            image != null -> MenuLogoImage(image, Modifier.fillMaxSize())
            logo.loading -> Unit
            else -> PremiereEmblem(emblemSize)
        }
    }
}

/**
 * Den egna bilden, orörd: så stor den får plats utan att beskäras, mot
 * vänsterkanten. Står stilla. Ritas i exakt sin storlek, krympt i halva steg i
 * bakgrunden, så att den blir skarp; tills dess den inlästa bilden, utjämnad.
 */
@Composable
internal fun MenuLogoImage(image: ImageBitmap, modifier: Modifier = Modifier) {
    var area by remember { mutableStateOf(IntSize.Zero) }
    val fit = fitInside(image, area)
    val sharp by produceState<ImageBitmap?>(null, image, fit) {
        value = MenuLogo.sizedNow(image, fit)
        if (value == null && fit.width > 0 && fit.height > 0) {
            value = withContext(Dispatchers.Default) { runCatching { MenuLogo.sized(image, fit) }.getOrNull() }
        }
    }
    Spacer(
        modifier
            .onSizeChanged { area = it }
            .drawBehind {
                if (fit.width <= 0 || fit.height <= 0) return@drawBehind
                val top = IntOffset(0, ((size.height - fit.height) / 2f).roundToInt())
                val ready = sharp?.takeIf { it.width == fit.width && it.height == fit.height }
                if (ready != null) {
                    drawImage(ready, dstOffset = top, dstSize = fit, filterQuality = FilterQuality.None)
                } else {
                    drawImage(image, dstOffset = top, dstSize = fit, filterQuality = FilterQuality.High)
                }
            },
    )
}

/** Hur stor [image] blir i [area] utan att beskäras, i hela bildpunkter. */
private fun fitInside(image: ImageBitmap, area: IntSize): IntSize {
    if (area.width <= 0 || area.height <= 0 || image.width <= 0 || image.height <= 0) return IntSize.Zero
    val scale = minOf(area.width.toFloat() / image.width, area.height.toFloat() / image.height)
    return IntSize(
        (image.width * scale).roundToInt().coerceIn(1, area.width),
        (image.height * scale).roundToInt().coerceIn(1, area.height),
    )
}

/**
 * Toppen av Premiär-menyn i liten skala, för Inställningar: märket eller den
 * egna bilden på scenen, så att man ser hur bilden lägger sig. Står still,
 * så att inget ritas om i onödan.
 */
@Composable
internal fun PremiereMarkPreview(state: AppState, modifier: Modifier = Modifier) {
    val logo = rememberMenuLogo(if (state.menuMark == MenuMark.OWN) state.menuLogo else null)
    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .drawBehind { drawPremiereStage(0.3f) }
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        when {
            state.menuMark == MenuMark.NONE -> Text(
                "Menyn börjar direkt med raderna",
                style = TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 1.6.sp),
                color = PREMIERE_STONE.copy(alpha = 0.8f),
            )
            else -> PremiereMarkBox(logo, 40.sp, Modifier.fillMaxWidth().height(92.dp))
        }
        if (state.menuMark == MenuMark.OWN && state.menuLogo == null) {
            Text(
                "Ingen bild vald än",
                style = TextStyle(fontFamily = premiereFont, fontWeight = FontWeight.Medium, fontSize = 10.sp, letterSpacing = 1.6.sp),
                color = PREMIERE_STONE.copy(alpha = 0.8f),
                modifier = Modifier.align(Alignment.BottomEnd),
            )
        }
    }
}

// --- Bilden -------------------------------------------------------------------------------

/** Helt genomskinligt: så här lite täckning (av 255) räknas inte när kanterna klipps. */
private const val CLEAR_ALPHA = 3

/**
 * Klipper bort kanter som är helt genomskinliga, och inget annat: det som
 * syns lämnas precis som det är. En bild utan genomskinliga kanter blir orörd.
 */
internal fun trimClearEdges(image: ImageBitmap): ImageBitmap {
    val width = image.width
    val height = image.height
    val pixels = IntArray(width * height)
    image.readPixels(pixels)
    var left = width
    var top = height
    var right = -1
    var bottom = -1
    for (y in 0 until height) {
        val row = y * width
        for (x in 0 until width) {
            if ((pixels[row + x] ushr 24) <= CLEAR_ALPHA) continue
            if (x < left) left = x
            if (x > right) right = x
            if (y < top) top = y
            if (y > bottom) bottom = y
        }
    }
    // Inget syns, eller inget att klippa: bilden som den är.
    if (right < left || bottom < top) return image
    if (left == 0 && top == 0 && right == width - 1 && bottom == height - 1) return image
    val w = right - left + 1
    val h = bottom - top + 1
    val target = ImageBitmap(w, h)
    Canvas(target).drawImageRect(
        image = image,
        srcOffset = IntOffset(left, top),
        srcSize = IntSize(w, h),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(w, h),
        paint = Paint(),
    )
    return freezeImage(target)
}

/**
 * [image] i storleken [width] × [height]. Krymps i halva steg: varje steg tar
 * snittet av fyra punkter, så att ingen punkt hoppas över och kanterna blir
 * släta även när bilden blir mycket mindre. Sista steget, under en halvering,
 * utjämnas som vanligt.
 */
internal fun smoothScale(image: ImageBitmap, width: Int, height: Int): ImageBitmap {
    var current = image
    while (current.width >= width * 2 && current.height >= height * 2) {
        current = redrawn(current, current.width / 2, current.height / 2, FilterQuality.Low)
    }
    if (current.width == width && current.height == height) return current
    return redrawn(current, width, height, FilterQuality.High)
}

private fun redrawn(image: ImageBitmap, width: Int, height: Int, quality: FilterQuality): ImageBitmap {
    val target = ImageBitmap(width.coerceAtLeast(1), height.coerceAtLeast(1))
    Canvas(target).drawImageRect(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset.Zero,
        dstSize = IntSize(target.width, target.height),
        paint = Paint().apply { filterQuality = quality },
    )
    return target
}
