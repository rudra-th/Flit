# Flit 1.0.0 Text-first-class and Media Viewer Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Text arrives as first-class text (no visible `.txt`), with Copy / Share / Save as `.txt` / Delete, and received photos and videos open in polished in-app viewers on Android and desktop with share actions.

**Architecture:** The wire protocol stays unchanged. `flit-server` commits `ItemKind::Text` into hidden JSON receipts under `<root>/.flit/inbox/` instead of installing a visible file, while still returning `verified: true` with the offered name as `saved_as` for sender compatibility. `Received`/`ReceivedItem` and the mobile FFI expose kind, text, sender and time so Android and desktop history merge receipts with ordinary files. Android and desktop add text cards, a text sheet, and in-app image/video viewers; file items and pre-existing `.txt` files remain ordinary files.

**Tech Stack:** Rust 1.90+ workspace (`flit-server`, `flit-core`, `flit-mobile`, Tauri 2 shell), Android Kotlin/Compose (no new media library dependency), React 19/TypeScript desktop frontend.

**Spec:** Accepted 1.0.0 polish scope from the 2026-12-18 design discussion; wire compatibility with `docs/protocol.md` §6.3/§6.6.

## Global Constraints

- v1 wire stays unchanged; older senders/receivers remain compatible. Old receivers may still save text as `.txt`; new receivers never show a `.txt` unless the user explicitly chooses **Save as `.txt`**.
- Existing old `.txt` files in a receive folder remain ordinary files.
- Text is held inline in the manifest (manifest cap 64 MiB): truncate/preview carefully, avoid making additional copies where practical, and never render an unbounded preview line.
- Keep the accepted 0.6.0 visual language: capsule dock, frosted glass, Flit green, Material You default; new views are polished extensions of it.
- No new runtime dependencies unless unavoidable. Android uses platform `BitmapFactory`/`ImageDecoder`, `VideoView`/`MediaPlayer`, `MediaMetadataRetriever`/`ThumbnailUtils`; desktop uses Tauri commands/local URLs.
- `docs/store/` and `docs/verification/` stay untracked. `docs/verification.md` is tracked.
- Do not run emulator/device checks or full test suites locally unless asked; write/update tests with the code, run format, type/build and targeted compile checks. Hardware verification happens on the new build before tagging.
- Do not tag or publish `v1.0.0` until the hardware pass is complete and the user gives the go-ahead.

## Review Focus

1. **Text hidden, sender still verified.** `finish` must still report `verified: true` and a sane `saved_as`; no visible file may be created for a text item. A failed receipt write must not leave a half-valid item or lie to the sender.
2. **Mixed offers.** An offer containing both files and text must produce one receipt per text item, ordinary installed files, accurate `bytes()`, and correct per-item kind/text/sender/time on both surfaces.
3. **No stale `.txt` pollution.** Android bulk copy (`DestinationWriter.writeAll`), bulk delete/Share-all where present, counts, notifications and desktop history paths must exclude text receipts from file operations; deleting a text card deletes its hidden receipt.
4. **Old files stay files.** Existing `.txt` files on disk remain file cards; only new `kind:"text"` arrivals become text cards. Receipts live only under `.flit/inbox/` and are skipped from visible disk scans.
5. **Media viewers never write or leak.** Viewers read the existing received file, keep share read-only/local, handle unsupported/large media with a clear error state, release players/bitmaps on dispose/background, and keep reduced-motion/accessibility behavior.
6. **Backward-compatible history JSON.** Old desktop `history.json` entries without the new fields still deserialize; old `.txt` history rows remain files.

---

### Task 1: Commit text to hidden receipts and expose metadata in `flit-server`

**Files:**
- Modify: `crates/flit-server/src/session.rs`
- Modify: `crates/flit-server/src/lib.rs`
- Tests: `crates/flit-server/src/session.rs` (`text_items_are_written_at_commit` replaced; add mixed offer/retry tests)

