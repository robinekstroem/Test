"""
Ridån (rida.agsl) utan skärm, som på Shield: GLSL ES 3.00 i Mesa (llvmpipe).
Ritar ridån ovanpå en bild av sidan bakom, i några lägen eller som film, med
samma rörelse som appen (Curtains.kt): stängd en stund, sedan isär som en motor
som kommer i gång och bromsar, och nederkanten som en fjäder som följer efter.

  python3 ridaprov.py --sida SIDA.png --ut UT                 stillbilder
  python3 ridaprov.py --sida SIDA.png --ut UT --film          och en film (60 bilder/s)

Behöver libEGL och libGLESv2 (Mesa), Pillow och för filmen ffmpeg.
"""
import argparse
import ctypes
import math
import os
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import rita  # noqa: E402
import scener  # noqa: E402
from PIL import Image  # noqa: E402

# Rörelsen, som i Curtains.kt. Framkanten upptill drivs som av en motor: kommer mjukt i gång,
# går jämnt och bromsar mjukt. Nederkanten hänger i den som en pendel: släpar efter när ridån
# kommer i gång, går före när den bromsar och gungar sedan till ro.
HOLD = 0.4
MOVE = 2.6
RAMP_UP = 0.9
RAMP_DOWN = 1.0
SWING_HZ = 0.7
INNER = 0.3
AIR = 0.06


def smoothstep(a, b, x):
    t = min(max((x - a) / (b - a), 0.0), 1.0)
    return t * t * (3 - 2 * t)


def motion_table(rate=960, seconds=8.0):
    """(överkant, eftersläpning) var 1/rate sekund, och när rörelsen är klar."""
    dt = 1.0 / rate
    count = int(seconds * rate)
    speed = [smoothstep(0, RAMP_UP, k * dt) * (1 - smoothstep(MOVE - RAMP_DOWN, MOVE, k * dt)) for k in range(int(MOVE * rate) + 1)]
    total = sum(speed) * dt
    omega = 2 * math.pi * SWING_HZ
    top, bottom, vbottom = 0.0, 0.0, 0.0
    tops, lags = [], []
    for k in range(count):
        t = k * dt
        j = int((t - HOLD) * rate)
        v = speed[j] / total if 0 <= j < len(speed) else 0.0
        a = -omega * omega * (bottom - top) - 2 * INNER * omega * (vbottom - v) - 2 * AIR * omega * vbottom
        vbottom += a * dt
        bottom += vbottom * dt
        top = min(top + v * dt, 1.0) if t >= HOLD else 0.0
        tops.append(top)
        lags.append(top - bottom)
    last = max((k for k in range(count) if abs(lags[k]) > 0.003), default=0)
    return tops, lags, (last + 1) * dt


def motion(fps, seconds, sub=1):
    """(tid, överkant, eftersläpning) för varje delbild: sub delbilder per bild, över en halv bildtid."""
    rate = 960
    tops, lags, done = motion_table(rate, seconds + 1)
    out = []
    for k in range(int(seconds * fps)):
        frame = []
        for i in range(sub):
            t = k / fps + (i / sub) * 0.5 / fps
            j = min(int(t * rate), len(tops) - 1)
            frame.append((t, tops[j], lags[j]))
        out.append(frame)
    return out


