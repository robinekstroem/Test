package se.norrsken.tv.shield

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.Process
import android.util.Log
import android.view.Choreographer
import se.norrsken.tv.desktop.ui.CurtainFx
import se.norrsken.tv.desktop.ui.CurtainPage
import se.norrsken.tv.desktop.ui.FireFx
import se.norrsken.tv.desktop.ui.LiveScene
import se.norrsken.tv.desktop.ui.SceneClock
import se.norrsken.tv.desktop.ui.SceneLook
import se.norrsken.tv.desktop.ui.SceneShaders
import se.norrsken.tv.desktop.ui.SkyKey
import se.norrsken.tv.desktop.ui.StadiumFx
import se.norrsken.tv.desktop.ui.sceneView
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Det en yta i scenernas tråd visar. */
internal sealed class GlContent {
    /** En scen ur Polarnatt (Våg, Vatten, Lava). */
    data class Scene(val scene: LiveScene, val look: SceneLook) : GlContent()

    /** Gnistorna ovanpå brasan: genomskinligt, filmen syns under. */
    data class Fx(val fx: FireFx) : GlContent()

    /** En egen bild som lever. Bilden jämförs som samma objekt. */
    data class Picture(val bitmap: Bitmap, val sky: SkyKey, val look: SceneLook) : GlContent()

    /** Fotbollssidans kväll i Midnatt: strålkastarna, dammet och blixtarna. */
    data class Stadium(val fx: StadiumFx) : GlContent()

    /**
     * Ridån i Premiär: genomskinligt utanför tyget. [page]: var ytan ligger på sidan.
     * [light]: över en HDR-bild, ritas i lägre upplösning.
     */
    data class Curtain(val fx: CurtainFx, val page: CurtainPage, val light: Boolean = false) : GlContent()
}

/**
 * Scenerna (Våg, Vatten, Lava), brasans gnistor och de levande bilderna på
 * Shield. Android 11 har ingen AGSL, så de ritas med OpenGL ES 3 i en egen
 * tråd, en TextureView per vy, med samma skuggare som Skia använder i Windows
 * (SceneShaders.kt, GLSL-versionen).
 *
 * Tråden ritar i takt med skärmen (Choreographer) och bara det som rör sig.
 * Hinner grafikkortet inte med — sidorna ovanpå ska alltid vara mjuka — tar
 * den ner bildtakten och sedan upplösningen, ett steg i taget, och kommer ihåg
 * vad som gick för nästa gång. I helskärm (skärmsläckaren) börjar den i full
 * upplösning och 60 bilder i sekunden; bakom sidorna i lite lägre upplösning
 * och 30, eftersom den där är mörkare och delvis täckt.
 */
internal object SceneRenderer {
    private const val TAG = "TvScener"

    /** En yta som visar något. Fälten ändras bara i scenernas tråd. */
    class Target internal constructor(
        internal val texture: SurfaceTexture,
        internal val onFirstFrame: () -> Unit,
    ) {
        internal var width = 0
        internal var height = 0
        internal var content: GlContent = GlContent.Scene(LiveScene.WAVE, SceneLook.FULL)
        internal var running = false
        internal var surface: EGLSurface = EGL14.EGL_NO_SURFACE
        internal var bufferWidth = 0
        internal var bufferHeight = 0
        internal var level = 0
        internal var rendered = false
        /** Något ändrades (innehåll, storlek, nivå): en ny bild behövs även om den står still. */
        internal var dirty = true
        internal var failed = false
        internal var vsyncs = 0L
        // Hur det går: ritade bilder och hur många som kom för sent, sedan [statsFrom].
        internal var statsFrom = 0L
        internal var statsFrames = 0
        internal var statsLate = 0
        internal var lastDraw = 0L
    }

    /** Upplösning (del av ytan) och hur många skärmbilder varje bild visas, i steg nedåt. */
    private class Level(val scale: Float, val interval: Int)

