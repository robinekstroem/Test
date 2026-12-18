package se.norrsken.tv.desktop.ui

import se.norrsken.tv.shield.R
import se.norrsken.tv.shield.RemoteInputHost
import se.norrsken.tv.shield.TvResolution
import se.norrsken.tv.shield.TvDisplay
import se.norrsken.tv.shield.RemoteInputServer
import se.norrsken.tv.shield.SceneLink
import se.norrsken.tv.shield.GlContent
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.horizontalScroll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.background
import androidx.compose.runtime.SideEffect
import androidx.compose.foundation.layout.fillMaxSize
import se.norrsken.tv.desktop.AppState
import androidx.compose.runtime.remember
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import android.content.Intent
import android.net.Uri
import android.view.SurfaceView
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import se.norrsken.tv.desktop.data.AppDirs
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.runtime.LaunchedEffect
import se.norrsken.tv.desktop.player.VideoPlayer
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.File

// Det som skiljer Shield från Windows i gränssnittet. Samma namn och samma
// funktioner som Windows-filen, skrivna för Android.

/** Ingen rullningslist med fjärrkontroll: markeringen visar var man är. */
@Composable
fun ProvideScrollbars(palette: Palette, content: @Composable () -> Unit) {
    content()
}

@Composable
fun Scrollbar(state: LazyListState, modifier: Modifier = Modifier) = Unit

@Composable
fun Scrollbar(state: LazyGridState, modifier: Modifier = Modifier) = Unit

@Composable
fun Scrollbar(state: ScrollState, modifier: Modifier = Modifier) = Unit

@Composable
fun HorizontalBar(state: ScrollState, modifier: Modifier = Modifier) = Unit

/**
 * Ingen glöd på tv:n. Suddningen bakom varje markerat omslag, knapp och rad
 * räknades om för varje bildruta och gjorde bläddrandet tungt, och skenet
 * gjorde kanterna otydliga på tv:n. Markeringen syns i stället med fyllning,
 * ram och storlek. På datorn finns glöden kvar.
 */
@Suppress("UNUSED_PARAMETER")
fun Modifier.glow(color: Color, shape: Shape, radius: Dp = 18.dp): Modifier = this

