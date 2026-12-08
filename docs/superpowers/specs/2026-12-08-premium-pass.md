# The premium pass, phone and desktop

Status: accepted, 8 December 2026.

## What this is

A second pass over the glass. The 0.4.0 pass fixed the material — no value
inversion, one glass in three thicknesses, springs instead of durations — and it
shipped. This pass changes what the material is arranged around: the phone opens
on the fact that it is ready to receive, Send becomes a palette of intents, the
dock becomes something a finger can scrub, Settings becomes a real control room,
and both apps look for a newer version as they start.

It is a redesign of the surfaces, not of the product. The protocol, the consent
rules, the trust model, the copy about security, and the two ends of a transfer
stay exactly as they are.

## Why now

Three things are still missing, in the app's own terms:

1. **Presence.** Opening the phone should answer one question — *can someone
   send me something right now?* Today it opens on a list of what already
   arrived, and the answer to the live question is a pill at the top.
2. **Reach.** Send is a device list, then a tray, then one generic file picker.
   There is no palette of intents, and the one thing people expect to find —
   "send the app" — is not even accounted for: no tile, no word about it. This
   pass gives it an honest placeholder rather than a silent absence.
3. **Depth.** The dock switches tabs but cannot be touched directly. Settings is
   six cards. The desktop still reads as a web page inside a window, and neither
   app checks for updates unless asked.

The direction is a premium, physical, quiet interface: frosted glass that looks
lit rather than painted, motion that answers the finger, and enough settings to
stop hiding behaviour behind defaults.

## Goals

- The phone opens on Receive, a living presence page.
- Send is a palette of six intents: Files, Photos, Text, Paste, Folder, App.
  App is visibly locked; the other five work.
- The dock supports a hold-and-slide scrub, and every tab is still one tap.
- Settings is eight categories and roughly two dozen rows, every control wired,
  every status row labelled as a fact.
- Both apps check for updates at launch. The phone can fetch, verify and hand
  its own APK to the system installer.
- Desktop wears the same material with real vibrancy, and its settings become a
  Preferences window with the same categories.
- Keep the green accent, the one-gesture ethos, the "nothing to set up" promise,
  and the no-new-dependency rule.

## Non-goals

- No protocol, engine, consent, trust, or crypto change.
- No new platform, no store distribution in this pass.
- No new dependency, font, illustration set or icon library.
- No change to what a send is: same items, same verification, same resume.

## Anti-goals

- A control that does not change behaviour. The only locked control in the app
  is the App tile, and it says so. Status rows — the address, the discovery
  mode, the version — show a fact and are never dressed as switches.
- Animation that runs for decoration. Loops are states: the beacon, the consent
  countdown, and the streaming sheen.
- A glass card inside a glass card.
- Copy that promises a warning-free install, or that hides the update check.
- An interface that only works with the gesture. Every scrub target is also a
  tap target and a TalkBack target.

## Approaches

Three ways to get there, discussed and decided:

- **A. Restyle in place.** Keep `HomeScreen.kt` as one file and add to it. Least
  churn, but it would pass five thousand lines and every later change pays for
  it.
- **B. Split first, then build.** Move the shell, the primitives, the motion and
  each surface into their own files as a pure move, prove nothing changed, then
  design on top. Chosen.
- **C. Rewrite from blank.** New components, port every behaviour. Highest risk
  for no gain over B.

The split is mechanical and lands as its own commit before any pixel changes, so
a regression has one obvious parent.

## The phone

### Structure

Three tabs, in this order: **Receive**, **Send**, **Settings**. A fresh launch
lands on Receive every time; a rotation keeps whatever tab was open. The first
tab is relabelled from "Received" to "Receive"; "Received" stays the name of the
ledger's section inside Recent, because that section is the past tense.

The top bar is shared: a large title that collapses into chrome as the content
scrolls, and a Recent capsule at the trailing edge — the clock glyph and the
word, on every tab. Recent is a pushed full-height panel, not a sheet, because
it is a place and not a question.

```
┌──────────────────────────────┐
│ Receive           ◷ Recent   │  title stays large here
│                              │
│                              │
│        ╭──────────╮          │
│      ╭─┤    AR    ├─╮        │  beacon: 184 disc, 320 rings
│      │ │          │ │        │
│      ╰─┤          ├─╯        │
│        ╰──────────╯          │
│            Aarav             │  device name
│         ● Discoverable       │  live status
│                              │
├──────────────────────────────┤
│  ┌────────────────────────┐  │  floating capsule dock
│  │  ◉ Receive  ↑  ⚙       │  │
│  └────────────────────────┘  │
└──────────────────────────────┘
```

### Receive

The page is a presence and nothing else. Everything that has crossed this phone
is one tap away, behind Recent.

- **The beacon.** A 184 dp disc of glass on the field in a 320 dp square, holding
  the device monogram, ringed by a 1 dp accent circle. One ring leaves the disc
  every 1.2 s and lives 3.6 s, fading from 22% to 0 as it grows to 320 dp, so
  three are always in flight; the disc itself breathes between 1.0 and 1.015
  over 2.4 s. The square is what gives the rings room; nothing else is clipped
  into it. Below the square, the device name sits in `title`, and "Discoverable"
  with a live accent dot under that in `label`. This is the repeating animation
  the page is built around.
