# Bridge

Bridge connects an Android phone to a Mac over the local network, with no account and no server in between.

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/hero-dark.png">
    <img src="docs/images/hero-light.png" width="712" alt="The Bridge menu on the Mac, with the battery of the phone, the music that is playing, a file on its way and the switch of the clipboard, next to the first screen of the app on the phone, connected to the Mac.">
  </picture>
</p>

**Status:** version 0.1.0. The installers are on the [releases page](https://github.com/MarvinjGarcia/bridge/releases).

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

<p align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/images/phone-dark.png">
    <img src="docs/images/phone-light.png" width="825" alt="Three pages of the app on the phone: the files, the music and the notifications, each with a drawing of what travels between the phone and the Mac.">
  </picture>
</p>

## Install

Download the two files of the latest version from the [releases page](https://github.com/MarvinjGarcia/bridge/releases): `Bridge-<version>.dmg` for the Mac and `Bridge-<version>.apk` for the phone.

It needs macOS 14 or later and Android 12 or later. It was made and tried on macOS 27, on a Mac with Apple silicon, and on Android 17. The disk image also has the app for Intel Macs, which nobody has tried yet.

Neither file comes from a store, so each system asks before it lets it in. The source is here to read, and to build yourself if you prefer.

**On the Mac**

1. Open the disk image and drag Bridge to Applications.
2. Open it. macOS says that it could not check the app, and does not open it.
3. Go to System Settings → Privacy & Security, scroll down to the line about Bridge and choose "Open Anyway". On macOS 14, Control-click the app and choose Open instead.

The app appears in the menu bar, not in the Dock, and the first time it opens a window that says how to begin.

**On the phone**

1. Open the APK from the downloads of the browser or from the Files app. Android asks whether that app may install others, and then whether to install Bridge.
2. Play Protect may say that it has not seen the app before and offer to send it to Google for a scan. Under "More details" there is "Install without scanning".
3. Open Bridge and scan the code that the Mac shows under "Show pairing code". Both must be on the same Wi-Fi network.

In some countries Play Protect does not ask: it blocks the install ("App blocked to protect your device") and offers no way past. It does that to any app that can read notifications, as Bridge does for the codes, the music and the notifications, when it is opened from a browser, a chat or a file manager. Google says this is on "in select markets" and does not name them; it happened on the phone this app was made for. There the app goes in from a computer, with `adb install`, as written below.

The codes, the music and the notifications need the permission to read notifications, and Android holds it back for an app that was installed from a file. When you turn one of them on, Android says that the app was denied access. After that, open Settings → Apps → Bridge, tap ⋮, choose "Allow restricted settings" and turn it on again. The app says so too when it happens.

The APK is signed with a key made for this app. `apksigner verify --print-certs` shows who signed a file: for the ones made here, the SHA-256 digest of the certificate is `2d551f5d185952f3db4b657be77aeeb762072ecc3fd2656aab4a3e1eb0d8ebc3`.

Installing with `adb install --force-queryable Bridge-<version>.apk` skips that step with the settings, and makes Bridge show in the menu of a selected text in every app; see "Copy and paste".

## Build it yourself

You need a recent Xcode (this was made with 27.3), and Android Studio or the Android SDK with platform 37.

1. Open `mac/Bridge.xcodeproj` in Xcode and run it. The app appears in the menu bar, not in the Dock, and the first time it opens a window that says how to begin.
2. Turn on USB debugging on the phone, connect it and install the app:

   ```bash
   cd android && ./gradlew installDebug
   ```

3. Choose "Show pairing code" on the Mac and scan it with the app on the phone. Both must be on the same Wi-Fi network.

`tools/package.sh` makes the installers in `dist/`, and with `--key <keystore>` it signs the APK. `tools/make-key.sh` makes that key, once, and leaves its password in the Keychain of the Mac, where the other script finds it.

The pictures of this page come from captures of both apps with made-up data, put together by `tools/readme-pictures.swift`; its first lines say which captures it needs.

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

- Where Play Protect blocks apps that read notifications, the APK cannot be installed from the phone alone; see "Install".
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
| `docs/` | Decisions, the protocol both apps speak and the pictures of this page |
| `tools/` | Scripts that make the installers and those pictures |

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
10. Installers, and the way past what each system asks about them (done)

## License

[MIT](LICENSE)
