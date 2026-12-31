# Bridge

Bridge connects an Android phone to a Mac over the local network, with no account and no server in between.

**Status:** early development. There are no downloads yet, only the source code.

## Features

- [x] Pair once with a QR code
- [x] See the phone's battery level in the Mac menu bar
- [x] Ring the phone from the Mac, even when it is on silent
- [x] Open by itself when you log in to the Mac, with a switch in the settings to turn it off
- [x] Send files in both directions without accepting each transfer, and whole folders from the Mac
- [x] Copy a text or an image on one device and paste it on the other
- [x] Open on one device a web page that is on the other
- [x] See on the Mac the one-time codes that arrive at the phone
- [x] See and control the music playing on the phone
- [x] See on the Mac the notifications of the apps you choose, and answer messages from there

## Try it

You need a recent Xcode (this was made with 27.3), and Android Studio or the Android SDK with platform 37.

1. Open `mac/Bridge.xcodeproj` in Xcode and run it. The app appears in the menu bar, not in the Dock, and the first time it opens a window that says how to begin.
2. Turn on USB debugging on the phone, connect it and install the app:

   ```bash
   cd android && ./gradlew installDebug
   ```

3. Choose "Show pairing code" on the Mac and scan it with the app on the phone. Both must be on the same Wi-Fi network.

## Send files

- **From the phone:** share them from any app and choose Bridge, or use "Send files" in the app.
- **From the Mac:** choose "Send files…" in the menu, or drop them on the icon in the menu bar. A folder goes with everything inside.

They arrive in the Downloads folder.

## Copy and paste

- **From the Mac:** copy a text or an image and paste it on the phone. An image file copied in the Finder counts too. A switch in the menu turns it off.
- **From the phone:** share it with your Mac. In any app, tap Share and choose your Mac, which appears by its name in the first row. A text is left ready to paste; an image is saved in Downloads and also left ready to paste. The preview that Android shows right after copying has a share icon that opens the same menu.
  - For a text you can also select it and choose Bridge in the menu that appears (it may be behind the three dots). If you install the APK by hand, use `adb install --force-queryable`; otherwise some apps, such as Google Keep, do not show Bridge in that menu.
  - For something already copied there are two optional shortcuts: "Send what I copied" in the app, and a "Copy to Mac" button for Quick Settings, which the app offers to add. Android puts a new button after all the others, so move it up if you want it at hand.

It takes one tap because Android does not let apps read the clipboard in the background. What a password manager copies on the Mac is not sent.

## Links

- **From the phone:** share a page with your Mac from the browser or from any app, and it opens in the browser of the Mac. What is shared has to be the address of the page, alone or after a short title, as most apps share it. Any other text is copied instead.
- **From the Mac:** drag a link, or the address in the bar of the browser, and drop it on the icon of Bridge in the menu bar. The phone shows a notification that opens it.

Only `http` and `https` addresses are opened, on both sides.

## One-time codes

Turn on "Codes on your Mac" in the app of the phone. When a code arrives by SMS, WhatsApp or email, the Mac shows it in a notification with a button to copy it.

The first time, Android links the phone with the Mac over Bluetooth and asks for permission to read notifications. The app looks for codes inside the phone and sends only the code.

## Music

Turn on "Music on your Mac" in the app of the phone. While something plays there, the menu of the Mac shows its title, artist and cover, with buttons to pause it and to go to the next or the previous one.

Android shows what other apps play only to apps that can read notifications, so the phone asks for that permission. For the music the app reads none.

## Notifications

Open "Notifications" in the app of the phone, turn them on and choose the apps. What they say shows on the Mac as one more notification, with the icon of the app, and leaves when you read it or dismiss it on the phone. A message can be answered from the Mac with its "Reply" button.

Nothing is sent until you choose an app. What you silenced on the phone, and everything while it is in Do Not Disturb, stays on the phone. To keep the Mac quiet, use its Focus and its notification settings, where Bridge is one more app.

## Tests

```bash
swift test --package-path mac/BridgeKit
```

```bash
cd android && ./gradlew :core:test :app:lintDebug
```

`bridge-dev` is the Mac side without a window, for test devices: it prints everything that arrives. With it, the Android tests also talk to the real code of the Mac:

```bash
swift build --package-path mac/BridgeKit && cd android && BRIDGE_DEV="$PWD/../mac/BridgeKit/.build/debug/bridge-dev" ./gradlew :core:test
```

With a phone or an emulator connected, `./gradlew :app:connectedDebugAndroidTest` checks that the app finds the Mac on the network.

The debug build of the Mac app draws all its screens with made-up data, in light and in dark, when it is started with `-shots <name>`. It says where it leaves the pictures.

## Known limits

- Both devices must be on the same network. Some office and hotel networks do not let devices talk to each other.
- When the Mac wakes up it calls the phone, which connects again in a moment. On a network that does not let that call through, a phone with the screen off can take up to fifteen minutes. Turning the screen on makes it connect within a minute, and opening the app at once.
- Without Wi-Fi the phone does not look for the Mac, to save battery. With the phone as a hotspot for the Mac, open the app to connect.
- Folders go from the Mac to the phone, not the other way: Android cannot share a folder.
- Codes are found in messages in Spanish and English, and only if the notification shows the text of the message.
- A notification dismissed on the Mac stays on the phone, and one that arrived while the Mac was away for more than two minutes is not shown later.
- In "Total silence" mode Android also mutes alarms, so the phone does not ring.

## Structure

| Folder | Contents |
|---|---|
| `android/` | Android app, in Kotlin (Android 12 or later) |
| `mac/` | Menu bar app, in Swift (macOS 14 or later) |
| `docs/` | Decisions and the protocol both apps speak |

## Roadmap

1. Pairing with a QR code, battery level and ringing the phone (done)
2. File transfer (done)
3. Clipboard and one-time codes (done)
4. Music controls (done)
5. The look of the brand, on Android and on the Mac (done)
6. Links that open on the other device (done)
7. Fewer limits: folders, images in the clipboard, the cover of the music and a faster way back (done)
8. Notifications of the phone on the Mac, with replies (done)
9. A review of security and battery use before publishing (done)

## License

[MIT](LICENSE)
