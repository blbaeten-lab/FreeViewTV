#!/usr/bin/env bash
set -euo pipefail
SOURCE="$1";DEST="$SOURCE/app/src/androidTest/assets/local-hls"
BASE="$SOURCE/tests/fixtures/avc4297-gray.mp4"
echo "e7dbbdf1a0c3c364cc28a10ea21c321ee272cb9ee881e5962fc6ceedfc67c027  $BASE" | sha256sum -c -
command -v ffmpeg;command -v ffprobe
mkdir -p "$DEST"
# Eighty timestamp-continuous two-second video-only HLS slices from the
# exact authorized existing synthetic 32x32 fixture. APK assets are test-only,
# produced on this runner; no generated raw media or APK publication.
ffmpeg -hide_banner -loglevel error -y -stream_loop 110 -i "$BASE" -t 160 -an -c:v libx264 -profile:v baseline -preset ultrafast -pix_fmt yuv420p -r 5 -g 10 -keyint_min 10 -sc_threshold 0 -f hls -hls_time 2 -hls_list_size 0 -hls_segment_filename "$DEST/segment-%02d.ts" "$DEST/fixture.m3u8"
python3 - "$BASE" "$DEST" <<'PY'
import json,pathlib,subprocess,sys
base=pathlib.Path(sys.argv[1]);dest=pathlib.Path(sys.argv[2])
def streams(p):
 return json.loads(subprocess.check_output(['ffprobe','-v','error','-show_streams','-of','json',str(p)]))['streams']
assert [(x['codec_name'],x['codec_type'],x.get('width'),x.get('height')) for x in streams(base)] == [('h264','video',32,32)]
paths=sorted(dest.glob('segment-*.ts'))
assert [x.name for x in paths] == [f'segment-{n:02d}.ts' for n in range(80)]
for path in paths:
 assert [(x['codec_name'],x['codec_type'],x.get('width'),x.get('height')) for x in streams(path)] == [('h264','video',32,32)]
 data=path.read_bytes();assert len(data)>188 and len(data)%188==0 and data[0]==0x47
assert (dest/'fixture.m3u8').read_text().count('#EXTINF:2.000000,')==80
print('Verified 80 generated synthetic HLS TS slices; video-only and 160 s at 32x32; runner-local, no generated media upload.')
PY
