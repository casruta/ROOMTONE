# What was checked

## Scope

The iPhone application is an unsigned SwiftUI project. Development checks ran on Linux with Swift 6.1.2 in Swift 5 language mode, Apple's open-source Swift Crypto 3.8.0, OpenJDK 21 and the Android 35 SDK. The app target itself imports CryptoKit and other system frameworks and requires no third-party package. The iPhone-specific source was parsed with Swift. Its logic also passed a local type check with substitutes for unavailable Apple frameworks. The actual Apple SDK, Xcode, iPhone signing, iOS screenshots and physical Bluetooth tests were unavailable. Neither range nor iPhone advertising cadence has been measured.

| Check | Result |
| --- | --- |
| Xcode project, scheme, catalogs, plist and privacy manifest | Project parsed, 13 Swift files and two resources in the app target. No test harness in the target. |
| Swift XCTest suite with Android reference | 18 tests passed. All 10,742 timing outcomes matched the Java implementation, including rejection and wrong-letter cases. |
| Swift and Java peer processes | 32 two-way sessions. Both timers, both key orderings, both commitment orders, comparison digits, explicit approval, UTF-8 text, standalone and carried receipts, and maximum-size transfers matched. |
| Swift interruption trials | 128 test sessions. Of 3,676 notes sent, 2,877 were observed and 1,853 acknowledged. No false acknowledgement, redisplay or timer extension was seen. |
| Swift controller and Bluetooth delegates | Simulated manual visibility, unmatched room, overflow list, all codes, ten bursts, missing callbacks, queue pressure, wrong subscriber, timeouts, stalled writes and cleanup passed. |
| Android 12 and 15 framework tests | **Last run on 0.2, before key commitments.** Eight tests passed using Robolectric with a separate Swift host process. They exercised simulated scans, writes and notifications, a 35-second room, independent expiry, tap requests, muting and cleanup. The maximum note took 11 values on the minimum link and one on a 182-byte link. |
| Android companion package | **Last built as 0.2.** Built for Android 12+, checked alignment and test signature. The manifest requests Bluetooth scan and connect only. |
| Offline walkthrough | Exercised at widths of 320, 390, 620 and 1,024 pixels in Chromium offline. No external requests. Setup guide accessible with scripts disabled. |

