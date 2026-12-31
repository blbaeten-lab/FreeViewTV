#!/usr/bin/env bash
set -euo pipefail
E="$RUNNER_TEMP/original-android-evidence"
mkdir -p "$E"
exec > >(tee "$E/device.txt") 2>&1
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
M="$SDK/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$M" ]];then M=$(find "$SDK/cmdline-tools" -type f -name sdkmanager | sort -V | tail -1);fi
A="$(dirname "$M")/avdmanager"
export PATH="$SDK/platform-tools:$SDK/emulator:$PATH"
export ANDROID_USER_HOME="$RUNNER_TEMP/original-android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
adb(){ timeout --kill-after=5s 45s "$SDK/platform-tools/adb" "$@"; }
test -e /dev/kvm
sudo chmod a+rw /dev/kvm
"$M" --sdk_root="$SDK" 'emulator' 'platform-tools' 'build-tools;35.0.0' 'system-images;android-30;google_apis;x86_64'
printf 'no\n' | timeout 90 "$A" create avd --force --name eliteoriginal --path "$ANDROID_AVD_HOME/eliteoriginal.avd" --package 'system-images;android-30;google_apis;x86_64'
test -f "$ANDROID_AVD_HOME/eliteoriginal.ini"
emulator -list-avds | grep -Fx eliteoriginal
emulator -avd eliteoriginal -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data > "$E/emulator.log" 2>&1 &
EMU=$!
cleanup(){ timeout --kill-after=2s 12s "$SDK/platform-tools/adb" logcat -d -t 1500 > "$E/logcat.txt" 2>/dev/null || true; kill "$EMU" 2>/dev/null || true; }
trap cleanup EXIT
timeout 10 "$SDK/platform-tools/adb" start-server
for n in $(seq 1 100);do
 kill -0 "$EMU" 2>/dev/null || { cat "$E/emulator.log";exit 1; }
 if [[ "$(timeout --kill-after=2s 4s "$SDK/platform-tools/adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]];then break;fi
 sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
