# Android test builds

Use these test-signed APKs only on your own Android 12+ devices. They require Bluetooth, and the apps must stay open. Installation from a local file may be restricted on managed devices.

| Package | Partner | Source |
| --- | --- | --- |
| [Roomtone Join](Roomtone-Join.apk) | An iPhone hosting a Notes session | [Join](../Roomtone-iOS/Companion/) |
| [Roomtone Note](Roomtone-Note.apk) | Another Android phone running Note, both with extended advertising | [Note](../Roomtone-Nearby/roomtone-note/) |
| [Roomtone Presence](Roomtone-Presence.apk) | Another Presence app, including iPhone Presence with LE Coded off on Android | [Presence](../Roomtone-Nearby/roomtone-presence/) |

Join and Note use different Bluetooth methods. Presence tests detection and timing patterns. It does not carry encrypted text.

To check the files, run `sha256sum -c SHA256SUMS` on Linux or `shasum -a 256 -c SHA256SUMS` on macOS from this directory. A fresh development build creates a local test key and will have a different signature. Keep that key out of Git.