/** Öppnar en adress, om det finns något på Shield som kan öppna den. */
internal fun openInBrowser(url: String) {
    runCatching {
        AppDirs.context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

/**
 * Musik: Spotifys tv-app (eller den vanliga), och finns ingen av dem Spotify
 * i Play Butik. Musiken spelar vidare när man kommer tillbaka hit. Falskt om
 * inget gick att öppna. Paketen står i manifestets queries, annars syns de inte.
 */
internal fun openSpotify(): Boolean {
    val context = AppDirs.context
    val packages = context.packageManager
    for (name in listOf("com.spotify.tv.android", "com.spotify.music")) {
        val intent = packages.getLeanbackLaunchIntentForPackage(name) ?: packages.getLaunchIntentForPackage(name) ?: continue
        if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
    }
    return runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.spotify.tv.android")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }.isSuccess
}

/** Ingen fildialog på en tv-box. Egna bakgrundsbilder läggs in från Windows-appen. */
internal fun pickImages(): List<File> = emptyList()

/** Ingen fildialog här heller: bilden till menyn skickas från telefonen (MenuLogoUploadHint). */
internal fun pickImage(title: String): File? = null

/** En färdig bild som aldrig ändras: Android behöver inget särskilt. */
internal fun freezeImage(image: ImageBitmap): ImageBitmap = image

/** Bildpunkter (ARGB utan förmultiplicerad alfa, rad för rad) som en bild att rita. */
internal fun imageFromArgb(pixels: IntArray, width: Int, height: Int): ImageBitmap {
    val bitmap = android.graphics.Bitmap.createBitmap(pixels, width, height, android.graphics.Bitmap.Config.ARGB_8888)
    // Ändras aldrig: tv:ns grafikkrets får den en gång för alla.
    bitmap.prepareToDraw()
    return bitmap.asImageBitmap()
}

/** Ingen muspekare att gömma; Shield styrs med fjärrkontrollen. */
internal val hiddenCursor: PointerIcon = PointerIcon.Default

/**
 * Bilden. ExoPlayer ritar direkt i en SurfaceView med hårdvarans hjälp —
 * även HDR. Ytan får bildens format; undertexterna ritas ovanpå, i storleken
 * [subtitleScale] (1 som vanligt) och lyfta [subtitleLift] när spelarens
 * knappar syns.
 */
@Composable
internal fun VideoSurface(
    player: VideoPlayer,
    sampleAspect: Float,
    sharp: Boolean,
    modifier: Modifier,
    subtitleScale: Float = 1f,
    subtitleLift: Dp = 0.dp,
) {
    // Bara bildens storlek: tiden ändras fyra gånger i sekunden och ska inte rita om ytan.
    val size by remember(player) { player.status.map { it.videoWidth to it.videoHeight }.distinctUntilChanged() }
        .collectAsState(initial = 0 to 0)
    val cues by player.cues.collectAsState()
    Box(modifier, contentAlignment = Alignment.Center) {
        val (videoWidth, videoHeight) = size
        val ratio = if (videoWidth > 0 && videoHeight > 0) {
            videoWidth * sampleAspect / videoHeight
        } else {
            16f / 9f
        }
        AndroidView(
            factory = { context -> SurfaceView(context).also { player.attachSurface(it) } },
            modifier = Modifier.aspectRatio(ratio),
            onRelease = { player.detachSurface(it) },
        )
        if (cues.isNotEmpty()) SubtitleLayer(cues, ratio, subtitleScale, subtitleLift, Modifier.fillMaxSize())
    }
}

/**
 * Undertexterna över bilden. Text: vit med svart kant, så att den syns mot
 * ljus bild också, och storleken följer bildens höjd — i den lilla bilden i
 * hörnet syns de inte alls. Står de högst upp i filmen (som när någon talar
 * längst ner i bild) ritas de där. Bilder (Blu-ray, DVB, DVD): där filmen
 * säger, i bildens mått — större med [scale], runt sin nedre mitt.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun SubtitleLayer(cues: List<androidx.media3.common.text.Cue>, ratio: Float, scale: Float, lift: Dp, modifier: Modifier) {
    val raised by androidx.compose.animation.core.animateDpAsState(lift, androidx.compose.animation.core.tween(SUBTITLE_LIFT_MS), label = "undertext")
    androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
        val boxWidth = maxWidth
        val boxHeight = maxHeight
        if (boxWidth <= 0.dp || boxHeight <= 0.dp) return@BoxWithConstraints
        // Bildens ruta i ytan: svarta kanter upptill och nedtill (eller på sidorna).
        val wide = boxWidth / boxHeight > ratio
        val frameWidth = if (wide) boxHeight * ratio else boxWidth
        val frameHeight = if (wide) boxHeight else boxWidth / ratio
        val frameLeft = (boxWidth - frameWidth) / 2
        val frameTop = (boxHeight - frameHeight) / 2
        // Den lilla bilden i hörnet: för liten för att läsa, så inget ritas.
        if (frameHeight < SUBTITLE_MIN_FRAME) return@BoxWithConstraints
        val density = androidx.compose.ui.platform.LocalDensity.current

        cues.forEach { cue ->
            val bitmap = cue.bitmap ?: return@forEach
            if (bitmap.width <= 0 || bitmap.height <= 0) return@forEach
            // Bara ett omslag runt bilden, ingen kopia.
            val image = bitmap.asImageBitmap()
            var width = frameWidth * (cue.size.takeIf { it != androidx.media3.common.text.Cue.DIMEN_UNSET && it > 0f } ?: 0.5f)
            var height = if (cue.bitmapHeight != androidx.media3.common.text.Cue.DIMEN_UNSET && cue.bitmapHeight > 0f) {
                frameHeight * cue.bitmapHeight
            } else {
                width * (bitmap.height.toFloat() / bitmap.width)
            }
            val anchorX = frameLeft + frameWidth * (cue.position.takeIf { it != androidx.media3.common.text.Cue.DIMEN_UNSET } ?: 0.5f)
            val anchorY = frameTop + frameHeight * (cue.line.takeIf { it != androidx.media3.common.text.Cue.DIMEN_UNSET } ?: 0.92f)
            var x = when (cue.positionAnchor) {
                androidx.media3.common.text.Cue.ANCHOR_TYPE_END -> anchorX - width
                androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE -> anchorX - width / 2
                else -> anchorX
            }
            var y = when (cue.lineAnchor) {
                androidx.media3.common.text.Cue.ANCHOR_TYPE_END -> anchorY - height
                androidx.media3.common.text.Cue.ANCHOR_TYPE_MIDDLE -> anchorY - height / 2
                else -> anchorY
            }
            if (scale != 1f) {
                // Större: växer runt sin nedre mitt, så att raden står kvar där den stod.
                val grownWidth = width * scale
                val grownHeight = height * scale
                x -= (grownWidth - width) / 2
                y -= grownHeight - height
                width = grownWidth
                height = grownHeight
            }
            // Aldrig bredare eller högre än ytan.
            val fit = minOf(1f, boxWidth / width, boxHeight / height)
            if (fit < 1f) {
                x += (width - width * fit) / 2
                y += height - height * fit
                width *= fit
                height *= fit
            }
            // Knapparna syns: lyft det som annars hamnar bakom dem.
            if (raised > 0.dp) y = minOf(y, boxHeight - raised - height)
            x = x.coerceIn(0.dp, (boxWidth - width).coerceAtLeast(0.dp))
            y = y.coerceIn(0.dp, (boxHeight - height).coerceAtLeast(0.dp))
            androidx.compose.foundation.Image(
                image,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.FillBounds,
                modifier = Modifier
                    .offset(x = x, y = y)
                    .size(width, height),
            )
        }

        val texts = cues.filter { it.bitmap == null && !it.text.isNullOrBlank() }
        if (texts.isNotEmpty()) {
            val fontPx = with(density) { (frameHeight * SUBTITLE_TEXT_FRACTION * scale).toPx() }
            val fontSize = with(density) { fontPx.toSp() }
            val (top, bottom) = texts.partition { it.atTop() }
            val edge = frameHeight * SUBTITLE_EDGE_FRACTION
            val side = (boxWidth - frameWidth * SUBTITLE_WIDTH_FRACTION) / 2
            if (bottom.isNotEmpty()) {
                val fromBottom = maxOf(boxHeight - (frameTop + frameHeight) + edge, raised + edge / 2)
                OutlinedCaption(
                    caption(bottom),
                    fontSize,
                    fontPx,
                    Modifier.align(Alignment.BottomCenter).padding(start = side, end = side, bottom = fromBottom),
                )
            }
            if (top.isNotEmpty()) {
                OutlinedCaption(
                    caption(top),
                    fontSize,
                    fontPx,
                    Modifier.align(Alignment.TopCenter).padding(start = side, end = side, top = frameTop + edge),
                )
            }
        }
    }
}

/** Står raden i filmens övre del? Annars ritas den nedtill, som vanligt. */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
private fun androidx.media3.common.text.Cue.atTop(): Boolean {
    if (line == androidx.media3.common.text.Cue.DIMEN_UNSET) return false
    return when (lineType) {
        androidx.media3.common.text.Cue.LINE_TYPE_FRACTION -> line < 0.4f && lineAnchor != androidx.media3.common.text.Cue.ANCHOR_TYPE_END
        // Radnummer räknas uppifrån när de är positiva, nerifrån när de är negativa.
        androidx.media3.common.text.Cue.LINE_TYPE_NUMBER -> line >= 0f && line < 5f
        else -> false
    }
}

/**
 * Raderna som en text, med kursivt, fetstil och understrykning kvar (repliker
 * i kursiv är vanligt). Tomrum först och sist tas bort.
 */
private fun caption(cues: List<androidx.media3.common.text.Cue>): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        cues.forEachIndexed { index, cue ->
            val text = cue.text ?: return@forEachIndexed
            var start = 0
            var end = text.length
            while (start < end && text[start].isWhitespace()) start++
            while (end > start && text[end - 1].isWhitespace()) end--
            if (start >= end) return@forEachIndexed
            if (length > 0) append('\n')
            val offset = length
            append(text.subSequence(start, end).toString())
            if (text is android.text.Spanned) {
                for (span in text.getSpans(start, end, Any::class.java)) {
                    val from = (text.getSpanStart(span).coerceAtLeast(start) - start) + offset
                    val to = (text.getSpanEnd(span).coerceAtMost(end) - start) + offset
                    if (to <= from) continue
                    val style = when (span) {
                        is android.text.style.StyleSpan -> when (span.style) {
                            android.graphics.Typeface.ITALIC -> androidx.compose.ui.text.SpanStyle(fontStyle = FontStyle.Italic)
                            android.graphics.Typeface.BOLD -> androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)
                            android.graphics.Typeface.BOLD_ITALIC ->
                                androidx.compose.ui.text.SpanStyle(fontStyle = FontStyle.Italic, fontWeight = FontWeight.Bold)
                            else -> null
                        }
                        is android.text.style.UnderlineSpan ->
                            androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
                        else -> null
                    } ?: continue
                    addStyle(style, from, to)
                }
            }
        }
    }

