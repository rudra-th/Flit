# The Flit landing page

One static page, two hand-written source files, two self-hosted typefaces, and
no third-party request of any kind. It exists to explain Flit honestly and to
point at the first build anyone can run.

```
site/
  index.html          the page: hero, three exchanges, figure, five bands, questions, get, board
  src/site.css        the app's tokens, the fragments, the layout, the motion
  src/main.js         the hero scene, the figure, the switches, the entrances, the clock
  public/fonts/       Poppins 500/600, Open Sans 400/600 + their licences
  public/favicon.svg  the two-chevron mark on jade
```

## Run it

```sh
npm install
npm run dev      # http://localhost:1421
npm run build    # writes dist/
npm run preview  # serves dist/ on 1421
```

`dist/` is what ships: ~31 kB of HTML, ~26 kB of CSS, ~5 kB of JS, plus four
woff2 files. No client framework, no router, no analytics, no cookie.

## Live

The built page is published at **https://rudra-th.github.io/Flit/** (GitHub
Pages, `gh-pages` branch). `vite.config.js` sets `base: "/Flit/"` for the
project page; change it back to `"/"` if the site moves to a root domain.

```sh
npm run build
# publish site/dist to the gh-pages branch (built with base "/Flit/")
```

`getflit.surge.sh` remains an old mirror. Surge serves its own
`Disallow: /` robots.txt on all `*.surge.sh` subdomains, so search engines
cannot index the Surge copy; the GitHub Pages URL is the canonical homepage.

The release job can also publish to Surge as its last step - built from the tagged commit,
after the assets exist, with a check that the page names the version being
released — but only when `SURGE_LOGIN` and `SURGE_TOKEN` are configured as
repository secrets. They deliberately are not: the Surge account belongs to a
person, not to the repository. Without them the step prints which command
publishes the page and leaves the run green, because a release that already
shipped its assets should not turn red over a landing page. So publishing after
a release is a person running the two commands above.

`flit.surge.sh` itself belongs to another Surge account, so the page lives on
`getflit.surge.sh`. Surge writes `dist/CNAME`; `dist/` is ignored.

## What drives it

The page follows a direction sheet drawn with the `design-taste-frontend`
skill, saved at `.taste-skill/direction.json`:

| | |
| --- | --- |
| Seed | 1764418230 |
| Direction | The product performs |
| Hero | Sentence split by a frame |
| Type & colour | kept from the brand (the app's own tokens) |
| Sections | how it works (call and response column) → stats (figure set by a slider) → features (sentences with switches) → questions (accordion of filled tiles) → footer (a board of tiles) |
| Motion | Pinned story |

The idea the page has to land: **the interface is the picture, and the page is
a performance of it.** So the hero sentence is split by a working fragment of
the app, the "three moves" are written as calls (what you do) and responses
(what the app answers with), and the five promises are switches you can throw.

### The live parts

- **The hero scene** — one performance driven by one scroll number. A cover
  line ("Two devices, one room.") holds the first screen; scrolling fades it and
  brings "Send a folder / across the room." in from the two edges, opens a
  window between the halves, then runs four fragments (Nearby, the question,
  Transfers, Recent) through it, holding each state for a beat before the next.
  It scrubs backwards as willingly as forwards; nothing captures the wheel.
  Decoration only, and the fragments are drawn in DOM, not screenshots.
- **The phone hero** — the same beats in one column: the cover, the two halves
  of the sentence stacked and sliding in from the sides, then the window opening
  under them and holding the same three states. A phone gets 320 svh of scene
  instead of the desk's 380, and the sentence keeps one `<h1>` box (so its line
  breaks and its accessible name survive) rather than being split around the
  frame.
- **Three moves** — on a wide screen the section holds still for 220 svh while
  each column's answer arrives in turn, its bars and the shared rail filling
  with it. Stacked, the pin is dropped and each column scrubs on its own as it
  reaches the reader. Both are scroll-*driven*: stop anywhere and the scene
  stops with you.
