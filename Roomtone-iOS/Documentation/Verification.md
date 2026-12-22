# What was tested

Version 0.4 was checked on Linux with Swift 6.1.3, using Apple’s open-source Swift Crypto in place of CryptoKit. **It has not been built with Xcode or tried on real phones.** Battery use and range are unknown.

| Check | Result |
| --- | --- |
| Core tests | 12 passed. They cover room names, passwords, long messages, damaged and repeated data, leaving, and keys changed by someone in between. |
| Rooms with dropouts | 128 simulated rooms with lost, late and repeated data. All 8,976 messages arrived once and in order. |
| Two simulated phones | The real app model and Bluetooth code against stand-ins for Core Bluetooth. Covers meeting, wrong passwords, chatting, weak signal, going out of range, switching apps, restarting, leaving and Bluetooth turned off. |
| Screens | Type-checked against stand-ins for SwiftUI. How they look on a phone has not been checked. |
| Demo page | Works in Chromium at three widths with no network. |

## How two phones connect

The phone that creates the room advertises an identifier made from the room name. The joining phone looks for that identifier and opens one Bluetooth connection. Longer data travels in parts that fit the connection.

Each phone makes a fresh key. It first sends a promise of that key, and shows the key only when the other phone’s key can no longer change. The two keys, the room and the password produce the encryption keys and the safety number. The joining phone has to show that it knows the password before the other phone replies with a name.

Every message has a number and is sent again until the other phone confirms it. Repeats are never shown twice. If the connection drops, the same keys and numbers carry on when it returns. If one app was restarted, the phones meet again with new keys.

## How it knows the range

The phone that joined measures the Bluetooth signal every two seconds and smooths the readings. It warns at −88 dBm, clears the warning at −82 dBm and tells the other phone. These numbers are starting points and need tuning on real phones. Three seconds after a connection drops, both phones say the other is out of range. A phone also says when it goes to another app, so that is not mistaken for distance. A phone that runs out of battery or closes the app suddenly still looks out of range.

## Limits

- The room name is not secret. Someone nearby could work out a common name from what the phone advertises.
- A short password keeps other people out of the room. It is not strong protection against a skilled attacker nearby. Compare the safety number if that matters.
- The design has had no independent security review.

## Run the checks

```sh
swift test
bash Tools/exercise-radio.sh
python3 Documentation/test_demo.py
```

On Linux, set `ROOMTONE_CRYPTO_PATH` to a local copy of swift-crypto 3.8.0 to work offline. The demo check needs Python Playwright and Chromium, with `CHROMIUM` set to its location if needed.