def render(prog, target, opening, lag, stack, t):
    gl = rita.gl
    gl.glUseProgram(prog)
    gl.glBindFramebuffer(rita.GL_FRAMEBUFFER, target.fbo)
    gl.glViewport(0, 0, target.w, target.h)
    gl.glClearColor(ctypes.c_float(0), ctypes.c_float(0), ctypes.c_float(0), ctypes.c_float(0))
    gl.glClear(0x4000)

    def loc(name):
        return gl.glGetUniformLocation(prog, name.encode())

    gl.glUniform2f(loc("uRes"), ctypes.c_float(target.w), ctypes.c_float(target.h))
    gl.glUniform4f(loc("uFrame"), ctypes.c_float(0), ctypes.c_float(0), ctypes.c_float(target.w), ctypes.c_float(target.h))
    gl.glUniform1f(loc("uOpen"), ctypes.c_float(opening))
    gl.glUniform1f(loc("uLag"), ctypes.c_float(lag))
    gl.glUniform1f(loc("uStack"), ctypes.c_float(stack))
    gl.glDrawArrays(rita.GL_TRIANGLES, 0, 3)
    gl.glFinish()
    gl.glReadPixels(0, 0, target.w, target.h, rita.GL_RGBA, rita.GL_UNSIGNED_BYTE, target.buf)
    return Image.frombuffer("RGBA", (target.w, target.h), bytes(target.buf), "raw", "RGBA", 0, -1)


def over(page, layer):
    """Förblandad ridå ovanpå sidan."""
    import numpy as np
    a = np.asarray(layer).astype(np.float32) / 255.0
    b = np.asarray(page).astype(np.float32) / 255.0
    out = a[..., :3] + b[..., :3] * (1.0 - a[..., 3:4])
    return Image.fromarray((np.clip(out, 0, 1) * 255 + 0.5).astype("uint8"))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--sida", required=True, help="bilden bakom ridån")
    parser.add_argument("--ut", required=True)
    parser.add_argument("--storlek", default="1280x720")
    parser.add_argument("--stack", type=float, default=76 * 1.2, help="den samlade ridåns bredd vid 1080 bildpunkters höjd")
    parser.add_argument("--film", action="store_true")
    parser.add_argument("--lagen", default="0,0.18,0.42,0.7,1", help="stillbilder: överkant 0–1")
    parser.add_argument("--fps", type=int, default=60)
    parser.add_argument("--oskarpa", type=int, default=2, help="delbilder per bild (rörelseoskärpa)")
    parser.add_argument("--agsl", default=os.path.join(HERE, "rida.agsl"), help="annan ridå att prova")
    args = parser.parse_args()
    w, h = (int(v) for v in args.storlek.lower().split("x"))
    os.makedirs(args.ut, exist_ok=True)
    with open(args.agsl, encoding="utf-8") as f:
        frag = scener.glsl(scener.own(f.read(), "rida"), "rida")
    rita.os.environ.setdefault("EGL_PLATFORM", "surfaceless")
    rita.context()
    prog = rita.program(frag.encode(), "rida")
    rita.quad()
    target = rita.Target(w, h)
    page = Image.open(args.sida).convert("RGB").resize((w, h))
    stack = args.stack * h / 1080.0
    for k, part in enumerate(args.lagen.split(",")):
        opening = float(part)
        img = over(page, render(prog, target, opening, 0.0, stack, 0.0))
        img.save(os.path.join(args.ut, f"rida-{k}.png"))
        print("ritade", opening, flush=True)
    if args.film:
        import numpy as np
        frames = os.path.join(args.ut, "bilder")
        os.makedirs(frames, exist_ok=True)
        tops, lags, done = motion_table()
        print(f"klar efter {done:.2f} s", flush=True)
        for k, frame in enumerate(motion(args.fps, done + 0.6, args.oskarpa)):
            acc = None
            for t, top, lag in frame:
                img = np.asarray(over(page, render(prog, target, top, lag, stack, t))).astype(np.float32)
                acc = img if acc is None else acc + img
            Image.fromarray((acc / len(frame) + 0.5).astype("uint8")).save(os.path.join(frames, f"f{k:03d}.png"))
        subprocess.run(
            ["ffmpeg", "-y", "-loglevel", "error", "-framerate", str(args.fps), "-i", os.path.join(frames, "f%03d.png"),
             "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "17", os.path.join(args.ut, "rida.mp4")],
            check=True,
        )
        print("film klar", flush=True)


if __name__ == "__main__":
    main()
