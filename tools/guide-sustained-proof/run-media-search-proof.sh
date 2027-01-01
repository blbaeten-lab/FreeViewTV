#!/usr/bin/env bash
set -euo pipefail
E="$RUNNER_TEMP/guide-sustained-proof-evidence";mkdir -p "$E"
exec > >(tee "$E/device.txt") 2>&1
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
M="$SDK/cmdline-tools/latest/bin/sdkmanager";if [[ ! -x "$M" ]];then M=$(find "$SDK/cmdline-tools" -type f -name sdkmanager | sort -V | tail -1);fi
A="$(dirname "$M")/avdmanager"
export PATH="$SDK/platform-tools:$SDK/emulator:$PATH"
export ANDROID_USER_HOME="$RUNNER_TEMP/guide-sustained-proof-user" ANDROID_EMULATOR_HOME="$RUNNER_TEMP/guide-sustained-proof-user" ANDROID_AVD_HOME="$RUNNER_TEMP/guide-sustained-proof-user/avd"
mkdir -p "$ANDROID_AVD_HOME";test -e /dev/kvm;sudo chmod a+rw /dev/kvm
"$M" --sdk_root="$SDK" 'emulator' 'platform-tools' 'build-tools;35.0.0' 'system-images;android-30;google_apis;x86_64'
printf 'no\n' | timeout 90 "$A" create avd --force --name guidesustainedproof --path "$ANDROID_AVD_HOME/guidesustainedproof.avd" --package 'system-images;android-30;google_apis;x86_64'
emulator -avd guidesustainedproof -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data >"$E/emulator.log" 2>&1 &
EMU=$!
LOGCAT_PID="" APP_LOG_PID=""
cleanup(){
 timeout 15 adb logcat -d -s EliteProof:I EliteRecovery:I ExoPlayerImplInternal:V ExoPlayerImpl:V AndroidRuntime:E TestRunner:I >"$E/test-logcat.txt" 2>/dev/null || true
 timeout 15 adb logcat -d -t 2000 >"$E/logcat-tail.txt" 2>/dev/null || true
 [[ -z "$LOGCAT_PID" ]] || kill "$LOGCAT_PID" 2>/dev/null || true
 [[ -z "$APP_LOG_PID" ]] || kill "$APP_LOG_PID" 2>/dev/null || true
 kill "$EMU" 2>/dev/null || true
}
trap cleanup EXIT
adb start-server
for n in $(seq 1 100);do
 kill -0 "$EMU" 2>/dev/null || { cat "$E/emulator.log";exit 1; }
 [[ "$(timeout 4 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]] && break
 sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
adb shell wm size 1280x720;adb shell wm density 160;adb shell settings put system accelerometer_rotation 0;adb shell input keyevent 82
SOURCE="$RUNNER_TEMP/guide-sustained-proof-source"
adb install "$SOURCE/app/build/outputs/apk/debug/app-debug.apk"
adb install "$SOURCE/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
# Capture stages and Media3 errors continuously instead of depending on the
# global ring tail, which previously lost the actual fault event.
adb logcat -c
adb logcat -v threadtime -s EliteProof:V EliteRecovery:V EliteTiming:V ExoPlayerImplInternal:V ExoPlayerImpl:V LoadTask:V AndroidRuntime:E TestRunner:I >"$E/continuous-filtered-logcat.txt" 2>&1 & LOGCAT_PID=$!
(
 for n in $(seq 1 80);do
  PID="$(adb shell pidof -s com.freeview.tv 2>/dev/null | tr -d '\r' || true)"
  if [[ "$PID" =~ ^[0-9]+$ ]];then adb logcat --pid="$PID" -v threadtime;exit;fi
  sleep 1
 done
) >"$E/continuous-app-logcat.txt" 2>&1 & APP_LOG_PID=$!
timeout 240 adb shell am instrument -w -r -e class com.freeview.tv.MediaSearch4369Instrumentation com.freeview.tv.test/androidx.test.runner.AndroidJUnitRunner | tee "$E/instrumentation.txt"
grep -F 'OK (1 test)' "$E/instrumentation.txt"
adb logcat -d -s EliteProof:I >"$E/stage-proof.txt"
grep -F 'PASS: native movie and TV series search survives detail and actual playback Back' "$E/stage-proof.txt"
echo 'Evidence only: exact 4369 application source, native Android emulator, movie and series search, actual playback, Back and retained search; no provider or physical Fire TV claim.'
