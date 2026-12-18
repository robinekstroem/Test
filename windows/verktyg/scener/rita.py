"""
Ritar scenerna (GLSL ES 3.00, precis som Shield får dem) utan skärm, med
Mesa (llvmpipe) via EGL och OpenGL ES. Kompilerar skuggarna med samma
stränga regler som en tv-box, och sparar bilder och en kort film att granska.

  python3 rita.py --frag DIR --ut UT                bilder av alla scener
  python3 rita.py --frag DIR --ut UT --film 12      och 12 s film av var och en

DIR: katalogen med <namn>.frag (scener.py --ut DIR). Behöver libEGL och
libGLESv2 (Mesa), Pillow och för filmen ffmpeg.
"""
import argparse
import ctypes
import os
import subprocess
import sys
import time

os.environ.setdefault("EGL_PLATFORM", "surfaceless")

from PIL import Image  # noqa: E402

# Namn, färger (bakgrund, c1, c2, ljusast, djup) och tiden stillbilden visar: som i appen (LiveScenes.kt).
SCENES = {
    "siden": ("Våg", ["#010409", "#4FB8FF", "#7FE7FF", "#F0FBFF", "#0B3A7A"], 34.0),
    "vatten": ("Vatten", ["#01050A", "#1E8CFF", "#3DEBD8", "#F2FBFF", "#06294A"], 6.0),
    "lava": ("Lava", ["#070201", "#FF4A0D", "#FFB02E", "#FFF1C9", "#2A0A04"], 6.0),
    "syra": ("Syra", ["#020300", "#C8FF00", "#F2FF3D", "#FBFFE0", "#1C2600"], 7.5),
}

VERTEX = b"""#version 300 es
in vec2 aPos;
void main() {
    gl_Position = vec4(aPos, 0.0, 1.0);
}
"""

egl = ctypes.CDLL("libEGL.so.1")
gl = ctypes.CDLL("libGLESv2.so.2")

EGL_NONE = 0x3038
EGL_SURFACE_TYPE = 0x3033
EGL_PBUFFER_BIT = 0x0001
EGL_RENDERABLE_TYPE = 0x3040
EGL_OPENGL_ES3_BIT = 0x0040
EGL_RED_SIZE, EGL_GREEN_SIZE, EGL_BLUE_SIZE, EGL_ALPHA_SIZE = 0x3024, 0x3023, 0x3022, 0x3021
EGL_OPENGL_ES_API = 0x30A0
EGL_CONTEXT_CLIENT_VERSION = 0x3098
EGL_WIDTH, EGL_HEIGHT = 0x3057, 0x3056

GL_FRAGMENT_SHADER, GL_VERTEX_SHADER = 0x8B30, 0x8B31
GL_COMPILE_STATUS, GL_LINK_STATUS, GL_INFO_LOG_LENGTH = 0x8B81, 0x8B82, 0x8B84
GL_ARRAY_BUFFER, GL_STATIC_DRAW, GL_FLOAT, GL_TRIANGLES = 0x8892, 0x88E4, 0x1406, 0x0004
GL_FRAMEBUFFER, GL_RENDERBUFFER, GL_RGBA8, GL_COLOR_ATTACHMENT0 = 0x8D40, 0x8D41, 0x8058, 0x8CE0
GL_FRAMEBUFFER_COMPLETE, GL_RGBA, GL_UNSIGNED_BYTE = 0x8CD5, 0x1908, 0x1401
GL_RENDERER, GL_VERSION, GL_SHADING_LANGUAGE_VERSION = 0x1F01, 0x1F02, 0x8B8C

