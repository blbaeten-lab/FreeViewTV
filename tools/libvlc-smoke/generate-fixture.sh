#!/usr/bin/env bash
# Original generated geometry and simple diagnostic tone, not sourced music/media.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p app/src/main/assets
ffmpeg -hide_banner -y -f lavfi -i 'testsrc2=size=320x240:rate=24' \
  -f lavfi -i 'sine=frequency=440:sample_rate=48000' -t 8 \
  -c:v libx264 -preset ultrafast -pix_fmt yuv420p -threads 1 -c:a aac -b:a 64k \
  -movflags +faststart app/src/main/assets/synthetic.mp4
ffprobe -v error -show_streams -show_format -of json app/src/main/assets/synthetic.mp4
sha256sum app/src/main/assets/synthetic.mp4
