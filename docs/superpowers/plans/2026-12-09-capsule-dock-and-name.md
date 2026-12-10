# The capsule dock and the first name - Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development
> (recommended) or superpowers:executing-plans to implement this plan task-by-task.
> Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the phone's hold-and-slide bar with the reference's floating glass
capsule and its touch-down lens, add a first-run screen that names the phone before the
receiver starts, and make Material You the default palette for a new install.

**Architecture:** The dock moves out of `HomeScreen.kt` into `ui/FlitDock.kt` as a
self-contained composable with its own pointer loop and lens. `ui/FlitGlass.kt` gains the
three backdrop primitives (`BackdropState`, `recordBackdrop`, `BackdropBlur`) and
`GlassSurface` learns to draw a live backdrop; `HomeScreen` records only the page and
keeps the floating stack outside the recording. The first run is a gate in
`HomeViewModel`: if `filesDir/name` does not exist it publishes `needsName` and returns
before binding; `OnboardingScreen` collects the name and calls `start(name)`. The Rust
core exposes one free function for a fresh name and accepts an optional first name on
`start`. The palette default changes in two constructors; the JSON reader keeps its
existing migration rule.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2026.06.01), Material 3, JUnit 4; Rust,
UniFFI, `cargo ndk`. No new dependency.

**Spec:** `docs/superpowers/specs/2026-12-09-capsule-dock-and-name.md` (accepted
9 December 2026).

## Global Constraints

- Phone only. No protocol, engine, consent, trust, transfer or desktop change.
- `minSdk` 26, `compileSdk` 36. Real blur exists on API 31+; below 31 the existing tint
  is the finished look. `GlassTrueBlur` is the one switch that turns the sample off
  everywhere.
- No new dependency, icon library, permission or settings row.
- English only. Never name the reference app.
- Every haptic goes through `FlitHaptics`; every animation reads `rememberReduceMotion()`.
- TalkBack keeps three `Role.Tab` nodes with selected state and the tab label as the
  accessible name. A tap is never consumed by the dock's pointer loop.
- Commits go directly on `main`, explicit paths only; `docs/store/` and
  `docs/verification/` stay untracked. Commit messages are long prose written to a file
  and passed with `git commit -F`; no bullets, no `Co-Authored-By`.
- Do not run an emulator, a device check or a test suite unless asked. Build with
  `assembleRelease` and `cargo check`, which is how this pass is verified.
- Version: this pass does not publish. `versionCode` moves to 8 and `versionName` to
  `0.6.0` only in the release commit, not here.

## Review Focus

1. **The dock steals a tap.** The pointer loop reads in the Initial pass but consumes
   only after horizontal touch slop; a tap still reaches the cell's `clickable`. Pinned
   by Task 4's ordering.
2. **Two objects move.** No bar scale, no separate lifted lens. The lens is a layer
   inside the capsule. Pinned by Task 4's geometry.
3. **The blur paints the wrong pixels.** The page is recorded once at its root; the dock
   is outside the recording. Origins are root coordinates. Pinned by Task 3 and Task 5.
4. **The first run never ends or always returns.** The gate is one file check before
   binding; the name is saved by the engine's start path, and success clears the gate.
   A failed start leaves the gate up with an error. Pinned by Task 6.
5. **The palette repaints an existing choice.** Only the constructor defaults change;
   `SettingsJson.read` still reads a missing `design` as Flit. Pinned by Task 7.

---

## Task 1: Expose the core's random name and accept a first name on start

**Files:**
- Modify: `crates/flit-mobile/src/lib.rs`
- Test: `crates/flit-mobile/src/lib.rs` (`#[cfg(test)]` module if absent)

**Interfaces:**
- Produces: `#[uniffi::export] pub fn random_name() -> Result<String, MobileError>` at
  crate root. Kotlin binding: `fun randomName(): String`.
- Produces: `MobileEngine.start(dataDir, autoAccept, trusted, firstName: String?)`.
  Kotlin binding:
  `fun start(dataDir: String, autoAccept: Boolean, trusted: List<String>, firstName: String?): MobileEngine`.

