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

## The phone's frosted glass

The phone is being repainted, not rerouted: the same screens, flows, protocol and
words, in a new material. The desktop is untouched, and no release carries this
yet.

The palette is data. `FlitValues.kt` holds both palettes as plain ARGB integers
and their alphas, and `GlassMathTest.kt` reads the shipped values rather than a
copy: seven JVM tests pin the contrast of ink, secondary and tertiary text
against the ground and against a blend of each of the three colour blooms at its
own alpha, in light and at night. The weakest pair is above 4.5:1 in every
combination, so a filename over the green bloom reads like a filename on plain
ground. Two more tests pin the header's scroll arithmetic — zero to one across
the threshold, complete once the first row is past — and one pins the entrance
stagger at 40 ms per row, capped after six.

The material is honest glass, not a blur of content. There is no backdrop blur
and no layer capture, because neither is cheap on this platform and a captured
layer goes stale the moment the wallpaper changes. `FrostField` draws one ground
and three large radial blooms behind everything, once per size; `GlassSurface`
draws a translucent white fill in one of three thicknesses, a white wash from
10% at the top to 3% at the bottom (2% to 0 at night), an optional tint for a
selection, a 0.8 dp edge whose top is brighter than its bottom, and a soft shadow
drawn before the clip, so the shadow survives the rounded corners. High contrast
replaces the fill with the near-opaque one and thickens the edge from 0.8 dp to
1 dp. Material You still changes the colours, but it now retints the glass
instead of replacing it: the wallpaper's primary becomes the accent and its
containers become the blooms.

Nothing large inverts any more. The selected device, the send tray, the transfer
card, the browser share panel and the settings panel were all near-black slabs
with white text in light mode; they are glass now, and emphasis is an accent
wash or one elevation step rather than a value flip.

Motion is spring-first, because a spring can be caught mid-flight and a duration
cannot. Press feedback is a 0.975 scale that starts on pointer-down, selection is
a ring that fills into an accent circle whose tick draws itself, the tab pill
slides between its entries on a spring while the outgoing screen fades and the
incoming one slides 8 dp from the direction of travel, the transfer's completion
is one check drawn along its path with a single halo and one haptic, and
entrances are staggered by index. Nothing loops except two things with a reason:
the radar breathes at 0.4 Hz while the phone is actually discovering, and the
consent sheet's two-dp accent line shrinks over the sixty seconds the receiver
waits. They part company when the system asks for reduced motion — the radar
stops, because it is atmosphere, and the countdown keeps moving, because it is
information. Every other spring, tween, stagger and sheet entrance reads
`rememberReduceMotion()`: the press scale, the selection ring, the tab pill, the
tab tint, the progress fill and the tab crossfade all snap instead of travelling,
and with animator duration scale at zero the app changes state in one frame.

The tab bar floats. It is a 64 dp glass capsule inset 20 dp from the sides and 12
dp above the navigation inset, with the content scrolling underneath it. Both
lists carry the bar's clearance in their bottom padding and the send dock sits
above it, so the last ledger row, the last payload row and the send button are
always reachable; that clearance is one named constant in the screen, so the
places that need it cannot drift apart.

Navigation is three peers, not two and a sheet: Send, Received and Settings,
each with its own screen, and the pill's width is the capsule's divided by the
number of entries so a fourth would fit without a retune. Settings is the page
it always was, with its sections as cards on the same glass as everything else —
Identity, Fingerprint, Network, Save to, Design, Receiving, About — instead of a
sheet hanging off Received. The identity chip left the header with it: the name
now lives at the top of Settings, which is the only place it can be changed.
History took the header's other corner: a clock pushes a full-height panel in
from the side, above the tab bar, listing the sends this session started over
the files on disk grouped by day, so a receive is never described twice — once
as the transfer and once as the file it left. Back closes it, and choosing an
action on a file closes it first so the dialog does not land on a screen that is
leaving.

Looking at it on the phone changed three things that the tests could not. The
first light palette was legible and washed out; the ground dropped to
`0xFFE4EAEE`, the warm bloom grew, and the tertiary ink darkened until it cleared
4.5:1 over the accent bloom — it measured 4.49 before, which is why there is now
an eighth test that checks every text tone against the bare field and not only
against the glass. The disabled Send was a flat grey bar that read as a broken
button; it is now an outline on glass that fills with the accent, over 180 ms, the
moment the payload and the destination are both there. And the send dock's empty
sentence used to tell a person to tick a device they had already ticked.

