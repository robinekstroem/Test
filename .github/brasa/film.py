"""
Brasan: gör filmerna till appen ur riktiga brasor från Pexels.

Varje film blir en minut lång utan synlig skarv: korta stycken ur källan
läggs efter varandra i blandad ordning, med mjuka övergångar emellan, och
det sista glider över i det första. Kameran står still, så vedträna står
kvar medan bara lågorna växlar. Sprakat är riktigt (Mount Rainier, CC BY
3.0) och går runt på samma sätt. 1080p, HEVC. Skriver till katalogen i
argv[1]: <namn>.mp4, <namn>.jpg, granska-*.jpg och README.md.
Körs av .github/workflows/brasa-film.yml.
"""
import json
import os
import shutil
import subprocess
import sys
import urllib.parse
import urllib.request

OUT = os.path.abspath(sys.argv[1]) if len(sys.argv) > 1 else os.path.abspath("brasa-ut")
WORK = os.path.join(OUT, "_arbete")
os.makedirs(WORK, exist_ok=True)
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
PEXELS = "https://videos.pexels.com/video-files"

# Stycken: längd S, övergång F (sekunder), och var i källan varje stycke börjar
# (multiplar av 0,2 s, så att det går jämnt upp i bildrutor vid 25, 30 och 60 bilder/s).
S = 9.6
F = 2.0
# "bygg": görs nu. De andra finns redan i grenen (som hämtas först) och får vara.
FILMS = [
    {
        "name": "lagor-1", "src": f"{PEXELS}/11543712/11543712-hd_1920_1080_30fps.mp4", "fps": 30, "bygg": True,
        "look": "eq=contrast=1.03:saturation=1.04",
        "offsets": [0.0, 10.0, 3.6, 15.2, 6.8, 12.4, 1.8, 8.4],
        "page": "https://www.pexels.com/video/11543712/",
    },
    {
        "name": "stenspis-2", "src": f"{PEXELS}/11353677/11353677-uhd_3840_2160_30fps.mp4", "fps": 30, "bygg": False,
        "look": "eq=contrast=1.04:saturation=1.04",
        "offsets": [0.0, 12.0, 4.4, 19.2, 8.0, 15.4, 2.0, 10.4],
        "page": "https://www.pexels.com/video/11353677/",
    },
    {
        "name": "tegel-1", "src": f"{PEXELS}/13270910/13270910-uhd_3840_2160_60fps.mp4", "fps": 60, "bygg": False,
        "look": "eq=saturation=0.96:contrast=1.02",
        "offsets": [0.0, 4.0, 1.6, 5.4, 3.0, 0.6, 4.8, 2.2],
        "page": "https://www.pexels.com/video/13270910/",
    },
]
# Filer som appens tidigare versioner hämtar: får ligga kvar.
KEEP_OLD = ["stenspis-1", "oppen-brasa-1"]


def run(*args):
    print("+", " ".join(str(a) for a in args)[:300], flush=True)
    subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-v", "error", "-y", *map(str, args)], check=True)


def probe_duration(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
        capture_output=True, text=True, check=True,
    ).stdout.strip()
    return float(out)


def download(url, dest):
    req = urllib.request.Request(url, headers={"User-Agent": UA})
    with urllib.request.urlopen(req, timeout=300) as r, open(dest, "wb") as f:
        shutil.copyfileobj(r, f, 1 << 20)


def commons_url(title):
    q = urllib.parse.urlencode({"action": "query", "format": "json", "titles": title, "prop": "videoinfo", "viprop": "url"})
    req = urllib.request.Request("https://commons.wikimedia.org/w/api.php?" + q, headers={"User-Agent": "TvAppBrasa/1.0"})
    page = next(iter(json.loads(urllib.request.urlopen(req, timeout=60).read())["query"]["pages"].values()))
    return page["videoinfo"][0]["url"]


