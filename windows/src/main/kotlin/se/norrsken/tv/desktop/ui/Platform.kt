package se.norrsken.tv.desktop.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import se.norrsken.tv.desktop.platform.WindowsIntegration
import org.jetbrains.skia.Rect as SkiaRect
import org.jetbrains.skia.Paint as SkiaPaint
import org.jetbrains.skia.RRect
import org.jetbrains.skia.MaskFilter
import org.jetbrains.skia.FilterBlurMode
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.HorizontalScrollbar
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.ScrollbarStyle
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.awt.Cursor
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame as AwtFrame
import java.awt.Point
import java.awt.Toolkit
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import kotlin.math.roundToInt
import kotlin.math.roundToInt

import org.jetbrains.skia.Image as SkImage
import org.jetbrains.skia.Paint as SkPaint
import org.jetbrains.skia.Rect as SkRect

import org.jetbrains.skia.Shader
import se.norrsken.tv.desktop.AppState
import se.norrsken.tv.desktop.player.Frame
import se.norrsken.tv.desktop.player.VideoPlayer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clipToBounds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withContext
import se.norrsken.tv.desktop.player.VlcRuntime
import se.norrsken.tv.desktop.player.YuvRenderer
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import org.jetbrains.skia.RuntimeEffect
import org.jetbrains.skia.RuntimeShaderBuilder

// Det som skiljer Windows från Shield i gränssnittet. Shield-bygget har en
// egen fil med samma namn och samma funktioner, skrivna för Android.

/** Rullningslisterna i temats färger. */
@Composable
fun ProvideScrollbars(palette: Palette, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalScrollbarStyle provides ScrollbarStyle(
            minimalHeight = 32.dp,
            thickness = 8.dp,
            shape = RoundedCornerShape(4.dp),
            hoverDurationMillis = 250,
            unhoverColor = palette.focus.copy(alpha = 0.10f),
            hoverColor = palette.focus.copy(alpha = 0.28f),
        ),
    ) {
        content()
    }
}

@Composable
fun Scrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    VerticalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier)
}

@Composable
fun Scrollbar(state: LazyGridState, modifier: Modifier = Modifier) {
    VerticalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier)
}

@Composable
fun Scrollbar(state: ScrollState, modifier: Modifier = Modifier) {
    VerticalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier)
}

@Composable
fun HorizontalBar(state: ScrollState, modifier: Modifier = Modifier) {
    HorizontalScrollbar(adapter = rememberScrollbarAdapter(state), modifier = modifier)
}

/**
 * Glöd bakom ett element, i elementets form: en suddad kopia av formen i
 * glödens färg, ritad innan elementet. Läggs före clip i kedjan, annars
 * klipps glöden bort. Genomskinlig färg ritar ingenting.
 *
 * Ritas med Skias egen pensel direkt på duken — Compose-penseln har ingen
 * suddning. Samma väg som videobilden i spelaren.
 */
fun Modifier.glow(color: Color, shape: Shape, radius: Dp = 18.dp): Modifier =
    if (color.alpha <= 0.01f) {
        this
    } else {
        drawBehind {
            val outline = shape.createOutline(size, layoutDirection, this)
            val sigma = radius.toPx() / 2f
            val argb = color.toArgb()
            drawIntoCanvas { canvas ->
                val blur = MaskFilter.makeBlur(FilterBlurMode.NORMAL, sigma)
                val paint = SkiaPaint()
                paint.isAntiAlias = true
                paint.color = argb
                paint.maskFilter = blur
                val native = canvas.nativeCanvas
                when (outline) {
                    is Outline.Rounded -> {
                        val box = outline.roundRect
                        native.drawRRect(
                            RRect.makeLTRB(box.left, box.top, box.right, box.bottom, box.topLeftCornerRadius.x),
                            paint,
                        )
                    }
                    else -> {
                        val bounds = outline.bounds
                        native.drawRect(SkiaRect.makeLTRB(bounds.left, bounds.top, bounds.right, bounds.bottom), paint)
                    }
                }
                paint.close()
                blur.close()
            }
        }
    }

