# Android test builds

**These packages need rebuilding.** Join 0.2 and Note 0.4 predate the key-commitment change. Someone relaying between the phones could make their six digits match. They cannot connect to the current versions. Build the current versions with `Roomtone-iOS/Companion/build.sh` and `Roomtone-Nearby/roomtone-note/build.sh`, then replace the files and checksums here. Presence is unaffected.

Use these test-signed APKs only on your own Android 12+ devices. They require Bluetooth, and the apps must stay open. Installation from a local file may be restricted on managed devices.

| Package | Partner | Source |
| --- | --- | --- |
| [Roomtone Join 0.2](Roomtone-Join.apk) | An iPhone hosting a Roomtone 0.2 Notes session | [Join](../Roomtone-iOS/Companion/) |
| [Roomtone Note 0.4](Roomtone-Note.apk) | Another Android phone running Note 0.4, both with extended advertising | [Note](../Roomtone-Nearby/roomtone-note/) |
| [Roomtone Presence](Roomtone-Presence.apk) | Another Presence app, including iPhone Presence with LE Coded off on Android | [Presence](../Roomtone-Nearby/roomtone-presence/) |

Join and Note use different Bluetooth methods. Presence tests detection and timing patterns. It does not carry encrypted text.

Install the updated messaging app on both phones. Earlier releases cannot join rooms with the new message timers. The iPhone host picks 15 or 35 seconds. For two Android phones, both must select the longer timer to get 35 seconds. Tap **Taps on** in the room to mute your own arrival feedback. Haptics depend on the device and its settings.

To check the files, run `sha256sum -c SHA256SUMS` on Linux or `shasum -a 256 -c SHA256SUMS` on macOS from this directory. A fresh development build creates a local test key and will have a different signature. Keep that key out of Git.
