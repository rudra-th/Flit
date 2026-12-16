# Roadmap

What is decided, what is deferred, and the order the remaining work has to
happen in. Protocol details live in [`protocol.md`](protocol.md); this file is
about scope and sequence.

## v1

Files and text, between the Android app, the desktop app and the CLI. Consent
is cryptographic (§4 of the protocol): a sender proves an identity with a
client certificate, the person answers a sheet, and "always accept" remembers
the fingerprint, never the name.

Nothing about receiving may require setup in advance. A person who has never
opened the app still sees a question, answers it, and gets the file.

## Decided

**Folder sending is v1.** A folder keeps its own name and its subdirectories at
the receiver, and travels as one manifest with one progress lane and one cancel.
The question names the tree instead of counting ninety files one by one, and
each file is still hashed and verified before it gets its real name. The tree
is the regular files inside it: an empty directory is not recreated, and a link
is skipped rather than followed, so the receiver gets what was in the folder
and nothing a link pointed at.

**"Stay discoverable" means while the app is open.** No foreground service, no
persistent notification, no promise the battery has to keep. The receiver lives
as long as the process does, and the UI is honest about that: the Receive tab
is the state. Revisit only if people ask for receiving while the phone is in a
pocket.

**The browser page is served by the sender.** A person who wants to hand files
to a borrowed computer picks them as usual and chooses to open them in a
browser. The sending device — phone or desktop — serves them on port 47822 and
shows a short address, and the computer downloads from it. Nothing is installed
on the computer, and nothing is uploaded to the sender: the bytes go straight
from the sender's disk to the browser.

Port 47822 is tried first because it is the one a person may have seen on
another screen, but it is not a requirement. If something else already holds
it, the share opens on a free port and the address shows that port; the URL is
the whole instruction, so the fallback costs the person nothing.

The address is set in mono and never truncated, because half a URL read out
loud is a support call. A scannable code is a later addition: v1 keeps the
address readable and copyable, and a scanner in the app would only matter if
the phone were receiving from a screen, which is the opposite direction.

## Where it stands

1. **Consent.** The engine, the sheet, the saved policy and the trusted list are
   in place on the phone and on the desktop. The matrix in
   `docs/verification.md` is the gate; its record for 1.0.0 is the launch pass,
   which still has to be walked on one phone and one PC. The remaining cases
   need a second sender identity and a second LAN address, which the CLI's
   `--identity` and `--bind` flags provide.
2. **The browser share.** The token lifecycle and read-only listener from §8,
   the page, and downloads that resume are in place. The page loads no script
   and makes no third-party request, so it works on a network with no internet.
3. **The share UI.** Both shells offer "Share in a browser", show the address
   and when the share ends, copy it, and stop it on request. The panel is the
   same instruction on either screen, and the address is never truncated.
4. **The first build anyone can run.** `v0.1.2` is published as a GitHub
   pre-release from a tag: the Windows installer, the portable zip and a signed
   APK, with checksums. CI builds all three, so the release holds exactly what
   the run passed. It was deliberately kept below 1.0; the Windows installer was
   unsigned, and a store listing is remaining release work, not engine work.
5. **Two destinations.** `v0.2.0` replaces the three-tab window with Send and
   History, moves identity, the network doctor and every setting behind the
   identity chip, and makes the tray the first thing you fill rather than the
   devices. The desktop raises a toast for the two things worth interrupting
   for, and the phone does the same through its own two channels. History holds
   both directions, with a filter and a resend.
6. **Updating itself.** The same release is the first that can replace itself:
   a signed manifest, a download checked against Flit's own key, and an install
   that restarts the app. Automatic checks are opt-in and off by default; the
   phone opens the release page instead of installing anything. What this does
   not do is make the Windows installer Authenticode-signed, which is still the
   one thing standing between a first install and a warning screen.
