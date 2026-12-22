#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p out/tests
java -m jdk.compiler/com.sun.tools.javac.Main -proc:none -encoding UTF-8 -d out/tests \
    java/roomtone/note/{Protocol,Exchange}.java tests/roomtone/note/*.java
java -cp out/tests roomtone.note.ExchangeTest
