# The premium pass, phone and desktop - Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Turn the phone into a presence-first beacon with a hold-and-slide dock, a six-intent Send palette, a large categorised Settings surface and a working launch update check; give the desktop the same second-generation material, a Preferences window and a launch update chip, without changing the protocol, the consent model or any transfer behaviour.

**Architecture:** The phone splits mechanically into `ui/` (tokens, palette, theme, material, motion, glyphs, controls) and `screens/` (one file per surface) before any visual change, so parity is a compiler and screenshot question rather than a review question. State stays in `HomeViewModel`; the new preferences live in `Store.kt` as settings v2 with per-field defaults, and every new row either persists a value, calls an existing engine method, or performs an explicit action. The desktop keeps its one-column shell: a new token block and field in `styles.css`, a renderer-owned preference module, a Preferences window built from the existing identity sheet, and the update chip rendered from the state `App.tsx` already has.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2026.06.01), Material 3, JUnit 4, Android Gradle Plugin; Rust, Tauri 2, React 19, TypeScript 5.9, Vite 7, plain CSS. No new dependency of any kind.

**Spec:** `docs/superpowers/specs/2026-12-08-premium-pass.md` (accepted 8 December 2026).

## Global Constraints

- `minSdk` 26, `compileSdk` 36, edge-to-edge already enabled. Android version stays `0.4.0 (6)` until Task 23; the release is `0.5.0 (7)`.
- No new dependency. The dock gesture is Compose pointer input; the grain is a generated bitmap; desktop vibrancy is CSS `backdrop-filter`; the desktop tests are `tsc -b` and the browser demo routes, not a new test runner.
- No protocol, engine, consent, trust or transfer-behaviour change. Every new permission is one the manifest already declares.
- English only. Never name the reference app.
- Every colour in `HomeScreen.kt` and `screens/` comes from `FlitPalette`, `FlitGlassPalette` or `MaterialTheme`. No hex literals in screens after Task 6.
- Every animation reads `rememberReduceMotion()` and degrades to an instant change or a fade. Every haptic goes through `FlitHaptics`, which is gated by the Haptics setting.
- TalkBack semantics survive: tabs keep `Role.Tab` and selected state, icon buttons keep `contentDescription`, device rows keep `Role.Checkbox`, switches keep the row as their label.
- Build the phone from `apps/android` with `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` and `.\gradlew.bat :app:<task> --no-daemon`.
- Review the desktop in a browser with `?demo=lanes`, `?demo=offer`, `?demo=share`, `?demo=focus` and `?demo=update`; they are acceptance, not a toy.
- Commits go directly on `main`. Stage explicit paths; never `git add -A` at the root, because `docs/store/` is untracked and unfinished and must not enter a commit.
- Commit messages are long prose written to a temp file and passed with `git commit -F`; no bullets, no `Co-Authored-By`.
- Tagging `v0.5.0` and publishing release assets require a separate explicit yes. The signed APK and desktop bundle are local artefacts until then.

## Review Focus

These are the places the pass can fail while every unit test stays green. Each is pinned to the task that owns it.

1. **The split drifts.** A move can change layout without a compiler error. Pinned by Tasks 1-2: no design edits in the move commits, before/after screenshots of all three tabs in both exposures, and the JVM suite before and after.
2. **The beacon loses or repeats an arrival.** The rings, the arc and the saved line are three states of one view; a missing event would hide a live receive, and a repeated completion would celebrate twice. Pinned by Task 7's state ladder and the emulator walk-through in Task 25.
3. **The dock steals a tap.** Reading pointers for the scrub must not stop a child tab from switching on a tap. Pinned by Task 10's gesture ordering, its pure index tests, and the TalkBack check.
4. **Settings migrate or lie.** A v1 file must keep folders, palette and the notification answer; a row that only displays a fact must not look like a switch. Pinned by Task 3's migration tests and Task 9's row audit.
5. **The updater hands over a half-written APK.** The download must be hashed before the rename, and the FileProvider path must exist. Pinned by Task 13's temp-name order and the local-manifest cases.
6. **The desktop adds a shell command by habit.** Theme, reduce motion, ask-before-sending, remember-device and open-folder are renderer behaviour; they stay in `localStorage`. Pinned by Task 15's split and Task 18's rows.

---

## Part A - The phone split (pure move)

### Task 1: Move the material layer into `ui/`

**Files:**
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitValues.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/GlassMath.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitTheme.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitGlass.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitMotion.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitIcons.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/ui/FlitControls.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/MainActivity.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/Store.kt`
- Modify: `apps/android/app/src/test/java/dev/flit/android/GlassMathTest.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/ui/GlassMathTest.kt`

**Interfaces:**
- Consumes: the current `FlitValues`, `GlassMath`, `FlitTheme`, `FlitGlass`, `Design`, `FlitSpring`, `FlitTween`, and the glyph/control composables inside `HomeScreen.kt`.
- Produces: package `dev.flit.android.ui` exporting the same public and internal names; `FlitMotion.kt` owns `FlitSpring` and `FlitTween`; `FlitIcons.kt` owns every Canvas glyph; `FlitControls.kt` owns `Monogram`, `IconTap`, `SectionHeading`, `QuietAction`, `StaggerIn`, `SettingLine`, `SettingsCard`, `CardRule`, `DesignTile`, `dialogPlate`, `AccentCapsule`, `Dot`, `ErrorPanel`, `StartingRow`, `shortFingerprint`, `groupedFingerprint` and `whenChanged`.

- [ ] **Step 1: Move the four existing files and change only their package**

  Move `FlitValues.kt`, `GlassMath.kt`, `FlitTheme.kt` and `FlitGlass.kt` to `ui/`, change `package dev.flit.android` to `package dev.flit.android.ui`, and add the imports each file now needs. Do not change a value, a signature or a comment. Move `Design` with `FlitTheme.kt`; keep it a plain object.

- [ ] **Step 2: Split motion out of `FlitGlass.kt`**

  Create `ui/FlitMotion.kt` with the existing `FlitSpring` and `FlitTween`, plus the new `lens` spring token from the spec (`dampingRatio = 0.9f, stiffness = 900f`) and a `draw` tween (`260` ms). Delete them from `FlitGlass.kt`; add imports where they are used. `FlitGlass.kt` keeps `FlitHaptics`, `rememberReduceMotion`, `rememberHighContrast`, `FrostField`, `GlassSurface`, `SheenBar`, `SelectionMark` and the press modifiers.

- [ ] **Step 3: Move every glyph to `ui/FlitIcons.kt`**

  Move `ChevronDirection`, `DeviceGlyph`, `Chevron`, `CloseGlyph`, `RefreshGlyph`, `BackGlyph`, `HistoryGlyph`, `RadarGlyph`, `SendGlyph`, `SlidersGlyph`, `EmptyGlyph` and `Dot`. Keep their draw code byte-for-byte. Change `private` to `internal` so the screens can reach them. Add a `RecentGlyph` (clock) now, drawn in the same hand as `HistoryGlyph`: a 24 dp circle, a 1.6 dp stroke, hands at ten past ten.

- [ ] **Step 4: Move shared controls to `ui/FlitControls.kt`**

  Move the names listed in Interfaces out of `HomeScreen.kt`. `DesignTile` is a `RowScope` extension and keeps that receiver. `SettingsCard`/`SettingLine`/`CardRule` stay together. Replace `private` with `internal` only where another file calls the name. Leave screen-specific composables in `HomeScreen.kt` for Task 2.

- [ ] **Step 5: Fix imports and prove the move**

  Run:
  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest --no-daemon
  ```
  Expected: `BUILD SUCCESSFUL`; the JVM suite stays at 30 tests. The only failures allowed are unresolved imports, which are fixed before the commit.

- [ ] **Step 6: Take the before/after screenshots**

  Start the emulator, install the debug build, set the animator scales to zero, and capture all three tabs in light and dark. Save them under `docs/verification/premium/split-before-*.png` and `split-after-*.png`. The two sets must show the same layout, the same copy and the same colours; a difference is a move bug, not a design decision.

- [ ] **Step 7: Commit**

  Write a prose body to a temp file and commit:
  ```powershell
  git add apps/android/app/src/main/java/dev/flit/android/ui apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt apps/android/app/src/main/java/dev/flit/android/MainActivity.kt apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt apps/android/app/src/main/java/dev/flit/android/Store.kt apps/android/app/src/test/java/dev/flit/android
  git commit -F "$env:TEMP\flit-split-ui.txt"
  ```
  Subject: `Move the phone's material layer into an explicit ui package`. Body: why the split exists, what moved, and that no value or behaviour changed.

### Task 2: Split the screens out of `HomeScreen.kt`