egl.eglGetDisplay.restype = ctypes.c_void_p
egl.eglGetDisplay.argtypes = [ctypes.c_void_p]
egl.eglInitialize.argtypes = [ctypes.c_void_p, ctypes.POINTER(ctypes.c_int), ctypes.POINTER(ctypes.c_int)]
egl.eglChooseConfig.argtypes = [ctypes.c_void_p, ctypes.POINTER(ctypes.c_int), ctypes.POINTER(ctypes.c_void_p), ctypes.c_int, ctypes.POINTER(ctypes.c_int)]
egl.eglCreateContext.restype = ctypes.c_void_p
egl.eglCreateContext.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(ctypes.c_int)]
egl.eglCreatePbufferSurface.restype = ctypes.c_void_p
egl.eglCreatePbufferSurface.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.POINTER(ctypes.c_int)]
egl.eglMakeCurrent.argtypes = [ctypes.c_void_p, ctypes.c_void_p, ctypes.c_void_p, ctypes.c_void_p]
egl.eglGetError.restype = ctypes.c_int

gl.glGetString.restype = ctypes.c_char_p
gl.glCreateShader.restype = ctypes.c_uint
gl.glCreateProgram.restype = ctypes.c_uint
gl.glGetUniformLocation.restype = ctypes.c_int
gl.glGetUniformLocation.argtypes = [ctypes.c_uint, ctypes.c_char_p]
for name in ("glUniform1f", "glUniform2f", "glUniform3f", "glUniform4f"):
    getattr(gl, name).argtypes = [ctypes.c_int] + [ctypes.c_float] * int(name[9])
gl.glCheckFramebufferStatus.restype = ctypes.c_uint


def ints(*values):
    return (ctypes.c_int * len(values))(*values)


def context():
    display = egl.eglGetDisplay(None)
    major, minor = ctypes.c_int(), ctypes.c_int()
    if not egl.eglInitialize(display, ctypes.byref(major), ctypes.byref(minor)):
        raise SystemExit(f"EGL gick inte att starta ({hex(egl.eglGetError())})")
    egl.eglBindAPI(EGL_OPENGL_ES_API)
    config = ctypes.c_void_p()
    count = ctypes.c_int()
    attribs = ints(
        EGL_SURFACE_TYPE, EGL_PBUFFER_BIT, EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT,
        EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 8, EGL_NONE,
    )
    if not egl.eglChooseConfig(display, attribs, ctypes.byref(config), 1, ctypes.byref(count)) or count.value < 1:
        raise SystemExit("Ingen EGL-konfiguration för OpenGL ES 3")
    ctx = egl.eglCreateContext(display, config, None, ints(EGL_CONTEXT_CLIENT_VERSION, 3, EGL_NONE))
    if not ctx:
        raise SystemExit(f"Inget OpenGL ES 3-sammanhang ({hex(egl.eglGetError())})")
    surface = egl.eglCreatePbufferSurface(display, config, ints(EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE))
    if not egl.eglMakeCurrent(display, surface, surface, ctx):
        raise SystemExit(f"eglMakeCurrent ({hex(egl.eglGetError())})")
    print("OpenGL:", gl.glGetString(GL_RENDERER).decode(), "|", gl.glGetString(GL_VERSION).decode(),
          "|", gl.glGetString(GL_SHADING_LANGUAGE_VERSION).decode(), flush=True)


def compile_shader(kind, source, label):
    shader = gl.glCreateShader(kind)
    src = ctypes.c_char_p(source)
    gl.glShaderSource(shader, 1, ctypes.byref(src), None)
    gl.glCompileShader(shader)
    ok = ctypes.c_int()
    gl.glGetShaderiv(shader, GL_COMPILE_STATUS, ctypes.byref(ok))
    length = ctypes.c_int()
    gl.glGetShaderiv(shader, GL_INFO_LOG_LENGTH, ctypes.byref(length))
    log = b""
    if length.value > 1:
        buf = ctypes.create_string_buffer(length.value)
        gl.glGetShaderInfoLog(shader, length.value, None, buf)
        log = buf.value
    if not ok.value:
        raise SystemExit(f"{label} gick inte att kompilera:\n{log.decode(errors='replace')}")
    if log.strip():
        print(f"{label}: {log.decode(errors='replace').strip()}")
    return shader


