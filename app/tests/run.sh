#!/bin/sh
# Runs JVM logic tests: sh app/tests/run.sh G2048CoreTest [MoreTests...]
ROOT=$(cd "$(dirname "$0")/.." && pwd)
OUT="$ROOT/build/jvm-tests"
rm -rf "$OUT"; mkdir -p "$OUT"
javac -source 8 -target 8 -Xlint:-options -d "$OUT" $(find "$ROOT/src/com/infobus/live/logic" -name '*.java') $(find "$ROOT/tests" -name '*.java') || exit 2
status=0
for t in "$@"; do java -cp "$OUT" "$t" || status=1; done
exit $status
