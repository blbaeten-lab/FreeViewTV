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
export ANDROID_USER_HOME="$RUNNER_TEMP/elite4369-user" ANDROID_EMULATOR_HOME="$RUNNER_TEMP/elite4369-user" ANDROID_AVD_HOME="$RUNNER_TEMP/elite4369-user/avd"
mkdir -p "$ANDROID_AVD_HOME"
test -e /dev/kvm || { echo 'KVM unavailable; exact APK emulator acceptance not established'; exit 1; }
sudo chmod a+rw /dev/kvm
"$M" --sdk_root="$SDK" 'emulator' 'platform-tools' 'system-images;android-30;google_apis;x86_64'
printf 'no\n' | timeout -k 5s 90s "$A" create avd --force --name elite4369 --path "$ANDROID_AVD_HOME/elite4369.avd" --package 'system-images;android-30;google_apis;x86_64'
test -f "$ANDROID_AVD_HOME/elite4369.ini"
emulator -list-avds | grep -Fx elite4369
adb start-server
emulator -avd elite4369 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data > "$E/emulator.log" 2>&1 &
EMU=$!
python3 "$GITHUB_WORKSPACE/tools/android4369-package/synthetic-art-server.py" > "$E/art-server.log" 2>&1 &
ART=$!
cleanup(){ timeout -k 3s 10s adb logcat -d -t 1500 > "$E/logcat.txt" 2>/dev/null || true; kill "$EMU" "$ART" 2>/dev/null || true; }
trap cleanup EXIT
echo 'Waiting for emulator transport'
for n in $(seq 1 60);do
 kill -0 "$EMU" 2>/dev/null || { tail -80 "$E/emulator.log"; exit 1; }
 if timeout -k 2s 5s adb devices | grep -Eq '^emulator-[0-9]+[[:space:]]+device';then break;fi
 sleep 2