/**
 * En undertext: vit text med en svart kant runt bokstäverna och en mjuk skugga
 * under. Kanten ritas först, med samma mått, så att den ligger exakt under.
 */
@Composable
private fun OutlinedCaption(text: androidx.compose.ui.text.AnnotatedString, fontSize: androidx.compose.ui.unit.TextUnit, fontPx: Float, modifier: Modifier) {
    val base = androidx.compose.ui.text.TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Medium,
        fontSize = fontSize,
        lineHeight = fontSize * 1.2f,
        textAlign = TextAlign.Center,
    )
    Box(modifier) {
        Text(
            text,
            style = base.copy(
                color = Color.Black,
                drawStyle = androidx.compose.ui.graphics.drawscope.Stroke(
                    width = fontPx * SUBTITLE_OUTLINE,
                    join = androidx.compose.ui.graphics.StrokeJoin.Round,
                ),
            ),
        )
        Text(
            text,
            style = base.copy(
                color = Color.White,
                shadow = Shadow(color = Color.Black.copy(alpha = 0.55f), offset = Offset(0f, fontPx * 0.05f), blurRadius = fontPx * 0.12f),
            ),
        )
    }
}

/** Textens storlek, som del av bildens höjd (Normal; Stor och Extra stor är större). */
private const val SUBTITLE_TEXT_FRACTION = 0.04f
/** Avståndet till bildens kant, som del av bildens höjd. */
private const val SUBTITLE_EDGE_FRACTION = 0.07f
/** Hur bred en rad får bli, som del av bildens bredd. */
private const val SUBTITLE_WIDTH_FRACTION = 0.86f
/** Kanten runt bokstäverna, som del av textens storlek. */
private const val SUBTITLE_OUTLINE = 0.13f
/** Mindre bild än så här (den lilla i hörnet): inga undertexter. */
private val SUBTITLE_MIN_FRAME = 300.dp
private const val SUBTITLE_LIFT_MS = 260

