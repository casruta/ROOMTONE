# Roomtone Nearby

Two short-range experiments for two consenting people. Each Android app uses Bluetooth Low Energy advertising and scanning in the foreground. They never request pairing, open a Bluetooth connection, use a tower, relay through a stranger or access Wi-Fi, cellular service, the internet, a camera, a microphone or a speaker.

| Want to try | Open on each phone |
| --- | --- |
| Turn your presence on and off, send timing patterns or measure burst reception | Roomtone Presence 0.4 |
| Exchange short encrypted texts in a temporary room | Roomtone Note 0.5 |
| Explore either idea on one computer without using Bluetooth | Roomtone-Nearby.html in a browser with JavaScript |

## First experiment

1. Use the same app and version on both Android 12 or later phones. They need BLE scanning and advertising. These test-signed APKs have no app-store review. Install only on your own test devices where sideloading is permitted. You can also build from the supplied source.
2. Turn on Bluetooth. Wi-Fi and mobile service can be off. Airplane mode works where Bluetooth can be enabled separately and wireless use is permitted.
3. In either app, **Check phone** reads Android's advertised capabilities. It asks for the Nearby devices permission group. It starts no scans or advertisements. Capability reports do not guarantee reception.
4. Pick two different, temporary names and a fresh six-digit room code. Enter your own name first and your partner's second. Reverse the names on the other phone. Keep **Use LE Coded** off on both for your first test.
5. In **Presence**, both tap **Start listening**. Only the phone that taps **Announce** starts sending. Look for **Signal seen** on the other phone. Tap **Go quiet** or wait six seconds. Observe the two-second delay. Swap roles. Doing this in both directions is the simplest test of mutual awareness.
6. Choose **Words** on both phones and tap **Here** on one. Try **Count** or **Checked** with the letter B. The receiver must use the same code. The signal contains no mode identifier. The sender sees progress and the listener sees its own interpretation.
7. In **Note**, choose 15 seconds (default) or select 35 seconds on both phones. Tap **Meet nearby**. Check the timer and compare the new six digits on both screens in person. Confirm only if they match. If they differ, end the trial. Keep both apps open. Send a test message such as “At the door?” and wait for a receipt. The other person can reply by tapping **Yes**.
8. **End** stops the session. Leaving the foreground, disabling Bluetooth or reaching the five-minute limit also ends it. Both apps keep the display awake during an active trial. They do not run a background service.

## Range

Begin at one metre. Confirm both directions. Tap **Range** on both. Reset the receiving phone, then use **Send 10 bursts** on the other. Allow about 50 seconds. Count how many bursts arrived and how many had an observed span of 0.5–2.5 seconds. Ten detections with only three readable spans is a usable presence signal and a poor timing channel. Reset before reversing direction. Count only the other phone's test.

Repeat at 10, 30, 50 or 100 metres outdoors where safe, then through an interior wall. Compare the same paths with LE Coded on both phones if supported. Keep orientation, height and pockets consistent. Use the Range worksheet in the offline page on a separate screen or after finishing the session. The worksheet remembers only the open page's current counts. It does not measure distance.

Neither prototype was tested on physical radios. A building, body, scan scheduler or antenna can change the result. Silence means that a matching signal has not been observed recently. It cannot establish that the other person left. Waiting can help when reception is intermittent. It cannot guarantee a 100-metre link.

## What travels and what disappears

**Presence** uses one fixed 128-bit service identifier per direction for the trial. The two names and room code select the identifier. Names, text, burst number and letter do not appear as fields in the announcement. Anyone close enough can see, time or copy the identifier. A six-digit code and names do not authenticate a person. Avoid sensitive signals.

| Mode | Timing | Ideal time for one item, including the final wait |
| --- | --- | --- |
| Count | A is two short bursts, B is three, Z is 27 | 14.0–126.5 s |
| Morse | Dots and dashes using 1.5 or 4.5 s bursts | 9.5–32.0 s |
| Checked | Four bursts and three gaps with two parity checks | 23.9–40.3 s |
| Words | Two bursts with a gap check for Here, Yes, No or Wait | 14.7–20.7 s |

Count and Morse use three-second gaps. Checked and Words use 2.1 or 5.1 seconds on and 2.5 or 4.7 seconds off. The receiver normally sees a shorter burst and a longer gap because it misses the edges. It accepts spans of 0.5–2.5 or 3.5–5.5 seconds and gaps of 2–4 or 4.5–6.5 seconds. In all modes two seconds without a report separates bursts, eight seconds ends a message and the result clears after 15 seconds or an earlier replacement. A pattern can be missed completely. Multiple errors can still give a different valid reading. No receipt is sent in Presence.

**Note** requires extended advertising and a reported capacity of at least 217 bytes. Each phone first broadcasts a hash that commits it to one ephemeral P-256 public key. It shows the key only once the other phone’s key is fixed, so someone in between cannot search for keys that make the digits match. The app then asks the two users to compare digits from the shared secret and transcript. HKDF-SHA-256 derives per-direction AES-GCM keys with separate labels. The application protects each note with a 128-bit tag. A five-byte authenticated header carries the type, a sequence number and a receipt number. Replies can confirm an earlier note. The app repeats the same sealed bytes for up to nine seconds. Receipt broadcasts last up to 3.3 seconds and can repeat. A delivered status means the partner app processed the note. A missing receipt leaves delivery uncertain. The app makes no claim about whether a human read a note.

**Message timers.** Use Note 0.5 on both phones. The timers and key commitments are part of the verified setup, so earlier versions cannot join. If the two people choose different times, both get 15 seconds. Each text counts down independently from when that phone sends or first receives it. A new message leaves the earlier ones visible until their own deadlines. The app rejects a paste over 160 UTF-8 bytes and retains the previous draft for review.

