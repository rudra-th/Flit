# The capsule dock and the first name

Status: accepted, 9 December 2026.

## What this is

A focused pass on the phone's two first impressions: the dock a finger meets on
every tab change, and the one question a new install asks before it starts
listening.

The dock stops being a full-width bar with a bubble floating above it. It becomes
the reference's single glass capsule: the lens lives inside the bar, the finger
owns it from touch-down, the icons swell around the finger, and the release
carries the finger's velocity. The page behind it is recorded and blurred, on the
phones that can blur, so the capsule reads as glass rather than as a painted
panel.

The first launch gets one calm screen instead of an already-running receiver with
a random name. It asks what this phone should be called, offers a fresh two-word
name from the core, and only starts the receiver when the person accepts it.

Material You becomes the default palette for a new install. The Flit palette
stays as the fixed fallback on Android 11 and below and as an explicit choice for
anyone who wants the green on every phone.

This is not a protocol, consent, trust or desktop pass. The engine's rules, the
two ends of a transfer, and the desktop application are untouched.

## Why now

The 0.5.0 pass made the dock scrubbable, but it kept the wrong object moving. The
thing that tracks the finger is a 56 dp lens lifted 14 dp above the bar; the bar
itself only shrinks. The gesture begins after a long press, so the first thing a
finger feels is a delay, and the settle is a fixed 160 ms tween with no memory of
how fast the finger was moving. It reads as a remote control for a floating
button, not as a dock.

The reference solves exactly this. Its lens is a layer inside the capsule, it
swells under the finger on touch-down, it tracks 1:1 after touch slop, it hands
the release to a spring carrying the finger's velocity, and a plain tap is never
consumed. The icons magnify with a gaussian falloff around the finger, and the
capsule samples the page behind it through a real blur. That is the interaction
to port, not to approximate.

The first launch has the same problem in a different place. The engine creates a
random name on its own and starts announcing before the person has seen it. The
name is a label, not an identity, but it is the only thing another screen shows
for this phone; asking once, before the receiver starts, costs one screen and
makes the rest of the app make sense.

## Goals

- The phone dock is one floating capsule: 64 dp tall, 20 dp side margins, 410 dp
  maximum, 6 dp inner padding, with a selection lens inside it.
- Touch-down swells the lens and gives one light haptic. A horizontal slide past
  touch slop tracks the finger 1:1, ticks a haptic per cell, and hands the
  release to the finger's velocity. A vertical pull of 64 dp cancels. A tap is
  still a tap.
- Icons swell by a 64 dp gaussian around the finger, up to 30%, and lift 3 dp.
- The three labels stay. The capsule reads as a tab bar, not as a row of
  unlabelled glyphs.
- On Android 12 and later the page behind the capsule is recorded into a
  `GraphicsLayer` and redrawn blurred inside it. Below 12 the existing frosted
  tint is the finished fallback.
- A fresh install opens on one screen: `Name this phone`, a name field prefilled
  with a two-word name from the core, a shuffle button, and `Start receiving`.
  The receiver starts only after the name is accepted.
- Material You is the default palette for a new install on Android 12 and later.
  Android 11 and below fall back to the Flit palette. The stored choice of an
  existing install is not overwritten.
- No new dependency, no new icon library, no new permission.

## Non-goals

- No protocol, engine, consent, trust, crypto, or transfer change.
- No desktop change.
- No change to Receive, Send, Recent, Settings, or the update flow beyond the
  palette default.
- No new settings category and no new switch.
- No store distribution and no release in this pass. A release, when it comes,
  moves `versionCode` to 8 and `versionName` to 0.6.0.

## Anti-goals

- A hold-before-drag. The finger owns the lens from touch-down; waiting is the
  defect being removed.
- Two objects moving at once. The bar does not shrink while the lens swells.
- A fixed-duration settle that ignores velocity.
- A blur that is only a screenshot or a tinted rectangle. If the device cannot
  blur, the tint must be a finished look on its own.
- A first-run screen that asks for notifications, an account, a folder, or a
  fingerprint. It asks one question and starts the receiver.
- A name that is treated as identity. The copy says the key is what proves the
  phone, and the name can change later.

## Approaches

- **A. Patch `BottomBar` in place.** Keep the 1220-line `HomeScreen.kt`, replace
  the gesture inside it, and leave the layout. Least churn, but the bar's
  geometry, the floating stack and the page recording would all remain tangled
  with the shell, and every later dock change pays for it.