/** Öppnar en adress i webbläsaren. */
internal fun openInBrowser(url: String) {
    runCatching {
        if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url))
    }
}

/**
 * Musik: Spotify-appen om den finns (den tar adresser som börjar med
 * "spotify:"), annars Spotify i webbläsaren. Falskt om inget gick att öppna.
 */
internal fun openSpotify(): Boolean {
    if (!Desktop.isDesktopSupported()) return false
    val desktop = Desktop.getDesktop()
    if (runCatching { desktop.browse(URI("spotify:home")) }.isSuccess) return true
    return runCatching { desktop.browse(URI("https://open.spotify.com")) }.isSuccess
}

/** Windows egen fildialog, flera bilder åt gången. Tom lista om man avbryter. */
internal fun pickImages(): List<File> {
    val dialog = FileDialog(null as AwtFrame?, "Välj bakgrundsbilder", FileDialog.LOAD)
    dialog.isMultipleMode = true
    // Filtret i Windows fildialog sätts via filnamnet.
    dialog.file = "*.jpg;*.jpeg;*.png;*.webp;*.bmp"
    dialog.isVisible = true
    return dialog.files.toList()
}

/** En enda bild, till exempel till menyn. Null om man avbryter. */
internal fun pickImage(title: String): File? {
    val dialog = FileDialog(null as AwtFrame?, title, FileDialog.LOAD)
    dialog.file = "*.jpg;*.jpeg;*.png;*.webp;*.bmp"
    dialog.isVisible = true
    return dialog.files.firstOrNull()
}

/** En färdig bild som aldrig ändras: oföränderlig, annars kopierar Skia pixlarna varje gång den ritas. */
internal fun freezeImage(image: ImageBitmap): ImageBitmap {
    image.asSkiaBitmap().setImmutable()
    return image
}

/** Bildpunkter (ARGB utan förmultiplicerad alfa, rad för rad) som en bild att rita. */
internal fun imageFromArgb(pixels: IntArray, width: Int, height: Int): ImageBitmap {
    val image = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
    image.setRGB(0, 0, width, height, pixels, 0, width)
    return image.toComposeImageBitmap()
}

/** Muspekaren göms med kontrollerna, som i alla videospelare. */
internal val hiddenCursor: PointerIcon by lazy {
    runCatching {
        val blank = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        PointerIcon(Toolkit.getDefaultToolkit().createCustomCursor(blank, Point(0, 0), "dold"))
    }.getOrElse { PointerIcon(Cursor.getDefaultCursor()) }
}

/**
 * Bilden. Ritas om exakt när VLC levererat en ny ruta: [FrameSink.signal]
 * läses i ritsteget, så Compose ritar om just den här ytan och inget annat.
 */
