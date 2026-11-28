#!/bin/bash
# Brasan: provfilm med nio lugna brasor från Pexels i ett rutnät (A–I), i förebildens ton.
# Varje brasa saktas ner (filmer i 60 bilder/s spelas i halv fart med sina
# egna bilder, de andra får mellanbilder) och får en varm, mjuk ton med
# lite glöd. Skriver brasor-prov.mp4/.jpg och prov-*.jpg till $1.
set -euo pipefail
OUT=$1
mkdir -p "$OUT"
cd "$OUT"
UA="Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
FONT=/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf
V=https://videos.pexels.com/video-files

# Tonen som förebilden (stora vedträn, gyllene lågor, upplyst härd), lite mörkare:
# ljusare mellantoner, varmare färg, mjuka toppar och lite glöd.
WARM="eq=gamma=1.4:saturation=1.15:contrast=1.06,colorbalance=rs=0.05:bs=-0.07:rm=0.07:bm=-0.09,curves=all='0/0 0.85/0.8 1/0.94'"
GLOW="format=gbrp,split[a][b];[b]gblur=sigma=8[g];[a][g]blend=all_mode=screen:all_opacity=0.15,format=yuv420p"

# bokstav, fil, start (s), fart (0.5 = halv fart), bildtakt i källan
LIST="A $V/13270910/13270910-uhd_3840_2160_60fps.mp4 2 0.5 60
B $V/6507518/6507518-hd_1920_1080_25fps.mp4 3 0.6 25
C $V/6507534/6507534-hd_1920_1080_25fps.mp4 5 0.6 25
D $V/6073492/6073492-hd_1920_1080_24fps.mp4 4 0.6 24
E $V/11353677/11353677-uhd_3840_2160_30fps.mp4 6 0.6 30
F $V/1717998/1717998-uhd_3840_2160_25fps.mp4 6 0.6 25
G $V/6611724/6611724-hd_1920_1080_30fps.mp4 3 0.6 30
H $V/6024944/6024944-hd_1920_1080_25fps.mp4 2 0.75 25
I $V/7330824/7330824-uhd_3840_2160_25fps.mp4 4 0.6 25"

while read -r letter url start speed fps; do
  curl -sSL --fail --retry 3 -A "$UA" -o "$letter.mp4" "$url" < /dev/null
  need=$(python3 -c "print(round(12 * $speed + 0.5, 2))")
  if [ "$fps" -ge 50 ]; then
    # Halv fart med filmens egna bilder: 60 bilder/s blir 30.
    slow="setpts=PTS/$speed,fps=30"
  else
    slow="setpts=PTS/$speed,minterpolate=fps=30:mi_mode=mci:mc_mode=aobmc:me_mode=bidir:vsbmc=1"
  fi
  ffmpeg -nostdin -v error -y -ss "$start" -t "$need" -i "$letter.mp4" -an -filter_complex \
    "[0:v]scale=640:360:force_original_aspect_ratio=increase:flags=lanczos,crop=640:360,$slow,$WARM,$GLOW,vignette=angle=PI/5.5,trim=duration=12,drawtext=fontfile=$FONT:text=$letter:x=18:y=12:fontsize=36:fontcolor=white@0.9:shadowcolor=black@0.8:shadowx=2:shadowy=2[v]" \
    -map "[v]" -c:v libx264 -crf 17 -preset fast -pix_fmt yuv420p "t-$letter.mp4"
  # En bild i full storlek med samma ton (utan nedsaktning).
  ffmpeg -nostdin -v error -y -ss "$((start + 3))" -i "$letter.mp4" -frames:v 1 -filter_complex \
    "[0:v]scale=1920:1080:force_original_aspect_ratio=increase:flags=lanczos,crop=1920:1080,$WARM,format=gbrp,split[a][b];[b]gblur=sigma=24[g];[a][g]blend=all_mode=screen:all_opacity=0.15,vignette=angle=PI/5.5[v]" \
    -map "[v]" -q:v 3 "prov-$letter.jpg"
  rm -f "$letter.mp4"
done <<< "$LIST"

inputs=()
for l in A B C D E F G H I; do inputs+=(-i "t-$l.mp4"); done
ffmpeg -nostdin -v error -y "${inputs[@]}" -filter_complex \
  "xstack=inputs=9:layout=0_0|640_0|1280_0|0_360|640_360|1280_360|0_720|640_720|1280_720[v]" \
  -map "[v]" -c:v libx264 -crf 22 -preset slow -pix_fmt yuv420p -movflags +faststart brasor-prov.mp4
ffmpeg -nostdin -v error -y -ss 6 -i brasor-prov.mp4 -frames:v 1 -q:v 3 brasor-prov.jpg
echo > info.txt
ls -la brasor-prov.* prov-*.jpg