A few things the spec asked for were deliberately not built, and are recorded
here rather than quietly dropped. The field is not blurred on API 31+: the plan
ruled out a full-screen blur because the gradients are already soft and the layer
would cost more than it shows. The four editing dialogs keep the platform's own
window entrance instead of scaling from 0.97, because an `AlertDialog` cannot own
its entrance without becoming a custom `Dialog`; only the consent question, which
is a decision rather than an edit, is a custom dialog with the spring. And the
day headers band from the list's whole collapse rather than per header, because a
sticky header does not report whether it is currently pinned; the band is
therefore legible in every position rather than only when pinned.

### What the machine proved, and what is still a look

Proven by machine: the contrast and collapse arithmetic in eight JVM tests, a
clean Kotlin compile and lint run after every task of the redesign, a clean
debug build with the unit tests passing, and a signed release assembly whose
native library was checked function by function against the generated bindings
before it was packed.

Looked at on the phone, installed over the 0.3.1 release with the same key: Send
at rest and with a payload, Received with the discoverable pill and the notify
card, Settings from its hero to its About card, and History with the received
ledger grouped under Yesterday — in light, and again in the night palette. A
computer on the same Wi-Fi was discovered by name, a message was added to the
tray and a send was started from the redesigned dock.

Not proven, and not claimed here:

- TalkBack reading the redesigned screens: the two design tiles as radio
  buttons, the auto-accept row as a switch, the device cards as checkboxes, the
  three tabs reporting which one is current, the History clock, and the consent
  sheet, which refuses back and outside taps and can only be left by Accept or
  Decline.
- 200% zoom on the send dock, the settings cards, the consent sheet and the
  transfer card.
- High contrast text, with the near-opaque panels and their 1 dp edge.
- Animator duration scale at zero, watching that nothing moves, nothing
  disappears and the radar holds still.
- A real arrival driving the consent sheet from question to arrival in one
  frame, a send carried through to the completion check and its single haptic,
  and the History send row after a transfer rather than before one.

Those belong to the user's test session; they are not something the builder can
declare.

### The 0.4.0 release

Tag `v0.4.0` on `aaaa781` published on 7 December 2026: the Windows installer
(4,456,174 bytes), the portable zip (6,495,168 bytes), the APK (15,319,641
bytes), `latest.json` and `SHA256SUMS.txt`. Every job was green, including the
new `verifyNativeSurface` guard on the tagged commit.

The APK carries `versionCode 6` and `versionName 0.4.0` for `arm64-v8a` and
`x86_64`, its SHA-256 is
`093829b955ad23f4f605febb138d4fccaf09a3419777f699cdbb0a0d09feb1fc`, matching
`SHA256SUMS.txt`, and its signing certificate is still
`84A232F2551F207D1FF2245E4AA72BAA97D06959ACB103EDB27D28A977044B36` — the 0.3.1
key, so it installs over the previous release and keeps the phone's identity and
trust. Both libraries inside it export the constructor and `answer_offer`, so the
pair that caused the receiver failure is not the pair that shipped.

`latest.json` names 0.4.0 and carries a Tauri signature for the setup
executable. The landing page was not republished: Surge has no credentials in
this repository, so `getflit.surge.sh` still names 0.3.1 until someone runs
`cd site && npm run build && npx surge dist getflit.surge.sh` — the site source
in the tag already points at v0.4.0.

The release went out at the user's instruction with the accessibility and
real-arrival checks above still open; they are recorded as open rather than
assumed to have passed.

## The 0.5 premium pass

0.5 repaints both apps rather than rerouting them: the phone gets a beacon-only
Receive, a Recent panel behind a header capsule, a six-intent Send palette and
eight Settings categories on the hold-and-slide dock, while the desktop gets the
same material, a Preferences window, intent chips above the tray and a launch
update check. No device or emulator walk was run for this pass; the user asked
for implementation without testing. Everything below is therefore the list to
run, split into what a machine has already proved and what still needs eyes.

Proven by machine:

- The Kotlin debug build after each Android task and again at 0.5.0, with the
  built APK reporting `versionCode 7` and `versionName 0.5.0` through `aapt`.
- The desktop `tsc -b && vite build` after each desktop task.
- `cargo check --workspace` and `cargo check` in `apps/desktop/src-tauri` after
  the version bump.
- The release manifest block: the same shell and Python run against the built
  release APK read `versionCode 6` from the APK while the tag said 0.5.0, and
  wrote the Windows and Android entries with the APK's size and SHA-256. The
  workflow parses as YAML.
- JVM tests exist for the manifest parser and for the dock and glass arithmetic,
  but the suite was not run in this pass.

Open on the phone (emulator or device):

| # | Check | What to look for |
|---|-------|------------------|
| 1 | Split parity | Three tabs in the dock, Receive is the cold-start page, Recent is a pushed panel, and every old screen still reachable |
| 2 | Beacon ladder | `starting` → `listening` → `offer` → `receiving` → `saved`/`failed` → `down`; one ring becomes one arc, "Receiving 2 of 5 · 42%", a 2.4 s "Saved · 3 files" hold, a failure with its reason and Open Recent, and one Retry when the receiver stops |
| 3 | Recent | Clock capsule with no count, day headers that stay put, received lanes first, "Sent from this phone" second, the counts line, the empty sentence, and Back with a 48 dp target |
| 4 | Dock gesture | Long-press lifts the lens, sliding changes the tab, letting go selects, dragging 48 dp up cancels, haptics fire once per step, reduced motion snaps without the lens |
| 5 | Palette | Six tiles at 1:1.15, Photos opens the system picker, Paste maps an empty/file/text clipboard, Message stages a note, Folder stages a tree, and App says it is still being built without reading packages |
| 6 | Mini player | The 56 dp strip above the dock shows the payload, then the same strip shows progress, completion and failure; the sheet expands from it and the completion mark is drawn once |
| 7 | Settings | All eight cards and every row: the identity block, notification gate and refusal link, trusted devices, network facts, save-to, theme, haptics, confirm send, remember device, keep awake, updates and reset |
| 8 | Settings migration | A v1 file keeps its old fields and gains the new defaults; a future version is quarantined; `updateDismissed` lasts only the session |
| 9 | Update cases | The chip appears for Found, Downloading, Ready and Failed and stays silent for Checking, Newest and Idle; Not now dismisses for the session; Check now asks; a wrong hash installs nothing; a missing or older Android entry stays silent; a real install crosses Android's unknown-sources prompt |
| 10 | Both exposures | Light and dark at 100% and 200% type, with the pixel layout intact; high contrast raises fills to 94%; animator scale zero changes state in one frame |
| 11 | Material rules | Nothing large inverts, one material in three thicknesses, depth from light and shadow rather than borders, and the grain stays at 2.2% |

Open on the desktop:

| # | Check | What to look for |
|---|-------|------------------|
| 1 | Sizes | 1040x760 and 1440x900, both themes, with no clipped rail, tray or history column |
| 2 | Preferences | Every one of the eight categories, focus trap, Escape, scrim close and the 160 ms exit |
| 3 | Update chip | Found shows the version and opens Updates; a launch check runs once; a failure is quiet in the bar and named in Preferences |
| 4 | Send | The four intent chips and the quiet Share fifth, the Message dialog, and no App tile |
| 5 | History | The segmented filter, the 56 px rows, and the clear confirmation naming the row count while leaving files alone |
| 6 | Demo routes | `?demo=lanes`, `?demo=offer`, `?demo=share` and `?demo=update` all render |
| 7 | Reduced motion | Theme and motion follow the OS only while set to system, and every transition cuts rather than travels |

The gate ran as far as the instruction allowed: `cargo fmt --check`,
`cargo check --workspace --all-targets`, both npm builds and a signed
`:app:assembleRelease` were green on `79e3345`. `cargo test --workspace`,
`:app:testDebugUnitTest` and `:app:lintDebug` were not run, because the request
was implementation without testing; they stay at the top of the list for the
next pass.

The older open items — TalkBack, 200% zoom, high contrast and animator scale
zero on the 0.4 surfaces — are not retired by this pass; they should be walked
again because the surfaces they describe have moved.

### The 0.5.0 release