**Files:**
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/SendScreen.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/SettingsScreen.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/RecentPanel.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/ConsentSheet.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/TransferDock.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/Dialogs.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`

**Interfaces:**
- Consumes: the `ui` package from Task 1.
- Produces: package `dev.flit.android.screens` with the screen composables and their private helpers. `HomeScreen.kt` keeps only the shell: `FlitTab`, `FlitInsets`, `HomeScreen`, `TopBar`, the launchers, the dialog host and `BottomBar`.

- [ ] **Step 1: Move Receive**

  Move `ReceiveTab`, `LedgerRow`, `ledgerRows`, `Avatar`, `ReceivedRow` and `DayDivider` to `screens/ReceiveScreen.kt`. Keep `ReceiveTab`'s signature exactly as it is; its redesign comes later.

- [ ] **Step 2: Move Send and its measurements**

  Move `SendTab`, `LANES_SHOWN`, `PeerRow`, `TransferPanel`, `CompletionMark`, `Empty`, `Radar` and `SharePanel` to `screens/SendScreen.kt`. Move `SendDock`, `PayloadRow` and `DockAction` to `screens/TransferDock.kt`. Make each moved name `internal` only where the shell or another screen calls it.

- [ ] **Step 3: Move Settings**

  Move `SettingsTab`, `SectionHeading` (if not already a control), `SettingsCard`, `CardRule`, `SettingLine`, `DesignTile` and `openReleases` to `screens/SettingsScreen.kt`. `SettingsCard`, `CardRule`, `SettingLine` and `DesignTile` may live in `ui/FlitControls.kt` if Task 1 already moved them; keep one home, not two.

- [ ] **Step 4: Move Recent, consent and dialogs**

  Move `HistoryPanel` and `HistorySendRow` to `screens/RecentPanel.kt`. Move `OfferSheet` and `OfferCountdown` to `screens/ConsentSheet.kt`. Move `RenameDialog`, `FileActionsDialog`, `MessageDialog`, `AddressDialog` and `addressProblem` to `screens/Dialogs.kt`.

- [ ] **Step 5: Prove the split**

  Run the same compile and test commands as Task 1. Then reinstall and repeat the six screenshots at the same emulator state. A pixel difference that is not a Compose recomposition artefact is a move bug.

- [ ] **Step 6: Commit**

  Stage `screens/` and `HomeScreen.kt` explicitly. Subject: `Split the phone's screens out of the shell`. Body: what moved, what the shell now owns, and that the screenshots and JVM suite are unchanged.

---

## Part B - Phone state and material

### Task 3: Settings v2 with defaults and a migration test

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/Store.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/StoreJsonTest.kt`

**Interfaces:**
- Consumes: `SettingsJson`, `Settings`, `Design`.
- Produces: `Settings` with `theme`, `reduceMotion`, `haptics`, `confirmSend`, `rememberDevice`, `keepAwake`, `notifyTransfers`, `checkUpdates` and `lastDevice`; `SettingsJson.VERSION = 2`; `SettingsJson.read` accepts v1 and v2, rejects anything newer; `SettingsJson.write` writes v2.

- [ ] **Step 1: Add the fields**

  ```kotlin
  internal data class Settings(
      val receiveTree: String? = null,
      val receiveTreeName: String? = null,
      val noticesAsked: Boolean = false,
      val design: String = Design.DEFAULT,
      val theme: String = ThemeMode.SYSTEM,
      val reduceMotion: Boolean = false,
      val haptics: Boolean = true,
      val confirmSend: Boolean = false,
      val rememberDevice: Boolean = false,
      val keepAwake: Boolean = false,
      val notifyTransfers: Boolean = true,
      val checkUpdates: Boolean = true,
      val lastDevice: String? = null,
  )

  internal object ThemeMode {
      const val SYSTEM = "system"
      const val LIGHT = "light"
      const val DARK = "dark"
  }
  ```

  Defaults preserve 0.4.0 except `checkUpdates`, which is on by design.

- [ ] **Step 2: Read v1 and v2, reject the future**

  `read` returns defaults when the blob is blank or unparseable. It accepts `version == 1` with defaults for every new field and `version == 2` with all fields. It returns defaults for `version > 2`, because a newer file may mean something this build cannot honour. Theme validates to `system/light/dark`, defaulting to `system`; `lastDevice` trims to null.

- [ ] **Step 3: Write v2 and keep `isReadable` honest**

  `write` emits every field with `version = 2`. Change `Store.isReadable` to accept `1..SettingsJson.VERSION` so a future file is quarantined like an unreadable one instead of half-read.

- [ ] **Step 4: Extend `StoreJsonTest`**

  Add tests for: a v1 blob keeps `receiveTree`, `receiveTreeName`, `noticesAsked` and `design` while gaining defaults; a v2 round-trip keeps every field; an unknown theme falls back to `system`; a future version falls back to defaults; `lastDevice` empty becomes null; `notifyTransfers` and `checkUpdates` default true. Run:
  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:testDebugUnitTest --no-daemon
  ```

- [ ] **Step 5: Commit**

  Subject: `Give the phone's settings a second version`. Body: the fields, the defaults, what a v1 file keeps, and why a future version is quarantined.

### Task 4: Publish the new state and persist every row

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/MainActivity.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/Notices.kt`

**Interfaces:**
- Consumes: settings v2.
- Produces: `HomeState` gains `theme`, `reduceMotion`, `haptics`, `confirmSend`, `rememberDevice`, `keepAwake`, `notifyTransfers`, `checkUpdates`, `lastDevice`, `interfaceName`, `multicastHeld`, `lastError` and `pendingSend`; setters `setTheme`, `setReduceMotion`, `setHaptics`, `setConfirmSend`, `setRememberDevice`, `setKeepAwake`, `setNotifyTransfers`, `setCheckUpdates`, `rememberLastDevice`; `confirmSend()` and `cancelPendingSend()`; `resetIdentity()`; `Notices.saved/sent` gain `enabled: Boolean`.

- [ ] **Step 1: Add the state**

  ```kotlin
  data class HomeState(
      // existing fields
      val theme: String = ThemeMode.SYSTEM,
      val reduceMotion: Boolean = false,
      val haptics: Boolean = true,
      val confirmSend: Boolean = false,
      val rememberDevice: Boolean = false,
      val keepAwake: Boolean = false,
      val notifyTransfers: Boolean = true,
      val checkUpdates: Boolean = true,
      val lastDevice: String? = null,
      val interfaceName: String? = null,
      val multicastHeld: Boolean = false,
      val lastError: String? = null,
      val pendingSend: PendingSend? = null,
  )

  data class PendingSend(
      val items: Int,
      val files: Int,
      val bytes: Long,
      val targets: List<String>,
  )
  ```

- [ ] **Step 2: Apply settings in one place**

  Add a private `HomeState.withSettings(settings: Settings): HomeState` that copies every settings-backed field. Use it in `start()` where `design` is applied today and in the success branch. Keep the existing early `design` apply so the palette is right even when the engine fails.

- [ ] **Step 3: Add one setter shape and use it for every preference**

  ```kotlin
  private fun saveSettings(edit: (Settings) -> Settings) {
      viewModelScope.launch {
          withContext(Dispatchers.IO) {
              runCatching { store.saveSettings(store.settings().let(edit)) }
          }
      }
  }
  ```

  Each setter updates `_state` first (so the frame is immediate), validates the value, then calls `saveSettings`. `setTheme` accepts only `system/light/dark`. `setDesign` keeps its current shape.

- [ ] **Step 4: Gate the notices and add network facts**

  Change `Notices.saved(context, files, folder, enabled)` and `Notices.sent(context, files, failed, enabled)`; an early return when `!enabled` sits before `allowed()`. Pass `_state.value.notifyTransfers` at both call sites. The offer notice stays outside the gate.

  Add `interfaceName` from `ConnectivityManager.activeNetwork` -> `LinkProperties.interfaceName`, and `multicastHeld = multicast?.isHeld == true`, read on IO during `refresh()`. Set `lastError` wherever `error` is set and do not clear it on a later success; `error` keeps its current clear-on-recovery behaviour.

- [ ] **Step 5: Add the confirm gate and the remembered device**

  `send()` validates the payload and destination exactly as today, then, if `confirmSend` is true and `pendingSend` is null, publishes `PendingSend(items, files, bytes, targetAliases)` and returns. `confirmSend()` clears it and calls the private `performSend()` that holds today's body. `cancelPendingSend()` only clears it. A second tap while the sheet is open must not start a second send.

  In `toggle(deviceId)`, after selecting, persist `peer.fingerprint` through `rememberLastDevice` when `rememberDevice` is true. After a successful `refresh()`, if `rememberDevice`, `selected` is empty and `lastDevice` matches a peer's fingerprint, select that peer's device ID.

- [ ] **Step 6: Reset identity**

  ```kotlin
  fun resetIdentity() {
      val open = engine ?: return
      engine = null
      poller?.cancel()
      TransferService.finished(getApplication())
      viewModelScope.launch {
          withContext(Dispatchers.IO) {
              runCatching { open.stop() }
              runCatching { open.destroy() }
              runCatching { store.savePolicy(Policy()) }
              runCatching { File(getApplication<Application>().filesDir, "identity.key").delete() }
          }
          _state.update {
              it.copy(
                  trusted = emptyList(),
                  trustedNames = emptyMap(),
                  autoAccept = false,
                  notice = "This phone has a new identity. Every other device will meet a stranger.",
              )
          }
          start()
      }
  }
  ```

  `start()` must not be blocked by a stale `starting` flag; reset it before the call.

- [ ] **Step 7: Keep the screen awake**

  In `MainActivity`, collect the state and add a `DisposableEffect` that sets `FLAG_KEEP_SCREEN_ON` when `state.keepAwake && (state.offer != null || state.accepted != null || state.transfers.any { !it.done })`, and clears it when false. Remove the flag on dispose.

- [ ] **Step 8: Gate haptics and wire the theme**

  `FlitHaptics` gains `@Volatile var enabled = true`; every method returns early when false. `FlitTheme` gains `mode: String` and `reduceMotion: Boolean`, resolves `dark` from the mode (falling back to the system), and provides a `LocalReduceMotion` that `rememberReduceMotion()` ORs with the animator scale. `MainActivity` calls `FlitTheme(design = state.design, mode = state.theme, reduceMotion = state.reduceMotion)` and sets `FlitHaptics.enabled = state.haptics` in a `SideEffect`.

- [ ] **Step 9: Prove it**

  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug --no-daemon
  ```