- [ ] **Step 1: Add the free function**

  At the top level of `lib.rs`, near `MobileError`:

  ```rust
  /// A fresh two-word name for the first-run screen's shuffle button.
  ///
  /// The same generator the core uses on first launch, so a shuffled name and a
  /// generated one are the same kind of name. It writes nothing.
  #[uniffi::export]
  pub fn random_name() -> Result<String, MobileError> {
      flit_crypto::random_name().map_err(|err| MobileError::start(err.to_string()))
  }
  ```

- [ ] **Step 2: Save a chosen first name before binding**

  In `MobileEngine::start`, add the parameter and replace the name load:

  ```rust
  pub fn start(
      data_dir: String,
      auto_accept: bool,
      trusted: Vec<String>,
      first_name: Option<String>,
  ) -> Result<Arc<Self>, MobileError> {
  ```

  ```rust
  let name_file = NameFile::beside(&store);
  let name = match first_name {
      // The first-run screen has already asked; save before the receiver
      // binds so the one announce already carries the chosen name.
      Some(chosen) => name_file
          .save(&chosen)
          .map_err(|err| MobileError::start(format!("cannot keep a name: {err}")))?,
      None => name_file
          .load_or_create()
          .map_err(|err| MobileError::start(format!("cannot keep a name: {err}")))?,
  };
  ```

- [ ] **Step 3: Add two unit tests**

  In the existing test module, or a new one:

  ```rust
  #[test]
  fn a_random_name_is_announceable() {
      let name = random_name().unwrap();
      assert!(!name.trim().is_empty());
      assert!(name.chars().count() <= flit_crypto::MAX_NAME_CHARS);
  }

  #[test]
  fn start_keeps_the_name_it_was_given() {
      let dir = std::env::temp_dir().join(format!("flit-first-name-{}", std::process::id()));
      let _ = std::fs::remove_dir_all(&dir);
      let engine = MobileEngine::start(
          dir.to_string_lossy().into_owned(),
          false,
          Vec::new(),
          Some("  Blue  Lantern ".to_string()),
      )
      .unwrap();
      assert_eq!(engine.device().alias, "Blue Lantern");
      let saved = std::fs::read_to_string(dir.join("name")).unwrap();
      assert_eq!(saved.trim(), "Blue Lantern");
      engine.stop();
      drop(engine);
      let _ = std::fs::remove_dir_all(&dir);
  }
  ```

  `start` binds a real socket; the test is local-only and closes it. If the port or the
  multicast stack is unavailable in CI, mark it `#[ignore]` and keep the first test.

- [ ] **Step 4: Check the workspace**

  ```powershell
  cargo check --workspace --all-targets
  ```

  Expected: success. Fix the other Rust call sites of `MobileEngine::start` (the CLI
  binary in `crates/flit-mobile/src/bin/` if it exists) by passing `None`.

- [ ] **Step 5: Commit**

  Subject: `Let the phone choose its first name before it listens`. Body: why the gate
  exists, what the free function does, and that `start` still generates a name when it
  is given none.

## Task 2: Regenerate the bindings and the two shipped libraries

**Files:**
- Generated (git-ignored): `apps/android/app/src/main/java/dev/flit/android/ffi/flit_mobile.kt`
- Generated (git-ignored): `apps/android/app/src/main/jniLibs/arm64-v8a/libflit_mobile.so`,
  `apps/android/app/src/main/jniLibs/x86_64/libflit_mobile.so`

- [ ] **Step 1: Build the host library and regenerate Kotlin**

  ```powershell
  cargo build -p flit-mobile --features cli
  cargo run -p flit-mobile --features cli --bin uniffi-bindgen -- `
    generate --library target/debug/flit_mobile.dll `
    --language kotlin --out-dir apps/android/app/src/main/java --no-format
  ```

  On Linux/macOS the library is `target/debug/libflit_mobile.so`. Confirm the new
  surface exists:

  ```powershell
  Select-String -Path apps/android/app/src/main/java/dev/flit/android/ffi/flit_mobile.kt `
    -Pattern 'fun randomName|fun `start`'
  ```

  Expected: one `fun randomName(): kotlin.String` and
  `fun start(dataDir, autoAccept, trusted, firstName: kotlin.String?)`.

- [ ] **Step 2: Build the Android libraries**

  ```powershell
  cargo ndk -t arm64-v8a -t x86_64 -P 26 `
    -o apps/android/app/src/main/jniLibs build --release -p flit-mobile
  ```

  Expected: two `.so` files with fresh timestamps. The Gradle
  `verifyNativeSurface` task checks the pair on every build.