Tag `v0.5.0` on `79e3345` published on 9 December 2026, with all eight jobs
green and the `release` job writing a `platforms.android` entry for the first
time. The assets are the Windows installer (4,460,470 bytes), the portable zip
(6,501,965 bytes), the APK (15,467,125 bytes), `latest.json` (954 bytes) and
`SHA256SUMS.txt` (359 bytes).

The APK carries `versionCode 7` and `versionName 0.5.0`, its SHA-256 is
`da99d14122fd6211c24fe0089cf7c5b3238be2553b303f4f7494ba13ad76d58d` and it
matches `SHA256SUMS.txt` and the `platforms.android` entry the release job wrote
after reading the code back out of the APK with `aapt`. The signing certificate
is `84A232F2551F207D1FF2245E4AA72BAA97D06959ACB103EDB27D28A977044B36`, the same
key as 0.4.0 and 0.3.1, so it installs over the previous release and keeps the
phone's identity, trust list and received files.

The local release build from the same commit is also 15,467,125 bytes but hashes
to `48aa24689289aece0d3f0f95a833a0ea7e845eecc5629c6694673571a75ae0de`. APK
builds are not bit-reproducible — the two came from different Rust and toolchain
runs — so the published file is the one the manifest and the checksum file name,
not the one on this machine. Both verify against the same certificate.

`releases/latest/download/latest.json` redirects to the tag's copy and is
byte-identical to it: it names 0.5.0, carries `versionCode 7`, the APK's size and
that hash, and a Tauri signature for the setup executable. The four download
links on the landing page were checked and return the asset sizes above. The
site had been published from the working tree before the tag existed; the
release job's *Publish the site* step then logged that no Surge credentials
were configured and did not publish anything, so the deploy is not automated
until those secrets exist. The 0.6.0 run showed the same notice.

None of the device checks above were retired by publishing. The release went out
at the user's instruction with the whole phone and desktop checklist still open,
and it is recorded here as open rather than assumed to have passed.

### The 0.6.0 pass

The touch pass moved the phone's three tabs into a 64 dp floating capsule dock
(20 dp side margins, 410 dp cap) with the full-cell lens, touch-down swell, 1:1
drag after touch slop, gaussian glyph magnification, velocity-aware spring
release, 64 dp vertical cancel and unconsumed taps. The page records itself into
a graphics layer and the dock samples it blurred on Android 31+, while the tint
remains the finished look below that. A fresh install gates the receiver behind
the name screen, whose shuffle asks `randomName()` in the Rust core and whose
`start` saves the chosen name before binding; existing installs with a `name`
file skip the screen. New installs default to Material You on Android 12+,
existing saved choices are untouched, Flit green remains the fixed option, and
Settings computes the effective palette.

Send was rebuilt as one composer: destination chips with selected ring and
check, one glass sheet with Choose files as the primary row and Photos, Text,
Paste, Folder and locked Apps in one quick row, a slim staged row, and one card
grouping address and browser share. The locked Apps cell keeps its size and
weight, has a lock badge, asks for no permission and reads no packages.

Discovery gained its missing fallback: `Engine::look_around` runs the discovery
layer's bounded subnet scan, exposed through `MobileEngine::look_around` and the
desktop `look_around` command; Android gates it to Wi-Fi or Ethernet, throttles
automatic scans, runs one after the receiver starts and again when Send opens
with nobody listed, and uses the scan state for the spinner; desktop runs one
shortly after launch only when no peer has announced itself. The look-again
button no longer re-reads an unchanged table.

Machine checks on this pass: `cargo fmt --check`, `cargo check --workspace
--all-targets`, desktop `cargo check --all-targets` and `npm run build`,
generated UniFFI bindings and rebuilt arm64-v8a/x86_64 native libraries, and
`:app:assembleRelease` with the release key all succeeded. Clippy passed with
warnings denied across the workspace and desktop after the release run caught
a redundant closure in the mobile binding. Tests and device checks were not
run locally, by instruction; CI ran the test suite when v0.6.0 was tagged. The
device checklist above remains open for the new dock, onboarding, palette,
Send and scan paths.