- [ ] **Step 10: Commit**

  Subject: `Publish the phone's preferences and engine facts`. Body: the settings-backed state, the confirm gate, the remembered device, the identity reset, the notices gate, the network facts and the keep-awake rule.

### Task 5: The second material pass

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitValues.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitTheme.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitGlass.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitMotion.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/ui/GlassMathTest.kt`

**Interfaces:**
- Consumes: the current palette, type scale and `GlassSurface`.
- Produces: the spec's palette table, the seven-role type scale, grain in `FrostField`, two shadow layers, a 40% sheen and 4% inner bottom shadow, 94% high-contrast fills, and the motion table including `lens`.

- [ ] **Step 1: Replace the palette values**

  Use the spec table exactly: light ground `#E7ECEF`, dark `#080A0C`; accent `#0B6B4F` / `#4FD6A9`; accent bright `#18A578` / `#6FE3BC`; ink `#14171B` / `#F2F4F6`; ink2 `#3D454D` / `#AFB7C0`; ink3 `#59626C` / `#8C969F`; bloom alphas 15/13/9 light and 13/5/8 dark; fills 66/82/90/94 light and 10/7.5/13/18 dark. Add the grain alpha (2.2%), contact and ambient shadow alphas, and the sheen/inner-shadow alphas as named constants.

- [ ] **Step 2: Replace the type scale**

  Set display 34/40 −0.8 semibold, title 24/30 −0.5 semibold, headline 18/24 −0.2 semibold, body 15.5/23 regular, footnote 13/18 +0.1, label 12/16 +0.3 medium, micro 10.5/14 +0.5 medium. Map Material's `displaySmall`, `headlineSmall`, `titleLarge`, `titleMedium`, `bodyLarge`, `bodyMedium`, `labelLarge`, `labelMedium`, `labelSmall` onto these roles. Keep one family: the system sans.

- [ ] **Step 3: Add grain to the field**

  Generate one 64x64 `ImageBitmap` with `java.util.Random(0x464C4954)` (a fixed seed) in `remember`, fill it with uniform alpha noise around the grain constant, and draw it over the ground but under the blooms with `TileMode.Repeated` and `filterQuality = FilterQuality.None`. Remove it under high contrast. `FrostField` still reads no state and never animates.

- [ ] **Step 4: Draw two shadows and a lit edge**

  Wrap `GlassSurface` content in a `Box` with two shadow layers behind it: a tight contact shadow (6 dp elevation, 12% alpha) and a wide ambient one (28 dp, 6% alpha). Draw them as two `matchParentSize` boxes with the same shape and `Modifier.shadow`, before the clip. Tune the pair on the emulator until it reads as one light source. Long lists use `tint` only, not the pair. Raise the sheen to the top 40% at 14% to 0 and add the 4% inner shadow at the bottom inside the clip.

- [ ] **Step 5: Concentric corners**

  Add a private `innerRadius(outer: Dp, gap: Dp): Dp = (outer - gap).coerceAtLeast(0.dp)` and use it at every nested radius in the screens as they are redesigned. No nested pair shares a radius.

- [ ] **Step 6: High contrast**

  Raise `highContrastFill` to 94% in both modes, set the edge to 1 dp, halve the bloom alphas and remove the grain. Keep the text tones unchanged.

- [ ] **Step 7: Update the contrast tests**

  `GlassMathTest` keeps the loops over both palettes and all three blooms; update the expected values to the new constants. The test must prove body text clears 4.5:1 at the brightest point of the field, and labels clear 3:1. Add a test that `innerRadius(32.dp, 8.dp) == 24.dp` and `innerRadius(24.dp, 6.dp) == 18.dp`. Run `:app:testDebugUnitTest`.

- [ ] **Step 8: Commit**

  Subject: `Make the glass read as lit`. Body: the deeper field, the stronger blooms, the higher fills, the grain, the two shadows, the lit edge, the concentric radii and the contrast proof.

---

## Part C - Phone surfaces

### Task 6: The shell, the shared top bar and Recent

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/SendScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/SettingsScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/RecentPanel.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/ui/GlassMathTest.kt`

**Interfaces:**
- Consumes: `RecentGlyph`, the new palette and type.
- Produces: `FlitTab` order `Receive, Send, Settings`; `TopBar(title: String, scroll: TopBarScroll?, onOpenRecent: () -> Unit)` where `TopBarScroll(index: Int, offset: Int)`; a `Recent` capsule at the trailing edge on every tab; `RecentPanel` as a full-height pushed panel; a cold start on Receive.

- [ ] **Step 1: Reorder the tabs and the cold start**

  ```kotlin
  private enum class FlitTab(val label: String) { Receive("Receive"), Send("Send"), Settings("Settings") }
  var tab by rememberSaveable { mutableStateOf(FlitTab.Receive.name) }
  ```

  `openSendAt` still sets Send; `openReceivedAt` now sets Receive and `recentOpen = true`. A saved-files notice opens Receive and pushes Recent; a sent notice opens Send; an offer notice leaves the sheet as it is.

- [ ] **Step 2: Replace the top bar**

  The bar draws the active title in `displaySmall` and collapses it toward 0.55 scale with a chrome band as `scroll` progresses. At the trailing edge is one glass capsule: `RecentGlyph` plus the word "Recent", never a count, with `contentDescription = "Recent"` and `Role.Button`. At 200% the title ellipsizes before the capsule; if the capsule itself cannot fit, it keeps the glyph and the description. Remove the refresh button and the "Flit" wordmark from this bar; the Send rail owns look-again.

  Add `GlassMath.collapseProgress(scroll: ScrollState, range: Int): Float` that reads `scroll.value`; keep the LazyList overload. Tests cover a short list (0), a scrolled list (1) and the midpoint.

- [ ] **Step 3: Wire the per-tab scroll**

  Receive passes its column's `ScrollState` (zero when the page fits), Send and Settings pass their `LazyListState` as `TopBarScroll`. A tab change resets the bar to 0 for the incoming tab. Receive at 100% type is a non-scrolling column, so the bar never collapses there.

- [ ] **Step 4: Push Recent**

  `recentOpen` is `rememberSaveable`. The panel enters from the end edge over everything, including the dock, in 260 ms (120 ms fade under reduced motion), and its back button or system back closes it. The panel title is "Recent"; it carries the counts the capsule refuses.

- [ ] **Step 5: Commit**

  Subject: `Open the phone on the beacon and put the ledger behind Recent`. Body: the tab order, the cold start, the shared bar, the capsule, the pushed panel and the notification map.

### Task 7: The beacon

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitMotion.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitValues.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/ui/GlassMathTest.kt`

**Interfaces:**
- Consumes: `state.device`, `state.peers`, `state.transfers`, `state.error`, `state.offer`, `onRestartEngine`, `onOpenRecent`.
- Produces: `ReceiveScreen(state, scroll, onRetryEngine, onOpenRecent, onDismissTransfer)`; the beacon state ladder `starting -> listening -> offer -> receiving -> saved/failed -> down`; `GlassMath.beaconRing(phase: Float): Float`, `GlassMath.receiveFraction(lane)`, `GlassMath.savedLine(files)`.

- [ ] **Step 1: Draw the beacon**

  A 320 dp square holds a 184 dp disc of `GlassThickness.Lens` in a `CircleShape`, the monogram at 64, and a 1 dp accent ring at 92. The square is not clipped; the rings need the room. Below it, the alias in `title` and "Discoverable" with a live accent dot in `label`.

- [ ] **Step 2: Animate the rings and the breath**

  Three rings leave the disc every 1.2 s and live 3.6 s. `beaconRing(phase)` returns radius `92 + 68 * phase` and alpha `0.22f * (1f - phase)`; the Canvas draws three phases offset by one third. The disc breathes `1.0..1.015` over 2.4 s reversed. Under reduced motion, draw one static ring at 92 with 10% alpha and hold scale at 1.