- [ ] **Step 3: Commit**

  Nothing to commit: both outputs are git-ignored. Record the regeneration in the task
  notes only.

## Task 3: Put a live backdrop behind the glass

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitGlass.kt`

**Interfaces:**
- Produces: `class BackdropState internal constructor(val layer: GraphicsLayer)` with
  `var origin: Offset`.
- Produces: `@Composable fun rememberBackdropState(): BackdropState`.
- Produces: `fun Modifier.recordBackdrop(state: BackdropState): Modifier`.
- Produces: `@Composable fun BackdropBlur(state, shape, tint, modifier, radius = 8.dp)`.
- Produces: `internal const val GlassTrueBlur = true`.
- Changes: `GlassSurface(..., backdrop: BackdropState? = null)`.

- [ ] **Step 1: Add the three primitives**

  Copy the reference's `BackdropState`, `rememberBackdropState`, `recordBackdrop` and
  `BackdropBlur` into `FlitGlass.kt` above `GlassSurface`, with Flit comments. Keep the
  `Build.VERSION_CODES.S` gate and `BlurEffect(blurPx, blurPx, TileMode.Clamp)`.
  `GlassTrueBlur` is `internal const val`, so the dock and the shell can read it.

- [ ] **Step 2: Let `GlassSurface` draw a backdrop**

  Add `backdrop: BackdropState? = null` as the last parameter before `content`. Compute:

  ```kotlin
  val live = GlassTrueBlur && backdrop != null &&
      Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
  ```

  Wrap the existing clipped `Column` in a `Box(Modifier.fillMaxWidth().clip(shape))`.
  Inside the Box, before the Column, when `live`:

  ```kotlin
  BackdropBlur(
      state = backdrop!!,
      shape = RectangleShape,
      tint = fill,
      modifier = Modifier.matchParentSize(),
      radius = 8.dp,
  )
  ```

  The Column keeps its sheen, tint and inner shadow but skips `.background(fill)` when
  `live`, because the blurred layer is drawn over the tint. Below 31 the Column paints
  `fill` exactly as before. Nothing else in the surface changes.

- [ ] **Step 3: Compile**

  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:compileDebugKotlin --no-daemon --console=plain
  ```

  Expected: success. A missing import is the only allowed failure.

- [ ] **Step 4: Commit**

  Subject: `Let a glass surface sample the page behind it`. Body: the layer contract,
  the API 31 gate, and that the tint below 31 is unchanged.

## Task 4: Extract the capsule dock

