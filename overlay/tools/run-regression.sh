#!/usr/bin/env bash
# Standalone Java policy tests; not a substitute for Android/Firestick tests.
set -euo pipefail
cd "$(dirname "$0")/.."
if [[ ! -s tests/fixtures/audio-r183-20.mkv || ! -s tests/fixtures/audio-r183-20.pcm || ! -s tests/fixtures/audio-r183-24.mkv || ! -s tests/fixtures/audio-r183-24.pcm ]]; then
  python3 tools/generate-acm-validbits-tests.py
fi
classes=$(mktemp -d)
trap 'rm -rf "$classes"' EXIT
javac -d "$classes" -sourcepath app/src/main/java tests/*.java
python3 tools/run-regression.py "$classes"
