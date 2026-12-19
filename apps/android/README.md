# Flit for Android

The phone as a peer. It opens on **Receive**, a beacon that listens and nothing
else; what has crossed is one tap away in **Recent**, and sending is one compact
composer. It announces itself under its own name, and it appears on the computer
with the fingerprint that key pins.

## What is here

| Path | What it is |
| --- | --- |
| `app/src/main/java/dev/flit/android/HomeViewModel.kt` | starts and stops the engine, holds the multicast lock, polls for peers, owns settings, transfers and update state |
| `app/src/main/java/dev/flit/android/HomeScreen.kt` | the shell: three tabs, the top bar with the Recent capsule, the page transition and the update chip |
| `app/src/main/java/dev/flit/android/ui/FlitDock.kt` | the floating capsule dock: touch-down lens, 1:1 slide, velocity spring and the three labelled tabs |
| `app/src/main/java/dev/flit/android/OnboardingScreen.kt` | first run: the one question that names this phone before the receiver starts |
| `app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt` | the beacon and its state ladder |
| `app/src/main/java/dev/flit/android/screens/RecentPanel.kt` | the ledger behind the capsule, grouped by day |
| `app/src/main/java/dev/flit/android/screens/SendScreen.kt` | the composer: destination chips, Choose files, the quick intent row and the fallback routes |
| `app/src/main/java/dev/flit/android/screens/TransferDock.kt` | the mini player, the payload tray and the transfer sheet |
| `app/src/main/java/dev/flit/android/screens/SettingsScreen.kt` | the eight settings categories |
| `app/src/main/java/dev/flit/android/screens/SettingsPanels.kt` | trusted devices, the network panel and the reset question |
| `app/src/main/java/dev/flit/android/screens/UpdateSheet.kt` | the launch-check chip and its sheet |
| `app/src/main/java/dev/flit/android/UpdateCheck.kt` | reads the shared release manifest, downloads and verifies an APK |
| `app/src/main/java/dev/flit/android/ffi/` | **generated**, ignored by git — UniFFI's Kotlin for `crates/flit-mobile` |
| `app/src/main/jniLibs/` | **generated**, ignored by git — `libflit_mobile.so` from `cargo ndk` |

Everything below the UI is the same Rust that runs on the desktop. The Kotlin
never sees a manifest, a socket or a certificate.

## The screens

Receive is the landing page and it is deliberately almost empty: one ring that
breathes while the receiver listens, becomes the arc of whatever is arriving
("Receiving 2 of 5 · 42%"), and holds "Saved · 3 files" for a moment when the
last byte lands. A failure leaves the arc in the danger colour with its reason
and a way into Recent; a stopped receiver says so in one sentence and offers one
Retry. There is no count, no list and no card on the page — the ledger moved
behind the clock capsule in the header, where it is grouped by day and followed
by what this session sent.

The three tabs live in one floating glass capsule: 64 dp tall, 20 dp from either
side and never wider than 410 dp. A finger that lands swells the lens and ticks;
a slide past touch slop moves it one-to-one and commits the tab on release with
the finger's velocity. A tap is never consumed, so the tab's own clickable and
TalkBack keep working. On Android 12 and later the capsule draws the page behind
it, blurred; below 12 the same tint is the finished look. Nothing else on the
screen shares the dock's footprint.

A fresh install opens on a name instead of the beacon: one field, a shuffle
button that asks the Rust core for another two-word name, and **Start receiving**.
The receiver does not bind until that name is accepted, so the first announce
already carries it; an install that has a `name` file never sees the screen.

Send is a composer, not a form: a short rail of destination chips sits under
To, then one glass sheet leads with Choose files and keeps Photos, Text, Paste,
Folder and Apps in one even row beneath it. The Apps cell is drawn at full
weight with a faded tile and lock badge, and tapping it says apps are still
being built. It does not read installed packages, ask for a permission or
extract an APK; the cell is a promise, not a feature that half-works. The
address and browser-share routes sit together in one quiet card at the foot. A
payload rides in a mini player above the dock while the device is chosen, and
the transfer sheet is the same player expanded.

Discovery has a real fallback now. Multicast stays the fast path; when nobody
answers, Look again runs the engine's bounded subnet scan instead of re-reading
the same peer table. The phone runs scans only on Wi-Fi or Ethernet, throttles
automatic ones, and starts one shortly after the receiver comes up and again
when Send opens with nobody listed, so the spinner means a scan is actually
running. The desktop does the same once a few seconds after launch when its
list is still empty.

