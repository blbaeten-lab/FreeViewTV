#!/usr/bin/env bash
set -euo pipefail
E="$RUNNER_TEMP/emulator-evidence"
mkdir -p "$E"
exec > >(tee "$E/upgrade.txt") 2>&1
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
M="$SDK/cmdline-tools/latest/bin/sdkmanager"
if [[ ! -x "$M" ]];then M=$(find "$SDK/cmdline-tools" -type f -name sdkmanager | sort -V | tail -1);fi
A="$(dirname "$M")/avdmanager"
export PATH="$SDK/platform-tools:$SDK/emulator:$PATH"
# Both Java avdmanager and native emulator must resolve the same explicit AVD home.
export ANDROID_USER_HOME="$RUNNER_TEMP/elite-android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
adb(){ timeout --kill-after=5s 45s "$SDK/platform-tools/adb" "$@"; }
test -e /dev/kvm || { echo 'KVM unavailable; exact APK emulator acceptance not established'; exit 1; }
sudo chmod a+rw /dev/kvm
"$M" --sdk_root="$SDK" 'emulator' 'platform-tools' 'system-images;android-30;google_apis;x86_64'
printf "no\n" | timeout 90 "$A" create avd --force --name elite4365 --path "$ANDROID_AVD_HOME/elite4365.avd" --package 'system-images;android-30;google_apis;x86_64'
test -f "$ANDROID_AVD_HOME/elite4365.ini"
test -f "$ANDROID_AVD_HOME/elite4365.avd/config.ini"
emulator -list-avds | tee "$E/avds.txt"
grep -Fxq elite4365 "$E/avds.txt"
emulator -avd elite4365 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data > "$E/emulator.log" 2>&1 &
EMU=$!
python3 "$GITHUB_WORKSPACE/tools/synthetic-art-server.py" > "$E/art-server.log" 2>&1 &
ART=$!
cleanup(){ timeout --kill-after=2s 12s "$SDK/platform-tools/adb" logcat -d -t 1500 > "$E/logcat.txt" 2>/dev/null || true; kill "$EMU" "$ART" 2>/dev/null || true; }
trap cleanup EXIT
# Poll the process as well as ADB, without blocking after emulator exits.
timeout 10 "$SDK/platform-tools/adb" start-server
for n in $(seq 1 100);do
 kill -0 "$EMU" 2>/dev/null || { echo 'Emulator process exited before boot';cat "$E/emulator.log";exit 1; }
 if [[ "$(timeout --kill-after=2s 4s "$SDK/platform-tools/adb" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]];then break;fi
 sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { echo 'Emulator boot failed';exit 1; }
adb shell getprop ro.product.cpu.abilist | tee "$E/abis.txt"
grep -Eq 'arm64-v8a|armeabi-v7a' "$E/abis.txt" || { echo 'Emulator has no ARM application support; do not claim exact package acceptance';exit 1; }
adb root
timeout --kill-after=5s 45s "$SDK/platform-tools/adb" wait-for-device
adb shell test "$(adb shell id -u | tr -d '\r')" = 0
adb shell input keyevent 82
cd "$RUNNER_TEMP/verified"
sha256sum -c EliteVision-4365.apk.sha256
echo "8afe679404045e455e85834f1cb66ba3ad7342fa3d3d7f8fbbea0478729990eb  EliteVision-4363.apk" | sha256sum -c -
adb install EliteVision-4363.apk
PKG=com.freeview.tv
DIR=/data/user/0/$PKG
start_app(){
 adb shell am start -W -n "$PKG/.MainActivity" | tee "$E/start-$1.txt"
 grep -q 'Status: ok' "$E/start-$1.txt"
 sleep 5
 adb shell pidof "$PKG" | grep -Eq '[0-9]'
 adb exec-out screencap -p > "$E/screen-$1.png"
}
start_app 4363-empty
adb shell am force-stop "$PKG"
mkdir -p "$RUNNER_TEMP/seed"
if adb shell test -f "$DIR/shared_prefs/MainActivity.xml";then adb pull "$DIR/shared_prefs/MainActivity.xml" "$RUNNER_TEMP/seed/original-prefs.xml";fi
python3 "$GITHUB_WORKSPACE/tools/seed-synthetic.py" "$RUNNER_TEMP/seed"
OWNER=$(adb shell stat -c '%u:%g' "$DIR" | tr -d '\r')
adb shell mkdir -p "$DIR/files" "$DIR/shared_prefs"
for f in xtream74-4365.sqlite synthetic-offline-marker.txt;do adb push "$RUNNER_TEMP/seed/$f" "$DIR/files/$f";adb shell chown "$OWNER" "$DIR/files/$f";done
adb push "$RUNNER_TEMP/seed/MainActivity.xml" "$DIR/shared_prefs/MainActivity.xml"
adb shell chown "$OWNER" "$DIR/shared_prefs/MainActivity.xml"
adb shell restorecon -R "$DIR/files" "$DIR/shared_prefs"
start_app 4363-seeded
# Require successful migration to the application's real encrypted source envelope.
for n in $(seq 1 15);do
 if adb shell grep -q evvault1: "$DIR/shared_prefs/MainActivity.xml";then break;fi
 sleep 1
done
adb shell grep -q evvault1: "$DIR/shared_prefs/MainActivity.xml"
adb shell am force-stop "$PKG"
adb shell sha256sum "$DIR/files/xtream74-4365.sqlite" "$DIR/files/synthetic-offline-marker.txt" "$DIR/shared_prefs/MainActivity.xml" | tr -d '\r' > "$E/before.txt"
adb install -r EliteVision-4365.apk
adb shell sha256sum "$DIR/files/xtream74-4365.sqlite" "$DIR/files/synthetic-offline-marker.txt" "$DIR/shared_prefs/MainActivity.xml" | tr -d '\r' > "$E/after-install.txt"
cmp "$E/before.txt" "$E/after-install.txt"
adb shell dumpsys package "$PKG" > "$E/package-after.txt"
grep -q 'versionCode=4365' "$E/package-after.txt"
start_app 4365-upgraded
# Require successful UI navigation to the pre-existing synthetic movie title.
for n in $(seq 1 15);do
 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 adb pull /sdcard/elite-window.xml "$E/ui.xml" >/dev/null 2>&1 || true
 if python3 "$GITHUB_WORKSPACE/tools/tap-movies.py" "$E/ui.xml";then break;fi
 sleep 1
done
for n in $(seq 1 25);do
 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 adb pull /sdcard/elite-window.xml "$E/ui-after.xml" >/dev/null 2>&1 || true
 if grep -q 'Synthetic Poster Movie' "$E/ui-after.xml";then break;fi
 sleep 1
done
grep -q 'Synthetic Poster Movie' "$E/ui-after.xml"
adb exec-out screencap -p > "$E/screen-synthetic-movie.png"
echo 'Exact 4363-to-4365 signed install, encrypted playlist settings and SQLite/offline hashes preserved, upgraded app launched and existing synthetic title visible.'