- [ ] **Step 3: Answer peers and offers**

  Under the status line, show up to two chips, each a chrome capsule reading "Alias · nearby"; a third or later collapses to "N devices nearby". When `state.offer != null`, stop the three rings, draw one bright ring at 92, pulse the disc once, and let the consent sheet take over. The beacon itself adds no button for the offer.

- [ ] **Step 4: Carry a receive**

  `activeReceive` is the first transfer with `direction == "receive" && !done`. When it exists, replace the rings with one progress arc from -90 degrees, sweep `receiveFraction(lane)`, in accent; keep the monogram. The status line is "Receiving ${filesDone} of ${files} · ${percent}%". The arc closes at 1.0 and the disc pulses once.

- [ ] **Step 5: Hold the saved line**

  When a receive lane first reports `finished`, remember its ID in `rememberSaveable` (as a `Long`), draw the closed arc, pulse once, fire one confirm haptic, and hold "Saved · N files" for 2.4 s; then the rings resume. Returning to the tab must not replay a completion already held.

- [ ] **Step 6: Keep a failure and a dead engine honest**

  A failed receive lane leaves the arc in `danger`, the status line carries the reason, and one quiet "Open Recent" action opens the panel and dismisses that lane locally; there is no Retry, because a partial save must not be copied twice. When the engine is down (`state.error != null`), stop the rings, still the disc, show the error in `danger`, and put one Retry capsule under it that calls `onRestartEngine`. The full facts live in Settings -> Network. A blank beacon over a dead engine is the one lie this page cannot tell.

- [ ] **Step 7: Layout and scale**

  At 100% the beacon block is centred between the title and the dock and the page does not scroll. At large font scales the column scrolls instead of clipping; the beacon keeps its 320 dp square. Remove the notices card and the ledger from this page entirely; the ledger is Recent.

- [ ] **Step 8: Test the arithmetic**

  Add tests for `beaconRing(0) = 92`, `beaconRing(1) = 160` and alpha monotonicity; `receiveFraction` for zero total (0), partial (0.42) and complete (1); `savedLine(3) == "Saved · 3 files"` and the singular. Run `:app:testDebugUnitTest`.

- [ ] **Step 9: Commit**

  Subject: `Make Receive a beacon that answers events`. Body: the disc, the rings, the breath, the peer chips, the offer handover, the receive arc, the saved hold, the failure line and the dead-engine state.

### Task 8: The Send palette

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/SendScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitIcons.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/TransferDock.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`

**Interfaces:**
- Consumes: the existing pickers, `onAddFolder`, `onAddText`, `onShare`, `onStopShare`, `onToggle`, `onAddress`, `onSend`.
- Produces: `SendScreen(state, listState, railFocusAt, onPickFiles, onPickPhotos, onAddFolder, onAddText, onPaste, onAppLocked, onLookAgain, onToggle, onAddress, onShare, onStopShare, onSend, onOpenTray, ...)`; six intent tiles; the destination rail; the global mini player.

- [ ] **Step 1: Add the glyphs**

  Add `FileGlyph`, `PhotoGlyph`, `TextGlyph`, `PasteGlyph`, `FolderGlyph`, `AppGlyph` and a small `LockGlyph` to `FlitIcons.kt`, drawn with the same 1.6 dp rounded strokes as the existing set. The App glyph has a diagonal strike through it; the lock badge is separate.

- [ ] **Step 2: Draw the destination rail**

  A `LazyRow` of 92 dp glass cards above the palette. Each card holds a monogram, the alias and a status dot; selected cards are washed in accent and ringed at 1.5 dp. A trailing circular look-again button calls `onLookAgain`. At zero peers the rail is one card: "No one nearby yet", a sentence about being on the same Wi-Fi, and a quiet "Send to an address" action. `railFocusAt` is an Int the shell bumps when the mini player asks for a destination; `LaunchedEffect` animates the rail to item 0.

- [ ] **Step 3: Draw the six tiles**

  A 2-column grid of 1:1.15 glass tiles, 12 dp gutter, 24 dp radius. Each tile has a 44 dp glyph well, a `label` name and a `footnote` line from the spec. Files is the document picker. Photos uses `PickMultipleVisualMedia` and needs no permission. Text opens the message dialog. Paste reads the clipboard once and classifies it. Folder is the tree picker. App keeps full visual weight, carries a lock badge, has its glyph struck through, and on tap says "Apps are still being built."; it reads no package list and asks for no permission.

- [ ] **Step 4: Read the clipboard once**

  Add `screens/Clipboard.kt` with:
  ```kotlin
  internal sealed interface ClipboardPayload {
      data class Text(val text: String) : ClipboardPayload
      data class File(val uri: Uri) : ClipboardPayload
      data object Empty : ClipboardPayload
  }
  internal fun readClipboard(context: Context): ClipboardPayload
  ```
  Text becomes a text payload; a content URI becomes a file payload; anything else is `Empty` and says "The clipboard is empty." Use `ClipboardManager.primaryClip`, never a background read.

- [ ] **Step 5: Make the mini player global**

  Move `PayloadStrip` into `TransferDock.kt` and render it in the shell above the dock, so a staged payload survives a tab change. It is 56 dp, glass, 8 dp above the dock or above the update chip when both are present. It shows a glyph, "N items · size" and one Send capsule. Tapping the strip opens the tray sheet with the rows, sizes and remove buttons; the tray's Send is live only with a destination, otherwise it says "Choose a device" and switches to Send with `railFocusAt++`.

- [ ] **Step 6: Make the strip the transfer**

  A send in flight turns the strip into a 2 dp accent progress line, the phase sentence and a tabular percentage. Tapping expands the transfer card. Completion swaps the strip for a 2.4 s "Sent" with the drawn check, then it leaves. A failure keeps the strip with the reason and Retry. The existing `TransferPanel`, lanes, retry and browser share keep their copy and behaviour and move onto the new material.

- [ ] **Step 7: Prove it on the emulator**

  Install the debug build and check: each of Files, Photos, Text, Paste and Folder stages the right payload; an empty clipboard says so; App says the line and stages nothing; the strip survives a tab change; the tray opens from the strip; Send is inert without a destination; a send turns the strip into progress and ends in "Sent".

- [ ] **Step 8: Commit**

  Subject: `Turn Send into a palette of intents`. Body: the rail, the six tiles, the clipboard rule, the locked App tile, the global mini player and the strip's transfer states.

### Task 9: Settings, eight categories

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/SettingsScreen.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/SettingsPanels.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/Dialogs.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/MainActivity.kt`

**Interfaces:**
- Consumes: every setter from Task 4, `resetIdentity`, `checkForUpdates` (Task 13), the existing folder picker and `forgetTrusted`.
- Produces: `SettingsScreen(state, listState, onRename, onSetTheme, onSetDesign, onSetReduceMotion, onSetHaptics, onSetConfirmSend, onSetRememberDevice, onSetKeepAwake, onSetNotifyTransfers, onSetCheckUpdates, onSetAutoAccept, onChooseFolder, onForgetFolder, onForgetTrusted, onResetIdentity, onCheckUpdate, onSay)`; `TrustedPanel`, `NetworkPanel` and `ResetIdentityDialog` in `SettingsPanels.kt`.

- [ ] **Step 1: Build the identity block and the category cards**

  The first category opens with a 62 dp monogram, the alias, the short fingerprint and "This device", then the rows. Eight cards follow: This phone, Receiving, Sending, Appearance, Network, Updates, Privacy, About. Sentence-case group headers, inset cards at 24 dp radius, 56 dp rows. One card never uses more than three type sizes.

