#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?Set JAVA_HOME to JDK 17}"
work=$(mktemp -d);trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes"
python3 tools/verify-pins.py
"$JAVA_HOME/bin/javac" -d "$work/classes" reference-java/*.java tests/IntraFixture.java tests/GenerateIntraVectors.java
"$JAVA_HOME/bin/java" -Xmx512m -ea -cp "$work/classes" com.freeview.tv.proprietary.GenerateIntraVectors "$work/vectors.elm"
python3 tools/verify-pins.py "$work/vectors.elm"
cc -std=c11 -O2 -Wall -Wextra -Werror -Wconversion -Wsign-conversion -pedantic -Iinclude src/elite_original_intra.c tests/reference_runner.c -o "$work/ref"
"$work/ref" "$work/vectors.elm"
cc -std=c11 -O1 -g -Wall -Wextra -Werror -pedantic -fsanitize=undefined -fno-sanitize-recover=all -Iinclude src/elite_original_intra.c tests/reference_runner.c -o "$work/ubsan"
"$work/ubsan" "$work/vectors.elm"