/**
 * Brasan: filmen [file] om och om igen, utan skarv, med sprak i volymen
 * [volume] (0–1). En egen liten spelare, skild från den vanliga: den tar
 * inte ljudet från Spotify (ingen ljudfokus), och byter aldrig tv:ns
 * bildfrekvens. Bilden täcker hela ytan och beskärs hellre än får kanter.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun FireVideo(file: File, volume: Float, modifier: Modifier) {
    val player = remember(file) {
        androidx.media3.exoplayer.ExoPlayer.Builder(AppDirs.context)
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                false,
            )
            .build()
            .apply {
                setVideoChangeFrameRateStrategy(androidx.media3.common.C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF)
                repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
                setMediaItem(androidx.media3.common.MediaItem.fromUri(Uri.fromFile(file)))
                prepare()
                playWhenReady = true
            }
    }
    LaunchedEffect(player, volume) { player.volume = volume.coerceIn(0f, 1f) }
    // Filmen tonas fram över bilden när första rutan visats, i stället för att klippa
    // (och en tom yta syns aldrig medan den startar).
    var started by remember(player) { androidx.compose.runtime.mutableStateOf(false) }
    DisposableEffect(player) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onRenderedFirstFrame() {
                started = true
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }
    val shown by androidx.compose.animation.core.animateFloatAsState(
        if (started) 1f else 0f,
        androidx.compose.animation.core.tween(FIRE_VIDEO_FADE_MS),
        label = "brasfilm",
    )
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        // Filmen är 16:9: täcker ytan, och det som sticker ut beskärs.
        val aspect = 16f / 9f
        val wide = maxWidth / maxHeight > aspect
        val width = if (wide) maxWidth else maxHeight * aspect
        val height = if (wide) maxWidth / aspect else maxHeight
        AndroidView(
            factory = { context -> android.view.TextureView(context).also { player.setVideoTextureView(it) } },
            modifier = Modifier.requiredSize(width, height).graphicsLayer { alpha = shown },
        )
    }
}

/**
 * En levande scen (Våg, Vatten, Lava): OpenGL ES ritar launcherns skuggare i
 * en egen tråd (SceneRenderer), i en TextureView som tonas fram när första
 * bilden är klar. Under den syns scenens mörker och sken. Står still när
 * [running] är falskt.
 */
