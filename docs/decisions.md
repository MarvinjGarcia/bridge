# Decisions

## Native apps

Kotlin on Android and Swift on macOS. Most features are system APIs (media sessions, background service, menu bar) and there are few screens, so a shared UI framework would save little.

## Direct connection

The two devices find each other on the local network and talk directly over an encrypted connection. They pair once, with a QR code. There is no server and no account.

The Mac listens and the phone connects, because Android limits what an app can do while the phone sleeps and the phone knows best when it is back on the network. The details are in [protocol.md](protocol.md).

## Nothing but the system for encryption

Both apps use the TLS 1.3 of their system with a certificate on each side. The QR code carries the fingerprint of the Mac, so there is no need for a certificate authority.

## Android 16 as the target

The app targets API 36 on purpose. With API 37, Android 17:

- mutes the sound of a service that started when the phone was turned on, so ringing after a restart would be silent. `adb shell dumpsys audio | grep AudioHardening` shows what it would mute.
- asks for one more permission, `ACCESS_LOCAL_NETWORK`.

Before moving to 37, check that the phone still makes a sound after a restart and without opening the app.

## The key of the Mac is in a file

It is in the container of the app, in a file that only the user can read, and not in the keychain. The keychain recognizes an app by its signature. Without a paid Apple account the signature changes with every build, and macOS would ask for the login password each time. Move it when the app has a stable signature.

The key of the phone is in the Android Keystore and cannot be copied.

## The sandbox needs both network permissions

The Mac app only listens, but it also has `com.apple.security.network.client`. Without it, macOS 27 drops the connections that come from other devices and says nothing: the app looks fine, and connections from the same Mac work. Test network changes from a real phone.

## Working name

The project uses the neutral name `bridge` until the brand is chosen.

The visible name and the logo can change at any time, so each app must define its name in a single place. These identifiers are internal and should stay neutral, because changing them later has a cost:

| Identifier | Value | Cost of changing it after a release |
|---|---|---|
| Android application ID | `com.marvinjgarcia.bridge` | Android treats it as a different app: users must reinstall and pair again |
| macOS bundle ID | `com.marvinjgarcia.bridge` | Users lose the pairing and their permissions |
| Network service type | `_mgbridge._tcp` | Old and new versions cannot find each other |

### When the brand is chosen

- [ ] App name: `android/app/src/main/res/values/app_name.xml` and `mac/Config/App.xcconfig`
- [ ] App icons: the Android one is provisional and the Mac has none yet
- [ ] Menu bar and notification icons
- [ ] README title and description
- [ ] GitHub repository name (GitHub redirects the old address)
