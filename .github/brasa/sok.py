"""
Brasan: letar efter filmer av brasor med fri licens — Wikimedia Commons
(CC0, CC BY, CC BY-SA, fri från upphovsrätt) och Mixkit — och gör en
kontaktkarta med en bild ur varje, numrerad, och en lista med licens,
upplösning och längd. Körs av .github/workflows/brasa-kandidater.yml.
"""
import io
import json
import re
import sys
import urllib.parse
import urllib.request

from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
UA = {"User-Agent": "TvAppBrasa/1.0 (https://github.com/robinekstroem/test)"}


def get(url, timeout=60):
    req = urllib.request.Request(url, headers=UA)
    with urllib.request.urlopen(req, timeout=timeout) as r:
        return r.read()


candidates = []

# --- Wikimedia Commons ---------------------------------------------------------------
API = "https://commons.wikimedia.org/w/api.php"
QUERIES = [
    "fireplace", "fireplace fire", "burning fireplace", "fire in fireplace", "open fire logs", "log fire",
    "wood fire", "hearth", "kaminfeuer", "kamin", "brasa", "takka", "cheminée feu", "chimenea fuego",
    "wood burning stove", "campfire", "bonfire night",
]
seen = set()
for q in QUERIES:
    params = {
        "action": "query", "format": "json", "generator": "search",
        "gsrsearch": f"{q} filetype:video", "gsrnamespace": 6, "gsrlimit": 50,
        "prop": "imageinfo", "iiprop": "url|size|mime|extmetadata|metadata", "iiurlwidth": 480,
    }
    try:
        data = json.loads(get(API + "?" + urllib.parse.urlencode(params)))
    except Exception as e:  # noqa: BLE001
        print("commons", q, e)
        continue
    for page in (data.get("query") or {}).get("pages", {}).values():
        title = page.get("title", "")
        if title in seen:
            continue
        seen.add(title)
        info = (page.get("imageinfo") or [{}])[0]
        meta = {m.get("name"): m.get("value") for m in (info.get("metadata") or []) if isinstance(m, dict)}
        ext = info.get("extmetadata") or {}
        length = meta.get("length") or meta.get("playtime_seconds")
        candidates.append({
            "source": "commons",
            "title": title,
            "page": info.get("descriptionurl"),
            "url": info.get("url"),
            "thumb": info.get("thumburl"),
            "width": info.get("width"),
            "height": info.get("height"),
            "bytes": info.get("size"),
            "seconds": float(length) if length else None,
            "license": (ext.get("LicenseShortName") or {}).get("value"),
            "artist": re.sub("<[^>]+>", "", (ext.get("Artist") or {}).get("value") or "")[:120],
        })

# --- Mixkit ---------------------------------------------------------------------------
for listing in ("https://mixkit.co/free-stock-video/fireplace/", "https://mixkit.co/free-stock-video/fire/"):
    try:
        html = get(listing).decode("utf-8", "replace")
    except Exception as e:  # noqa: BLE001
        print("mixkit", listing, e)
        continue
    for m in re.finditer(r'https://assets\.mixkit\.co/videos/(\d+)/\1-thumb-[^"\s]*?\.jpg', html):
        vid = m.group(1)
        key = "mixkit-" + vid
        if key in seen:
            continue
        seen.add(key)
        title = ""
        t = re.search(r'/free-stock-video/([a-z0-9-]+)-' + vid + r'/', html)
        if t:
            title = t.group(1).replace("-", " ")
        candidates.append({
            "source": "mixkit",
            "title": title or key,
            "page": f"https://mixkit.co/free-stock-video/{t.group(1)}-{vid}/" if t else None,
            "url": f"https://assets.mixkit.co/videos/{vid}/{vid}-1080.mp4",
            "thumb": m.group(0),
            "width": 1920, "height": 1080, "bytes": None, "seconds": None,
            "license": "Mixkit Free License", "artist": "Mixkit",
        })

FREE = ("cc0", "cc by", "cc-by", "public domain", "pd", "mixkit")


def keep(c):
    lic = (c.get("license") or "").lower()
    if not any(f in lic for f in FREE):
        return False
    if (c.get("width") or 0) < 1000:
        return False
    words = (c.get("title") or "").lower()
    return any(w in words for w in ("fire", "kamin", "brasa", "takka", "hearth", "chemin", "chimen", "log", "wood", "feu", "fuego", "ild", "eld"))


chosen = [c for c in candidates if keep(c)]
chosen.sort(key=lambda c: (-(c.get("width") or 0), c.get("title") or ""))
chosen = chosen[:40]
json.dump({"all": candidates, "chosen": chosen}, open(f"{OUT}/kandidater.json", "w"), indent=1, ensure_ascii=False)

# Kontaktkartan: numrerade bilder, fyra i rad.
W, H = 480, 270
cols = 4
rows = max(1, (len(chosen) + cols - 1) // cols)
sheet = Image.new("RGB", (cols * (W + 10) + 10, rows * (H + 46) + 10), (20, 20, 24))
draw = ImageDraw.Draw(sheet)
try:
    font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 16)
    small = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
except OSError:
    font = small = ImageFont.load_default()
for i, c in enumerate(chosen):
    x = 10 + (i % cols) * (W + 10)
    y = 10 + (i // cols) * (H + 46)
    try:
        im = Image.open(io.BytesIO(get(c["thumb"], timeout=30))).convert("RGB")
        im.thumbnail((W, H))
        sheet.paste(im, (x + (W - im.width) // 2, y + (H - im.height) // 2))
    except Exception as e:  # noqa: BLE001
        draw.text((x + 10, y + 10), f"ingen bild: {e}"[:60], fill=(200, 80, 80), font=small)
    secs = f"{c['seconds']:.0f}s" if c.get("seconds") else "?s"
    draw.text((x, y + H + 4), f"{i + 1}. {c['source']} {c.get('width')}x{c.get('height')} {secs} {c.get('license') or ''}"[:70], fill=(240, 240, 240), font=font)
    draw.text((x, y + H + 24), (c.get("title") or "")[:78], fill=(170, 170, 180), font=small)
sheet.save(f"{OUT}/kandidater.jpg", quality=88)
print(len(candidates), "hittade,", len(chosen), "valda")
