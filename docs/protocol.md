# Protocol

Version 1. The Mac listens and the phone connects.

## Discovery

The Mac advertises `_mgbridge._tcp` with Bonjour. The instance name is the Mac ID: the first 16 hex characters of its certificate fingerprint. It does not reveal the name of the computer.

The preferred TCP port is 47823. If it is taken, the Mac uses any free port, so the phone must trust the advertised port over the one it remembers.

## Identity

Each device creates a P-256 key and a self-signed certificate the first time it runs. A device is identified by its **fingerprint**: the SHA-256 of its certificate in DER form. Certificate names and dates are not checked.

## Transport

TLS 1.3 over TCP, with a certificate on both sides and without session resumption.

- The phone accepts only the certificate whose fingerprint it read from the QR code.
- The Mac accepts any certificate during the TLS handshake, which proves that the phone owns its key, and then decides with the first message.

Each message is a 4-byte big-endian length followed by that many bytes of UTF-8 JSON. The limit is 1,048,576 bytes, or 4,096 until the phone is authenticated. A longer message closes the connection.

## Pairing

The Mac shows a QR code with this URL:

```
bridge://pair?v=1&n=<name>&fp=<fingerprint>&s=<secret>&p=<port>&a=<address>,<address>
```

`fp` (32 bytes) and `s` (16 random bytes) are base64url without padding. The secret works once and expires after two minutes.

1. The phone connects to one of the addresses and checks the fingerprint. If none answers, it looks for the Mac with Bonjour, because its address may have changed.
2. The phone sends `pair` with the secret and its name.
3. The Mac checks the secret, stores the phone's fingerprint and answers `paired`.
4. The phone starts a session with `hello`, in this connection or in a new one.

The QR code gives the phone the identity of the Mac, and the secret gives the Mac proof that the phone saw its screen. Someone else on the network has neither.

## Session

The first message from the phone is `pair` or `hello`, or `push`, `pull` or `clip_push` in a connection for files or for an image. If an unknown phone sends any of the last four it gets the error `not_paired`, and the phone forgets the Mac.

| Message | Direction | Fields |
|---|---|---|
| `pair` | phone → Mac | `secret`, `name` |
| `paired` | Mac → phone | `name` |
| `hello` | both | `version`, `name` |
| `battery` | phone → Mac | `level` (0–100), `charging` |
| `ring` | Mac → phone | |
| `stop_ring` | Mac → phone | |
| `ring_state` | phone → Mac | `ringing` |
| `ping` | Mac → phone | |
| `pong` | phone → Mac | |
| `unpair` | both | |
| `knock` | phone → Mac | `port`, `token` |
| `clip` | both | `text`, `sensitive` (optional) |
| `clip_offer` | Mac → phone | `id`, `bytes` |
| `code` | phone → Mac | `text` |
| `open` | both | `url` |
| `opened` | Mac → phone | `later` (optional) |
| `sleeping` | Mac → phone | |
| `announce` | phone → Mac | `id` (optional) |
| `announcing` | Mac → phone | `problem` (optional) |
| `copied` | Mac → phone | |
| `music` | phone → Mac | `title`, `artist`, `playing`, `next`, `previous`, `art`, all optional |
| `art` | phone → Mac | `id`, `jpeg` |
| `play`, `pause`, `next`, `previous` | Mac → phone | |
| `notification` | phone → Mac | `id`, `app`, `title`, `text`, `reply`, `icon`, `chat`, the last five optional |
| `icon` | phone → Mac | `id`, `png` |
| `notification_gone` | phone → Mac | `id` |
| `notifications` | phone → Mac | `ids` |
| `reply` | Mac → phone | `id`, `text`, `chat` (optional) |
| `replied` | phone → Mac | `id` |
| `offer` | Mac → phone | `id`, `count`, `bytes` |
| `cancel` | both | `id`, `reason` (optional): `no_space`, `cannot_read`, `cannot_save` |
| `error` | Mac → phone | `code`: `not_paired`, `bad_secret`, `bad_version`, `no_space`, `gone`, `refused` |

The phone sends `knock`, `notifications`, `battery`, `ring_state` and `music` right after `hello`, and the last three again when they change. Messages with an unknown `type` are ignored, so that newer versions can add some.

The Mac sends `ping` every 90 seconds and closes the connection if nothing arrives in the next 20. It also sends one when its menu opens, and then waits only 5 seconds, because a phone that loses the Wi-Fi cannot say goodbye. The phone closes it after 240 seconds of silence. A new session from the same phone replaces the previous one.