@Composable
internal fun LiveSceneView(scene: LiveScene, look: SceneLook, modifier: Modifier, running: Boolean = true) {
    var started by remember { androidx.compose.runtime.mutableStateOf(false) }
    val shown by androidx.compose.animation.core.animateFloatAsState(
        if (started) 1f else 0f,
        androidx.compose.animation.core.tween(SCENE_FADE_MS),
        label = "scen",
    )
    val link = remember { SceneLink() }
    link.onStarted = { started = true }
    SideEffect { link.update(GlContent.Scene(scene, look), running) }
    DisposableEffect(Unit) {
        SceneClock.acquire()
        onDispose { SceneClock.release() }
    }
    Box(modifier.sceneFallback(scene)) {
        AndroidView(
            factory = { context -> android.view.TextureView(context).also { link.bind(it) } },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown },
        )
    }
}

/**
 * Gnistor, glöd och värme ovanpå brasans film ([fx]): OpenGL ES ritar dem i en
 * genomskinlig TextureView ovanpå filmen. Står still när [running] är falskt.
 */
@Composable
internal fun FireFxView(fx: FireFx, modifier: Modifier, running: Boolean = true) {
    val link = remember { SceneLink() }
    SideEffect { link.update(GlContent.Fx(fx), running) }
    AndroidView(
        factory = { context ->
            android.view.TextureView(context).also {
                it.isOpaque = false
                link.bind(it)
            }
        },
        modifier = modifier,
    )
}

/**
 * Fotbollssidans kväll i Midnatt ([fx]): OpenGL ES ritar stadion.agsl i en
 * TextureView som tonas fram när första bilden är klar. Under den syns
 * kvällens mörker. Står still när [running] är falskt.
 */
@Composable
internal fun StadiumView(fx: StadiumFx, modifier: Modifier, running: Boolean = true) {
    var started by remember { androidx.compose.runtime.mutableStateOf(false) }
    val shown by androidx.compose.animation.core.animateFloatAsState(
        if (started) 1f else 0f,
        androidx.compose.animation.core.tween(STADIUM_FADE_MS),
        label = "stadion",
    )
    val link = remember { SceneLink() }
    link.onStarted = { started = true }
    SideEffect { link.update(GlContent.Stadium(fx), running) }
    Box(modifier.stadiumFallback()) {
        AndroidView(
            factory = { context -> android.view.TextureView(context).also { link.bind(it) } },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown },
        )
    }
}

/** Strålkastarnas yta tonas fram snabbt: den börjar mörk, innan de tänds. */
private const val STADIUM_FADE_MS = 220

/**
 * Ridån i Premiär ([fx]) i ytan, som ligger på sidan där [page] säger: OpenGL ES
 * ritar rida.agsl i en genomskinlig TextureView, i varje bild medan [running],
 * annars en gång. [light]: över en HDR-bild, där tv:n och Shield har mer att
 * göra — ridån ritas då i lägre upplösning. [onDrawn] körs när första bilden är ritad.
 */
@Composable
internal fun CurtainView(fx: CurtainFx, page: CurtainPage, modifier: Modifier, running: Boolean, light: Boolean, onDrawn: () -> Unit) {
    val link = remember { SceneLink() }
    val drawn = androidx.compose.runtime.rememberUpdatedState(onDrawn)
    link.onStarted = { drawn.value() }
    SideEffect { link.update(GlContent.Curtain(fx, page, light), running) }
    AndroidView(
        factory = { context ->
            android.view.TextureView(context).also {
                it.isOpaque = false
                link.bind(it)
            }
        },
        modifier = modifier,
    )
}

