# Flit

**Files, straight across.** Send a folder from one device to another over your
own network. No account, no cloud, no configuration.

> **Status: preview, feature-complete for v1.** The protocol is specified, and
> the engine works: identity, path safety, the pinned TLS 1.3 transport,
> discovery, multi-file sessions, inline text items, and resume across a sender
> restart. A folder with ten thousand files goes over in one session, every item
> is verified end to end before it gets its real name, and re-running an
> interrupted send streams only the bytes the receiver still needs. Nothing
> lands without an answer: the receiver asks before a transfer, and "always
> accept" remembers a key rather than a name.
>
> 0.6 is the touch pass. The phone's three tabs ride in a floating glass capsule
> that swells under a finger, slides 1:1 once the gesture passes slop and springs
> to rest with the finger's velocity; the frosted glass above Android 12 samples
> the page behind it instead of faking the blur. A fresh install asks for the
> phone's name before the receiver starts, with one shuffle button for another
> two-word suggestion from the Rust core. Material You's wallpaper palette is the
> default on Android 12 and later, Flit green stays a fixed choice, and a saved
> preference keeps what it chose. The phone still opens on **Receive**, the
> beacon and nothing else, with **Recent** behind the clock capsule. **Send** is
> a compact composer now: a short rail of destination chips, one glass sheet led
> by **Choose files** with Photos, Text, Paste, Folder and a visibly locked Apps
> cell beneath it, and the address and browser-share routes together at the
> foot. Discovery no longer gives up when a network filters multicast: **Look
> again** runs the bounded subnet scan, and both apps run one shortly after
> launch when nobody has been heard, with the phone keeping that scan to Wi-Fi or
> Ethernet. Settings remains eight cards, including the appearance choice. Both
> apps check for updates once when they open; the phone downloads the APK over
> HTTPS, checks its hash against the manifest, and hands the verified file to
> Android's own installer. The
> [0.6.0 preview](https://github.com/rudra-th/Flit/releases/tag/v0.6.0) is the
> release that carries it: the Windows installer is still unsigned, the APK is
> signed with Flit's own release key, and both say so.

**[getflit.surge.sh](https://getflit.surge.sh)** is the page that explains it: the
three moves, a real size-to-time figure, and five promises you can switch off.
One static page, no framework, no third-party request; the source and design
notes are in [`site/`](site/README.md).

---

## What it will be

- **Fast.** Built for wired and Wi-Fi 6 LAN speeds, with a benchmark harness in
  the repo so the numbers can be checked. The loopback numbers measured so far
  are in [`docs/benchmarks.md`](docs/benchmarks.md), including the parts that are
  slower than they should be.
- **Correct.** Every file is hashed and verified before it gets its real name.
  Interrupted transfers resume from the last committed byte.
- **Quiet.** No account, no telemetry, no analytics, no server in the middle.
- **Free.** MIT OR Apache-2.0, no paid tier, no ads.

Windows and Linux desktop, Android, and a browser page for receiving without
installing anything.

## How it works

Two devices on the same network talk directly to each other over
HTTP/1.1 inside TLS 1.3:

1. Devices announce themselves over UDP multicast, and fall back to scanning the
   local subnet when multicast is blocked.
2. The sender pins the receiver's Ed25519 fingerprint from that announce. A
   certificate that does not match is a hard failure.
3. Files are uploaded one `PUT` per file, with `Content-Range` for resume. Small
   files are batched into a single pack request, which is what makes ten thousand
   files finish in under a minute instead of ten.

The full specification is in [`docs/protocol.md`](docs/protocol.md).

## Repository layout

```
crates/
  flit-api/        wire types: info, manifest, errors, limits
  flit-crypto/     Ed25519 identity, fingerprints, display names, key file
  flit-storage/    hostile-path sanitizing, conflict naming
  flit-discovery/  multicast announce, subnet scan, peer table
  flit-client/     dial, pin, streaming send, resume, probe
  flit-server/     TLS listener, sessions, verify, commit
  flit-core/       engine facade for every UI
  flit-cli/        headless binary: serve, send, doctor, identity
  flit-bench/      reproducible benchmarks
apps/
  desktop/         React 19 window: devices, send tray, history, doctor
    src-tauri/     Tauri shell: engine host, commands, tray icon
docs/
  protocol.md      normative wire specification
  benchmarks.md    measured numbers, method and known gaps
```

## Building

Requires Rust 1.85 or newer; the pinned toolchain is in `rust-toolchain.toml`.

```sh
cargo test --workspace
cargo run -p flit-cli -- doctor
cargo run -p flit-cli -- --version
```

`flit doctor` prints build and protocol facts and runs the self-checks that back
the safety claims above — no network involved.

CI runs the suite on Linux, Windows and macOS. If a local policy blocks a freshly
built executable — Windows Smart App Control is one — the same suite runs in a
container without changing anything else:

```sh
docker run --rm -v "$PWD:/work" -w /work rust:1.99-bookworm cargo test --workspace
```

## The desktop window

```sh
cd apps/desktop
npm install
npm run tauri dev
```

The window is the Devices list, one row of intent chips, and the tray. Drop
files on it, or choose files, a folder, a message or the clipboard, then tick
the devices you want and send once; the tray becomes the transfer in place,
naming its phase and showing what has crossed the wire, with a cancel beside it.
A receive asks first and then becomes the same progress inside the question, so
the answer is visibly acted on. Paste puts whatever is on the clipboard in the
tray as text — a link or a note leaves without a file ever touching the disk.
**History** holds everything that crossed, in both directions, with a filter and
a way to send the same thing again; clearing it asks first and never deletes the
files. Preferences (the identity chip) carries this device, receiving, sending,
appearance, network, updates, privacy and about, and it is where the update
check can be turned off. A borrowed computer needs nothing installed: **Share in
a browser** serves a read-only page on port 47822, and nothing is uploaded.
Closing the window does not stop receiving — Flit stays in the tray, and
quitting is a tray menu item, because a transfer app that stops listening the
moment its window is dismissed is not doing its job.

`npm run dev` opens the same window in a browser against a demo engine, which is
how the design gets reviewed without a display. That demo code is compiled out of
a release build; it is not reachable in a shipped binary.

The Rust half is its own workspace so `cargo test --workspace` never needs
webkit2gtk. To gate it, use the image that has the window libraries:

```sh
docker build -t flit-desktop-gate -f apps/desktop/gate.Dockerfile apps/desktop
docker run --rm -v "$PWD:/src" -w /src/apps/desktop/src-tauri \
  flit-desktop-gate cargo clippy --all-targets -- -D warnings
```

CI runs the same check, plus the frontend build, on every push.

### Install on Windows

The [0.6.0 preview](https://github.com/rudra-th/Flit/releases/tag/v0.6.0)
contains the two ways to run the window:

- `Flit-0.6.0-windows-x64-setup.exe` — a per-user NSIS installer. No administrator
  prompt, no `Program Files`; it installs under `%LOCALAPPDATA%\Flit` and adds a
  Start menu entry.
- `Flit-0.6.0-windows-x64.zip` — the executable and this README, for machines
  where an installer is not allowed. Unzip it anywhere and run
  `flit-desktop.exe`.

The Windows installer is unsigned. SmartScreen will warn the first time it runs;
choose **More info → Run anyway** if the checksum in `SHA256SUMS.txt` matches the
file you downloaded.

From 0.2 the installed app can replace itself. The release carries
`latest.json`, a small manifest naming the version and the signature of the setup
executable; Flit reads it, and **Install and restart** downloads that file,
checks it against Flit's own key and swaps itself in. That signature is not a
Windows certificate and does not stop SmartScreen warning on a first install —
it proves the download is the file this project published, which is the part a
person cannot check by eye. Checks are on by default: once after the window
opens, Flit makes one HTTPS GET for `latest.json`, which carries no identifier
and says nothing about the machine. That request is the only thing Flit does
that reaches outside your network, and Preferences can turn it off. **Check
now** works either way.

The installer fetches the WebView2 runtime if Windows 10 does not have it yet,
so that first install needs a network connection. Windows 11 and an up-to-date
Windows 10 already have the runtime, and the portable zip assumes it.

Uninstalling removes the program, its identity and its send history from
`%APPDATA%\Flit`. Files you received stay in `Downloads\Flit` — those are yours,
not ours to delete.

Windows asks once, the first time Flit listens, whether to allow it through the
firewall. Allow it on private networks; otherwise other devices will see the PC
and never be able to connect. The Doctor screen checks that the receiver answers
on its own LAN address and repeats the same advice when it does not.

Every green `package (windows)` run also leaves the same pair as an Actions
artifact, `flit-windows-x64`, for a commit that has no tag yet.

### Install on Android

The same release carries `Flit-0.6.0-android.apk`, signed with Flit's release key
for `arm64-v8a` and `x86_64`, with `versionCode 8`. It is a sideload build: no
store. From 0.5 the app checks for a newer version once when it opens. The check
is the same single HTTPS GET as the desktop's, carries nothing about the phone,
and the same Settings switch can turn it off. When it finds a newer build, the
APK is downloaded into app storage, hashed against the manifest's SHA-256, and
only a matching file is handed to Android's package installer. Android asks once
to allow installs from Flit, and the install itself is still a confirmation you
give. A build distributed through Play would not be allowed to replace itself,
so a store build would drop that path and keep only the check.

With USB debugging on:

```sh
adb uninstall dev.flit.android   # only if a 0.1.1 debug build is installed
adb install Flit-0.6.0-android.apk
```

The uninstall is a one-time cost. The 0.1.1 build was signed with CI's throwaway
debug key, so Android refuses to upgrade across it; uninstalling wipes the
identity, the trust list and the received files. From 0.1.2 on, every release
carries the same signature, so `adb install -r` upgrades in place and keeps them.
The release key lives in CI secrets; the debug APK that `android (apk)` builds on
every push is still a test artifact and is not published.

Received files are copied to the phone's public storage as they land:
`Download/Flit` for documents and archives, `Pictures/Flit` and `Movies/Flit` for
photos and video. Receive is the landing page: the beacon is the only thing on
it, and the files behind it are in **Recent**, grouped by day, where they can be
opened, shared or deleted without a storage permission.

The phone needs no account and asks for no permission to receive. Notifications
are the one runtime permission it can ask for, and only when they are switched
on in Settings; declining leaves the switch off and receiving works the same. It
appears on the computer's Devices screen on its own, under the name the phone
chose — two random words on first run, changeable from the phone's own card.
That name is a label, not proof: two devices can pick the same one. What
identifies the phone is its fingerprint, which is what Flit pins on the first
send.
[apps/android/README.md](apps/android/README.md) has the build steps and what
each generated directory is.

## Trying the transport

Two terminals on one machine are enough to see the M1 pipeline work:

```sh
# terminal 1
cargo run -p flit-cli -- identity        # prints the fingerprint to pin
cargo run -p flit-cli -- serve --bind 127.0.0.1 --dir ./recv

# terminal 2
cargo run -p flit-cli -- send ./some-file.bin \
    --to 127.0.0.1:47821 --fingerprint <fingerprint from terminal 1>

# several files, or a whole folder, in one session
cargo run -p flit-cli -- send notes.txt photos/ \
    --to 127.0.0.1:47821 --fingerprint <fingerprint from terminal 1>

# a link or a note: the text itself, carried inline in the manifest
cargo run -p flit-cli -- send --text "https://example.com/q3" \
    --name q3-link.txt --to 127.0.0.1:47821 --fingerprint <fingerprint from terminal 1>
```

A folder keeps its own name at the receiver: `send photos/` produces
`recv/photos/…`, including subdirectories. Each file is hashed before anything
is announced, and the sender prints one result per file plus a summary.

A folder travels as the files inside it. An empty directory is not recreated,
and a symlink or special file is skipped rather than followed, so a link cannot
pull in something outside the folder; the CLI reports how many it skipped. A
folder with nothing sendable in it is refused instead of opening an empty
session.

`send --text` offers a string instead of a path. It travels inside the manifest,
so there is no body to stream: the receiver hashes the UTF-8 bytes at commit,
installs them under `--name` (default `clipboard.txt`), and the result is an
ordinary file on the other side. An empty string is refused before dialling.

A wrong fingerprint fails during the handshake, before any request is sent: that
is the whole point of pinning the key inside the certificate.

Add `--pin 482913` to `serve` and the same `--pin` to `send` to require a code
for first contact. Every endpoint except `/info` then needs it, three wrong
guesses from one address cost a minute, and `/info` still answers so discovery
can learn that a PIN is wanted.

## Finding devices

`serve` announces the device on the local network, so a peer on the same network
can list it without knowing an address:

```sh
# terminal 1 (or another machine)
cargo run -p flit-cli -- serve --dir ./recv

# terminal 2
cargo run -p flit-cli -- discover
cargo run -p flit-cli -- discover --scan          # when multicast is filtered
cargo run -p flit-cli -- discover --json          # for scripts
```

`discover` listens for a few seconds and prints each device's name, address,
device id and how it was found; the full fingerprint is printed at the end,
ready to paste into `send --fingerprint`. The name is whatever that device
chose, so it is recognition only. It does not announce itself, because it has no
control port to advertise.

`--scan` adds the fallback: a TLS `/info` probe across this machine's private
/24s, 32 at a time, 300 ms per host. Public subnets are never scanned, and a scan
that runs out of its 10 s budget says so instead of reporting an empty network.
Use `--scan-port` when the receiver is not on the default 47821.

`serve --no-announce` keeps a device off the list entirely — useful when the
network is shared and being visible is not wanted. A silent device can still
send, it just cannot be found by discovery.

## Security

What Flit defends against, what it explicitly does not, and how to report a
problem are in [`SECURITY.md`](SECURITY.md). Short version: pinned TLS 1.3,
verified files, untrusted names; no audit yet, so compare the fingerprint out of
band the first time you trust a device.

## Code signing policy

Free code signing provided by [SignPath.io](https://signpath.io), certificate by
[SignPath Foundation](https://signpath.org).

- Committers and reviewers: [@rudra-th](https://github.com/rudra-th) (repository owner)
- Approvers: [@rudra-th](https://github.com/rudra-th) (repository owner)
- Privacy policy: [PRIVACY.md](PRIVACY.md)

The Windows installer is built by GitHub Actions, signed after it is built, and
verifies before the release is published. The Android APK is signed with Flit's
own release key, which is the same certificate on every release.

The signature says who packaged the file; it does not say the program is safe.
Because there is no audit yet, compare a device's fingerprint out of band the
first time you trust it.

## Licence

MIT OR Apache-2.0, at your option.
