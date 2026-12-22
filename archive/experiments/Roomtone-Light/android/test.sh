#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p out/classes
LIB=${TEST_LIB:-$PWD/../../roomtone-silent/out/testlib}
SDKS=${TEST_SDKS:-$PWD/../../roomtone-silent/out/sdks}
API="$SDKS/android-all-15-robolectric-12650502.jar"
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -encoding UTF-8 -cp "$API:$(printf '%s:' "$LIB"/*.jar)" -d out/classes java/roomtone/light/*.java tests/roomtone/light/*.java
java -cp "$PWD/out/classes:$LIB/*:$API" -Djava.awt.headless=true -Drobolectric.offline=true -Drobolectric.usePreinstrumentedJars=false -Drobolectric.dependency.dir="$SDKS" org.junit.runner.JUnitCore roomtone.light.LightTest
