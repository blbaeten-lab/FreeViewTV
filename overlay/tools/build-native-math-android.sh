#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sha256sum -c tools/native-original/portable/transform.sha256
sha256sum -c tools/native-original/portable/loopfilter.sha256
sha256sum -c tools/native-original/portable/intra.sha256
sha256sum -c tools/native-original/portable/motion.sha256
sha256sum -c tools/native-original/portable/matroska.sha256
sha256sum -c tools/native-original/portable/flac.sha256
sha256sum -c tools/native-original/portable/ts.sha256
sha256sum -c tools/native-original/portable/audio.sha256
NDK="${1:?exact Android NDK directory required}"
toolchain="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
for abi in armeabi-v7a arm64-v8a;do
 case "$abi" in
 armeabi-v7a) target=armv7a-linux-androideabi23 ;;
 arm64-v8a) target=aarch64-linux-android23 ;;
 esac
 mkdir -p "app/src/main/jniLibs/$abi"
 work=$(mktemp -d)
 trap 'rm -rf "$work"' EXIT
 compiler="$toolchain/$target-clang"
 common=(-std=c11 -O3 -Wall -Wextra -Werror -fPIC -Itools/native-original/portable)
 "$compiler" "${common[@]}" -c tools/native-original/elite_original_math.c -o "$work/jni.o"
 objects=("$work/jni.o")
 for source in tools/native-original/portable/*.c;do
  # These exact shared source files are pinned and already passed native MSVC/Apple Clang.
  # NDK Clang additionally diagnoses two compact, explicitly braced loop/return lines;
  # retain this formatting warning only as a warning for the exact portable code.
  grep -Fq "  $source" tools/native-original/portable/*.sha256 || { echo "Unpinned portable source: $source";exit 1; }
  object="$work/$(basename "$source" .c).o"
  "$compiler" "${common[@]}" -Wno-error=misleading-indentation -c "$source" -o "$object"
  objects+=("$object")
 done
 "$compiler" -shared -Wl,-z,relro,-z,now -Wl,-soname,libeliteoriginalmath.so "${objects[@]}" -o "app/src/main/jniLibs/$abi/libeliteoriginalmath.so"
 rm -rf "$work"
 trap - EXIT
 "$toolchain/llvm-readelf" -h -s "app/src/main/jniLibs/$abi/libeliteoriginalmath.so"
done
