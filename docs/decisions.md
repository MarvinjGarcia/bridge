# Decisions

## Native apps

Kotlin on Android and Swift on macOS. Most features are system APIs (media sessions, background service, menu bar) and there are few screens, so a shared UI framework would save little.

## Direct connection

The two devices find each other on the local network and talk directly over an encrypted connection. They pair once, with a QR code. There is no server and no account.

## Working name

The project uses the neutral name `bridge` until the brand is chosen.

The visible name and the logo can change at any time, so each app must define its name in a single place. These identifiers are internal and should stay neutral, because changing them later has a cost:

| Identifier | Value | Cost of changing it after a release |
|---|---|---|
| Android application ID | `com.marvinjgarcia.bridge` | Android treats it as a different app: users must reinstall and pair again |
| macOS bundle ID | `com.marvinjgarcia.bridge` | Users lose their settings and permissions |
| Network service type | `_mgbridge._tcp` | Old and new versions cannot find each other |

### When the brand is chosen

- [ ] App name on Android and macOS
- [ ] App icons and menu bar icon
- [ ] README title and description
- [ ] GitHub repository name (GitHub redirects the old address)