**Files:**
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitDock.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitIcons.kt` (add
  `ShuffleGlyph` for Task 6)

**Interfaces:**
- Produces: `internal enum class FlitTab(val label: String) { Receive, Send, Settings }`
  moved out of `HomeScreen.kt`.
- Produces: `@Composable fun FlitDock(active: FlitTab, haptics: Boolean,
  onSelect: (FlitTab) -> Unit, modifier: Modifier = Modifier,
  backdrop: BackdropState? = null)`.
- Produces: `internal fun ShuffleGlyph(tint: Color)` in `FlitIcons.kt`.
- Consumes: `GlassTrueBlur`, `BackdropBlur`, `FlitHaptics`, `rememberReduceMotion`,
  `FlitPalette`, `RadarGlyph`, `SendGlyph`, `SlidersGlyph`.

- [ ] **Step 1: Move the enum**

  Delete the private `FlitTab` from `HomeScreen.kt`; declare it `internal` in
  `FlitDock.kt`. `HomeScreen.kt` already imports `dev.flit.android.ui.*`.

- [ ] **Step 2: Write the capsule**

  Port the reference's `DockBar` with these exact Flit values:

  - `DockHeight = 64.dp`, `DockPad = 6.dp`, `IndicatorRadius = 22.dp`,
    `MaxMagnify = 0.30f`, max width 410 dp.
  - Outer: `fillMaxWidth()`, vertical gradient
    `0f to Transparent, 0.52f to Transparent, 1f to glass.ground.copy(alpha = 0.78f)`,
    `navigationBarsPadding()`, `padding(start = 20.dp, end = 20.dp, bottom = 6.dp)`,
    centred.
  - Capsule: height 64 dp, `CircleShape`,
    `graphicsLayer { shadowElevation = 18.dp.toPx(); shape = CircleShape; clip = false }`,
    then `clip(CircleShape)`.
  - Inside, in order: `BackdropBlur` when available (tint `glass.chromeFill`), else
    `background(tint)`; top highlight
    `0f White 0.07f, 0.55f Transparent, 1f Black 0.10f`; a 0.5 dp
    `White.copy(alpha = 0.10f)` rim.
  - Inner row: `padding(DockPad)`, 52 dp content height.
  - Lens: `cell` wide, `fillMaxHeight`, `RoundedCornerShape(22.dp)`, fill
    `accent.copy(alpha = 0.14f)`, offset reads `dragLeft` while dragging and
    `leftAnim.value` otherwise, scale `1f` / `1.07f` under the finger, shadow 6 → 16 dp.
  - Idle effect: `LaunchedEffect(selectedIndex, contentWidthPx, tabs.size, pressed,
    settling, reduce)` springs `leftAnim` to `cell * selectedIndex` with
    `spring(0.72f, 380f)`, or `tween(140)` under reduce motion; the first pass snaps.
  - Labels: always. `Column(weight(1f).fillMaxHeight())`, icon 23 dp over a 3 dp spacer
    over `Text(item.label, labelSmall, maxLines = 1)`. Tint is `accent` when active,
    else `colors.ink3`. Icon magnification is the gaussian `exp(-(n*n))` with radius
    64 dp, lift 3 dp, 90 ms while dragging and 180 ms otherwise; the active icon also
    rests 1 dp high.
  - Press: cell scales to 0.97 while pressed and not dragging, 100 ms in, 150 ms out.

- [ ] **Step 3: Write the pointer loop**

  Copy the reference's `awaitEachGesture` exactly, with Flit's feedback:

  - On first down: `pressedIndex`, `pressed = true`, `hoverIndex = selectedIndex`,
    `pointerX`, `dragging = false`, `FlitHaptics.tick(view)`.
  - Track with `VelocityTracker`. Before slop, a vertical move that exceeds slop and
    exceeds the horizontal move breaks without consuming; horizontal slop begins
    `dragging` and consumes.
  - While dragging: `dragLeft = lensLeft(pos.x)` clamped to the pane, update
    `hoverIndex`, and `FlitHaptics.scrub(view)` only when the index changes.
  - Vertical travel over 64 dp cancels.
  - On release: clear the press flags. If the drag was consumed, commit the target when
    it differs and spring `leftAnim` from `dragLeft` to `cell * target` with
    `initialVelocity = velocity.x.coerceIn(-4000f, 4000f)` (0 when cancelled or reduced).
    A tap that never passed slop commits through the cell's own `clickable`.

- [ ] **Step 4: Make each cell a tab**

  ```kotlin
  Column(
      modifier = Modifier
          .weight(1f)
          .fillMaxHeight()
          .graphicsLayer { scaleX = pressScale; scaleY = pressScale }
          .semantics { this.selected = active }
          .clickable(
              interactionSource = src,
              indication = null,
              role = Role.Tab,
              onClick = { onSelect(item) },
          ),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
  ) { ... }
  ```

  The lens is a sibling before the row and carries no semantics.

- [ ] **Step 5: Replace `BottomBar`**

  In `HomeScreen.kt`, delete the whole `BottomBar` composable and its comment. In the
  floating stack, keep the strip column at `padding(horizontal = 20.dp)`, then call:

  ```kotlin
  FlitDock(
      active = active,
      haptics = state.haptics,
      backdrop = backdrop,
      onSelect = { tab = it.name },
      modifier = Modifier.fillMaxWidth(),
  )
  ```

  Remove the stack's own `navigationBarsPadding`, horizontal padding and bottom padding:
  the dock owns the inset and the sides, and the strip keeps a 20 dp horizontal inset.
  Keep the 8 dp gap under the strip.

- [ ] **Step 6: Add the shuffle glyph**

  In `FlitIcons.kt`, draw two crossing arrows in the same 24 dp / 1.6 dp stroke hand as
  `RefreshGlyph`: top arrow to the right, bottom arrow to the left, with open chevron
  heads. `internal fun ShuffleGlyph(tint: Color)`.

- [ ] **Step 7: Compile**

  ```powershell
  .\gradlew.bat :app:compileDebugKotlin --no-daemon --console=plain
  ```

  Expected: success, no unused `BottomBar` references.

- [ ] **Step 8: Commit**

  Subject: `Give the phone the dock its finger expects`. Body: touch-down ownership, the
  lens inside the capsule, the velocity hand-off, the cancel, and the unchanged tap.

## Task 5: Record the page, not the chrome

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`

