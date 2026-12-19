<p align="center">
  <img src="docs/store/flit-icon-512.png" width="96" height="96" alt="Flit icon">
</p>

<h1 align="center">Flit</h1>

<p align="center">
  <strong>Files, straight across.</strong><br>
  Send files, folders and text between your phone and computer<br>
  over the Wi-Fi you already have. No account, no cloud, no cable.
</p>

<p align="center">
  <a href="https://github.com/rudra-th/Flit/releases/tag/v1.0.0"><img src="https://img.shields.io/github/v/release/rudra-th/Flit?style=flat-square&color=0b6b4f&label=release" alt="Latest release"></a>
  <a href="https://github.com/rudra-th/Flit/actions/workflows/ci.yml"><img src="https://img.shields.io/github/actions/workflow/status/rudra-th/Flit/ci.yml?branch=main&style=flat-square&label=ci" alt="CI status"></a>
  <a href="LICENSE-MIT"><img src="https://img.shields.io/badge/license-MIT%20OR%20Apache--2.0-0b6b4f?style=flat-square" alt="License: MIT OR Apache-2.0"></a>
  <img src="https://img.shields.io/badge/telemetry-none-0b6b4f?style=flat-square" alt="No telemetry">
  <img src="https://img.shields.io/badge/transport-TLS%201.3%20%C2%B7%20pinned%20keys-0b6b4f?style=flat-square" alt="Pinned TLS 1.3 transport">
</p>

<p align="center">
  <a href="https://github.com/rudra-th/Flit/releases/download/v1.0.0/Flit-1.0.0-windows-x64-setup.exe"><img src="https://img.shields.io/badge/Download_for_Windows-1.0.0-0b6b4f?style=for-the-badge&logo=windows11&logoColor=white" alt="Download Flit for Windows"></a>
  &nbsp;
  <a href="https://github.com/rudra-th/Flit/releases/download/v1.0.0/Flit-1.0.0-android.apk"><img src="https://img.shields.io/badge/Get_it_for_Android-APK-0b6b4f?style=for-the-badge&logo=android&logoColor=white" alt="Get Flit for Android"></a>
  &nbsp;
  <a href="https://rookieenough.github.io/Orion-Data/app/?id=flit"><img src="https://raw.githubusercontent.com/RookieEnough/Orion-Store/refs/heads/main/assets/orion-badge.png" alt="Get it on Orion Store" height="28"></a>
  &nbsp;
  <a href="https://rudra-th.github.io/Flit/"><img src="https://img.shields.io/badge/Website-rudra--th.github.io%2FFlit-0b1210?style=for-the-badge&logo=googlechrome&logoColor=white" alt="Flit website"></a>
</p>

<p align="center">
  <a href="https://rudra-th.github.io/Flit"><img src="docs/store/banner.png" alt="Flit — send a folder across the room" width="100%"></a>
</p>

---

## Why Flit

<table>
<tr>
<td width="50%" valign="top">

### Fast

Built for wired and Wi-Fi 6 LAN speeds, with a benchmark harness in the repo so the numbers can be checked. A folder with ten thousand files travels in one session — small files are batched into a single pack request. Measured numbers and known gaps live in [`docs/benchmarks.md`](docs/benchmarks.md).

</td>
<td width="50%" valign="top">

### Correct

Every file is hashed and verified end to end before it gets its real name. An interrupted transfer resumes from the last committed byte — re-running a send streams only what the receiver still needs.

</td>
</tr>
<tr>
<td width="50%" valign="top">

### Quiet

No account, no telemetry, no analytics, no ads, no server in the middle. Devices talk directly over your network, and the only outbound request is a single update check you can switch off.

</td>
<td width="50%" valign="top">

### Careful

Nothing lands without an answer: the receiver is asked before a transfer, and “always accept” remembers a pinned key rather than a display name. Hostile file names and paths are sanitised before they touch disk.

</td>
</tr>
</table>

Windows and Linux desktop, Android, and a browser page for receiving without installing anything.

---

## Screenshots