**Interfaces:**
- `TextReceipt` (public, serde `Serialize`/`Deserialize`): `version: u8` (1), `name: String`, `text: String`, `sender: Option<String>`, `fingerprint: Option<String>`, `at: u64` (Unix seconds). Stored as JSON at `<root>/.flit/inbox/<random-hex>.json`.
- `ReceivedItem` gains: `id: String` (receipt id for text, `saved_as` for files), `kind: ItemKind`, `text: Option<String>`, `sender: Option<String>`, `at: u64`.
- `Received` unchanged fields; `items` include text and files sorted by `(name, saved_as, id)`.
- `Item` gains internal `sender`, `at`, `receipt` state as needed; `saved_as` for text is the offered `name` (sender compatibility; no visible file), while the hidden receipt path is derived as `.flit/inbox/<receipt>.json`.
- `Sessions::new` creates both `.flit/parts` and `.flit/inbox`.
- Export `TextReceipt` from `flit-server` (and re-export from `flit-core` for `flit-mobile`).

- [x] **Step 1: Write failing tests first (do not run full suite locally)**
  - Replace `text_items_are_written_at_commit` with a test asserting: commit returns `Commit::Verified { saved_as: "clipboard.txt" }`; `root/clipboard.txt` does not exist; exactly one `.json` exists in `root/.flit/inbox`; parsing it yields `TextReceipt { version: 1, name: "clipboard.txt", text, sender, fingerprint, at > 0 }`; `received()` reports one `ItemKind::Text` item with text, sender, `saved_as == "clipboard.txt"`, bytes = UTF-8 length, non-empty id.
  - Add a mixed file+text test: file still installs visibly, text does not, both appear in `received()` with proper kinds, and two text items with the same offered name produce distinct receipt files/ids.
  - Keep/extend a sender-side compatibility assertion that `finish` returns `saved_as` for text.

- [x] **Step 2: Implement hidden receipt commit**
  - Add `TextReceipt`, `receipt_path(root, id)`, a collision-resistant random id helper using existing `getrandom`, a Unix-seconds helper, and `write_text_receipt(root, item, sender, fingerprint, at) -> io::Result<String>` that writes `<id>.tmp` with `create_new`, `write_all`, `sync_all`, then renames to `<id>.json` (cleanup on failure).
  - Add `sender`, `at`, `receipt` to `Item`; populate `sender` from `Session.alias` in `accept`.
  - In `commit`, hash text once (only update hasher when `received == 0` / not yet hashed) and verify digest as today. On verified text, write the receipt, set `done`, `at`, `receipt`, and `saved_as = Some(item.name.clone())`, return `Commit::Verified { saved_as: item.name.clone() }`. Never create `item.part` or call `install` for text.
  - Keep file path unchanged (`install`), setting `at` on success.
  - In `received()`, map all committed items with `kind`, `text` (for text only), `sender`, `at`, `id`; sort reproducibly.
  - In `Sessions::new`, create `.flit/inbox` alongside `.flit/parts`.

- [x] **Step 3: Update `flit-core` re-export/docs and tests**
  - Re-export `TextReceipt` from `crates/flit-core/src/lib.rs` alongside `Received`/`ReceivedItem`.
  - Update `crates/flit-core/tests/engine.rs` test `a_text_send_arrives_as_a_verified_file` (rename to first-class wording): sender still finishes with `saved_as == Some("clipboard.txt")`; receiver root has no `clipboard.txt`; a hidden receipt contains the text. Sender-side `saved_as` compatibility stays asserted.
  - Update any `ReceivedItem` literals/imports across workspace for the new fields.

- [x] **Step 4: Check compile/format**
  - `cargo fmt --all -- --check`
  - `cargo check -p flit-server -p flit-core`

---

### Task 2: Mobile FFI — list hidden text receipts as first-class `ReceivedFile`s

**Files:**
- Modify: `crates/flit-mobile/src/lib.rs`, `crates/flit-mobile/Cargo.toml`
- Regenerate (git-ignored): `apps/android/app/src/main/java/dev/flit/android/ffi/flit_mobile.kt`, `apps/android/app/src/main/jniLibs/*/libflit_mobile.so`
- Generated: `apps/android/app/src/main/java/dev/flit/android/ffi/flit_mobile.kt`

