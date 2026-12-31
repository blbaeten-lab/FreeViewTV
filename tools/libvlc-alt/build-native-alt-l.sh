#!/usr/bin/env bash
# Native source validation only. No app build, signing, publication, secrets or production pointers.
set -Eeuo pipefail

readonly EVIDENCE=/evidence
readonly ANDROID_COMMIT=c85e5c1fd74c8e4182eaef56349976c96cebdc76
readonly JNI_COMMIT=965e8648717076654f463ae64ee1d008d7ff282d
readonly VLC_BASE=c9dde25a62c4612d71250c4eb845154e0ea9e13e
# Exact ABI mappings from pinned upstream compile.sh / compile-libvlc.sh.
# Do not allow arbitrary target triples or NDK substitutions.
case "${1:-}" in
  armv7)
    readonly TARGET_LABEL=armv7 ABI_SELECTOR=arm ANDROID_ABI=armeabi-v7a TARGET_TUPLE=arm-linux-androideabi
    readonly REQUIRED_NDK=21.4.7075529 CLANG_PREFIX=armv7a-linux-androideabi ANDROID_API=17 ;;
  x86_64)
    readonly TARGET_LABEL=x86_64 ABI_SELECTOR=x86_64 ANDROID_ABI=x86_64 TARGET_TUPLE=x86_64-linux-android
    readonly REQUIRED_NDK=28.2.13676358 CLANG_PREFIX=x86_64-linux-android ANDROID_API=21 ;;
  *) echo 'Choose armv7 or x86_64 only' >&2; exit 2 ;;
esac
readonly CLANG_NAME="$CLANG_PREFIX$ANDROID_API-clang"
readonly WORK="/tmp/elite-libvlc-alt-source-$TARGET_LABEL"
mkdir -p "$EVIDENCE"
exec > >(tee "$EVIDENCE/build.log") 2>&1
GATE=preflight
trap 'rc=$?; printf "exit=%s\ngate=%s\n" "$rc" "$GATE" > "$EVIDENCE/native-gate.txt"; exit "$rc"' EXIT

# Ensure the untrusted build only sees anonymous upstream access and a fresh workspace.
unset GITHUB_TOKEN GH_TOKEN GITLAB_TOKEN JAVA_TOOL_OPTIONS GRADLE_OPTS
unset VLC_SRC_DIR VLC_LIBJNI_PATH VLC_PREBUILT_CONTRIBS_URL VLC_TARBALLS
unset PREBUILT_CONTRIBS CONTRIB_FLAGS CONFIG_ARGS AVLC_CONTRIB_LICENSE FORCE_VLC_4
export GIT_TERMINAL_PROMPT=0 GIT_COMMITTER_NAME='Elite Vision validation'
export GIT_COMMITTER_EMAIL='validation@example.invalid'
export LANG=C.UTF-8 LC_ALL=C.UTF-8

test ! -e "$WORK"
test -n "${ANDROID_SDK:-}"
test -n "${ANDROID_NDK:-}"
test -d "$ANDROID_SDK"
test -d "$ANDROID_NDK"
test -d "$ANDROID_SDK/licenses"
test "$(sed -n 's/^Pkg.Revision[[:space:]]*=[[:space:]]*//p' "$ANDROID_NDK/source.properties")" = "$REQUIRED_NDK"
test -x "$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/$CLANG_NAME"

{
  printf "target=%s\nabi=%s\ntuple=%s\ncompiler=%s\napi=%s\n" "$TARGET_LABEL" "$ANDROID_ABI" "$TARGET_TUPLE" "$CLANG_NAME" "$ANDROID_API"
  uname -a
  cat /etc/os-release
  cat "$ANDROID_NDK/source.properties"
  "$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/$CLANG_NAME" --version
  sha256sum "$ANDROID_NDK/source.properties" "$ANDROID_NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/clang"
  git --version
  java -version
  python3 --version
  find "$ANDROID_SDK/platforms" "$ANDROID_SDK/build-tools" -maxdepth 2 -name source.properties -type f -print -exec sha256sum {} \;
  df -h
} > "$EVIDENCE/toolchain.txt" 2>&1

