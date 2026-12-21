package se.norrsken.tv.desktop.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import se.norrsken.tv.desktop.AppState
import java.io.File
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Levande scener från Polarnatt (launchern): Våg, Vatten och Lava. Grafikkortet
 * ritar dem själv, bildruta för bildruta och i skärmens egen upplösning, med
 * launcherns skuggare (SceneShaders.kt): Skia på Windows och OpenGL ES på
 * Shield ([LiveSceneView] i Platform.kt). Väljs som bakgrund bakom sidorna
 * eller som skärmsläckare.
 */
enum class LiveScene(
    val label: String,
    val description: String,
    /** Färgerna, som i launchern: bakgrund, huvudfärg, andra färgen, ljusast och en djup mellanton. */
    private val bg: Int,
    private val c1: Int,
    private val c2: Int,
    private val c3: Int,
    private val c4: Int,
    /** Sekunden scenen börjar på: launcherns stillbild. */
    val pose: Float,
    /** Klockans färg i skärmsläckaren. */
    internal val clockColor: Color,
) {
    WAVE(
        "Våg",
        "Ett band av ljus i djupblått som vrider sig sakta, med svävande ljusprickar.",
        0x010409, 0x4FB8FF, 0x7FE7FF, 0xF0FBFF, 0x0B3A7A,
        34f,
        Color(0xFFEAF4FF),
    ),
    WATER(
        "Vatten",
        "Sidenbandet fyllt med vatten. Ljuset bryts genom det och bubblor flyter med.",
        0x01050A, 0x1E8CFF, 0x3DEBD8, 0xF2FBFF, 0x06294A,
        6f,
        Color(0xFFEAF6FF),
    ),
    LAVA(
        "Lava",
        "Ett band av svart, stelnad lava med tunna, glödande sprickor som sakta andas.",
        0x070201, 0xFF4A0D, 0xFFB02E, 0xFFF1C9, 0x2A0A04,
        6f,
        Color(0xFFFFF1E2),
    ),
    /** Syra: tv:ns egen version av launcherns syra.agsl, för en bred skärm (syra.agsl bredvid scener.py). */
    SYRA(
        "Syra",
        "Stora mörka, matta klot med tunna limegula linjer längs kanterna. Ljuset vandrar sakta runt dem, och då och då ritas alla kanter upp.",
        0x020300, 0xC8FF00, 0xF2FF3D, 0xFBFFE0, 0x1C2600,
        7.5f,
        Color(0xFFF2FFC2),
    ),
    ;

    /** Hur fort scenen går: Syra lite lugnare än launcherns, på den stora skärmen. */
    internal val tempo: Float
        get() = if (this == SYRA) SYRA_TEMPO else 1f

    /** Skuggaren för Skia (Windows). */
    internal val sksl: String
        get() = when (this) {
            WAVE -> SceneShaders.SIDEN_SKSL
            WATER -> SceneShaders.VATTEN_SKSL
            LAVA -> SceneShaders.LAVA_SKSL
            SYRA -> SceneShaders.SYRA_SKSL
        }

    /** Skuggaren för OpenGL ES (Shield). */
    internal val glsl: String
        get() = when (this) {
            WAVE -> SceneShaders.SIDEN_GLSL
            WATER -> SceneShaders.VATTEN_GLSL
            LAVA -> SceneShaders.LAVA_GLSL
            SYRA -> SceneShaders.SYRA_GLSL
        }

    /** Färgerna till skuggaren (uBg, uC1 … uC4): tre tal mellan 0 och 1 för var och en. */
    internal val uniformColors: FloatArray =
        intArrayOf(bg, c1, c2, c3, c4).flatMap { listOf(channel(it, 16), channel(it, 8), channel(it, 0)) }.toFloatArray()

    /** Scenens mörker, under den medan den startar (eller om grafikkortet inte kan rita den). */
    internal val background: Color get() = Color(0xFF000000.toInt() or bg)

    /** Det mjuka skenet nere till vänster i scenen, till samma reservbild. */
    internal val depth: Color get() = Color(0xFF000000.toInt() or c4)
}

