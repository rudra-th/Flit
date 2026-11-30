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

