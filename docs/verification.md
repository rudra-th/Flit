# Verifying consent on real hardware

Consent is the part of Flit that unit tests cannot finish: the question is
drawn by Compose, the answer comes from a tap, and the proof is a TLS handshake
on a phone. These are the cases, what each should look like, and what the wire
says. Run all of them before calling the feature done.

## Setup

- Two devices on the same Wi-Fi: the receiver (phone), and a sender that can
  present or omit a client certificate.
- Receiver: app installed, screen kept awake (`svc power stayon true`), battery
  optimisation off for `dev.flit.android`, Receive tab open. The receiver only
  listens while the process is alive.
- The sender needs: no certificate, an RSA certificate, and an Ed25519
  certificate. Only the Ed25519 one proves an identity the receiver can
  remember (§4.1).
- Read `/info` first: it returns the address the sender should use and must
  answer without any certificate.

## Cases

| # | Case | Expected |
|---|------|----------|
| 1 | `GET /api/v1/info` with no certificate | `200`, no sheet |
| 2 | Prepare with no certificate | Sheet says the sender did not prove an identity; no "always accept" row |
| 3 | Prepare with an RSA certificate | Same as 2: a certificate the receiver cannot read a key from is not an identity |
| 4 | Prepare with an Ed25519 certificate | Sheet shows the alias, the item list, the size, and the fingerprint as a monospace value |
| 5 | Decline | `403 declined`; the sheet closes; the trusted list does not change |
| 6 | No answer for 60 s | `408 no_answer`; the sheet closes by itself |
| 7 | Accept with "always accept" ticked | `201` with `session_id`; the device appears under Settings → Trusted devices, with its name |
| 8 | A fresh send from that same device | No sheet: `201` directly. The log says "trusted device … took its offer without asking" |
| 9 | The same send from a different Ed25519 device | Sheet again |
| 10 | Global "accept files without asking" on | Any device gets `201` with no sheet; the log says "auto-accept is on" |
| 11 | Two devices prepare at once | The second gets `409 busy`, and no second sheet appears |
| 12 | 13 prepares from one address inside a minute | The last ones get `429 rate_limited`, and no sheet appears for them |
| 13 | A prepare that repeats an open manifest from a different address, anonymously | Not adopted: `409 busy` while the first session is open, then a fresh sheet |
| 14 | A tap that lands after the question timed out | "That offer already closed." No trust is granted: case 8 must still ask |

Cases 7–8 and 14 are the ones that were wrong before: trust used to be granted
by the tap rather than by the answered offer, so a late tap silently trusted a
device nobody had accepted anything from.

## Reading the log

The app writes `files/flit.log` in its data directory:

```
adb shell run-as dev.flit.android cat files/flit.log
```

Which decision was taken is logged with its reason, so a missing sheet is
explained rather than guessed at: the policy line on start and on every change
("consent policy: auto-accept …, N trusted device(s)"), the two policy paths
separately, adoption of an open session, and trust being granted only after an
answer was delivered.

## The desktop

The desktop shell runs the same engine and the same two rules, with a dialog
instead of a sheet. What to check once, on Windows:

- One interruption, not two. With notifications on and the window not in front,
  an offer raises a toast and the window stays where it is; with notifications
  off, the window comes forward instead, because a question nobody sees is a
  decline. With the window in front, the offer is the dialog and nothing else is
  raised.
- "Accept every device" survives a restart, and so does the trusted list. Both
  live in `policy.json`, beside the identity; a `consent.json` from an older
  build is migrated into it once, and a file that will not parse is moved to
  `policy.json.bad` rather than quietly reset.
- A trusted row shows the device's current name and its key; Forget makes the
  next send ask again.
- Escape and a click outside the dialog both decline, and a late answer says
  the transfer already closed.
- "Share in a browser" opens a picker and then a panel with an address; another
  computer on the same Wi-Fi opens the address and downloads the file under its
  own name. Stop makes the address stop answering, and a share left alone
  closes itself after ten minutes and takes the panel with it.

## The transfer

The transfer is the part a person watches, so it gets its own cases. The
desktop demo modes (`?demo=lanes`, `?demo=offer`, `?demo=share`) drive the same
reducer as a real transfer, so every phase can be reviewed without a peer; the
phone needs a real sender for the same walk.