- **The figure** — a real slider from 1 to 100 GiB. Seconds = size × 1024 ÷ 105,
  the measured 100 GiB loopback rate from `docs/benchmarks.md`, and the page
  says the formula next to the number.
- **The five switches** — on shows the mechanism that keeps the promise. Two are
  on at load (bands 1 and 4) so the section arrives with its colour field
  visible. They are `<button role="switch">` with `aria-checked`, not checkboxes.
- **The questions** — `<details>` tiles, exclusive while the browser supports
  `name`, first one open.
- **The clock** — the visitor's own local time and `Intl` time zone.
- **Entrances** — parts of each section arrive from just below as they enter the
  viewport, capped at a 240 ms stagger. With no script, or with reduced motion,
  the page is simply the finished page.

## Redraws, and why

Each of these departs from the direction sheet or from the app, and each has a
reason:

1. **Photographs → interface fragments.** The sheet offers an "Architecture"
   photo set as atmosphere. Redrawn: this product's pictures are its own
   interface, and a stock photograph would break both the zero-third-party rule
   and the nothing-invented rule. The four fragments carry the picture count.
2. **The identity badge → nothing, except in the question.** The app shows a
   device's two-word name and the fingerprint it pins; the fragments show the
   name, because a fingerprint clipped into a badge would look like a claim the
   page cannot verify. The one fragment that does print a key is the consent
   question, and it prints it exactly where the app prints it: under "Always
   accept from this device", because that box is the whole point of the
   fragment. The FAQ says where the full fingerprint lives.
3. **Monospace addresses → the text face with tabular figures.** The app sets
   `192.168.1.31` and `89 MB/s` in a mono face; on a marketing page mono outside
   `<code>` is a gate failure. Two faces only: Poppins for display, Open Sans for
   everything else, `font-variant-numeric: tabular-nums` so rates align.
4. **The phone keeps one sentence box, above the window.** The blueprint wants
   the strip between the halves of an `<h1>` at every width. On a phone that
   would break the heading's box, its line breaks and its accessible name, so
   the two halves stack above the frame as one `<h1>` and slide in from the
   sides while the frame opens below them. Between 861 and 1040 px the scene
   drops altogether (the sentence is simply read beside the frames), and a short
   landscape phone keeps that static version too.
5. **The bands are a value ladder, not five colours.** Off is the page ground and
   `--ink-2`. On fills with one step of the accent's own scale (five steps, one
   hue), with the mechanism text appearing under the sentence.
6. **The city/time tile became the visitor's local time.** There is no office to
   print, and inventing one would be a lie. The tile shows the reader's own clock
   and zone instead.
7. **The contact tile is a link to GitHub issues.** No address exists to print;
   `github.com/rudra-th/Flit/issues` is real and reaches a human.
8. **The end of the funnel sells a preview and says what is wrong with it.** A
   store listing does not exist yet, so the page offers the 0.4.0 GitHub release
   with its three assets and one sentence about the unsigned installer and the
   signed APK. A disabled download button or a
   waitlist would be furniture; the page states the position and links the
   source, the checksums and the build itself.
9. **The licence line is `MIT OR Apache-2.0`, not GPL.** The repository is dual
   licensed (`LICENSE-MIT`, `LICENSE-APACHE`); the page says what the repository
   says.
10. **Speed numbers are only the measured ones.** 105 MiB/s for a 100 GiB send
    over loopback, 139 MiB/s for 1 GiB, 15.6 MiB peak RSS in
    `docs/benchmarks.md`. A gigabit cable tops out near 118 MiB/s, so the page
    frames the network as the limit rather than the engine.
11. **The open question is a deeper jade.** White on the button's `#0e7a5c` is
    5.3:1; the open tile takes `#0a6350`, so its answer clears 7:1 without adding
    a hue. It also keeps the filled tile distinct from the page's buttons.