- [ ] **Step 1: Own the state**

  Near the other remembered state in `HomeScreen`:

  ```kotlin
  val backdrop = rememberBackdropState()
  ```

- [ ] **Step 2: Record the page**

  Attach the modifier to the page Column, not the root Box:

  ```kotlin
  Column(
      modifier = Modifier
          .fillMaxSize()
          .recordBackdrop(backdrop),
  ) {
      TopBar(...)
      ...
  }
  ```

  The floating stack stays a sibling of that Column, so the recorded pixels never
  contain the dock, the strip, the chip or a sheet.

- [ ] **Step 3: Compile and commit**

  ```powershell
  .\gradlew.bat :app:compileDebugKotlin --no-daemon --console=plain
  ```

  Commit subject: `Record the page so the dock can be glass`. Body: what is inside the
  recording and why the chrome is outside it.

## Task 6: Ask for a name before the receiver starts

**Files:**
- Create: `apps/android/app/src/main/java/dev/flit/android/OnboardingScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/MainActivity.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/Dialogs.kt` (share the
  name-length constant if useful; do not change the dialog)

**Interfaces:**
- Produces in `HomeState`: `needsName: Boolean = false`, `nameDraft: String = ""`,
  `naming: Boolean = false`, `nameError: String? = null`.
- Produces in `HomeViewModel`: `fun begin(name: String)`, `fun setNameDraft(name: String)`,
  `fun shuffleName()`, and `fun start(firstName: String? = null)` (the no-arg call still
  satisfies `onRestartEngine`).
- Produces: `@Composable fun OnboardingScreen(draft, working, error, onChange, onShuffle,
  onBegin)`.

- [ ] **Step 1: Change the start path**

  Keep one coroutine body. At its top, after reading `settings` and publishing them:

  ```kotlin
  if (firstName == null && !File(app.filesDir, "name").exists()) {
      val draft = withContext(Dispatchers.IO) {
          runCatching { randomName() }.getOrDefault("")
      }
      starting = false
      _state.update {
          it.copy(needsName = true, naming = false, nameDraft = draft, nameError = null)
      }
      return@launch
  }
  ```

  Pass `firstName` to `MobileEngine.start(app.filesDir.absolutePath, autoAccept, trusted,
  firstName)`. On success, clear the gate:

  ```kotlin
  _state.update { it.copy(needsName = false, naming = false, nameError = null) }
  ```

  On failure, keep `needsName` and set `nameError = message` when `firstName != null`;
  otherwise keep the existing engine error. Clear `starting` before either branch.

