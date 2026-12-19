# Submitting Flit to the Orion Store

Orion catalog requests go to **https://github.com/RookieEnough/Orion-Data/issues**
(not the Orion-Store repo). You can also use the Orion Store Android app:
**About → Submit app**, which files the same request on Orion-Data.

## Before you submit

1. Commit and push `docs/store/` to `main` so every image URL below resolves:

   ```powershell
   git add docs/store
   git commit -m "Add Orion Store listing assets"
   git push origin main
   ```

   Verify a URL in a browser (should show the PNG, not a 404):
   https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/flit-icon-512.png

   If the default branch is ever renamed, update every raw URL in
   `apps.json` entry below to match.

2. Confirm the release is public and still has the `android` APK:
   https://github.com/rudra-th/Flit/releases/tag/v1.0.0
   (expected asset: `Flit-1.0.0-android.apk`).

3. Do **not** bump the version. Flit stays at `1.0.0` for this listing.

## Option A — open a catalog request issue (recommended)

Open **New issue** on https://github.com/RookieEnough/Orion-Data/issues and
paste the title and body below. If the repo offers an app-request form, use its
fields and mirror these values.

### Title

```text
Add Flit — local file and text transfer between Android and Windows
```

### Body

```markdown
### App

- **Name:** Flit
- **Tagline:** Files, straight across.
- **ID (suggested):** `flit`
- **Version:** `1.0.0`
- **Category:** `Utility`
- **Platform:** `Android`
- **Package name:** `dev.flit.android`
- **Release keyword:** `android` (asset `Flit-1.0.0-android.apk` on tag `v1.0.0`)
- **License:** Open source
- **Author:** Flit contributors
- **Size:** Varies
- **Repository:** https://github.com/rudra-th/Flit
- **Homepage:** https://rudra-th.github.io/Flit
- **Download URL:** `#` (resolved from the GitHub release)

### Description

Send files, folders and text between your phone and Windows computer straight
over your own Wi-Fi. No account, no cloud, no cable. Transfers are direct,
resumable and verified end to end; the receiver approves every send and
pairing pins device keys rather than names. Light and dark Flit green UI on
Android (with an optional Material You palette), adaptive UI on Windows. No
telemetry, no ads, free and open source.

### Icon (512×512)

https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/flit-icon-512.png

### Screenshots (1200×2652)

1. https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-light-send.png
2. https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-light-received.png
3. https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-light-settings.png
4. https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-dark-send.png
5. https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-dark-received.png
6. https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-dark-settings.png

### Feature graphic

https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/banner.png

### `apps.json` entry

```json
{
  "id": "flit",
  "name": "Flit",
  "description": "Send files, folders and text between your phone and computer over your own Wi-Fi. No account, no cloud, no cable. Direct, resumable transfers with receiver approval and pinned keys.",
  "icon": "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/flit-icon-512.png",
  "version": "1.0.0",
  "latestVersion": "Latest",
  "downloadUrl": "#",
  "repoUrl": "https://github.com/rudra-th/Flit",
  "githubRepo": "rudra-th/Flit",
  "releaseKeyword": "android",
  "packageName": "dev.flit.android",
  "category": "Utility",
  "platform": "Android",
  "size": "Varies",
  "author": "Flit contributors",
  "screenshots": [
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-light-send.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-light-received.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-light-settings.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-dark-send.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-dark-received.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/android-dark-settings.png"
  ]
}
```

### Privacy and permissions

No accounts, no ads, no analytics or telemetry. Files move directly between
devices on the local network; the only outbound request is the update check
against GitHub Releases. Android permissions are used only for local
discovery, receiving in the background, transfer notifications and in-app
updates.
```

## Option B — pull request to Orion-Data

If you prefer a direct PR:

1. Fork `RookieEnough/Orion-Data`.
2. Add the JSON object above to the `apps.json` array (keep alphabetical or
   append, matching the file's existing style; valid JSON, no trailing comma).
3. Commit, push, and open a PR titled
   `Add Flit to catalog` with the description from the issue body above.

The build workflow compiles `apps.json` to the `data` branch; no binary or
image should be committed to Orion-Data — only the JSON entry.

## Optional — Windows (PC) companion entry

Only if you also want Flit's Windows app listed. Orion stores one platform per
entry, so Windows needs its own object with a distinct `id` (`flit-windows`).
It can be submitted in the same issue as the Android entry. `releaseKeyword`
`setup.exe` selects `Flit-1.0.0-windows-x64-setup.exe` from the release
(`platform: "Windows"` is the value Orion uses for native Windows apps):

```json
{
  "id": "flit-windows",
  "name": "Flit for Windows",
  "description": "Send files, folders and text between your Windows computer and phone over your own Wi-Fi. No account, no cloud, no cable.",
  "icon": "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/flit-icon-512.png",
  "version": "1.0.0",
  "latestVersion": "Latest",
  "downloadUrl": "#",
  "repoUrl": "https://github.com/rudra-th/Flit",
  "githubRepo": "rudra-th/Flit",
  "releaseKeyword": "setup.exe",
  "packageName": "",
  "category": "Utility",
  "platform": "Windows",
  "size": "Varies",
  "author": "Flit contributors",
  "screenshots": [
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/desktop-light-send.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/desktop-light-history.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/desktop-light-settings.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/desktop-dark-send.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/desktop-dark-history.png",
    "https://raw.githubusercontent.com/rudra-th/Flit/main/docs/store/desktop-dark-settings.png"
  ]
}
```

## After it lands

- Open Orion Store, search **Flit**, install on Android and verify:
  - name, icon, banner and screenshots render;
  - version shows `1.0.0`;
  - the download resolves to `Flit-1.0.0-android.apk`;
  - launch, onboarding and a send/receive round trip work.
- Future updates: publish a new GitHub release with an APK whose name still
  contains `android` (e.g. `Flit-1.0.1-android.apk`). Orion reads the release
  tag, so no `apps.json` change is needed for version bumps.