**Interfaces:**
- `ReceivedFile` gains:
  - `kind: String` — `"file"` or `"text"`
  - `text: String` — full inline text for text items, empty for files
  - `sender: String` — receipt sender alias (empty when unknown)
  - `stored_as: String` — path relative to the receive root (`name` for files, `.flit/inbox/<id>.json` for text)
- Existing fields stay: `name`, `bytes`, `modified`, `folder`.
- `list_received(root)` merges visible root entries (kind `"file"`, skipping dot-prefixed names and `.part`) with JSON receipts in `.flit/inbox` (kind `"text"`, `folder = false`, `bytes = text.len()`, `modified = at`, display `name` from receipt, unique `stored_as`). Malformed/unknown receipt files are skipped, never crash. Sort newest first, tie-break by name then `stored_as`.

- [x] **Step 1: Add `serde_json` dependency to `flit-mobile`** (no serde derive needed; use `flit_core::TextReceipt`).
- [x] **Step 2: Extend `ReceivedFile` and `list_received`** as above; add unit-test-style helpers if useful but do not run full suite locally; update any constructors/imports.
- [x] **Step 3: Check compile** (`cargo check -p flit-mobile`).
- [x] **Step 4: Regenerate Kotlin bindings and native libraries** using the documented commands in `apps/android/README.md`/`.github/workflows/ci.yml` (build `flit-mobile` cdylib for device ABI or use documented workflow; keep generated artifacts git-ignored). Verify generated `ReceivedFile` has all fields before touching Kotlin.

---

### Task 3: Android text cards, text sheet, counts, notifications and copy exclusion

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/ReceivedActions.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/RecentPanel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/Dialogs.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/Notices.kt` (only if count copy needs it)

**Interfaces:**
- Identity/key helpers: use `file.storedAs` (not display `name`) as stable row key in `HomeViewModel` refresh, `seenReceived`, removal sets, and copy notices; `name` is the chosen display label, `kind == "text"` marks text cards.
- `resolveReceived(context, storedAs)`/`resolveStored` for deleting a text receipt; text actions never call external open/share on the hidden receipt.
- `HomeViewModel`:
  - `refreshReceived` maps `ReceivedFile` incl. new fields without extra copies; `removeReceived` deletes receipt by `storedAs` for text and removes it from state; previews truncate long text for list cards while keeping full text for the sheet.
  - `DestinationWriter.writeAll` skips `file.folder || file.kind == "text"`.
  - Counts/notices distinguish arrived files and text (e.g. “N items received” or file/text wording; never claim text was saved to a folder).
  - `addText` offered name stays protocol-compatible (`message.txt` label is fine) but UI copy no longer promises a `.txt` file; update `MessageDialog` copy accordingly.
  - Add actions needed by the sheet: `copyText(context, text)`, `shareText(context, text)` (`ACTION_SEND`, type `text/plain`, `EXTRA_TEXT`), `saveText(context, label, text)` (write explicit `.txt` to Downloads/SAF using existing `DestinationWriter`/MediaStore path, with non-colliding `.txt` name), and delete text.

- [x] **Step 1: Update receive/recent UI model** to carry kind/text/sender/at and keys.
- [x] **Step 2: Add first-class text card visuals** in Receive ledger and Recent panel: distinct text icon/glyph, readable 2–3 line preview, sender/time, tap opens text sheet; file rows keep thumbnail/media behavior. Recent counts and empty states include text.
- [x] **Step 3: Add text sheet composable/dialog** (`Dialogs.kt` or new file): selectable full text, header with sender/time, actions **Copy**, **Share**, **Save as `.txt`**, **Delete**; 48 dp targets, TalkBack labels, reduced-motion-safe, scrolling for long text, close/back. Wire from `HomeScreen` state for both Receive and Recent.
- [x] **Step 4: Implement actions** in `ReceivedActions.kt`/`HomeViewModel` and ensure toast/snackbar feedback for copy/share/save/delete. Share uses `text/plain`; Save writes only on explicit tap and reports saved filename; Delete removes hidden receipt and confirms.
- [x] **Step 5: Update notification/count/copy paths**: `Notices.saved`/received handling must not count text as saved files; `DestinationWriter.writeAll` skips text; `seenReceived` keyed by `storedAs`; remove/delete flows remove only the receipt.
- [x] **Step 6: Build/compile check Android** via the project’s documented Gradle compile task (no emulator/device testing); fix Kotlin/Compose errors and generated-binding mismatches.

---

### Task 4: Android in-app image and video viewer plus thumbnails

**Files:**
- New: `apps/android/app/src/main/java/dev/flit/android/screens/MediaViewer.kt` (or split viewer helpers)
- New/Modify: `apps/android/app/src/main/java/dev/flit/android/ReceivedActions.kt` (thumbnail/duration helpers, share/open/save existing files, media metadata)
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt`, `RecentPanel.kt`, `HomeScreen.kt`, `Dialogs.kt` as needed

