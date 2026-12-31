#!/usr/bin/env bash
set -euo pipefail
E="$RUNNER_TEMP/emulator-evidence";mkdir -p "$E"
exec > >(tee "$E/upgrade.txt") 2>&1
SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
M="$SDK/cmdline-tools/latest/bin/sdkmanager";if [[ ! -x "$M" ]];then M=$(find "$SDK/cmdline-tools" -type f -name sdkmanager | sort -V | tail -1);fi
A="$(dirname "$M")/avdmanager"
export PATH="$SDK/platform-tools:$SDK/emulator:$PATH"
export ANDROID_USER_HOME="$RUNNER_TEMP/firestick-ui-user" ANDROID_EMULATOR_HOME="$RUNNER_TEMP/firestick-ui-user" ANDROID_AVD_HOME="$RUNNER_TEMP/firestick-ui-user/avd"
mkdir -p "$ANDROID_AVD_HOME";test -e /dev/kvm;sudo chmod a+rw /dev/kvm
"$M" --sdk_root="$SDK" 'emulator' 'platform-tools' 'build-tools;35.0.0' 'system-images;android-30;google_apis;x86_64'
printf 'no\n' | timeout 90 "$A" create avd --force --name firestickproof --path "$ANDROID_AVD_HOME/firestickproof.avd" --package 'system-images;android-30;google_apis;x86_64'
test -s "$ANDROID_AVD_HOME/firestickproof.ini"
emulator -list-avds | tee "$E/avds.txt"
grep -Fx firestickproof "$E/avds.txt"
emulator -avd firestickproof -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot -wipe-data >"$E/emulator.log" 2>&1 &
EMU=$!
cleanup(){ timeout 15 adb logcat -d -t 2000 >"$E/logcat.txt" 2>/dev/null || true; kill "$EMU" 2>/dev/null || true; if [[ -n "${ART:-}" ]];then kill "$ART" 2>/dev/null || true;fi; }
trap cleanup EXIT
adb start-server
for n in $(seq 1 100);do
 kill -0 "$EMU" 2>/dev/null || { cat "$E/emulator.log";exit 1; }
 [[ "$(timeout 4 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]] && break
 sleep 2
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]]
echo "Proven emulator boot completed"
python3 "$GITHUB_WORKSPACE/tools/synthetic-art-server.py" > "$E/art-server.log" 2>&1 &
ART=$!
adb shell getprop ro.product.cpu.abilist | tee "$E/abis.txt"
grep -Eq 'arm64-v8a|armeabi-v7a' "$E/abis.txt" || { echo 'Emulator has no ARM application support; do not claim exact package acceptance';exit 1; }
adb root
timeout 45 adb wait-for-device
[[ "$(adb shell id -u | tr -d '\r')" == 0 ]]
adb shell input keyevent 82
cd "$RUNNER_TEMP/verified"
sha256sum -c EliteVision-4367.apk.sha256
echo "074437c898cf5d730a2511d5b58d636089954bdca5e33f79911a59dd95bc9585  EliteVision-4365.apk" | sha256sum -c -
echo "Install exact stable APK 4365"
adb install EliteVision-4365.apk
PKG=com.freeview.tv
DIR=/data/user/0/$PKG
start_app(){
 adb shell am start -W -n "$PKG/.MainActivity" | tee "$E/start-$1.txt"
 grep -q 'Status: ok' "$E/start-$1.txt"
 sleep 5
 adb shell pidof "$PKG" | grep -Eq '[0-9]'
 echo "Actual app process confirmed: $1"
}
echo "Launch previous stable app"
start_app 4365-empty
adb shell am force-stop "$PKG"
mkdir -p "$RUNNER_TEMP/seed"
if adb shell test -f "$DIR/shared_prefs/MainActivity.xml";then adb pull "$DIR/shared_prefs/MainActivity.xml" "$RUNNER_TEMP/seed/original-prefs.xml";fi
python3 "$GITHUB_WORKSPACE/tools/seed-synthetic.py" "$RUNNER_TEMP/seed"
python3 - "$RUNNER_TEMP/seed/MainActivity.xml" <<'PY'
import sys,xml.etree.ElementTree as ET
path=sys.argv[1]; tree=ET.parse(path); root=tree.getroot()
for node in list(root):
 if node.get('name')=='favorites':root.remove(node)
favorites=ET.SubElement(root,'set',name='favorites')
ET.SubElement(favorites,'string').text='http://10.0.2.2:18082/movie/synthetic.mp4'
tree.write(path,encoding='utf-8',xml_declaration=True)
PY
OWNER=$(adb shell stat -c '%u:%g' "$DIR" | tr -d '\r')
adb shell mkdir -p "$DIR/files" "$DIR/shared_prefs"
for f in xtream74-4365.sqlite synthetic-offline-marker.txt;do adb push "$RUNNER_TEMP/seed/$f" "$DIR/files/$f";adb shell chown "$OWNER" "$DIR/files/$f";done
adb push "$RUNNER_TEMP/seed/MainActivity.xml" "$DIR/shared_prefs/MainActivity.xml"
adb shell chown "$OWNER" "$DIR/shared_prefs/MainActivity.xml"
adb shell restorecon -R "$DIR/files" "$DIR/shared_prefs"
echo "Launch stable app with synthetic library"
start_app 4365-seeded
# Require successful migration to the application's real encrypted source envelope.
for n in $(seq 1 15);do
 if adb shell grep -q evvault1: "$DIR/shared_prefs/MainActivity.xml";then break;fi
 sleep 1
