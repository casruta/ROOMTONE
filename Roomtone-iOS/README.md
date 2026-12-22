# Roomtone for iPhone

A foreground Bluetooth messenger for two nearby people. Notes opens first. Each person chooses a name. There are no accounts, servers, cellular calls, Wi-Fi sessions, audio signals or AI services. The app is written in Swift and SwiftUI and uses Apple's Core Bluetooth and CryptoKit frameworks.

**This is an unsigned Xcode project for iOS 16 or later.** It has not been built with the iOS SDK, signed or tested on physical phones. The software checks are described in [Verification](Documentation/Verification.md). Start with harmless test text. Do not rely on the prototype for emergencies or confidential conversations.

## Which app goes on each phone?

| Trial | First iPhone | Second iPhone | Android 12+ as second phone |
| --- | --- | --- | --- |
| Notice each other, exchange timing patterns, measure reception | Roomtone → Presence | Roomtone → Presence | Roomtone Presence 0.4, with LE Coded off |
| Exchange short encrypted text | Roomtone → Notes → Host | Roomtone → Notes → Join | Roomtone Join 0.3 |

Use version 0.3 on both phones. Earlier builds cannot join because the key check changed. Both iPhones use the same project. The separate Android Roomtone Note app uses extended advertisements and cannot join the iPhone notes room. The optional Android companion is included as source under `Companion`. Its APK is a separate test download.

**Try it on one screen first.** Open [the offline walkthrough](Documentation/Roomtone-iPhone.html) in a current browser. It simulates both participants on one page. It uses no Bluetooth. If a file viewer disables scripts, the installation guide remains readable. A browser with Web Crypto is required for the simulated notes.

## Install on an iPhone

1. Unzip the source on a Mac. Use Xcode 15 or later with support for the phone's iOS version. Open **Roomtone.xcodeproj**. The separate Package.swift is for portable tests.
2. In Xcode Settings → Accounts, add your Apple Account if needed. Choose the blue Roomtone project, then the **Roomtone** app under Targets.
3. In **Signing & Capabilities**, leave **Automatically manage signing** on and select your team. Use a unique bundle identifier in place of `org.example.RoomtoneNearby`. A personal team may be available for local development. Apple can require periodically rebuilding personal-team installs.
4. Connect the iPhone to the Mac, unlock it and trust the Mac. Select the iPhone as the run destination. If prompted, enable **Developer Mode** under Settings → Privacy & Security on that phone and complete the restart and confirmation.
5. Choose Product → Run. Repeat on the other iPhone if using two. Signing and installing can require internet access. The Bluetooth trial itself works without a network service by design.

For an unsigned compile check on a Mac, run `bash Tools/check-mac.sh` from the project folder. It attempts simulator and device builds and runs software tests. A real radio trial needs physical devices. There is no App Store or TestFlight listing or installable iPhone package in this download.

[Apple's device setup instructions](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices) · [Developer Mode](https://developer.apple.com/documentation/xcode/enabling-developer-mode-on-a-device)

## First trial

Turn on Bluetooth on each device. Wi-Fi and mobile service can be off. Where permitted, try airplane mode and turn Bluetooth back on. Start a metre apart. Keep both apps in front, with both screens unlocked. The app requests Bluetooth access on first use. **Check Bluetooth** reads the radio state without advertising or scanning.

Choose a fresh six-digit room code. If one person enters Sana and Arun, the other enters Arun and Sana. Use short, distinct names. The name and room code filter nearby signals. Anyone who knows or guesses them can imitate the Presence signal.

### Notes

One iPhone selects **Host** and chooses **15 seconds** (default) or **35 seconds** per text. The other phone chooses **Join**. Check the timer and compare the new number shown on both screens in person. Both people should tap **The numbers match** only when all six digits agree. End if unsure. The meeting closes if verification takes more than 90 seconds.

Type a note or tap a word. **Each message is limited to 160 UTF-8 bytes**. That is 160 ASCII characters, 80 precomposed é characters or 40 four-byte emoji. Some visible symbols combine several characters. The live counter measures bytes. An oversized edit leaves the old draft in place and blocks sending until you review or edit it. A 50 KB or 75 KB paste is rejected in full. There is no file transfer or automatic splitting into multiple notes.

Each text counts down separately from the moment it appears on that phone. Quick follow-ups leave earlier messages visible until their timers run out. A receipt means the other app processed the note. With no receipt, delivery is unknown. A retry never restarts the timer or brings an expired message back.

**Gentle tap on new messages** is on by default. The receiving phone requests one light tap per new verified text and briefly labels it **New**. Sending, receipts and retries stay silent. Tap **Taps on** to mute your phone for this room. The setting resets when you end the room. Haptics depend on hardware and system settings. There is no beep, push notification or lock-screen preview.

The room lasts at most five minutes from the start of setup on each phone, including verification. Sending stops when there is too little time for another full countdown. **End** clears the local room, including drafts, immediately. The partner’s phone clears on detecting a disconnect or at its own deadline. Both people can tap **End** to clear both screens immediately.

### Test note delivery over distance

Meet and verify up close first. Open **Delivery check** on both phones. At each distance, tap **Reset** on both. Send **OK** five times from one phone, waiting for its receipt or the unknown status each time. Compare the sender’s confirmed count with the other phone’s received count. Repeat in reverse. The most recent receipt delay includes any retries. It does not measure distance. These local counters include every note and clear on exit. The meter sends nothing until someone taps Send.

Try a clear path at 1, 10 and 30 metres. Try 50 and 100 metres outside if safe. Keep phones out of pockets. Record each result before moving farther. Start new trials up close when needed. A broken link ends the session. There is no store-and-forward queue. A lost receipt can leave one phone reporting fewer confirmations than the other phone’s received count.

### Presence

Both tap **Start listening**. On one phone tap **Announce**. Look for **Signal seen** on the other. Tap **Go quiet** or wait six seconds. The other screen waits two seconds after the last observation before showing quiet. Swap roles.

Choose the same code on both phones. Try **Words → Here** or **Count → B**. The mode is selected separately on each phone and does not travel in the signal. After eight quiet seconds the receiver displays its reading for 15 seconds. A missing burst can turn B into A. Checked and Words add timing checks. No timing method guarantees a correct reading or delivery receipt.

### Range

Select **Range** on both phones. Reset the receiver and tap **Send 10 bursts** on the other phone. Allow about 50 seconds. Swap directions and repeat. Record both counts for each direction. Try 1, 10 and 30 metres, then 50 or 100 metres outdoors where appropriate. A wall is a separate trial. [The field sheet](Documentation/Field-test.md) has spaces for the results.

A phone can detect many bursts while receiving too few reports to interpret their duration. The app counts observations and does not estimate distance. Neither a specific indoor radius nor 100 metres has been verified. A lack of reports cannot establish that someone left.

## Privacy and limits

**End**, losing the foreground, Bluetooth interruption or the five-minute deadline clears active session state. The app disables automatic screen sleep during a trial. There is no app conversation database, profile, key archive, analytics or cloud sync. iOS may keep system or keyboard artifacts. Clearing app state cannot guarantee memory erasure or prevent another person from photographing or recording a message.

Presence advertises a visible, copyable service identifier. Notes use one temporary Bluetooth connection with encrypted messages after mutual confirmation. Nearby radios may still observe identifiers, timing and packet sizes. The protocol is experimental and unaudited. [Implementation and tests](Documentation/Verification.md) explain the different transports, failure handling and reproducible checks.