- [ ] **Step 2: Add the three entry points**

  ```kotlin
  fun begin(name: String) {
      val cleaned = name.trim().split(Regex("\\s+")).joinToString(" ")
      if (cleaned.isEmpty() || cleaned.length > MAX_NAME_CHARS) {
          _state.update { it.copy(nameError = "Use a name with 1 to 32 characters.") }
          return
      }
      if (starting) return
      _state.update { it.copy(naming = true, nameError = null) }
      start(cleaned)
  }

  fun setNameDraft(name: String) {
      _state.update { it.copy(nameDraft = name, nameError = null) }
  }

  fun shuffleName() {
      viewModelScope.launch {
          val draft = withContext(Dispatchers.IO) {
              runCatching { randomName() }.getOrNull()
          }
          if (draft != null) _state.update { it.copy(nameDraft = draft, nameError = null) }
      }
  }
  ```

  `MAX_NAME_CHARS` is 32, already a private constant in `Dialogs.kt`; duplicate the one
  line in `HomeViewModel.kt` with the same comment rather than widening the dialog file.

- [ ] **Step 3: Guard the engine's other entries**

  `refresh`, `rename`, `resetIdentity` and every send already no-op without an engine, so
  the gate needs no second check. `init` keeps calling `start()`. `start()` keeps the
  `starting || engine != null` guard.

- [ ] **Step 4: Write the first-run page**

  One full-height `FrostField`, no top bar, no dock:

  ```kotlin
  @Composable
  fun OnboardingScreen(
      draft: String,
      working: Boolean,
      error: String?,
      onChange: (String) -> Unit,
      onShuffle: () -> Unit,
      onBegin: () -> Unit,
  )
  ```

  - Root `Box(fillMaxSize) { FrostField(); Column(...) }`.
  - Column: `fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding()
    .navigationBarsPadding().imePadding().padding(horizontal = 24.dp)`, centred content,
    with the button pinned at the bottom via `Spacer(weight(1f))`; when the keyboard is
    up the page scrolls instead of clipping.
  - Beacon: 64 dp `GlassSurface(thickness = Lens, shape = CircleShape)` containing
    `RadarGlyph(tint = accent)`, centred.
  - `Text("Name this phone", displaySmall)`.
  - `Text("Other devices see this name when they find you. The key is what proves it is
    you.", bodyLarge, colors.ink2)`.
  - Field: `OutlinedTextField(value = draft, onValueChange = { if (it.length <= 32)
    onChange(it) }, singleLine = true, label = { Text("Name") }, trailingIcon = {
    IconTap(...) { ShuffleGlyph(colors.ink2) } })`. The trailing `IconTap` is 48 dp and
    content-described `Another name`.
  - `Text("You can change this later in Settings.", bodySmall, colors.ink3)`.
  - Error, when present: `Text(error, bodySmall, colorScheme.error)`.
  - `AccentCapsule(label = if (working) "Starting…" else "Start receiving",
    enabled = !working && draft.trim().isNotEmpty(), onClick = onBegin)`.
  - No permission request and no update check on this screen.

- [ ] **Step 5: Gate the activity**

  In `MainActivity`, inside `FlitTheme`:

  ```kotlin
  if (state.needsName) {
      OnboardingScreen(
          draft = state.nameDraft,
          working = state.naming,
          error = state.nameError,
          onChange = home::setNameDraft,
          onShuffle = home::shuffleName,
          onBegin = home::begin,
      )
  } else {
      HomeScreen(...)
  }
  ```

  `KeepAwake`, `takeShare` and `takeTarget` stay outside the branch.

- [ ] **Step 6: Compile**

  ```powershell
  .\gradlew.bat :app:compileDebugKotlin --no-daemon --console=plain
  ```

  Expected: success.

- [ ] **Step 7: Commit**

  Subject: `Ask what this phone is called before it listens`. Body: the file gate, the
  shuffle, the failure path, and that an existing install never sees the screen.