/**
 * En egen bild som lever ([image], med himlen [sky]): OpenGL ES ritar skuggaren
 * levande.agsl med bilden som textur, i en TextureView som tonas fram när första
 * bilden är klar. Står still när [running] är falskt.
 */
@Composable
internal fun LivingPictureView(image: ImageBitmap, sky: SkyKey, look: SceneLook, modifier: Modifier, running: Boolean = true) {
    var started by remember(image) { androidx.compose.runtime.mutableStateOf(false) }
    val shown by androidx.compose.animation.core.animateFloatAsState(
        if (started) 1f else 0f,
        androidx.compose.animation.core.tween(SCENE_FADE_MS),
        label = "bild",
    )
    val link = remember { SceneLink() }
    link.onStarted = { started = true }
    val bitmap = remember(image) { image.asAndroidBitmap() }
    SideEffect { link.update(GlContent.Picture(bitmap, sky, look), running) }
    DisposableEffect(Unit) {
        SceneClock.acquire()
        onDispose { SceneClock.release() }
    }
    Box(modifier.background(androidx.compose.ui.graphics.Color(sky.r, sky.g, sky.b))) {
        AndroidView(
            factory = { context -> android.view.TextureView(context).also { link.bind(it) } },
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = shown },
        )
    }
}

/** Shield: källor och bilder skickas från telefonen i stället för med fjärrkontrollen. */
internal const val remoteInputAvailable = true
internal const val canPickFiles = false

/**
 * Adressen och koden för webbsidan där källor och bakgrundsbilder skickas
 * från telefonen. Sidan finns bara så länge den här panelen visas.
 */
@Composable
internal fun RemoteInputPanel(state: AppState) {
    val palette = LocalPalette.current
    val server = rememberRemoteInput(state)
    val big = MaterialTheme.typography.headlineSmall.copy(
        fontFamily = FontFamily.Monospace,
        fontStyle = FontStyle.Normal,
        fontWeight = FontWeight.SemiBold,
        shadow = null,
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Slipp skriva långa adresser med fjärrkontrollen. Öppna adressen i webbläsaren på telefonen eller " +
                "datorn, på samma wifi som Shield, och klistra in spellistan där. Bakgrundsbilder och en egen bild till menyn skickas samma väg.",
            style = MaterialTheme.typography.bodyLarge,
            color = palette.textSecondary,
        )
        val address = server.address
        val problem = server.problem
        when {
            address != null -> {
                Text(address, style = big, color = palette.focus)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Kod", style = MaterialTheme.typography.titleMedium, color = palette.textSecondary)
                    Text(server.pin, style = big, color = palette.textPrimary)
                }
            }
            problem != null -> Text(problem, style = MaterialTheme.typography.bodyLarge, color = palette.alert)
            else -> Text("Startar…", style = MaterialTheme.typography.bodyLarge, color = palette.textTertiary)
        }
        server.lastMessage?.let { Text(it, style = MaterialTheme.typography.bodyLarge, color = palette.signal) }
    }
}

/**
 * Menyernas upplösning. Högre får plats med mer, som en datorskärm; texten
 * växer med så att den går att läsa från soffan.
 */
@Composable
internal fun DisplayOptions() {
    val palette = LocalPalette.current
    // Vad som faktiskt ritas: fönstrets bildpunkter, och vad tv:n får.
    val metrics = LocalContext.current.resources.displayMetrics
    val mode = LocalView.current.display?.mode
    val window = "${metrics.widthPixels} × ${metrics.heightPixels}"
    val output = mode?.let { "${it.physicalWidth} × ${it.physicalHeight}" }
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Storlek på menyerna", style = MaterialTheme.typography.titleMedium, color = palette.textPrimary)
        Text(
            "Ändrar hur stort allt är och hur mycket som får plats, inte skärpan.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        Text(
            if (output != null && output != window) {
                "Menyerna ritas i $window bildpunkter, som Android TV gör för alla appar, och skalas upp till tv:ns $output. Filmer och serier spelas i full upplösning."
            } else {
                "Menyerna ritas i $window bildpunkter, tv:ns fulla upplösning."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvResolution.entries.forEach { option ->
                Chip(option.label, selected = TvDisplay.resolution == option, onClick = { TvDisplay.select(option) })
            }
        }
    }
}

