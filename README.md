# Bridge

> "Bridge" is a working name. The final name and logo are still to be decided.

Bridge connects an Android phone to a Mac over the local network, with no account and no server in between.

**Status:** early planning. Nothing works yet.

## Planned features

- See the phone's battery level in the Mac menu bar
- Ring the phone from the Mac, even when it is on silent
- See and control the music playing on the phone
- Share the clipboard in both directions
- Send files in both directions without accepting each transfer

Android does not let apps read the clipboard in the background, so sending copied text from the phone to the Mac takes one tap.

## Structure

| Folder | Contents |
|---|---|
| `android/` | Android app, in Kotlin (Android 12 or later) |
| `mac/` | Menu bar app, in Swift (macOS 14 or later) |
| `docs/` | Decisions and the protocol both apps speak |

## Roadmap

1. Pairing with a QR code, battery level and ringing the phone
2. File transfer
3. Clipboard
4. Music controls

## License

[MIT](LICENSE)
