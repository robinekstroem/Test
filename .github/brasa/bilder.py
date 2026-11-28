"""
Brasan: bilder ur de filmer av brasor som ser lovande ut, med ffprobe-fakta
(bildfrekvens, kodek, ljud), så att den bästa kan väljas. Körs av
.github/workflows/brasa-kandidater.yml efter sok.py.
"""
import json
import os
import subprocess
import sys
import urllib.parse
import urllib.request

OUT = sys.argv[1]
UA = "TvAppBrasa/1.0 (https://github.com/robinekstroem/test)"
API = "https://commons.wikimedia.org/w/api.php?"
TITLES = [
    "File:Mount Rainier Holiday Hearth.webm",
    "File:Fantastic-fireplace-fire-chimney-hearth- background - texture - motion graphics - free video library.webm",
    "File:Fire burning.webm",
    "File:Fireplace 1 2021-02-14.webm",
    "File:Fireplace in Akita City Akarenga-kan Museum 2024 march 28.ogg",
]


def info(title):
    params = {"action": "query", "format": "json", "titles": title, "prop": "videoinfo",
              "viprop": "url|size|mime|extmetadata|derivatives", "viextmetadatafilter": "LicenseShortName|Artist|LicenseUrl|Credit"}
    req = urllib.request.Request(API + urllib.parse.urlencode(params), headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=60) as r:
        data = json.loads(r.read())
    page = next(iter(data["query"]["pages"].values()))
    return (page.get("videoinfo") or [{}])[0]


facts = []
for n, title in enumerate(TITLES):
    try:
        v = info(title)
    except Exception as e:  # noqa: BLE001
        print("info", title, e)
        continue
    url = v.get("url")
    path = os.path.join(OUT, f"k{n}.src")
    # Hela filen hämtas: sökning i en webm över nätet går inte alltid.
    size = v.get("size") or 0
    if size > 2_500_000_000:
        print("för stor", title, size)
        continue
    r = subprocess.run(["curl", "-sSL", "--fail", "-A", UA, "-o", path, url], capture_output=True, text=True)
    if r.returncode != 0:
        print("curl", title, r.stderr[:300])
        continue
    probe = subprocess.run(["ffprobe", "-v", "error", "-show_entries",
                            "format=duration:stream=codec_type,codec_name,width,height,avg_frame_rate,channels,sample_rate",
                            "-of", "json", path], capture_output=True, text=True)
    meta = json.loads(probe.stdout or "{}")
    duration = float((meta.get("format") or {}).get("duration") or 0)
    frames = []
    for share in (0.08, 0.3, 0.55, 0.8):
        name = f"k{n}-{int(share * 100)}.jpg"
        cmd = ["ffmpeg", "-v", "error", "-ss", f"{max(0.5, duration * share):.1f}", "-i", path,
               "-frames:v", "1", "-vf", "scale=1280:-2", "-q:v", "3", "-y", os.path.join(OUT, name)]
        r = subprocess.run(cmd, capture_output=True, text=True)
        if r.returncode == 0:
            frames.append(name)
        else:
            print("ffmpeg", title, r.stderr[:300])
    ext = v.get("extmetadata") or {}
    facts.append({
        "n": n, "title": title, "url": url, "page": v.get("descriptionurl"), "bytes": size,
        "license": (ext.get("LicenseShortName") or {}).get("value"),
        "artist": (ext.get("Artist") or {}).get("value"), "credit": (ext.get("Credit") or {}).get("value"),
        "probe": meta, "frames": frames,
    })
    os.remove(path)
    print(n, title, duration, [s.get("codec_type") + ":" + str(s.get("codec_name")) for s in meta.get("streams", [])], frames)

json.dump(facts, open(os.path.join(OUT, "bilder.json"), "w"), ensure_ascii=False, indent=1)