- [ ] **Step 2: Wire the rows**

  This phone: Name (Change), Fingerprint (Copy), Trusted devices (opens panel), Reset identity (confirm, then `onResetIdentity`). Receiving: Accept without asking, Save to (Choose/Forget), Notify when a transfer ends (default on; asks the system permission when switched on if never answered; on 13+ a refusal shows here with a link to Flit's notification settings), Keep the screen awake. Sending: Confirm before sending, Remember the last device. Appearance: Theme segmented System/Light/Dark, Palette tiles, Reduce motion, Haptics. Network: Address with Copy, Discovery as a fact, Network check. Updates: Check at launch, Check now, Version. Privacy: Forget all trusted devices (confirm), Clear sent history. About: Source code, License, Copy diagnostics.

- [ ] **Step 3: Add the panels**

  `SettingsPanels.kt` holds a full-height `SettingsSheet` with a back button and a title, used by Trusted devices and Network check. Trusted lists name and short fingerprint with a Forget action; an empty state says "No device is trusted yet." Network check shows the Wi-Fi interface, whether the multicast lock is held, the peers heard, and `lastError`; a missing fact says "Not known". `ResetIdentityDialog` spells out that every other device will meet a stranger and must be trusted again; its confirm is the only way to call `onResetIdentity`.

- [ ] **Step 4: Make every status row a fact**

  Discovery reads "Ready on this Wi-Fi", "Multicast is blocked" or "Discovery is off" with a dot, and has no switch. Version reads `0.5.0 (7)` from `BuildConfig`. Copy diagnostics copies version, build, ABI, multicast state, address, peer count and last error as plain text. The App tile remains the only locked control in the product.

- [ ] **Step 5: Prove persistence and actions**

  Restart the app and check every value; pick a receive folder and restart; switch to dark and restart; reset identity only after the confirm; check that Forget removes one key and Forget all empties the list; confirm that Clear sent history clears the lanes but not the received ledger.

- [ ] **Step 6: Commit**

  Subject: `Give the phone a settings surface worth opening`. Body: the eight categories, every row's effect, the panels, the fact rows, the reset confirm, the notification permission state and the diagnostics string.

### Task 10: The dock, held

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitControls.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitGlass.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/GlassMath.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/ui/GlassMathTest.kt`

**Interfaces:**
- Consumes: `FlitTab`, `FlitHaptics`, `rememberReduceMotion`.
- Produces: `BottomBar(active, haptics, onSelect, modifier)` at 68 dp with the hold-and-slide lens; `GlassMath.dockIndex(x, inset, slotWidth, count): Int`, `GlassMath.dockCancel(dragY, threshold): Boolean`, `FlitHaptics.longPress(view)` and `FlitHaptics.scrub(view)`.

- [ ] **Step 1: Put the arithmetic in `GlassMath`**

  ```kotlin
  fun dockIndex(x: Float, inset: Float, slotWidth: Float, count: Int): Int =
      (((x - inset) / slotWidth).toInt()).coerceIn(0, count - 1)

  fun dockCancel(dragY: Float, threshold: Float): Boolean = dragY < -threshold
  ```

  Tests: left edge, exact boundary, right edge, above and below the cancel threshold.

- [ ] **Step 2: Grow the bar and keep its semantics**

  The capsule grows from 64 to 68 dp, inset 20 dp from the sides and 12 dp above the navigation bar, with three equal slots, a wash pill on the selected slot, glyph over a 10 dp label. The three children stay `Role.Tab` with selected state and labels. The lens overlay is `clearAndSetSemantics {}` so TalkBack does not see a fourth control.

- [ ] **Step 3: Detect the hold without stealing the tap**

  Put `detectDragGesturesAfterLongPress` on the bar's parent. A tap never reaches the long-press timeout, so the child's tap still switches. On long press: compress the bar to 0.985, lift the selected glyph into a 56 dp lens 14 dp above the bar at 1.12 scale with its label, set `scrubbing = true`, and fire one `longPress` haptic. The lens's x is the pointer's x, not an animation.

- [ ] **Step 4: Slide and commit**

  On drag, update the lens x and compute the destination with `dockIndex`. Crossing an index moves the pill with the `pill` spring, scales the destination glyph to 1.08, tints it accent, and fires one scrub tick if haptics are on. While the finger is between slots, scale the pill's X by up to 1.12 so it stretches rather than jumps. On release: if `dockCancel`, fade the lens and keep the old tab; otherwise shrink the lens into its slot over 160 ms and call `onSelect` once. Under reduced motion the lens appears and moves without scale or float, the pill snaps, and the page cuts.

- [ ] **Step 5: Layout the overlay without clipping**

  Wrap the bar in a `Box` tall enough for the lens (bar height + 72 dp), aligned bottom. The bar itself keeps its glass and shadow; the lens draws in the same box above it. The parent must not clip the lens; set `clip = false` on the graphics layer or use a sibling overlay.

- [ ] **Step 6: Prove it**

  On the emulator: a tap switches; a 500 ms hold lifts the lens; a horizontal drag changes the destination with a tick; release commits; a vertical drag past 48 dp cancels; TalkBack sees three tabs with selected state. Run `:app:testDebugUnitTest`.

- [ ] **Step 7: Commit**

  Subject: `Let the dock be held and scrubbed`. Body: the hold, the lens, the slide, the pill stretch, the cancel, the tap fallback, the TalkBack result and the reduced-motion behaviour.

### Task 11: Recent, the record

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/RecentPanel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/ReceiveScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`

**Interfaces:**
- Consumes: the ledger helpers from `ReceiveScreen.kt`, `state.copies`, `state.receiveTreeName`, `state.transfers`, `onRemoveReceived`, `onFileActions`, `onDoneReceiving`.
- Produces: `RecentPanel(state, onDismiss, onFileActions)`; received ledger first, grouped by day, then "Sent from this phone"; the note line and empty state from the spec; counts in the panel header.

- [ ] **Step 1: Swap the order**

  Received is the first group, still grouped by day with sticky day headers. "Sent from this phone" follows, newest first, with the session lanes. The panel header says "Recent" and carries "N received · M sent" as a fact; the note line reads "What has landed on this phone, and what this session sent." The empty state keeps "Nothing has crossed yet".

- [ ] **Step 2: Keep the row actions**

  A received row still opens its file actions (Open, Share, Delete) through `onFileActions`; the where-did-it-go sentence stays, using `receiveTreeName` and the copies map. A sent row still names the transfer and its state. Remove the old "Back to Flit" icon-only control in favour of a labelled back button with a 48 dp target.

- [ ] **Step 3: Count and scroll**

  The panel scrolls under its own header; its bottom padding clears the navigation bar, not the dock, because the panel covers the dock. At 200% the header count may wrap under the title rather than ellipsize the title.

- [ ] **Step 4: Commit**

  Subject: `Make Recent the record the beacon keeps`. Body: the order, the groups, the counts, the note line, the empty state and the retained row actions.

### Task 12: Consent, transfer and dialogs on the new plate

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/ConsentSheet.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/TransferDock.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/screens/Dialogs.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/ui/FlitGlass.kt`

**Interfaces:**
- Consumes: the new material and motion tokens.
- Produces: the consent sheet, the transfer card and every dialog on 30-32 dp plates with the spec's scale and scrim; the completion moment at 260 ms after a 120 ms beat.

- [ ] **Step 1: Retime the consent sheet**

  Keep the custom dialog, the slide-up on `sheet`, the monogram, the alias, up to four items, the total and the 60 s line. Give it a 36 dp top radius, a slightly larger title and the new scrim at 34%. It still cannot be dragged away; the countdown still shrinks because it carries information.

- [ ] **Step 2: Make the transfer card the expanded mini player**

  The card gains the phone's progress track, the same phase sentence and a tabular percentage; it carries sends only, because a receive is already the beacon. Keep cancel, retry, dismiss and the browser share.

- [ ] **Step 3: Move dialogs to the new plate**

  Rename, file actions, message and address dialogs: 30 dp radius, scale 0.97 to 1 over 200 ms, fade, 34% scrim, no drag. Buttons become capsules; destructive actions use `danger` and keep their confirm.

- [ ] **Step 4: Commit**

  Subject: `Bring the question, the transfer and the dialogs onto the new plate`. Body: the consent sheet, the expanded card, the dialog plate, the scrim and the completion timing.

---

## Part D - The phone update path

### Task 13: Check, verify and hand over an APK

**Files:**
- Create: `apps/android/app/src/main/java/dev/flit/android/UpdateCheck.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/screens/UpdateSheet.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeViewModel.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/MainActivity.kt`
- Modify: `apps/android/app/src/main/java/dev/flit/android/Store.kt`
- Modify: `apps/android/app/src/main/res/xml/file_paths.xml`
- Modify: `apps/android/app/build.gradle.kts`
- Test: `apps/android/app/src/test/java/dev/flit/android/UpdateManifestTest.kt`

**Interfaces:**
- Consumes: `BuildConfig.UPDATE_MANIFEST_URL`, the existing FileProvider authority `dev.flit.android.fileprovider`, `REQUEST_INSTALL_PACKAGES`.
- Produces: `UpdateManifest.parse(raw): Manifest?`, `UpdateManifest.newer(manifest, currentCode): AndroidRelease?`; `HomeState.update: UpdateUi`, `updateDismissed: Boolean`; `checkForUpdates()`, `dismissUpdate()`, `downloadUpdate()`, `retryUpdate()`; `UpdateSheet(state, onDownload, onNotNow, onInstall, onOpenSettings)`; `UpdateChip`.

- [ ] **Step 1: Turn on the build field and the cache path**

  In `build.gradle.kts`:
  ```kotlin
  buildFeatures { compose = true; buildConfig = true }

  val manifestUrl = providers.gradleProperty("flit.updateManifest").orNull
      ?: "https://github.com/rudra-th/Flit/releases/latest/download/latest.json"

  defaultConfig {
      buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$manifestUrl\"")
  }
  ```

  A debug build can pass `-Pflit.updateManifest=file:///sdcard/Android/data/dev.flit.android/files/latest.json`; the field is debug-overridable only and never user-editable. Add `<cache-path name="updates" path="updates/" />` to `file_paths.xml`. Do not add a permission; the manifest already declares the three needed.

- [ ] **Step 2: Parse and compare on a plain JVM**

  ```kotlin
  internal data class AndroidRelease(
      val version: String,
      val versionCode: Long,
      val size: Long,
      val url: String,
      val sha256: String,
  )
  internal data class Manifest(val version: String, val android: AndroidRelease?)
  internal object UpdateManifest {
      fun parse(raw: String): Manifest?
      fun newer(manifest: Manifest, currentCode: Long): AndroidRelease?
  }
  ```

  `newer` compares `versionCode`, never the version string. Missing `platforms.android` is not an error: it returns null. A malformed entry returns null, not a crash. Tests cover a good manifest, a missing Android block, a string versionCode, a bad hash and an older code.

