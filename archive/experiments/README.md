# Roomtone experiments

Three independent, offline, two-person Android prototypes. Pick the same build on both phones. The standalone Roomtone Light HTML page can also interoperate with the Light APK in browsers that support its camera and Web Crypto requirements. The Silent HTML preview simulates both ends in a single page.

Open Roomtone-Guide.html for the research, partner verification, limitations and a physical test plan. The APKs target Android 15 and declare Android 8 as the minimum. They have been exercised with simulations only. There is no iOS native build. Use harmless data and consenting partners. These are unsigned-by-store prototypes with local test signing certificates. They are unsuitable for emergencies or highly sensitive conversations.

## Choosing a build

- **Silent** is native Java. It uses Android’s authenticated Bluetooth Classic RFCOMM socket on two already paired phones. Enable Bluetooth separately if in airplane mode. Both choose their phone partner. One waits, the other joins, and both confirm names and digits. Each chat frame has a two-byte header and 0–512 bytes of UTF-8, followed by a two-byte receipt in the other direction. Yes, No, Wait and the dot each have an empty body. The Bluetooth stack has its own overhead.
- **Light** uses the live camera and display. The Android wrapper loads one bundled document and requests camera access only. Use a recent system WebView. Its browser counterpart needs a secure context with getUserMedia and Web Crypto. Downloaded HTML previews may not support these APIs. The sender’s temporary QR is visible for the message lifetime. The receiver needs to scan before expiry. Use synchronized clocks.
- **Tap** uses Android NFC reader mode and foreground-controlled host card emulation for one custom, non-payment application identifier. Both phones must support NFC and HCE and have a current Android System WebView. The Hold role remains the same for the session. One NFC exchange transfers a frame in each direction. The maximum plaintext per person is 108 UTF-8 bytes. Clocks should agree within a few seconds. A partial NFC exchange can leave only one screen updated.
- **Light and Tap** use separate formats. Both use built-in Web Crypto with ephemeral P-256 ECDH keys, HKDF-SHA-256 and AES-GCM. User-entered names and temporary public keys travel in the initial exchange. Compare the six digits in person before confirming. These are experimental, unaudited protocols. The app never tries to establish a legal or account identity.

## Retention

These apps never create conversation files, databases, user accounts or notification logs. Ending a session, app pause or page exit releases the session state. Text disappears independently, after at most 45 seconds of display. Operating system artifacts, process memory, recordings, keyboards, and other participants remain outside any proof of erasure. Android retains paired Bluetooth devices until unpaired in Settings. Android builds use FLAG_SECURE and disable backups. The HTML pages have no screenshot protection.

## Source and reproducibility

The build uses Bash, OpenJDK 21, zip, Android platform 35 and Android build tools 35.0.0. Set ANDROID_HOME to the SDK root. BUILD_TOOLS and ANDROID_JAR may override the default paths. There is no Gradle or remote service dependency in the apps. The source ZIP deliberately excludes test signing keys, downloaded test libraries and intermediate output. Each build creates a disposable development key at out/test.p12 on first use, for testing only. A local rebuild will have a different signing identity. Never use the test key for a production release.

From the root of the unpacked source ZIP with the SDK configured, run the following.

```bash
bash roomtone-silent/build.sh
bash Roomtone-Light/android/build.sh
bash Roomtone-Tap/build.sh
```

The APKs appear in the respective out directories. Roomtone Light includes a prebuilt HTML file whose embedded QR libraries and licenses are provided in the file. To rebuild it from source with Node.js 22+ and npm, run the following before building the Light APK.

```bash
(cd Roomtone-Light && npm ci --ignore-scripts && node build.js)
```

## Tests

Use the following commands from the unpacked source ZIP. The first uses only the JDK. The second fetches and checks the optional Robolectric 4.14.1 dependencies, including Android 8, 12 and 15 framework JARs. This is about 610 MiB of test dependencies, excluded from the apps. Rebuild the APKs first so the Light and Tap tests can read their bundled assets. The Robolectric tests use simulated Bluetooth, WebView, NFC and Android lifecycle facilities. They do not exercise physical antennas, secure pairing firmware or device cameras.

```bash
bash roomtone-silent/test.sh
python3 roomtone-silent/android-tests/fetch.py
bash roomtone-silent/test-android.sh
bash Roomtone-Light/android/test.sh
bash Roomtone-Tap/test.sh
python3 roomtone-silent/guide/build.py
```

The page tests use Playwright for Python with Chromium. Set CHROMIUM to the path of your local Chromium if needed. The tests fulfill a local document from memory and disable network requests. Light passes actual QR bitmaps through artificial camera streams. Tap supplies a simulated native bridge. Its native packet exchange is tested separately. The guide includes sample screens generated by the Silent Android test.

```bash
python3 roomtone-silent/preview/test_preview.py
python3 Roomtone-Light/test_light.py
python3 Roomtone-Tap/test_tap.py
```

The real-world test still requires two compatible physical phones. Recheck both directions, message lifetimes, lifecycle clearing and lost contact. Use the guide’s scorecard to measure delivery in the intended building. Changing a room, phone model, display brightness or phone case can change the outcome.