A connection has 10 seconds to say who it is. The Mac lets 6 of them from one address wait at the same time, and 24 in all. One more from an address that has its 6 is closed, and when the 24 are taken the one that has waited longest is closed, so that callers who say nothing cannot keep the phone out.

## Coming back

When the session breaks, the phone tries again after 1, 2, 5, 15 and 30 seconds, then after 1, 2 and 5 minutes, and from then on every 15 minutes. A phone spends most of the day away from its Mac, so the rest of what it does is about not looking for it in vain:

- **Without Wi-Fi it does not try,** and it sets no alarm to wake up. It tries when a Wi-Fi network appears, and then the waits start again from the shortest one.
- **Turning the screen on is worth one attempt,** if the last one was more than a minute ago. It does not start the waits again.
- **Opening the app, sharing something with the Mac or a call from the Mac** makes it try at once, with or without Wi-Fi, and starts the waits again.
- **A Mac that goes to sleep says `sleeping`** in the session. The phone closes the connection and goes straight to the longest wait.

With waits that long the Mac could wait for minutes after it wakes up. So the Mac can call the phone.

The phone listens on a UDP port, and at the start of each session it sends `knock` with that `port` and a `token` it has just made up: 16 random bytes in base64url. The Mac keeps both, with the address the session came from, next to the key of the phone.

Whenever the Mac has no session it sends that token to that address and port, as a datagram with nothing else in it: when it starts, when the network comes back, when it wakes up and when a session ends. Between `sleeping` and waking up it does not call. It sends it six times, 0, 1, 2, 4, 8 and 15 seconds apart, and stops as soon as the phone connects.

A phone that gets its token while it has no session tries to connect at once. A token is good for 12 tries, and each session brings a new one. If the phone believes it is connected, it sends a `pong` nobody asked for, at most every 30 seconds, which fails at once if the session is dead. Any other datagram is ignored, and the phone never answers one: all a stranger learns is that the port is open.

## Clipboard

`clip` carries a text for the clipboard of the other device, 262,144 bytes of UTF-8 at most. A longer one is ignored. `sensitive` is true for a password or something like it, so that the other side does not show it nor keep it in a history.

The Mac answers `copied` when the text is already in its clipboard, so that the phone can tell the user. The phone does not answer.

An image does not fit in a message, so it travels like a file, in a connection of its own. It is a PNG or a JPEG of 33,554,432 bytes at most, and it is not saved in any folder.

**From the Mac.** The Mac sends `clip_offer` in the session, with an `id` and its size in `bytes`. The phone opens a connection and sends `pull` with that `id`, gets one `file` with its pieces, and answers `received`. Only the last image offered can be pulled, for 20 seconds.

**From the phone.** The phone opens a connection and sends `clip_push` with an `id` and the size in `bytes`. The Mac answers `go`, or the error `refused`. Then comes one `file` with its pieces, and the Mac answers `received` when the image is already in its clipboard. If what arrived is not an image it sends `cancel` in the session with the reason `cannot_save` and closes the connection.

Whoever receives checks how the content starts and that the system can open it as an image, whatever its name says.

## Links

`open` carries the address of a web page for the other device to open. It must be a whole `http` or `https` address with the name of a server, without a user or a password before it, with no spaces and 4,096 bytes long at most. It has no control characters, none that cannot be seen or that turn the letters around, and no space of any kind, because the address is shown before it opens and must read as what it is. Anything else is ignored, so that a paired device can never start a program or open a file on the other one.

The Mac opens it in the browser, and only there, and answers `opened` once it is open, so that the phone can tell the user. With its screen locked the Mac keeps the page in a notification that opens it when clicked, and answers `opened` with `later` true. It takes one page every 3 seconds: any other that arrives sooner is ignored and gets no answer. The phone shows a notification with the address, which opens it when touched, and does not answer.

## One-time codes

`code` carries a one-time code that arrived at the phone in a notification: 4 to 12 digits or capital letters. The Mac ignores anything else. It shows the code and does not answer.

Android lets an app read those notifications only if the phone is linked with a companion device, and to link them it has to see the Mac over Bluetooth. `announce` asks the Mac to advertise for a minute a service with the UUID in `id`, which the phone makes up each time. The Mac answers `announcing`, with `problem` if it cannot: `bluetooth_off`, `bluetooth_denied`, `bluetooth_missing` or `bluetooth_failed`. An `announce` without `id` asks it to stop, and has no answer. Nothing connects over Bluetooth.