Version 0.3 changed the key check described under [Notes](#two-bluetooth-paths). The Swift, Java, Web Crypto, simulated Bluetooth and walkthrough checks were repeated with Swift 6.1.3. A test acts as someone relaying between the phones. It commits to a key on each side, collects both real keys, then searches for replacements that would make the two screens show the same six digits. Version 0.2 accepted such a pair. Version 0.3 refuses it, and the committed keys leave the screens showing different numbers. Another 200 setups lose 85–97% of frames and still finish within the 90-second limit.

A separate 200-session Java stress test produced 7,449 sent notes, 5,705 processed notes and 4,133 confirmed deliveries. No false receipt, redisplay or extended timer was observed.

The timing and interruption schedules deliberately include losses. Their numbers are software consistency checks. They cannot predict reception percentages, latency or distance for any phone.

## How little data travels

A note contains 1–160 UTF-8 bytes of single-line text. The app rejects oversized edits in their entirety and rechecks the size before sending. The tests include 160 and 161 bytes, 50,000 and 75,000 bytes, multi-byte characters and unspaced text. The live counter measures the text. The app does not send drafts, model prompts, attachments or typing events.

The header uses 5 bytes and the AES-GCM authentication tag uses 16 bytes. The adapter checks the value size supported in each direction. If the whole protected frame fits, it goes in one value with no fragment headers. Otherwise it uses up to 18 bytes of payload and a 2-byte transfer and index header per value.

| Text or control | Protected frame | 182-byte link, values / total bytes | 20-byte link, values / total bytes |
| --- | ---: | ---: | ---: |
| OK | 23 | 1 / 23 | 2 / 27 |
| Yes | 24 | 1 / 24 | 2 / 28 |
| Here | 25 | 1 / 25 | 2 / 29 |
| 160-byte maximum text | 181 | 1 / 181 | 11 / 203 |
| Receipt | 21 | 1 / 21 | 2 / 25 |

A Bluetooth value can itself span several radio packets. The table excludes the handshake, lower-layer overhead and retries. A smaller number of writes can reduce waiting and queue pressure. It cannot increase transmit power. No special range or PHY is assumed.

An iPhone host uses the subscribed central’s reported maximum notification size. A joining iPhone uses the smaller of the write limits with and without response to avoid long writes, and still requests a response. Android asks for an MTU of 185 and uses the reported result minus three bytes. It falls back to 20-byte values on refusal or timeout. Test cases cover 12 value sizes, the 21–181 byte envelope range, either direction, and missing fragments. Every valid envelope has at least 21 bytes. A complete larger value resets any partial transfer. The receiver still authenticates all protected messages before displaying them.

The **Delivery check** counts actual sent, processed and acknowledged notes, keeping the most recent receipt delay only. It creates no measurement traffic of its own. The **Send OK** button is a regular two-byte note. Resetting the counters never clears a message, extends a timer or resends anything. A receipt arriving late can update the most recent visible note. Duplicate receipts cannot increase the count. Old receipts after reset do not carry into the next test.

**Display time.** The iPhone host chooses 15 or 35 seconds. The joiner accepts either. Each device’s maximum is the first byte of its 92-byte introduction. The two introductions contribute to the keys and comparison digits. The shorter duration applies on both sides. This adds no bytes to a text. A new service identifier keeps earlier builds out of these rooms.

Each text has its own sequence number, arrival time, delivery status and deadline. Each phone starts its countdown at send or first verified arrival. The two clocks need no synchronization. A room expires five minutes after that phone starts hosting or joining, including the time to compare digits. Sending requires enough time for the full countdown. A late arrival can have less time because room closure takes priority. Expired text is removed from the in-memory list, and a repeated frame cannot show it again.

**Arrival feedback.** Only the first successful receipt of a new verified text triggers the local callback. With taps enabled the iPhone app calls `UIImpactFeedbackGenerator(style: .light)` on the main queue. No text is passed into the callback. Incoming bubbles show **New** for two seconds even when taps are muted. Tests count callback invocations for consecutive identical texts, retries, a missing receipt, muting and room closure. The offline walkthrough shows a visual tap marker. Actual haptic strength and timing require physical devices.

## Two Bluetooth paths

**Presence.** Both apps scan for a specific 128-bit service UUID. Each direction has a different value derived from two normalized names and a six-digit room code. The app requests duplicate reports and times when they arrive. It starts and stops advertising one fixed marker for that direction. It never opens a GATT connection for Presence. There is no hidden data in the message timing beyond the chosen on and off pattern. The identifier is deterministic and easy to copy. It gives no assurance of identity or physical room boundaries.

| Code | Encoding | Nominal time including final silence |
| --- | --- | --- |
| Count | A = 2 bursts, B = 3, Z = 27 | 14–126.5 s |
| Morse | 1.5 or 4.5 s on, 3 s off | 9.5–32 s |
| Checked | 4 bursts and 3 gaps with 2 parity checks | 23.9–40.3 s |
| Words | 2 bursts and a gap check for Here, Yes, No or Wait | 14.7–20.7 s |

Two seconds without an observation separate bursts and eight finish a pattern. Checked and Words transmit for 2.1 or 5.1 seconds with 2.5 or 4.7 second gaps. Observed short and long spans must be 0.5–2.5 or 3.5–5.5 seconds. Observed gaps must be 2–4 or 4.5–6.5 seconds. Sampling can shorten a span and lengthen a gap. iOS schedules radio activity and can omit or delay reports. Because the mix of timing and detection matters, the range meter reports both burst count and readable spans.

**Notes.** Apple's public peripheral API supports local name and service UUID keys for advertising. The earlier Android Note format uses extended service data. The iPhone instead advertises a room service, accepts one subscriber, stops advertising and exchanges application data over one GATT link. A joining iPhone or Android companion writes with a response. The host sends targeted notifications and observes queue backpressure. Neither app initiates system pairing. Removing the host service stops Roomtone traffic. iOS controls the lifetime of the underlying radio link.

The two parties generate fresh P-256 keys. Before showing its key, each phone sends a 33-byte commitment: a type byte and a SHA-256 hash covering its room identifier, timer and public key. A phone reveals its own key only after the other phone’s key is fixed, by a commitment or by the key itself arriving first. The first commitment stays, and a key that does not match it is ignored. Without this step someone relaying between the phones could try about a thousand keys on each side until the six digits matched. With it they get one guess in a million per attempt. ECDH, HKDF-SHA-256, a transcript and separate labels provide two AES-GCM keys and a six-digit number to compare in person. Each app requires both approvals. This custom protocol is experimental and has no independent security review. Nearby observers can record identifiers, timing and sizes. A code alone cannot protect against impersonation.

A note's authenticated five-byte header carries its type, sequence and latest receipt number. The session reuses sealed bytes on retry. The app can resend for up to nine seconds. A valid receipt or a reply carrying a receipt confirms processing. Missing receipts leave the status uncertain. An unobserved message may arrive late in a live session. Nothing proves a human read it.

## Reproduce the checks

Start in the extracted Roomtone-iOS folder. A Mac with Xcode 15+ can check the native target and run local tests without signing.

```sh
bash Tools/check-mac.sh
```

For independent protocol checks, use Swift 5.9+ and a JDK with the compiler module. The Linux test build uses Swift Crypto via Swift Package Manager. Set ROOMTONE_CRYPTO_PATH to a local swift-crypto 3.8.0 checkout for offline use. The Apple app target has no package dependency.

```sh
bash Tools/check-android.sh
bash Tools/exercise-radio.sh
java -cp Companion/out/tests roomtone.join.InterruptionStudy
```

The first command regenerates the Java signal cases, checks the fixture, runs the Android peer tests and enables the Swift/Java process test. Plain `swift test` skips that optional process test if ROOMTONE_CLASS_PATH is unset. The second command builds a separate test program from the production adapter and model with deterministic stand-ins for unavailable Bluetooth devices. The third runs the Java exchange against a simulated delivery schedule.

The optional Android framework tests use the pinned dependencies in Companion/android-tests/dependencies.lock. Fetching them needs network access and several hundred MB. Skip the download if TEST_LIB and TEST_SDKS already point to the libraries and Android framework jars. To build the Android companion use Bash, OpenJDK 21, zip and Android SDK platform 35 with build-tools 35.0.0. Set ANDROID_HOME first.

```sh
python3 Companion/android-tests/fetch.py
bash Companion/test-android.sh
bash Companion/build.sh
```

Companion/out/Roomtone-Join.apk is a test package. Building from fresh source creates a different local test key. Keep keys private. The project contains no signing identity. Use only your own authorized test devices.

The optional walkthrough check uses Python 3, Playwright and Chromium. Override CHROMIUM if its executable is elsewhere.

```sh
python3 Documentation/Walkthrough/build.py
python3 Documentation/Walkthrough/test.py
```

## References

- [Apple on advertising keys, overflow and foreground limits](https://developer.apple.com/documentation/corebluetooth/cbperipheralmanager/startadvertising(_:))
- [Apple on duplicate discovery reports](https://developer.apple.com/documentation/corebluetooth/cbcentralmanagerscanoptionallowduplicateskey)
- [Apple on transferring data between Bluetooth LE devices](https://developer.apple.com/documentation/corebluetooth/transferring-data-between-bluetooth-low-energy-devices)
- [Apple’s impact feedback generator](https://developer.apple.com/documentation/uikit/uiimpactfeedbackgenerator)
- [Apple on Core Bluetooth background behavior](https://developer.apple.com/library/archive/documentation/NetworkingInternetWeb/Conceptual/CoreBluetooth_concepts/CoreBluetoothBackgroundProcessingForIOSApps/PerformingTasksWhileYourAppIsInTheBackground.html)
- [Tsai and Chen on Android connectionless BLE messaging, 2021](https://doi.org/10.1109/ACCESS.2021.3129251)
- [Leith and Farrell on Bluetooth measurement variability indoors, 2020](https://arxiv.org/abs/2006.06822)