12. **The speed figure is one panel, not an open field.** The blueprint puts the
    control under the question on the page ground. Here question, control (top
    right) and figure (bottom left) share one white panel, so the section reads
    as one instrument: set a size, watch the figure answer. The slider fills its
    track up to the thumb, so the size is legible from the track alone.

## Copy deck

- Hero: *Send a folder across the room.* — "No account, no cable, no cloud. Flit
  finds the other device on your network, pins its key, and pushes the files
  straight across."
- Three moves: *First, drop what you want to move.* / *Then choose the screen in
  front of you.* / *Last, it lands under its real name.*
- The figure: *How big is the file?* — "Size ÷ 105 MiB/s, the rate measured on a
  100 GiB send over loopback. A gigabit cable tops out near 118 MiB/s; Wi-Fi is
  usually a fraction of it." The slider runs 1–100 GiB; the label reads the
  value in GiB.
- Five promises: *What it never does* — never asks for an account · never gives a
  broken file its name · never trusts a key it has not pinned · never repeats what
  already arrived · never needs the internet.
- Questions: eleven, from "Do I need an account?" to "Is it free?", including the
  three the app now answers: the consent question ("Does it just take whatever
  arrives?"), the browser share ("What if the other computer can't install
  anything?"), and the transfer itself ("Can I see it moving on both devices?").
- End: *Download the 0.4.0 preview.* — "Flit is a preview and feature-complete
  for v1… The Windows installer is unsigned, so Windows will warn before it runs;
  the Android APK is signed with Flit's own release key and sideloads."

Demo data used in the fragments (the same batch throughout): Studio PC /
Rhea — Pixel 9 / Attic NAS, "Q3 handover" 15 files · 186.4 MB, 89 MB/s, 2.1 s,
transfer header "2 running · 113 MB/s" (89 + 24). The question names "copper
fox" sending one file, `Q3 handover/floorplan.pdf`, 2.4 MB — small enough that
the whole question fits the same window as the other three fragments — with the
key `3f9a1c74b8` under the remember box, which is the key the demo device list
gives copper fox.

## The gate

Run before committing, against the production build:

```sh
npm run build
npm run preview -- --port 1422 &
node ~/.agents/skills/design-taste-frontend/scripts/inspect.mjs \
  http://localhost:1422/ --out .taste-skill/inspect-final \
  --widths 1440,768,390 --film
```

`--film` photographs the scroll a third of a screen at a time with real wheel
input, so the hero and the pinned "Three moves" are judged on their in-between
states, not just their rest states.

Current result: **0 FAIL, 5 WARN**.

| Warning | Why it stands |
| --- | --- |
| `palette-cream` | `#f6f5f2` is the app's own ground token, not a decorative cream; the palette is kept from the brand by direction. |
| `size-count` | 16 sizes because the interface fragments are true to the app's UI scale (12–14 px) while the page runs on a five-step display scale. |
| `no-real-pictures` | Photographs are the one thing this page may not have: the subject's world is the interface, the rule is no stock, and nothing may load from a third party. The four fragments are the pictures, drawn in DOM from the app's own tokens. |
| `no-footage` | No clip fits and none may be licensed: the subject's world is the interface, and the fragments are drawn in DOM. |
| `long-pin` | The hero sentence and the "Three moves" heading each hold for four screens, but every screen changes what is under them: the cover hands to the sentence, the window opens, four states pass through, then three columns answer in turn. That is the rule's own remedy, not a defence. |

## House rules this page obeys

- One accent (`#0e7a5c`), one ground, three radii (16 / 11 / 999), no shadows,
  no gradients, no glass, no mono outside `<code>`, no emoji in text.
- Nothing invented: no testimonials, no logos, no press, no user counts, no
  download that does not exist, no email address, no city.
- Every claim traceable to the repository: the protocol, the resume behaviour,
  the pinning rule, the licences, the benchmark numbers, the release assets and
  their checksums.