- [ ] **Step 3: Fetch and verify**

  `UpdateCheck.check(currentCode)` does one HTTPS GET (or `file:` in a debug build) with no identifier, parses, and returns the newer release. `download(release, onProgress)` writes to `cache/updates/<name>.part`, updates progress on a background thread, computes SHA-256 with `MessageDigest`, compares case-insensitively, and only then renames to `cache/updates/Flit-<version>.apk`. A mismatch deletes the temp file and throws a sentence: "The download did not match its checksum, so nothing was installed." A network failure says nothing was changed.

- [ ] **Step 4: Publish the update state**

  Add:
  ```kotlin
  sealed interface UpdateUi {
      data object Idle : UpdateUi
      data object Checking : UpdateUi
      data object Newest : UpdateUi
      data class Found(val release: AndroidRelease) : UpdateUi
      data class Downloading(val downloaded: Long, val total: Long?) : UpdateUi
      data class Ready(val path: String, val release: AndroidRelease) : UpdateUi
      data class Failed(val reason: String) : UpdateUi
  }
  ```
  `start()` schedules one check after the settings are applied, when `checkUpdates` is true. A "Check now" calls the same path. `Not now` sets `updateDismissed = true` for this session. The launch check never blocks the receiver.

- [ ] **Step 5: Draw the chip and the sheet**

  When `Found` and not dismissed, a glass chip floats above the mini player and the dock: "Flit <version> is ready". Tapping opens `UpdateSheet`: version, size, "Read the notes" (the release page), Download and install, Not now. Downloading shows progress; failure shows the reason with Retry; a no-Android manifest is silent. If `canRequestPackageInstalls()` is false, the button opens the per-app allow screen first and returns to the sheet. The sheet says plainly that the first install carries Android's "install unknown apps" prompt.

- [ ] **Step 6: Hand over only the verified file**

  After `Ready`, the UI builds the FileProvider URI for the final file and starts `Intent.ACTION_VIEW` with `application/vnd.android.package-archive` and `FLAG_GRANT_READ_URI_PERMISSION`. It must never point at the `.part` name. Once the installer starts, mark the update as installed so a returning activity does not launch it twice. Android verifies the signing key itself.

- [ ] **Step 7: Prove the four cases locally**

  Build a debug APK with a local manifest one `versionCode` ahead. Push the manifest and a signed APK to the app's external files directory. Check: the chip and sheet appear; a wrong hash installs nothing and says why; a manifest without `android` is silent; an older code is silent; the real APK reaches the system installer and installs over the old build. Run `UpdateManifestTest` and `:app:testDebugUnitTest`.

- [ ] **Step 8: Commit**

  Subject: `Let the phone check for its own update and hand it over`. Body: the build field, the manifest shape, the versionCode compare, the temp-name order, the checksum, the FileProvider path, the sheet, the settings switch and the four proven cases.

---

## Part E - Desktop

### Task 14: A second material pass for the window

**Files:**
- Modify: `apps/desktop/src/styles.css`

**Interfaces:**
- Consumes: the current token block and every existing class.
- Produces: new light and dark token blocks, the three-bloom field with inline SVG grain, `backdrop-filter` surfaces with the 0.4.0 fallback, the new type scale, 32/24/36/full radii, 22/20/56/30/12 spacing, two shadows, and the reduced-motion rule.

- [ ] **Step 1: Replace the token block, not the classes**

  Use the same values as the phone: ground `#E7ECEF` / `#080A0C`, accent `#0B6B4F` / `#4FD6A9`, ink `#14171B` / `#F2F4F6`, ink2 `#3D454D` / `#AFB7C0`, ink3 `#59626C` / `#8C969F`, danger `#B3261E` / `#FF8A80`. Desktop fills are chrome white 52%, panel 58%, sheet 68% light; 8%, 10%, 14% dark. Add the radii and spacing variables. Keep `--mono` and the system sans.

- [ ] **Step 2: Draw the field**

  Put a fixed `body::before` behind the app: `--ground`, three radial blooms at the phone's alphas, and an inline SVG `feTurbulence` data URI at 2.2% opacity. No request, no asset, no animation. `.app` becomes transparent. Under `@supports not (backdrop-filter: blur(1px))`, raise the fills to the phone's values.

- [ ] **Step 3: Apply vibrancy where it is fixed**

  The title bar, panels, the Preferences window and dialogs use `backdrop-filter: blur(28px) saturate(1.6)`, a 1 px lit top edge, the two shadows and the white sheen. Rows inside a long list stay flat. Never apply a blur to a scrolling row.

- [ ] **Step 4: Retune the type and the page**

  Display 30/36, title 24/30, headline 18/24, body 15.5/23, footnote 13/18, label 12/16, micro 10.5/14. The content column keeps 24/32 padding and a 1120 px maximum; cards go to 24 px radius, 20 px padding, 56 px rows, 30 px section gaps. The page title is 30 px and collapses into the 58 px bar.

- [ ] **Step 5: Reduced motion**

  ```css
  @media (prefers-reduced-motion: reduce) {
    *, *::before, *::after { transition-duration: 0.01ms !important; animation-duration: 0.01ms !important; }
  }
  :root.reduce-motion *, :root.reduce-motion *::before, :root.reduce-motion *::after {
    transition-duration: 0.01ms !important;
    animation-duration: 0.01ms !important;
  }
  ```

  Entrances use `cubic-bezier(0.22, 1, 0.36, 1)`, exits `cubic-bezier(0.4, 0, 0.2, 1)`, transform and opacity only; press scale 0.985 on pointer-down; nothing loops.

- [ ] **Step 6: Commit**

  Subject: `Give the desktop the second material`. Body: the new tokens, the field, the grain, the vibrancy and its fallback, the type scale, the radii and spacing, and the reduced-motion rule.

### Task 15: Renderer preferences and the pre-paint theme

**Files:**
- Create: `apps/desktop/src/lib/prefs.ts`
- Create: `apps/desktop/src/lib/theme.ts`
- Modify: `apps/desktop/index.html`
- Modify: `apps/desktop/src/App.tsx`

**Interfaces:**
- Produces: `Prefs`, `DEFAULT_PREFS`, `PREFS_KEY = "flit.prefs.v1"`, `loadPrefs()`, `savePrefs(prefs)`, `updatePrefs(patch)`; `ThemeChoice`, `resolveTheme(choice)`, `applyTheme(choice)`, `applyReduceMotion(on)`; App state `prefs` and an `editPrefs` callback. These are renderer-owned; no Rust command.

- [ ] **Step 1: Write `prefs.ts`**

  ```ts
  export type ThemeChoice = "system" | "light" | "dark";
  export interface Prefs {
    theme: ThemeChoice;
    reduceMotion: boolean;
    askBeforeSending: boolean;
    rememberDevice: boolean;
    openFolderAfterReceive: boolean;
    lastDevice: string | null;
  }
  export const PREFS_KEY = "flit.prefs.v1";
  export const DEFAULT_PREFS: Prefs = {
    theme: "system", reduceMotion: false, askBeforeSending: false,
    rememberDevice: false, openFolderAfterReceive: false, lastDevice: null,
  };
  export function loadPrefs(): Prefs;
  export function savePrefs(prefs: Prefs): void;
  export function updatePrefs(patch: Partial<Prefs>): Prefs;
  ```

  `loadPrefs` merges over defaults and ignores a bad blob. `savePrefs` writes JSON and catches quota errors.

- [ ] **Step 2: Write `theme.ts`**

  `resolveTheme("system")` uses `matchMedia("(prefers-color-scheme: dark)")`. `applyTheme` sets `document.documentElement.dataset.theme` and the `meta[name=theme-color]`. `applyReduceMotion` toggles the `reduce-motion` class. Both are idempotent.

- [ ] **Step 3: Put the decision before first paint**

  Add a small inline script in `<head>` before the stylesheet loads. It reads `flit.prefs.v1`, resolves System against the media query, sets `data-theme`, adds `reduce-motion` when set, and wraps everything in `try/catch`. It must not import a module. Set the default `<meta name="theme-color">` to `#E7ECEF`.

- [ ] **Step 4: Wire App**

  ```ts
  const [prefs, setPrefs] = useState(loadPrefs);
  const editPrefs = useCallback((patch: Partial<Prefs>) => {
    setPrefs((current) => {
      const next = { ...current, ...patch };
      savePrefs(next);
      return next;
    });
  }, []);
  useEffect(() => applyTheme(prefs.theme), [prefs.theme]);
  useEffect(() => applyReduceMotion(prefs.reduceMotion), [prefs.reduceMotion]);
  ```

  Keep the system media query as a listener only for `theme === "system"` so the window follows the OS without a restart.

- [ ] **Step 5: Check the flash and the split**

  In the browser, set each theme, reload, and confirm the first frame is already correct. Confirm no `invoke` was added for any renderer preference. Run `npm run build`.