def make_crackle(dest):
    """
    Sprakat: ett långt stycke ur Mount Rainier. Helst ur stenspis-1.mp4 i
    grenen (samma inspelning, redan utdragen), annars ur hela filen från
    Commons (att hoppa in i den över nätet gav tyst ljud). Längden kollas.
    """
    old = os.path.join(OUT, "stenspis-1.mp4")
    if os.path.exists(old):
        run("-i", old, "-vn", "-ac", 2, "-ar", 48000,
            "-af", "highpass=f=50,loudnorm=I=-26:LRA=11:TP=-2,aresample=48000", "-c:a", "pcm_s16le", dest)
    else:
        webm = os.path.join(WORK, "rainier.webm")
        download(commons_url("File:Mount Rainier Holiday Hearth.webm"), webm)
        run("-ss", 600, "-t", 150, "-i", webm, "-vn", "-ac", 2, "-ar", 48000,
            "-af", "highpass=f=50,loudnorm=I=-26:LRA=11:TP=-2,aresample=48000", "-c:a", "pcm_s16le", dest)
        os.remove(webm)
    if probe_duration(dest) < 110:
        raise SystemExit("Sprakat blev för kort")


def make(film, crackle, encoder_preset="medium"):
    name, fps, offsets = film["name"], film["fps"], film["offsets"]
    k = len(offsets)
    total = round(k * (S - F), 3)
    src = os.path.join(WORK, f"{name}-kalla.mp4")
    pre = os.path.join(WORK, f"{name}-pre.mkv")
    if os.path.exists(film["src"]):
        shutil.copy(film["src"], src)
    else:
        download(film["src"], src)
    # Källan i 1080p, jämn bildtakt och bara nyckelbilder: varje stycke börjar exakt.
    run("-i", src, "-an", "-vf",
        f"fps={fps},scale=1920:1080:force_original_aspect_ratio=increase:flags=lanczos,crop=1920:1080,{film['look']},format=yuv420p",
        "-c:v", "libx264", "-preset", "ultrafast", "-crf", 8, "-g", 1, pre)
    length = probe_duration(pre)
    if max(offsets) + S > length + 0.01:
        raise SystemExit(f"{name}: källan är {length:.2f} s, för kort för stycket vid {max(offsets)}")
    pieces = []
    for i, a in enumerate(offsets):
        b = offsets[(i + 1) % k]
        mid = os.path.join(WORK, f"{name}-mitt-{i}.mkv")
        run("-ss", round(a + F, 3), "-t", round(S - 2 * F, 3), "-i", pre,
            "-c:v", "libx264", "-preset", "ultrafast", "-crf", 8, "-g", 1, mid)
        # Övergången: slutet av det här stycket glider över i början av nästa.
        join = os.path.join(WORK, f"{name}-over-{i}.mkv")
        run("-ss", round(a + S - F, 3), "-t", F, "-i", pre, "-ss", b, "-t", F, "-i", pre,
            "-filter_complex", f"[0:v][1:v]xfade=transition=fade:duration={F}:offset=0,format=yuv420p[v]",
            "-map", "[v]", "-c:v", "libx264", "-preset", "ultrafast", "-crf", 8, "-g", 1, join)
        pieces += [mid, join]
    listing = os.path.join(WORK, f"{name}-lista.txt")
    with open(listing, "w") as f:
        for p in pieces:
            f.write(f"file '{p}'\n")
    # Sprakat: lika långt som filmen, med en övergång så att det också går runt.
    audio = os.path.join(WORK, f"{name}-sprak.wav")
    start = 3 + (len(name) * 7) % 50
    # Två läsningar av samma fil: asplit med acrossfade ger ingenting i ffmpeg 6.1.
    run("-ss", start + F, "-t", total, "-i", crackle, "-ss", start, "-t", F, "-i", crackle,
        "-filter_complex",
        f"[0:a]asetpts=PTS-STARTPTS[main];[1:a]asetpts=PTS-STARTPTS[head];"
        f"[main][head]acrossfade=d={F}:c1=qsin:c2=qsin[a]",
        "-map", "[a]", "-c:a", "pcm_s16le", audio)
    out = os.path.join(OUT, f"{name}.mp4")
    keyint = fps * 2
    run("-f", "concat", "-safe", 0, "-i", listing, "-i", audio,
        "-map", "0:v", "-map", "1:a", "-t", total,
        "-c:v", "libx265", "-preset", encoder_preset, "-crf", 20, "-pix_fmt", "yuv420p", "-tag:v", "hvc1",
        "-x265-params", f"keyint={keyint}:min-keyint={keyint}:scenecut=0:vbv-maxrate=9000:vbv-bufsize=18000:log-level=error",
        "-c:a", "aac", "-b:a", "128k", "-ac", 2, "-movflags", "+faststart", out)
    streams = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "stream=codec_type", "-of", "csv=p=0", out],
        capture_output=True, text=True, check=True,
    ).stdout.split()
    if "audio" not in streams:
        raise SystemExit(f"{name}: inget ljud i filmen")
    # Bilden, som visas medan filmen hämtas: en tredjedel in, i full storlek.
    run("-ss", round(total / 3, 2), "-i", out, "-frames:v", 1, "-q:v", 3, os.path.join(OUT, f"{name}.jpg"))
    # Granskning: fyra bilder, och skarven (sista bilden bredvid den första).
    for share in (0.1, 0.4, 0.7):
        run("-ss", round(total * share, 2), "-i", out, "-frames:v", 1, "-vf", "scale=640:-2", "-q:v", 4,
            os.path.join(OUT, f"granska-{name}-{share}.jpg"))
    last = os.path.join(WORK, f"{name}-sist.png")
    first = os.path.join(WORK, f"{name}-forst.png")
    run("-sseof", -0.2, "-i", out, "-update", 1, "-vf", "scale=640:-2", last)
    run("-i", out, "-frames:v", 1, "-vf", "scale=640:-2", first)
    run("-i", last, "-i", first, "-filter_complex", "hstack=inputs=2", "-q:v", 4,
        os.path.join(OUT, f"granska-{name}-skarv.jpg"))
    print(name, "klar:", round(probe_duration(out), 2), "s,", os.path.getsize(out) // 1024, "KB", flush=True)
    for p in pieces + [src, pre, audio]:
        os.remove(p)


def main():
    crackle = os.path.join(WORK, "sprak.wav")
    make_crackle(crackle)
    for film in FILMS:
        if film["bygg"]:
            make(film, crackle)
    shutil.rmtree(WORK)
    keep = {f["name"] for f in FILMS} | set(KEEP_OLD)
    for entry in os.listdir(OUT):
        stem, ext = os.path.splitext(entry)
        if ext in (".mp4", ".jpg") and not entry.startswith("granska-") and stem not in keep:
            print("tar bort", entry, flush=True)
            os.remove(os.path.join(OUT, entry))
    missing = [f["name"] for f in FILMS if not os.path.exists(os.path.join(OUT, f["name"] + ".mp4"))]
    if missing:
        raise SystemExit(f"Saknas: {missing}")
    write_readme()
    print("allt klart")


def write_readme():
    films = "\n".join(f"- **{f['name']}.mp4**: <{f['page']}>" for f in FILMS)
    with open(os.path.join(OUT, "README.md"), "w", encoding="utf-8") as f:
        f.write(README.replace("{FILMER}", films))


README = """# Brasan

Filmerna till brasan i Tv-appen. Hämtas av appen första gången en brasa används.

Filmerna kommer från [Pexels](https://www.pexels.com) (Pexels licens: fri att använda och ändra):

{FILMER}

Ändrade: nedskalade till 1080p, lite färgade, och lagda i följd i blandad ordning
med mjuka övergångar, så att de går runt i en minut utan skarv.

Sprakat kommer ur [Mount Rainier Holiday Hearth](https://commons.wikimedia.org/wiki/File:Mount_Rainier_Holiday_Hearth.webm)
av Mount Rainier National Park, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), via Wikimedia Commons.
Ändrat: ett utdrag, jämnad ljudnivå och en övergång så att det går runt.

Bilderna (.jpg) är tagna ur filmerna.

Äldre filer, för appens tidigare versioner:

- **stenspis-1.mp4**: ur Mount Rainier Holiday Hearth (se ovan), CC BY 3.0.
- **oppen-brasa-1.mp4**: ur [Fantastic fireplace fire chimney hearth background](https://commons.wikimedia.org/wiki/File:Fantastic-fireplace-fire-chimney-hearth-_background_-_texture_-_motion_graphics_-_free_video_library.webm)
  av Free Video Library, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), via Wikimedia Commons.
"""


if __name__ == "__main__":
    main()
