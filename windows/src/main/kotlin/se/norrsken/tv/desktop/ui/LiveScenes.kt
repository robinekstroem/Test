package se.norrsken.tv.desktop.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import se.norrsken.tv.desktop.AppState
import kotlin.math.PI
import kotlin.math.sin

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
        "Sidenbandet fyllt med glödande lava. Skorpan spricker och gnistor flyger.",
        0x070201, 0xFF4A0D, 0xFFB02E, 0xFFF1C9, 0x2A0A04,
        6f,
        Color(0xFFFFF1E2),
    ),
    ;

    /** Skuggaren för Skia (Windows). */
    internal val sksl: String
        get() = when (this) {
            WAVE -> SceneShaders.SIDEN_SKSL
            WATER -> SceneShaders.VATTEN_SKSL
            LAVA -> SceneShaders.LAVA_SKSL
        }

    /** Skuggaren för OpenGL ES (Shield). */
    internal val glsl: String
        get() = when (this) {
            WAVE -> SceneShaders.SIDEN_GLSL
            WATER -> SceneShaders.VATTEN_GLSL
            LAVA -> SceneShaders.LAVA_GLSL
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

/** Tv:ns skärmsläckare: omslagsväggen, brasan eller en av scenerna ([scene]). */
enum class SaverStyle(val label: String, val scene: LiveScene? = null) {
    WALL("Omslagsväggen"),
    FIRE("Brasan"),
    WAVE("Våg", LiveScene.WAVE),
    WATER("Vatten", LiveScene.WATER),
    LAVA("Lava", LiveScene.LAVA),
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

    /** Scenens tid i sekunder vid [nanos] (System.nanoTime). */
    fun time(scene: LiveScene, nanos: Long): Float {
        frozenAt?.let { return scene.pose + it }
        return scene.pose + ((nanos - start).coerceAtLeast(0L) / 1e9).toFloat()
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
    out[1] = SCENE_DRIFT_X * sin(TWO_PI * t / SCENE_DRIFT_X_S + 0.4f)
    out[2] = SCENE_LIFT + SCENE_DRIFT_Y * sin(TWO_PI * t / SCENE_DRIFT_Y_S + 1.3f)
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
        Spacer(
            Modifier.fillMaxSize().drawBehind {
                drawRect(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = SCENE_SHADE_TOP),
                        0.45f to Color.Black.copy(alpha = SCENE_SHADE_MID),
                        1f to Color.Black.copy(alpha = SCENE_SHADE_BOTTOM),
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