- [ ] **Step 6: Commit**

  Subject: `Own the desktop's appearance in the renderer`. Body: the preference module, the theme resolution, the pre-paint script, the reduce-motion class and the rule that these do not become shell settings.

### Task 16: The title bar, the collapse and the update chip

**Files:**
- Modify: `apps/desktop/src/components/TopBar.tsx`
- Modify: `apps/desktop/src/App.tsx`
- Modify: `apps/desktop/src/styles.css`

**Interfaces:**
- Consumes: `UpdateState` from App, the page title and the scroll position.
- Produces: `TopBar({ view, title, collapsed, status, sheetOpen, update, onOpenUpdate, onChange, onOpenIdentity })`; a 58 px glass bar; a quiet update chip "`<version>` is available" when `update.state === "found"`; the chip opens Preferences on Updates.

- [ ] **Step 1: Add the collapsed title**

  `App.tsx` tracks `collapsed` from the `.content` scroll event (threshold 12 px) and resets it on view change. `TopBar` renders the page title in a small chrome slot only while collapsed; the page keeps its own large `h1`. The bar stays 58 px and remains the drag region.

- [ ] **Step 2: Add the update chip**

  Render it before the identity chip only when `update.state === "found"`. It is a small accent-washed capsule; its label is "`<version>` is available"; its accessible name says "Open Preferences to update to `<version>`". It must not download anything.

- [ ] **Step 3: Make the bar's right side stable**

  The order is update chip, identity chip, window controls. With no update the identity chip does not move. The window controls keep their current behaviour, including close-to-tray.

- [ ] **Step 4: Prove the demo**

  Run `npm run dev`, open `?demo=update`, and check the chip appears and opens Preferences on Updates. Check the collapse at 1040x760 and 1440x900.

- [ ] **Step 5: Commit**

  Subject: `Let the desktop title bar carry the page and the update`. Body: the collapse, the chip, the order of the trailing controls and the demo route.

### Task 17: Preferences, a window with a rail

**Files:**
- Rename: `apps/desktop/src/views/IdentitySheet.tsx` -> `apps/desktop/src/views/Preferences.tsx`
- Modify: `apps/desktop/src/App.tsx`
- Modify: `apps/desktop/src/styles.css`

**Interfaces:**
- Consumes: `status`, `policy`, `devices`, `settings`, `doctor`, `prefs`, `update`, the shell setters, `editPrefs`, `checkForUpdate`, `installUpdate`.
- Produces: `Preferences({ initialCategory, onClose, ... })` with categories This device, Receiving, Sending, Appearance, Network, Updates, Privacy and About; a 210 px rail that becomes horizontal chips below 720 px; the window sized `min(780px, 100vw - 48px) x min(560px, 100vh - 48px)`.

- [ ] **Step 1: Rename with history and replace the shell**

  `git mv apps/desktop/src/views/IdentitySheet.tsx apps/desktop/src/views/Preferences.tsx`. Replace the `Sheet` wrapper with a dialog overlay: scrim, focus trap, Escape to close, focus returns to the identity chip. The panel is centred, not drawn from the end edge. Reuse the existing row helpers where they fit.

- [ ] **Step 2: Build the rail and the pane**

  The rail lists the eight categories; the pane scrolls independently. The default category is This device, or Updates when the identity chip's update link opened it. Below 720 px the rail becomes a horizontal strip of chips above the pane, so the window's 640 px minimum still fits. The network pane embeds `DoctorView` as it does today.

- [ ] **Step 3: Fill the categories**

  This device: Name, Fingerprint, Listening, Receive folder, Device type. Receiving: Accept every device, Tell me when a file arrives, Trusted devices with Forget, Open the folder when a transfer finishes. Sending: Ask before sending, Remember the last device. Appearance: Theme segmented, Reduce motion. Network: Discovery switch, Ports form, Doctor. Updates: Look for new versions, status and Check now, Install when found. Privacy: Clear history with confirm, Forget all trusted (loop the existing per-device forget), Copy diagnostics. About: Version, Protocol, License, Source code.

- [ ] **Step 4: Keep the shell/renderer line**

  Every row in This device, Receiving's first three, Network, Updates and the clear-history action is shell-owned. Appearance, Ask before sending, Remember the last device and Open the folder are `editPrefs`. No new `invoke` for those four. Trusted devices stays shell/policy. `autostart` is not shown.

- [ ] **Step 5: Wire the four behaviours**

  - `askBeforeSending`: wrap `send` in App with a confirm dialog showing items, destination and total; only the confirm calls the existing send body.
  - `rememberDevice`: when a peer is selected, write its fingerprint to `prefs.lastDevice`; when peers change and nothing is selected, preselect the matching peer, on top of the existing sole-peer rule.
  - `openFolderAfterReceive`: on a `finished` event with `direction === "receive"`, call `live.openReceiveFolder()`.
  - `theme`/`reduceMotion`: already applied in Task 15.

- [ ] **Step 6: Prove it**

  Open Preferences from the identity chip and from the update chip; check every category at 1040x760 and 640x520; check that Escape returns focus; check that each renderer preference survives a reload and each shell setting survives a restart.

- [ ] **Step 7: Commit**

  Subject: `Turn the desktop identity sheet into Preferences`. Body: the rail, the eight categories, the window dimensions, the focus behaviour, the renderer/shell split and the four behaviours.

### Task 18: Send and History on the new material

**Files:**
- Modify: `apps/desktop/src/views/SendView.tsx`
- Modify: `apps/desktop/src/views/HistoryView.tsx`
- Create: `apps/desktop/src/components/MessageDialog.tsx`
- Modify: `apps/desktop/src/App.tsx`
- Modify: `apps/desktop/src/styles.css`

**Interfaces:**
- Consumes: `onAdd`, `onAddFolder`, `onAddText`, `onPaste`, `onShare`.
- Produces: four intent chips (Files, Folder, Message, Paste) plus "Share in a browser" as the quiet fifth; a Message dialog; a History filter segmented control and a clear-history confirm; the table repainted, not restructured.

- [ ] **Step 1: Replace the scattered title actions**

  One row of four chips above the tray: Files (`onAdd`), Folder (`onAddFolder`), Message (opens `MessageDialog`), Paste (`onPaste`). "Share in a browser" stays a quiet fifth and keeps its existing states. The chips use the new material; no locked App chip on desktop.

- [ ] **Step 2: Add the Message dialog**

  `MessageDialog` follows `AddressDialog`'s focus and Escape pattern: a textarea, Cancel, Add. Add stages the text through `onAddText`; an empty message does nothing and says nothing.

- [ ] **Step 3: Restyle the tray and the stage**

  The tray keeps its empty drop target and staged rows; the stage keeps its lanes and gains the phone's progress track. The same CSS tokens as the phone; no new component behaviour.

- [ ] **Step 4: Restyle History and add the confirm**

  Keep every column and the responsive collapse. Replace the filter with the segmented control; repaint rows at 56 px with the new type. Clear history opens a confirm dialog that names what will be removed; cancel leaves it. `DoctorView` is repainted by the same CSS, not restructured.

- [ ] **Step 5: Prove the demos**

  `?demo=lanes`, `?demo=offer`, `?demo=share`, `?demo=focus` at 1040x760 and 1440x900 in both themes. A send from the browser demo must still stage, start and finish.

- [ ] **Step 6: Commit**

  Subject: `Put the desktop's Send and History on the new material`. Body: the chips, the Message dialog, the tray and stage, the History filter, the clear confirm and the demo checks.

### Task 19: The launch check, on by default

**Files:**
- Modify: `apps/desktop/src-tauri/src/config.rs`
- Modify: `apps/desktop/src/lib/demo.ts`
- Modify: `apps/desktop/src/App.tsx`
- Modify: `README.md`

**Interfaces:**
- Consumes: the existing updater plugin and `checkForUpdate`.
- Produces: `Settings.updates` default `true`; demo settings `updates: true`; one check after the first frame with no four-second delay; the README sentence rewritten.

- [ ] **Step 1: Flip the Rust default**

  Set `updates: true` in `Default for Settings`, update the doc comment to say the check is on by default and can be turned off in Preferences, and change the config test to assert true. Run `cargo test -p flit-desktop` (or the workspace test command).

- [ ] **Step 2: Match the demo and the UI fallback**

  `DEFAULT_SETTINGS.updates` becomes true. Any `settings ?? {...}` fallback in the renderer also says true.

- [ ] **Step 3: Check after the first frame**

  Remove the 4000 ms timeout. After `settings` arrives and `checkedOnStart` is false, schedule the existing `checkForUpdate` on the next frame (`requestAnimationFrame` or a zero-delay timeout). Keep the once-per-session guard and the manual Check now. A failed check stays quiet in the bar; the reason is visible in Updates.

- [ ] **Step 4: Rewrite the promise**

  README currently says automatic checks are off until turned on. Replace it with: checks are on by default; the request is one HTTPS GET for `latest.json`, carries no identifier and nothing about the machine; it is the only thing Flit does outside the local network; it can be turned off in Preferences; Check now works either way. Put this in the same commit as the default flip.