@Composable
internal fun VideoSurface(
    player: VideoPlayer,
    sampleAspect: Float,
    sharp: Boolean,
    modifier: Modifier,
    crop: Boolean = false,
    // VLC ritar undertexterna i bilden själv, i storleken den startades med (se VlcRuntime).
    @Suppress("UNUSED_PARAMETER") subtitleScale: Float = 1f,
    @Suppress("UNUSED_PARAMETER") subtitleLift: Dp = 0.dp,
) {
    // Rutan hör till spelaren, inte till ytan. Byts fönster — in i eller ut ur
    // helskärm — visas samma bild direkt, även när videon står pausad och
    // inga nya rutor kommer. Den stängs när spelaren stängs (AppState).
    val holder = remember(player) {
        (player.surfaceState as? FrameHolder) ?: FrameHolder().also { player.surfaceState = it }
    }
    Canvas(modifier) {
        if (player.frames.signal.longValue < 0L) return@Canvas
        player.frames.take()?.let { holder.replace(it) }
        val frame = holder.frame ?: return@Canvas

        val frameAspect = frame.width * sampleAspect / frame.height
        val boxAspect = size.width / size.height
        val drawWidth: Float
        val drawHeight: Float
        // [crop]: hela ytan täcks och bilden beskärs, i stället för svarta kanter (brasan).
        if ((frameAspect > boxAspect) != crop) {
            drawWidth = size.width
            drawHeight = size.width / frameAspect
        } else {
            drawHeight = size.height
            drawWidth = size.height * frameAspect
        }
        val left = (size.width - drawWidth) / 2
        val top = (size.height - drawHeight) / 2

        when (frame) {
            is Frame.Yuv -> {
                val paint = holder.yuvPaint(sharp, player.frames.range) ?: return@Canvas
                drawIntoCanvas { canvas ->
                    val native = canvas.nativeCanvas
                    native.save()
                    native.translate(left, top)
                    native.scale(drawWidth / frame.width, drawHeight / frame.height)
                    native.drawRect(SkRect.makeWH(frame.width.toFloat(), frame.height.toFloat()), paint)
                    native.restore()
                }
            }
            is Frame.Rgba -> {
                val image = holder.rgbaImage ?: return@Canvas
                drawImage(
                    image = image,
                    srcOffset = IntOffset.Zero,
                    srcSize = IntSize(frame.width, frame.height),
                    dstOffset = IntOffset(left.roundToInt(), top.roundToInt()),
                    dstSize = IntSize(drawWidth.roundToInt(), drawHeight.roundToInt()),
                    filterQuality = if (sharp) FilterQuality.High else FilterQuality.Low,
                )
            }
        }
    }
}

/**
 * Brasan: filmen [file] om och om igen, beskuren så att den täcker hela
 * ytan, med sprak i volymen [volume] (0–1). En egen VLC-spelare, som startas
 * i bakgrunden och släpps när brasan inte syns. Finns ingen VLC syns bilden
 * under (se FireScene).
 */
@Composable
internal fun FireVideo(file: File, volume: Float, modifier: Modifier) {
    var player by remember(file) { mutableStateOf<VideoPlayer?>(null) }
    LaunchedEffect(file) {
        // Spelaren skapas klart även om brasan släcks under tiden, och släpps då direkt nedan.
        val created = withContext(NonCancellable + Dispatchers.IO) {
            VlcRuntime.factory()?.let { factory -> runCatching { VideoPlayer(factory) }.getOrNull() }
        } ?: return@LaunchedEffect
        try {
            created.play(file.absolutePath, userAgent = "Tv", live = false, loop = true)
            player = created
            awaitCancellation()
        } finally {
            player = null
            // Att släppa VLC kan dröja; det får inte hålla upp fönstret.
            Thread({ created.release() }, "brasa-slapp").apply { isDaemon = true }.start()
        }
    }
    val current = player
    if (current != null) {
        LaunchedEffect(current, volume) { current.setVolume((volume * 100f).roundToInt()) }
        // Filmen tonas fram över bilden när första rutan kommit, i stället för att klippa.
        val started by remember(current) { derivedStateOf { current.frames.signal.longValue > 0L } }
        val shown by androidx.compose.animation.core.animateFloatAsState(
            if (started) 1f else 0f,
            androidx.compose.animation.core.tween(FIRE_VIDEO_FADE_MS),
            label = "brasfilm",
        )
        VideoSurface(
            current,
            sampleAspect = 1f,
            sharp = false,
            modifier = modifier.clipToBounds().graphicsLayer { alpha = shown },
            crop = true,
        )
    }
}

/**
 * En levande scen (Våg, Vatten, Lava) i ytan: Skia kör launcherns skuggare på
 * grafikkortet för varje bildruta, i fönstrets egen upplösning. Står still när
 * [running] är falskt. Kan Skia inte bygga skuggaren syns scenens mörker och sken.
 */
