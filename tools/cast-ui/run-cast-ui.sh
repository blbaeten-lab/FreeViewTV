#!/usr/bin/env bash
set -euo pipefail
E="$RUNNER_TEMP/movie-credits-ui-evidence";mkdir -p "$E"
exec > >(tee "$E/device.txt") 2>&1
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
M="$SDK/cmdline-tools/latest/bin/sdkmanager";if [[ ! -x "$M" ]];then M=$(find "$SDK/cmdline-tools" -type f -name sdkmanager | sort -V | tail -1);fi
A="$(dirname "$M")/avdmanager"
export PATH="$SDK/platform-tools:$SDK/emulator:$PATH"
export ANDROID_USER_HOME="$RUNNER_TEMP/movie-credits-ui-user" ANDROID_EMULATOR_HOME="$RUNNER_TEMP/movie-credits-ui-user" ANDROID_AVD_HOME="$RUNNER_TEMP/movie-credits-ui-user/avd"
mkdir -p "$ANDROID_AVD_HOME";test -e /dev/kvm;sudo chmod a+rw /dev/kvm
"$M" --sdk_root="$SDK" 'emulator' 'platform-tools' 'build-tools;35.0.0' 'system-images;android-30;google_apis;x86_64'
printf 'no\n' | timeout 90 "$A" create avd --force --name castproof --path "$ANDROID_AVD_HOME/castproof.avd" --package 'system-images;android-30;google_apis;x86_64'
emulator -avd castproof -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data >"$E/emulator.log" 2>&1 &
EMU=$!
cleanup(){ timeout 15 adb logcat -d -s EliteProof:I EliteRecovery:I AndroidRuntime:E TestRunner:I >"$E/test-logcat.txt" 2>/dev/null || true; timeout 15 adb logcat -d -t 2000 >"$E/logcat.txt" 2>/dev/null || true; kill "$EMU" 2>/dev/null || true; }
trap cleanup EXIT
adb start-server
for n in $(seq 1 100);do
 kill -0 "$EMU" 2>/dev/null || { cat "$E/emulator.log";exit 1; }
 [[ "$(timeout 4 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]] && break
 sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
# Set landscape TV-like dimensions; this remains an Android emulator, not Fire TV.
adb shell wm size 1280x720;adb shell wm density 160;adb shell settings put system accelerometer_rotation 0;adb shell input keyevent 82
SOURCE="$RUNNER_TEMP/movie-credits-ui-source"
adb install "$SOURCE/app/build/outputs/apk/debug/app-debug.apk"
adb install "$SOURCE/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
timeout 240 adb shell am instrument -w -r -e class com.freeview.tv.MovieCredits4367Instrumentation com.freeview.tv.test/androidx.test.runner.AndroidJUnitRunner | tee "$E/instrumentation.txt"
grep -F 'OK (1 test)' "$E/instrumentation.txt"
echo 'Actual disposable Android movie detail displayed synthetic cast/director and synopsis; missing credits hidden. No provider or physical Fire TV claim.'