**Interfaces:**
- Viewer state: list of media `ReceivedFile` items from the current ledger/recent list (images/videos only, files not folders/text), starting index; previous/next swipe or pager; close/back.
- Image: sampled decode by target size (`BitmapFactory.Options.inSampleSize` or `ImageDecoder` API 28+), fit-center, pinch/double-tap zoom and pan when zoomed, reset on page change; loading and decode-error states; recycle/release bitmaps on dispose.
- Video: platform `VideoView`/`MediaPlayer` with play/pause, scrubbing/progress/time display, mute toggle, pause on app background/lifecycle, release on dispose/page change; poster/first frame fallback; error/unsupported state; no autoplay sound.
- Actions row/sheet: **Share** (`FileProvider` + existing share MIME helper), **Open with** (external intent for files), **Save** (existing destination/MediaStore save for files), **Details** (name/type/size/sender/date), **Delete** (existing delete with confirmation, viewer closes or advances to next media).
- List thumbnails: decode small cached/sampled thumbnails for images and video frames (e.g. `ThumbnailUtils.createVideoThumbnail`/`MediaMetadataRetriever`), video duration badge; fallback icon while loading/errors; work off the main thread; no new library dependency.
- Accessibility/reduced motion: content descriptions/TalkBack labels (“Image 2 of 5”, “Play video”, “Pause video”, scrubber content description), 48 dp touch targets, edge-to-edge dark chrome, respect animator scale/reduced-motion by avoiding decorative animation when disabled.

- [x] **Step 1: Add media classification + metadata helpers** (image MIME/extension set, video MIME/extension set, duration formatting, thumbnail loader with safe bounds).
- [x] **Step 2: Wire file rows**: image/video rows show thumbnails + duration badges and on tap open the in-app viewer at that index; non-media files keep external open behavior. Long-press/actions dialog can keep Share/Delete (and Open with), with text excluded.
- [x] **Step 3: Implement image viewer page** with sampled decode, pinch/double-tap zoom/pan, loading/error, dark chrome, actions.
- [x] **Step 4: Implement video viewer page** with play/pause/scrub/time/mute, lifecycle pause/release, error state, actions.
- [x] **Step 5: Implement paging/gestures + actions wiring** (share/open/save/delete/details), notifying HomeViewModel on delete and syncing list state; back handling.
- [x] **Step 6: Compile check Android**; verify no unused imports/API-level issues (minSdk check).

---

### Task 5: Desktop shell — history metadata, receipt backfill, text/media commands

**Files:**
- Modify: `apps/desktop/src-tauri/src/dto.rs`
- Modify: `apps/desktop/src-tauri/src/state.rs`
- Modify: `apps/desktop/src-tauri/src/commands.rs`
- Modify: `apps/desktop/src-tauri/src/notify.rs`
- Modify: `apps/desktop/src-tauri/src/main.rs` (command registration)
- Modify: `apps/desktop/src-tauri/src/events.rs` if needed
- Possibly modify: `apps/desktop/src-tauri/capabilities/default.json` / `tauri.conf.json` only if required (prefer explicit commands instead of asset protocol)