<table>
<tr>
<td align="center" width="33%"><img src="docs/store/desktop-light-send.png" alt="Flit for Windows — Send"><br><sub><b>Windows · Send</b></sub></td>
<td align="center" width="33%"><img src="docs/store/desktop-light-history.png" alt="Flit for Windows — History"><br><sub><b>Windows · History</b></sub></td>
<td align="center" width="33%"><img src="docs/store/desktop-light-settings.png" alt="Flit for Windows — Settings"><br><sub><b>Windows · Settings</b></sub></td>
</tr>
</table>

<table>
<tr>
<td align="center" width="33%"><img src="docs/store/android-light-send.png" alt="Flit for Android — Send"><br><sub><b>Android · Send</b></sub></td>
<td align="center" width="33%"><img src="docs/store/android-light-received.png" alt="Flit for Android — Received"><br><sub><b>Android · Received</b></sub></td>
<td align="center" width="33%"><img src="docs/store/android-light-settings.png" alt="Flit for Android — Settings"><br><sub><b>Android · Settings</b></sub></td>
</tr>
</table>

<h3 align="center">Dark theme</h3>

<table>
<tr>
<td align="center" width="33%"><img src="docs/store/desktop-dark-send.png" alt="Flit for Windows — Send, dark"><br><sub><b>Windows · Send</b></sub></td>
<td align="center" width="33%"><img src="docs/store/desktop-dark-history.png" alt="Flit for Windows — History, dark"><br><sub><b>Windows · History</b></sub></td>
<td align="center" width="33%"><img src="docs/store/desktop-dark-settings.png" alt="Flit for Windows — Settings, dark"><br><sub><b>Windows · Settings</b></sub></td>
</tr>
</table>

<table>
<tr>
<td align="center" width="33%"><img src="docs/store/android-dark-send.png" alt="Flit for Android — Send, dark"><br><sub><b>Android · Send</b></sub></td>
<td align="center" width="33%"><img src="docs/store/android-dark-received.png" alt="Flit for Android — Received, dark"><br><sub><b>Android · Received</b></sub></td>
<td align="center" width="33%"><img src="docs/store/android-dark-settings.png" alt="Flit for Android — Settings, dark"><br><sub><b>Android · Settings</b></sub></td>
</tr>
</table>

---

## How it works

Two devices on the same network talk directly to each other over HTTP/1.1 inside TLS 1.3:

1. **Find each other.** Devices announce themselves over UDP multicast, and fall back to scanning the local subnet when multicast is blocked.
2. **Pin the key.** The sender pins the receiver's Ed25519 fingerprint from that announce. A certificate that does not match is a hard failure, before any file is sent.
3. **Stream with resume.** Files are uploaded one `PUT` per file with `Content-Range` for resume. Small files are batched into a single pack request, which is what makes ten thousand files finish in under a minute instead of ten.

The phone opens on **Receive** — a beacon that listens and nothing else — with **Recent** behind the clock capsule and **Send** as a compact composer. The desktop window is the device list, one row of intent chips and the tray. Closing the window keeps Flit in the tray so it keeps receiving; a switch in Settings can make the close button quit instead.

The full wire specification is in [`docs/protocol.md`](docs/protocol.md).

---

## Install

### Windows 10/11