private fun channel(rgb: Int, shift: Int): Float = ((rgb shr shift) and 0xFF) / 255f

/**
 * Gnistorna ovanpå brasan (gnistor.agsl): var elden är i bilden (vänster och
 * höger kant som del av bredden, lågornas topp och hur högt gnistorna når som
 * del av höjden), filmens fart, hur mycket som syns, och när de började
 * (System.nanoTime), så att de inte börjar om när ytan byggs om.
 */
internal data class FireFx(
    val x0: Float,
    val x1: Float,
    val top: Float,
    val reach: Float,
    val slow: Float,
    val amount: Float,
    val start: Long,
) {
    /** Sekunder sedan gnistorna började, vid [nanos]. */
    fun time(nanos: Long): Float = ((nanos - start).coerceAtLeast(0L) / 1e9).toFloat()
}

/**
 * Fotbollssidans kväll i Midnatt (stadion.agsl): sidan öppnades vid [start]
 * (System.nanoTime), och strålkastarna tänds en kort stund efter det.
 */
internal data class StadiumFx(val start: Long) {
    /** Sekunder sedan sidan öppnades: ljuset som andas, dammet och blixtarna. */
    fun time(nanos: Long): Float =
        if (SceneClock.frozen) STADIUM_PREVIEW_SECONDS else ((nanos - start).coerceAtLeast(0L) / 1e9).toFloat() + STADIUM_TIME_OFFSET

    /** Sekunder sedan strålkastarna tändes. Före det: minus. */
    fun ignite(nanos: Long): Float =
        if (SceneClock.frozen) 99f else ((nanos - start) / 1e9).toFloat() - STADIUM_IGNITE_AFTER
}

/** Strålkastarna tänds så här många sekunder efter att man kommit till Fotboll. */
private const val STADIUM_IGNITE_AFTER = 0.45f
/** Dammet har redan stigit en stund när sidan öppnas. */
private const val STADIUM_TIME_OFFSET = 7f
/** Förhandsbilderna: tiden i ljuset. */
private const val STADIUM_PREVIEW_SECONDS = 14f

/** Under strålkastarna: kvällens mörker, medan skuggaren startar och om den inte kan ritas. */
internal fun Modifier.stadiumFallback(): Modifier = drawBehind {
    drawRect(Color(0xFF020308))
    drawRect(
        Brush.radialGradient(
            0f to Color(0xFF0E1636),
            0.45f to Color(0xFF070B1D),
            1f to Color(0x00070B1D),
            center = Offset(size.width * 0.58f, -size.height * 0.18f),
            radius = size.width * 0.62f,
        ),
    )
}

/** Tv:ns skärmsläckare: omslagsväggen, brasan, en av scenerna ([scene]) eller de egna bilderna. */
enum class SaverStyle(val label: String, val scene: LiveScene? = null) {
    WALL("Omslagsväggen"),
    FIRE("Brasan"),
    WAVE("Våg", LiveScene.WAVE),
    WATER("Vatten", LiveScene.WATER),
    LAVA("Lava", LiveScene.LAVA),
    SYRA("Syra", LiveScene.SYRA),
    PICTURES("Egna bilder"),
}

/**
 * Himlen i en egen bild: färgen (0–1) och hur säker den är, 0–1. Räknas på
 * bildens översta rader: är de nästan lika är det en enfärgad himmel, och då
 * blir den levande (moln, fåglar) och ett panorama ställs längst ner med
 * himlen fortsatt uppåt. Annars 0, och bilden lever ändå (sol, pollen, vind).
 */
