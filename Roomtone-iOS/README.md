# Roomtone for iPhone

Text chat for two nearby iPhones over Bluetooth, for iOS 16 or later. It is written in SwiftUI with Apple’s own frameworks and has no other dependencies.

## Install

You need a Mac with Xcode 15 or later and an Apple Account.

1. Open **Roomtone.xcodeproj**.
2. Select the **Roomtone** target, then **Signing & Capabilities**. Choose your team and replace `org.example.RoomtoneNearby` with a bundle identifier of your own.
3. Connect an iPhone, trust the Mac and choose the phone at the top of the window. Turn on **Developer Mode** on the phone if asked, under Settings → Privacy & Security.
4. Press **Run**. Repeat for the second iPhone.

With a free Apple Account, the app stops opening after about a week and has to be installed again. Do that before you travel. Sharing it through TestFlight or the App Store needs a paid developer account.

## Use

One person chooses **Create a room**, the other **Join a room**. Both enter their own name, the room name and the password if there is one. Allow Bluetooth the first time. Wi-Fi and phone service can be off. In airplane mode, turn Bluetooth back on.

- **Wrong password:** the person joining is told right away and can try again.
- **Weak signal:** both phones show a warning before the connection drops.
- **Out of range:** both phones say so after about three seconds without a connection, with a tap if taps are on. Messages wait and are sent later.
- **Another app in front, or a locked phone:** the other person sees that you’re away. The chat picks up when you return to Roomtone.
- **Leaving:** the conversation is cleared from your phone. The room details stay for next time.

A message can hold about 1,000 letters, or fewer in some languages and with emoji. The menu in a room has a switch for the gentle tap on new messages. It also shows a safety number. If both phones show the same number, nobody is in between.

## Code

| Folder | What it holds |
| --- | --- |
| `App` | Screens, the Bluetooth connection and what the phone remembers |
| `Sources/RoomtoneCore` | Rooms, keys, messages and delivery, without any Bluetooth |
| `Tests` | Tests for the core |
| `Tools` | A simulated Bluetooth harness and a build check for the Mac |

On a Mac, `bash Tools/check-mac.sh` builds the app without signing and runs every test.
