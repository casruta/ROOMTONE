#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
mkdir -p .build/reference
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -encoding UTF-8 -d .build/reference Tools/AndroidReference/*.java
java -cp .build/reference roomtone.presence.Readings >.build/reference/readings.txt
diff -u Tools/AndroidReference/readings.txt .build/reference/readings.txt
bash Companion/test.sh
export ROOMTONE_CLASS_PATH="$PWD/Companion/out/tests"
swift test -j 4
