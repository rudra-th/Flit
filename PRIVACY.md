# Privacy

Flit moves files between devices on one network. There is no account, no server
in the middle, and no data sent to the people who make Flit.

## What Flit never does

- No account, sign-in, email address or phone number.
- No telemetry, analytics, crash reporting or advertising.
- No install identifier, device fingerprint for tracking, or usage counters.
- No address book or contacts access.
- No upload of your files anywhere. Nothing leaves the connection between the
  two devices you chose.

## What stays on your device

| What | Where |
| --- | --- |
| Identity key (Ed25519) | `%APPDATA%\Flit\identity.key` on Windows, the app's private storage on Android |
| Display name | Beside the key |
| Trusted fingerprints | The app's settings |
| Send and receive history | The app's local store |
| Files you received | `Downloads\Flit` on Windows, the app's received-files folder on Android |

Uninstalling removes the program, the identity, the trusted list and the
history. Files you received stay where they are; they are yours.

## What goes on your local network

- **An announce.** A small UDP multicast packet that says this device's name,
  type, fingerprint, protocol version and control port, so other devices can
  find it without anyone typing an address. It carries no file names, no file
  contents and no history. Discovery can be turned off in Preferences
  (desktop) or Settings (phone); the receiver still answers an address you type
  yourself.
- **The transfer itself.** Files, folders and text notes travel over TLS 1.3
  directly to the device you picked, after you confirm the fingerprint and
  approve the transfer there. Nothing is copied to a third party.

## The one request that leaves your network

Once when the window or the app opens, Flit makes one HTTPS `GET` for:

```
https://github.com/rudra-th/Flit/releases/latest/download/latest.json
```

That file is a small release manifest: the newest version, the download
address, its size and its SHA-256, and a signature over the installer. The
request carries no identifier and says nothing about your device, your files or
how you use Flit. GitHub, as the host, sees an IP address and a user agent the
same way it would for any other request.

- The check can be turned off in **Preferences → Updates** (desktop) or
  **Settings → Updates** (phone).
- **Check now** makes the same request on demand, whether or not the automatic
  check is on.
- If you accept an update, the desktop downloads the setup executable and the
  phone downloads the APK, each from GitHub. Both are checked against the
  manifest's SHA-256 and Flit's own signature before anything runs; a file that
  does not match is discarded.

## At install time

The Windows installer downloads the WebView2 runtime from Microsoft if the
machine does not already have it, which is why a first install needs a network
connection. The installed app never does this.

## The website

`https://getflit.surge.sh` is one static page: no cookies, no analytics, no
third-party fonts or scripts. The hosting provider may keep ordinary web server
logs, as any host does.

## Changes

This policy describes Flit 1.0.0. If it changes, the change is made in this
file in the repository, where every past version stays visible in the history.

Questions and corrections belong in
[the issue tracker](https://github.com/rudra-th/Flit/issues).
