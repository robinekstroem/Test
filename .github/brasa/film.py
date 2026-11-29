"""
Brasan: gör filmerna till appen ur riktiga brasor (Pixabay, fri licens).

Källorna är filmade i 4K och skalas ner till 1080p, vilket ger en ren och skarp
bild. Varje brasa saktas ner så att lågorna rör sig lugnt: en källa i 60
bilder/s spelas i halv fart med sina egna bilder, och de andra får mellanbilder
av RIFE (ett neuralt nät som räknar fram bilderna mellan två bilder; på lågor
blir det mycket renare än ffmpegs minterpolate, utan block och dubbelkonturer).
Sedan får bilden sin ton: djupare svärta (för OLED), mjuka toppar som går mot
guld i stället för vitt, lite glöd runt lågorna och mörkare hörn.

Filmen går runt utan synlig skarv: ett långt, sammanhängande stycke vars slut
glider över i början, så det finns bara ett skarvställe och inga överblandningar
mitt i. 30 bilder/s (jämnt på en 60 Hz-tv), HEVC med hög bithastighet. Sprakat
är riktigt (Mount Rainier, CC BY 3.0) och går runt på samma sätt.

  python3 film.py UT                 gör alla filmer märkta "bygg", en i taget
  python3 film.py UT --film NAMN     gör bara den filmen (ett jobb per film)
  python3 film.py UT --samla         README och städning, när filmerna ligger i UT
  python3 film.py --lista            namnen på filmerna märkta "bygg", som JSON

Körs av .github/workflows/brasa-film.yml. Skriver <namn>.mp4, <namn>.jpg och
granska-<namn>-*.jpg till UT.
"""
import json
import os
import shutil
import subprocess
import sys
import urllib.parse
import urllib.request
import zipfile

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
PX = "https://cdn.pixabay.com/video"
BRANCH = "https://raw.githubusercontent.com/robinekstroem/Test/brasa"
RIFE_ZIP = "https://github.com/nihui/rife-ncnn-vulkan/releases/download/20221029/rife-ncnn-vulkan-20221029-ubuntu.zip"
RIFE_DIR = "rife-ncnn-vulkan-20221029-ubuntu"
RIFE_MODEL = "rife-v4.6"

W, H = 1920, 1080
FPS = 30
# Skarven: slutet glider över i början under så här många sekunder.
SEAM = 2.5
# Högsta bithastighet (kbit/s): en film på en minut blir under 100 MB, som GitHub tar emot.
MAXRATE = 12000

# fps: filens bildtakt. start: var i källan filmen börjar (sekunder; första bilden
# är ibland svart). speed: farten (0.5 = halv fart). length: filmens längd i
# sekunder (källan räcker till length + SEAM i den farten). look: tonen, se
# grade_tools() och grade(). Elden i bilden (för gnistorna) står i FireMedia.kt.
# "bygg": görs nu. De andra finns redan i grenen och får vara.
FILMS = [
    {
        "name": "lagor-2", "bygg": True,
        "src": f"{PX}/2024/10/03/234516_large.mp4", "page": "https://pixabay.com/videos/id-234516/",
        "fps": 30000 / 1001, "start": 0.2, "speed": 0.6, "length": 55.0,
        "look": {"black": 0.025, "gamma": 1.0, "sat": 0.96, "shoulder": 0.22, "warm": 0.55, "glow": 0.16, "vignette": 0.3},
    },
    {
        "name": "glod-1", "bygg": True,
        "src": f"{PX}/2024/10/03/234515_large.mp4", "page": "https://pixabay.com/videos/id-234515/",
        "fps": 30000 / 1001, "start": 0.2, "speed": 0.75, "length": 45.0,
        "look": {"black": 0.02, "gamma": 1.0, "sat": 1.0, "shoulder": 0.2, "warm": 0.5, "glow": 0.14, "vignette": 0.3},
    },
    {
        "name": "stenspis-3", "bygg": True,
        "src": f"{PX}/2024/11/02/239511_large.mp4", "page": "https://pixabay.com/videos/id-239511/",
        "fps": 30000 / 1001, "start": 0.1, "speed": 0.5, "length": 48.0,
        "look": {"black": 0.02, "gamma": 1.04, "sat": 1.0, "shoulder": 0.22, "warm": 0.5, "glow": 0.16, "vignette": 0.28},
    },
    {
        "name": "tegel-2", "bygg": True,
        "src": f"{PX}/2025/09/27/306771_large.mp4", "page": "https://pixabay.com/videos/id-306771/",
        "fps": 60.0, "start": 0.2, "speed": 0.4, "length": 60.0,
        "look": {"black": 0.02, "gamma": 0.96, "sat": 1.04, "shoulder": 0.3, "warm": 0.6, "glow": 0.14, "vignette": 0.3},
    },
]
# Filer som appens tidigare versioner hämtar: får ligga kvar.
KEEP_OLD = ["stenspis-1", "oppen-brasa-1", "lagor-1", "stenspis-2", "tegel-1"]