The [1.0.0 release](https://github.com/rudra-th/Flit/releases/tag/v1.0.0) has two ways to run the desktop window:

| Asset | What it is |
| --- | --- |
| [`Flit-1.0.0-windows-x64-setup.exe`](https://github.com/rudra-th/Flit/releases/download/v1.0.0/Flit-1.0.0-windows-x64-setup.exe) | Per-user NSIS installer. No admin prompt, installs under `%LOCALAPPDATA%\Flit`, adds a Start menu entry. |
| [`Flit-1.0.0-windows-x64.zip`](https://github.com/rudra-th/Flit/releases/download/v1.0.0/Flit-1.0.0-windows-x64.zip) | Portable build. Unzip anywhere and run `flit-desktop.exe`. |

> **Unsigned installer.** SmartScreen warns on first launch — choose **More info → Run anyway** after checking the file against `SHA256SUMS.txt` in the release. The installer fetches the WebView2 runtime if Windows 10 does not already have it.

- **Auto-update:** `latest.json` in each release names the version and signs the setup executable. **Install and restart** checks the download against Flit's own key and swaps itself in. The check runs once when the window opens, carries no identifier, and can be turned off in Preferences; **Check now** still works.
- **Firewall:** allow Flit on private networks the first time it listens, or other devices will see the PC and never connect. The Doctor screen repeats this advice when the receiver is unreachable.
- **Uninstalling** removes the program, identity and send history from `%APPDATA%\Flit`. Files you received stay in `Downloads\Flit`.
- Every green `package (windows)` CI run also leaves the same pair as the `flit-windows-x64` Actions artifact.

### Android 8.0+

Download [`Flit-1.0.0-android.apk`](https://github.com/rudra-th/Flit/releases/download/v1.0.0/Flit-1.0.0-android.apk) — signed with Flit's release key for `arm64-v8a` and `x86_64`, `versionCode 9`. Or sideload with USB debugging:

```sh
adb uninstall dev.flit.android   # only if a 0.1.1 debug build is installed
adb install Flit-1.0.0-android.apk
```

- **In-app updates:** once on open, the same single HTTPS GET as the desktop checks for a newer build. The APK is downloaded, hashed against the manifest's SHA-256, and only a matching file is handed to Android's package installer. Declining notifications or disabling the check leaves receiving untouched.
- **No permissions to receive.** Notifications are requested only if you switch them on. On first run the phone asks for its name (two random words, one tap to shuffle); that name is a label — what Flit actually pins is the fingerprint.
- **Received files** land in `Download/Flit`, `Pictures/Flit` and `Movies/Flit`, browsable from **Recent** grouped by day.
- The uninstall above is a one-time cost only for the old debug-signed 0.1.1 build; from 0.1.2 on, upgrades keep identity, trust list and files.

### Build from source

Requires Rust 1.85+ (pinned in `rust-toolchain.toml`).

```sh
cargo test --workspace
cargo run -p flit-cli -- doctor
cargo run -p flit-cli -- --version
```

`flit doctor` prints build and protocol facts and runs the self-checks behind the safety claims — no network involved. CI runs the suite on Linux, Windows and macOS. If a local policy blocks a freshly built executable (Windows Smart App Control, for one), run the same suite in a container:

```sh
docker run --rm -v "$PWD:/work" -w /work rust:1.99-bookworm cargo test --workspace
```

### Desktop development

```sh
cd apps/desktop
npm install
npm run tauri dev
```

`npm run dev` opens the window in a browser against a demo engine, which is how the design gets reviewed without a display. Demo code is compiled out of release builds. The Rust half is its own workspace so `cargo test --workspace` never needs webkit2gtk; to gate it, use the image with the window libraries:

```sh
docker build -t flit-desktop-gate -f apps/desktop/gate.Dockerfile apps/desktop
docker run --rm -v "$PWD:/src" -w /src/apps/desktop/src-tauri \
  flit-desktop-gate cargo clippy --all-targets -- -D warnings
```

CI runs the same check plus the frontend build on every push. Android build steps live in [`apps/android/README.md`](apps/android/README.md).

### Share with a browser

A borrowed computer needs nothing installed: **Share in a browser** serves a read-only page on port `47822` — nothing is uploaded, files stay on the sender's machine.

---

## CLI quick start

Two terminals on one machine are enough to see the pipeline work:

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

# a link or a note, carried inline in the manifest
cargo run -p flit-cli -- send --text "https://example.com/q3" \
    --name q3-link.txt --to 127.0.0.1:47821 --fingerprint <fingerprint from terminal 1>
```

- A folder keeps its name at the receiver (`recv/photos/…`), including subdirectories. Empty directories are not recreated, and symlinks or special files are skipped rather than followed — a folder with nothing sendable is refused.
- `send --text` carries the string inside the manifest, so there is no body to stream; the receiver verifies the UTF-8 bytes at commit. `--name` (default `clipboard.txt`) is the offered label for older receivers.
- A wrong fingerprint fails during the handshake, before any request is sent.
- Add `--pin 482913` to `serve` and the same `--pin` to `send` to require a code for first contact. Three wrong guesses from one address cost a minute, and `/info` still answers so discovery can learn a PIN is wanted.

### Finding devices

```sh
# terminal 1 (or another machine)
cargo run -p flit-cli -- serve --dir ./recv

# terminal 2
cargo run -p flit-cli -- discover
cargo run -p flit-cli -- discover --scan          # when multicast is filtered
cargo run -p flit-cli -- discover --json          # for scripts
```

`discover` listens for a few seconds and prints each device's name, address, device id and how it was found; the full fingerprint is printed at the end, ready to paste into `send --fingerprint`.

`--scan` adds the fallback: a TLS `/info` probe across this machine's private /24s, 32 at a time, 300 ms per host. Public subnets are never scanned, and a scan that runs out of its 10 s budget says so. Use `--scan-port` when the receiver is not on `47821`. `serve --no-announce` keeps a device off the list entirely; a silent device can still send, it just cannot be found by discovery.

---

## Security & privacy

- **Pinned TLS 1.3.** Certificates are tied to Ed25519 identities; a mismatched fingerprint is a hard failure.
- **Verified files, untrusted names.** Every item is hashed before it gets its real name, and paths are sanitised before they touch disk.
- **Consent first.** The receiver answers before a transfer; “always accept” pins a key, not a name.
- **No telemetry, no account, no cloud.** The only outbound request is the update check against GitHub Releases, and it can be turned off.
- **Signing.** The Windows installer ships unsigned; the Android APK is signed with the same Flit release key on every release. A signature says who packaged a file, not that the program is safe. No external audit yet — compare fingerprints out of band the first time you trust a device.

What Flit defends against, what it explicitly does not, and how to report a problem are in [`SECURITY.md`](SECURITY.md). The privacy policy is in [`PRIVACY.md`](PRIVACY.md).

---

## Repository layout

```text
crates/
  flit-api/        wire types: info, manifest, errors, limits
  flit-crypto/     Ed25519 identity, fingerprints, display names, key file
  flit-storage/    hostile-path sanitizing, conflict naming
  flit-discovery/  multicast announce, subnet scan, peer table
  flit-client/     dial, pin, streaming send, resume, probe
  flit-server/     TLS listener, sessions, verify, commit
  flit-core/       engine facade for every UI
  flit-cli/        headless binary: serve, send, discover, doctor, identity
  flit-bench/      reproducible benchmarks
apps/
  desktop/         React 19 window: devices, send tray, history, doctor
    src-tauri/     Tauri shell: engine host, commands, tray icon
  android/         Kotlin + Compose phone app
docs/
  protocol.md      normative wire specification
  benchmarks.md    measured numbers, method and known gaps
  store/           Orion Store listing kit
site/              static landing page at rudra-th.github.io/Flit/
```

---

## Links

- **Website:** [rudra-th.github.io/Flit](https://rudra-th.github.io/Flit/) · [design notes](site/README.md)
- **Releases:** [github.com/rudra-th/Flit/releases](https://github.com/rudra-th/Flit/releases)
- **Protocol spec:** [`docs/protocol.md`](docs/protocol.md)
- **Benchmarks:** [`docs/benchmarks.md`](docs/benchmarks.md) · **Roadmap:** [`docs/roadmap.md`](docs/roadmap.md)
- **Security:** [`SECURITY.md`](SECURITY.md) · **Privacy:** [`PRIVACY.md`](PRIVACY.md)
- **Issues & features:** [open an issue](https://github.com/rudra-th/Flit/issues/new) — the desktop Settings page can prefill one for you.

## Licence

[MIT](LICENSE-MIT) OR [Apache-2.0](LICENSE-APACHE), at your option.