- **It answers events.** When a peer appears, a chip slides in under the status
  line: "Pixel 8 · nearby" — one per peer, up to two, then "3 devices nearby".
  When an offer arrives, the rings collapse into a single bright ring, the disc
  pulses once, and the consent sheet takes over. When something starts to
  arrive, the three rings give way to a single progress arc around the disc, the
  monogram stays, and the status line becomes the transfer — "Receiving 2 of 5 ·
  42%". When it lands, the arc closes, the disc pulses once, the status line
  holds "Saved · 3 files" for 2.4 s, and the rings resume. A failure leaves the
  arc in `danger` and keeps the line with the reason and "Open Recent" until it
  is dismissed. It does not offer Retry: as today, a partial save would copy
  what already landed. Nothing is added to the page.
- **When the receiver is down,** the rings stop and the disc goes still; the
  status line becomes the error in `danger` — "Receiver stopped · Multicast is
  blocked" — with one Retry capsule under it. The sentence is the `describe()`
  text used today, and the full facts live in Settings → Network. A blank beacon
  over a dead engine would be the one lie this page could tell.
- **Recent is the only door.** The capsule carries the clock glyph and the word,
  never a count: a number in the bar would turn the page's one action into a
  statistic. The panel carries the counts. At 200% the title ellipsizes before
  the capsule does; if the row still cannot fit, the capsule keeps the glyph and
  its content description.
- **Why the ledger is not on the page.** The question Receive answers is whether
  someone can send something right now. A list under the beacon competes with
  that answer and grows without bound; the capsule keeps the ledger one tap away
  and lets the beacon own the composition. The page is presence, the panel is
  record.

Receive does not scroll at normal type sizes: the beacon block is centred between
the title and the dock, and the air around it is the design. At large font scales
the column scrolls instead of clipping and the title collapses, but the beacon
keeps its 320 dp square, because the rings need the room. The old card that asked
for notification permission on this page is gone; Settings owns that ask.

### Send

The page is a palette of intents. The destination is a rail above it, small
enough that the palette is still the page.

```
┌──────────────────────────────┐
│ Send              ◷ Recent   │
│                              │
│  To                          │
│  ┌────┐ ┌────┐ ┌────┐        │  device rail, monogram cards
│  │ AB │ │ CD │ │ +  │        │
│  └────┘ └────┘ └────┘        │
│                              │
│  ┌──────────┐ ┌──────────┐   │
│  │  ▤       │ │  ▦       │   │  2 × 3 intent grid
│  │  Files   │ │  Photos  │   │
│  └──────────┘ └──────────┘   │
│  ┌──────────┐ ┌──────────┐   │
│  │  ✎       │ │  ⧉       │   │
│  │  Text    │ │  Paste   │   │
│  └──────────┘ └──────────┘   │
│  ┌──────────┐ ┌──────────┐   │
│  │  ▣       │ │  ▢ 🔒    │   │
│  │  Folder  │ │  App     │   │
│  └──────────┘ └──────────┘   │
└──────────────────────────────┘
```

- **To.** A horizontal rail of 92 dp glass cards, one per peer, monogram, name,
  status dot. Selecting one washes it in accent and draws a 1.5 dp ring. A
  trailing circular button looks again. At zero peers the rail becomes one card:
  "No one nearby yet" and what to do about it, with the address route as a quiet
  action.
- **The six intents.** Each tile is glass, 1:1.15, with a hand-drawn glyph in a
  44 dp well, a `label` name and a `footnote` line:
  - Files — "Anything on this phone."
  - Photos — "The picker, no permission."
  - Text — "A note, a link, an address."
  - Paste — "What is on the clipboard now."
  - Folder — "The tree, kept whole."
  - App — "Still building." The tile keeps the full visual weight of the
    others; the lock is a small badge on the glyph well and the glyph is
    struck through. Tapping lifts it like any tile and answers with one quiet
    line, "Apps are still being built." It is not dimmed, because dimming is
    what a broken control looks like. It reads no package list and asks for no
    permission; it is a placeholder, not a feature in disguise.
- **The five live intents are wired to what already exists.** Files is the
  current document picker. Photos is `PickMultipleVisualMedia`, which needs no
  storage permission. Text opens the message dialog. Paste reads the clipboard
  once, on tap: text becomes a text payload; a content URI becomes a file
  payload; anything else, or nothing, answers "The clipboard is empty." Folder
  is the tree picker and staging that already exists. No new permission, no new
  provider.
- **Payload as a mini player.** When anything is staged, a 56 dp strip docks
  above the tab capsule, the way a now-playing bar sits over a tab bar: glyph,
  "3 items · 42 MB", and a Send capsule at the trailing edge. Tapping the strip
  opens the full tray sheet with the rows, sizes and remove buttons. The strip's
  Send is live only when a destination is chosen; otherwise it says "Choose a
  device" and takes you to the rail — scrolling it into view on Send, or
  switching to Send from another tab. This replaces the current tall tray and
  keeps one gesture from the page to a send.
