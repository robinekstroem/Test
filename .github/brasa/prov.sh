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

# bokstav, filen hos Pexels (från brasa-pexels: hämtlänkens mål), var provet börjar (s)
V=https://videos.pexels.com/video-files
LIST="A $V/6507518/6507518-hd_1920_1080_25fps.mp4 3
B $V/11353677/11353677-uhd_3840_2160_30fps.mp4 6
C $V/13270910/13270910-uhd_3840_2160_60fps.mp4 2
D $V/6611724/6611724-hd_1920_1080_30fps.mp4 3
E $V/1717998/1717998-uhd_3840_2160_25fps.mp4 6
F $V/35042279/14844511_1920_1080_30fps.mp4 10
G $V/6073492/6073492-hd_1920_1080_24fps.mp4 4
H $V/11543712/11543712-hd_1920_1080_30fps.mp4 5
I $V/855381/855381-hd_1920_1080_30fps.mp4 10"

while read -r letter url start; do
  curl -sSL --fail --retry 3 -A "$UA" -o "$letter.mp4" "$url" < /dev/null
  ffprobe -v error -show_entries stream=codec_type,width,height,r_frame_rate:format=duration -of compact "$letter.mp4" < /dev/null | tee "info-$letter.txt"
  # 12 s i 640x360, beskuren till 16:9, med bokstaven i hörnet.
  ffmpeg -nostdin -v error -y -ss "$start" -t 12 -i "$letter.mp4" -an \
    -vf "scale=640:360:force_original_aspect_ratio=increase,crop=640:360,fps=30,drawtext=fontfile=$FONT:text=$letter:x=18:y=12:fontsize=36:fontcolor=white:shadowcolor=black@0.8:shadowx=2:shadowy=2" \
    -c:v libx264 -crf 17 -preset fast -pix_fmt yuv420p "t-$letter.mp4"
  # En bild i full storlek, mitt i provet.
  ffmpeg -nostdin -v error -y -ss "$((start + 6))" -i "$letter.mp4" -frames:v 1 \
    -vf "scale=1920:1080:force_original_aspect_ratio=increase,crop=1920:1080" -q:v 3 "prov-$letter.jpg"
  # Ljudet: spektrogram och nivå, om det finns något.
  if ffprobe -v error -select_streams a -show_entries stream=index -of csv=p=0 "$letter.mp4" < /dev/null | grep -q .; then
    ffmpeg -nostdin -v error -y -i "$letter.mp4" -lavfi "showspectrumpic=s=900x260:legend=0:scale=log" "ljud-$letter.png" || true
    ffmpeg -nostdin -v info -i "$letter.mp4" -af volumedetect -f null - 2>&1 | grep -E "mean_volume|max_volume" | tee -a "info-$letter.txt" || true
  fi
done <<< "$LIST"

inputs=()
for l in A B C D E F G H I; do inputs+=(-i "t-$l.mp4"); done
ffmpeg -nostdin -v error -y "${inputs[@]}" -filter_complex \
  "xstack=inputs=9:layout=0_0|640_0|1280_0|0_360|640_360|1280_360|0_720|640_720|1280_720[v]" \
  -map "[v]" -c:v libx264 -crf 23 -preset slow -pix_fmt yuv420p -movflags +faststart brasor-prov.mp4
ffmpeg -nostdin -v error -y -ss 6 -i brasor-prov.mp4 -frames:v 1 -q:v 3 brasor-prov.jpg
cat info-*.txt > info.txt
ls -la brasor-prov.* prov-*.jpg ljud-*.png 2>/dev/null || true
