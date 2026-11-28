"""
Brasan, andra omgången: äktare brasor från Pexels (fri licens, får ändras
och användas i en app). Hämtar varje film i 1080p, mäter längd, bildtakt
och ljud, och gör en kontaktkarta med tre bilder ur varje (början, mitten,
slutet) och en lista. Skriver till katalogen i argv[1].
Körs av .github/workflows/brasa-pexels.yml.
"""
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request

from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)
UA = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
)

# id, sidans namn
CANDIDATES = [
    (7330824, "fire-burning-in-a-fireplace"),
    (13270910, "burning-logs-in-a-fireplace"),
    (855381, "fireplace"),
    (6611724, "wood-burning-in-the-fireplace"),
    (35064517, "cozy-fire-burning-on-wooden-logs"),
    (35042279, "warm-and-cozy-fireplace-with-dancing-flames"),
    (6507518, "a-fire-is-burning-in-a-fireplace-with-logs"),
    (6073492, "a-footage-of-a-fireplace"),
    (35187936, "close-up-of-burning-firewood-with-flames"),
    (2699388, "a-pile-of-burning-firewood-inside-the-fireplace"),
    (35239445, "close-up-flames-and-wood-burning-in-fire-pit"),
    (11543712, "close-up-on-fire-in-fireplace"),
    (1856918, "burning-firewood"),
    (33763294, "mesmerizing-flames-of-a-burning-firewood"),
    (1717998, "burning-firewood"),
    (11025448, "close-up-of-burning-firewood"),
    (7592933, "close-up-video-of-a-fire"),
    (7091442, "burning-logs-in-a-fireplace"),
    (11353677, "wood-burning-in-fireplace"),
    (855624, "burning-firewood"),
    (35449855, "cozy-fireplace-with-flickering-flames"),
    (1535674, "burning-firewood"),
    (5592471, "close-up-view-of-burning-wood"),
    (5659688, "a-burning-fire-on-black-background"),
    (9667220, "burning-fire-on-black-background"),
    (6024944, "fireplace-in-a-christmas-decorated-room"),
    (29185899, "glowing-embers-and-charred-logs-in-fire-pit"),
    (32271706, "warm-campfire-flames-at-night"),
]

SIZES = [("hd", 1920, 1080), ("uhd", 2560, 1440), ("uhd", 3840, 2160), ("uhd", 4096, 2160), ("hd", 2048, 1080)]
RATES = [25, 30, 24, 50, 60]


class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):  # noqa: D401
        return None


def request(url, method="GET", follow=True, timeout=30):
    req = urllib.request.Request(url, method=method, headers={"User-Agent": UA, "Accept": "*/*"})
    opener = urllib.request.build_opener() if follow else urllib.request.build_opener(NoRedirect)
    return opener.open(req, timeout=timeout)


def status_of(url):
    try:
        with request(url, method="HEAD") as r:
            return r.status, r.headers.get("Content-Length")
    except urllib.error.HTTPError as e:
        return e.code, None
    except Exception as e:  # noqa: BLE001
        return str(e)[:60], None


def find_files(vid, slug, log):
    """Alla filer som finns för filmen: från sidan, från hämtlänken, annars gissade namn."""
    found = {}
    # 1. Sidan.
    try:
        with request(f"https://www.pexels.com/video/{slug}-{vid}/") as r:
            html = r.read().decode("utf-8", "replace")
        for m in re.finditer(r"https://videos\.pexels\.com/video-files/%d/[^\"'\s\\]+?\.mp4" % vid, html):
            found[m.group(0)] = None
        log.append(f"sida: {len(found)} filer")
    except urllib.error.HTTPError as e:
        log.append(f"sida: {e.code}")
    except Exception as e:  # noqa: BLE001
        log.append(f"sida: {str(e)[:60]}")
    # 2. Hämtlänken pekar vidare till den största filen.
    try:
        with request(f"https://www.pexels.com/download/video/{vid}/", follow=False) as r:
            log.append(f"hämta: {r.status}")
    except urllib.error.HTTPError as e:
        loc = e.headers.get("Location") if e.headers else None
        log.append(f"hämta: {e.code} {loc or ''}"[:120])
        if loc and loc.endswith(".mp4"):
            found[loc] = None
    except Exception as e:  # noqa: BLE001
        log.append(f"hämta: {str(e)[:60]}")
    # 3. Gissade namn, om inget annat gick.
    if not found:
        for kind, w, h in SIZES:
            for fps in RATES:
                url = f"https://videos.pexels.com/video-files/{vid}/{vid}-{kind}_{w}_{h}_{fps}fps.mp4"
                code, length = status_of(url)
                if code == 200:
                    found[url] = length
                    break
        log.append(f"gissat: {len(found)}")
    return list(found)


