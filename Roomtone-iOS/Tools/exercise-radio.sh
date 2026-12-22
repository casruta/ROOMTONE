#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
trial=".build/RadioTrial"
dest="$trial/Sources/RadioTrial"
rm -rf "$dest"
mkdir -p "$dest"
cp Tools/RadioHarness/Package.swift "$trial/"
cp Sources/RoomtoneCore/*.swift Tools/RadioHarness/{StandIns,main}.swift "$dest/"
# Use the production adapter and model bodies with deterministic test doubles.
# No test-only symbols, permissions or runtime modes are added to the app.
for name in SessionModel BluetoothLink; do
  sed -e '/^import CoreBluetooth$/d' -e '/^import Combine$/d' "App/$name.swift" >"$dest/$name.swift"
done
swift run --package-path "$trial" -j 4 RadioTrial