data class SkyKey(val r: Float, val g: Float, val b: Float, val amount: Float) {
    companion object {
        val NONE = SkyKey(0f, 0f, 0f, 0f)

        fun of(image: ImageBitmap): SkyKey = runCatching {
            val rows = (image.height * 0.08f).toInt().coerceIn(1, image.height)
            val map = image.toPixelMap(0, 0, image.width, rows)
            val stepX = maxOf(1, image.width / 480)
            val stepY = maxOf(1, rows / 24)
            var n = 0
            val sum = DoubleArray(3)
            val squares = DoubleArray(3)
            var y = 0
            while (y < rows) {
                var x = 0
                while (x < image.width) {
                    val c = map[x, y]
                    val v = doubleArrayOf(c.red * 255.0, c.green * 255.0, c.blue * 255.0)
                    for (i in 0..2) {
                        sum[i] += v[i]
                        squares[i] += v[i] * v[i]
                    }
                    n++
                    x += stepX
                }
                y += stepY
            }
            if (n == 0) return NONE
            val mean = DoubleArray(3) { sum[it] / n }
            val spread = (0..2).maxOf { sqrt((squares[it] / n - mean[it] * mean[it]).coerceAtLeast(0.0)) }
            val amount = (1.0 - (spread - 4.0) / 10.0).coerceIn(0.0, 1.0).toFloat()
            SkyKey((mean[0] / 255.0).toFloat(), (mean[1] / 255.0).toFloat(), (mean[2] / 255.0).toFloat(), amount)
        }.getOrDefault(NONE)
    }
}

/** En egen bild, inläst för att leva: bilden och dess himmel. */
internal class LivingPicture(val path: String, val image: ImageBitmap, val sky: SkyKey)

/** Hur mycket mörkare en levande bild är (skuggarens uDim): bakom sidorna en del, annars inte. */
internal val SceneLook.pictureDim: Float get() = if (this == SceneLook.BACKDROP) PICTURE_BACKDROP_DIM else 0f

/** De egna bilderna, inlästa i full storlek (för tv:n) med sina himlar. Laddas i bakgrunden. */
@Composable
internal fun rememberLivingPictures(paths: List<String>): List<LivingPicture> {
    var pictures by remember(paths) { mutableStateOf<List<LivingPicture>>(emptyList()) }
    LaunchedEffect(paths) {
        pictures = withContext(Dispatchers.IO) {
            paths.mapNotNull { path ->
                runCatching {
                    val image = Images.decodeFile(File(path).readBytes(), PICTURE_MAX_SIDE)
                    LivingPicture(path, image, SkyKey.of(image))
                }.getOrNull()
            }
        }
    }
    return pictures
}

/**
 * De egna bilderna, levande ([LivingPictureView]), en i taget: byter till nästa
 * med en långsam övertoning var tredje minut. [running] falskt: står still.
 */
@Composable
internal fun LivingPictures(paths: List<String>, look: SceneLook, running: Boolean, modifier: Modifier = Modifier) {
    val pictures = rememberLivingPictures(paths)
    if (pictures.isEmpty()) return
    var index by remember(pictures) { mutableIntStateOf(0) }
    LaunchedEffect(pictures, running) {
        if (pictures.size > 1 && running) {
            while (true) {
                delay(PICTURE_SWITCH_MS)
                index = (index + 1) % pictures.size
            }
        }
    }
    Crossfade(
        targetState = pictures[index.coerceIn(0, pictures.lastIndex)],
        animationSpec = tween(PICTURE_FADE_MS),
        modifier = modifier,
        label = "bild",
    ) { picture ->
        LivingPictureView(picture.image, picture.sky, look, Modifier.fillMaxSize(), running)
    }
}

/**
 * De egna bilderna bakom sidorna, levande, med temats färger ovanpå — lättare
 * än för stillbilderna, så att livet syns, men så att texten går att läsa.
 */