| # | Case | Expected |
|---|------|----------|
| 1 | A 4 GB single file | "Preparing" with its size, never 0% "Sending" while it hashes |
| 2 | The receiver accepts | The sender moves Waiting → Sending, and both bars move at once |
| 3 | The receiver declines | The sender says it was declined; the lane does not freeze at 0% |
| 4 | Cancel at 50% | Cancelled at the bytes reached, the tray comes back, nothing says Sent |
| 5 | A batch with one refused item | "Partly sent", with the refused item still named |
| 6 | The sender disappears mid-stream | After 45 s the lane says the peer stopped and offers Retry; Retry resumes from the receiver's offsets and the final hash matches |
| 7 | The transfer finishes | The stage stays until Done; Done clears the stage and that arrival's lane |
| 8 | Reduced motion | The fill and head do not animate; the numbers still update |
| 9 | A screen reader | The lane's bar reports a percentage and a byte sentence; the stage announces quarters and the end, not every tick |
| 10 | 200% zoom | No lane is clipped, and Done stays reachable |
| 11 | The done colour | The green fill and the "Sent"/"Saved" line are legible on both the paper and ink grounds |

Cases 1–6 are covered by the loopback tests in
`crates/flit-core/tests/engine.rs` and `crates/flit-client/tests/stall.rs`, and
by the desktop demo states; case 7 is the demo's done state. Case 8 is the
global reduced-motion rule and case 10 is the stage's single column, but both
still want a look at 200% zoom. Cases 9 and 11 need NVDA on the desktop and
TalkBack on a phone — that is the remaining audit, not a claim. The Android
controls now expose the state that audit will read: a device row is a checkbox
that reports whether it is selected, the bottom bar is a pair of tabs that
report which one is current, the auto-accept and always-accept settings are the
names of their switch and checkbox instead of unlabelled boxes beside a
sentence, and an icon-only button carries the name of the action it performs.
Those are code changes; they are not a substitute for hearing the result.

The phone's share target was checked from the system sheet on a real device
(a Gallery photo) and on an emulator (a file from `ClipData`, `EXTRA_TEXT`,
`SEND_MULTIPLE`, and the same file shared twice). Each landed in the tray as a
staged item, with no device chosen and Send disabled.

## The update path

The desktop can replace itself, and the parts of that are worth checking by hand
are the ones a unit test cannot reach: a real download, a real restart, and a
signature that must be refused.

Start with the manifest, which is what the app actually reads:

```sh
curl -s https://github.com/rudra-th/Flit/releases/latest/download/latest.json
```

It should name the released version and, under `windows-x86_64`, a `signature`
and the URL of that version's setup executable. That URL has to match the asset
the release job uploads (`Flit-<version>-windows-x64-setup.exe`); a mismatch is a
404 at install time, not at check time, so it is worth reading once per release.

Then, in the identity sheet:

| # | Case | Expected |
|---|------|----------|
| 1 | A fresh install, checks never turned on | The row says "New versions" and offers Check now; nothing is requested at start |
| 2 | Check now with no newer release | "Flit <version> is the newest version", and the switch stays off |
| 3 | Turn the switch on | A check starts at once, and another runs four seconds after the next launch — once per session, not per window |
| 4 | Check now with a newer release | "Flit <version> is available" and an accent **Install and restart** |
| 5 | Install and restart | The download shows bytes and a percentage, the app closes and reopens, and the sheet's Build line reads the new version |
| 6 | Pull the network mid-download | The install fails with a sentence and the old app is still running |
| 7 | A manifest whose `signature` is wrong | Refused before anything runs, with a sentence; nothing is executed |
| 8 | The phone's Settings → Check for updates | The release page opens in a browser; the app does not install anything itself |

Case 7 is the one that matters. To exercise it without publishing anything, point
`plugins.updater.endpoints` at a local server in a development build and serve a
copy of `latest.json` with one character changed in the `signature`; the install
must fail rather than start the executable. A hand-written verifier for a
signature format is worse than no updater, so this is the case that says whether
the plugin is being trusted for the right reason.

Case 3 is the one that is easy to get wrong: the check has to be once per
session. A window reopened from the tray is not a new session, and a check every
time the window appears would be a poll.

### The first real update

On 4 December 2026 the installed 0.2.0 was replaced by the app itself, not by
running an installer over it. In the identity sheet, **Check now** answered
"Flit 0.3.0 is available" from the published manifest at
`releases/latest/download/latest.json`; **Install and restart** closed the app,
and the executable at `%LOCALAPPDATA%\Flit\flit-desktop.exe` went from file
version 0.2.0 to 0.3.0 while a single process came back up. The reopened sheet's
Build line read "Flit 0.3.0 · protocol 1", and a second **Check now** answered
"Flit 0.3.0 is the newest version."

