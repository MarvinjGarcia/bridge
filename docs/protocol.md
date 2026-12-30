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

Each message is a 4-byte big-endian length followed by that many bytes of UTF-8 JSON. The limit is 65,536 bytes, or 4,096 until the phone is authenticated. A longer message closes the connection.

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

The first message from the phone is `pair` or `hello`. A `hello` from an unknown phone gets the error `not_paired`, and the phone forgets the Mac.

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
| `error` | Mac → phone | `code`: `not_paired`, `bad_secret`, `bad_version` |

The phone sends `battery` and `ring_state` right after `hello`, and again when they change. Messages with an unknown `type` are ignored, so that newer versions can add some.

The Mac sends `ping` every 90 seconds and closes the connection if nothing arrives in the next 20. It also sends one when its menu opens, and then waits only 5 seconds, because a phone that loses the Wi-Fi cannot say goodbye. The phone closes it after 240 seconds of silence. A new session from the same phone replaces the previous one.