done
adb shell grep -q evvault1: "$DIR/shared_prefs/MainActivity.xml"
adb shell am force-stop "$PKG"
adb shell sha256sum "$DIR/files/xtream74-4365.sqlite" "$DIR/files/synthetic-offline-marker.txt" "$DIR/shared_prefs/MainActivity.xml" | tr -d '\r' > "$E/before.txt"
echo "Upgrade exact signed APK without uninstall"
adb install -r EliteVision-4367.apk
adb shell sha256sum "$DIR/files/xtream74-4365.sqlite" "$DIR/files/synthetic-offline-marker.txt" "$DIR/shared_prefs/MainActivity.xml" | tr -d '\r' > "$E/after-install.txt"
cmp "$E/before.txt" "$E/after-install.txt"
echo "Exact encrypted playlist, database and offline marker hashes unchanged immediately after install"
adb shell dumpsys package "$PKG" > "$E/package-after.txt"
grep -q 'versionCode=4367' "$E/package-after.txt"
echo "Launch 4367 upgrade"
start_app 4367-upgraded
echo 'Exact 4365-to-4367 same-signing APK install without uninstall; encrypted playlist preferences, SQLite database and offline marker hashes byte-identical immediately after install; updated app launched.'

# Verify contents remain readable after the app itself launches, not just installer hash equality.
adb shell am force-stop "$PKG"
mkdir -p "$RUNNER_TEMP/postlaunch"
adb pull "$DIR/shared_prefs/MainActivity.xml" "$RUNNER_TEMP/postlaunch/after-launch-prefs.xml"
adb pull "$DIR/files/xtream74-4365.sqlite" "$RUNNER_TEMP/postlaunch/after-launch-catalog.sqlite"
python3 - "$RUNNER_TEMP/postlaunch" <<'PY'
import sys,xml.etree.ElementTree as ET,sqlite3
from pathlib import Path
e=Path(sys.argv[1]); root=ET.parse(e/'after-launch-prefs.xml').getroot()
fv=root.find("./set[@name='favorites']")
assert fv is not None and any(n.text=='http://10.0.2.2:18082/movie/synthetic.mp4' for n in fv), 'Synthetic favorite missing after app launch'
p=root.find("./string[@name='playlists58']")
assert p is not None and 'evvault1:' in (p.text or ''), 'Encrypted playlist missing after launch'
db=sqlite3.connect(e/'after-launch-catalog.sqlite')
assert db.execute('pragma quick_check').fetchone()==('ok',)
assert db.execute("select name from items where kind='vod'").fetchone()==('Synthetic Poster Movie',)
assert db.execute("select name from items where kind='series'").fetchone()==('Synthetic Series S01E01',)
db.close()
print('Post-launch verified: synthetic favorite, encrypted playlist, readable movie and series database')
PY
# UI automation from the exact installed signed release, without test-only app instrumentation.
start_app 4367-post-upgrade
for n in $(seq 1 8);do
 timeout 10 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 timeout 5 adb pull /sdcard/elite-window.xml "$E/ui.xml" >/dev/null 2>&1 || true
 if python3 - "$E/ui.xml" <<'PY'
import re,subprocess,sys,xml.etree.ElementTree as ET
try:root=ET.parse(sys.argv[1]).getroot()
except (OSError,ET.ParseError):sys.exit(1)
for node in root.iter('node'):
 if any((node.get(k) or '').strip().lower() in ('movies','free movies') for k in ('text','content-desc')):
  b=re.fullmatch(r'\[(\d+),(\d+)\]\[(\d+),(\d+)\]',node.get('bounds',''))
  if b:
   x1,y1,x2,y2=map(int,b.groups())
   if x2>x1 and y2>y1:
    subprocess.run(['adb','shell','input','tap',str((x1+x2)//2),str((y1+y2)//2)],timeout=8,check=True)
    sys.exit(0)
sys.exit(1)
PY
 then break;fi
 sleep 1
done
for n in $(seq 1 10);do
 timeout 10 adb shell uiautomator dump /sdcard/elite-window.xml >/dev/null 2>&1 || true
 timeout 5 adb pull /sdcard/elite-window.xml "$E/ui-after.xml" >/dev/null 2>&1 || true
 if grep -qF 'Synthetic Poster Movie' "$E/ui-after.xml";then break;fi
 sleep 1
done
adb exec-out screencap -p > "$E/screen-synthetic-movie.png"
grep -qF 'Synthetic Poster Movie' "$E/ui-after.xml"
echo 'Existing synthetic movie is visible in exact signed app after upgrade.'