    private val SCENE_FULL = listOf(Level(1f, 1), Level(1f, 2), Level(0.85f, 2), Level(0.7f, 2), Level(0.6f, 2), Level(0.5f, 2))
    private val SCENE_BACKDROP = listOf(Level(0.75f, 2), Level(0.62f, 2), Level(0.5f, 2))
    private val SMALL = listOf(Level(1f, 2))
    private val FX = listOf(Level(1f, 1), Level(1f, 2), Level(0.75f, 2))
    private val PICTURE_FULL = listOf(Level(1f, 1), Level(1f, 2), Level(0.85f, 2), Level(0.7f, 2))
    private val PICTURE_BACKDROP = listOf(Level(0.85f, 2), Level(0.7f, 2), Level(0.5f, 2))
    /** Strålkastarna bakom fotbollen: 30 bilder i sekunden, i full upplösning så länge det går (dammet är fint). */
    private val STADIUM = listOf(Level(1f, 2), Level(0.8f, 2), Level(0.65f, 2), Level(0.5f, 2))
    /**
     * Ridån som öppnas: alltid 60 bilder i sekunden, så att tyget glider mjukt, i
     * lägre upplösning (sammet har inga skarpa detaljer). Ridåerna i kanterna ritas
     * en gång, skarpt.
     */
    private val CURTAIN = listOf(Level(0.6f, 1), Level(0.5f, 1), Level(0.42f, 1), Level(0.42f, 2))
    private val CURTAIN_STILL = listOf(Level(1f, 1))
    /** Över en HDR-bild: Shield och tv:n har mer att göra, ridån tar mindre men går lika mjukt. */
    private val CURTAIN_LIGHT = listOf(Level(0.45f, 1), Level(0.38f, 1), Level(0.38f, 2))

    private fun levels(content: GlContent): List<Level> = when (content) {
        is GlContent.Scene -> when (content.look) {
            SceneLook.FULL -> SCENE_FULL
            SceneLook.BACKDROP -> SCENE_BACKDROP
            SceneLook.MINI -> SMALL
        }
        is GlContent.Fx -> FX
        is GlContent.Picture -> when (content.look) {
            SceneLook.FULL -> PICTURE_FULL
            SceneLook.BACKDROP -> PICTURE_BACKDROP
            SceneLook.MINI -> SMALL
        }
        is GlContent.Stadium -> STADIUM
        is GlContent.Curtain -> when {
            !content.fx.opening -> CURTAIN_STILL
            content.light -> CURTAIN_LIGHT
            else -> CURTAIN
        }
    }

    /** Vilken sorts vy, för att komma ihåg vilken nivå som räckte. */
    private fun kind(content: GlContent): String = when (content) {
        is GlContent.Scene -> "scen-${content.look}"
        is GlContent.Fx -> "gnistor"
        is GlContent.Picture -> "bild-${content.look}"
        is GlContent.Stadium -> "stadion"
        is GlContent.Curtain -> when {
            !content.fx.opening -> "rida-kant"
            content.light -> "rida-hdr"
            else -> "rida"
        }
    }

    /** Den nivå som senast räckte för varje sorts vy: nästa vy börjar där. */
    private val knownLevel = HashMap<String, Int>()

    private fun startLevel(content: GlContent): Int = (knownLevel[kind(content)] ?: 0).coerceIn(0, levels(content).lastIndex)

    private val thread: HandlerThread by lazy {
        HandlerThread("Scener", Process.THREAD_PRIORITY_DISPLAY).also { it.start() }
    }
    private val handler: Handler by lazy { Handler(thread.looper) }
    private val main = Handler(Looper.getMainLooper())

    // Allt nedan används bara i scenernas tråd.
    private val targets = ArrayList<Target>()
    private var choreographer: Choreographer? = null
    private var scheduled = false
    /** Tiden mellan två skärmbilder (60 Hz om inget annat sagts). */
    private var vsyncNanos = 16_666_667L
    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var config: EGLConfig? = null
    private var eglBroken = false
    private var glReady = false
    private val programs = HashMap<String, Program?>()
    private val textures = HashMap<Bitmap, Tex>()
    private val view = FloatArray(4)

    private val frameCallback = Choreographer.FrameCallback { nanos -> onFrame(nanos) }

    /**
     * Börjar visa [content] i [texture] ([width] × [height] bildpunkter), på en
     * skärm som visar [refreshRate] bilder i sekunden. [onFirstFrame] körs på huvudtråden.
     */
    fun attach(
        texture: SurfaceTexture,
        width: Int,
        height: Int,
        content: GlContent,
        running: Boolean,
        refreshRate: Float,
        onFirstFrame: () -> Unit,
    ): Target {
        val target = Target(texture, onFirstFrame)
        handler.post {
            if (refreshRate in 20f..240f) vsyncNanos = (1_000_000_000.0 / refreshRate).toLong()
            target.width = width
            target.height = height
            target.content = content
            target.running = running
            target.level = startLevel(content)
            targets.add(target)
            if (!ensureEgl() || !makeSurface(target)) {
                target.failed = true
            }
            schedule()
        }
        return target
    }