Settings is eight cards: This phone, Receiving, Sending, Appearance, Network,
Updates, Privacy and About. Notifications are a gate rather than a row of
suggestions: switching them on asks for the runtime permission, and refusing
leaves the switch off. The network panel reports discovery as a fact because the
engine cannot stop announcing without a restart; the update switch and Check now
are in Updates; Trusted devices and the identity reset are in Privacy. A new
install defaults to Flit green on every phone; Material You's wallpaper colours
are an optional choice on Android 12 and later. The Appearance card shows the
palette in force, and a settings file written before the choice existed stays
Flit green.

## Building

You need the Android SDK (platform 36, build-tools 36), the NDK, JDK 17 and a
Rust toolchain with the two Android targets. The Gradle wrapper is committed, so
`./gradlew` is all the Android side needs.

```sh
# once
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk

# bindings, from a host build (debug: the release one is stripped). The host
# library is target/debug/libflit_mobile.so on Linux and macOS, and
# target\debug\flit_mobile.dll on Windows — same generator, same output.
cargo build -p flit-mobile --features cli
cargo run -p flit-mobile --features cli --bin uniffi-bindgen -- \
  generate --library target/debug/libflit_mobile.so \
  --language kotlin \
  --out-dir apps/android/app/src/main/java \
  --no-format

# the libraries the APK loads
cargo ndk -t arm64-v8a -t x86_64 -P 26 \
  -o apps/android/app/src/main/jniLibs \
  build --release -p flit-mobile

# the APK
cd apps/android
./gradlew :app:assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`. CI builds the same
thing on every push as the `android (apk)` artifact, so a green run is the
easiest place to get one.

### The pair must come from one revision

The bindings and the libraries are separate generated files, and only the pair
from the same revision agrees. A fresh binding over an old library builds
without complaint and then dies on the phone with `Error looking up function
'uniffi_flit_mobile_…'` under *The receiver did not start* — the Kotlin asks for
a symbol the packed library does not export.

Every build therefore runs `verifyNativeSurface` first (wired into `preBuild`).
It reads the native function names out of the generated Kotlin and checks that
each one is present in `libflit_mobile.so` for both ABIs, failing with the
missing names instead of packing a broken APK. If it fails, rebuild both halves
with the commands above — or take both from one green CI run, where the
`flit-android-ffi` artifact holds `ffi/` and `jniLibs/` from the same commit:

```sh
gh run download --name flit-android-ffi --dir /tmp/flit-ffi
cp -r /tmp/flit-ffi/ffi apps/android/app/src/main/java/dev/flit/android/
cp -r /tmp/flit-ffi/jniLibs apps/android/app/src/main/
```

The generated Kotlin is the whole native surface: the first-run screen's
shuffle calls `randomName()` and the receiver starts with
`start(dataDir, autoAccept, trusted, firstName)`. Neither is a second protocol:
the generator is the same one `flit-crypto` uses on a fresh install and writes
nothing, and the name is saved by `start` before the socket binds. On Windows
the host library the generator reads is `target\debug\flit_mobile.dll`; the
Linux and macOS name is in the command above.

A tag builds the release APK instead, signed with the project's key:

```sh
FLIT_KEYSTORE=/path/to/flit-release.jks \
FLIT_KEYSTORE_PASSWORD=… FLIT_KEY_ALIAS=flit FLIT_KEY_PASSWORD=… \
./gradlew :app:assembleRelease
```

Without those four variables the release build is unsigned; CI refuses to publish
one. The key is base64 in the `ANDROID_KEYSTORE_BASE64` secret, with
`ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS` and `ANDROID_KEY_PASSWORD`
beside it.

## Version and the update path

`versionName` is `1.0.0` and `versionCode` is `9`. Android compares only the
integer: a release that renames itself without a code bump is not an update, and
a code that jumps without a rename is. The code goes up by exactly one per
release, and CI reads it back out of the built APK with `aapt` rather than
guessing it from the tag.

Both apps read one manifest, `latest.json`, from
`https://github.com/rudra-th/Flit/releases/latest/download/latest.json`. The
phone's entry looks like this (the size is illustrative; the published manifest
carries the built APK's real size and hash):

```json
{
  "version": "1.0.0",
  "platforms": {
    "android": {
      "version": "1.0.0",
      "versionCode": 9,
      "size": 15581813,
      "url": "https://github.com/rudra-th/Flit/releases/download/v1.0.0/Flit-1.0.0-android.apk",
      "sha256": "…64 lowercase hex characters…"
    }
  }
}
```