That update is the whole chain exercised at once: the manifest named the asset,
the signature was made by the key compiled into 0.2.0 (`464e2c183c764bd8`), it
covered the 4,413,916-byte setup executable that was published, and that file's
SHA-256 matched `SHA256SUMS.txt`. Cases 6 and 7 — a download that loses the
network, and a manifest whose signature is wrong — are still hand tests and have
not been run.

The phone updates the other way: installing a newer APK over the older one,
which Android allows only while both are signed with the same key. That path was
walked on an API 37 x86_64 emulator with the published files: the published
0.2.0 APK (`versionCode 3`) was installed, launched, and given an identity, then
the published 0.3.0 APK installed over it with no uninstall. The package moved
to `versionCode 4` / `versionName 0.3.0`, `firstInstallTime` stayed the same, and
the app came up still calling itself "shadow tapir" — the identity is the proof
that the update kept its data.

The same build then received a real transfer. With the desktop choosing
`127.0.0.1:47900` by address and the emulator's port forwarded over `adb`, the
2.1 MB file raised the consent sheet, Accept turned it into the receive stage,
and it finished at "Received · 1 file · Complete · 100%" with Done clearing both
the sheet and the lane. The pulled file's SHA-256 matched the sent one exactly.

One thing that emulator found is worth writing down. Its image uses 16 KB pages,
and Android warns that Flit is not 16 KB compatible: the `arm64-v8a` libraries
are aligned (`libflit_mobile.so`, JNA, and the graphics path helper all pass),
but JNA 5.14's `x86_64` prebuilt has 4 KB `LOAD` alignment, so the notice appears
on an x86_64 emulator and would not on an arm64 phone. A newer JNA is the fix if
that notice ever matters; it does not change how the app runs.

The phone itself had been carrying a debug build from the share-sheet check,
which is signed with a different key, so the release APK could not go over it.
That build was uninstalled and the published 0.2.0 APK installed in its place
(`versionCode 3`, identity "gusty spider"), then the published 0.3.0 APK
installed over it with `adb install -r` and no uninstall. The package moved to
`versionCode 4` / `versionName 0.3.0`, `firstInstallTime` did not change, and the
app came up still calling itself "gusty spider". The two APKs' signing
certificates were identical
(`SHA-256 84A232F2551F207D1FF2245E4AA72BAA97D06959ACB103EDB27D28A977044B36`,
`CN=Flit, O=Flit, C=IN`), which is what allowed the update at all.

The same release build then received a real transfer on the phone, not on the
emulator. The desktop sent a 2.1 MB file, the consent sheet appeared, Accept
turned it into the receive stage, and Done cleared both the sheet and the lane.
The file landed in `Download/Flit` with SHA-256
`DAC7494485CF5BCE3989B90F0135D5CC2F68AE532A3E9B7FAD4B9CE2F4DBA88C`, identical
to the source.

### The clock starts when the transfer does

The duration and rate a finished send reported were measured from the moment
the send was queued, so the time a person spent looking at the consent sheet
was counted as part of the transfer. A 2.1 MB file that moved in well under a
second after a ten second wait read "Sent · 15 s" at 121 KB/s, which is not
what happened. The live rate was already right because the engine resets its
sample when the phase changes; only the number left on screen afterwards was
wrong.

The client now records the moment the receiver answers: the first phase that
can only follow that answer, which is `Streaming` for files and `Finishing` for
text. The engine carries that elapsed time as `ms` on the finished event, and
the desktop uses it for the lane's Sent line and for the history row. A send
that never got an answer still falls back to the wall clock, but that path ends
in a failure or a cancellation, where the wait is the honest story.

This was measured on the real phone, not the emulator. The send was clicked,
the sheet was left alone for 9.6 s, Accept was tapped, and the transfer
finished 0.8 s later. The lane read "Sent · 273 ms" at 7.7 MB/s and the history
row read `273 ms | 7.7 MB/s`; a second run read 525 ms at 4.0 MB/s. Neither
number contains the wait.

That second run also exposed a smaller defect the change made visible: the
lane's rate guard clamped the divisor to one whole second, so a transfer that
took 525 ms was divided as if it had taken a second and read 2.1 MB/s instead
of 4.0. The guard is now one millisecond, and the lane and the history row
agree on a sub-second transfer.

### The release that carries it

0.3.0 was already public when the clock was fixed, so its binaries still
measured the wait. 0.3.1 exists to put the fix in something a person can
download. The same release took the dependency advisories that were open on the
default branch: the critical one was a zip parser differential compiled into
the updater by `tauri-plugin-updater` 2.12.0, which only 2.14.1 replaces with
`zip` 9, and `time` moved to 0.3.55 because Flit parses peer certificates and
the older version could be made to exhaust the stack.