@Composable
internal fun LiveSceneView(scene: LiveScene, look: SceneLook, modifier: Modifier, running: Boolean = true) {
    val holder = remember(scene) { ShaderHolder.create(scene.name, scene.sksl) }
    DisposableEffect(holder) {
        onDispose { holder?.close() }
    }
    DisposableEffect(Unit) {
        SceneClock.acquire()
        onDispose { SceneClock.release() }
    }
    val frame = shaderFrames(running, if (look == SceneLook.BACKDROP) BACKDROP_FRAME_NANOS else 0L)
    val view = remember { FloatArray(4) }
    Canvas(modifier.sceneFallback(scene)) {
        val width = size.width
        val height = size.height
        val nanos = frame.longValue
        val paint = holder?.paint { b ->
            val t = SceneClock.time(scene, nanos)
            sceneView(t, view)
            val c = scene.uniformColors
            b.uniform("uRes", width, height)
            b.uniform("uTime", t)
            b.uniform("uBg", c[0], c[1], c[2])
            b.uniform("uC1", c[3], c[4], c[5])
            b.uniform("uC2", c[6], c[7], c[8])
            b.uniform("uC3", c[9], c[10], c[11])
            b.uniform("uC4", c[12], c[13], c[14])
            b.uniform("uDim", look.dim)
            b.uniform("uView", view[0], view[1], view[2], view[3])
        } ?: return@Canvas
        if (width > 0f && height > 0f) {
            drawIntoCanvas { it.nativeCanvas.drawRect(SkRect.makeWH(width, height), paint) }
        }
    }
}

/**
 * Gnistor, glöd och värme ovanpå brasans film ([fx]): Skia ritar dem för varje
 * bildruta, genomskinligt, så att filmen syns under. Står still när [running]
 * är falskt.
 */
@Composable
internal fun FireFxView(fx: FireFx, modifier: Modifier, running: Boolean = true) {
    val holder = remember { ShaderHolder.create("gnistor", SceneShaders.GNISTOR_SKSL) }
    DisposableEffect(holder) {
        onDispose { holder?.close() }
    }
    val frame = shaderFrames(running, 0L)
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val nanos = frame.longValue
        val paint = holder?.paint { b ->
            b.uniform("uRes", width, height)
            b.uniform("uTime", if (SceneClock.frozen) FX_PREVIEW_SECONDS else fx.time(nanos))
            b.uniform("uFire", fx.x0, fx.x1, fx.top, fx.reach)
            b.uniform("uSlow", fx.slow)
            b.uniform("uAmount", fx.amount)
        } ?: return@Canvas
        if (width > 0f && height > 0f) {
            drawIntoCanvas { it.nativeCanvas.drawRect(SkRect.makeWH(width, height), paint) }
        }
    }
}

/**
 * Fotbollssidans kväll i Midnatt ([fx]): Skia kör stadion.agsl på grafikkortet,
 * 30 bilder i sekunden. Står still när [running] är falskt. Kan Skia inte bygga
 * skuggaren syns kvällens mörker.
 */
@Composable
internal fun StadiumView(fx: StadiumFx, modifier: Modifier, running: Boolean = true) {
    val holder = remember { ShaderHolder.create("stadion", SceneShaders.STADION_SKSL) }
    DisposableEffect(holder) {
        onDispose { holder?.close() }
    }
    val frame = shaderFrames(running, BACKDROP_FRAME_NANOS)
    Canvas(modifier.stadiumFallback()) {
        val width = size.width
        val height = size.height
        val nanos = frame.longValue
        val paint = holder?.paint { b ->
            b.uniform("uRes", width, height)
            b.uniform("uTime", fx.time(nanos))
            b.uniform("uIgnite", fx.ignite(nanos))
            b.uniform("uAmount", 1f)
        } ?: return@Canvas
        if (width > 0f && height > 0f) {
            drawIntoCanvas { it.nativeCanvas.drawRect(SkRect.makeWH(width, height), paint) }
        }
    }
}

/**
 * Ridån i Premiär ([fx]) i ytan, som ligger på sidan där [page] säger: Skia kör
 * rida.agsl på grafikkortet i varje bildruta medan [running], annars en gång.
 * [light] betyder inget här (Shield ritar då ridån lättare, över HDR).
 * [onDrawn] körs när första bilden är ritad. Kan Skia inte bygga skuggaren syns
 * det som ligger under.
 */
