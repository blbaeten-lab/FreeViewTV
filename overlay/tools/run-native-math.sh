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
J=$(dirname "$(dirname "$(readlink -f "$(command -v javac)")")")
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes"
cc -std=c11 -O3 -Wall -Wextra -Werror -fPIC -shared -I"$J/include" -I"$J/include/linux" -Itools/native-original/portable tools/native-original/elite_original_math.c tools/native-original/portable/elite_original_math.c tools/native-original/portable/elite_original_loopfilter.c tools/native-original/portable/elite_original_intra.c tools/native-original/portable/elite_original_motion.c tools/native-original/portable/elite_original_matroska.c tools/native-original/portable/elite_original_flac.c tools/native-original/portable/elite_original_ts.c tools/native-original/portable/elite_original_audio.c -o "$work/libeliteoriginalmath.so"
javac -d "$work/classes" -sourcepath app/src/main/java:tests tests/OriginalHevc4364R173Test.java tests/OriginalHevc4364R174Test.java tests/OriginalHevc4364R176Test.java tests/OriginalHevc4364R{146,154,161,163,164}Test.java tools/native-original/tests/OriginalHevcNativeMediaProof.java tests/OriginalHevc4364R168Test.java tests/OriginalHevc4364R{55,56,72,74}Test.java tests/OriginalHevc4364R93Test.java tests/OriginalHevc4364R94Test.java tools/native-original/tests/OriginalNativeSaoMediaProof.java tests/OriginalHevc4364R106Test.java tests/OriginalHevc4364R99Test.java tools/native-original/tests/OriginalNativeIntraMediaProof.java tests/OriginalHevc4364R142Test.java tools/native-original/tests/OriginalNativeMotionMediaProof.java tools/native-original/tests/OriginalNativeMatroskaMediaProof.java tests/OriginalPacket4364R171Test.java tools/native-original/tests/OriginalNativeFlacMediaProof.java tools/native-original/tests/OriginalNativeTsMediaProof.java tests/OriginalPacket4364R169Test.java tests/OriginalPacket4364R170Test.java tests/OriginalPacket4364R179Test.java tests/OriginalPacket4364R180Test.java tools/native-original/tests/OriginalNativeAudioMediaProof.java tools/native-original/tests/NativeAllWppAvTsProbe.java
java -ea -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevc4364R173Test
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevc4364R173Test native
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevcNativeMediaProof
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevc4364R174Test native
if [[ "${ELITE_NATIVE_BENCH:-0}" == 1 ]];then
  javac -d "$work/classes" -sourcepath app/src/main/java tools/native-original/tests/OriginalHevcNativeBenchmark.java
  java -Xmx512m -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevcNativeBenchmark
fi
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevc4364R176Test native

java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalHevcNativeMediaProof color
if [[ "${ELITE_NATIVE_BENCH:-0}" == 1 ]];then
  javac -d "$work/classes" -sourcepath app/src/main/java tools/native-original/tests/OriginalNativeColorBenchmark.java
  java -Xmx768m -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeColorBenchmark
fi
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeSaoMediaProof

java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeIntraMediaProof
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeMotionMediaProof
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeMatroskaMediaProof
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeFlacMediaProof

java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.NativeAllWppAvTsProbe
java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeTsMediaProof

java -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.OriginalNativeAudioMediaProof
