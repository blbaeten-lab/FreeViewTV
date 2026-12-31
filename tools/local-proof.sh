#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p work/classes
python tools/verify-pins.py
"${JAVA_HOME:?set JAVA_HOME to JDK17}/bin/javac" -d work/classes reference-java/*.java tests/GenerateCabacVectors.java
"$JAVA_HOME/bin/java" -Xmx512m -ea -cp work/classes com.freeview.tv.proprietary.GenerateCabacVectors work/vectors.elc
python tools/verify-pins.py work/vectors.elc
flags=(-std=c11 -Wall -Wextra -Werror -Wconversion -Wsign-conversion -pedantic -Iinclude)
cc "${flags[@]}" -O2 src/elite_original_cabac.c tests/reference_runner.c -o work/reference_runner
work/reference_runner work/vectors.elc
cc "${flags[@]}" -O1 -g -fsanitize=undefined -fno-sanitize-recover=all src/elite_original_cabac.c tests/reference_runner.c -o work/reference_runner_ubsan
work/reference_runner_ubsan work/vectors.elc