- **A send in flight** turns the strip into progress: a 2 dp accent line across
  its top, the phase sentence, and the percentage in tabular figures. Tapping
  expands the transfer card. Completion swaps the strip for a 2.4 s "Sent"
  state with the drawn check, then it leaves. A failure keeps the strip until
  it is dismissed, with the reason and Retry.

The transfer card, the lanes, the retry and the browser share keep their
behaviour and their copy. They move onto the new material.

### Settings

Eight categories, inset cards, sentence-case group headers. The first category
opens with the identity block — monogram, name, fingerprint and the words "This
device" — and then its rows.

| Category | Rows | What each row does |
|---|---|---|
| This phone | Name · Fingerprint · Trusted devices · Reset identity | Rename restarts the engine and keeps trust. Fingerprint copies. Trusted devices opens the list with Forget. Reset identity deletes `identity.key`, empties the trust list, restarts, and says plainly that every other device will meet a stranger and must be trusted again. |
| Receiving | Accept without asking · Save to · Notify when a transfer ends · Keep the screen awake | The first writes the policy. The second picks the SAF tree. The third gates the two notices Flit already posts when a receive is saved or a send finishes — low importance, silent, default on. It also carries the permission state: turning it on asks for the system prompt if it was never answered, the first offer asks too, and on Android 13 and later a refusal shows here with a link to Flit's notification settings. The consent notice is not behind the gate, because that notice is the question itself. The fourth holds `FLAG_KEEP_SCREEN_ON` only while a transfer or offer is live. |
| Sending | Confirm before sending · Remember the last device | The first inserts a confirmation sheet between Send and the engine. The second persists the last fingerprint and pre-ticks it when it appears. |
| Appearance | Theme · Palette · Reduce motion · Haptics | Theme is System / Light / Dark. Palette is the two existing tiles. Reduce motion ORs with the system animator scale. Haptics gates every haptic, including the new long-press and scrub ticks. |
| Network | Address · Discovery · Network check | Address is the reachable `ip:port` with Copy. Discovery is a fact, not a switch: the engine has no way to stop announcing, so the row only reports multicast or the scan fallback. Network check opens a panel with the Wi-Fi interface, whether the multicast lock is held, peers heard, and the last engine error. The panel needs three facts the view model does not publish today: the interface name, a `multicastHeld` flag, and an error string that survives the next successful read (`error` is cleared on recovery). |
| Updates | Check at launch · Check now · Version | The first is on by default. The second runs a check with a spinner and a sentence. Version shows `0.5.0 (7)`. |
| Privacy | Forget all trusted devices · Clear sent history | The first empties the trusted list after a confirm. The second clears this session's lanes. |
| About | Source code · License · Copy diagnostics | The first two open URLs. The third copies version, build, ABI, multicast state, address, peer count and the last error as plain text. |

Every control changes something. Status rows are labelled as facts, not
switches, and the App tile is the only locked control in the product.

The settings file grows a version, with defaults for every new field, so an
0.4.0 install upgrades silently and keeps its folders, palette and notification
answer. Two rows reach past the settings: reset identity is a new command that
stops the engine, deletes `identity.key` and starts again; confirm before
sending is a new gate between the Send button and the engine's send call, so it
sees the same items and destination the transfer card shows.

Defaults preserve today's behaviour: haptics on, reduce motion off, theme
System, confirm before sending off, remember the last device off, keep the
screen awake off, transfer notices on. Check at launch is the one default that
changes behaviour, and it is on by design.

### The dock, held

The capsule keeps its three equal slots and its placement, and grows from 64 to
68 dp: a wash pill on the selected slot, glyph over a 10 dp label, inset 20 dp
from the sides and 12 dp above the navigation bar. The pill springs on `pill`.

The new part is direct manipulation, after a hold:

1. **Hold.** After the platform long-press timeout
   (`ViewConfiguration.getLongPressTimeout()`, 500 ms by default), the bar
   compresses to 0.985, the selected glyph lifts out of its slot into a 56 dp
   lens floating 14 dp above the bar, scaled 1.12, with its label under it, and
   one `LongPress` haptic fires. The lens tracks the finger horizontally with no
   spring — it is the finger.
2. **Slide.** The destination index is `clamp((x − innerInset) / slotWidth)`,
   where the inset is the bar's own 6 dp padding. Crossing an index moves the
   wash pill with `pill`, scales the destination glyph to 1.08, tints it accent,
   and fires a `TextHandleMove` tick if haptics are on. The pill stretches
   between slots while the finger is between them, so the bar reads as one
   elastic object. The gesture reads pointers in the Initial pass, so the child
   tap still owns the pointer until the hold fires.
3. **Release.** The lens shrinks into the selected slot over 160 ms, the pill
   settles, and the page transition fires once, in the direction travelled.
   Dragging more than 48 dp above the bar cancels: the lens fades, the old tab
   stays.
4. **Tap.** A tap that never becomes a hold still switches immediately. The
   gesture is an addition to the tab, never the only way to use it.

Under TalkBack the bar is three tabs with `Role.Tab` and selected state, exactly
as today. The scrub is invisible to it; nothing is lost.

