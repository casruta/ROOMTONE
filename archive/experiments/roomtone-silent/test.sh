#!/usr/bin/env bash
set -eu
cd "$(dirname "$0")"
mkdir -p out/tests
java -m jdk.compiler/com.sun.tools.javac.Main -encoding UTF-8 -d out/tests java/roomtone/silent/{Conversation,Wire,Policy}.java tests/roomtone/silent/ProtocolTest.java
java -cp out/tests roomtone.silent.ProtocolTest