def program(frag_source, label):
    prog = gl.glCreateProgram()
    gl.glAttachShader(prog, compile_shader(GL_VERTEX_SHADER, VERTEX, "hörnskuggaren"))
    gl.glAttachShader(prog, compile_shader(GL_FRAGMENT_SHADER, frag_source, label))
    gl.glBindAttribLocation(prog, 0, b"aPos")
    gl.glLinkProgram(prog)
    ok = ctypes.c_int()
    gl.glGetProgramiv(prog, GL_LINK_STATUS, ctypes.byref(ok))
    if not ok.value:
        buf = ctypes.create_string_buffer(4096)
        gl.glGetProgramInfoLog(prog, 4096, None, buf)
        raise SystemExit(f"{label} gick inte att länka:\n{buf.value.decode(errors='replace')}")
    return prog


class Target:
    """En bild att rita i (en egen rambuffert)."""

    def __init__(self, w, h):
        self.w, self.h = w, h
        fbo, rbo = ctypes.c_uint(), ctypes.c_uint()
        gl.glGenFramebuffers(1, ctypes.byref(fbo))
        gl.glBindFramebuffer(GL_FRAMEBUFFER, fbo)
        gl.glGenRenderbuffers(1, ctypes.byref(rbo))
        gl.glBindRenderbuffer(GL_RENDERBUFFER, rbo)
        gl.glRenderbufferStorage(GL_RENDERBUFFER, GL_RGBA8, w, h)
        gl.glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_RENDERBUFFER, rbo)
        if gl.glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE:
            raise SystemExit("Rambufferten är inte komplett")
        self.fbo, self.rbo = fbo, rbo
        self.buf = (ctypes.c_ubyte * (w * h * 4))()

    def read(self):
        gl.glReadPixels(0, 0, self.w, self.h, GL_RGBA, GL_UNSIGNED_BYTE, self.buf)
        # OpenGL läser nerifrån och upp: vänd, så att första raden är bildens överkant.
        return Image.frombuffer("RGBA", (self.w, self.h), bytes(self.buf), "raw", "RGBA", 0, -1).convert("RGB")


def quad():
    verts = (ctypes.c_float * 6)(-1.0, -1.0, 3.0, -1.0, -1.0, 3.0)
    vbo = ctypes.c_uint()
    gl.glGenBuffers(1, ctypes.byref(vbo))
    gl.glBindBuffer(GL_ARRAY_BUFFER, vbo)
    gl.glBufferData(GL_ARRAY_BUFFER, ctypes.sizeof(verts), verts, GL_STATIC_DRAW)
    vao = ctypes.c_uint()
    gl.glGenVertexArrays(1, ctypes.byref(vao))
    gl.glBindVertexArray(vao)
    gl.glEnableVertexAttribArray(0)
    gl.glVertexAttribPointer(0, 2, GL_FLOAT, 0, 0, None)


def rgb(hex_color):
    v = int(hex_color.lstrip("#"), 16)
    return ((v >> 16) & 255) / 255.0, ((v >> 8) & 255) / 255.0, (v & 255) / 255.0


def draw(prog, target, colors, t, view, dim=0.0):
    gl.glUseProgram(prog)
    gl.glBindFramebuffer(GL_FRAMEBUFFER, target.fbo)
    gl.glViewport(0, 0, target.w, target.h)

    def loc(name):
        return gl.glGetUniformLocation(prog, name.encode())

    gl.glUniform2f(loc("uRes"), float(target.w), float(target.h))
    gl.glUniform1f(loc("uTime"), float(t))
    for name, color in zip(("uBg", "uC1", "uC2", "uC3", "uC4"), colors):
        gl.glUniform3f(loc(name), *rgb(color))
    gl.glUniform1f(loc("uDim"), float(dim))
    gl.glUniform4f(loc("uView"), *[float(v) for v in view])
    gl.glDrawArrays(GL_TRIANGLES, 0, 3)
    gl.glFinish()
    return target.read()


