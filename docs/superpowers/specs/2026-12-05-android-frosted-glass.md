# The phone, in glass

Status: proposed, waiting on approval.

## What is wrong now

The phone is painted in paper and ink. That was a deliberate idea, and on
desktop it works, because a desktop window is a page you sit in front of. On a
phone it fails for one concrete reason: the palette has three whites and a
black block, and the screen alternates between them.

- The page is `#F7F6F2` (warm cream).
- Cards are `#FFFFFF` (pure white).
- Raised chips are `#EFECE6`.
- A selected device row is filled with `#14161A` (near black), and white text
  is put on it.
- The whole transfer panel is the same near-black slab.

So the eye is asked to read a white card on a cream page, and then a black card
on the same page, in the same column. Nothing is wrong with the type, the
spacing or the copy. The material is wrong: hierarchy is carried by inverting
value, which is the cheapest way to show emphasis and the reason it reads like a
printed form rather than an object.

The second problem is motion. Today the only animation is a colour tween on
selection, and a linear fill on progress. There is no press response, no
material arrival, no choreography. A screen can be pretty and still feel dead.

## The direction

**Frosted porcelain.** One soft ground with a barely-there colour field behind
it. Every panel is a thin sheet of glass floating a few millimetres above that
field. Hierarchy comes from elevation, opacity and type weight — never from
inverting to black.

Light mode is porcelain: calm, cool-neutral, quiet. Dark mode borrows the best
of the dusk direction: a deep ground with the accent allowed to glow through
the glass. It is one design in two exposures, not two designs.

### Rules that decide the hundred small things

1. **Never invert.** No large near-black fill in light mode and no large white
   fill in dark mode. Emphasis is an accent wash or an elevation step.
2. **One material, three thicknesses.** Chrome, panel, sheet. A panel never
   contains another glass panel; inner rows use a tint.
3. **Depth is light, not borders.** A bright top edge, a soft ground shadow, a
   low-contrast hairline. No 1 dp boxes drawn around every group.
4. **Colour is borrowed from behind.** Translucency over a soft field is the
   entire illusion; there is no blur of live content underneath.
5. **Springs, not durations,** for anything a finger can touch.
6. **Restraint.** No parallax, no drifting background, no confetti. "Many
   animations" here means every touch answers immediately and every material
   arrives physically — not that things move on their own.

## Palette

### Light

| Token | Value | Use |
|---|---|---|
| ground | `#F2F3F5` | page, cool neutral |
| bloom accent | `#0B6B4F` @ 9% | field, top-left |
| bloom warm | `#C9A227` @ 5% | field, bottom-right |
| bloom cool | `#4C7DFF` @ 5% | field, mid-right |
| glass fill | white @ 68% | panels |
| glass edge | white @ 70% top, black @ 5% bottom | 0.8 dp |
| ink | `#14161A` | primary text |
| ink2 | `#4A5158` | secondary |
| ink3 | `#646C76` | tertiary, group headers (5:1 on glass) |
| accent | `#0B6B4F` | the one actionable colour |
| accent wash | `#0B6B4F` @ 10% | selection, chips, progress track |
| danger | `#B3261E` | failure only |
| shadow | black @ 9%, blur 30, y 10 | panels |

### Dark

| Token | Value | Use |
|---|---|---|
| ground | `#0C0E11` | page |
| bloom accent | `#46CEA3` @ 12% | field |
| bloom cool | `#4C7DFF` @ 8% | field |
| glass fill | white @ 6% | panels |
| glass edge | white @ 10% | 0.8 dp |
| ink | `#EDF0F3` | primary |
| ink2 | `#A5AEB7` | secondary |
| ink3 | `#97A1AC` | tertiary |
| accent | `#46CEA3` | actionable |
| accent wash | `#46CEA3` @ 16% | selection, progress |

`Design.MATERIAL_YOU` keeps working: the wallpaper's `primary` replaces the
accent, and the two bloom colours are derived from `primaryContainer` and
`tertiary` at the same alphas. The glass rules do not change; only the tint
does. The setting's copy changes from "Paper and ink, the same on every phone"
to "Frosted glass in the wallpaper's colours."

### Contrast

The blooms never sit behind a text column: each screen positions the field so
the main reading area is the plainest part of the ground. The glass fill is
opaque enough that worst-case text contrast stays at or above 4.5:1 for body
and 3:1 for large text, measured against the brightest point of the field. If a
measured pair fails, the fill alpha goes up before the bloom alpha goes down.

## Type

The system sans stays. Hierarchy is weight, size and tracking, as now, with the
scale retuned for a roomier surface:

| Role | Size / line | Tracking | Weight |
|---|---|---|---|
| display (large title) | 30 / 36 | −0.6 | semibold |
| title (card headline) | 22 / 28 | −0.4 | semibold |
| headline (sheet title) | 17 / 24 | −0.2 | semibold |
| body | 15 / 22 | 0 | regular |
| footnote (detail) | 13 / 18 | +0.1 | regular |
| label (group header, button) | 12.5 / 16 | +0.3 | medium |
| micro (counts, timestamps) | 11 / 14 | +0.4 | medium |