The installed 0.3.0 replaced itself with 0.3.1 the same way 0.2.0 had been
replaced. **Check now** answered "Flit 0.3.1 is available", **Install and
restart** closed the app, and `%LOCALAPPDATA%\Flit\flit-desktop.exe` went from
file version 0.3.0 to 0.3.1 while a single process came back up. The reopened
sheet's Build line read "Flit 0.3.1 · protocol 1", and a second **Check now**
answered "Flit 0.3.1 is the newest version." The manifest's signature was made
by the same key compiled into the app (`464e2c183c764bd8`) and covered the
4,454,577-byte setup executable, whose SHA-256 matched `SHA256SUMS.txt`.

The two Windows Firewall prompts raised during this run were not the installed
app. They named `engine-46ccc707b6348816.exe` and
`multicast-8647c6f387980453.exe`, which are the integration-test binaries built
from `crates/flit-core/tests/engine.rs` and
`crates/flit-discovery/tests/multicast.rs` into `target\debug\deps`. `cargo
test` runs them and each opens a listener, so each asks. The installed desktop
never spawns them: `Engine::start` runs inside the Tauri process
(`apps/desktop/src-tauri/src/state.rs`), and the bundle contains no sidecar, so
the only prompt the app itself can raise names `flit-desktop.exe`. The README's
"Windows asks once, the first time Flit listens" therefore matches the shipped
process model.

### 16 KB pages on Android

Android 15 can be built with 16 KB memory pages, and a native library linked
for 4 KB pages will not load there. Every `.so` in the published 0.3.1 APK was
read for its `PT_LOAD` alignment. `libflit_mobile.so` is `0x4000` on both
ABIs, `libandroidx.graphics.path.so` is `0x4000`, and JNA's arm64
`libjnidispatch.so` is `0x10000`. The one file out of step was JNA 5.14.0's
x86_64 `libjnidispatch.so` at `0x1000`, which would have failed when JNA
loaded its dispatcher on an x86_64 image with 16 KB pages. JNA 5.16.0 began
fixing Android on 16 KB pages and 5.17.0 finished it, so the dependency is now
5.19.1, whose 64-bit copies are all `0x4000`. `:app:assembleDebug` builds with
it, every native file in the resulting APK reads `0x4000` or larger, and
`zipalign -c -P 16 -v 4` ends in "Verification successful";
`jniLibs.useLegacyPackaging` is already `false`, so the libraries stay
uncompressed in the archive. The next published APK needs the same alignment
read.

The phone took 0.3.1 over 0.3.0 with `adb install -r` and no uninstall. The
package moved to `versionCode 5` / `versionName 0.3.1`, `firstInstallTime` did
not change, and the APK's certificate digest was still
`84A232F2551F207D1FF2245E4AA72BAA97D06959ACB103EDB27D28A977044B36`.

Then the shipped 0.3.1 desktop sent a 2.1 MB file to the shipped 0.3.1 phone
and the sheet was left alone for ten seconds. Accept was tapped at 15:58:17,
the transfer finished in a fraction of a second, and the lane read
"Sent · 180 ms" at 12 MB/s while the history row read `180 ms | 12 MB/s`. The
file landed as `proof-2mb (14).bin`, 2,097,152 bytes, SHA-256
`DAC7494485CF5BCE3989B90F0135D5CC2F68AE532A3E9B7FAD4B9CE2F4DBA88C`, identical
to the source. The ten seconds are in neither number.

## When the signing key changes

`scripts/verify-update-signature.mjs` is the gate for the one mistake that is
invisible from the outside: a build signed with a key that is not the one in
`tauri.conf.json`. The `.sig` file looks the same either way, and the release
job's presence check cannot tell them apart, so the failure would surface as a
refused download on someone else's machine after the release was already out.

CI runs it whenever the real signing key was used, which is every push to `main`
once the secret is set, not only at tag time. To run it by hand after a local
build:

```sh
cd apps/desktop
node scripts/verify-update-signature.mjs
```

It prints the key id it verified against, or names the two ids that disagree.
Rotating the key means all three of these in one change: regenerate the pair,
paste the public half into `plugins.updater.pubkey`, and replace the
`TAURI_SIGNING_PRIVATE_KEY` secret. The check is what makes forgetting the third
step fail loudly instead of silently.

A signature from a throwaway key is skipped rather than failed, because a fork's
pull request has no secret and its build is still a useful build.