def log(*args):
    print(*args, flush=True)


def ffmpeg(*args, **kwargs):
    log("+ ffmpeg", " ".join(str(a) for a in args)[:300])
    return subprocess.run(["ffmpeg", "-nostdin", "-hide_banner", "-v", "error", "-y", *map(str, args)], check=True, **kwargs)


def probe_duration(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", path],
        capture_output=True, text=True, check=True,
    ).stdout.strip()
    return float(out)


def download(url, dest, agent=UA):
    req = urllib.request.Request(url, headers={"User-Agent": agent})
    with urllib.request.urlopen(req, timeout=600) as r, open(dest, "wb") as f:
        shutil.copyfileobj(r, f, 1 << 20)


def commons_url(title):
    q = urllib.parse.urlencode({"action": "query", "format": "json", "titles": title, "prop": "videoinfo", "viprop": "url"})
    req = urllib.request.Request("https://commons.wikimedia.org/w/api.php?" + q, headers={"User-Agent": "TvAppBrasa/1.0"})
    page = next(iter(json.loads(urllib.request.urlopen(req, timeout=60).read())["query"]["pages"].values()))
    return page["videoinfo"][0]["url"]


# --- Tonen ---------------------------------------------------------------------------------------

def grade_tools(look):
    """Det som är lika för varje bild: tonkurvorna, hörnen och bruset."""
    import numpy as np

    x = np.arange(256, dtype=np.float32) / 255.0
    black = look.get("black", 0.0)
    y = np.clip((x - black) / (1.0 - black), 0.0, 1.0)
    y = y ** (1.0 / look.get("gamma", 1.0))
    # Mjuk axel: det som annars blir vitt rundas av (vitt blir 1 - 0,37 * shoulder),
    # i stället för att klippas hårt.
    s = look.get("shoulder", 0.0)
    if s > 0:
        knee = 1.0 - s
        y = np.where(y > knee, knee + s * (1.0 - np.exp(-(y - knee) / s)), y)
    # Guld i topparna: rött ligger kvar, grönt och blått sänks mest i det ljusaste.
    warm = look.get("warm", 0.0)
    top = y * y
    curves = np.stack([y * (1.0 - 0.24 * warm * top), y * (1.0 - 0.07 * warm * top), y], axis=0)  # B, G, R

    # Mörkare hörn, med mitten lite under bildens mitt (där elden är).
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)
    dx = (xx - 0.5 * W) / (0.5 * W)
    dy = (yy - 0.58 * H) / (0.5 * H) * 0.82
    r = np.sqrt(dx * dx + dy * dy)
    t = np.clip((r - 0.45) / 0.8, 0.0, 1.0)
    vignette = 1.0 - look.get("vignette", 0.0) * t * t * (3.0 - 2.0 * t)

    # Lite brus (högst en halv nivå åt vardera hållet), så att mjuka toningar i mörkret
    # inte blir trappsteg när bilden avrundas till 8 bitar.
    rng = np.random.default_rng(7)
    noise = [(rng.random((H, W, 3), dtype=np.float32) - rng.random((H, W, 3), dtype=np.float32)) for _ in range(4)]
    return curves, vignette[..., None], noise