/** Shield styrs med fjärrkontroll: tydlig markering och titeln man står på överst. */
internal const val tvLayout = true

/**
 * De nya menyernas typsnitt (MenuStyles.kt): Anton för klockan och de stora
 * namnen, och en smal Roboto för raderna. Ligger i res/font; licenserna
 * (SIL OFL) i assets/licenses.
 */
internal val menuDisplayFont: FontFamily = FontFamily(Font(R.font.anton))

internal val menuCondensedFont: FontFamily = FontFamily(
    Font(R.font.tv_condensed_semibold, FontWeight.SemiBold),
    Font(R.font.tv_condensed_bold, FontWeight.Bold),
)

/** Premiär: Jost, en geometrisk sans som filmbolagens loggor, för menyns namn och klocka. */
internal val premiereFont: FontFamily = FontFamily(
    Font(R.font.jost_light, FontWeight.Light),
    Font(R.font.jost_medium, FontWeight.Medium),
    Font(R.font.jost_semibold, FontWeight.SemiBold),
)

/** Under appens namn i sidomenyn. */
internal const val platformName = "Shield"

/** Sidan för inmatning från telefonen, delad av rutorna och stängd när ingen visas. */
@Composable
private fun rememberRemoteInput(state: AppState): RemoteInputServer {
    val server = remember { RemoteInputHost.acquire(state) }
    DisposableEffect(server) {
        onDispose { RemoteInputHost.release() }
    }
    return server
}

/** TMDB-nyckeln på Shield: klistras in i telefonen, på samma sida som spellistorna. */
@Composable
internal fun TmdbPhoneHint(state: AppState) {
    val palette = LocalPalette.current
    val server = rememberRemoteInput(state)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            "Enklast: öppna adressen i webbläsaren på telefonen, skriv koden och klistra in nyckeln under TMDB-nyckel.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        val address = server.address
        if (address != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    address,
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, fontStyle = FontStyle.Normal, shadow = null),
                    color = palette.focus,
                )
                Text(
                    "Kod ${server.pin}",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, fontStyle = FontStyle.Normal, shadow = null),
                    color = palette.textPrimary,
                )
            }
        } else {
            Text(server.problem ?: "Startar…", style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary)
        }
    }
}

/**
 * Egna bakgrundsbilder som redan finns på Shield, till exempel skickade med appen
 * Send Files to TV (de hamnar i Download). Första gången frågar Android om appen
 * får läsa bilderna. Den valda bilden kopieras in bland bakgrunderna, eller
 * blir bilden högst upp i Premiär-menyn ([forMenu]).
 */
@Composable
internal fun DeviceImagePicker(state: AppState, forMenu: Boolean = false) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var images by remember { androidx.compose.runtime.mutableStateOf<List<se.norrsken.tv.shield.DeviceImages.Item>?>(null) }
    var note by remember { androidx.compose.runtime.mutableStateOf<String?>(null) }
    val permission = if (android.os.Build.VERSION.SDK_INT >= 33) {
        android.Manifest.permission.READ_MEDIA_IMAGES
    } else {
        android.Manifest.permission.READ_EXTERNAL_STORAGE
    }
    fun load() {
        note = "Letar efter bilder…"
        scope.launch {
            val found = withContext(Dispatchers.IO) { se.norrsken.tv.shield.DeviceImages.find(context) }
            images = found
            note = when {
                found.isEmpty() -> "Inga bilder hittades på Shield. Skicka bilden med Send Files to TV och tryck igen."
                forMenu -> "Välj bilden med fjärrkontrollen. Den läggs högst upp i menyn."
                else -> "Välj bilden med fjärrkontrollen. Den läggs till bland bakgrunderna."
            }
        }
    }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) load() else note = "Tv fick inte läsa bilderna på Shield. Tryck igen och välj Tillåt."
    }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SecondaryButton(
                "Välj bild på Shield",
                onClick = {
                    val granted = context.checkSelfPermission(permission) == android.content.pm.PackageManager.PERMISSION_GRANTED
                    if (granted) load() else ask.launch(permission)
                },
                icon = Glyphs.Add,
            )
            Text(
                "Skickad med Send Files to TV? Den hamnar i Download på Shield och syns här.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.textTertiary,
            )
        }
        val list = images
        if (!list.isNullOrEmpty()) {
            Row(
                Modifier.horizontalScroll(androidx.compose.foundation.rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (item in list) {
                    DeviceImageThumb(item) {
                        scope.launch {
                            val file = withContext(Dispatchers.IO) { se.norrsken.tv.shield.DeviceImages.copy(context, item) }
                            if (file == null) {
                                note = "Bilden gick inte att läsa."
                            } else if (forMenu) {
                                state.setMenuLogo(file)
                                images = null
                                note = "Bilden är vald. Den syns högst upp i menyn."
                            } else {
                                state.addBackgrounds(listOf(file))
                                images = null
                                note = "Bilden är tillagd."
                            }
                        }
                    }
                }
            }
        }
        note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = palette.textSecondary) }
    }
}

