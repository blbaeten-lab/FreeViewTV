#!/usr/bin/env bash
# Windows-only native build; exact FFmpeg and one pinned BSD codec library; isolated Main10 validation wrapper.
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
  uname -a; gcc --version; gcc -dumpmachine; nasm -v; make --version; objdump --version; cmake --version; ninja --version; pkg-config --version; pacman -Q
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
GATE=kvazaar-pinned-source
cd "$ROOT"
readonly KVZ_COMMIT=6040962bed5cc68c5ad01234c38c08b8b2822068
readonly KVZ_SHA=12fd0f8f63627c8ce7c8e8398c0dddbaa9e3c7bec9d9af9260f45447c4d56fae
printf '%s\n' "$KVZ_COMMIT" > "$EVIDENCE/kvazaar-commit.txt"
curl --fail --location --retry 2 --silent --show-error "https://codeload.github.com/ultravideo/kvazaar/tar.gz/$KVZ_COMMIT" -o kvazaar-source.tar.gz
printf '%s  %s\n' "$KVZ_SHA" kvazaar-source.tar.gz | sha256sum --check
sha256sum kvazaar-source.tar.gz > "$EVIDENCE/kvazaar-source.sha256"
for depth in 10; do
  GATE="kvazaar-build-depth-$depth"
  mkdir "kvz$depth-src"
  tar -xzf kvazaar-source.tar.gz --strip-components=1 -C "kvz$depth-src"
  cp "kvz$depth-src/LICENSE" "$EVIDENCE/KVAZAAR-LICENSE"
  cp "kvz$depth-src/src/threadwrapper/LICENSE" "$EVIDENCE/KVAZAAR-THREADWRAPPER-LICENSE"
  cp "kvz$depth-src/LICENSE.EXT.greatest" "$EVIDENCE/KVAZAAR-GREATEST-LICENSE"
  sed -n '1,19p' "kvz$depth-src/src/extras/libmd5.c" > "$EVIDENCE/KVAZAAR-MD5-SOURCE-NOTICE"
  cmake -G Ninja -S "kvz$depth-src" -B "kvz$depth-build" \
    -DCMAKE_INSTALL_PREFIX="$(cygpath -m "$ROOT/kvz$depth-install")" \
    -DBUILD_SHARED_LIBS=OFF -DBUILD_TESTS=OFF -DUSE_CRYPTO=OFF \
    -DBUILD_KVAZAAR_BINARY=ON -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_C_FLAGS="-DKVZ_BIT_DEPTH=$depth" -DCMAKE_EXE_LINKER_FLAGS=-static
  cmake --build "kvz$depth-build" --parallel "$(nproc)"
  cmake --install "kvz$depth-build"
  cp "kvz$depth-build/CMakeCache.txt" "$EVIDENCE/kvz$depth-CMakeCache.txt"
  grep -F -- "-DKVZ_BIT_DEPTH=$depth" "kvz$depth-build/CMakeCache.txt"
  test -s "kvz$depth-install/bin/kvazaar.exe"
  "kvz$depth-install/bin/kvazaar.exe" --version > "$EVIDENCE/kvz$depth-version.txt" 2>&1
  sha256sum "kvz$depth-install/bin/kvazaar.exe" "kvz$depth-install/lib/libkvazaar.a" > "$EVIDENCE/kvz$depth-binary.sha256"
  objdump -p "kvz$depth-install/bin/kvazaar.exe" > "$EVIDENCE/kvz$depth-pe-imports.txt"
done
# Distinct executable, only the matching 10-bit ABI; never link stock wrapper.
export PKG_CONFIG_PATH="$(cygpath -m "$ROOT/kvz10-install/lib/pkgconfig")"
test "$(pkg-config --modversion kvazaar)" = "2.3.2"
pkg-config --static --cflags --libs kvazaar > "$EVIDENCE/kvazaar10-pkgconfig.txt"
GATE=exact-main10-wrapper-patch
cd "$ROOT/ffmpeg-work"
printf '%s  %s\n' 'e0bca8b140f384c7f70ea187a79fd2937ff6f6a627c9be72b9356fff7cf488e6' "$ROOT/tools/win-ffmpeg-main10/ffmpeg-main10.patch" | sha256sum --check
patch --batch --forward -p1 < "$ROOT/tools/win-ffmpeg-main10/ffmpeg-main10.patch"
cp "$ROOT/tools/win-ffmpeg-main10/ffmpeg-main10.patch" "$EVIDENCE/"
sha256sum libavcodec/libkvazaar.c "$EVIDENCE/ffmpeg-main10.patch" > "$EVIDENCE/modified-source.sha256"
GATE=configure-ffmpeg-with-kvazaar10
./configure --arch=x86_64 --target-os=mingw32 \
  --disable-gpl --disable-nonfree --disable-version3 \
  --disable-autodetect --enable-static --disable-shared \
  --enable-network --enable-schannel --enable-mediafoundation --enable-libkvazaar \
  --pkg-config-flags=--static --extra-cflags='-DKVZ_STATIC_LIB -DKVZ_BIT_DEPTH=10' --extra-libs='-lpthread -lm' \
  --extra-ldflags=-static --disable-ffplay --disable-doc --disable-debug
cp ffbuild/config.log ffbuild/config.mak config.h "$EVIDENCE/"
for name in GPL NONFREE VERSION3; do grep -Eq "^[[:space:]]*#define CONFIG_${name} 0$" config.h; done
grep -Eq '^#define CONFIG_MEDIAFOUNDATION 1$' config.h
grep -Eq '^#define CONFIG_SCHANNEL 1$' config.h
grep -Eq '^#define CONFIG_LIBKVAZAAR 1$' config.h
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
GATE=native-main10-build-passed-runtime-encoding-probes-pending