adb shell getprop ro.product.cpu.abilist | tee "$E/abis.txt"
grep -Eq 'arm64-v8a|armeabi-v7a' "$E/abis.txt"
adb root
timeout --kill-after=5s 45s "$SDK/platform-tools/adb" wait-for-device
[[ "$(adb shell id -u | tr -d '\r')" == 0 ]]
adb shell input keyevent 82
mapfile -t apks < <(find "$RUNNER_TEMP/candidate" -name app-release-unsigned.apk)
test "${#apks[@]}" -eq 1
# Generated ephemeral key for this disposable emulator only, never the commercial signing key.
keytool -genkeypair -keystore "$RUNNER_TEMP/original-test.jks" -storepass android -keypass android -alias testonly -dname 'CN=Disposable Original Player Test' -keyalg RSA -validity 1
TOOLS="$SDK/build-tools/35.0.0"
"$TOOLS/zipalign" -f 4 "${apks[0]}" "$RUNNER_TEMP/original-aligned.apk"
"$TOOLS/apksigner" sign --ks "$RUNNER_TEMP/original-test.jks" --ks-key-alias testonly --ks-pass pass:android --out "$RUNNER_TEMP/original-test.apk" "$RUNNER_TEMP/original-aligned.apk"
"$TOOLS/apksigner" verify "$RUNNER_TEMP/original-test.apk"
adb install "$RUNNER_TEMP/original-test.apk"
# Root on this disposable emulator may launch the non-exported experimental Activity.
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true | tee "$E/start.txt"
grep -F 'Status: ok' "$E/start.txt"
complete(){
 local label="$1" run="$2" kind="${3:-Playback}" pics="${4:-4}" frames="${5:-38400}" geometry="${6:-}"
 local attempts=12
 if [[ "$label" == fullhd-b-* ]];then attempts=28;fi
 for n in $(seq 1 "$attempts");do
  adb shell uiautomator dump /sdcard/original.xml >/dev/null 2>&1 || true
  adb pull /sdcard/original.xml "$E/$label.xml" >/dev/null 2>&1 || true
  if grep -Fq "$kind complete • $pics pictures • $frames audio frames • Run $run" "$E/$label.xml";then break;fi
  sleep 1
 done
 grep -Fq "$kind complete • $pics pictures • $frames audio frames • Run $run" "$E/$label.xml"
 if [[ -n "$geometry" ]];then grep -Fq "• $geometry •" "$E/$label.xml";fi
 # Verify every actual readback bitmap in the moving demo, not just the count.
 case "$label" in
  moving-8|moving-8-replay|moving-hls-8|moving-hls-8-replay) expected=943992115f2d1a2167096c4153ae74d2f1b5acf7032acb4e58c7a41a1b57a4b5 ;;
  moving-10|moving-10-replay|moving-hls-10|moving-hls-10-replay) expected=83333bce53cc5aed9292f6225b59ea227c9d961086cb8465f2b394151a7d6a99 ;;
  multiref-8|multiref-8-replay|multiref-hls-8|multiref-hls-8-replay) expected=64405c65626eb5547ab74017c4b2088c39332d06af71e8ddcb2d7ac55e9164ba ;;
  multiref-10|multiref-10-replay|multiref-hls-10|multiref-hls-10-replay) expected=2410ba54292bbc0e709980ebb69147e7abd48687e845e70e776bec611ebd0c5a ;;
  weighted-8|weighted-8-replay|weighted-hls-8|weighted-hls-8-replay) expected=fddb71f8832a24ca8f25d08844c36904de78bbe1d41f85196cae20bff76dacc6 ;;
  weighted-10|weighted-10-replay|weighted-hls-10|weighted-hls-10-replay) expected=aaeb460ab7a139589366fe7f04273bf664f0f9a7e72b469ca20d6f18bec09bb7 ;;
  temporal-8|temporal-8-replay|temporal-hls-8|temporal-hls-8-replay) expected=eb24b389dcf48361d0816fbe42957001720eecaa6ea1ad794b65dd7530da4438 ;;
  temporal-10|temporal-10-replay|temporal-hls-10|temporal-hls-10-replay) expected=c24b293b56434db37c5ec756be88188d14cbae5ce1172be237e2787f184699de ;;
  combined-8|combined-8-replay|combined-hls-8|combined-hls-8-replay) expected=0911e6bcc499196e20063b68ed9f38b9d037d50a229f1676f9ac74a075e21372 ;;
  combined-10|combined-10-replay|combined-hls-10|combined-hls-10-replay) expected=8c8a7363c00335754203955ff0bb404e649eb0989e4aaf695781d3475b6842f8 ;;
  temporal-layers-mkv-8|temporal-layers-mkv-8-replay|temporal-layers-hls-8|temporal-layers-hls-8-replay) expected=b41133268495c81d3f324eed3814f1fe1d9dbd56d7b410b47090f93f8752d4c6 ;;
  temporal-layers-mkv-10|temporal-layers-mkv-10-replay|temporal-layers-hls-10|temporal-layers-hls-10-replay) expected=3e745e2bd97ede87ab547804d4498ae34fdd82d106fbf5f6702a439ee33eed90 ;;
  wavefront-mkv-8|wavefront-mkv-8-replay|wavefront-hls-8|wavefront-hls-8-replay|native-wavefront-mkv-8|native-wavefront-mkv-8-replay|native-wavefront-hls-8|native-wavefront-hls-8-replay) expected=c3c2098a3eef839b456dc02c0f7f58e02671696396c22c671ec27a00a243041c ;;
  wavefront-mkv-10|wavefront-mkv-10-replay|wavefront-hls-10|wavefront-hls-10-replay|native-wavefront-mkv-10|native-wavefront-mkv-10-replay|native-wavefront-hls-10|native-wavefront-hls-10-replay) expected=aa939e62d1349e3403ba3e19d41a0cf4506cc382977702ba164581e3b529e14e ;;
  fullhd-b-mkv-8|fullhd-b-mkv-8-replay|fullhd-b-hls-8|fullhd-b-hls-8-replay) expected=006512784b228227b4f0453f27847a0ea20c43eece1e147df9dc6b96fc60a2a3 ;;
  fullhd-b-mkv-10|fullhd-b-mkv-10-replay|fullhd-b-hls-10|fullhd-b-hls-10-replay) expected=96e0aadeb86de687ad2330694162b13132af135708a5da610f7b396a57b9ae13 ;;
  poc-wrap-mkv-8|poc-wrap-mkv-8-replay|poc-wrap-hls-8|poc-wrap-hls-8-replay) expected=5b588f29ea43f9646db6cd07f65f4e122f65896c5a2b3ab155d972da70296926 ;;
  poc-wrap-mkv-10|poc-wrap-mkv-10-replay|poc-wrap-hls-10|poc-wrap-hls-10-replay) expected=57383a80288136e7bdab7818564454e8b56e0f6dff20200b575714bded7964d7 ;;
  b-reorder-mkv-8|b-reorder-mkv-8-replay) expected=9f2acedc5f65a0cfccdb53a00b6b081a0a00107d5b88eddb7013947777f1cb43 ;;
  b-reorder-mkv-10|b-reorder-mkv-10-replay) expected=79d002597471ef4634d4bd8dbf9b2cf64cdcc74997e8ac57fc7f3d6ee0a5ec07 ;;
  b-reorder-hls-8|b-reorder-hls-8-replay) expected=63ad4741b1ca3ab9664a504b151dc0745f69a2cf03beedb0231e0095754d113b ;;
  b-reorder-hls-10|b-reorder-hls-10-replay) expected=770d080601a4ff01af47613a80cb76b6dcacd4e4867467df2066638466a48a52 ;;
  *) expected="" ;;
 esac
 if [[ -n "$expected" ]];then grep -Fq "Bitmap SHA256 $expected" "$E/$label.xml";echo "Ordered actual bitmap readback matches independent reference: $label $expected";fi
 adb exec-out screencap -p > "$E/$label.png"
 adb exec-out screencap > "$E/$label.raw"
 python3 - "$E/$label.raw" "$E/$label.xml" "$geometry" <<'PY'
