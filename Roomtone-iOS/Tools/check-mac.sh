#!/usr/bin/env bash
# One local, unsigned build check on a Mac. No uploads, accounts or device changes.
set -euo pipefail
cd "$(dirname "$0")/.."
if ! command -v xcodebuild >/dev/null || ! xcrun --sdk iphoneos --show-sdk-path >/dev/null 2>&1; then
    echo "Choose the full Xcode installation in Xcode Settings → Locations before running this check." >&2
    exit 1
fi
plutil -lint -- App/Info.plist App/PrivacyInfo.xcprivacy Roomtone.xcodeproj/project.pbxproj
xcodebuild -project Roomtone.xcodeproj -scheme Roomtone -configuration Debug \
  -destination 'generic/platform=iOS Simulator' -derivedDataPath "$PWD/.build/SimulatorCheck" \
  CODE_SIGNING_ALLOWED=NO build
xcodebuild -project Roomtone.xcodeproj -scheme Roomtone -configuration Release \
  -destination 'generic/platform=iOS' -derivedDataPath "$PWD/.build/DeviceCheck" \
  CODE_SIGNING_ALLOWED=NO build
swift test --filter 'SignalTests|NotesTests|InterruptionTests'
bash Tools/exercise-radio.sh
echo "The unsigned builds and local tests passed. Signing and Bluetooth range still need real phones."
