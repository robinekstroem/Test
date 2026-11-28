"""
Brasan: närmare titt på de två bästa filmerna — en bild i minuten ur den
långa (Mount Rainier) och var femte sekund ur den korta, med tidpunkt, och
ett spektrogram av ljudet i båda (sprak syns som lodräta streck, musik som
vågräta). Körs av .github/workflows/brasa-kandidater.yml.
"""
import json
import os
import subprocess
import sys
import urllib.parse
import urllib.request

from PIL import Image, ImageDraw, ImageFont

OUT = sys.argv[1]
UA = "TvAppBrasa/1.0 (https://github.com/robinekstroem/test)"
API = "https://commons.wikimedia.org/w/api.php?"
FILMS = {
    "lang": ("File:Mount Rainier Holiday Hearth.webm", 60),
    "kort": ("File:Fantastic-fireplace-fire-chimney-hearth- background - texture - motion graphics - free video library.webm", 3),
}
try:
    FONT = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 22)
except OSError:
    FONT = ImageFont.load_default()


def url_of(title):
    params = {"action": "query", "format": "json", "titles": title, "prop": "videoinfo", "viprop": "url"}
    req = urllib.request.Request(API + urllib.parse.urlencode(params), headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        page = next(iter(json.loads(r.read())["query"]["pages"].values()))
    return page["videoinfo"][0]["url"]


def run(cmd):
    r = subprocess.run(cmd, capture_output=True, text=True)
    if r.returncode != 0:
        print("fel:", " ".join(cmd[:6]), r.stderr[-400:])
    return r.returncode == 0


for key, (title, step) in FILMS.items():
    src = os.path.join(OUT, f"{key}.webm")
    run(["curl", "-sSL", "--fail", "-A", UA, "-o", src, url_of(title)])
    dur = float(json.loads(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "json", src],
                                          capture_output=True, text=True).stdout)["format"]["duration"])
    # Bilderna: en per steg, med tiden i hörnet.
    tiles = []
    t = 1.0
    while t < dur - 0.5 and len(tiles) < 40:
        name = os.path.join(OUT, f"{key}-t.jpg")
        if run(["ffmpeg", "-v", "error", "-ss", f"{t:.1f}", "-i", src, "-frames:v", "1", "-vf", "scale=480:-2", "-y", name]):
            im = Image.open(name).convert("RGB")
            ImageDraw.Draw(im).text((8, 6), f"{int(t // 60)}:{int(t % 60):02d}", fill=(255, 255, 0), font=FONT)
            tiles.append(im)
        t += step
    cols = 5
    rows = (len(tiles) + cols - 1) // cols
    sheet = Image.new("RGB", (cols * 490 + 10, rows * 280 + 10), (16, 16, 20))
    for i, im in enumerate(tiles):
        sheet.paste(im, (10 + (i % cols) * 490, 10 + (i // cols) * 280))
    sheet.save(os.path.join(OUT, f"{key}-bilder.jpg"), quality=86)
    # Ljudet: spektrogram av en minut (eller hela den korta).
    length = min(60.0, dur)
    start = min(300.0, max(0.0, dur - length))
    run(["ffmpeg", "-v", "error", "-ss", f"{start:.1f}", "-t", f"{length:.1f}", "-i", src, "-lavfi",
         "showspectrumpic=s=1600x500:legend=1:scale=log", "-y", os.path.join(OUT, f"{key}-ljud.png")])
    # Ljudnivån över tid, för att se om det är jämnt sprak eller musik.
    r = subprocess.run(["ffmpeg", "-v", "info", "-ss", f"{start:.1f}", "-t", f"{length:.1f}", "-i", src, "-af",
                        "astats=metadata=1:reset=0,ebur128", "-f", "null", "-"], capture_output=True, text=True)
    open(os.path.join(OUT, f"{key}-ljud.txt"), "w").write(r.stderr[-6000:])
    os.remove(src)
    print(key, dur, len(tiles))
