"""
Brasan, tredje omgången: fler och bättre brasor — Pixabay i 4K, Pexels (också
riktig slow motion) och Mixkit, alla med fri licens som får användas i en app.

Hämtar varje film och mäter upplösning, bildtakt och längd, hur ljus den är,
hur mycket lågorna rör sig per sekund (lugnet: lägre är lugnare) och om kameran
står still (en brasa i slinga kräver det). Gör kontaktkartor, fyra bilder ur
varje film med siffrorna, och en lista (urval.json). Skriver till argv[1].
Körs av .github/workflows/brasa-urval.yml.
"""
import json
import os
import subprocess
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)
PX = "https://cdn.pixabay.com/video"

# (källa, id, adress eller None)
CANDIDATES = [
    ("pixabay", 234515, f"{PX}/2024/10/03/234515_large.mp4"),
    ("pixabay", 234516, f"{PX}/2024/10/03/234516_large.mp4"),
    ("pixabay", 262033, f"{PX}/2025/03/02/262033_large.mp4"),
    ("pixabay", 262032, f"{PX}/2025/03/02/262032_large.mp4"),
    ("pixabay", 262228, f"{PX}/2025/03/03/262228_large.mp4"),
    ("pixabay", 239511, f"{PX}/2024/11/02/239511_large.mp4"),
    ("pixabay", 239514, f"{PX}/2024/11/02/239514_large.mp4"),
    ("pixabay", 239515, f"{PX}/2024/11/02/239515_large.mp4"),
    ("pixabay", 261768, f"{PX}/2025/03/01/261768_large.mp4"),
    ("pixabay", 236567, f"{PX}/2024/10/16/236567_large.mp4"),
    ("pixabay", 306771, f"{PX}/2025/09/27/306771_large.mp4"),
    ("pixabay", 202222, f"{PX}/2024/02/27/202222-917699797_large.mp4"),
    ("pixabay", 245674, f"{PX}/2024/12/09/245674_large.mp4"),
    ("pixabay", 211761, f"{PX}/2024/05/13/211761_large.mp4"),
    ("pixabay", 123069, f"{PX}/2022/07/04/123069-726838210_large.mp4"),
    ("pixabay", 44699, f"{PX}/2020/07/14/44699-439982630_large.mp4"),
    ("pixabay", 29316, f"{PX}/2019/11/21/29316-374747498_large.mp4"),
    ("pixabay", 15178, f"{PX}/2018/03/24/15178-262146047_large.mp4"),
    ("pixabay", 7070, f"{PX}/2017/01/06/7070-198606760_large.mp4"),
    ("pixabay", 7069, f"{PX}/2017/01/06/7069-198606753_large.mp4"),
    ("pixabay", 373083, f"{PX}/2026/08/29/373083_large.mp4"),
    ("pixabay", 240502, f"{PX}/2024/11/09/240502_large.mp4"),
    ("pixabay", 4834, f"{PX}/2016/08/29/4834-180629472_large.mp4"),
    ("pixabay", 13305, f"{PX}/2017/12/10/13305-246909936_large.mp4"),
    ("pixabay", 24529, f"{PX}/2019/06/18/24529-344268505_large.mp4"),
    ("pixabay", 19166, f"{PX}/2018/11/06/19166-299997226_large.mp4"),
    ("pixabay", 200021, f"{PX}/2024/02/10/200021-911902137_large.mp4"),
    ("pixabay", 107431, f"{PX}/2022/02/11/107431-678258669_large.mp4"),
    ("pixabay", 73432, f"{PX}/2021/05/07/73432-548173451_large.mp4"),
    ("pixabay", 386247, f"{PX}/2026/10/31/386247_large.mp4"),
    ("pixabay", 140380, f"{PX}/2022/11/24/140380-774881534_large.mp4"),
    ("pexels", 4310185, None),
    ("pexels", 4076130, None),
    ("pexels", 4076102, None),
    ("pexels", 4059362, None),
    ("pexels", 6023132, None),
    ("pexels", 6023133, None),
    ("pexels", 6755351, None),
    ("pexels", 6755352, None),
    ("pexels", 5968832, None),
    ("pexels", 35042279, None),
    ("pexels", 6507518, None),
    ("pexels", 6507534, None),
    ("pexels", 11353677, None),
    ("pexels", 13270910, None),
    ("mixkit", 25027, None),
    ("mixkit", 30252, None),
    ("mixkit", 1242, None),
    ("mixkit", 2709, None),
    ("mixkit", 17158, None),
]


def urls(source, vid, url):
    if url:
        return [url]
    if source == "pexels":
        return [f"https://www.pexels.com/download/video/{vid}/"]
    return [f"https://assets.mixkit.co/videos/{vid}/{vid}-{size}.mp4" for size in (2160, 1080, 720)]


def download(source, vid, url, dest):
    for u in urls(source, vid, url):
        r = subprocess.run(
            ["curl", "-sSL", "--fail", "--retry", "3", "--max-time", "300", "-A", UA, "-o", dest, "-w", "%{url_effective}", u],
            capture_output=True, text=True, stdin=subprocess.DEVNULL, check=False,
        )
        if r.returncode == 0 and os.path.getsize(dest) > 100_000:
            return r.stdout.strip()
    return None