**Taps.** A new verified text briefly shows **New** and requests a gentle tap on supported devices. Tap **Taps on** in the room to mute your phone. Repeated frames cannot restart the timer, redisplay a text or cause extra taps. Android’s system settings may suppress haptics.

**Leaving.** Each phone clears its own session, including drafts, when you leave or after five minutes. In this Android-only experiment the devices exchange advertisements. One device going quiet cannot tell the other to erase its screen. Tap **End** on both phones to close both rooms immediately. No conversation, keys or identity profile are written to app storage. Android is asked to block screenshots, backups, autofill, content capture and personalized keyboard learning. These controls cannot guarantee erasure of memory, OS artifacts, keyboard data or copies made by a recipient.

Nearby radios can observe timing, identifiers and packet sizes. The room code is for filtering. Always compare the second number shown by Note. A previously unseen note could be delayed within the same live session. The protocol is experimental and unaudited. Use neither app for emergency, high-stakes or confidential communication. The web demo runs both simulated participants on one page. It does not communicate with the APKs. Browser copies or screenshots are outside its control.

## Android permissions

Both manifests request only BLUETOOTH_SCAN, BLUETOOTH_ADVERTISE and BLUETOOTH_CONNECT. Android groups these under Nearby devices. The last permission supports Bluetooth adapter access. Neither app calls a pairing, GATT connection or socket API. The scan declares neverForLocation. Android may filter some Bluetooth signals. Standard Presence uses legacy advertisements. Note always uses extended advertisements. The optional LE Coded mode needs both extended advertising and coded radio support at each end. It requests LE Coded on primary and secondary advertising channels and uses a compatible scan. It cannot force a particular range or coding factor.

## Source and tests

The source bundle contains the two Java apps, Android resources, source of the offline guide, embedded screenshots from Android simulations, measured software test outputs and a standalone timing simulator. No Android signing key, dependency binary, test library, local account or APK is included in the source bundle. The app builds use no Gradle or third-party runtime libraries.

From the extracted source directory, set ANDROID_HOME to an Android SDK containing platform 35 and build-tools 35.0.0. Use Bash, zip and OpenJDK 21 with the compiler module and keytool. ANDROID_JAR and BUILD_TOOLS may override the default locations. Build each app with the following commands.

```bash
bash roomtone-presence/build.sh
bash roomtone-note/build.sh
```

Each build creates a disposable test certificate under its own out directory. A clean build has a different signing identity from the downloadable APK. Keep the local key private and use a proper release process for any distribution beyond the experiment.

The core tests need only the JDK. The browser interoperability check uses Node.js 22 or newer with Web Crypto. It tests the same code embedded in the guide.

```bash
bash roomtone-presence/test.sh
bash roomtone-note/test.sh
node roomtone-note/tests/interop.mjs
java -cp roomtone-note/out/tests roomtone.note.InterruptionStudy
python3 nearby-guide/build.py
```

For optional Android framework tests, fetch the pinned Robolectric dependencies once with Python 3 and curl. They include Android 12 and 15 test frameworks and require several hundred megabytes. Skip the download if TEST_LIB and TEST_SDKS already point to the verified local libraries and SDK JARs.

```bash
python3 roomtone-presence/android-tests/fetch.py
export TEST_LIB="$PWD/roomtone-presence/out/testlib"
export TEST_SDKS="$PWD/roomtone-presence/out/sdks"
bash roomtone-presence/test-android.sh
bash roomtone-note/test-android.sh
bash nearby-guide/refresh.sh
```

The refresh step regenerates the simulation data, example screens and guide after core and Android tests. A fresh key comparison creates different sample digits. The web checks use Python Playwright and a local Chromium executable. Set CHROMIUM if it is not at /usr/bin/chromium. The tests supply the local HTML from memory with networking disabled.

```bash
python3 roomtone-presence/test_preview.py
python3 nearby-guide/test_guide.py
python3 nearby-guide/test_equivalence.py
```

The Evidence tab describes controlled errors, periodic sampling assumptions, limitations and source references. The equivalence test compares 10,742 simulated phone observations across 28 combinations of code and listening interval. The CSV files in nearby-guide/data contain numerical test results only. InterruptionStudy runs 200 deterministic, deliberately lossy sessions. The study adds blackouts, delayed packets, duplicates and one-way periods after both users confirm. It checks every delivery status against the other app’s observations and checks that received notes never reappear or receive extra time. Timing markers, user-interface tests and simulated radio schedules cannot replace a real range trial.

## Research behind the field test

- [Tsai and Chen, IEEE Access, 2021](https://doi.org/10.1109/ACCESS.2021.3129251) describe exchanging messages on Android devices using connectionless BLE legacy advertisements. Their published abstract supports feasibility on smartphones. It provides no 100 m guarantee for this experiment.
- [Collotta and colleagues, Bluetooth 5, section III.A](https://arxiv.org/abs/1711.00257) report about 120 m outdoors with line of sight and Nordic development boards. [García Ortiz and colleagues, section 3.1](https://doi.org/10.3390/electronics10222735) used extra antennas for connectionless outdoor tests. Neither experiment measured these Android apps.
- [Leith and Farrell, figure 2](https://arxiv.org/abs/2006.06822) observed that signal strength could increase with distance in an indoor setting. This is why the range tool counts observations and never claims to identify a distance or a room.
- [Android advertising](https://developer.android.com/reference/android/bluetooth/le/BluetoothLeAdvertiser) and [scan controls](https://developer.android.com/reference/android/bluetooth/le/ScanSettings.Builder) document the underlying permissions, radio modes and callbacks.