@Composable
internal fun LivingBackdrop(paths: List<String>, running: Boolean, modifier: Modifier = Modifier) {
    if (paths.isEmpty()) return
    val palette = LocalPalette.current
    Box(modifier.fillMaxSize()) {
        LivingPictures(paths, SceneLook.BACKDROP, running, Modifier.fillMaxSize())
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                drawRect(Brush.verticalGradient(listOf(palette.background.copy(alpha = 0.3f), palette.background.copy(alpha = 0.62f))))
            },
        )
    }
}

/**
 * Skärmsläckaren med de egna bilderna, levande och i full ljusstyrka, med
 * klockan uppe till höger (i ett panorama är det himmel där).
 */
@Composable
internal fun PictureSaver(state: AppState, saver: SaverControl) {
    KeepTvAwake(state)
    SaverFade(state, saver) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            LivingPictures(state.backgrounds, SceneLook.FULL, running = state.appVisible, modifier = Modifier.fillMaxSize())
            if (state.fire.clock) {
                SaverClock(Color(0xFFF7FAFF), Modifier.align(Alignment.TopEnd).padding(top = 40.dp, end = 52.dp))
            }
        }
    }
}

/** Hur en scen visas: i helskärm, bakom sidorna (mörkare) eller som en liten bild i Inställningar. */
internal enum class SceneLook(
    /** Hur mycket mörkare (0–1): skuggarens uDim, som tar ner ljuset före tonkurvan. */
    val dim: Float,
) {
    FULL(0f),
    BACKDROP(1f),
    MINI(0f),
}

/**
 * Scenernas gemensamma klocka. Alla vyer som visar en scen samtidigt (bakgrunden
 * och skärmsläckaren som tonas fram över den) ritar samma ögonblick, så att
 * övertoningen blir sömlös. Den börjar om när ingen scen syns, så att tiden
 * aldrig hinner bli så stor att rörelserna börjar hacka.
 */
internal object SceneClock {
    @Volatile
    private var start = System.nanoTime()
    private var users = 0

    /** Förhandsbilderna: tiden står still, så här många sekunder efter scenens stillbild. */
    @Volatile
    internal var frozenAt: Float? = null

    @Synchronized
    fun acquire() {
        if (users++ == 0) start = System.nanoTime()
    }

    @Synchronized
    fun release() {
        users = (users - 1).coerceAtLeast(0)
    }

    /** Sekunder sedan klockan började, vid [nanos] (de levande bilderna). */
    fun seconds(nanos: Long): Float {
        frozenAt?.let { return it + PICTURE_PREVIEW_SECONDS }
        return ((nanos - start).coerceAtLeast(0L) / 1e9).toFloat()
    }

    /** Scenens tid i sekunder vid [nanos] (System.nanoTime). */
    fun time(scene: LiveScene, nanos: Long): Float {
        frozenAt?.let { return scene.pose + it }
        return scene.pose + ((nanos - start).coerceAtLeast(0L) / 1e9).toFloat() * scene.tempo
    }

    val frozen: Boolean get() = frozenAt != null
}

/**
 * uView till skuggaren vid scenens tid [t]: zoomen (hur många skärmbredder av
 * scenen som syns: launchern är gjord för en stående telefon, tv:n är bred) och
 * var. Scenen glider dessutom mycket sakta, några centimeter på en kvart, så att
 * bandet aldrig står på samma ställe på skärmen i timmar (OLED).
 */
internal fun sceneView(t: Float, out: FloatArray) {
    out[0] = SCENE_ZOOM
    // Syra: scenen förskjuts en aning åt andra hållet när följeljuset står åt sidan (djup).
    out[1] = SCENE_DRIFT_X * sin(TWO_PI * t / SCENE_DRIFT_X_S + 0.4f) + SyraLight.shiftX
    out[2] = SCENE_LIFT + SCENE_DRIFT_Y * sin(TWO_PI * t / SCENE_DRIFT_Y_S + 1.3f) + SyraLight.shiftY
    out[3] = 0f
}