**Interfaces:**
- `HistoryEntry` stays backward compatible (`#[serde(default)]`): add `kind`/`items` metadata for mixed offers without breaking old history rows. Preserve `files` (count of visible files? or items? Keep old fields semantics as file count and existing consumers working), `paths` (visible file paths only), `bytes` (total including text bytes), and add `items: Vec<HistoryItem>` with `{ kind, name, text?, sender?, at, bytes, path? }`. Old rows deserialize with `items` default/derived as file items. Update `record_received` to build per-item metadata (text has no path; files keep saved_as paths), and save only visible file paths in `paths`.
- `backfill_received`: still walks disk skipping `.flit`; additionally read `.flit/inbox/*.json` `TextReceipt`s and add text history entries/items when not already present (dedupe by receipt id), newest-first ordering preserved. Clearing history leaves files/receipts untouched as today; decide/implement re-backfill consistently.
- Commands:
  - `read_received_media(path: String) -> Result<MediaPayload, String>` or command returning bytes/data URL for local viewer (prefer reading via validated path relative to engine root; cap/stream sensibly; reject traversal/outside root). Same helper can support thumbnails; images/videos load from returned data URL/blob URL in webview (CSP currently null; avoid adding assetProtocol if a command suffices).
  - `delete_received_item(root-relative path or kind/id)` for deleting text receipts and optionally files from viewer/history; at minimum text card Delete removes the receipt and history entry, media viewer Delete removes file + history entry. Keep operations safe against traversal and only inside active receive root.
  - `save_text_file(label, text)` explicit Save as `.txt` via dialog save path (or existing dialog/save infrastructure); ensure no automatic writes.
  - Reuse existing `open_path`/`reveal_path`/browser share commands where possible; add `share_path`/local share support for history viewer if existing share is from send flow only (inspect and wire to existing `BrowserShare` rather than building a second server).
  - `commands_new`/history/engine notifications: `notify::received` and `landing` wording must not claim text was saved as a file in the folder; mixed receive shows both; text-only notification points to History/text. Update count helpers.
- Tauri `EngineEvent::Received` payload: include new metadata fields as needed; keep frontend types in lockstep.

- [x] **Step 1: Extend DTOs (`HistoryEntry`/new `HistoryItem`) with serde defaults and update `record_received`/backfill/receive event mapping** to carry kind/text/sender/time; tests/fixtures updated in Rust.
- [x] **Step 2: Update notifications/count copy** for text vs file arrivals and mixed offers.
- [x] **Step 3: Add safe desktop commands** for reading local media (validated to engine receive root, size guard), saving text explicitly, deleting received item/receipt, and sharing a received file via existing browser-share mechanism if not already exposed; register in `main.rs`.
- [x] **Step 4: Compile check (`cargo check` for desktop crate); fixes for serde aliases/defaults.**

---

### Task 6: Desktop frontend — text cards, text sheet, media viewer, demo data

**Files:**
- Modify: `apps/desktop/src/lib/types.ts`
- Modify: `apps/desktop/src/lib/bridge.ts`
- Modify: `apps/desktop/src/lib/demo.ts`
- Modify: `apps/desktop/src/App.tsx`
- Modify: `apps/desktop/src/views/HistoryView.tsx`
- Modify: `apps/desktop/src/components/HistoryRow.tsx`
- New: `apps/desktop/src/components/TextViewer.tsx` (text sheet)
- New: `apps/desktop/src/components/MediaViewer.tsx` (image/video viewer)
- Modify: desktop CSS/styles for light/dark themes, reduced motion, focus rings