def parse_size(text):
    w, h = text.lower().split("x")
    return int(w), int(h)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--frag", required=True)
    parser.add_argument("--ut", required=True)
    parser.add_argument("--scen", action="append", help="bara de här (siden, vatten, lava)")
    parser.add_argument("--storlek", default="1920x1080")
    parser.add_argument("--zoom", type=float, action="append", help="uView.x; flera ger flera bilder")
    parser.add_argument("--hojd", type=float, default=-0.06, help="uView.z: scenen flyttad uppåt (minus) eller nedåt")
    parser.add_argument("--tider", default="", help="sekunder efter stillbildens tid, t.ex. 0,20,40")
    parser.add_argument("--telefon", action="store_true", help="också som på telefonen (1080x2400, zoom 1)")
    parser.add_argument("--film", type=float, default=0.0, help="sekunder film per scen (30 bilder/s)")
    parser.add_argument("--filmstorlek", default="1280x720")
    parser.add_argument("--dim", type=float, default=0.0)
    parser.add_argument("--nan", type=int, default=0,
                        help="rita varje skuggare vid så många tider och leta efter NaN och oändligheter")
    args = parser.parse_args()
    os.makedirs(args.ut, exist_ok=True)
    context()
    quad()
    w, h = parse_size(args.storlek)
    zooms = args.zoom or [2.6]
    offsets = [float(x) for x in args.tider.split(",") if x.strip()] or [0.0]
    names = args.scen or list(SCENES)
    for name in names:
        label, colors, pose = SCENES[name]
        with open(os.path.join(args.frag, f"{name}.frag"), "rb") as f:
            prog = program(f.read(), f"{name}.frag")
        print(f"{name}: kompilerad", flush=True)
        target = Target(w, h)
        for zoom in zooms:
            for off in offsets:
                start = time.time()
                image = draw(prog, target, colors, pose + off, (zoom, 0.0, args.hojd, 0.0), args.dim)
                out = os.path.join(args.ut, f"{name}-z{zoom:g}-t{int(pose + off)}.png")
                image.save(out)
                print(f"  {out} ({time.time() - start:.1f} s)", flush=True)
        if args.telefon:
            phone = Target(1080, 2400)
            image = draw(prog, phone, colors, pose, (1.0, 0.0, 0.0, 0.0))
            image.save(os.path.join(args.ut, f"{name}-telefon.png"))
        if args.film > 0:
            fw, fh = parse_size(args.filmstorlek)
            film = Target(fw, fh)
            path = os.path.join(args.ut, f"{name}.mp4")
            enc = subprocess.Popen(
                ["ffmpeg", "-v", "error", "-y", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", f"{fw}x{fh}", "-r", "30",
                 "-i", "-", "-c:v", "libx264", "-crf", "16", "-preset", "medium", "-pix_fmt", "yuv420p",
                 "-movflags", "+faststart", path],
                stdin=subprocess.PIPE,
            )
            frames = int(args.film * 30)
            start = time.time()
            for i in range(frames):
                image = draw(prog, film, colors, pose + i / 30.0, (zooms[0], 0.0, args.hojd, 0.0), args.dim)
                enc.stdin.write(image.tobytes())
            enc.stdin.close()
            enc.wait()
            print(f"  {path}: {frames} bilder på {time.time() - start:.0f} s", flush=True)
    # Tv:ns egna skuggare (gnistorna, den levande bilden): de ska åtminstone gå att kompilera.
    for name in sorted(os.listdir(args.frag)):
        if name.endswith(".frag") and name[:-5] not in SCENES:
            with open(os.path.join(args.frag, name), "rb") as f:
                program(f.read(), name)
            print(f"{name}: kompilerad", flush=True)
    if args.nan > 0:
        bad = [name for name in sorted(os.listdir(args.frag)) if name.endswith(".frag") and nan_check(args.frag, name, args.nan)]
        if bad:
            raise SystemExit(f"NaN eller oändligt i {', '.join(bad)}: något räknar utanför sitt område "
                             "(till exempel pow av ett negativt tal), och pixlarna blir svarta eller fel.")
    print("klart")