Group headers are sentence case in `ink3`, not uppercase. Numbers that change
(size, percentage, count) use tabular figures so they do not jitter.

## Shape and material

- Radii: 28 dp cards and sheets' cards, 22 dp rows and pills, 34 dp sheet top,
  full capsule for buttons and the tab bar.
- `GlassSurface(thickness)` draws, in order: fill (base alpha by thickness), a
  vertical white overlay from 10% at the top to 3% at the bottom (2% to 0 in
  dark), a 0.8 dp edge whose top is brighter than its bottom, a clip, and a
  shadow with a low-alpha spot colour.
- Thicknesses:

| Thickness | Fill light / dark | Shadow | Used by |
|---|---|---|---|
| chrome | 55% / 8% | blur 24, y 8 | top bar, tab bar |
| panel | 68% / 6% | blur 30, y 10 | cards, rows, transfer |
| sheet | 88% / 12% | blur 40, y −8 | bottom sheets |

- Never a glass card inside a glass card. Nested content sits on a flat tint of
  the parent (`ink` at 3%, or `accentWash`), which reads as a well in the
  material rather than a second sheet.

### The field

`FrostField` fills the ground and draws three large radial gradients in a
`drawBehind` with no state reads: accent at the top-left, cool at mid-right,
warm at the bottom. Radii are 90–140% of the screen width, so the falloff is too
slow to read as circles. On API 31+ it adds a 60 dp `blur` to the field only;
the gradients are already soft, so the blur is an enhancement, not the
mechanism. The field never animates.

## Screens

The flows, features and copy do not change. This is a new skin and a new
motion language over the same app.

### Header and large title

The screen opens with "Flit" as a 30 dp large title over the field, with the
identity chip and the look-again button at the right on a chrome-height row.
As the list scrolls, the title shrinks to 17 dp and the chrome fill fades from
transparent to chrome, driven by the list's first-visible offset (0→1 over
48 dp). The status bar area is part of the field; icons follow light/dark.

### Receive

- Identity card: glass panel, 96 dp avatar ringed with an accent-wash halo,
  the name as a title, "This device" as a label above it, and the fingerprint
  shortened to the first and last four groups in a footnote.
- Discovery: a pill, not a row: accent dot + "Discoverable as <name>" when
  listening, `ink3` dot + "Discovery is off" when not, with the existing
  explanatory sentence underneath in a footnote.
- Received ledger: grouped by day, sticky day headers in a chrome strip that
  fades in as it pins. Rows are 56 dp: file-type glyph in a 40 dp tinted well,
  name, then "size · time" in `ink3`. Long-press keeps its actions sheet.

### Send

- Peers: glass rows, 64 dp, monogram, name, and a status line ("Ready",
  "Waiting for you to accept"), with a 26 dp selection mark at the trailing
  edge. The mark springs from a hollow ring to a filled accent circle with a
  drawn check when selected. Tapping anywhere on the row toggles it, and the
  card lifts 1 dp while pressed.
- Payload tray: a floating glass dock that rises above the tab bar when
  anything is staged. Header: "N items · total". Rows enter with a 40 ms
  stagger. Remove buttons are quiet `ink3` glyphs in 44 dp targets. The send
  button is a full-width accent capsule, 52 dp, with a press scale and a
  haptic commit.
- Transfer card: glass panel, no inversion. Headline in `headline`, detail in
  footnote, and an 8 dp progress track: `accentWash` track, accent fill, a
  moving highlight clipped to the filled portion only while streaming.
  Percentage in tabular figures at the trailing edge. Cancel and Done are
  quiet text buttons. On completion the headline crossfades to "Sent", a check
  draws itself, and a single soft halo fades once — no looping celebration.
- Empty state: the radar glyph breathes at 0.4 Hz while discovering, stops
  when the list is non-empty or motion is reduced.

### Share

Same panel language. The URL sits in a monospaced-feeling tabular row on an
accent wash, with Copy and Stop as a capsule and a text button.

### Settings sheet

A sheet with a drag handle and 34 dp top corners, rising with a spring.
Sections are group headers plus inset cards, the recurring iOS pattern. Switches
use the accent. The Design choice becomes two glass tiles side by side rather
than two list rows, each showing a thumbnail of its palette.

### The consent sheet

This is the one screen that must feel like a decision, so it gets the most
care: a sheet that slides up and settles, the sender's monogram and name, "wants
to send you N items", up to four items with sizes, the total, then a full-width
Accept capsule above a quiet Decline. The 30-second window is a thin accent
line across the top of the sheet that shrinks — no ticking number. "Always
accept from this device" is the labelled checkbox row. The sheet cannot be
dismissed by dragging: consent is a choice, not a swipe.

### Tab bar

A floating glass capsule, 64 dp tall, inset 20 dp from each side and 12 dp
above the navigation bar, with the content scrolling underneath it. Two items;
the selected one sits on an accent-wash pill that springs between the two
positions, with the glyph and label tinting to accent. Content lists gain
bottom padding equal to the bar height plus its inset, so nothing hides.