**Interfaces:**
- TS `HistoryEntry` mirrors Rust DTO; add `items?: HistoryItem[]` (with defaults/normalization for old data), optional `kind`/`text` convenience only if needed. `bridge.ts` adds `readReceivedMedia`, `saveTextFile`, `deleteReceivedItem`, media share if added; use typed invoke wrappers.
- History list: text entries render as distinct text cards (icon/preview truncation, sender/time), file entries gain thumbnails + video duration badge where feasible (can use media command/data URL or lightweight local loading; keep list performance).
- Text sheet (`TextViewer`): selectable full text, header sender/time, buttons **Copy**, **Share** (via web share/clipboard/desktop equivalent; on desktop provide copy + save + delete + share path consistent with available Tauri commands), **Save as `.txt`**, **Delete**; Escape/backdrop closes; focus trap/return.
- Media viewer (`MediaViewer`): opened by clicking an image/video file in History; previous/next navigation, image zoom (buttons/wheel/double-click), video play/pause/seek/time/mute, loading/error states, actions Share in browser (existing local share), Show in folder, Open in default app, Close; pause video/cleanup on close or navigate; keyboard navigation + Escape; reduced motion.
- `App.tsx`: `addText` keeps protocol label default (`message.txt`) but UI copy updates (Message composer/dialog) to stop promising a visible `.txt`; open handlers route text cards to text sheet and media to viewer; after delete refresh history/list; demo routes include text + media history entries with no real files.
- `demo.ts`: seed text and media rows (including mixed receive) for visual QA; keep old demo history shape working.
- Styling: match desktop ground/accent (`#0b6b4f`), frosted panels, accessible focus/contrast, both light/dark themes, 1040×760 and 1440×900.

- [x] **Step 1: Update types/bridge/demo fixtures** with new history metadata, text/media demo entries, and command wrappers.
- [x] **Step 2: Render text cards in History list** and wire opening text sheet; update row action menu so text does not offer file-only actions (“Show in folder”/external open) but offers text actions.
- [x] **Step 3: Implement `TextViewer`** with copy/share/save/delete and accessible modal behavior.
- [x] **Step 4: Implement `MediaViewer`** with image zoom, video controls, navigation, loading/error, share/reveal/open/delete, lifecycle cleanup.
- [x] **Step 5: Wire App/HistoryView state** (viewer stack, deleting, save/share feedback, refresh) and update Message dialog/composer copy.
- [x] **Step 6: Add list thumbnails/duration badges** for media with graceful fallback and virtualization/perf awareness.
- [x] **Step 7: Typecheck/build desktop** (`npm run build` or documented typecheck) and fix issues; visually sanity-check via dev server only if needed and no full test suites.

---

### Task 7: Protocol docs, copy sweep, and integration verification

**Files:**
- Modify: `docs/protocol.md` (§6.3 text behavior, §6.6 note on text `saved_as`, §6.9 still explicitly unimplemented)
- Modify: any README/UI copy still promising `message.txt`/visible `.txt` on receive (search repo)
- Verify: no untracked changes outside intended files (`docs/store/`, `docs/verification/` stay untracked)

- [x] **Step 1: Update `docs/protocol.md`** to state: text items are validated at prepare and verified at finish; a new receiver keeps verified text in hidden local inbox storage (`.flit/inbox/`) as first-class text rather than creating a visible file; finish still returns `verified: true` and `saved_as` (the offered name) for sender compatibility; old receivers may still materialize `.txt`; `/api/v1/text` remains unimplemented.
- [x] **Step 2: Search for `message.txt`, `.txt`, “saved to” copy** across Android, desktop, CLI, site docs; update UI wording so text arrivals are described honestly. Keep wire label defaults unchanged.
- [x] **Step 3: Run final format/build/type checks for touched crates/apps** (no local device/full test suite). Review diff for: no visible text file writes, no accidental `.flit` visibility, mixed-offer correctness, path traversal safety, copy exclusion, old history compatibility, resource cleanup in viewers.
- [x] **Step 4: Commit and push** implementation on `main` (do not tag). Report what changed and hand back for hardware pass on the new build; hardware pass must include text-card/text-sheet and media-viewer checks on phone and desktop before tag.