Reduced motion: the lens still appears, because it is the control, but it does
not scale or float, the pill snaps, and the page cuts.

### Consent, transfer, Recent

These are repainted and retimed; the consent sheet and the lanes keep their
structure and copy.

- The consent sheet keeps its custom dialog, slides up on `sheet`, shows the
  monogram, the alias, up to four items and the total, and keeps the 60 s line.
  It gains the new material and a slightly larger title. It still cannot be
  dragged away.
- The transfer card stops being a tall block and becomes the expanded form of
  the mini player. It carries sends only; a receive is already the beacon.
- Recent keeps both groups and swaps their order: the received ledger first,
  grouped by day, then "Sent from this phone". It is retitled Recent, its note
  line reads "What has landed on this phone, and what this session sent.", and
  its empty state keeps "Nothing has crossed yet". The panel carries the counts
  that the header capsule refuses. It gains the larger title, the new cards and
  the row height.
- **Notification taps follow the new map.** A saved-files notice opens Receive
  and pushes Recent, because that is where the file now lives; a sent notice
  still opens Send, where its lane is; an offer notice opens the consent sheet
  as it does today.
- Dialogs move to the new plate: 30 dp, scale 0.97→1, 200 ms, scrim 34%.

## The material, second pass

The rules from 0.4.0 stay: never invert, one material in three thicknesses,
depth is light not borders, colour is borrowed from behind, springs for touch,
restraint. This pass adds the things that make glass read as lit.

**A ground with grain.** The field gains a 64×64 tiled noise bitmap at 2.2%
alpha, generated once with a fixed seed, drawn under the blooms with
`TileMode.Repeated`. It removes gradient banding and gives the surface a
photographic texture at no per-frame cost. The field never animates on its own.

**Two shadows, not one.** Every panel draws a tight contact shadow and a wide
ambient one. Compose draws them as two shadow layers behind the content, because
the platform maps elevation to blur rather than taking a blur radius; the pair is
tuned on the emulator until it reads as one light source. Long lists use the flat
tint instead, so scrolling never pays for it.

**A lit edge.** The 0.8 dp edge keeps a brighter top; the top 40% of the glass
also gets a white 14%→0 vertical sheen inside the clip, and the bottom edge gets
a 4% inner shadow. That pair is what makes a rectangle read as a sheet rather
than a translucent box.

**Concentric corners.** Every nested radius is the parent radius minus the gap:
32 outer with 8 padding gives 24 inner; a 24 row with 6 padding gives 18. No
nested pair is allowed to share a radius.

### Palette

| Token | Light | Dark |
|---|---|---|
| ground | `#E7ECEF` | `#080A0C` |
| bloom accent | `#0F7A58` @ 15% | `#46CEA3` @ 13% |
| bloom warm | `#C98B4B` @ 13% | `#C98B4B` @ 5% |
| bloom cool | `#4A7DFF` @ 9% | `#4C7DFF` @ 8% |
| glass chrome | white 66% | white 10% |
| glass panel | white 82% | white 7.5% |
| glass sheet | white 90% | white 13% |
| glass lens | white 94% | white 18% |
| ink | `#14171B` | `#F2F4F6` |
| ink2 | `#3D454D` | `#AFB7C0` |
| ink3 | `#59626C` | `#8C969F` |
| accent | `#0B6B4F` | `#4FD6A9` |
| accent bright | `#18A578` | `#6FE3BC` |
| accent wash | accent @ 12% | accent @ 18% |
| danger | `#B3261E` | `#FF8A80` |

The light ground is deeper than 0.4.0's porcelain, the blooms are stronger, and
the panel fill is higher, so the page reads as a lit material rather than a
washed page. Material You still replaces the accent and derives the two blooms;
the alphas do not change.

### Type

| Role | Size / line | Tracking | Weight |
|---|---|---|---|
| display | 34 / 40 | −0.8 | semibold |
| title | 24 / 30 | −0.5 | semibold |
| headline | 18 / 24 | −0.2 | semibold |
| body | 15.5 / 23 | 0 | regular |
| footnote | 13 / 18 | +0.1 | regular |
| label | 12 / 16 | +0.3 | medium |
| micro | 10.5 / 14 | +0.5 | medium |

Numbers that change use tabular figures. Group headers are sentence case. One
card never uses more than three sizes.

### Shape and spacing

Radii: 32 cards and dialogs, 24 rows and tiles, 36 sheet tops, full capsule for
buttons and the dock. Page margin 22 dp; card padding 20; row height 56; section
gap 30; grid gutter 12. Nothing sits closer than 8 dp to a rounded edge.

## Motion, second pass

Springs stay the default. The table grows by one token and one rule.

| Token | Value | Used by |
|---|---|---|
| `snappy` | 1.0 / 520 | press release, switch, toggle |
| `settle` | 1.0 / 320 | layout changes, card resize |
| `sheet` | 0.85 / 360 | sheets, mini player |
| `pill` | 0.78 / 560 | dock pill, selection ring |
| `lens` | 0.9 / 900 | the lens settling into its slot on release |
| `fade` | 180 ms | colour and opacity |
| `progress` | 360 ms | progress fraction |
| `draw` | 260 ms | check path |