## Music

`music` says what is playing on the phone. `playing` tells whether it is playing or paused, and a `music` without it means that there is nothing to control. `title` and `artist` are missing when the app that plays does not give them. `next` and `previous` are true when that app can go to the next one and to the previous one.

`art` names the cover of what is playing. The cover travels apart, once: before the first `music` that names it, the phone sends `art` with that `id` and the picture in `jpeg`, a JPEG in base64 of 262,144 bytes at most, which the phone makes 192 pixels wide. The `id` is 64 bytes long at most and changes when the picture does, so the same song paused and played again does not send it twice. The Mac keeps the last cover of the session, and shows it only with the `music` that names it. An `art` that is not a JPEG is ignored.

The Mac shows 200 characters of each text at most. With `play`, `pause`, `next` and `previous` it presses a key of that player. They have no answer: if something changes, the phone sends `music` again.

## Notifications

`notification` carries what an app of the phone says in a notification, only for the apps the user chose there. `id` names it: 1 to 64 letters, digits, `-` or `_`, the same each time that notification changes, so the Mac replaces what it showed. `app` is the name of the app, `title` who writes or what it is about, and `text` what it says. One with neither `title` nor `text` is ignored. The Mac shows 64 characters of `app`, 200 of `title` and 2,000 of `text` at most. `reply` is true when the app takes a written answer, and then `chat` is a mark of who or what the notification is about: 16 hexadecimal digits that are the same for the same conversation.

`icon` names the icon of the app. It travels apart, once in each session: before the first `notification` that names it, the phone sends `icon` with that `id` and the picture in `png`, a PNG in base64 of 65,536 bytes at most, which the phone makes 96 pixels wide. The Mac keeps 48 of them in a session, and an `icon` that is not a PNG is ignored.

`notification_gone` says that a notification left the phone, whoever took it away, and the Mac takes it away too. `notifications` lists in `ids` the ones that are still on the phone, 500 at most: the Mac takes away any other it shows. The phone sends it when the session begins, because the Mac keeps what it showed while the phone was away, when Android lets the app see the notifications again, and whenever the user turns them off or leaves an app out. With them off the list is empty.

`reply` carries in `text` what the user answered on the Mac to the notification `id`, 4,000 characters at most. `chat` is the mark the notification had when the user wrote the answer. The phone gives the text to the app and answers `replied` with the same `id`. It answers nothing if the notification is no longer there, if its mark is now another one, because apps reuse notifications and an answer must never reach someone else, or if the app does not take it. After 8 seconds the Mac tells the user that the answer was not sent.

## Files

Files travel in a connection of their own, so that a large one does not delay the session. The phone always opens it, with the same TLS and certificates. A transfer has an `id`, chosen by the side that sends, and one or more files.

**From the phone.** The phone sends `push` with `id`, `count` and `bytes`. The Mac checks that they fit and answers `go`, or `error`. Then come the files, and at the end the Mac answers `received`.

**From the Mac.** The Mac sends `offer` in the session. The phone opens a connection and sends `pull` with the `id`. Then come the files, and at the end the phone answers `received`. An offer expires after 20 seconds, and after that `pull` gets the error `gone`.

Each file is a message `file`, with `name` and `size`, followed by its content in pieces. A file that was inside a folder also has `folder`: the names of the folders it goes in, from the one that was sent down, with `/` between them. The Mac sends a folder with everything inside, except hidden files and links, and leaves out the folders that are empty. A piece is a 4-byte big-endian length and that many bytes, 1,048,576 at most. A piece of length 0 is the end of the file. `size` and `bytes` are only for showing the progress, and are missing when some app does not know them. They are the word of the other side, so whoever receives looks again at the room that is left every 8 MiB, and ends the transfer with `no_space` before the disk is full.

- A file without its last piece is incomplete, and whoever receives it deletes it.
- Whoever receives a name removes from it anything that could point to another folder or hide the file, and never replaces a file that exists. Each name in `folder` gets the same treatment, so a folder can only go deeper into Downloads. If there is already a folder with the name of the one that arrives, the new one gets a number.
- A transfer has 10,000 files at most. The Mac does not offer more, and says so.
- Each side takes 4 transfers from the other at the same time, and one image for the clipboard.
- To cancel, or if a side cannot go on, it sends `cancel` in the session and then closes the connection of the files. Without that message, a closed connection means that the network failed.
- Either side closes a connection that has not moved in 30 seconds.
