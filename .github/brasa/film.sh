#!/bin/bash
# Brasan: gör de två filmerna till appen ur filmerna på Wikimedia Commons —
# beskurna, färgade lite varmare och med en mjuk övergång i slutet, så att
# de går runt utan skarv — och en bild ur var och en. Skriver till $1.
set -euo pipefail
OUT=$1
mkdir -p "$OUT"
UA="TvAppBrasa/1.0 (https://github.com/robinekstroem/test)"

url_of() {
  python3 - "$1" <<'PY'
import json, sys, urllib.parse, urllib.request
title = sys.argv[1]
q = urllib.parse.urlencode({"action": "query", "format": "json", "titles": title, "prop": "videoinfo", "viprop": "url"})
req = urllib.request.Request("https://commons.wikimedia.org/w/api.php?" + q, headers={"User-Agent": "TvAppBrasa/1.0"})
page = next(iter(json.loads(urllib.request.urlopen(req, timeout=60).read())["query"]["pages"].values()))
print(page["videoinfo"][0]["url"])
PY
}

# make <källa> <namn> <start s> <längd s> <övergång s> <bildfilter> <crf> <maxrate>
make() {
  local src=$1 name=$2 start=$3 len=$4 fade=$5 look=$6 crf=$7 maxrate=$8
  local offset
  offset=$(python3 -c "print($len - 2 * $fade)")
  ffmpeg -v error -y -ss "$start" -t "$len" -i "$src" -filter_complex "
    [0:v]$look,format=yuv420p,split[v1][v2];
    [v1]trim=start=$fade,setpts=PTS-STARTPTS[main];
    [v2]trim=end=$fade,setpts=PTS-STARTPTS[head];
    [main][head]xfade=transition=fade:duration=$fade:offset=$offset,format=yuv420p[v];
    [0:a]aresample=48000,asplit[a1][a2];
    [a1]atrim=start=$fade,asetpts=PTS-STARTPTS[amain];
    [a2]atrim=end=$fade,asetpts=PTS-STARTPTS[ahead];
    [amain][ahead]acrossfade=d=$fade[a]" \
    -map "[v]" -map "[a]" \
    -c:v libx264 -pix_fmt yuv420p -preset slow -profile:v high -level 4.1 -crf "$crf" -maxrate "$maxrate" -bufsize "$maxrate" -g 60 \
    -c:a aac -b:a 96k -ac 2 -movflags +faststart "$OUT/$name.mp4"
  # Bilden: en tredjedel in, i 1280 bredd.
  local at
  at=$(python3 -c "print(round(($len - $fade) / 3, 2))")
  ffmpeg -v error -y -ss "$at" -i "$OUT/$name.mp4" -frames:v 1 -vf scale=1280:-2 -q:v 3 "$OUT/$name.jpg"
  # Fyra bilder till granskningen, och en från övergången.
  for share in 0.1 0.4 0.7 0.98; do
    local t
    t=$(python3 -c "print(round(($len - $fade) * $share, 2))")
    ffmpeg -v error -y -ss "$t" -i "$OUT/$name.mp4" -frames:v 1 -vf scale=640:-2 -q:v 4 "$OUT/granska-$name-$share.jpg"
  done
  ls -la "$OUT/$name.mp4" "$OUT/$name.jpg"
  ffprobe -v error -show_entries format=duration,bit_rate -of default=nw=1 "$OUT/$name.mp4"
}

# Stenspisen: Mount Rainier, närbilden (10:00–21:00), där elden brinner som bäst.
curl -sSL --fail -A "$UA" -o hearth.webm "$(url_of 'File:Mount Rainier Holiday Hearth.webm')"
make hearth.webm stenspis-1 620 126 3 \
  "crop=1536:864:192:216,scale=1920:1080:flags=lanczos,eq=contrast=1.06:brightness=0.015:saturation=1.12,colorbalance=rs=0.04:bs=-0.04:rm=0.03:bm=-0.03" \
  24 3M
rm -f hearth.webm

# Öppen brasa: de stora lågorna, med lite mindre mättade färger.
curl -sSL --fail -A "$UA" -o flames.webm "$(url_of 'File:Fantastic-fireplace-fire-chimney-hearth- background - texture - motion graphics - free video library.webm')"
make flames.webm oppen-brasa-1 0 30 1.5 "eq=saturation=0.84:contrast=1.02" 22 7M
rm -f flames.webm

cat > "$OUT/README.md" <<'MD'
# Brasan

Filmerna till brasan i Tv-appen. Hämtas av appen första gången brasan används.

- **stenspis-1.mp4**: ur [Mount Rainier Holiday Hearth](https://commons.wikimedia.org/wiki/File:Mount_Rainier_Holiday_Hearth.webm)
  av Mount Rainier National Park, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), via Wikimedia Commons.
  Ändrad: ett utdrag (10:20–12:26), beskuren, varmare färger och en övergång så att den går runt.
- **oppen-brasa-1.mp4**: ur [Fantastic fireplace fire chimney hearth background](https://commons.wikimedia.org/wiki/File:Fantastic-fireplace-fire-chimney-hearth-_background_-_texture_-_motion_graphics_-_free_video_library.webm)
  av Free Video Library, [CC BY 3.0](https://creativecommons.org/licenses/by/3.0/), via Wikimedia Commons.
  Ändrad: mindre mättade färger och en övergång så att den går runt.

Bilderna (.jpg) är tagna ur filmerna.
MD
