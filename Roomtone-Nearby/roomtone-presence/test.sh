#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p out/tests
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -encoding UTF-8 -d out/tests \
    java/roomtone/presence/Timing.java java/roomtone/presence/Meter.java tests/roomtone/presence/*.java
java -cp out/tests roomtone.presence.TimingTest
java -cp out/tests roomtone.presence.CheckedTest
java -cp out/tests roomtone.presence.MeterTest
java -cp out/tests roomtone.presence.FaultStudy