done
timeout -k 3s 15s adb get-state | grep -Fx device
for n in $(seq 1 120);do
 [[ "$(timeout -k 2s 5s adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] && break
 sleep 2
done
[[ "$(timeout -k 2s 5s adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { echo 'Emulator boot failed';exit 1; }
adb shell getprop ro.product.cpu.abilist | tee "$E/abis.txt"
grep -Eq 'arm64-v8a|armeabi-v7a' "$E/abis.txt" || { echo 'Emulator has no ARM application support; do not claim exact package acceptance';exit 1; }
adb root
timeout -k 5s 45s adb wait-for-device
adb shell test "$(adb shell id -u | tr -d '\r')" = 0
adb shell input keyevent 82
cd "$RUNNER_TEMP/verified"
sha256sum -c EliteVision-4369.apk.sha256
echo "3179f4b7b8ad81fefafd8b336e75f5031bd7ed78d6f935c33e0d40657110a507  EliteVision-4368.apk" | sha256sum -c -
echo "Install exact stable APK 4368"
timeout -k 5s 120s adb install EliteVision-4368.apk
PKG=com.freeview.tv
DIR=/data/user/0/$PKG
start_app(){
 timeout -k 5s 30s adb shell am start -W -n "$PKG/.MainActivity" | tee "$E/start-$1.txt"
 grep -q 'Status: ok' "$E/start-$1.txt"
 sleep 5
 adb shell pidof "$PKG" | grep -Eq '[0-9]'
 adb exec-out screencap -p > "$E/screen-$1.png"
}
echo "Launch previous stable app"
start_app 4368-empty
adb shell am force-stop "$PKG"
mkdir -p "$RUNNER_TEMP/seed"
if adb shell test -f "$DIR/shared_prefs/MainActivity.xml";then adb pull "$DIR/shared_prefs/MainActivity.xml" "$RUNNER_TEMP/seed/original-prefs.xml";fi
python3 "$GITHUB_WORKSPACE/tools/android4369-package/seed-synthetic.py" "$RUNNER_TEMP/seed"
OWNER=$(adb shell stat -c '%u:%g' "$DIR" | tr -d '\r')
adb shell mkdir -p "$DIR/files" "$DIR/shared_prefs"
for f in xtream74-4368.sqlite synthetic-offline-marker.txt;do adb push "$RUNNER_TEMP/seed/$f" "$DIR/files/$f";adb shell chown "$OWNER" "$DIR/files/$f";done
adb push "$RUNNER_TEMP/seed/MainActivity.xml" "$DIR/shared_prefs/MainActivity.xml"
adb shell chown "$OWNER" "$DIR/shared_prefs/MainActivity.xml"
adb shell restorecon -R "$DIR/files" "$DIR/shared_prefs"
echo "Launch stable app with synthetic library"
start_app 4368-seeded
# Require successful migration to the application's real encrypted source envelope.
for n in $(seq 1 15);do
 if adb shell grep -q evvault1: "$DIR/shared_prefs/MainActivity.xml";then break;fi
 sleep 1
done
adb shell grep -q evvault1: "$DIR/shared_prefs/MainActivity.xml"
adb shell am force-stop "$PKG"
adb shell sha256sum "$DIR/files/xtream74-4368.sqlite" "$DIR/files/synthetic-offline-marker.txt" "$DIR/shared_prefs/MainActivity.xml" | tr -d '\r' > "$E/before.txt"
echo "Upgrade exact signed APK without uninstall"
timeout -k 5s 120s adb install -r EliteVision-4369.apk
adb shell sha256sum "$DIR/files/xtream74-4368.sqlite" "$DIR/files/synthetic-offline-marker.txt" "$DIR/shared_prefs/MainActivity.xml" | tr -d '\r' > "$E/after-install.txt"
cmp "$E/before.txt" "$E/after-install.txt"
echo "Exact encrypted playlist, database and offline marker hashes unchanged immediately after install"
adb shell dumpsys package "$PKG" > "$E/package-after.txt"
grep -q 'versionCode=4369' "$E/package-after.txt"
echo "Launch 4369 upgrade"
start_app 4369-upgraded
# Require successful UI navigation to the pre-existing synthetic movie title.
for n in $(seq 1 6);do
 timeout 20 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 timeout 20 adb pull /sdcard/elite-window.xml "$E/ui.xml" >/dev/null 2>&1 || true
 if timeout 10 python3 "$GITHUB_WORKSPACE/tools/android4369-package/tap-movies.py" "$E/ui.xml";then break;fi
 sleep 1
done
for n in $(seq 1 10);do
 timeout 20 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 timeout 20 adb pull /sdcard/elite-window.xml "$E/ui-after.xml" >/dev/null 2>&1 || true
 if grep -q 'Synthetic Poster Movie' "$E/ui-after.xml";then break;fi
 sleep 1
done
grep -q 'Synthetic Poster Movie' "$E/ui-after.xml"
adb exec-out screencap -p > "$E/screen-synthetic-movie.png"
# Open the actual preserved movie detail without starting playback.
timeout 10 python3 "$GITHUB_WORKSPACE/tools/android4369-package/tap-title.py" "$E/ui-after.xml"
for n in $(seq 1 10);do
 timeout 20 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 timeout 20 adb pull /sdcard/elite-window.xml "$E/ui-detail.xml" >/dev/null 2>&1 || true
 if grep -q 'Remove favorite' "$E/ui-detail.xml" && grep -q 'Resume movie' "$E/ui-detail.xml";then break;fi
 sleep 1
done
grep -q 'Remove favorite' "$E/ui-detail.xml"
grep -q 'Resume movie' "$E/ui-detail.xml"
adb exec-out screencap -p > "$E/screen-preserved-favorite-resume.png"
echo 'Exact 4368-to-4369 signed upgrade, encrypted playlist settings, SQLite/offline hashes, existing visible title, favorite and resume UI preserved.' 