def grade(bgr, tools, look, index):
    """En bild (BGR, uint8) i filmens ton, som uint8."""
    import cv2
    import numpy as np

    curves, vignette, noise = tools
    x = np.empty(bgr.shape, np.float32)
    for c in range(3):
        x[..., c] = curves[c][bgr[..., c]]
    luma = x[..., 0] * 0.0722 + x[..., 1] * 0.7152 + x[..., 2] * 0.2126
    sat = look.get("sat", 1.0)
    if sat != 1.0:
        x = luma[..., None] + (x - luma[..., None]) * sat
    # Glöd: det ljusaste, suddat i en fjärdedels storlek, läggs över som ljus (skärm).
    glow = look.get("glow", 0.0)
    if glow > 0:
        bright = x * (np.clip((luma - 0.5) / 0.5, 0.0, 1.0) ** 1.5)[..., None]
        small = cv2.resize(bright, (W // 4, H // 4), interpolation=cv2.INTER_AREA)
        small = cv2.GaussianBlur(small, (0, 0), 7.0) + 0.6 * cv2.GaussianBlur(small, (0, 0), 22.0)
        halo = cv2.resize(small, (W, H), interpolation=cv2.INTER_LINEAR)
        halo *= np.array([0.55, 0.8, 1.0], np.float32) * glow  # varmt sken
        x = 1.0 - (1.0 - np.clip(x, 0.0, 1.0)) * (1.0 - np.clip(halo, 0.0, 1.0))
    x *= vignette
    x = x * 255.0 + noise[index % len(noise)] * 0.5 + 0.5
    return np.clip(x, 0, 255).astype(np.uint8)


# --- Nedsaktningen ------------------------------------------------------------------------------

def rife_tool(work):
    base = os.path.join(work, "rife")
    exe = os.path.join(base, RIFE_DIR, "rife-ncnn-vulkan")
    if not os.path.exists(exe):
        z = os.path.join(work, "rife.zip")
        download(RIFE_ZIP, z)
        with zipfile.ZipFile(z) as f:
            for m in f.namelist():
                if m.endswith("/rife-ncnn-vulkan") or f"/{RIFE_MODEL}/" in m:
                    f.extract(m, base)
        os.remove(z)
        os.chmod(exe, 0o755)
    return exe, os.path.join(base, RIFE_DIR, RIFE_MODEL)


def frames_needed(film):
    return int(round((film["length"] + SEAM) * FPS))


def drop_repeats(folder):
    """
    Tar bort bilder som är kopior av bilden före. Källorna är filmade i en lägre
    takt än filen säger (Pixabays 29,97 bilder/s är ungefär 28 riktiga, och
    306771 i 60 har 40 riktiga): kopiorna fyller ut, och utan dem står lågorna
    still en bildruta då och då. De riktiga bilderna ligger jämnt utspridda i
    tiden (mätt per tre sekunder), så RIFE kan räkna från dem som de är.
    Numrerar om resten i följd. Returnerar antalet som blev kvar.
    """
    import cv2
    import numpy as np

    files = sorted(os.listdir(folder))
    previous = None
    kept = []
    for name in files:
        path = os.path.join(folder, name)
        small = cv2.resize(cv2.imread(path, cv2.IMREAD_GRAYSCALE), (240, 135), interpolation=cv2.INTER_AREA).astype(np.float32)
        if previous is not None and float(np.mean(np.abs(small - previous))) < 0.6:
            os.remove(path)
        else:
            kept.append(path)
        previous = small
    for i, path in enumerate(kept):
        os.rename(path, os.path.join(folder, f"{i + 1:08d}.png"))
    log(os.path.basename(folder), f"{len(files) - len(kept)} kopior av {len(files)} borttagna")
    return len(kept)


def slowed_frames(film, work):
    """Bilderna i filmens fart, 30 per sekund, som PNG i en katalog. Returnerar katalogen."""
    name = film["name"]
    need = frames_needed(film)
    src = os.path.join(work, f"{name}-kalla.mp4")
    if not os.path.exists(src):
        download(film["src"], src)
    # Så mycket av källan som behövs (lite till, för säkerhets skull).
    secs = need / FPS * film["speed"] + 0.5
    raw = os.path.join(work, f"{name}-bilder")
    shutil.rmtree(raw, ignore_errors=True)
    os.makedirs(raw)
    ffmpeg("-ss", film.get("start", 0.0), "-t", round(secs, 3), "-i", src, "-an", "-vf",
           f"scale={W}:{H}:force_original_aspect_ratio=increase:flags=lanczos+accurate_rnd+full_chroma_int"
           f":in_color_matrix=bt709:in_range=tv,crop={W}:{H},format=rgb24",
           "-fps_mode", "passthrough", "-compression_level", 1, os.path.join(raw, "%08d.png"))
    count = len(os.listdir(raw))
    os.remove(src)
    # Så lång tid bilderna täcker i källan.
    seconds = count / film["fps"]
    unique = drop_repeats(raw)
    log(name, f"bilder ur källan: {count} ({seconds:.2f} s), riktiga: {unique}")
    out = os.path.join(work, f"{name}-sakta")
    shutil.rmtree(out, ignore_errors=True)
    os.makedirs(out)
    # Bild k i den nya filmen ligger k * unique / total in bland de riktiga bilderna:
    # tiden i källan går då med farten speed.
    total = int(round(seconds * FPS / film["speed"]))
    if total < need:
        raise SystemExit(f"{name}: källan räcker till {total} bilder, behöver {need}")
    exe, model = rife_tool(work)
    threads = os.cpu_count() or 2
    log(name, f"RIFE: {unique} bilder blir {total}, {threads} trådar")
    subprocess.run([exe, "-i", raw, "-o", out, "-m", model, "-g", "-1", "-n", str(total),
                    "-j", f"2:{threads}:2", "-f", "%08d.png"], check=True,
                   stdout=subprocess.DEVNULL)
    made = len(os.listdir(out))
    if made < need:
        raise SystemExit(f"{name}: RIFE gav {made} bilder, behöver {need}")
    shutil.rmtree(raw)
    return out


# --- Ljudet ---------------------------------------------------------------------------------------

def make_crackle(work):
    """
    Sprakat: ett långt stycke ur Mount Rainier. Helst ur stenspis-1.mp4 i grenen
    (samma inspelning, redan utdragen), annars ur hela filen från Commons. Längden kollas.
    """
    dest = os.path.join(work, "sprak.wav")
    if os.path.exists(dest):
        return dest
    old = os.path.join(work, "stenspis-1.mp4")
    try:
        download(f"{BRANCH}/stenspis-1.mp4", old, agent="TvAppBrasa/1.0")
        ffmpeg("-i", old, "-vn", "-ac", 2, "-ar", 48000,
               "-af", "highpass=f=50,loudnorm=I=-26:LRA=11:TP=-2,aresample=48000", "-c:a", "pcm_s16le", dest)
        os.remove(old)
    except Exception as error:  # noqa: BLE001 — då får Commons duga
        log("stenspis-1 gick inte att hämta:", error)
        webm = os.path.join(work, "rainier.webm")
        download(commons_url("File:Mount Rainier Holiday Hearth.webm"), webm, agent="TvAppBrasa/1.0")
        ffmpeg("-ss", 600, "-t", 150, "-i", webm, "-vn", "-ac", 2, "-ar", 48000,
               "-af", "highpass=f=50,loudnorm=I=-26:LRA=11:TP=-2,aresample=48000", "-c:a", "pcm_s16le", dest)
        os.remove(webm)
    if probe_duration(dest) < 110:
        raise SystemExit("Sprakat blev för kort")
    return dest


def film_audio(film, crackle, work):
    name, total = film["name"], film["length"]
    audio = os.path.join(work, f"{name}-sprak.wav")
    start = 3 + (len(name) * 7) % 40
    # Två läsningar av samma fil: asplit med acrossfade ger ingenting i ffmpeg 6.1.
    ffmpeg("-ss", start + SEAM, "-t", total, "-i", crackle, "-ss", start, "-t", SEAM, "-i", crackle,
           "-filter_complex",
           f"[0:a]asetpts=PTS-STARTPTS[main];[1:a]asetpts=PTS-STARTPTS[head];"
           f"[main][head]acrossfade=d={SEAM}:c1=qsin:c2=qsin[a]",
           "-map", "[a]", "-c:a", "pcm_s16le", audio)
    return audio


# --- Filmen --------------------------------------------------------------------------------------

def encode(film, frames_dir, audio, out, crf):
    """Tonar bilderna, lägger skarven och kodar. Returnerar storleken i byte."""
    import cv2
    import numpy as np

    look = film["look"]
    tools = grade_tools(look)
    count = int(round(film["length"] * FPS))
    seam = int(round(SEAM * FPS))
    files = sorted(os.listdir(frames_dir))

    def read(k):
        image = cv2.imread(os.path.join(frames_dir, files[k]), cv2.IMREAD_COLOR)
        if image is None or image.shape != (H, W, 3):
            raise SystemExit(f"{film['name']}: bild {k} gick inte att läsa")
        return image

    x265 = (f"keyint={FPS * 2}:min-keyint={FPS * 2}:scenecut=0:aq-mode=3:psy-rd=2.0:psy-rdoq=1.0:no-sao=1"
            f":vbv-maxrate={MAXRATE}:vbv-bufsize={MAXRATE * 2}:log-level=error")
    cmd = ["ffmpeg", "-nostdin", "-hide_banner", "-v", "error", "-y",
           "-f", "rawvideo", "-pix_fmt", "bgr24", "-s", f"{W}x{H}", "-r", str(FPS), "-i", "pipe:0",
           "-i", audio, "-map", "0:v", "-map", "1:a", "-t", str(film["length"]),
           "-vf", "scale=out_color_matrix=bt709:out_range=tv:flags=accurate_rnd+full_chroma_int,format=yuv420p",
           "-c:v", "libx265", "-preset", "slow", "-crf", str(crf), "-tag:v", "hvc1",
           "-colorspace", "bt709", "-color_primaries", "bt709", "-color_trc", "bt709", "-color_range", "tv",
           "-x265-params", x265,
           "-c:a", "aac", "-b:a", "128k", "-ac", "2", "-movflags", "+faststart", out]
    log("+", " ".join(cmd)[:300])
    proc = subprocess.Popen(cmd, stdin=subprocess.PIPE)
    for k in range(count):
        image = read(k)
        if k < seam:
            # Skarven: slutet (efter sista bilden) glider över i början, mjukt.
            t = (k + 0.5) / seam
            w = t * t * (3.0 - 2.0 * t)
            tail = read(count + k)
            image = cv2.addWeighted(tail, 1.0 - w, image, w, 0.0)
        proc.stdin.write(grade(image, tools, look, k).tobytes())
        if k % 300 == 0:
            log(film["name"], f"kodar bild {k} av {count}")
    proc.stdin.close()
    if proc.wait() != 0:
        raise SystemExit(f"{film['name']}: kodningen misslyckades")
    return os.path.getsize(out)


def make(film, out_dir, work):
    name = film["name"]
    os.makedirs(work, exist_ok=True)
    crackle = make_crackle(work)
    frames = slowed_frames(film, work)
    audio = film_audio(film, crackle, work)
    out = os.path.join(out_dir, f"{name}.mp4")
    crf = 16
    while True:
        size = encode(film, frames, audio, out, crf)
        log(name, f"crf {crf}: {size / 1e6:.1f} MB")
        if size < 95e6 or crf >= 24:
            break
        crf += 2
    streams = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "stream=codec_type", "-of", "csv=p=0", out],
        capture_output=True, text=True, check=True,
    ).stdout.split()
    if "audio" not in streams:
        raise SystemExit(f"{name}: inget ljud i filmen")
    total = film["length"]
    # Bilden, som visas medan filmen hämtas: en tredjedel in, i full storlek.
    ffmpeg("-ss", round(total / 3, 2), "-i", out, "-frames:v", 1, "-q:v", 2, os.path.join(out_dir, f"{name}.jpg"))
    # Granskning: tre bilder, och skarven (sista bilden bredvid den första).
    for share in (0.1, 0.4, 0.7):
        ffmpeg("-ss", round(total * share, 2), "-i", out, "-frames:v", 1, "-vf", "scale=960:-2", "-q:v", 3,
               os.path.join(out_dir, f"granska-{name}-{share}.jpg"))
    last = os.path.join(work, f"{name}-sist.png")
    first = os.path.join(work, f"{name}-forst.png")
    ffmpeg("-sseof", -0.1, "-i", out, "-update", 1, "-vf", "scale=960:-2", last)
    ffmpeg("-i", out, "-frames:v", 1, "-vf", "scale=960:-2", first)
    ffmpeg("-i", last, "-i", first, "-filter_complex", "hstack=inputs=2", "-q:v", 3,
           os.path.join(out_dir, f"granska-{name}-skarv.jpg"))
    log(name, "klar:", round(probe_duration(out), 2), "s,", os.path.getsize(out) // 1024, "KB")
    shutil.rmtree(frames, ignore_errors=True)
    for p in (audio, last, first):
        os.remove(p)


def collect(out_dir):
    keep = {f["name"] for f in FILMS} | set(KEEP_OLD)
    for entry in os.listdir(out_dir):
        stem, ext = os.path.splitext(entry)
        if ext in (".mp4", ".jpg") and not entry.startswith("granska-") and stem not in keep:
            log("tar bort", entry)
            os.remove(os.path.join(out_dir, entry))
    missing = [f["name"] for f in FILMS if not os.path.exists(os.path.join(out_dir, f["name"] + ".mp4"))]
    if missing:
        raise SystemExit(f"Saknas: {missing}")
    films = "\n".join(f"- **{f['name']}.mp4**: <{f['page']}>" for f in FILMS)
    with open(os.path.join(out_dir, "README.md"), "w", encoding="utf-8") as f:
        f.write(README.replace("{FILMER}", films))


def main():
    args = sys.argv[1:]
    if args == ["--lista"]:
        print(json.dumps([f["name"] for f in FILMS if f["bygg"]]))
        return
    out_dir = os.path.abspath(args[0]) if args else os.path.abspath("brasa-ut")
    os.makedirs(out_dir, exist_ok=True)
    work = os.path.join(os.path.dirname(out_dir), "_brasa-arbete")
    if "--samla" in args:
        collect(out_dir)
        log("samlat")
        return
    if "--film" in args:
        wanted = args[args.index("--film") + 1]
        chosen = [f for f in FILMS if f["name"] == wanted]
        if not chosen:
            raise SystemExit(f"Ingen film som heter {wanted}")
    else:
        chosen = [f for f in FILMS if f["bygg"]]
    for film in chosen:
        make(film, out_dir, work)
    shutil.rmtree(work, ignore_errors=True)
    log("allt klart")


README = """# Brasan

Filmerna till brasan i Tv-appen. Hämtas av appen första gången en brasa används.

Filmerna kommer från [Pixabay](https://pixabay.com) (Pixabays licens: fri att använda och ändra):

{FILMER}

Ändrade: nedskalade från 4K till 1080p, nedsaktade (mellanbilder av RIFE, eller
halv fart ur 60 bilder/s), färgade, och lagda så att slutet glider över i början.

Sprakat kommer ur [Mount Rainier Holiday Hearth](https://commons.wikimedia.org/wiki/File:Mount_Rainier_Holiday_Hearth.webm)
av Mount Rainier National Park, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), via Wikimedia Commons.
Ändrat: ett utdrag, jämnad ljudnivå och en övergång så att det går runt.

Bilderna (.jpg) är tagna ur filmerna.

Äldre filer, för appens tidigare versioner:

- **lagor-1.mp4, stenspis-2.mp4, tegel-1.mp4**: ur filmer från [Pexels](https://www.pexels.com) (Pexels licens).
- **stenspis-1.mp4**: ur Mount Rainier Holiday Hearth (se ovan), CC BY 3.0.
- **oppen-brasa-1.mp4**: ur [Fantastic fireplace fire chimney hearth background](https://commons.wikimedia.org/wiki/File:Fantastic-fireplace-fire-chimney-hearth-_background_-_texture_-_motion_graphics_-_free_video_library.webm)
  av Free Video Library, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), via Wikimedia Commons.
"""


if __name__ == "__main__":
    main()
