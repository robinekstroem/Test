"""
Brasan: lägger riktigt sprak i filmerna som redan finns i grenen brasa.
Bilden kopieras som den är; bara ljudet görs om. Sprakat kommer ur
stenspis-1.mp4 (Mount Rainier, CC BY 3.0), som redan ligger i grenen:
ett stycke lika långt som filmen, jämnad ljudnivå (två varv, så att
smällarna behåller sin kraft) och en övergång så att det går runt.
argv[1]: katalogen med grenen utcheckad. Körs av brasa-ljud.yml.
"""
import json
import os
import subprocess
import sys

DIR = os.path.abspath(sys.argv[1])
SOURCE = os.path.join(DIR, "stenspis-1.mp4")
FILMS = os.environ.get("BRASA_FILMER", "stenspis-2 kubbar-1 tegel-1 glod-1 kubbe-1").split()
F = 2.0
TARGET_LUFS = -26


def run(*args, capture=False):
    print("+", " ".join(str(a) for a in args)[:300], flush=True)
    result = subprocess.run(
        ["ffmpeg", "-nostdin", "-hide_banner", "-y", *map(str, args)],
        check=True, capture_output=capture, text=True,
    )
    return result.stderr if capture else None


def probe(path):
    out = subprocess.run(
        ["ffprobe", "-v", "error", "-show_entries", "stream=codec_type,duration:format=duration", "-of", "json", path],
        capture_output=True, text=True, check=True,
    ).stdout
    data = json.loads(out)
    streams = {s["codec_type"]: float(s.get("duration") or 0) for s in data.get("streams", [])}
    return float(data["format"]["duration"]), streams


# Sprakat ur den gamla filmen, som vanligt ljud i 48 kHz.
crackle = os.path.join(DIR, "_sprak.wav")
run("-v", "error", "-i", SOURCE, "-vn", "-ac", 2, "-ar", 48000, "-af", "highpass=f=50", "-c:a", "pcm_s16le", crackle)
length, streams = probe(crackle)
print("sprak:", round(length, 1), "s", flush=True)
if length < 100:
    raise SystemExit("För lite sprak i stenspis-1.mp4")

# Ljudnivån mäts först, och sänks eller höjs sedan lika mycket överallt.
report = run("-v", "info", "-i", crackle, "-af", f"loudnorm=I={TARGET_LUFS}:LRA=11:TP=-2:print_format=json", "-f", "null", "-", capture=True)
measured = json.loads(report[report.rindex("{"):report.rindex("}") + 1])
print("uppmätt:", measured, flush=True)
level = os.path.join(DIR, "_sprak-niva.wav")
run("-v", "error", "-i", crackle, "-af",
    f"loudnorm=I={TARGET_LUFS}:LRA=11:TP=-2:measured_I={measured['input_i']}:measured_LRA={measured['input_lra']}:"
    f"measured_TP={measured['input_tp']}:measured_thresh={measured['input_thresh']}:offset={measured['target_offset']}:linear=true,"
    "aresample=48000",
    "-ar", 48000, "-c:a", "pcm_s16le", level)

for i, name in enumerate(FILMS):
    film = os.path.join(DIR, f"{name}.mp4")
    total, streams = probe(film)
    if "video" not in streams:
        raise SystemExit(f"{name}: ingen bild")
    start = 3.0 + i * 11.0
    audio = os.path.join(DIR, f"_{name}.wav")
    # Två läsningar av samma fil: asplit med acrossfade ger ingenting i ffmpeg 6.1.
    run("-v", "error", "-ss", start + F, "-t", total, "-i", level, "-ss", start, "-t", F, "-i", level,
        "-filter_complex",
        f"[0:a]asetpts=PTS-STARTPTS[main];[1:a]asetpts=PTS-STARTPTS[head];"
        f"[main][head]acrossfade=d={F}:c1=qsin:c2=qsin[a]",
        "-map", "[a]", "-c:a", "pcm_s16le", audio)
    out = os.path.join(DIR, f"_{name}.mp4")
    run("-v", "error", "-i", film, "-i", audio, "-map", "0:v", "-map", "1:a", "-t", total,
        "-c:v", "copy", "-tag:v", "hvc1", "-c:a", "aac", "-b:a", "128k", "-ac", 2, "-movflags", "+faststart", out)
    _, got = probe(out)
    if "audio" not in got or abs(got["audio"] - total) > 0.2:
        raise SystemExit(f"{name}: ljudet blev fel: {got}")
    os.replace(out, film)
    os.remove(audio)
    print(name, "klar:", round(total, 2), "s, ljud", round(got["audio"], 2), "s,", os.path.getsize(film) // 1024, "KB", flush=True)

for path in (crackle, level):
    os.remove(path)
print("allt klart")