- **B. Extract the dock and record the page.** Move the capsule into
  `ui/FlitDock.kt`, add a `BackdropState` to `ui/FlitGlass.kt`, let
  `GlassSurface` optionally draw a blurred backdrop, and record only the page
  (field plus tab content) behind the floating stack. Add a first-run screen
  owned by the shell, with the engine start deferred until the name is chosen.
  Chosen.
- **C. Port the reference verbatim.** Copy `Dock.kt` as-is: icon-only, five
  cells, always-dark palette, its own haptics and typography. Rejected because
  Flit has three tabs, three custom glyphs, a light mode, dynamic colour, and
  labels that carry the tab names.

The extraction is mechanical and lands before any visual change, so a regression
has one obvious parent.

## The dock

### Geometry

- One capsule, `CircleShape`, 64 dp tall.
- 20 dp side margins inside the safe area, 410 dp maximum width, centred.
- 6 dp inner padding around the cells; the cell row is 52 dp tall.
- The lens is a layer the width of one cell and the full 52 dp content height,
  with 22 dp corners. It is not a separate circle above the bar.
- Labels are 11 sp, one line. Icons are 23 dp. The selected icon and label take
  the accent; the others take the secondary ink at 62%.
- A 38 dp vertical gradient above the capsule fades the page into the dock; the
  bottom of the gradient is the page ground at 78%. The capsule sits 6 dp above
  the navigation inset, with the normal safe-area padding.

### Gesture

The pointer loop is the reference's, adapted to Flit's haptics and reduce-motion
flag:

1. On the first down, the lens swells to 1.07 with
   `spring(dampingRatio = 0.72, stiffness = 380)`, the item under the finger
   presses to 0.97, and one light haptic ticks. Nothing is consumed yet.
2. Horizontal travel past touch slop starts the slide. The lens centres on the
   finger, clamped inside the pane, and tracks 1:1. Crossing a cell boundary
   ticks a haptic.
3. Every icon within 64 dp of the finger swells by `1 + 0.30 * exp(-(d/r)^2)`
   and lifts up to 3 dp. The swell is 90 ms while the finger moves and 180 ms
   when the layout settles.
4. Vertical travel past 64 dp cancels: the lens returns to the tab that was
   selected, the finger's velocity is ignored, and nothing is committed.
5. Release while sliding snaps the lens to the finger's cell and springs to
   `cell * target` with `spring(0.72, 380)`, carrying the `VelocityTracker`'s x
   velocity clamped to ±4000 px/s. The tab is committed at the same moment. If
   the pointer never left touch slop, the tab's own `clickable` commits the tap
   and the idle effect springs the lens across.
6. The selected tab's lens also springs across when the selection changes from
   anywhere else (a tap, TalkBack, a programmatic switch).

Reduce Motion removes the swell, the magnification, and the lift; the lens still
tracks the finger 1:1 and the release is a 140 ms tween. The `haptics` setting
turns every tick off without disabling the gesture.

### Accessibility

Each cell is one `Role.Tab` node with `selected` semantics and the tab's label as
its accessible name. The capsule is 64 dp tall, so every cell clears the 48 dp
touch target. The lens and its decorations are cleared from semantics. TalkBack
activation calls the same `onSelect` as a tap.

### The glass

`ui/FlitGlass.kt` gains the reference's three primitives, adapted to Flit's
palette:

- `BackdropState` holds a `GraphicsLayer` and its root origin.
- `Modifier.recordBackdrop(state)` records the content root into that layer and
  draws it back unchanged. It is attached only when the API can blur and only to
  the page, never to the floating stack or the dock.
- `BackdropBlur(state, shape, tint, radius)` clips to the shape, paints the tint,
  and on API 31+ redraws the recorded layer offset through a `BlurEffect` with
  `TileMode.Clamp`. Below 31 it paints the tint alone.

`GlassSurface` gains an optional `backdrop: BackdropState? = null`. When present
and the API can blur, it draws the blurred layer inside its own clip before the
existing fill, sheen and edge. The existing `chromeFill` remains the tint, so the
look on Android 11 and below is exactly the 0.5.0 glass, and the look above is
the same glass with the page visible through it. The dock passes its backdrop;
the floating strip and update chip may pass the same state later, but this pass
does not change them.

The blur radius is 8 dp. A `GlassTrueBlur` constant in `FlitGlass.kt` turns the
sample off on every device without changing the visual fallback, so a device that
records too expensively has one switch, not a redesign.

### Clearance

`FlitInsets.BarClearance` stays 108 dp. The dock is 64 dp, sits 12 dp above the
inset in the floating stack, and the pages already reserve the rest for the
strip. The gradient above the capsule is transparent at its top, so it does not
need clearance.