## Task 7: Make Material You the default, honestly

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/Store.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/SettingsScreen.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/StoreJsonTest.kt`

- [ ] **Step 1: Change the two constructors**

  `Settings.design` and `HomeState.design` default to `Design.MATERIAL_YOU`. Update the
  KDoc: the wallpaper's colours are the default, Flit green is the fixed choice and the
  fallback below Android 12.

- [ ] **Step 2: Keep the migration**

  `SettingsJson.read` stays as it is: `"material"` reads as Material You, everything else
  reads as `Design.DEFAULT`. This is deliberate: a file written before the palette
  existed has no field and must not repaint. Add the sentence to its comment.

- [ ] **Step 3: Add the migration test**

  ```kotlin
  @Test fun `a settings file without a palette keeps flit green`() {
      val read = SettingsJson.read("""{"version":2,"theme":"system"}""")
      assertEquals(Design.DEFAULT, read.design)
  }

  @Test fun `a fresh settings object prefers the wallpaper`() {
      assertEquals(Design.MATERIAL_YOU, Settings().design)
  }
  ```

- [ ] **Step 4: Tell the truth in Appearance**

  In `SettingsScreen.kt`, compute `val effective = if (youAvailable) state.design else
  Design.DEFAULT` and select the tiles with `effective`. Rename the Flit tile title to
  `Flit green` and detail to `The same green on every phone, frosted glass.` The
  Material You detail stays `Frosted glass in the wallpaper's colours.` On Android 11 and
  below the Flit tile is the selected one even though the stored preference is Material
  You.

- [ ] **Step 5: Compile and commit**

  ```powershell
  .\gradlew.bat :app:compileDebugKotlin --no-daemon --console=plain
  ```

  Subject: `Start new phones on the wallpaper's colours`. Body: which constructors
  changed, which file does not, and how the Appearance card stays truthful on Android 11.

## Task 8: Prove the build and write it down

**Files:**
- Modify: `apps/android/README.md`
- Modify: `docs/superpowers/specs/2026-12-09-capsule-dock-and-name.md` (status accepted)
- Test: `apps/android/app/src/test/java/dev/flit/android/ui/GlassMathTest.kt` (unchanged;
  `dockIndex`/`dockCancel` stay exported and green)

- [ ] **Step 1: Update the README**

  The table gains `ui/FlitDock.kt`; `HomeScreen.kt`'s row drops "hold-and-slide dock".
  Add a short "First run" paragraph: the name screen, the core's generator, and that the
  receiver starts only after the name is accepted. The bindings section gains the
  `randomName`/`start(..., firstName)` surface and the DLL name for Windows.

- [ ] **Step 2: Build the release APK**

  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  $env:FLIT_KEYSTORE = "C:\Users\Asus\Documents\Codes\Flit-signing\flit-release.jks"
  $env:FLIT_KEYSTORE_PASSWORD = "Jfhaer8ncWNYTGLee1hWsj8dxqQOsCbJVcyJeSkZ"
  $env:FLIT_KEY_PASSWORD = "Jfhaer8ncWNYTGLee1hWsj8dxqQOsCbJVcyJeSkZ"
  $env:FLIT_KEY_ALIAS = "flit"
  .\gradlew.bat :app:assembleRelease --no-daemon --console=plain
  ```

  Expected: `BUILD SUCCESSFUL`; `verifyNativeSurface` passes; the APK is
  `app/build/outputs/apk/release/app-release.apk`.

- [ ] **Step 3: Commit the docs**

  Subject: `Describe the capsule dock and the first name`. Body: what the README now
  promises and that no version was bumped.

---

## Self-review

- **Spec coverage:** capsule geometry and gesture (Task 4), real blur with a finished
  fallback (Task 3), page-only recording (Task 5), first-run gate and screen (Task 6),
  Material You default with an honest Appearance card (Task 7), README and build
  (Task 8). The optional first name on `start` and the free generator are Task 1.
- **Placeholders:** none; every value and signature is named.
- **Type consistency:** `FlitTab` is `internal` in `ui`; `HomeScreen` imports `ui.*`;
  `start(firstName)` keeps the no-arg reference valid for `onRestartEngine`;
  `BackdropState` is passed to both `FlitDock` and `GlassSurface`.
- **Deliberate omission:** the spec's non-goal "no release" means `versionCode` stays 7
  and `versionName` stays 0.5.0 until the release commit that is not part of this plan.
