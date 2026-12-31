#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p work/classes
python tools/verify-pins.py
"${JAVA_HOME:?set JAVA_HOME to JDK17}/bin/javac" -d work/classes reference-java/*.java tests/GenerateFlacVectors.java
"$JAVA_HOME/bin/java" -Xmx512m -ea -cp work/classes com.freeview.tv.proprietary.GenerateFlacVectors work/vectors.elm
python tools/verify-pins.py work/vectors.elm
flags=(-std=c11 -Wall -Wextra -Werror -Wconversion -Wsign-conversion -pedantic -Iinclude)
cc "${flags[@]}" -O2 src/elite_original_flac.c tests/reference_runner.c -o work/reference_runner
work/reference_runner work/vectors.elm
cc "${flags[@]}" -O1 -g -Wall -Wextra -Werror -fsanitize=undefined -fno-sanitize-recover=all -Iinclude src/elite_original_flac.c tests/reference_runner.c -o work/reference_runner_ubsan
work/reference_runner_ubsan work/vectors.elm
