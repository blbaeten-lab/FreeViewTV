#!/usr/bin/env bash
# Windows-only native build; exact FFmpeg source, no external codec libraries.
set -Eeuo pipefail
ROOT="$PWD"
EVIDENCE="$ROOT/evidence"
mkdir -p "$EVIDENCE"
exec > >(tee "$EVIDENCE/build.log") 2>&1
GATE=preflight
trap 'rc=$?; printf "exit=%s\ngate=%s\n" "$rc" "$GATE" > "$EVIDENCE/native-build-gate.txt"; exit "$rc"' EXIT
test "${MSYSTEM:-}" = UCRT64
test "$(gcc -dumpmachine)" = x86_64-w64-mingw32
test ! -e ffmpeg-work
{
  uname -a; gcc --version; gcc -dumpmachine; nasm -v; make --version; objdump --version; pacman -Q
} > "$EVIDENCE/toolchain.txt" 2>&1
GATE=exact-source
readonly COMMIT=b08d7969c550a804a59511c7b83f2dd8cc0499b8
readonly SHA=02fa6d9827da3b6786e4df821218cc036db2b4481e7f48267c2dcda695633afc
printf '%s\n' "$COMMIT" > "$EVIDENCE/source-commit.txt"
printf '%s\n' "https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/$COMMIT" > "$EVIDENCE/source-url.txt"
curl --fail --location --retry 2 --silent --show-error "https://codeload.github.com/FFmpeg/FFmpeg/tar.gz/$COMMIT" -o ffmpeg-source.tar.gz
printf '%s  %s\n' "$SHA" ffmpeg-source.tar.gz | sha256sum --check
sha256sum ffmpeg-source.tar.gz > "$EVIDENCE/source-archive.sha256"
mkdir ffmpeg-work
tar -xzf ffmpeg-source.tar.gz --strip-components=1 -C ffmpeg-work
cd ffmpeg-work
test -f COPYING.LGPLv2.1
test -f LICENSE.md
cp COPYING.LGPLv2.1 LICENSE.md "$EVIDENCE/"
GATE=configure
# No libx264/x265, no OpenSSL, no external codec/autodetect or third-party imports;
# use only FFmpeg's native codecs and Windows Schannel/Media Foundation APIs.
./configure --arch=x86_64 --target-os=mingw32 \
  --disable-gpl --disable-nonfree --disable-version3 \
  --disable-autodetect --enable-static --disable-shared \
  --enable-network --enable-schannel --enable-mediafoundation \
  --extra-ldflags=-static --disable-ffplay --disable-doc --disable-debug
cp ffbuild/config.log ffbuild/config.mak config.h "$EVIDENCE/"
for name in GPL NONFREE VERSION3; do grep -Eq "^[[:space:]]*#define CONFIG_${name} 0$" config.h; done
grep -Eq '^#define CONFIG_MEDIAFOUNDATION 1$' config.h
grep -Eq '^#define CONFIG_SCHANNEL 1$' config.h
GATE=native-make
make -j"$(nproc)"
test -s ffmpeg.exe
test -s ffprobe.exe
objdump -p ffmpeg.exe > "$EVIDENCE/ffmpeg-pe-imports.txt"
objdump -p ffprobe.exe > "$EVIDENCE/ffprobe-pe-imports.txt"
if grep -Ei 'DLL Name:.*(libgcc|libstdc\+\+|libwinpthread|msys-2\.0|cygwin)' "$EVIDENCE/"*-pe-imports.txt; then
  echo 'Unexpected non-system toolchain runtime dependency; investigate before standalone distribution'; exit 1
fi
sha256sum ffmpeg.exe ffprobe.exe > "$EVIDENCE/native-binary.sha256"
./ffmpeg.exe -version > "$EVIDENCE/ffmpeg-version.txt" 2>&1
./ffmpeg.exe -buildconf > "$EVIDENCE/ffmpeg-buildconf.txt" 2>&1
./ffmpeg.exe -L > "$EVIDENCE/ffmpeg-license.txt" 2>&1
GATE=native-build-passed-runtime-encoding-probes-pending