`UpdateManifest` rejects an entry rather than repairing it: a string
`versionCode`, a code or size of zero, a malformed hash, or a URL that is not
HTTPS. A missing or malformed `platforms.android` is not a broken file — it
reads as "nothing for me" and the app stays quiet. The release build accepts
HTTPS only; a `file:` URL is a debug-only convenience.

The check runs once when the app opens, after the first frame. A failure stays
quiet on the beacon and the reason is in Settings → Updates, where Check now can
ask again. A download goes to
`cache/updates/Flit-<version>.apk.part`, is hashed while it streams, and only a
matching digest renames it to the file the installer sees. The verified APK is
handed over through the FileProvider authority
`dev.flit.android.fileprovider`, whose `updates` path is declared in
`res/xml/file_paths.xml`; Android then asks once to allow installs from Flit,
and the install remains a confirmation the person gives. A build distributed
through Play would not be allowed to replace itself, so a store build would drop
this path and keep only the check.

### Testing the update path without publishing

The manifest URL is a build field, not a setting. A debug build can be pointed at
a file on the test phone:

```sh
./gradlew :app:assembleDebug -Pflit.updateManifest=file:///data/user/0/dev.flit.android/files/latest.json
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb push latest.json /data/local/tmp/latest.json
adb push Flit-1.0.0-android.apk /data/local/tmp/Flit-1.0.0-android.apk
adb shell run-as dev.flit.android sh -c \
  'cat /data/local/tmp/latest.json > files/latest.json && cat /data/local/tmp/Flit-1.0.0-android.apk > files/Flit-1.0.0-android.apk'
```

Point the manifest's `url` at
`file:///data/user/0/dev.flit.android/files/Flit-1.0.0-android.apk`, and make
the phone's current code lower than the manifest's. The same setup proves the
wrong-hash case by changing one character in `sha256`: the sheet must say the
download did not match, and no installer may open. `file:` URLs are refused in a
release build, so the published app can only be exercised against the real
manifest.

## Installing

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The debug APK is signed with the debug key: fine for a phone you own, not for
distribution. It carries `arm64-v8a` and `x86_64`; an old 32-bit phone will
install and then fail to load the library.

Every published build since 0.1.2 is signed with the release key, so it installs
over the last one and keeps the identity, the trust list and the received files.
The 0.1.1 debug build has to be uninstalled once, because its signature came
from CI's throwaway key. From 0.5 an installed release can also replace itself:
the launch check downloads, hashes and hands the verified APK to Android's
installer. Settings → **Check for updates** asks immediately.

## What it asks for

Seven normal permissions, none prompted at runtime: `INTERNET` for the listener,
`ACCESS_NETWORK_STATE` and `ACCESS_WIFI_STATE` to see the network,
`CHANGE_WIFI_MULTICAST_STATE` so the Wi-Fi stack stops filtering other devices'
announcements, `FOREGROUND_SERVICE` and `FOREGROUND_SERVICE_DATA_SYNC` so a
transfer outlives the screen going dark, and `REQUEST_INSTALL_PACKAGES` so a
verified update can open the installer. No location permission, no storage
permission: the identity lives in the app's own `filesDir`, and received files
are copied into the public store (`Download/Flit`, `Pictures/Flit`,
`Movies/Flit`) with MediaStore, which needs no permission for the app's own
writes on Android 10 and later.

`POST_NOTIFICATIONS` is the one runtime permission. It is asked when notices are
switched on in Settings, not at launch; declining leaves the switch off and
changes nothing about receiving.

Android hides multicast from apps unless a `MulticastLock` is held, so the app
takes one while the screen is alive. Without it the phone announces but never
hears anyone, which looks exactly like a broken receiver.

## The name and the fingerprint

On first run the phone asks for a name, with a shuffle button backed by
`flit-crypto`'s two-word list — `quiet heron`, `slate otter`. The chosen name is
saved in `name` beside `identity.key` before the receiver binds, so the first
announce carries it and an install that already has the file never sees the
question. The card's **Change** button edits that file; the receiver is restarted
afterwards, because the announce carries the name the engine started with. A
name is a label: it can be anything, including something another device already
uses.

Under it the card shows the first 16 hex characters of the fingerprint. That is
the value the computer pins on the first send, and the only claim about identity
either screen can make.