def size_of(url):
    m = re.search(r"_(\d{3,4})_(\d{3,4})_(\d+)fps", url)
    return (int(m.group(1)), int(m.group(2)), int(m.group(3))) if m else (0, 0, 0)


def probe(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration:stream=codec_type,width,height,r_frame_rate",
         "-of", "json", path], capture_output=True, text=True, check=False,
    ).stdout
    data = json.loads(out or "{}")
    streams = data.get("streams", [])
    video = next((s for s in streams if s.get("codec_type") == "video"), {})
    audio = any(s.get("codec_type") == "audio" for s in streams)
    return {
        "seconds": float((data.get("format") or {}).get("duration") or 0),
        "width": video.get("width"),
        "height": video.get("height"),
        "fps": video.get("r_frame_rate"),
        "audio": audio,
    }


def frame(path, at, dest):
    subprocess.run(
        ["ffmpeg", "-v", "error", "-y", "-ss", f"{at:.2f}", "-i", path, "-frames:v", "1", "-vf", "scale=640:-2", "-q:v", "3", dest],
        check=False,
    )


def font(size):
    for name in ("DejaVuSans-Bold.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"):
        try:
            return ImageFont.truetype(name, size)
        except OSError:
            continue
    return ImageFont.load_default()


results = []
for n, (vid, slug) in enumerate(CANDIDATES, start=1):
    log = []
    files = find_files(vid, slug, log)
    entry = {"n": n, "id": vid, "page": f"https://www.pexels.com/video/{slug}-{vid}/", "files": files, "log": log}
    results.append(entry)
    print(n, vid, log, len(files), flush=True)
    if not files:
        continue
    # Analysen: 1080p räcker (eller det närmaste som finns).
    landscape = [f for f in files if size_of(f)[0] >= size_of(f)[1]] or files
    pick = min(landscape, key=lambda f: abs(size_of(f)[1] - 1080) + (0 if size_of(f)[1] >= 1080 else 5000))
    entry["best"] = max(landscape, key=lambda f: size_of(f)[0] * size_of(f)[1])
    local = os.path.join(OUT, f"p{n}.mp4")
    try:
        with request(pick, timeout=120) as r, open(local, "wb") as f:
            while True:
                chunk = r.read(1 << 20)
                if not chunk:
                    break
                f.write(chunk)
    except Exception as e:  # noqa: BLE001
        log.append(f"film: {str(e)[:60]}")
        continue
    info = probe(local)
    entry.update(info)
    entry["analysed"] = pick
    for i, share in enumerate((0.15, 0.5, 0.85)):
        frame(local, max(0.0, info["seconds"] * share), os.path.join(OUT, f"p{n}-{i}.jpg"))
    os.remove(local)

# Kontaktkartan: en rad per film, tre bilder i rad, med nummer och fakta.
rows = [r for r in results if os.path.exists(os.path.join(OUT, f"p{r['n']}-1.jpg"))]
TILE_W, TILE_H, LABEL = 400, 225, 26
sheet = Image.new("RGB", (TILE_W * 3, max(1, len(rows)) * (TILE_H + LABEL)), (14, 14, 16))
draw = ImageDraw.Draw(sheet)
big = font(18)
for row, r in enumerate(rows):
    y = row * (TILE_H + LABEL)
    for i in range(3):
        p = os.path.join(OUT, f"p{r['n']}-{i}.jpg")
        if not os.path.exists(p):
            continue
        im = Image.open(p).convert("RGB")
        im = im.resize((TILE_W, int(im.height * TILE_W / im.width)))
        sheet.paste(im.crop((0, 0, TILE_W, min(TILE_H, im.height))), (i * TILE_W, y + LABEL))
    w, h, fps = size_of(r.get("best") or "")
    text = f"{r['n']}.  pexels {r['id']}   bäst {w}x{h} {fps}fps   {r.get('seconds', 0):.0f} s   ljud: {'ja' if r.get('audio') else 'nej'}"
    draw.text((8, y + 4), text, fill=(255, 255, 255), font=big)
sheet.save(os.path.join(OUT, "pexels-karta.jpg"), quality=82)
with open(os.path.join(OUT, "pexels.json"), "w", encoding="utf-8") as f:
    json.dump(results, f, indent=1, ensure_ascii=False)
print("klart", len(rows), "av", len(results))
