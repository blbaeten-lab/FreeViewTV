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
 local label="$1" run="$2" kind="${3:-Playback}" pics="${4:-4}" frames="${5:-38400}"
 for n in $(seq 1 12);do
  adb shell uiautomator dump /sdcard/original.xml >/dev/null 2>&1 || true
  adb pull /sdcard/original.xml "$E/$label.xml" >/dev/null 2>&1 || true
  if grep -Fq "$kind complete • $pics pictures • $frames audio frames • Run $run" "$E/$label.xml";then break;fi
  sleep 1
 done
 grep -Fq "$kind complete • $pics pictures • $frames audio frames • Run $run" "$E/$label.xml"
 adb exec-out screencap -p > "$E/$label.png"
 adb exec-out screencap > "$E/$label.raw"
 python3 - "$E/$label.raw" <<'PY'
import struct,sys
x=open(sys.argv[1],'rb').read()
w,h,fmt=struct.unpack_from('<III',x)
assert w>0 and h>0 and fmt in (1,2), (w,h,fmt)
offset=len(x)-w*h*4
assert offset in (12,16), offset
# Center of full-screen ImageView, away from text/button controls.
colors=set()
for y in range(h*40//100,h*60//100,5):
 for x0 in range(w*40//100,w*60//100,5):
  i=offset+(y*w+x0)*4
  colors.add(x[i:i+3])
assert len(colors)>10, len(colors)
print('Rendered center has',len(colors),'distinct colors')
PY
 rm -f "$E/$label.raw"
}
complete first 1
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
restart first
complete replay 2
adb shell am force-stop com.freeview.tv
adb shell am start -W -n com.freeview.tv/.proprietary.OriginalOutputActivity --ez original_hls_demo true | tee "$E/start-hls.txt"
grep -F 'Status: ok' "$E/start-hls.txt"
complete hls 1 'Live demo' 8 77824
restart hls
complete hls-replay 2 'Live demo' 8 77824
echo 'Exact R89 Android original finite HEVC/FLAC and pinned synthetic HLS HEVC/AAC demo render and audio head counts passed, including replay; no physical device or provider acceptance.'