## The first run

### When it appears

`HomeViewModel` checks for `filesDir/name` before it starts the engine, using the
same file contract the core already writes (`NameFile::beside`). If the file is
absent, the state says `needsName = true` and the engine is not started. The
screen owns the app until the name is accepted.

A process killed before acceptance leaves no name file, so the screen comes back.
An existing install has a name file, so it never sees the screen. Clearing app
data makes it a new install again, which is correct.

### The screen

One full-height page on the same `FrostField`, with no top bar and no dock:

- A small beacon disc, the same disc as Receive, as the visual anchor.
- `Name this phone` in `displaySmall`.
- `Other devices see this name when they find you. The key is what proves it is
  you.` in `bodyLarge`, secondary ink.
- A glass field with a 48 dp trailing shuffle button (dice glyph). The field is
  prefilled with the core's two-word name. Shuffle asks the core for another and
  replaces the field.
- `You can change this later in Settings.` in `bodySmall`.
- A full-width 56 dp `Start receiving` button pinned above the navigation inset;
  `imePadding` keeps it above the keyboard.

The field accepts 1–32 characters after trimming. Blank shows `Use a name with
1 to 32 characters.` under the field and does not consume the button. The shuffle
button is content-described as `Another name`. The whole page scrolls only if the
keyboard leaves too little room.

No permission is requested, no notification channel is offered, and no update
check runs until the receiver starts. If the engine fails to start, the screen
stays and shows the error above the button; the button becomes `Try again`.

### The name, and the engine

The core already generates the name (`flit_crypto::random_name`) and stores it in
`filesDir/name`. Two small changes expose that to the phone:

- A UniFFI free function `randomName()` returns a fresh two-word name, or a
  `MobileError`.
- `MobileEngine.start` takes an optional first name. When it is present, the
  engine saves that name before it binds; when it is absent, it keeps the
  existing `load_or_create` behaviour. The rest of the start path is unchanged.

`HomeViewModel.start(name: String? = null)` passes the chosen name on the first
run and `null` on every later start. `rename` continues to save through the
engine and restart with `null`. The first run therefore announces exactly one
name, once.

## Material You default

- `Settings.design` and the initial `HomeState.design` default to
  `Design.MATERIAL_YOU`.
- `SettingsJson.read` keeps its current reading: an explicit `default` stays the
  Flit palette, and a stored `material` stays Material You. An old file with no
  palette field reads as Flit, so an upgrade does not repaint a choice someone
  made before the palette existed.
- `FlitTheme` already degrades to the Flit palette below Android 12. The
  Appearance card must show that honestly: when `youAvailable` is false, the
  Flit tile is the selected one even though the stored preference is Material
  You. The copy stays: `Needs Android 12 or later; this phone keeps Flit's
  colours.`
- The Flit tile's title becomes `Flit green` and its detail
  `The same green on every phone, frosted glass.` The Material You tile's detail
  stays `Frosted glass in the wallpaper's colours.`

## What does not change

- The protocol, the mTLS handshake, the fingerprints, the consent sheet, the
  auto-accept policy, the receive folders, the transfer engine and the update
  manifest.
- The desktop application and its Preferences window.
- Receive, Recent, Send, the App tile's locked state, and the eight Settings
  cards.
- The three tabs and their order: Receive, Send, Settings.

## Files

- `apps/android/app/src/main/java/dev/flit/android/ui/FlitDock.kt` — the capsule,
  lens, pointer loop, icon magnification, labels.
- `apps/android/app/src/main/java/dev/flit/android/ui/FlitGlass.kt` — backdrop
  state, recording, blur, and the optional `GlassSurface` backdrop.
- `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt` — record the
  page, replace `BottomBar`, keep the floating stack outside the recording.
- `apps/android/app/src/main/java/dev/flit/android/OnboardingScreen.kt` — the
  first-run page.
- `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt` — the
  `needsName` gate, `randomName`/`start(name)`, and the default palette.
- `apps/android/app/src/main/java/dev/flit/android/Store.kt` — the palette
  default and the Appearance card's effective selection.
- `crates/flit-mobile/src/lib.rs` — `randomName` and the optional first name on
  `start`.
- `apps/android/README.md` — the first-run flow, the bindings regeneration, and
  the new start signature.

## Verification

- `cargo check --workspace --all-targets`.
- Regenerate the UniFFI bindings and rebuild `libflit_mobile.so` for the two
  shipped ABIs, then `:app:assembleRelease`.
- No emulator or device run, and no test suite, unless asked.