- [ ] **Step 5: Prove it**

  With `?demo=update`, the chip appears from the demo check. With a real shell and no network, the app opens normally and Updates says the check failed without blocking. Run `npm run build` and `cargo test --workspace`.

- [ ] **Step 6: Commit**

  Subject: `Check for updates when the desktop opens`. Body: the default flip, the launch timing, the quiet failure, the chip and the rewritten promise.

---

## Part F - Release and the record

### Task 20: `latest.json` grows an Android entry

**Files:**
- Modify: `.github/workflows/ci.yml`

**Interfaces:**
- Consumes: the built `out/Flit-<version>-android.apk`.
- Produces: `platforms.android` with `version`, `versionCode`, `size`, `url` and `sha256`; a release that fails if the APK or its hash is missing.

- [ ] **Step 1: Read the code from the APK**

  In the manifest step, locate `aapt` from `$ANDROID_HOME/build-tools/*/aapt` (highest version), run `aapt dump badging` on the APK, and extract `versionCode='([0-9]+)'`. If the APK, `aapt`, or the code is missing, exit non-zero with an `::error::` that names the missing fact. Never guess the code from the tag.

- [ ] **Step 2: Hash and size in the same step**

  ```python
  apk = pathlib.Path("out") / f"Flit-{version}-android.apk"
  digest = hashlib.sha256(apk.read_bytes()).hexdigest()
  manifest["platforms"]["android"] = {
      "version": version,
      "versionCode": int(version_code),
      "size": apk.stat().st_size,
      "url": f"https://github.com/{repo}/releases/download/{tag}/{apk.name}",
      "sha256": digest,
  }
  ```

  The desktop updater ignores the extra key (`RemoteRelease` has no `deny_unknown_fields`); the signature is over the Windows installer, not the JSON. `verify-update-signature.mjs` still guards the embedded signature.

- [ ] **Step 3: Prove it without tagging**

  Run the Python block locally against a built APK and a temp `out/` to confirm the shape and the hash. Then validate the workflow with `actionlint` if available, or a YAML parse. Do not create a tag.

- [ ] **Step 4: Commit**

  Subject: `Publish the Android facts in the update manifest`. Body: the versionCode source, the hash and size, the URL, the failure rule and why the desktop ignores the key safely.

### Task 21: Version 0.5.0

**Files:**
- Modify: `apps/android/app/build.gradle.kts`
- Modify: `apps/desktop/package.json`
- Modify: `apps/desktop/src-tauri/Cargo.toml`
- Modify: `apps/desktop/src-tauri/tauri.conf.json`
- Modify: `Cargo.toml`
- Modify: `Cargo.lock` (by Cargo)

**Interfaces:**
- Consumes: the implementation.
- Produces: `versionName "0.5.0"`, `versionCode 7`, desktop `0.5.0` in all four places, lockfile refreshed.

- [ ] **Step 1: Bump the phone**

  `versionCode = 7`, `versionName = "0.5.0"`.

- [ ] **Step 2: Bump the desktop and the workspace**

  `apps/desktop/package.json` `"version": "0.5.0"`; `apps/desktop/src-tauri/Cargo.toml` `version = "0.5.0"`; `tauri.conf.json` `"version": "0.5.0"`; root `Cargo.toml` `version = "0.5.0"`. Run `cargo check --workspace` to refresh `Cargo.lock`.

- [ ] **Step 3: Check three version readers**

  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:assembleDebug --no-daemon
  & "$env:ANDROID_HOME\build-tools\36.0.0\aapt.exe" dump badging app\build\outputs\apk\debug\app-debug.apk | Select-String "versionCode"
  node -e "console.log(require('./apps/desktop/package.json').version)"
  ```

  Expected: `versionCode='7'`, `versionName='0.5.0'`, and `0.5.0`.

- [ ] **Step 4: Commit**

  Subject: `Call this release 0.5.0`. Body: the four version sites, the code bump and the reason the lockfile moved.

### Task 22: The record tells the truth

**Files:**
- Modify: `README.md`
- Modify: `apps/android/README.md`
- Modify: `docs/verification.md`
- Modify: `site/index.html`
- Modify: `site/package.json` (if it carries a version)

**Interfaces:**
- Consumes: the shipped behaviour.
- Produces: prose and links that name 0.5.0, the beacon page, Recent, the locked App tile, the new settings, the launch check on both apps and the sideload install path.

- [ ] **Step 1: README**

  Update the preview link and asset names to `v0.5.0` / `Flit-0.5.0-*`. Replace the "checks are off until you turn them on" sentence with the true one. Add the phone's launch check and installer hand-off, the consent-limited behaviour, the App placeholder, and the fact that `Receive` is the landing page with `Recent` behind the capsule. Keep the protocol, security and verification sections; update only what changed.

- [ ] **Step 2: Android README**

  Document `versionCode 7`, the update manifest shape, the debug `-Pflit.updateManifest` override, the FileProvider `updates` path, and the local test procedure with `adb push` and `run-as`. State that Play distribution would remove the self-updater.

- [ ] **Step 3: Verification**

  Add the premium-pass checklist: the split parity, the beacon ladder, the dock gesture, the palette, the mini player, every Settings row, the migration, the update cases, both exposures, the material rules, reduced motion/high contrast and the full suite. Distinguish emulator-proven from phone-pending.

- [ ] **Step 4: Site**

  Point every download at `v0.5.0`; update the copy for Receive/Recent, the six intents and the App placeholder, the settings surface, the launch check and the new requirements. Keep the existing honesty about the unsigned Windows installer and the sideloaded APK. Build with `npm --prefix site run build`; grep the output for `releases/download/v0.5.0/`.

- [ ] **Step 5: Commit**

  Subject: `Describe the premium pass as it shipped`. Body: the README promise, the Android build and update notes, the verification record and the landing page.

### Task 23: The full gate and the local release build

**Files:**
- No source changes unless a check fails.

- [ ] **Step 1: Rust and site**

  ```powershell
  cargo fmt --check
  cargo check --workspace --all-targets
  cargo test --workspace
  npm --prefix site run build
  npm --prefix apps/desktop run build
  ```

- [ ] **Step 2: Android**

  ```powershell
  cd apps\android
  $env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"
  .\gradlew.bat :app:testDebugUnitTest :app:lintDebug :app:assembleRelease --no-daemon
  ```

  `:app:assembleRelease` needs the release env; set it in a separate statement from the Gradle call. Verify the APK:
  ```powershell
  & "$env:ANDROID_HOME\build-tools\36.0.0\apksigner.bat" verify --print-certs app\build\outputs\apk\release\app-release.apk
  & "$env:ANDROID_HOME\build-tools\36.0.0\aapt.exe" dump badging app\build\outputs\apk\release\app-release.apk | Select-String "versionCode|versionName"
  ```
  Expected: the Flit release certificate, `versionCode='7'`, `versionName='0.5.0'`.

- [ ] **Step 3: Emulator acceptance**

  Install the debug build on `Pixel_10_Pro`. Walk acceptance items 1-12 in the spec. Capture light and dark screenshots of Receive, Send, Settings, Recent, consent, transfer and the update sheet at 100% and 200% type. With animator scale 0, confirm the beacon is still, the lens still works, the page cuts, and high contrast raises the fills to 94%. Record what only a real phone can prove as pending.

- [ ] **Step 4: Desktop acceptance**

  Run the dev server and the built bundle if Tauri is available. Check 1040x760 and 1440x900 in both themes, every Preferences category, the update chip, the four intent chips, History's clear confirm and the four demo routes.

- [ ] **Step 5: Commit any fixes**

  If a check fails, fix it and commit with a prose subject naming the failed check. Do not amend a green commit into a red one.

- [ ] **Step 6: Push**

  ```powershell
  git push origin main
  ```

  Report the commit, the local artefacts and the remaining phone-only proofs. Stop before any tag or release asset upload and ask for the explicit go.

---

## Release gate

Tagging `v0.5.0` and publishing `latest.json`, the APK, the installer and the site require one explicit yes after Task 23. Until then the signed APK and the desktop bundle are local build artefacts. The site deploy is approved in principle, but if `SURGE_LOGIN`/`SURGE_TOKEN` are absent, report the blocker instead of claiming a deploy.

## Deliberately not doing

No Android backdrop blur, custom font, icon pack, widget, quick-settings tile, share-target change, Play Store work, phone discovery switch, arrival list on Receive, phone "open the folder after a transfer", desktop autostart row, or a control that only displays a fact. The App tile is the only locked control in the product and reads no package list. No new dependency.

## Self-review

- The split is two commits, both before any design edit; the screenshots and the JVM suite are the parity proof.
- Every spec row has an owner: Receive (7), Send (8), Settings (9), dock (10), Recent (11), material (5), motion (5/10/12), desktop (14-19), updates (13/19/20), release (21-23).
- The updater's safety order is explicit: temp name, hash, compare, rename, FileProvider, installer.
- The renderer/shell line is explicit: only `updates` flips in the Rust config, and the four renderer preferences stay in `localStorage`.
- The acceptance's phone-only proofs are not claimed as done by an emulator run.