/** Under scenen: dess mörker och sken, medan den startar och om den inte kan ritas. */
internal fun Modifier.sceneFallback(scene: LiveScene): Modifier = drawBehind {
    drawRect(scene.background)
    drawRect(
        Brush.radialGradient(
            0f to scene.depth.copy(alpha = 0.55f),
            1f to Color.Transparent,
            center = Offset(size.width * 0.28f, size.height * 1.05f),
            radius = size.width * 0.75f,
        ),
    )
}

/**
 * Scenen bakom sidorna: mörkare, och lite mörkare till upptill där rubrikerna
 * står, så att texten syns. [running] falskt: står still (det som täcker den
 * ritas i stället, eller appen syns inte).
 */
@Composable
internal fun SceneBackdrop(scene: LiveScene, running: Boolean, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        LiveSceneView(scene, SceneLook.BACKDROP, Modifier.fillMaxSize(), running)
        // Syra: mörkare, så att det limegula i sidorna lyser ur mörkret.
        val dark = scene == LiveScene.SYRA
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = if (dark) SYRA_SHADE_TOP else SCENE_SHADE_TOP),
                        0.45f to Color.Black.copy(alpha = if (dark) SYRA_SHADE_MID else SCENE_SHADE_MID),
                        1f to Color.Black.copy(alpha = if (dark) SYRA_SHADE_BOTTOM else SCENE_SHADE_BOTTOM),
                    ),
                )
            },
        )
    }
}

/**
 * Skärmsläckaren med en scen: tonas fram över sidan, i helskärm och full
 * ljusstyrka, med klockan nere till höger om den är vald (där bandet aldrig
 * går). En knapp tonar bort den igen.
 */
@Composable
internal fun SceneSaver(state: AppState, scene: LiveScene, saver: SaverControl) {
    KeepTvAwake(state)
    SaverFade(state, saver) {
        Box(Modifier.fillMaxSize()) {
            LiveSceneView(scene, SceneLook.FULL, Modifier.fillMaxSize(), running = state.appVisible)
            if (state.fire.clock) {
                SaverClock(scene.clockColor, Modifier.align(Alignment.BottomEnd).padding(end = 56.dp, bottom = 40.dp))
            }
        }
    }
}

private const val TWO_PI = (2.0 * PI).toFloat()

/** De egna bilderna läses in i högst den här storleken: skarpt på en 4K-tv. */
private const val PICTURE_MAX_SIDE = 3840

/** Så ofta nästa egna bild tar över, och hur länge övertoningen tar. */
private const val PICTURE_SWITCH_MS = 3 * 60_000L
private const val PICTURE_FADE_MS = 2_500

/** Hur mycket mörkare en levande bild är bakom sidorna. */
private const val PICTURE_BACKDROP_DIM = 0.55f

/** De levande bildernas tid i förhandsbilderna. */
private const val PICTURE_PREVIEW_SECONDS = 25f

/** Så många skärmbredder av scenen syns på tv:n (telefonen visar en). */
private const val SCENE_ZOOM = 2.6f

/** Scenen lite lägre än i launchern: bandet går genom bildens mitt. */
private const val SCENE_LIFT = -0.06f

/** Hur långt scenen glider (scenens enheter) och hur lång tid (s) ett varv tar. */
private const val SCENE_DRIFT_X = 0.22f
private const val SCENE_DRIFT_Y = 0.05f
private const val SCENE_DRIFT_X_S = 780f
private const val SCENE_DRIFT_Y_S = 510f

/** Mörkret ovanpå scenen bakom sidorna: mest upptill där rubrikerna står. */
private const val SCENE_SHADE_TOP = 0.42f
private const val SCENE_SHADE_MID = 0.18f
private const val SCENE_SHADE_BOTTOM = 0.28f

/** Syra: mörkare överallt. */
private const val SYRA_SHADE_TOP = 0.6f
private const val SYRA_SHADE_MID = 0.4f
private const val SYRA_SHADE_BOTTOM = 0.52f