/** En bild på Shield, liten, att välja med fjärrkontrollen. */
@Composable
private fun DeviceImageThumb(item: se.norrsken.tv.shield.DeviceImages.Item, onClick: () -> Unit) {
    val palette = LocalPalette.current
    val context = LocalContext.current
    val bitmap by androidx.compose.runtime.produceState<ImageBitmap?>(null, item.uri) {
        value = withContext(Dispatchers.IO) {
            se.norrsken.tv.shield.DeviceImages.thumbnail(context, item, 360)?.asImageBitmap()
        }
    }
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp)
    Pressable(
        onClick = onClick,
        modifier = Modifier.requiredSize(width = 176.dp, height = 99.dp),
        shape = shape,
    ) {
        Box(Modifier.fillMaxSize().background(palette.surfaceRaised)) {
            bitmap?.let {
                androidx.compose.foundation.Image(
                    bitmap = it,
                    contentDescription = item.name,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

/** Egna bakgrundsbilder på Shield: skickas från telefonen eller datorn, till samma sida som spellistorna. */
@Composable
internal fun BackgroundUploadHint(state: AppState) = PhoneUploadHint(
    state,
    "Lägg till bilder från telefonen eller datorn: öppna adressen i webbläsaren, skriv koden och välj bilder under Bakgrundsbild.",
)

/** Bilden högst upp i Premiär-menyn: skickas från telefonen eller datorn, till samma sida. */
@Composable
internal fun MenuLogoUploadHint(state: AppState) = PhoneUploadHint(
    state,
    "Skicka bilden från telefonen eller datorn: öppna adressen i webbläsaren, skriv koden och välj bilden under Logga i menyn.",
)

/** Adressen och koden till sidan på telefonen, med vad man gör där. */
@Composable
private fun PhoneUploadHint(state: AppState, text: String) {
    val palette = LocalPalette.current
    val server = rememberRemoteInput(state)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textSecondary,
        )
        val address = server.address
        if (address != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(
                    address,
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, fontStyle = FontStyle.Normal, shadow = null),
                    color = palette.focus,
                )
                Text(
                    "Kod ${server.pin}",
                    style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace, fontStyle = FontStyle.Normal, shadow = null),
                    color = palette.textPrimary,
                )
            }
        } else {
            Text(server.problem ?: "Startar…", style = MaterialTheme.typography.bodyMedium, color = palette.textTertiary)
        }
    }
}

/**
 * Shield: spelaren täcker alltid hela tv:n, så helskärm är bara samma ruta.
 * Något eget helskärmsfönster finns inte, och skärmen under ska aldrig bli svart.
 */
internal const val separateFullscreenWindow = false

/** Återanvänds: ritningen sker bara på UI-tråden, och duken kopierar matrisen. */
private val perspectiveMatrix = android.graphics.Matrix()

/**
 * Lägger en 3×3-matris med perspektiv (radvis: x, y och perspektivraden) på
 * ritytan, ovanpå det som redan gäller. Startens filmvägg ritas med den.
 */
internal fun androidx.compose.ui.graphics.drawscope.DrawScope.concatPerspective(m: FloatArray) {
    perspectiveMatrix.setValues(m)
    drawContext.canvas.nativeCanvas.concat(perspectiveMatrix)
}

/** Brasans film tonas fram över bilden ur den. */
private const val FIRE_VIDEO_FADE_MS = 700

/** Scenen tonas fram när första bilden är ritad. */
private const val SCENE_FADE_MS = 600