    fun resize(target: Target, width: Int, height: Int) {
        handler.post {
            if (target.width == width && target.height == height) return@post
            target.width = width
            target.height = height
            if (!target.failed) {
                destroySurface(target)
                if (!makeSurface(target)) target.failed = true
            }
            target.dirty = true
            schedule()
        }
    }

    fun update(target: Target, content: GlContent, running: Boolean) {
        handler.post {
            if (target.content == content && target.running == running) return@post
            val newKind = kind(target.content) != kind(content)
            val oldPicture = (target.content as? GlContent.Picture)?.bitmap
            target.content = content
            target.running = running
            if (newKind && !target.failed) {
                target.level = startLevel(content)
                destroySurface(target)
                if (!makeSurface(target)) target.failed = true
            }
            if (oldPicture != null) releaseUnused(oldPicture)
            target.dirty = true
            resetStats(target)
            schedule()
        }
    }

    /** Ytan är borta: slutar rita i den och släpper den (TextureView väntar inte på det). */
    fun detach(target: Target) {
        handler.post {
            targets.remove(target)
            destroySurface(target)
            runCatching { target.texture.release() }
            (target.content as? GlContent.Picture)?.bitmap?.let { releaseUnused(it) }
        }
    }

    private fun schedule() {
        if (scheduled) return
        if (targets.none { !it.failed && (it.running || it.dirty) }) return
        val c = choreographer ?: Choreographer.getInstance().also { choreographer = it }
        scheduled = true
        c.postFrameCallback(frameCallback)
    }

    private fun onFrame(nanos: Long) {
        scheduled = false
        for (target in targets.toList()) {
            if (target.failed || target.surface == EGL14.EGL_NO_SURFACE) continue
            if (!target.running && !target.dirty) continue
            target.vsyncs++
            val level = levels(target.content)[target.level]
            if (!target.dirty && target.vsyncs % level.interval != 0L) continue
            if (draw(target, nanos)) {
                target.dirty = false
                if (!target.rendered) {
                    target.rendered = true
                    main.post { target.onFirstFrame() }
                }
                if (target.running) judge(target, nanos, level)
            }
        }
        schedule()
    }

    /**
     * Kom bilderna i tid? Var femte del eller mer för sent under ett par sekunder
     * tar vyn ett steg ner (först bildtakten, sedan upplösningen).
     */
    private fun judge(target: Target, nanos: Long, level: Level) {
        val expected = vsyncNanos * level.interval
        if (target.lastDraw != 0L) {
            target.statsFrames++
            if (nanos - target.lastDraw > expected + vsyncNanos / 2) target.statsLate++
        }
        target.lastDraw = nanos
        if (target.statsFrom == 0L) target.statsFrom = nanos
        if (nanos - target.statsFrom < JUDGE_NANOS || target.statsFrames < JUDGE_MIN_FRAMES) return
        val late = target.statsLate.toFloat() / target.statsFrames
        val all = levels(target.content)
        if (late > LATE_SHARE && target.level < all.lastIndex) {
            target.level++
            val kind = kind(target.content)
            knownLevel[kind] = maxOf(knownLevel[kind] ?: 0, target.level)
            val next = all[target.level]
            Log.i(TAG, "$kind: ${(late * 100).toInt()} % sent, nu ${(next.scale * 100).toInt()} % och var ${next.interval}:e bild")
            if (next.scale != level.scale) {
                destroySurface(target)
                if (!makeSurface(target)) target.failed = true
            }
            target.dirty = true
        }
        resetStats(target)
    }

    private fun resetStats(target: Target) {
        target.statsFrom = 0L
        target.statsFrames = 0
        target.statsLate = 0
        target.lastDraw = 0L
    }