@Composable
internal fun CurtainView(fx: CurtainFx, page: CurtainPage, modifier: Modifier, running: Boolean, light: Boolean, onDrawn: () -> Unit) {
    val holder = remember { ShaderHolder.create("rida", SceneShaders.RIDA_SKSL) }
    DisposableEffect(holder) {
        onDispose { holder?.close() }
    }
    val frame = shaderFrames(running, 0L)
    val drawn = androidx.compose.runtime.rememberUpdatedState(onDrawn)
    LaunchedEffect(Unit) {
        withFrameNanos { }
        drawn.value()
    }
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val nanos = frame.longValue
        fx.begin(nanos)
        fx.advance(nanos)
        val paint = holder?.paint { b ->
            b.uniform("uRes", width, height)
            b.uniform("uFrame", page.x, page.y, page.width, page.height)
            b.uniform("uOpen", fx.open())
            b.uniform("uLag", fx.lag())
            b.uniform("uStack", page.stack)
        } ?: return@Canvas
        if (width > 0f && height > 0f) {
            drawIntoCanvas { it.nativeCanvas.drawRect(SkRect.makeWH(width, height), paint) }
        }
    }
}

/**
 * En egen bild som lever ([image], med himlen [sky]): Skia kör skuggaren
 * levande.agsl på grafikkortet, med bilden som barnskuggare, i fönstrets egen
 * upplösning. Står still när [running] är falskt.
 */
@Composable
internal fun LivingPictureView(image: ImageBitmap, sky: SkyKey, look: SceneLook, modifier: Modifier, running: Boolean = true) {
    val holder = remember { ShaderHolder.create("levande", SceneShaders.LEVANDE_SKSL) }
    DisposableEffect(holder) {
        onDispose { holder?.close() }
    }
    val imageShader = remember(image) {
        runCatching {
            org.jetbrains.skia.Image.makeFromBitmap(image.asSkiaBitmap()).makeShader(
                org.jetbrains.skia.FilterTileMode.CLAMP,
                org.jetbrains.skia.FilterTileMode.CLAMP,
                org.jetbrains.skia.FilterMipmap(org.jetbrains.skia.FilterMode.LINEAR, org.jetbrains.skia.MipmapMode.LINEAR),
                null,
            )
        }.getOrNull()
    }
    DisposableEffect(imageShader) {
        onDispose { imageShader?.close() }
    }
    DisposableEffect(Unit) {
        SceneClock.acquire()
        onDispose { SceneClock.release() }
    }
    val frame = shaderFrames(running, if (look == SceneLook.BACKDROP) BACKDROP_FRAME_NANOS else 0L)
    Canvas(modifier.background(Color(sky.r, sky.g, sky.b))) {
        val width = size.width
        val height = size.height
        val nanos = frame.longValue
        val child = imageShader ?: return@Canvas
        val paint = holder?.paint { b ->
            b.uniform("uRes", width, height)
            b.uniform("uTime", SceneClock.seconds(nanos))
            b.uniform("uImgSize", image.width.toFloat(), image.height.toFloat())
            b.uniform("uSky", sky.r, sky.g, sky.b)
            b.uniform("uSkyAmount", sky.amount)
            b.uniform("uDim", look.pictureDim)
            b.child("uImage", child)
        } ?: return@Canvas
        if (width > 0f && height > 0f) {
            drawIntoCanvas { it.nativeCanvas.drawRect(SkRect.makeWH(width, height), paint) }
        }
    }
}

/**
 * Bildrutans tid (System.nanoTime) för en skuggare som rör sig: uppdateras varje
 * bildruta medan [running], högst var [gap]:e nanosekund. Står still i förhandsbilderna.
 */
