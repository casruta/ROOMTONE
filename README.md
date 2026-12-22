<p align="center">
  <img src="banner.png" alt="ROOMTONE" width="100%">
</p>

Roomtone lets two nearby people exchange short, encrypted messages over Bluetooth without Wi-Fi or cell service. You each choose a temporary name and compare a six-digit number on your screens to verify the connection. Each message holds up to 160 bytes of text, and a receipt tells you when it reaches the other phone. Most messages disappear after 15 seconds, and Roomtone keeps no chat history.

## Try it with two phones

| Phones | What to use |
| --- | --- |
| Two iPhones | [Roomtone for iOS 16+](Roomtone-iOS/README.md) on both. Choose **Host** on one and **Join** on the other. |
| iPhone and Android | Host on the iPhone and use [Roomtone Join](downloads/Roomtone-Join.apk) on Android 12+. |
| Two Android phones | Install [Roomtone Note](downloads/Roomtone-Note.apk) on both. Both need Android 12+ and [extended Bluetooth advertising](Roomtone-Nearby/Roomtone-Nearby-README.md). |

Start a metre apart with Bluetooth on and both apps open. Enter the same room code and swap the names on the second phone. Compare the **new** number in person before confirming. Send “OK” in both directions. A missing receipt leaves delivery uncertain.

**Prototype status.** The iPhone project requires a Mac, Xcode and signing. The [Android downloads](downloads/) are test builds. Software tests cover message exchange and expiry. The iPhone app still needs an Apple SDK build, and real phones are needed to measure range. Use harmless text for testing.

[Offline demo](Roomtone-iOS/Documentation/Roomtone-iPhone.html) · [Field test](Roomtone-iOS/Documentation/Field-test.md) · [Verification](Roomtone-iOS/Documentation/Verification.md) · [Earlier experiments](archive/)
