# Flit — Orion Store listing

## Core listing fields

| Field | Value |
| --- | --- |
| Name | Flit |
| Tagline | Files, straight across. |
| Short description | Send files, folders and text between your phone and computer over your own Wi-Fi. No account, no cloud, no cable. |
| Catalog ID | `flit` |
| Version / latestVersion | `1.0.0` / `Latest` |
| Category | `Utility` |
| Platform | `Android` |
| Package name | `dev.flit.android` |
| Release keyword | `android` |
| Size | `Varies` |
| Author | `Flit contributors` |
| Repository | `rudra-th/Flit` |
| Repo URL | https://github.com/rudra-th/Flit |
| Download URL | `#` |
| Homepage | https://rudra-th.github.io/Flit |
| License | Open source (see repository) |

APK resolution: Orion picks `Flit-1.0.0-android.apk` from the `v1.0.0` GitHub
release because of `releaseKeyword: "android"`. Versions are read from the
release tag, so `apps.json` carries `1.0.0` for display and the catalog worker
keeps it current on later releases.

## Store assets

All images are 1:1 usable as direct `raw.githubusercontent.com` links once
`docs/store/` is committed and pushed to `main`.

| File | Dimensions | Purpose |
| --- | --- | --- |
| `flit-icon-512.png` | 512×512 | App icon |
| `banner.png` | 1200×630 | Feature graphic / social banner |
| `android-light-send.png` | 1200×2652 | Phone screenshot — Send |
| `android-light-received.png` | 1200×2652 | Phone screenshot — Received |
| `android-light-settings.png` | 1200×2652 | Phone screenshot — Settings |
| `android-dark-send.png` | 1200×2652 | Phone screenshot — Send (dark) |
| `android-dark-received.png` | 1200×2652 | Phone screenshot — Received (dark) |
| `android-dark-settings.png` | 1200×2652 | Phone screenshot — Settings (dark) |
| `desktop-light-send.png` | 2240×1560 | Windows screenshot — Send (light) |
| `desktop-light-history.png` | 2240×1560 | Windows screenshot — History (light) |
| `desktop-light-settings.png` | 2240×1560 | Windows screenshot — Settings (light) |
| `desktop-dark-send.png` | 2240×1560 | Windows screenshot — Send (dark) |
| `desktop-dark-history.png` | 2240×1560 | Windows screenshot — History (dark) |
| `desktop-dark-settings.png` | 2240×1560 | Windows screenshot — Settings (dark) |

Raw base URL: `https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/`

Screenshots in `apps.json` order (Android listing):

1. `android-light-send.png`
2. `android-light-received.png`
3. `android-light-settings.png`
4. `android-dark-send.png`
5. `android-dark-received.png`
6. `android-dark-settings.png`

## Store description

### Short (≤ 160 chars)

Send files, folders and text between your phone and computer over your own Wi-Fi. No account, no cloud, no cable.

### Full

**Files, straight across.**

Flit moves files, folders and text between your phone and computer over the
Wi-Fi network you already have. No account to create, nothing uploaded to a
cloud, no cable to find. Open Flit on both devices, pick a peer, and send.

Built for real transfers:

- **Any size, any count** — send single files, whole folders with thousands of
  files, or a quick note as text. Folders keep their structure.
- **Resumable and verified** — every item is checked end to end before it gets
  its real name. If a transfer is interrupted, sending again streams only the
  bytes the receiver still needs.
- **No silent drops** — the receiver is asked before anything is accepted.
  “Always accept” remembers a pinned key, not just a display name.
- **Private by design** — devices talk directly over the local network through
  a pinned TLS 1.3 transport. Pairing pins device fingerprints, and the
  display name is only a label.
- **Phone and computer together** — a native Android app and a Windows desktop
  app share the same protocol and find each other automatically on the same
  network.
- **Light and dark** — Flit's green palette by default (with optional Material
  You colours on Android 12+), an adaptive Windows interface, and
  reduced-motion support.
- **Small extras that help** — pin a device so it stays at the top, send by IP
  address when discovery is blocked, share files to any browser on the network,
  and keep a local history of what was sent and received.

Flit has no telemetry and no ads. Files never leave your network. Free and open
source at https://github.com/rudra-th/Flit.

## Feature bullets (for a store listing UI)

- Direct device-to-device transfer over local Wi-Fi
- Files, folders and inline text
- Resumable sends with end-to-end verification
- Receiver approval per transfer, remembered by pinned key
- Pin devices; send by address when discovery is blocked
- Flit green light/dark on Android (optional Material You palette); adaptive light/dark on Windows
- No account, no cloud, no telemetry

## Android notes

- Minimum Android 8.0 (API 26+); compiles and targets API 36.
- Permissions are all local-transfer related: network/Wi-Fi state and multicast
  (peer discovery), foreground service (keep receiving while the app is in the
  background), notifications (transfer status), and install-packages (in-app
  update installer).
- No analytics SDK, no advertising ID, no third-party trackers.

## Privacy summary

- **No telemetry or analytics.** Flit does not collect, transmit or sell usage
  data.
- **No cloud.** Transfers go directly between devices on the local network.
  Nothing is uploaded to a Flit server.
- **One network request.** Update checks fetch a small static `latest.json`
  from GitHub Releases; history and settings stay on the device.
- **Open source.** Audit the code at https://github.com/rudra-th/Flit.

Full policy: [`PRIVACY.md`](../../PRIVACY.md).

## Windows / PC companion (optional second catalog entry)

Flit also ships a Windows 10/11 x64 app:

- Release assets: `Flit-1.0.0-windows-x64-setup.exe` (installer) and
  `Flit-1.0.0-windows-x64.zip` (portable)
- Release keyword: `windows`
- Latest assets are attached to the same `v1.0.0` GitHub release
- Desktop screenshots: `desktop-*.png` in this folder

The desktop app is unsigned (Windows SmartScreen may warn on first launch) and
is a companion to the Android app, not a replacement for it. Submit it only if
Orion accepts a second, Windows entry for the same repository.