Rules:

- **First response within one frame.** Press feedback is applied on pointer-down;
  nothing waits for the tap to finish.
- **The finger wins.** The scrub lens is drawn at the pointer, not animated
  toward it. Springs only take over when the finger lets go.
- **The field reacts, it does not drift.** On a tab change the bloom field
  translates 6 dp opposite the page. It never moves on its own.
- **Entrances happen once,** rise 12 dp with a 40 ms stagger capped at six.
- **Nothing exceeds 400 ms** except the beacon, the consent countdown and the
  streaming sheen.
- **Completion is a moment.** Check draws at 260 ms after a 120 ms beat; one
  halo fades over 320 ms; one confirm haptic; then still.

Haptics: selection, long-press, scrub tick, confirm (accept and send), reject
(failure). Five types, all gated by the Haptics setting.

### Reduced motion

`rememberReduceMotion()` becomes `systemScale == 0 || Settings.reduceMotion`.
Rings hold one faint static ring, the breath stops, the sheen stops, the lens
appears and moves without spring, page changes cut, staggers collapse, the
receive arc still advances because it carries information, and the consent line
still shrinks for the same reason. Press feedback becomes a tint, not a scale.

### High contrast

Glass fills go to 94%, the hairline becomes 1 dp, blooms drop by half, and the
grain is removed. Text still clears 4.5:1 against the brightest point of the
field; the contrast loops in `GlassMathTest` are updated with the new constants
and kept green.

## Desktop

The same material, rendered with what a desktop actually has. The window's shape
stays: a 58 px title bar, one content column up to 1120 px, and the transfer
lane where it is. Moving to a sidebar would cost the history table a column and
buy nothing the top bar does not already do; the upgrade is in the material, the
type, the settings window and the update chip. Desktop measurements are CSS px;
the phone's dp never leak into the stylesheet.

- **Real vibrancy.** Panels use `backdrop-filter: blur(28px) saturate(1.6)` over
  the same three-bloom field, with the same fill, lit edge and two shadows.
  WebView2 supports it; `@supports not (backdrop-filter: blur(1px))` falls back
  to the 0.4.0 opaque glass. Grain is an inline SVG `feTurbulence` data URI at
  2.2%, so there is no asset and no request. Vibrancy is for the title bar,
  panels, the Preferences window and dialogs; rows inside a long list stay flat.
- **The title bar.** 58 px, glass, the mark and the two destinations on the
  left, the update chip and the identity chip on the right, window controls
  unchanged. The chip is the only new control in the bar: a small
  accent-washed capsule, "0.5.0 is available", which opens Preferences on
  Updates.
- **The page.** The content column keeps its 24/32 padding but gains the phone's
  scale: a 30 px title that collapses into the 58 px bar as the page scrolls,
  cards at 24 px radius, 20 px padding, 56 px rows, section gaps at 30. The
  title row keeps its note and actions, restyled as quiet capsules.
- **Send.** The scattered title actions become one row of four intent chips
  above the tray — Files, Folder, Message, Paste — with "Share in a browser" as
  the quiet fifth. The tray keeps its empty drop target and its staged list,
  restyled; the stage keeps its lanes and gains the phone's progress track. The
  desktop does not get the phone's App tile: an App there would be an ordinary
  installer file, and a locked tile would be a lie.
- **History.** The table keeps every column and its responsive collapse; it is
  repainted with the new type, row height and filter segmented control. Clear
  history gains a confirm, matching the phone's destructive rows.
- **Settings become a window.** The 460 px identity sheet is replaced by a
  Preferences dialog sized `min(780px, 100vw − 48px) × min(560px, 100vh − 48px)`:
  a 210 px category rail and a scrolling pane of inset cards. Below 720 px the
  rail becomes a horizontal strip of category chips above the pane, so the
  window's existing minimum width still fits. The network pane is no longer a
  sub-page of the sheet; it becomes the Network category, with the Doctor
  embedded as it is today. The categories, and every row, are the ones below.
- **Motion.** 160–240 ms; `cubic-bezier(0.22, 1, 0.36, 1)` for entrances,
  `cubic-bezier(0.4, 0, 0.2, 1)` for exits; transform and opacity only; press
  scale 0.985 on pointer-down; dialogs rise 12 px and fade; nothing loops.
- **Theme.** The desktop follows the OS today and has no switch. Appearance gains
  System / Light / Dark, applied as `data-theme` on `<html>`, stored in
  `localStorage`, and set by a four-line inline script in `index.html` before
  first paint so there is no flash. Reduce motion is a `reduce-motion` class that
  ORs with the media query.
- **The demo routes stay.** `?demo=lanes`, `offer`, `share`, `focus` and
  `update` are how the redesign is reviewed in a browser before the Tauri bundle
  exists; they are part of the acceptance, not a dev toy.

Desktop fills are lower than the phone's because the blur carries the material:
chrome white 52%, panel white 58%, sheet white 68% in light, and white 8%, 10%
and 14% in dark, over the same field. The same ink and accent tokens apply, so
the two apps still read as one product. If `backdrop-filter` is missing, the
fallback raises the fills to the phone's values and keeps the edge and shadows.

