#!/usr/bin/env bash
# Compiles the pure-Java simulation core and runs the headless self-test. Needs only a JDK (17+).
set -euo pipefail
cd "$(dirname "$0")/.."
OUT="${TMPDIR:-/tmp}/metro-selftest-out"
rm -rf "$OUT" && mkdir -p "$OUT"
javac -d "$OUT" src/main/java/th/metro/core/*.java selftest/SelfTest.java
java -cp "$OUT" SelfTest