import struct,sys,re,xml.etree.ElementTree as ET
x=open(sys.argv[1],'rb').read()
w,h,fmt=struct.unpack_from('<III',x)
assert w>0 and h>0 and fmt in (1,2), (w,h,fmt)
offset=len(x)-w*h*4
assert offset in (12,16), offset
# For 1080p, sample only letterboxed image pixels, including the small
# original moving checker near the upper-left, not text or buttons.
colors=set()
if sys.argv[3]:
 iw,ih=map(int,sys.argv[3].split('x'))
 for node in ET.parse(sys.argv[2]).iter('node'):
  if node.get('class')=='android.widget.ImageView':
   l,t,r,b=map(int,re.findall(r'\d+',node.get('bounds')));break
 else:raise AssertionError('ImageView missing')
 scale=min((r-l)/iw,(b-t)/ih)
 width=int(iw*scale);height=int(ih*scale);x0=l+(r-l-width)//2;y0=t+(b-t-height)//2
 for y in range(y0+2,y0+height-2,2):
  for col in range(x0+2,x0+width-2,2):
   i=offset+(y*w+col)*4;colors.add(x[i:i+3])
else:
 for y in range(h*40//100,h*60//100,5):
  for x0 in range(w*40//100,w*60//100,5):
   i=offset+(y*w+x0)*4;colors.add(x[i:i+3])
assert len(colors)>10,len(colors)
print('Rendered image has',len(colors),'distinct colors')
PY
 rm -f "$E/$label.raw"
}
 # Tap the actual UI restart control from its measured accessibility bounds.
restart(){
 local label="$1" X Y
 read -r X Y < <(python3 - "$E/$label.xml" <<'PY2'
import re,sys,xml.etree.ElementTree as ET
for node in ET.parse(sys.argv[1]).iter('node'):
 if (node.get('text') or '').casefold()=='restart':
  x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
  print((x1+x2)//2,(y1+y2)//2);break
else:raise SystemExit('Restart button missing')
PY2
 )
 adb shell input tap "$X" "$Y"
 sleep 2
}
if [[ "${ELITE_ORIGINAL_FOCUS:-0}" != 1 ]]; then
complete first 1
restart first
complete replay 2
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true | tee "$E/start-hls.txt"
grep -F 'Status: ok' "$E/start-hls.txt"
complete hls 1 'Live demo' 8 77824
restart hls
complete hls-replay 2 'Live demo' 8 77824
# Increase the disposable device viewport and test actual full-HD bitmap geometry.
adb shell am force-stop com.freeview.tv
adb shell wm size 1080x1920
adb shell wm density 320
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ez original_fullhd_demo true | tee "$E/start-fullhd.txt"
grep -F 'Status: ok' "$E/start-fullhd.txt"
complete fullhd 1 Playback 4 38400 1920x1080
restart fullhd
complete fullhd-replay 2 Playback 4 38400 1920x1080
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ez original_fullhd_demo true | tee "$E/start-fullhd-hls.txt"
grep -F 'Status: ok' "$E/start-fullhd-hls.txt"
complete fullhd-hls 1 'Live demo' 4 39936 1920x1080
restart fullhd-hls
complete fullhd-hls-replay 2 'Live demo' 4 39936 1920x1080
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ez original_fullhd_demo true --ez original_multigop_demo true | tee "$E/start-fullhd-multigop.txt"
grep -F 'Status: ok' "$E/start-fullhd-multigop.txt"
complete fullhd-multigop 1 'Live demo' 4 39936 1920x1080
restart fullhd-multigop
complete fullhd-multigop-replay 2 'Live demo' 4 39936 1920x1080
# Main8 and Main10 files with actual NxN, 4x4 luma and shared chroma.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" | tee "$E/start-complex-$depth.txt"
 grep -F 'Status: ok' "$E/start-complex-$depth.txt"
 complete "complex-$depth" 1 Playback 3 28800 64x64
 restart "complex-$depth"
 complete "complex-$depth-replay" 2 Playback 3 28800 64x64
done
# Actual complex Main/Main10 HLS uses only pinned bundled TS and original silent-AAC path.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" | tee "$E/start-complex-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-complex-hls-$depth.txt"
 complete "complex-hls-$depth" 1 'Live demo' 3 30720 64x64
 restart "complex-hls-$depth"
 complete "complex-hls-$depth-replay" 2 'Live demo' 3 30720 64x64
done
# Moving original P pictures with NxN prediction, not the prior static complex demo.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true | tee "$E/start-moving-$depth.txt"
 grep -F 'Status: ok' "$E/start-moving-$depth.txt"
 complete "moving-$depth" 1 Playback 3 28800 64x64
 restart "moving-$depth"
 complete "moving-$depth-replay" 2 Playback 3 28800 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true | tee "$E/start-moving-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-moving-hls-$depth.txt"
 complete "moving-hls-$depth" 1 'Live demo' 3 30720 64x64
 restart "moving-hls-$depth"
 complete "moving-hls-$depth-replay" 2 'Live demo' 3 30720 64x64
done
# Six-frame moving P with actual secondary-reference selection.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true | tee "$E/start-multiref-$depth.txt"
 grep -F 'Status: ok' "$E/start-multiref-$depth.txt"
 complete "multiref-$depth" 1 Playback 6 57600 64x64
 restart "multiref-$depth"
 complete "multiref-$depth-replay" 2 Playback 6 57600 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true | tee "$E/start-multiref-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-multiref-hls-$depth.txt"
 complete "multiref-hls-$depth" 1 'Live demo' 6 59392 64x64
 restart "multiref-hls-$depth"
 complete "multiref-hls-$depth-replay" 2 'Live demo' 6 59392 64x64
done
# Six-frame nonidentity weighted moving P, with actual secondary-reference selection.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_weighted_demo true | tee "$E/start-weighted-$depth.txt"
 grep -F 'Status: ok' "$E/start-weighted-$depth.txt"
 complete "weighted-$depth" 1 Playback 6 57600 64x64
 restart "weighted-$depth"
 complete "weighted-$depth-replay" 2 Playback 6 57600 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_weighted_demo true | tee "$E/start-weighted-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-weighted-hls-$depth.txt"
 complete "weighted-hls-$depth" 1 'Live demo' 6 59392 64x64
 restart "weighted-hls-$depth"
 complete "weighted-hls-$depth-replay" 2 'Live demo' 6 59392 64x64
done
# Six-frame moving P with actual temporal merge and temporal AMVP.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_temporal_demo true | tee "$E/start-temporal-$depth.txt"
 grep -F 'Status: ok' "$E/start-temporal-$depth.txt"
 complete "temporal-$depth" 1 Playback 6 57600 64x64
 restart "temporal-$depth"
 complete "temporal-$depth-replay" 2 Playback 6 57600 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_temporal_demo true | tee "$E/start-temporal-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-temporal-hls-$depth.txt"
 complete "temporal-hls-$depth" 1 'Live demo' 6 59392 64x64
 restart "temporal-hls-$depth"
 complete "temporal-hls-$depth-replay" 2 'Live demo' 6 59392 64x64
done
# Six-frame combined temporal/weighted/AMP/deblock/SAO P.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_combined_demo true | tee "$E/start-combined-$depth.txt"
 grep -F 'Status: ok' "$E/start-combined-$depth.txt"
 complete "combined-$depth" 1 Playback 6 57600 64x64
 restart "combined-$depth"
 complete "combined-$depth-replay" 2 Playback 6 57600 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_combined_demo true | tee "$E/start-combined-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-combined-hls-$depth.txt"
 complete "combined-hls-$depth" 1 'Live demo' 6 59392 64x64
 restart "combined-hls-$depth"
 complete "combined-hls-$depth-replay" 2 'Live demo' 6 59392 64x64
done
# Nine-frame filtered/reordered B pyramid HLS.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_b_reorder_demo true | tee "$E/start-b-reorder-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-b-reorder-hls-$depth.txt"
 complete "b-reorder-hls-$depth" 1 'Live demo' 9 88064 64x64
 restart "b-reorder-hls-$depth"
 complete "b-reorder-hls-$depth-replay" 2 'Live demo' 9 88064 64x64
done
# Eighteen-frame two-GOP filtered/reordered B pyramid finite MKV.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_b_reorder_demo true | tee "$E/start-b-reorder-mkv-$depth.txt"
 grep -F 'Status: ok' "$E/start-b-reorder-mkv-$depth.txt"
 complete "b-reorder-mkv-$depth" 1 Playback 18 172800 64x64
 restart "b-reorder-mkv-$depth"
 complete "b-reorder-mkv-$depth-replay" 2 Playback 18 172800 64x64
done
# Actual 23-frame POC wrap with duplicate matching headers and original audio.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_b_reorder_demo true --ez original_poc_wrap_demo true | tee "$E/start-poc-wrap-mkv-$depth.txt"
 grep -F 'Status: ok' "$E/start-poc-wrap-mkv-$depth.txt"
 complete "poc-wrap-mkv-$depth" 1 Playback 23 220800 64x64
 restart "poc-wrap-mkv-$depth"
 complete "poc-wrap-mkv-$depth-replay" 2 Playback 23 220800 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_b_reorder_demo true --ez original_poc_wrap_demo true | tee "$E/start-poc-wrap-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-poc-wrap-hls-$depth.txt"
 complete "poc-wrap-hls-$depth" 1 'Live demo' 23 222208 64x64
 restart "poc-wrap-hls-$depth"
 complete "poc-wrap-hls-$depth-replay" 2 'Live demo' 23 222208 64x64
done
# Four actual full-HD B frames per depth with exact wide Bitmap readback.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ez original_fullhd_demo true --ei original_fullhd_b_depth "$depth" | tee "$E/start-fullhd-b-mkv-$depth.txt"
 grep -F 'Status: ok' "$E/start-fullhd-b-mkv-$depth.txt"
 complete "fullhd-b-mkv-$depth" 1 Playback 4 38400 1920x1080
 restart "fullhd-b-mkv-$depth"
 complete "fullhd-b-mkv-$depth-replay" 2 Playback 4 38400 1920x1080
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ez original_fullhd_demo true --ei original_fullhd_b_depth "$depth" | tee "$E/start-fullhd-b-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-fullhd-b-hls-$depth.txt"
 complete "fullhd-b-hls-$depth" 1 'Live demo' 4 39936 1920x1080
 restart "fullhd-b-hls-$depth"
 complete "fullhd-b-hls-$depth-replay" 2 'Live demo' 4 39936 1920x1080
done
# Private actual adaptive WPP finite and HLS, each with five ordered frames.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_wavefront_depth "$depth" | tee "$E/start-wavefront-mkv-$depth.txt"
 grep -F 'Status: ok' "$E/start-wavefront-mkv-$depth.txt"
 complete "wavefront-mkv-$depth" 1 Playback 5 48000 256x192
 restart "wavefront-mkv-$depth"
 complete "wavefront-mkv-$depth-replay" 2 Playback 5 48000 256x192
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_wavefront_depth "$depth" | tee "$E/start-wavefront-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-wavefront-hls-$depth.txt"
 complete "wavefront-hls-$depth" 1 'Live demo' 5 49152 256x192
 restart "wavefront-hls-$depth"
 complete "wavefront-hls-$depth-replay" 2 'Live demo' 5 49152 256x192
done
# Actual two temporal sublayers (TSA_N non-reference B), private finite/HLS first/replay.
for depth in 8 10; do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_b_reorder_demo true --ez original_temporal_layers_demo true | tee "$E/start-temporal-layers-mkv-$depth.txt"
 grep -F 'Status: ok' "$E/start-temporal-layers-mkv-$depth.txt"
 complete "temporal-layers-mkv-$depth" 1 Playback 9 86400 64x64
 restart "temporal-layers-mkv-$depth"
 complete "temporal-layers-mkv-$depth-replay" 2 Playback 9 86400 64x64
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_complex_demo "$depth" --ez original_moving_demo true --ez original_multiref_demo true --ez original_b_reorder_demo true --ez original_temporal_layers_demo true | tee "$E/start-temporal-layers-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-temporal-layers-hls-$depth.txt"
 complete "temporal-layers-hls-$depth" 1 'Live demo' 9 88064 64x64
 restart "temporal-layers-hls-$depth"
 complete "temporal-layers-hls-$depth-replay" 2 'Live demo' 9 88064 64x64
done
else
 adb shell am force-stop com.freeview.tv
 adb shell wm size 640x1280
 adb shell wm density 240
fi
# Actual private 5.1 FLAC downmixed to stereo AudioTrack.
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_flac_downmix true --ez original_native_math true --ez original_native_flac true | tee "$E/start-surround-downmix.txt"
grep -F 'Status: ok' "$E/start-surround-downmix.txt"
complete "surround-downmix" 1 Playback 4 38400 64x64
grep -Fq 'Stereo downmix' "$E/surround-downmix.xml"
grep -Eq '[1-9][0-9]* native FLAC frames' "$E/surround-downmix.xml"
restart "surround-downmix"
complete "surround-downmix-replay" 2 Playback 4 38400 64x64
grep -Fq 'Stereo downmix' "$E/surround-downmix-replay.xml"
grep -Eq '[1-9][0-9]* native FLAC frames' "$E/surround-downmix-replay.xml"
# Native FLAC 5.1 sink with explicit permitted stereo fallback.
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_flac_surround true --ez original_flac_downmix true --ez original_native_math true --ez original_native_flac true | tee "$E/start-surround-prefer-native.txt"
grep -F 'Status: ok' "$E/start-surround-prefer-native.txt"
complete "surround-prefer-native" 1 Playback 4 38400 64x64
grep -Eq '5\.1 sink|Stereo downmix' "$E/surround-prefer-native.xml"
grep -Eq '[1-9][0-9]* native FLAC frames' "$E/surround-prefer-native.xml"
restart "surround-prefer-native"
complete "surround-prefer-native-replay" 2 Playback 4 38400 64x64
grep -Eq '5\.1 sink|Stereo downmix' "$E/surround-prefer-native-replay.xml"
grep -Eq '[1-9][0-9]* native FLAC frames' "$E/surround-prefer-native-replay.xml"
echo 'Explicit FLAC stereo fallback and preferred 5.1 sink first/replay passed; actual selected sink labeled in evidence; no provider or realtime acceptance.'
# Explicit WAVE speaker-mask 0x3f known PCM 5.1 sink and authorized fallback.
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_pcm_surround_demo true --ez original_flac_downmix true --ez original_native_math true --ez original_native_audio true | tee "$E/start-pcm-surround-downmix.txt"
grep -F 'Status: ok' "$E/start-pcm-surround-downmix.txt"
complete "pcm-surround-downmix" 1 Playback 4 38400 64x64
grep -Fq 'Stereo downmix' "$E/pcm-surround-downmix.xml"
grep -Eq '[1-9][0-9]* native PCM blocks' "$E/pcm-surround-downmix.xml"
restart "pcm-surround-downmix"
complete "pcm-surround-downmix-replay" 2 Playback 4 38400 64x64
grep -Fq 'Stereo downmix' "$E/pcm-surround-downmix-replay.xml"
grep -Eq '[1-9][0-9]* native PCM blocks' "$E/pcm-surround-downmix-replay.xml"
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_pcm_surround_demo true --ez original_flac_surround true --ez original_flac_downmix true --ez original_native_math true --ez original_native_audio true | tee "$E/start-pcm-surround-prefer-native.txt"
grep -F 'Status: ok' "$E/start-pcm-surround-prefer-native.txt"
complete "pcm-surround-prefer-native" 1 Playback 4 38400 64x64
grep -Eq '5\.1 sink|Stereo downmix' "$E/pcm-surround-prefer-native.xml"
grep -Eq '[1-9][0-9]* native PCM blocks' "$E/pcm-surround-prefer-native.xml"
restart "pcm-surround-prefer-native"
complete "pcm-surround-prefer-native-replay" 2 Playback 4 38400 64x64
grep -Eq '5\.1 sink|Stereo downmix' "$E/pcm-surround-prefer-native-replay.xml"
grep -Eq '[1-9][0-9]* native PCM blocks' "$E/pcm-surround-prefer-native-replay.xml"
# Explicit native transform route. No native selection for any other activity.
for depth in 8 10;do
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hevc_trial true --ei original_wavefront_depth "$depth" --ez original_native_math true --ez original_native_color true --ez original_native_sao true --ez original_native_intra true --ez original_native_motion true --ez original_native_demux true --ez original_native_flac true | tee "$E/start-native-wavefront-mkv-$depth.txt"
 grep -F 'Status: ok' "$E/start-native-wavefront-mkv-$depth.txt"
 complete "native-wavefront-mkv-$depth" 1 Playback 5 48000 256x192
 grep -Eq 'Native math [1-9][0-9]* transforms • [1-9][0-9]* native color frames • [1-9][0-9]* native SAO planes • [1-9][0-9]* native intra blocks • [1-9][0-9]* native motion blocks • [1-9][0-9]* native Matroska indexes • [1-9][0-9]* native FLAC frames' "$E/native-wavefront-mkv-$depth.xml"
 restart "native-wavefront-mkv-$depth"
 complete "native-wavefront-mkv-$depth-replay" 2 Playback 5 48000 256x192
 grep -Eq 'Native math [1-9][0-9]* transforms • [1-9][0-9]* native color frames • [1-9][0-9]* native SAO planes • [1-9][0-9]* native intra blocks • [1-9][0-9]* native motion blocks • [1-9][0-9]* native Matroska indexes • [1-9][0-9]* native FLAC frames' "$E/native-wavefront-mkv-$depth-replay.xml"
 adb shell am force-stop com.freeview.tv
 adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true --ei original_wavefront_depth "$depth" --ez original_native_math true --ez original_native_color true --ez original_native_sao true --ez original_native_intra true --ez original_native_motion true --ez original_native_ts true | tee "$E/start-native-wavefront-hls-$depth.txt"
 grep -F 'Status: ok' "$E/start-native-wavefront-hls-$depth.txt"
 complete "native-wavefront-hls-$depth" 1 'Live demo' 5 49152 256x192
 grep -Eq 'Native math [1-9][0-9]* transforms • [1-9][0-9]* native color frames • [1-9][0-9]* native SAO planes • [1-9][0-9]* native intra blocks • [1-9][0-9]* native motion blocks • [1-9][0-9]* native TS segments' "$E/native-wavefront-hls-$depth.xml"
 restart "native-wavefront-hls-$depth"
 complete "native-wavefront-hls-$depth-replay" 2 'Live demo' 5 49152 256x192
 grep -Eq 'Native math [1-9][0-9]* transforms • [1-9][0-9]* native color frames • [1-9][0-9]* native SAO planes • [1-9][0-9]* native intra blocks • [1-9][0-9]* native motion blocks • [1-9][0-9]* native TS segments' "$E/native-wavefront-hls-$depth-replay.xml"
done
echo 'Native transform and separately opted-in color/SAO/intra/motion kernels actually invoked, exact displayed independent bitmap digests and audio-frame counts verified on private Main/Main10 MKV/HLS first/replays.'