    private fun ensureEgl(): Boolean {
        if (context != EGL14.EGL_NO_CONTEXT) return true
        if (eglBroken) return false
        return try {
            val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(dpy != EGL14.EGL_NO_DISPLAY) { "ingen skärm" }
            val version = IntArray(2)
            check(EGL14.eglInitialize(dpy, version, 0, version, 1)) { "eglInitialize" }
            val attribs = intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_NONE,
            )
            val configs = arrayOfNulls<EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(dpy, attribs, 0, configs, 0, 1, count, 0) && count[0] > 0) { "ingen konfiguration" }
            val ctx = EGL14.eglCreateContext(dpy, configs[0], EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
            check(ctx != null && ctx != EGL14.EGL_NO_CONTEXT) { "inget OpenGL ES 3" }
            display = dpy
            config = configs[0]
            context = ctx
            true
        } catch (e: Throwable) {
            Log.w(TAG, "OpenGL ES gick inte att starta: $e")
            eglBroken = true
            false
        }
    }

    private fun makeSurface(target: Target): Boolean {
        if (target.width <= 0 || target.height <= 0) return true
        return try {
            val level = levels(target.content)[target.level]
            target.bufferWidth = (target.width * level.scale).toInt().coerceAtLeast(1)
            target.bufferHeight = (target.height * level.scale).toInt().coerceAtLeast(1)
            target.texture.setDefaultBufferSize(target.bufferWidth, target.bufferHeight)
            val surface = EGL14.eglCreateWindowSurface(display, config, target.texture, intArrayOf(EGL14.EGL_NONE), 0)
            check(surface != null && surface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface ${EGL14.eglGetError()}" }
            target.surface = surface
            target.dirty = true
            true
        } catch (e: Throwable) {
            Log.w(TAG, "ytan gick inte att skapa: $e")
            false
        }
    }

    private fun destroySurface(target: Target) {
        val surface = target.surface
        if (surface == EGL14.EGL_NO_SURFACE) return
        target.surface = EGL14.EGL_NO_SURFACE
        runCatching {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, surface)
        }
    }

    private fun draw(target: Target, nanos: Long): Boolean {
        return try {
            if (!EGL14.eglMakeCurrent(display, target.surface, target.surface, context)) {
                fail(target, "eglMakeCurrent ${EGL14.eglGetError()}")
                return false
            }
            if (!glReady) setUpGl()
            val w = target.bufferWidth.toFloat()
            val h = target.bufferHeight.toFloat()
            when (val content = target.content) {
                is GlContent.Scene -> {
                    val p = program("scen-${content.scene}", content.scene.glsl) ?: return fail(target, "skuggaren för ${content.scene}")
                    GLES30.glUseProgram(p.id)
                    val t = SceneClock.time(content.scene, nanos)
                    sceneView(t, view)
                    val c = content.scene.uniformColors
                    GLES30.glUniform2f(p.loc("uRes"), w, h)
                    GLES30.glUniform1f(p.loc("uTime"), t)
                    GLES30.glUniform3f(p.loc("uBg"), c[0], c[1], c[2])
                    GLES30.glUniform3f(p.loc("uC1"), c[3], c[4], c[5])
                    GLES30.glUniform3f(p.loc("uC2"), c[6], c[7], c[8])
                    GLES30.glUniform3f(p.loc("uC3"), c[9], c[10], c[11])
                    GLES30.glUniform3f(p.loc("uC4"), c[12], c[13], c[14])
                    GLES30.glUniform1f(p.loc("uDim"), content.look.dim)
                    GLES30.glUniform4f(p.loc("uView"), view[0], view[1], view[2], view[3])
                }
                is GlContent.Fx -> {
                    val p = program("gnistor", SceneShaders.GNISTOR_GLSL) ?: return fail(target, "gnistorna")
                    val fx = content.fx
                    GLES30.glUseProgram(p.id)
                    GLES30.glUniform2f(p.loc("uRes"), w, h)
                    GLES30.glUniform1f(p.loc("uTime"), fx.time(nanos))
                    GLES30.glUniform4f(p.loc("uFire"), fx.x0, fx.x1, fx.top, fx.reach)
                    GLES30.glUniform1f(p.loc("uSlow"), fx.slow)
                    GLES30.glUniform1f(p.loc("uAmount"), fx.amount)
                }
                is GlContent.Picture -> {
                    val p = program("levande", SceneShaders.LEVANDE_GLSL) ?: return fail(target, "den levande bilden")
                    val tex = texture(content.bitmap) ?: return fail(target, "bilden")
                    GLES30.glUseProgram(p.id)
                    GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
                    GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, tex.id)
                    GLES30.glUniform1i(p.loc("uImage"), 0)
                    GLES30.glUniform2f(p.loc("uRes"), w, h)
                    GLES30.glUniform1f(p.loc("uTime"), SceneClock.seconds(nanos))
                    GLES30.glUniform2f(p.loc("uImgSize"), tex.width.toFloat(), tex.height.toFloat())
                    GLES30.glUniform3f(p.loc("uSky"), content.sky.r, content.sky.g, content.sky.b)
                    GLES30.glUniform1f(p.loc("uSkyAmount"), content.sky.amount)
                    GLES30.glUniform1f(p.loc("uDim"), content.look.dim)
                }
                is GlContent.Stadium -> {
                    val p = program("stadion", SceneShaders.STADION_GLSL) ?: return fail(target, "strålkastarna")
                    GLES30.glUseProgram(p.id)
                    GLES30.glUniform2f(p.loc("uRes"), w, h)
                    GLES30.glUniform1f(p.loc("uTime"), content.fx.time(nanos))
                    GLES30.glUniform1f(p.loc("uIgnite"), content.fx.ignite(nanos))
                    GLES30.glUniform1f(p.loc("uAmount"), 1f)
                }
                is GlContent.Curtain -> {
                    val p = program("rida", SceneShaders.RIDA_GLSL) ?: return fail(target, "ridån")
                    GLES30.glUseProgram(p.id)
                    val fx = content.fx
                    val page = content.page
                    fx.begin(nanos)
                    fx.advance(nanos)
                    // Sidan i ytans bildpunkter: ytan kan vara ritad i lägre upplösning.
                    val sx = w / target.width
                    val sy = h / target.height
                    GLES30.glUniform2f(p.loc("uRes"), w, h)
                    GLES30.glUniform4f(p.loc("uFrame"), page.x * sx, page.y * sy, page.width * sx, page.height * sy)
                    GLES30.glUniform1f(p.loc("uOpen"), fx.open())
                    GLES30.glUniform1f(p.loc("uLag"), fx.lag())
                    GLES30.glUniform1f(p.loc("uStack"), page.stack * sx)
                }
            }
            GLES30.glViewport(0, 0, target.bufferWidth, target.bufferHeight)
            GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
            if (!EGL14.eglSwapBuffers(display, target.surface)) {
                // Ytan försvann (vyn är på väg bort): ingen fara, den släpps strax.
                val error = EGL14.eglGetError()
                if (error != EGL14.EGL_BAD_SURFACE && error != EGL14.EGL_BAD_NATIVE_WINDOW) return fail(target, "eglSwapBuffers $error")
                return false
            }
            true
        } catch (e: Throwable) {
            fail(target, e.toString())
        }
    }

    /** Ytan kan inte ritas: den lämnas, och det som ligger under syns i stället. Ger alltid falskt. */
    private fun fail(target: Target, why: String): Boolean {
        Log.w(TAG, "${kind(target.content)} kan inte ritas: $why")
        target.failed = true
        return false
    }

    /** Tre hörn som täcker hela ytan: en triangel, större än skärmen. */
    private fun setUpGl() {
        val vertices = floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)
        val buffer = ByteBuffer.allocateDirect(vertices.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        buffer.put(vertices).position(0)
        val ids = IntArray(1)
        GLES30.glGenVertexArrays(1, ids, 0)
        GLES30.glBindVertexArray(ids[0])
        GLES30.glGenBuffers(1, ids, 0)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.size * 4, buffer, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 0, 0)
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glDisable(GLES30.GL_BLEND)
        glReady = true
    }

    private class Program(val id: Int) {
        private val locations = HashMap<String, Int>()

        fun loc(name: String): Int = locations.getOrPut(name) { GLES30.glGetUniformLocation(id, name) }
    }

    /** Skuggaren [key], byggd en gång ur [source]. Null om den inte gick att bygga. */
    private fun program(key: String, source: String): Program? {
        if (programs.containsKey(key)) return programs[key]
        val built = runCatching { build(source) }
            .onFailure { Log.w(TAG, "skuggaren $key: $it") }
            .getOrNull()
        programs[key] = built
        return built
    }

    private fun build(source: String): Program {
        val vertex = compile(GLES30.GL_VERTEX_SHADER, VERTEX)
        val fragment = compile(GLES30.GL_FRAGMENT_SHADER, source)
        val id = GLES30.glCreateProgram()
        GLES30.glAttachShader(id, vertex)
        GLES30.glAttachShader(id, fragment)
        GLES30.glBindAttribLocation(id, 0, "aPos")
        GLES30.glLinkProgram(id)
        val ok = IntArray(1)
        GLES30.glGetProgramiv(id, GLES30.GL_LINK_STATUS, ok, 0)
        GLES30.glDeleteShader(vertex)
        GLES30.glDeleteShader(fragment)
        if (ok[0] == 0) {
            val log = GLES30.glGetProgramInfoLog(id)
            GLES30.glDeleteProgram(id)
            error("länkningen: $log")
        }
        return Program(id)
    }

    private fun compile(kind: Int, source: String): Int {
        val shader = GLES30.glCreateShader(kind)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            error("kompileringen: $log")
        }
        return shader
    }

    /** En bild i grafikkortet, med mipmappar så att den blir jämn också nedskalad. */
    private class Tex(val id: Int, val width: Int, val height: Int)

    private fun texture(bitmap: Bitmap): Tex? {
        textures[bitmap]?.let { return it }
        if (bitmap.isRecycled) return null
        // En bitmapp i grafikminnet (HARDWARE) går inte att ladda upp: kopiera den först.
        val upload = if (bitmap.config == Bitmap.Config.HARDWARE) bitmap.copy(Bitmap.Config.ARGB_8888, false) else bitmap
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, ids[0])
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, upload, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        if (upload !== bitmap) upload.recycle()
        val tex = Tex(ids[0], bitmap.width, bitmap.height)
        textures[bitmap] = tex
        return tex
    }

    /** Bilden används inte av någon yta längre: släpp den ur grafikkortet. */
    private fun releaseUnused(bitmap: Bitmap) {
        if (targets.any { (it.content as? GlContent.Picture)?.bitmap === bitmap }) return
        val tex = textures.remove(bitmap) ?: return
        runCatching { GLES30.glDeleteTextures(1, intArrayOf(tex.id), 0) }
    }

    private const val VERTEX = """#version 300 es
in vec2 aPos;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

    /** Så länge (ns) varje bedömning av bildtakten pågår, och minst så många bilder. */
    private const val JUDGE_NANOS = 2_500_000_000L
    private const val JUDGE_MIN_FRAMES = 40

    /** Så stor del av bilderna får komma för sent innan vyn tar ett steg ner. */
    private const val LATE_SHARE = 0.2f
}

/**
 * Kopplar en TextureView till scenernas tråd: när ytan finns, byter storlek
 * eller försvinner, och när det den ska visa eller rörelsen ändras.
 */
internal class SceneLink : android.view.TextureView.SurfaceTextureListener {
    private var target: SceneRenderer.Target? = null
    private var view: android.view.TextureView? = null
    private var content: GlContent? = null
    private var running = false
    /** Ytan kom innan det den ska visa var känt: den väntar här. */
    private var pending: SurfaceTexture? = null
    private var pendingWidth = 0
    private var pendingHeight = 0

    /** Körs på huvudtråden när första bilden är ritad. */
    var onStarted: () -> Unit = {}

    fun bind(textureView: android.view.TextureView) {
        view = textureView
        textureView.surfaceTextureListener = this
    }

    fun update(content: GlContent, running: Boolean) {
        if (content == this.content && running == this.running) return
        this.content = content
        this.running = running
        val waiting = pending
        if (target == null && waiting != null) {
            pending = null
            attach(waiting, pendingWidth, pendingHeight, content)
        } else {
            target?.let { SceneRenderer.update(it, content, running) }
        }
    }

    override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) {
        val shown = content
        if (shown == null) {
            pending = texture
            pendingWidth = width
            pendingHeight = height
            return
        }
        attach(texture, width, height, shown)
    }

    private fun attach(texture: SurfaceTexture, width: Int, height: Int, shown: GlContent) {
        val rate = view?.display?.refreshRate ?: 60f
        target = SceneRenderer.attach(texture, width, height, shown, running, rate) { onStarted() }
    }

    override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) {
        if (pending === texture) {
            pendingWidth = width
            pendingHeight = height
        }
        target?.let { SceneRenderer.resize(it, width, height) }
    }

    override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
        if (pending === texture) pending = null
        val current = target
        target = null
        // Scenernas tråd släpper ytan när den slutat rita i den.
        if (current != null) SceneRenderer.detach(current) else texture.release()
        return false
    }

    override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
}