@Composable
private fun shaderFrames(running: Boolean, gap: Long): androidx.compose.runtime.MutableLongState {
    val frame = remember { mutableLongStateOf(System.nanoTime()) }
    LaunchedEffect(running, gap) {
        if (running && !SceneClock.frozen) {
            while (true) {
                withFrameNanos {
                    val now = System.nanoTime()
                    if (now - frame.longValue >= gap) frame.longValue = now
                }
            }
        }
    }
    return frame
}

/** Scenen bakom sidorna ritas om högst så här ofta (30 bilder i sekunden). */
private const val BACKDROP_FRAME_NANOS = 30_000_000L

/** Gnistornas tid i förhandsbilderna. */
private const val FX_PREVIEW_SECONDS = 9f

/** En Skia-skuggare med sina värden. Varje bildruta får en ny; den förra stängs. */
private class ShaderHolder private constructor(private val builder: RuntimeShaderBuilder) : AutoCloseable {
    private val paint = SkPaint()
    private var shader: Shader? = null

    fun paint(set: (RuntimeShaderBuilder) -> Unit): SkPaint? {
        val next = try {
            set(builder)
            builder.makeShader()
        } catch (e: RuntimeException) {
            return null
        }
        shader?.close()
        shader = next
        paint.shader = next
        return paint
    }

    override fun close() {
        shader?.close()
        shader = null
        paint.close()
        builder.close()
    }

    companion object {
        /** Skuggarna byggs en gång och delas; null om Skia inte kunde bygga den. */
        private val effects = HashMap<String, RuntimeEffect?>()

        fun create(key: String, sksl: String): ShaderHolder? {
            val effect = synchronized(effects) {
                effects.getOrPut(key) {
                    runCatching { RuntimeEffect.makeForShader(sksl) }
                        .onFailure { System.err.println("Skuggaren $key gick inte att bygga: ${it.message}") }
                        .getOrNull()
                }
            } ?: return null
            return runCatching { ShaderHolder(RuntimeShaderBuilder(effect)) }.getOrNull()
        }
    }
}

/** Äger rutan som visas just nu och allt som byggts av den. Stänger det när en ny tar över. */
private class FrameHolder : AutoCloseable {
    var frame: Frame? = null
        private set
    var rgbaImage: ImageBitmap? = null
        private set
    private var planes: List<SkImage> = emptyList()
    private var shader: Shader? = null
    private var shaderSharp = false
    private var shaderRange = VideoPlayer.Range.SDR
    private val paint = SkPaint()

    fun replace(next: Frame) {
        clear()
        frame = next
        when (next) {
            is Frame.Rgba -> rgbaImage = next.bitmap.asComposeImageBitmap()
            is Frame.Yuv -> planes = listOf(
                SkImage.makeFromBitmap(next.y),
                SkImage.makeFromBitmap(next.u),
                SkImage.makeFromBitmap(next.v),
            )
        }
    }

    fun yuvPaint(sharp: Boolean, range: VideoPlayer.Range): SkPaint? {
        val current = frame as? Frame.Yuv ?: return null
        if (planes.size != 3) return null
        if (shader == null || shaderSharp != sharp || shaderRange != range) {
            shader?.close()
            shader = YuvRenderer.shader(planes[0], planes[1], planes[2], current.width, current.height, sharp, range)
            shaderSharp = sharp
            shaderRange = range
        }
        val built = shader ?: return null
        paint.shader = built
        return paint
    }

    private fun clear() {
        shader?.close()
        shader = null
        planes.forEach { it.close() }
        planes = emptyList()
        rgbaImage = null
        frame?.close()
        frame = null
    }

    fun release() {
        clear()
        paint.close()
    }

    override fun close() = release()
}

/** Windows har tangentbord och fildialog; inmatningen från telefonen finns bara på Shield. */
internal const val remoteInputAvailable = false
internal const val canPickFiles = true

@Composable
internal fun RemoteInputPanel(state: AppState) = Unit

/** Menyernas upplösning väljs bara på Shield; i Windows bestämmer fönstret. */
@Composable
internal fun DisplayOptions() = Unit

/** Windows styrs med mus: omslagen förstoras lite vid hovring, ingen titel överst. */
internal const val tvLayout = false