GATE=pinned-android-source
git clone --depth 1 --branch libvlc-3.6.5 https://code.videolan.org/videolan/vlc-android.git "$WORK"
cd "$WORK"
test "$(git rev-parse HEAD)" = "$ANDROID_COMMIT"
grep -F "LIBVLCJNI_TESTED_HASH=$JNI_COMMIT" buildsystem/compile.sh
git rev-parse HEAD > "$EVIDENCE/vlc-android-commit.txt"
git rev-parse 'HEAD^{tree}' >> "$EVIDENCE/vlc-android-commit.txt"
git archive HEAD | sha256sum > "$EVIDENCE/vlc-android-git-archive.sha256"
cp buildsystem/compile.sh "$EVIDENCE/upstream-compile.sh"

GATE=pinned-jni-native-source
# Initialize pinned dependencies without doing native compilation; no prebuilt flag.
# The exact upstream script initializes Gradle then clones/rebases the pinned sources.
./buildsystem/compile.sh --init -a "$ABI_SELECTOR" --license l
test "$(git -C libvlcjni rev-parse HEAD)" = "$JNI_COMMIT"
grep -F "VLC_TESTED_HASH=$VLC_BASE" libvlcjni/buildsystem/get-vlc.sh
git -C libvlcjni/vlc merge-base --is-ancestor "$VLC_BASE" HEAD
test "$(git -C libvlcjni/vlc rev-list --count "$VLC_BASE"..HEAD)" = 20
{
  echo "Android $ANDROID_COMMIT"
  echo "JNI $JNI_COMMIT"
  git -C libvlcjni rev-parse 'HEAD^{tree}'
  echo "VLC base $VLC_BASE"
  git -C libvlcjni/vlc rev-parse "$VLC_BASE^{tree}"
  echo "Patched VLC"
  git -C libvlcjni/vlc rev-parse HEAD 'HEAD^{tree}'
  git -C libvlcjni/vlc log --format='%H %s' "$VLC_BASE"..HEAD
} > "$EVIDENCE/pinned-commits.txt"
git -C libvlcjni archive HEAD | sha256sum > "$EVIDENCE/jni-git-archive.sha256"
git -C libvlcjni/vlc archive "$VLC_BASE" | sha256sum > "$EVIDENCE/vlc-base-git-archive.sha256"
git -C libvlcjni/vlc archive HEAD | sha256sum > "$EVIDENCE/vlc-patched-git-archive.sha256"
git -C libvlcjni/vlc diff --stat "$VLC_BASE" HEAD > "$EVIDENCE/vlc-patched-diff-stat.txt"
sha256sum libvlcjni/libvlc/patches/*.patch > "$EVIDENCE/jni-patches.sha256"
cp libvlcjni/buildsystem/compile-libvlc.sh "$EVIDENCE/upstream-compile-libvlc.sh"
cp libvlcjni/buildsystem/get-vlc.sh "$EVIDENCE/upstream-get-vlc.sh"
./gradlew --version >> "$EVIDENCE/toolchain.txt" 2>&1

GATE=native-build-source-contribs
mkdir -p "$WORK/local-m2"
# No -t, --with-prebuilt-contribs, signrelease, publish or install.
printf 'buildsystem/compile.sh -l -a %s --license l -m2 <private-local-dir> release\n' "$ABI_SELECTOR" > "$EVIDENCE/build-command.txt"
./buildsystem/compile.sh -l -a "$ABI_SELECTOR" --license l -m2 "$WORK/local-m2" release

GATE=source-and-payload-inventory
test "$(git -C libvlcjni rev-parse HEAD)" = "$JNI_COMMIT"
git -C libvlcjni/vlc merge-base --is-ancestor "$VLC_BASE" HEAD
test "$(git -C libvlcjni/vlc rev-list --count "$VLC_BASE"..HEAD)" = 20
# Save generated build config and exact source downloads; inventory only (not a corresponding-source bundle).
CONTRIB="$WORK/libvlcjni/vlc/contrib"
# The pinned bootstrap emits these exact switches; verify the chosen l route.
CONTRIB_DIR="$CONTRIB/contrib-android-$TARGET_TUPLE"
CONTRIB_CONFIG="$CONTRIB_DIR/config.mak"
CONTRIB_MAKE="$CONTRIB_DIR/Makefile"
test -s "$CONTRIB_CONFIG"
test -s "$CONTRIB_MAKE"
cp "$CONTRIB_CONFIG" "$EVIDENCE/selected-contrib-config.mak"
cp "$CONTRIB_MAKE" "$EVIDENCE/selected-contrib-Makefile"
# Pinned bootstrap writes license flags to Makefile; config.mak contains toolchain overrides.
# Verify both, never bypass positive native payload gate.
if grep -Eq '^[[:space:]]*(export[[:space:]]+)?GPL[[:space:]]*([:?+]?=|::=)' "$CONTRIB_CONFIG" "$CONTRIB_MAKE"; then
  echo 'FAIL: GPL contrib switch defined in generated Makefile/config.mak'; exit 1
fi
grep -Eq '^GNUV3[[:space:]]*:=[[:space:]]*1$' "$CONTRIB_MAKE"
grep -Eq '^AD_CLAUSES[[:space:]]*:=[[:space:]]*1$' "$CONTRIB_MAKE"
grep -F "Packages licensing...    Lesser GPL version 3, with advertisement clauses" "$EVIDENCE/build.log"
(
  cd "$CONTRIB"
  find tarballs -type f -print0 | sort -z | xargs -0 -r sha256sum
) > "$EVIDENCE/contrib-downloads.sha256"
test -s "$EVIDENCE/contrib-downloads.sha256"
find "$CONTRIB" -type f \( -name config.mak -o -name config.log -o -name config.h -o -name '*.pc' \) -print > "$EVIDENCE/contrib-config-file-list.txt"
find "$CONTRIB/src" -type f \( -name rules.mak -o -name SHA512SUMS -o -iname '*license*' -o -iname 'copying*' \) -print0 | sort -z | xargs -0 -r sha256sum > "$EVIDENCE/contrib-rule-notice-inventory.sha256"
mkdir -p "$EVIDENCE/build-config" "$EVIDENCE/source-license-texts"
while IFS= read -r -d '' f; do
  rel="${f#"$WORK/libvlcjni/vlc/"}"; mkdir -p "$EVIDENCE/build-config/$(dirname "$rel")"
  cp "$f" "$EVIDENCE/build-config/$rel"
done < <(find "$CONTRIB" "$WORK/libvlcjni/vlc/build-android-$TARGET_TUPLE" -type f \( -name config.mak -o -name config.log -o -name '*.pc' -o -name config.status \) -print0)
cp libvlcjni/LICENSE "$EVIDENCE/source-license-texts/JNI-LICENSE"
cp libvlcjni/libvlc/COPYING.LIB "$EVIDENCE/source-license-texts/JNI-COPYING.LIB"
cp libvlcjni/vlc/COPYING "$EVIDENCE/source-license-texts/VLC-COPYING"
cp libvlcjni/vlc/COPYING.LIB "$EVIDENCE/source-license-texts/VLC-COPYING.LIB"
find "$CONTRIB" -type f \( -iname 'license*' -o -iname 'copying*' -o -iname 'notice*' \) -print0 | sort -z | xargs -0 -r sha256sum > "$EVIDENCE/contrib-license-file-inventory.sha256"
# Only one fresh selected-ABI AAR is allowed; no accidental Maven artifact reuse.
mapfile -d '' AARS < <(find "$WORK/libvlcjni/libvlc/build/outputs/aar" -type f -name '*.aar' -print0)
test "${#AARS[@]}" -eq 1
AAR="$WORK/LibVLC-3.6.5-$TARGET_LABEL-license-l-VALIDATION-CANDIDATE.aar"
cp "${AARS[0]}" "$AAR"
sha256sum "$AAR" | sed "s|$WORK/||" > "$EVIDENCE/candidate-aar.sha256"

GATE=payload-ffmpeg-license-configuration
python3 /validation/audit-native-aar.py "$AAR" "$EVIDENCE" "$ANDROID_ABI"
# Only upload the validation binary after the positive native configuration gate.
cp "$AAR" "$EVIDENCE/$(basename "$AAR")"
# Do not permit a candidate with GPL-enabled FFmpeg contrib configuration to pass;
# an incomplete scan fails closed. Never claim legal clearance from this gate.
GATE=artifact-only-build-passed-physical-and-legal-review-outstanding
echo 'Native validation gate passed (source candidate only; physical device and distribution/license review still outstanding).'
