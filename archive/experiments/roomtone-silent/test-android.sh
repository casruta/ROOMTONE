#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p out/{classes,frames}
LIB=${TEST_LIB:-$PWD/out/testlib}
SDKS=${TEST_SDKS:-$PWD/out/sdks}
API="$SDKS/android-all-15-robolectric-12650502.jar"
if [ ! -f "$API" ]; then echo "First run python3 android-tests/fetch.py for the optional test dependencies.";exit 1;fi
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -encoding UTF-8 -cp "$API:$(printf '%s:' "$LIB"/*.jar)" -d out/classes java/roomtone/silent/*.java android-tests/roomtone/silent/*.java
java -cp "$PWD/out/classes:$LIB/*:$API" -Djava.awt.headless=true -Droomtone.frames="$PWD/out/frames" \
  -Drobolectric.offline=true -Drobolectric.usePreinstrumentedJars=false -Drobolectric.dependency.dir="$SDKS" \
  org.junit.runner.JUnitCore roomtone.silent.ScreenTest roomtone.silent.LinkTest