# Provet: pow, sqrt och log får omslag som noterar argument utanför sitt område (de
# ger NaN, och en NaN syns sällan själv: max(NaN, 0) blir 0 och pixeln bara svart),
# och main färgar pixeln om något sådant hänt, eller om svaret ändå är NaN eller oändligt.
GUARD = """bool gBad = false;
float pw_(float a, float b) { if (a < 0.0) gBad = true; return pow(a, b); }
vec2 pw_(vec2 a, vec2 b) { if (any(lessThan(a, vec2(0.0)))) gBad = true; return pow(a, b); }
vec3 pw_(vec3 a, vec3 b) { if (any(lessThan(a, vec3(0.0)))) gBad = true; return pow(a, b); }
vec4 pw_(vec4 a, vec4 b) { if (any(lessThan(a, vec4(0.0)))) gBad = true; return pow(a, b); }
float sq_(float a) { if (a < 0.0) gBad = true; return sqrt(a); }
vec2 sq_(vec2 a) { if (any(lessThan(a, vec2(0.0)))) gBad = true; return sqrt(a); }
vec3 sq_(vec3 a) { if (any(lessThan(a, vec3(0.0)))) gBad = true; return sqrt(a); }
float lg_(float a) { if (a <= 0.0) gBad = true; return log(a); }
#define pow pw_
#define sqrt sq_
#define log lg_
"""
# Exponentens bitar, inte isnan(): kompilatorn får anta att NaN inte finns och stryka isnan.
PROBE = """    vec4 c = mainImage(fc);
    uvec4 e = floatBitsToUint(c) & uvec4(0x7f800000u);
    bool bad = gBad || any(equal(e, uvec4(0x7f800000u)));
    fragColor = bad ? vec4(1.0, 0.0, 1.0, 1.0) : vec4(0.0, 0.0, 0.0, 1.0);"""


def nan_check(folder, name, times):
    """
    Ritar skuggaren [name] vid [times] tider i liten storlek, med en main som
    färgar varje pixel där mainImage ger NaN eller oändligt. Sant om någon gör det.
    En enda NaN gör pixeln svart (eller vad drivrutinen nu väljer), och i
    gnistorna blev det rutor av cellerna där en gnista räknade fel.
    """
    with open(os.path.join(folder, name), encoding="utf-8") as f:
        source = f.read()
    line = "    fragColor = clamp(mainImage(fc), 0.0, 1.0);"
    if line not in source:
        raise SystemExit(f"{name}: hittade inte main att byta ut")
    head = "precision highp int;\n"
    if head not in source:
        raise SystemExit(f"{name}: hittade inte början att lägga provet i")
    source = source.replace(head, head + GUARD, 1).replace(line, PROBE)
    prog = program(source.encode(), f"{name} (NaN-prov)")
    target = Target(480, 270)
    stem = name[:-5]
    colors = SCENES[stem][1] if stem in SCENES else ("#0B0E14", "#E8A33D", "#FFD58A", "#7FB3FF", "#C2462E")

    def loc(uniform):
        return gl.glGetUniformLocation(prog, uniform.encode())

    flagged = 0
    for i in range(times):
        t = i * 3.7 + 0.31
        gl.glUseProgram(prog)
        # Det som skuggarna kan ha: värden som i appen (finns de inte gör anropen ingenting).
        gl.glUniform4f(loc("uFire"), 0.38, 0.66, 0.45, 0.45)
        gl.glUniform1f(loc("uSlow"), 0.5)
        gl.glUniform1f(loc("uAmount"), 1.0)
        gl.glUniform2f(loc("uImgSize"), 3840.0, 1267.0)
        gl.glUniform3f(loc("uSky"), 0.1, 0.55, 0.7)
        gl.glUniform1f(loc("uSkyAmount"), 1.0)
        gl.glUniform1f(loc("uIgnite"), 0.2 + i * 0.4)
        image = draw(prog, target, colors, t, (2.6, 0.0, -0.06, 0.0))
        px = image.load()
        count = sum(1 for y in range(0, 270, 2) for x in range(0, 480, 2) if px[x, y] == (255, 0, 255))
        flagged += count
    print(f"{name}: NaN-prov vid {times} tider, {flagged} felaktiga pixlar", flush=True)
    return flagged > 0


if __name__ == "__main__":
    sys.exit(main())
