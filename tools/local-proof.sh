#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
: "${JAVA_HOME:?Set JAVA_HOME to JDK 17}"
root=$(pwd); work=$(mktemp -d); trap 'rm -rf "$work"' EXIT
mkdir -p "$work/classes"
python3 tools/verify-pins.py
"$JAVA_HOME/bin/javac" -d "$work/classes" reference-java/*.java tests/GenerateOriginalMathVectors.java
cc -std=c11 -O2 -Wall -Wextra -Werror -fPIC -shared -I"$JAVA_HOME/include" -I"$JAVA_HOME/include/linux" reference-java/original-r175-jni.c -o "$work/libeliteoriginalmath.so"
"$JAVA_HOME/bin/java" -ea -Djava.library.path="$work" -cp "$work/classes" com.freeview.tv.proprietary.GenerateOriginalMathVectors "$work/jni-vectors.elm" native
"$JAVA_HOME/bin/java" -ea -cp "$work/classes" com.freeview.tv.proprietary.GenerateOriginalMathVectors "$work/java-vectors.elm"
cmp "$work/jni-vectors.elm" "$work/java-vectors.elm"
python3 tools/verify-pins.py "$work/java-vectors.elm"
cc -std=c11 -O2 -Wall -Wextra -Werror -pedantic -Iinclude src/elite_original_math.c tests/reference_runner.c -o "$work/reference_runner"
"$work/reference_runner" "$work/java-vectors.elm"
cc -std=c11 -O1 -g -Wall -Wextra -Werror -pedantic -fsanitize=undefined -fno-sanitize-recover=all -Iinclude src/elite_original_math.c tests/reference_runner.c -o "$work/reference_ubsan"
"$work/reference_ubsan" "$work/java-vectors.elm"
