<p align="center">
  <img src="banner.png" alt="ROOMTONE" width="100%">
</p>

Roomtone opens a temporary Bluetooth chat for two nearby people, even without Wi-Fi or cell service. Choose your own names, compare six digits in person and exchange encrypted texts of up to 160 bytes. A gentle tap signals each new message, and each text disappears after 15 or 35 seconds. The room closes after five minutes or when you leave. Roomtone saves no chat history.

## Try it with two phones

| Phones | What to use |
| --- | --- |
| Two iPhones | [Roomtone for iOS 16+](Roomtone-iOS/README.md) on both. Choose **Host** on one and **Join** on the other. |
| iPhone and Android | Host on the iPhone and use [Roomtone Join](downloads/Roomtone-Join.apk) on Android 12+. |
| Two Android phones | Install [Roomtone Note](downloads/Roomtone-Note.apk) on both. Both need Android 12+ and [extended Bluetooth advertising](Roomtone-Nearby/Roomtone-Nearby-README.md). |

Update both phones before testing. Start a metre apart with Bluetooth on and both apps open. Enter the same room code and swap the names on the second phone. The iPhone host chooses the timer. For two Android phones, both must select 35 seconds for the longer timer. Compare the **new** number and timer in person before confirming.

Send “OK” twice, waiting for each receipt. Both messages should be visible at once, each with its own countdown. **Taps on** mutes incoming taps on your phone when pressed. The other person’s settings stay the same. A receipt confirms that the other phone processed the message. It cannot tell you whether the person read it.

**Prototype status.** The iPhone project requires a Mac, Xcode and signing. The [Android downloads](downloads/) are test builds that predate the current key check. [Rebuild them from source](downloads/README.md) to connect with this version. Software tests cover message exchange and expiry. The iPhone app still needs an Apple SDK build, and real phones are needed to measure range. Use harmless text for testing.

[Offline demo](Roomtone-iOS/Documentation/Roomtone-iPhone.html) · [Field test](Roomtone-iOS/Documentation/Field-test.md) · [Verification](Roomtone-iOS/Documentation/Verification.md) · [Earlier experiments](archive/)