The Windows installer integrity failure reported after 0.5.0 was a corrupt local
copy in `Downloads`, not a bad release asset: the local file had the same byte
length as the published setup but differed across 391,084 bytes and failed
7-Zip's data check inside `flit-desktop.exe`, while the fresh download matched
the published SHA-256
(`2f3d2cf4a0521ac3696ec1a458932ce696b9fd902c9c4eab58dbf4e64edf2595`) and
`SHA256SUMS.txt`. The corrupt download was replaced with the verified file; the
installer remains unsigned as before.

### The 0.6.0 release

Tag `v0.6.0` on `368d525` published on 15 December 2026. The first tagged run
failed clippy in the mobile binding (`random_name` mapped its error through a
redundant closure), which was fixed and the tag moved to `368d525` before
anything was published. The rerun's first attempt then had its macOS test job
cancelled after fifteen minutes without a runner ever being assigned, so the
workflow was rerun again; all eight jobs passed on that second attempt and the
`release` job wrote the assets.

The assets are the Windows installer (4,500,062 bytes), the portable zip
(6,579,917 bytes), the APK (15,581,813 bytes), `latest.json` (954 bytes) and
`SHA256SUMS.txt` (359 bytes). Every downloaded asset matches `SHA256SUMS.txt`:
the setup executable is
`0b716998e36939e4ee53ff6e1a9656e617f1ec6c8890841f3c402a4a4cbff21b`,
the portable zip is
`297b7d9d915aaaf207c4522af7701ecbf8ab0928320d572a108d9466143cd9dc`,
the APK is
`71939a1a942500fbe10ff2c6b2445011957430b2774fff1e81570bd937867f85`
and `latest.json` is
`3744489a7bd6ffb9c274ac52a0b001bc4495b83d4ffbfdd8ef262fb13e98c226`.
7-Zip tests the installer clean; the portable zip holds `flit-desktop.exe` and
`README.md`.

The APK carries `versionCode 8` and `versionName 0.6.0`, matching its
`platforms.android` entry, and is signed with the same certificate as 0.5.0
(`84A232F2551F207D1FF2245E4AA72BAA97D06959ACB103EDB27D28A977044B36`).
`releases/latest/download/latest.json` redirects to the tag's copy and is
byte-identical to it; the manifest names 0.6.0, carries `versionCode 8`, the
APK's size and hash, and the Tauri signature for the setup executable.

The release job's *Publish the site* step reported that no Surge credentials
were configured, the same notice the 0.5.0 run printed, so the landing page
still pointed at 0.5.0 after the release finished. It was published by hand
from the tagged build with `npx surge@0.44.3 dist getflit.surge.sh` and then
verified to carry four `releases/download/v0.6.0/` links, no 0.5.0 links, and
the 0.6.0 download copy. The Surge secrets still need to be configured in the
repository before the release workflow can publish the site itself.

None of the device checks above were retired by publishing; the phone and
desktop checklist stays open for the 0.6.0 surfaces as recorded above.

## When the phone says the receiver did not start

The phone failed on a build with `Error looking up function
'uniffi_flit_mobile_…'` under *The receiver did not start*. That sentence is
JNA's, not Flit's: the generated Kotlin asked the native library for a function
the packed library did not export, which happens when the bindings and the
`libflit_mobile.so` come from different revisions. Both files are generated and
ignored by git, so nothing in the repository ties them together; a fresh binding
over an old library compiles and then dies on the first call into the engine.

Three changes close that. Every build now runs `verifyNativeSurface` before
`preBuild`: it reads the native function names out of the generated Kotlin,
requires a `libflit_mobile.so` for each shipped ABI, and fails with the missing
names and a pointer to `apps/android/README.md` rather than packing an APK that
cannot start. Proven both ways — with an ABI's library moved aside it stops with
the missing path, and with one byte changed in
`uniffi_flit_mobile_fn_constructor_mobileengine_start` it stops with "missing 1
of the 104 functions the bindings call, starting with …". CI also uploads the
pair together as `flit-android-ffi`, so a host that cannot build the NDK half can
take both from one green run.

The Retry button under the message was wired to the file picker, which is the one
thing a person whose app will not start does not want; it now restarts the
receiver, and the start flag is cleared before the failure is published so a
second tap actually retries. And the message itself is translated: a link or
symbol failure is reported as a build whose engine does not match the app, with
the one instruction that fixes it, instead of JNA's function dump.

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

