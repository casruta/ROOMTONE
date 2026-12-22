<p align="center">
  <img src="docs/banner.png" alt="ROOMTONE" width="100%">
</p>

Roomtone lets two people nearby talk by text when there is no internet or phone service. It connects two iPhones directly over Bluetooth.

## How it works

1. **Before you’re offline,** agree on a room name and, if you like, a password. The app can share them for you and remembers them.
2. **When you need it,** one person creates the room. The other joins with the same name and password.
3. **Talk.** Messages stay on screen until you leave the room. Roomtone warns you when the signal gets weak and tells you when you’re out of range. Keep writing if you like. Your messages go out when you’re close again.

Room names are forgiving, so “Blue Tent” and “bluetent” are the same room. Passwords must match exactly. A room holds two people.

To see it without installing anything, download [the demo page](docs/demo.html) and open it in a browser.

## Good to know

- **Distance.** Bluetooth reaches people nearby, not across town. Walls and pockets shorten it. The range of this app has not been measured yet.
- **Keep it open.** Messages arrive while Roomtone is on screen. If you switch apps or lock the phone, the other person sees that you’re away, and the chat picks up when you return.
- **Privacy.** Messages are encrypted between the two phones and are cleared from your phone when you leave. There are no accounts or servers.
- **Status.** This is a prototype. The logic is tested in simulation, but the app has not been built in Xcode or tried on real phones. Do not count on it in an emergency.

## Install

You need a Mac with Xcode 15 or later, an Apple Account and two iPhones with iOS 16 or later.

1. Open **Roomtone.xcodeproj**.
2. Select the **Roomtone** target, then **Signing & Capabilities**. Choose your team and replace `org.example.RoomtoneNearby` with a bundle identifier of your own.
3. Connect an iPhone, trust the Mac and choose the phone at the top of the window. Turn on **Developer Mode** on the phone if asked, under Settings → Privacy & Security.
4. Press **Run**. Repeat for the second iPhone.

With a free Apple Account, the app stops opening after about a week and has to be installed again. Do that before you travel. Sharing it through TestFlight or the App Store needs a paid developer account.

Then try the [two-phone test](docs/two-phone-test.md).

## Code

It is written in Swift with Apple’s own frameworks and nothing else.

| Folder | What it holds |
| --- | --- |
| `App` | Screens, the Bluetooth connection and what the phone remembers |
| `Sources/RoomtoneCore` | Rooms, keys, messages and delivery, without any Bluetooth |
| `Tests` | Tests for the core |
| `Tools` | A simulated Bluetooth harness, the demo test and a build check for the Mac |
| `docs` | The demo page, the two-phone test and [what has been tested](docs/testing.md) |

On a Mac, `bash Tools/check-mac.sh` builds the app without signing and runs the app’s tests.