### Desktop settings

| Category | Rows | What each row does |
|---|---|---|
| This device | Name · Fingerprint · Listening · Receive folder · Device type | All five exist today, regrouped. Name and device type still restart the shell to re-announce. |
| Receiving | Accept every device · Tell me when a file arrives · Trusted devices · Open the folder when a transfer finishes | The first three exist. The fourth calls the existing open-folder command after a received event. |
| Sending | Ask before sending · Remember the last device | The first inserts a confirm dialog before `send()`. The second persists the last selected fingerprint and pre-selects it when that peer appears, on top of the existing sole-peer auto-selection. |
| Appearance | Theme · Reduce motion | System / Light / Dark; and a switch that ORs with the media query. |
| Network | Discovery · Ports · Network check | The existing discovery switch, the ports form, and the embedded Doctor. |
| Updates | Look for new versions · status and Check now | The switch becomes on by default; the status row and the chip share one state. |
| Privacy | Clear history · Forget all trusted · Copy diagnostics | Clear history gains a confirm; forget-all loops the existing per-device forget; diagnostics copies the Doctor's checks, interfaces, version and address. |
| About | Version · Protocol · License · Source code | Two facts and two links. |

Shell-owned settings stay in the Rust config: discovery, ports, notifications,
updates, autoAccept, receive folder, device type and name. Renderer-owned
preferences — theme, reduce motion, ask before sending, remember the last device,
open the folder when a transfer finishes — live in `localStorage`, because every
one of them changes what the renderer does and none needs a new shell command.
That split is the rule, so a later row does not add a command by habit. The
renderer defaults mirror the phone — System, reduce motion off, ask before
sending off, remember the last device off, open the folder off — and `updates` is
the one shell default that flips to on.

`autostart` exists in the shell config and the types but has never had a UI.
Wiring it needs a new shell command; it is not in this pass, and the row is not
shown rather than shown dead.

## Updates at launch

One behaviour, two implementations, one honesty rule: the check is a plain
HTTPS GET for the manifest, with no identifier, no telemetry and nothing about
the machine in the request; it can be turned off in Settings → Updates.

- **Desktop.** The updater plugin already exists. The launch check becomes
  enabled by default: after the first frame (the current four-second delay goes),
  one request to `latest.json`; if a newer version exists, a quiet glass chip
  appears in the title bar — "0.5.0 is available" — which opens Preferences on
  Updates. Nothing downloads without a click. The README sentence that says
  checks are off until asked is rewritten to match; what stays true is that the
  request carries no identifier and is the only thing Flit does outside the
  local network.