### Dialogs

Glass, 28 dp, scale 0.97→1 with a fade, 200 ms. Scrim at 32%. Same focus trap
and Escape behaviour as the desktop.

## Motion

Springs throughout, because a spring can be interrupted and a tween cannot.
Values are Compose `spring(dampingRatio, stiffness)`.

| Token | Value | Used by |
|---|---|---|
| `snappy` | 1.0 / 500 | press release, toggle, switch |
| `settle` | 1.0 / 320 | layout changes, card resize |
| `sheet` | 0.85 / 380 | sheets and the payload dock (a little bounce, because they are thrown from an edge) |
| `pill` | 0.78 / 550 | tab indicator, selection mark |
| `fade` | tween 180, FastOutSlowIn | colour and opacity |
| `progress` | tween 360, LinearOutSlowIn | progress fraction |
| `draw` | tween 260 | check path |

The rules:

- **Press is on pointer-down.** Every tappable surface scales to 0.975 via its
  `interactionSource`, and springs back on release. No surface waits for the
  tap to finish.
- **Entrances happen once.** First composition of a tab, or the first time a
  sheet opens — never on recomposition. Items rise 12 dp and fade with a 40 ms
  stagger, capped at six items so a long list does not become a waterfall.
- **Tab changes are directional.** Outgoing fades 120 ms; incoming fades and
  slides 8 dp from the direction of travel. The pill springs independently, so
  the two motions overlap instead of queueing.
- **Progress is smooth and honest.** The fraction is animated but never
  invented; the sheen only exists while the phase is `streaming`.
- **Completion is a moment, not a loop.** Check draws 260 ms after 120 ms,
  halo fades 320 ms once, one `Confirm` haptic.
- **Sheets carry velocity.** Dragging tracks the finger 1:1, resists past the
  top edge with a rubber band, and hands its velocity to the spring on release.
  The scrim fades with the sheet's progress, not on a separate timer.
- **Nothing runs longer than 400 ms** except the discovering radar and the
  consent countdown, both of which are states rather than transitions.

Haptics, only four: selection toggle, accept, send, and failure. Nothing on
scroll, hover-equivalents or tab change — over-feedback trains people to ignore
all of it.

### Reduced motion

One `rememberReduceMotion()` reads `ANIMATOR_DURATION_SCALE`; when it is 0,
every spring collapses to an instant change, slides become fades, the sheen and
the radar stop, and the consent line still shrinks because it carries
information. High-contrast text (`HIGH_TEXT_CONTRAST_ENABLED`) raises glass fill
to 92% and adds a 1 dp outline, so the material degrades instead of disappearing.

## What changes in the code

- **New** `apps/android/app/src/main/java/dev/flit/android/FlitGlass.kt`:
  `FlitSpring`, `FrostField`, `GlassSurface`, `PressScale`, `SheenBar`,
  `SelectionMark`, `FlitHaptics`, `rememberReduceMotion`.
- **`FlitTheme.kt`**: the two palettes, the retuned type scale, shape tokens,
  and dynamic-colour mapping for the glass.
- **`HomeScreen.kt`**: surfaces swapped, header gains scroll behaviour, tab bar
  becomes the floating capsule, `TransferPanel` stops inverting, peer rows and
  settings rows move to the new material. No flow, state, protocol or event
  changes.
- **`MainActivity.kt`**: only if the system bar icon appearance needs pinning to
  the theme; edge-to-edge is already on.

## Deliberately not doing

- No new dependency. Real backdrop blur would mean Haze or a hand-rolled layer
  capture; the field-plus-translucency approach gets the look with static
  gradients, no per-frame blur and no version floor.
- No custom font, no animated background, no confetti, no illustration.
- No screen rearrangement, no copy changes beyond the Design setting.
- No desktop changes.

## Acceptance

- No full-bleed dark fill in light mode and no pure-white panel in either mode;
  grep for the old constants returns nothing in `HomeScreen.kt`.
- Every tappable surface has a press response, and every sheet and dock arrives
  on a spring.
- Text contrast measured at three points over the field: body ≥ 4.5:1, large
  ≥ 3:1.
- Reduced motion removes movement and keeps comprehension.
- `lintDebug` reports 0 errors, `testDebugUnitTest` passes, `assembleDebug`
  builds, and the existing TalkBack semantics from the accessibility pass still
  appear in the tree.
- A 60 fps screen recording of a real send on the phone shows no dropped frames
  in a tab switch, a sheet, or a transfer.

## Risks

- **Legibility over glass.** Mitigated by fill alpha and bloom placement; if a
  screen still reads poorly, the fill goes up before the colour goes down.
- **Floating tab bar insets.** Every scrolled list needs new bottom padding or
  the last row hides; this is the most likely regression and gets checked on
  each tab.
- **Shadows on rounded clips.** Compose clips shadows when `clip` is applied
  first; draw the shadow before the clip or with `clip = false`.
- **Dark mode is a second design.** It is specified above rather than derived,
  so it needs its own look before shipping, not a colour inversion.
