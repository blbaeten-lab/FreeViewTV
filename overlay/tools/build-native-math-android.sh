#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
sha256sum -c tools/native-original/portable/transform.sha256
sha256sum -c tools/native-original/portable/loopfilter.sha256
NDK="${1:?exact Android NDK directory required}"
toolchain="$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin"
for abi in armeabi-v7a arm64-v8a;do
 case "$abi" in
 armeabi-v7a) target=armv7a-linux-androideabi23 ;;
 arm64-v8a) target=aarch64-linux-android23 ;;
 esac
 mkdir -p "app/src/main/jniLibs/$abi"
 "$toolchain/$target-clang" -std=c11 -O3 -Wall -Wextra -Werror -fPIC -shared -Wl,-z,relro,-z,now -Wl,-soname,libeliteoriginalmath.so -Itools/native-original/portable tools/native-original/elite_original_math.c tools/native-original/portable/elite_original_math.c tools/native-original/portable/elite_original_loopfilter.c -o "app/src/main/jniLibs/$abi/libeliteoriginalmath.so"
 "$toolchain/llvm-readelf" -h -s "app/src/main/jniLibs/$abi/libeliteoriginalmath.so"
done