- **Phone.** A small `UpdateCheck` reads the same `latest.json`, which grows an
  `android` entry: `version`, `versionCode`, `size`, `url` and `sha256`. On
  launch, if the setting is on, the app fetches it once. A newer `versionCode`
  (not a string compare) puts a glass chip above the dock ("Flit 0.5.0 is
  ready"), never a modal. Tapping it opens a sheet with the version, the size,
  "Read the notes" and two actions: **Download and install**, and **Not now**.
  Not now hides the chip for this session; the next launch checks again.
  Download goes to `cache/updates/` under a temp name, shows progress, verifies
  the SHA-256 against the manifest, and only then renames the file and hands it
  to the system installer through a new `updates` path on the existing
  FileProvider, with `application/vnd.android.package-archive`. Android verifies
  the signing key itself, so a tampered file cannot install over Flit; the first
  install still shows Android's "install unknown apps" prompt, and the sheet
  says so before the button is pressed. If `canRequestPackageInstalls()` is
  false, the button opens the per-app allow screen first and returns to the
  sheet. If Play distribution ever happens, this path is removed; Play owns
  updates.
- **Failure is explicit.** A checksum mismatch says so and installs nothing; a
  network failure says nothing was changed and offers Retry; a manifest without
  an Android entry is not an error, just no update.
- **The release job** gains the `android` block in `latest.json`, with the APK's
  `versionCode` read from the built APK itself (`aapt dump badging`), and its
  size and SHA-256 computed in the same step that writes the manifest. The
  updater signature is over the Windows installer, not the JSON; it is embedded
  unchanged, and the desktop updater ignores the extra key. Adding the block
  cannot weaken the Windows check, and `verify-update-signature.mjs` still
  guards the embedded signature before publishing. A release whose APK hash is
  missing fails the job rather than publishing a manifest the phone cannot use.
- **The manifest address is a `BuildConfig` field.** It defaults to the release
  `latest.json`; a debug build can point it at a local file so the chip, the
  checksum mismatch and the no-`android` case are testable without publishing
  anything. The field is `debug`-overridable only, never user-editable.

## What changes in the code

Phone, after the split and the design pass:

```
dev/flit/android/
  MainActivity.kt
  HomeViewModel.kt          same engine lifecycle; gains settings, update,
                            reset-identity, confirm and network-fact state
  HomeScreen.kt             shell only: scaffold, tabs, top bar, dock, dialog host
  ui/
    FlitValues.kt           the raw tokens, still the single source
    FlitPalette.kt          light and dark exposures, Material You override
    FlitTheme.kt            type, shape, theme resolution with the override
    FlitGlass.kt            field, grain, glass, press, shadows, high contrast
    GlassMath.kt            contrast, collapse, stagger; the JVM tests keep it
    FlitMotion.kt           springs, stagger, tab transition, reduce motion
    FlitIcons.kt            the Canvas glyphs, moved
    FlitControls.kt         capsule, row, switch row, group, large title, plate
  screens/
    ReceiveScreen.kt
    SendScreen.kt
    SettingsScreen.kt
    SettingsPanels.kt       trusted devices, network check, reset identity
    RecentPanel.kt          received ledger first, then this session's sends
    ConsentSheet.kt
    TransferDock.kt         mini player, tray sheet, transfer card
    UpdateSheet.kt
  Notices.kt                existing channels; gains the gate for saved/sent
                            notices
  UpdateCheck.kt            manifest fetch, version compare, download, verify
  Store.kt                  settings v2 with defaults and one migration
  res/xml/file_paths.xml    adds cache-path "updates" for the installer hand-off
```

`AndroidManifest.xml` needs no new permission: `INTERNET`,
`POST_NOTIFICATIONS` and `REQUEST_INSTALL_PACKAGES` are already declared. The
first is required by the check, the second by the notification row, the third by
the installer hand-off. `build.gradle.kts` turns on `buildFeatures.buildConfig`,
gains the `UPDATE_MANIFEST_URL` field, and moves to `versionCode 7`.

`TopBar` stops taking a `LazyListState` and takes a scroll offset, or none.
Receive passes its column's offset — zero while the page fits — and Send and
Settings pass their lists, so the title still collapses only where something
actually scrolls.

Desktop:

- `styles.css` gains the token block, the field, the grain, the vibrancy
  surfaces and the new type scale; the old classes are replaced section by
  section, not appended to.
- `App.tsx` swaps the identity-sheet state for the Preferences dialog, renders
  the update chip from the state it already has, and keeps every transfer and
  consent path untouched. The launch check already exists behind a setting; its
  default changes to on.
- `views/IdentitySheet.tsx` becomes `views/Preferences.tsx` with the category
  rail; `TopBar.tsx` gains the collapsed state and the update chip, while the
  pages keep their titles and report scroll; `SendView.tsx` gains the four
  intent chips; `HistoryView.tsx` and `DoctorView.tsx` are repainted, not
  restructured.
- `index.html` gains the pre-paint theme script; `lib/theme.ts` owns the
  System/Light/Dark resolution and the reduced-motion class; `lib/prefs.ts` owns
  the renderer preferences and their defaults.
- The Rust config's `updates` default changes from `false` to `true`, with the
  demo settings and the UI fallback updated to match.
- A `copy_diagnostics` string is assembled from the Doctor payload in the
  renderer; no new shell surface at all.

## Versioning and release

`0.5.0`, `versionCode 7`. The split, the redesign, the settings, the updater and
the copy land as reviewed commits on `main`. Tagging and publishing happen only
on an explicit go; the local signed APK and the desktop bundle are build
artefacts, not releases.

## Acceptance

The pass is done when all of these are true, checked in this order:

1. **The split changed nothing.** `HomeScreen.kt` was split with no visual or
   behavioural change; the pre-split and post-split debug builds produce the
   same emulator screenshots for all three tabs, light and dark, taken with the
   animator scale at 0 and the same sample data, and the JVM suite passes.
2. **The phone opens on Receive, and only on the beacon.** A cold start lands on
   the beacon; the rings run at 3.6 s; the page carries no list at 100% type;
   Recent is one tap away and opens the ledger. An arriving batch drives the
   beacon's arc and then the saved line; a failed one keeps the line with the
   reason and no Retry, because a partial save must not be copied twice. With the
   engine stopped, the status line says so and Retry restarts the receiver.
3. **The dock scrubs.** A hold lifts the lens, a horizontal drag changes the
   destination with a tick, release commits, a vertical drag past 48 dp cancels,
   a tap still switches, and TalkBack still sees three tabs with selected state.
4. **The palette works.** Files, Photos, Text, Paste and Folder each stage the
   right payload; an empty clipboard says so; App says "Apps are still being
   built" and stages nothing.
5. **The mini player is one gesture.** Staging shows the strip; tapping it opens
   the tray; Send is live only with a destination; a transfer turns the strip
   into progress and ends in "Sent".
6. **Settings is wired.** Every setting in both tables persists across a restart,
   and every action — reset identity, check now, the system pickers, forget,
   copy — does what its row says; status rows are labelled as facts; settings v1
   migrates to v2 with folders, palette and notices intact; the new JVM tests
   cover the migration and the update compare.
7. **The update path is proven.** A debug build pointed at a local manifest one
   `versionCode` ahead produces the chip and the sheet; a mismatched checksum
   installs nothing and says why; a manifest without `android` is silent; a
   real signed APK one code higher reaches the system installer and installs
   over the old build; the desktop `?demo=update` shows the chip.
8. **Both exposures hold up.** Screenshots of every phone surface in light and
   dark, on the `Pixel_10_Pro` emulator and, when the phone returns, on the
   phone; the desktop at 1040×760 and 1440×900 in both themes.
9. **The material rules hold.** No nested glass, no full-bleed dark fill in
   light, no pure-white panel in dark, every nested radius concentric, text
   contrast ≥ 4.5:1 at the brightest field point.
10. **Reduced motion and high contrast degrade, not disappear.** With
    animator scale 0 the beacon is still, the lens still works, the page cuts;
    high contrast raises fills to 94% and keeps every row readable.
11. **The suite is green.** `cargo fmt --check`, `cargo check --workspace
    --all-targets`, `cargo test --workspace`, `npm --prefix site run build`,
    the desktop `tsc -b && vite build`, `:app:testDebugUnitTest`,
    `:app:lintDebug`, and a signed `:app:assembleRelease`.
12. **The docs tell the truth.** README, `docs/verification.md`, the Android
    README and the landing page describe the launch check, the beacon page and
    the Recent panel, the locked App tile and the new settings, and name 0.5.0.

## Risks

- **The split drifts.** A move can change layout without a compiler error. The
  pure-move commit and the before/after screenshots are the guard; no design
  work is allowed in that commit.
- **Verification is emulator-only for the phone.** The phone is disconnected.
  The emulator proves the layout and the flows; it does not prove 120 Hz feel,
  real haptics, or a real multicast network. Those stay on the verification list
  and are not claimed as done.
- **Floating layers.** The mini player, the dock, the update chip and the
  consent sheet can collide. One z-order table is written in `FlitGlass.kt` and
  obeyed: sheet > update chip > mini player > dock > content, with 8 dp between
  strips. The mini player is global, so a staged payload survives a tab change;
  the chip sits above it when both are present. Every scrolled page's bottom
  padding is the dock height plus its inset, plus 56 dp per strip that is
  present.
- **Vibrancy cost on desktop.** `backdrop-filter` on a scrolling pane can cost
  frames; it is applied to fixed chrome and cards, never to a long list row.
- **The self-updater on Android** is the riskiest new path: a half-written APK
  must never reach the installer. The download goes to a temp name, is hashed,
  and only then renamed; the installer starts from the final file; the
  FileProvider path for `cache/updates/` is added or the hand-off fails closed;
  and the first install carries Android's own "install unknown apps" gate, which
  the sheet explains rather than hides.
- **Type at 200%.** The beacon and the grid use fixed geometry; a large font
  scale must grow the page, not clip it. The emulator check includes 200%.
- **Settings scope.** Adding rows is easy; proving each one is a test or a
  documented manual check. Any control that cannot be proven is cut, not
  shipped. Three candidates were cut already: per-transfer save folder (a system
  picker inside a 60 s consent window), phone "open the folder after a transfer"
  (opening a SAF tree is not reliable across Files apps), and desktop autostart
  (no shell command).
- **A changed promise.** The README says update checks are off until asked. The
  default flips to on for both apps, so the new sentence and the new default
  must land in the same commit, and the switch must remain visible in Updates.

## Deliberately not doing

- No backdrop blur on Android; the field-plus-translucency illusion stays.
- No custom font, no icon pack, no illustration, no sound.
- No widget, no quick-settings tile, no share-target changes.
- No Play Store work in this pass.
- No control that only displays a fact; facts are status rows, never switches.
- No phone discovery switch, because the engine has no way to stop announcing;
  the row reports, it does not pretend to control.
- No arrival list on Receive. The page is the beacon; Recent is the record.
- No phone "open the folder after a transfer", because opening a SAF tree is not
  reliable across Files apps.
- No desktop autostart row until the shell command exists.

## Calls I made, for you to check

- Receive is beacon-only. The ledger lives behind the Recent capsule in the top
  bar; the page holds presence, not record, and an in-flight receive is carried
  by the beacon's arc.
- The phone's panel is titled Recent and lists the received ledger before this
  session's sends; the desktop keeps History, because there it is the filtered
  archive.
- The payload tray becomes a mini player over the dock, not a tall card, and it
  is global: a staged payload survives a tab change.
- The dock keeps its labels; the lens repeats the label rather than replacing
  it.
- Photos uses the system photo picker; Paste reads the clipboard only on tap.
- The phone downloads and verifies its own APK instead of only opening the
  release page.
- Desktop keeps its one-column shape rather than gaining a sidebar; Preferences
  becomes a window with the same categories as the phone, measured in CSS px.
- The App tile is phone-only, because on desktop an app is just an installer
  file. On the phone it keeps full visual weight, with a lock badge rather than
  a dimmed tile.
- "Ask where to save each time" was cut on the phone: it would put a system
  picker inside the consent window.
- Desktop's renderer-only preferences live in `localStorage`; shell-owned
  settings stay in the Rust config. The line is behaviour, not storage.
- The desktop launch check already existed behind an off switch; this pass
  changes the default and surfaces the result as a chip.
- The Android manifest URL is a debug-overridable build field so the whole
  update path is provable without publishing a release.