7. **The transfer, from first byte to saved file.** `v0.3.0` makes the transfer
   itself the thing on screen. The send bar becomes the lane and the receive
   question becomes the arrival, so choosing, watching and finishing are one
   surface rather than three. The engine names its phase — preparing, waiting,
   sending, finishing — because hashing a large file and waiting for a person
   both look like zero bytes a second. The receiver reports progress too, so
   both screens move at once. A finished transfer stays until Done; a batch that
   lost an item says "Partly sent", never "Sent". A send that stops moving for
   45 seconds says so and offers Retry, which resumes from the bytes the
   receiver already holds.
8. **Sharing from another app.** Android's share sheet lists Flit. A photo from
   Gallery, several files from Files, or a line of text from a browser lands in
   the tray as a staged item, deduplicated, with the device list ready. Nothing
   is sent until the person chooses a device and presses Send.
9. **The phone's material.** `v0.4.0` is a visual release: the same screens,
   flows and words, in frosted porcelain. One cool ground carries three large
   low-alpha colour blooms; panels are translucent white with a bright top edge,
   a wash from ten percent at the top to three at the bottom, and a soft shadow;
   the tab bar floats as a glass capsule with the content scrolling underneath.
   Material You retints the glass instead of replacing it, so the wallpaper's
   primary becomes the accent on top of the blooms. Day and night are the same
   design rather than an inversion, and at night the accent glows through the
   glass. Springs carry the motion, the completion check draws itself once, and
   reduced motion changes state in a single frame. The desktop is untouched.
10. **The premium pass, `v0.5.0`.** Both apps are repainted rather than
    rerouted: the phone gets a beacon-only Receive, a Recent panel behind a
    header capsule, a six-intent Send palette and eight Settings categories on a
    hold-and-slide dock; the desktop gets the same material, a Preferences
    window, intent chips above the tray and a launch update check. The release
    adds the phone's version to the update manifest and ships `versionCode 7`.
11. **The touch pass, `v0.6.0`.** The phone's three tabs ride in a floating
    glass capsule that swells, slides 1:1 and springs on release; the frosted
    glass samples the page behind it on Android 12 and later; a fresh install
    asks for the phone's name before the receiver starts; Material You is the
    default palette with Flit green still a choice; Send becomes a compact
    composer with a visibly locked Apps cell; and discovery gains its bounded
    subnet scan fallback on both apps. `versionCode 8`.
12. **The 1.0.0 launch.** No engine or UI feature changes: 1.0.0 is the 0.6
    surface with the release metadata settled. The Android build is
    `versionCode 9`, CI runs the Android JVM tests and lint on every push, and
    the Windows installer ships unsigned on purpose; SmartScreen warns once and
    the README says how to continue. SignPath Foundation signing is deferred,
    with the pipeline left dormant behind the unset `FLIT_SIGNPATH` variable.
    The APK keeps the same release key and `versionCode 9` installs over 8.

## Known issues

- **Linux desktop: `glib` 0.18.** GHSA-wrw7-89jp-8q8g is an unsound `Iterator`
  implementation in `glib::VariantStrIter` that can dereference a null pointer
  instead of returning an item; it is fixed in `glib` 0.20. Flit gets `glib`
  0.18 through `gtk` 0.18, the GTK 3 bindings Tauri 2.12 builds against. That
  dependency is target-gated to Linux, so the Windows installer, the portable
  zip and the Android APK never compile it, and 1.0 publishes no Linux build —
  but a Linux desktop built from source still carries the crash. The impact is
  a crash, not memory corruption or privilege. Tauri 2.13 moves to `gtk` 0.19
  and `glib` 0.22; that upgrade is the first item of the 1.0.1 dependency pass.
  Dependabot alert #2 is dismissed as tolerable risk until then.

## Not planned

- Typed addresses are never removed when a code path lands. A code is faster,
  not a replacement for the escape hatch.
- No cloud relay, no account, no address book. The network is the address.