/**
 * De nya menyernas typsnitt (MenuStyles.kt): Anton för klockan och de stora
 * namnen, och en smal Roboto för raderna. Ligger i resources/fonts, med sina
 * licenser (SIL OFL). Saknas en fil blir det systemets typsnitt i stället.
 */
internal val menuDisplayFont: FontFamily =
    menuFont("anton.ttf", FontWeight.Normal)?.let { FontFamily(it) } ?: FontFamily.Default

internal val menuCondensedFont: FontFamily =
    listOfNotNull(
        menuFont("tv_condensed_semibold.ttf", FontWeight.SemiBold),
        menuFont("tv_condensed_bold.ttf", FontWeight.Bold),
    ).takeIf { it.isNotEmpty() }?.let { FontFamily(it) } ?: FontFamily.SansSerif

/** Premiär: Jost, en geometrisk sans som filmbolagens loggor, för menyns namn och klocka. */
internal val premiereFont: FontFamily =
    listOfNotNull(
        menuFont("jost_light.ttf", FontWeight.Light),
        menuFont("jost_medium.ttf", FontWeight.Medium),
        menuFont("jost_semibold.ttf", FontWeight.SemiBold),
    ).takeIf { it.isNotEmpty() }?.let { FontFamily(it) } ?: FontFamily.SansSerif

private object MenuFonts

private fun menuFont(name: String, weight: FontWeight): Font? =
    runCatching { MenuFonts::class.java.getResourceAsStream("/fonts/$name")?.use { it.readBytes() } }
        .getOrNull()
        ?.let { bytes -> androidx.compose.ui.text.platform.Font("tv-meny-$name", bytes, weight) }

/** Under appens namn i sidomenyn. */
internal val platformName: String = if (WindowsIntegration.isMac) "Mac" else "Windows"

/**
 * Windows: helskärm i ett eget ramlöst fönster över skärmen (se Main.kt).
 * Mac: hela fönstret går över i Macens egen helskärm, med spelaren i det.
 */
internal val separateFullscreenWindow: Boolean = !WindowsIntegration.isMac

/** Bilder läggs till med fildialogen i Windows; på Shield skickas de från telefonen. */
@Composable
internal fun BackgroundUploadHint(state: AppState) = Unit

/** Shield: bilder som redan finns på enheten. Windows väljer filer med knappen i stället. */
@Composable
internal fun DeviceImagePicker(state: AppState, forMenu: Boolean = false) = Unit

/** Bilden till menyn väljs med fildialogen i Windows; på Shield skickas den från telefonen. */
@Composable
internal fun MenuLogoUploadHint(state: AppState) = Unit

/** TMDB-nyckeln skrivs med tangentbordet i Windows; på Shield kan den skickas från telefonen. */
@Composable
internal fun TmdbPhoneHint(state: AppState) = Unit

/**
 * Lägger en 3×3-matris med perspektiv (radvis: x, y och perspektivraden) på
 * ritytan, ovanpå det som redan gäller. Startens filmvägg ritas med den.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.concatPerspective(m: FloatArray) {
    // Composes 4×4-matris, kolumnvis: x, y och perspektivet; z orört.
    val v = perspectiveMatrix.values
    v[0] = m[0]
    v[4] = m[1]
    v[12] = m[2]
    v[1] = m[3]
    v[5] = m[4]
    v[13] = m[5]
    v[3] = m[6]
    v[7] = m[7]
    v[15] = m[8]
    v[2] = 0f
    v[6] = 0f
    v[8] = 0f
    v[9] = 0f
    v[10] = 1f
    v[11] = 0f
    v[14] = 0f
    drawContext.canvas.concat(perspectiveMatrix)
}

/** Återanvänds: ritningen sker bara på UI-tråden, och duken kopierar matrisen. */
private val perspectiveMatrix = androidx.compose.ui.graphics.Matrix()

/** Brasans film tonas fram över bilden ur den. */
private const val FIRE_VIDEO_FADE_MS = 700
