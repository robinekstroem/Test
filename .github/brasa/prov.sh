#!/bin/bash
# Brasan: provfilm med nio äktare brasor från Pexels i ett rutnät (A–I),
# en bild i full storlek ur var och en och ett spektrogram över ljudet,
# så att det går att höra om det är riktigt sprak. Skriver till $1.
set -euo pipefail
OUT=$1
mkdir -p "$OUT"
cd "$OUT"
UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
FONT=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf

# bokstav, Pexels-id, var provet börjar (s)
LIST="A 6507518 3
B 11353677 6
C 13270910 2
D 6611724 3
E 1717998 6
F 35042279 10
G 6073492 4
H 11543712 5
I 855381 10"

while read -r letter id start; do
  curl -sSL --fail -A "$UA" -o "$letter.mp4" "https://www.pexels.com/download/video/$id/"
  ffprobe -v error -show_entries stream=codec_type,width,height,r_frame_rate:format=duration -of compact "$letter.mp4" | tee "info-$letter.txt"
  # 12 s i 640x360, beskuren till 16:9, med bokstaven i hörnet.
  ffmpeg -v error -y -ss "$start" -t 12 -i "$letter.mp4" -an \
    -vf "scale=640:360:force_original_aspect_ratio=increase,crop=640:360,fps=30,drawtext=fontfile=$FONT:text=$letter:x=18:y=12:fontsize=36:fontcolor=white:shadowcolor=black@0.8:shadowx=2:shadowy=2" \
    -c:v libx264 -crf 17 -preset fast -pix_fmt yuv420p "t-$letter.mp4"
  # En bild i full storlek, mitt i provet.
  ffmpeg -v error -y -ss "$((start + 6))" -i "$letter.mp4" -frames:v 1 \
    -vf "scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080" -q:v 3 "prov-$letter.jpg"
  # Ljudet: spektrogram och nivå, om det finns något.
  if ffprobe -v error -select_streams a -show_entries stream=index -of csv=p=0 "$letter.mp4" | grep -q .; then
    ffmpeg -v error -y -i "$letter.mp4" -lavfi "showspectrumpic=s=900x260:legend=0:scale=log" "ljud-$letter.png" || true
    ffmpeg -v info -i "$letter.mp4" -af volumedetect -f null - 2>&1 | grep -E "mean_volume|max_volume" | tee -a "info-$letter.txt" || true
  fi
done <<< "$LIST"

inputs=()
for l in A B C D E F G H I; do inputs+=(-i "t-$l.mp4"); done
ffmpeg -v error -y "${inputs[@]}" -filter_complex \
  "xstack=inputs=9:layout=0_0|640_0|1280_0|0_360|640_360|1280_360|0_720|640_720|1280_720[v]" \
  -map "[v]" -c:v libx264 -crf 23 -preset slow -pix_fmt yuv420p -movflags +faststart brasor-prov.mp4
ffmpeg -v error -y -ss 6 -i brasor-prov.mp4 -frames:v 1 -q:v 3 brasor-prov.jpg
cat info-*.txt > info.txt
ls -la brasor-prov.* prov-*.jpg ljud-*.png 2>/dev/null || true