def probe(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries",
         "stream=width,height,r_frame_rate:format=duration,bit_rate", "-of", "json", path],
        capture_output=True, text=True, check=False,
    ).stdout
    data = json.loads(out or "{}")
    s = (data.get("streams") or [{}])[0]
    num, _, den = (s.get("r_frame_rate") or "0/1").partition("/")
    fps = float(num) / float(den or 1) if float(den or 1) else 0.0
    fmt = data.get("format") or {}
    return {
        "width": s.get("width"), "height": s.get("height"), "fps": round(fps, 2),
        "seconds": round(float(fmt.get("duration") or 0), 1),
        "mbps": round(float(fmt.get("bit_rate") or 0) / 1e6, 1),
    }


def frames(path, rate=10, w=160, h=90):
    """Filmen som gråskala, [rate] bilder i sekunden, w × h."""
    raw = subprocess.run(
        ["ffmpeg", "-v", "error", "-nostdin", "-i", path, "-vf",
         f"fps={rate},scale={w}:{h}:flags=area,format=gray", "-f", "rawvideo", "-"],
        capture_output=True, check=False,
    ).stdout
    n = len(raw) // (w * h)
    return np.frombuffer(raw[: n * w * h], dtype=np.uint8).reshape(n, h, w).astype(np.float32) / 255.0


def shift(a, b):
    """Hur mycket hela bilden flyttat sig mellan a och b (bildpunkter), med faskorrelation."""
    fa = np.fft.fft2(a - a.mean())
    fb = np.fft.fft2(b - b.mean())
    r = fa * np.conj(fb)
    r /= np.abs(r) + 1e-9
    c = np.abs(np.fft.ifft2(r))
    y, x = np.unravel_index(np.argmax(c), c.shape)
    if y > c.shape[0] // 2:
        y -= c.shape[0]
    if x > c.shape[1] // 2:
        x -= c.shape[1]
    return float(np.hypot(x, y))


def measure(path):
    f = frames(path)
    if len(f) < 4:
        return {}
    d = np.abs(np.diff(f, axis=0))
    # Lågornas rörelse: skillnaden mellan bilder en tiondels sekund isär, viktad mot det ljusa.
    weight = np.maximum(f[1:], f[:-1])
    motion = float((d * weight).sum() / max(weight.sum(), 1e-6))
    # Kameran: flyttar sig hela bilden mellan bilder två sekunder isär?
    steps = [shift(f[i], f[i + 20]) for i in range(0, len(f) - 20, 20)]
    return {
        "motion": round(motion * 100, 2),
        "light": round(float(f.mean()) * 100, 1),
        "shake": round(max(steps) if steps else 0.0, 1),
    }


def stills(path, seconds, n):
    out = []
    for i, share in enumerate((0.1, 0.37, 0.63, 0.9)):
        dest = os.path.join(OUT, f"u{n}-{i}.jpg")
        subprocess.run(
            ["ffmpeg", "-v", "error", "-nostdin", "-y", "-ss", f"{seconds * share:.2f}", "-i", path,
             "-frames:v", "1", "-vf", "scale=320:180:force_original_aspect_ratio=increase,crop=320:180", "-q:v", "3", dest],
            check=False,
        )
        out.append(dest)
    return out


def font(size):
    for name in ("DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default()


results = []
for n, (source, vid, url) in enumerate(CANDIDATES, start=1):
    entry = {"n": n, "source": source, "id": vid}
    results.append(entry)
    local = os.path.join(OUT, f"u{n}.mp4")
    got = download(source, vid, url, local)
    if not got:
        entry["error"] = "gick inte att hämta"
        print(n, source, vid, "gick inte att hämta", flush=True)
        continue
    entry["url"] = got
    entry.update(probe(local))
    entry.update(measure(local))
    stills(local, entry.get("seconds") or 10, n)
    os.remove(local)
    print(n, source, vid, entry, flush=True)

# Kontaktkartor: tio filmer per karta, fyra bilder i rad, med siffrorna ovanför.
TILE_W, TILE_H, LABEL = 320, 180, 24
ok = [r for r in results if os.path.exists(os.path.join(OUT, f"u{r['n']}-0.jpg"))]
big = font(15)
for sheet_no in range((len(ok) + 9) // 10):
    rows = ok[sheet_no * 10:(sheet_no + 1) * 10]
    sheet = Image.new("RGB", (TILE_W * 4, len(rows) * (TILE_H + LABEL)), (14, 14, 16))
    draw = ImageDraw.Draw(sheet)
    for row, r in enumerate(rows):
        y = row * (TILE_H + LABEL)
        for i in range(4):
            p = os.path.join(OUT, f"u{r['n']}-{i}.jpg")
            if os.path.exists(p):
                sheet.paste(Image.open(p).convert("RGB"), (i * TILE_W, y + LABEL))
        text = (f"{r['n']}. {r['source']} {r['id']}  {r.get('width')}x{r.get('height')} {r.get('fps')}fps "
                f"{r.get('seconds')}s  rörelse {r.get('motion')}  ljus {r.get('light')}  skak {r.get('shake')}")
        draw.text((6, y + 4), text, fill=(255, 255, 255), font=big)
    sheet.save(os.path.join(OUT, f"urval-{sheet_no + 1}.jpg"), quality=84)
with open(os.path.join(OUT, "urval.json"), "w", encoding="utf-8") as f:
    json.dump(results, f, indent=1, ensure_ascii=False)
for p in os.listdir(OUT):
    if p.startswith("u") and p.endswith(".jpg") and "-" in p and not p.startswith("urval"):
        os.remove(os.path.join(OUT, p))
print("klart", len(ok), "av", len(results))
