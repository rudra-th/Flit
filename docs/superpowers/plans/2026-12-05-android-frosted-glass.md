# Frosted Glass Android Redesign — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Replace the phone's paper-and-ink skin with a frosted-glass material system, a retuned palette and type scale, and a spring-based motion language — without changing any flow, feature, protocol or copy.

**Architecture:** Palette values live as plain ARGB integers in `FlitValues.kt` so a JVM test can prove contrast. `FlitTheme.kt` turns them into Compose colours, type and a `GlassColors` composition local. `FlitGlass.kt` provides the material and motion primitives (`FrostField`, `GlassSurface`, press modifiers, `SheenBar`, `SelectionMark`, haptics, reduced-motion). `HomeScreen.kt` keeps its composables and state, and swaps surfaces and gestures for those primitives one screen at a time.

**Tech Stack:** Kotlin, Jetpack Compose (BOM 2026.06.01), Material 3, JUnit 4, Android Gradle Plugin. No new dependencies.

**Spec:** `docs/superpowers/specs/2026-12-05-android-frosted-glass.md`

## Global Constraints

- `minSdk` 26, `compileSdk` 36, edge-to-edge is already enabled in `MainActivity`.
- No new dependency of any kind. Glass is static gradients plus translucency; there is no backdrop blur.
- No flow, state, protocol, event, string or feature change. The only copy change is the Design setting's description.
- The desktop app is untouched.
- Every colour used by `HomeScreen.kt` comes from `FlitGlassPalette.colors` or `MaterialTheme`. Hex literals are not allowed in `HomeScreen.kt` after Task 3.
- Every animation reads `rememberReduceMotion()` and degrades to an instant change or a fade.
- The TalkBack semantics added in commit `0ba8c64` must survive: icon buttons keep `contentDescription` and `Role.Button`, device rows keep `Role.Checkbox` and selection state, tabs keep `Role.Tab` and selection state, switches and checkboxes keep the row as their label.
- Build from `apps/android` with `$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"` and `.\gradlew.bat :app:<task> --no-daemon`.
- Version stays `0.3.1`. No release, tag or version bump in this plan.
- Commits use a long prose body written to a file and passed with `git commit -F`; no bullets, no `Co-Authored-By`.
- English only. Never name the reference app.

## Review Focus

These are the inputs and conditions most likely to bite a person using this redesign. Each is pinned to the task that owns its code.

1. **Text on the brightest bloom** — a person reading a filename over the green bloom expects the same legibility as on plain ground. Pinned by Task 1's contrast test over all three blooms.
2. **The floating tab bar covering content** — the last ledger row or the send button must never hide behind the bar. Pinned by Task 6's inset check and Task 3/4 content padding.
3. **A short list and the collapsing header** — with three rows the list cannot scroll 48 dp, and the header must still settle at partially collapsed, never flicker. Pinned by Task 1's `collapseProgress` tests and Task 3's reading of the scroll state.
4. **Reduced motion** — the progress sheen and the radar must stop when animations are disabled. Pinned by Task 2's `rememberReduceMotion` and Task 8's audit.
5. **Press feedback destroying semantics** — replacing `clickable`/`selectable`/`toggleable` with press wrappers must not lose checkbox, tab or switch roles. Pinned by Task 4 and Task 6 steps that assert the roles at each call site.

---

### Task 1: Palette as data, and the arithmetic that proves it

**Files:**
- Create: `apps/android/app/src/main/java/dev/flit/android/FlitValues.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/GlassMath.kt`
- Test: `apps/android/app/src/test/java/dev/flit/android/GlassMathTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces: `FlitValues` (opaque `Int` colours and `Float` alphas for both palettes); `GlassMath.blend(Int, Int, Float): Int`, `GlassMath.relativeLuminance(Int): Double`, `GlassMath.contrastRatio(Int, Int): Double`, `GlassMath.collapseProgress(Int, Int, Int): Float`, `GlassMath.staggerDelay(Int, Long, Int): Long`.

- [ ] **Step 1: Write `FlitValues.kt`**

All values opaque ARGB, plus named alphas. These are the shipped values; the theme will read them, so the test is testing production.

```kotlin
package dev.flit.android

/** Every colour the phone paints, as plain ARGB, so the JVM can test it. */
object FlitValues {
    // Light
    val Ground = 0xFFF2F3F5.toInt()
    val BloomAccent = 0xFF0B6B4F.toInt()
    val BloomCool = 0xFF4C7DFF.toInt()
    val BloomWarm = 0xFFC9A227.toInt()
    val GlassWhite = 0xFFFFFFFF.toInt()
    val Ink = 0xFF14161A.toInt()
    val Ink2 = 0xFF4A5158.toInt()
    val Ink3 = 0xFF646C76.toInt()
    val Accent = 0xFF0B6B4F.toInt()
    val Danger = 0xFFB3261E.toInt()
    val DangerSoft = 0xFFFCEBE8.toInt()
    val Caution = 0xFF8A5A00.toInt()
    val Line = 0xFFE3E5E8.toInt()

    // Dark
    val NightGround = 0xFF0C0E11.toInt()
    val NightBloomAccent = 0xFF46CEA3.toInt()
    val NightBloomCool = 0xFF4C7DFF.toInt()
    val NightBloomWarm = 0xFFC9A227.toInt()
    val NightInk = 0xFFEDF0F3.toInt()
    val NightInk2 = 0xFFA5AEB7.toInt()
    val NightInk3 = 0xFF97A1AC.toInt()
    val NightAccent = 0xFF46CEA3.toInt()
    val NightDanger = 0xFFFF8A80.toInt()
    val NightDangerSoft = 0xFF3A1D1A.toInt()
    val NightCaution = 0xFFE0B15C.toInt()
    val NightLine = 0xFF2A2F36.toInt()

    // Alphas
    const val BloomAccentAlpha = 0.09f
    const val BloomCoolAlpha = 0.05f
    const val BloomWarmAlpha = 0.05f
    const val NightBloomAccentAlpha = 0.12f
    const val NightBloomCoolAlpha = 0.08f
    const val NightBloomWarmAlpha = 0.06f
    const val ChromeFillAlpha = 0.55f
    const val PanelFillAlpha = 0.68f
    const val SheetFillAlpha = 0.88f
    const val NightChromeFillAlpha = 0.08f
    const val NightPanelFillAlpha = 0.06f
    const val NightSheetFillAlpha = 0.12f
    const val EdgeTopAlpha = 0.70f
    const val EdgeBottomAlpha = 0.05f
    const val NightEdgeTopAlpha = 0.10f
    const val NightEdgeBottomAlpha = 0.03f
    const val ShadowAlpha = 0.09f
    const val NightShadowAlpha = 0.45f
    const val HighContrastFillAlpha = 0.94f
}
```

- [ ] **Step 2: Write the failing tests**

```kotlin
package dev.flit.android

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GlassMathTest {
    private val white = 0xFFFFFFFF.toInt()

    @Test
    fun half_white_over_black_lands_mid_grey() {
        val mid = GlassMath.blend(white, 0xFF000000.toInt(), 0.5f)
        assertEquals(0x80, (mid ushr 16) and 0xFF, 1)
        assertEquals(0xFF, (mid ushr 24) and 0xFF)
    }

    @Test
    fun black_on_white_is_twenty_one_to_one() {
        assertEquals(21.0, GlassMath.contrastRatio(0xFF000000.toInt(), white), 0.05)
    }

    @Test
    fun every_light_text_tone_clears_four_and_a_half_on_every_bloom() {
        val blooms = listOf(
            FlitValues.BloomAccent to FlitValues.BloomAccentAlpha,
            FlitValues.BloomCool to FlitValues.BloomCoolAlpha,
            FlitValues.BloomWarm to FlitValues.BloomWarmAlpha,
        )
        for ((bloom, alpha) in blooms) {
            val glass = GlassMath.blend(
                white,
                GlassMath.blend(bloom, FlitValues.Ground, alpha),
                FlitValues.PanelFillAlpha,
            )
            assertTrue("ink over $bloom", GlassMath.contrastRatio(FlitValues.Ink, glass) >= 4.5)
            assertTrue("ink2 over $bloom", GlassMath.contrastRatio(FlitValues.Ink2, glass) >= 4.5)
            assertTrue("ink3 over $bloom", GlassMath.contrastRatio(FlitValues.Ink3, glass) >= 4.5)
        }
    }

    @Test
    fun every_dark_text_tone_clears_four_and_a_half_on_every_bloom() {
        val blooms = listOf(
            FlitValues.NightBloomAccent to FlitValues.NightBloomAccentAlpha,
            FlitValues.NightBloomCool to FlitValues.NightBloomCoolAlpha,
            FlitValues.NightBloomWarm to FlitValues.NightBloomWarmAlpha,
        )
        for ((bloom, alpha) in blooms) {
            val glass = GlassMath.blend(
                white,
                GlassMath.blend(bloom, FlitValues.NightGround, alpha),
                FlitValues.NightPanelFillAlpha,
            )
            assertTrue("night ink", GlassMath.contrastRatio(FlitValues.NightInk, glass) >= 4.5)
            assertTrue("night ink2", GlassMath.contrastRatio(FlitValues.NightInk2, glass) >= 4.5)
            assertTrue("night ink3", GlassMath.contrastRatio(FlitValues.NightInk3, glass) >= 4.5)
        }
    }

    @Test
    fun collapse_runs_from_zero_to_one_over_the_range() {
        assertEquals(0f, GlassMath.collapseProgress(0, 0, 48), 0.001f)
        assertEquals(0.5f, GlassMath.collapseProgress(0, 24, 48), 0.001f)
        assertEquals(1f, GlassMath.collapseProgress(0, 48, 48), 0.001f)
        assertEquals(1f, GlassMath.collapseProgress(0, 96, 48), 0.001f)
    }

    @Test
    fun collapse_is_complete_once_the_list_has_scrolled_past_the_first_row() {
        assertEquals(1f, GlassMath.collapseProgress(1, 0, 48), 0.001f)
        assertEquals(0f, GlassMath.collapseProgress(0, 30, 0), 0.001f)
    }

    @Test
    fun stagger_stops_growing_after_six_items() {
        assertEquals(0L, GlassMath.staggerDelay(0))
        assertEquals(120L, GlassMath.staggerDelay(3))
        assertEquals(240L, GlassMath.staggerDelay(6))
        assertEquals(240L, GlassMath.staggerDelay(40))
    }
}
```

- [ ] **Step 3: Run the tests to verify they fail**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "dev.flit.android.GlassMathTest" --no-daemon`
Expected: FAIL with unresolved reference `GlassMath`.

- [ ] **Step 4: Implement `GlassMath.kt`**

```kotlin
package dev.flit.android

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

object GlassMath {
    /** Composite an opaque foreground over an opaque background. Result is opaque. */
    fun blend(foreground: Int, background: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        fun mix(shift: Int): Int {
            val f = (foreground ushr shift) and 0xFF
            val b = (background ushr shift) and 0xFF
            return (f * a + b * (1f - a)).roundToInt()
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    fun relativeLuminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((argb ushr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /** 0 at the top of the list, 1 once [range] pixels have scrolled away. */
    fun collapseProgress(index: Int, offset: Int, range: Int): Float {
        if (index > 0) return 1f
        if (range <= 0) return 0f
        return (offset.toFloat() / range).coerceIn(0f, 1f)
    }

    /** Entrance delay, capped so a long list never becomes a waterfall. */
    fun staggerDelay(index: Int, stepMs: Long = 40L, cap: Int = 6): Long =
        index.coerceIn(0, cap) * stepMs
}
```

- [ ] **Step 5: Run the tests to verify they pass**

Run: `.\gradlew.bat :app:testDebugUnitTest --tests "dev.flit.android.GlassMathTest" --no-daemon`
Expected: PASS, 7 tests.

- [ ] **Step 6: Commit**

Write a prose message explaining why the palette became testable data and what the contrast test proves, then `git commit -F`.

---

### Task 2: Theme and the material primitives

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/FlitTheme.kt`
- Create: `apps/android/app/src/main/java/dev/flit/android/FlitGlass.kt`

**Interfaces:**
- Consumes: `FlitValues`, `GlassMath`.
- Produces:
  - `GlassThickness { Chrome, Panel, Sheet }`
  - `GlassColors(ground, bloomA, bloomB, bloomC, chromeFill, panelFill, sheetFill, highContrastFill, edgeTop, edgeBottom, shadow)`
  - `FlitGlassPalette.colors: GlassColors`
  - `@Composable fun FrostField(modifier: Modifier = Modifier)`
  - `@Composable fun GlassSurface(modifier: Modifier = Modifier, thickness: GlassThickness = GlassThickness.Panel, shape: Shape = RoundedCornerShape(28.dp), content: @Composable ColumnScope.() -> Unit)`
  - `@Composable fun Modifier.pressClick(enabled: Boolean = true, onClickLabel: String? = null, role: Role? = null, onClick: () -> Unit): Modifier`
  - `@Composable fun Modifier.pressSelect(selected: Boolean, enabled: Boolean = true, role: Role? = null, onClick: () -> Unit): Modifier`
  - `@Composable fun Modifier.pressToggle(value: Boolean, enabled: Boolean = true, role: Role? = null, onValueChange: (Boolean) -> Unit): Modifier`
  - `@Composable fun Modifier.pressCombinedClick(enabled: Boolean = true, onClickLabel: String? = null, onClick: () -> Unit, onLongClickLabel: String? = null, onLongClick: () -> Unit): Modifier`
  - `@Composable fun SheenBar(fraction: Float, active: Boolean, modifier: Modifier = Modifier, height: Dp = 8.dp)`
  - `@Composable fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier)`
  - `object FlitHaptics { fun tick(view: View); fun confirm(view: View); fun reject(view: View) }`
  - `@Composable fun rememberReduceMotion(): Boolean`
  - `@Composable fun rememberHighContrast(): Boolean`

- [ ] **Step 1: Rewrite `FlitTheme.kt`**

Replace the private colour constants with `Color(FlitValues.…)`. Keep the `Design` object and the `MaterialTheme` wrapper. Build `GlassColors` per branch:

```kotlin
private val LightGlass = GlassColors(
    ground = Color(FlitValues.Ground),
    bloomA = Color(FlitValues.BloomAccent).copy(alpha = FlitValues.BloomAccentAlpha),
    bloomB = Color(FlitValues.BloomCool).copy(alpha = FlitValues.BloomCoolAlpha),
    bloomC = Color(FlitValues.BloomWarm).copy(alpha = FlitValues.BloomWarmAlpha),
    chromeFill = Color.White.copy(alpha = FlitValues.ChromeFillAlpha),
    panelFill = Color.White.copy(alpha = FlitValues.PanelFillAlpha),
    sheetFill = Color.White.copy(alpha = FlitValues.SheetFillAlpha),
    highContrastFill = Color.White.copy(alpha = FlitValues.HighContrastFillAlpha),
    edgeTop = Color.White.copy(alpha = FlitValues.EdgeTopAlpha),
    edgeBottom = Color.Black.copy(alpha = FlitValues.EdgeBottomAlpha),
    shadow = Color.Black.copy(alpha = FlitValues.ShadowAlpha),
)
```

Dark uses `Night*` values and `Color.Black.copy(alpha = FlitValues.NightShadowAlpha)` for the shadow. Material You derives the same shape from the scheme: ground = `scheme.background`, blooms from `scheme.primary`, `scheme.tertiary`, `scheme.secondary` at the same alphas, fills white at the same alphas in light and black at 0.5× the night alphas in dark.

Retune the type scale exactly to the spec table: display 30/36 −0.6, titleLarge 22/28 −0.4, headlineSmall 17/24 −0.2, body 15/22, bodySmall 13/18 +0.1, labelMedium 12.5/16 +0.3, labelSmall 11/14 +0.4. Remove styles the screen no longer uses only if nothing references them (`grep` first).

Provide the composition local and accessor in the same file:

```kotlin
private val LocalGlassColors = staticCompositionLocalOf { LightGlass }

object FlitGlassPalette {
    val colors: GlassColors
        @Composable get() = LocalGlassColors.current
}
```

- [ ] **Step 2: Implement `FrostField` and `GlassSurface` in `FlitGlass.kt`**

`FrostField` is a full-size `Box` with `drawBehind`: fill `ground`, then three `drawCircle` calls with `Brush.radialGradient(listOf(colour, Color.Transparent))`, centres at roughly (15%, 5%), (105%, 45%) and (35%, 105%) of the size, radii 1.15×, 1.0× and 1.1× the width. It reads no state, so it draws once per size.

`GlassSurface` draws in this order: `shadow(elevation = 24/30/40.dp by thickness, shape = shape, clip = false, ambientColor = shadow, spotColor = shadow)`, then `clip(shape)`, then `background(fill)`, then `border(0.8.dp, Brush.verticalGradient(listOf(edgeTop, edgeBottom)), shape)`. Fill is `when (thickness)` from `GlassColors`; when `rememberHighContrast()` is true, use `highContrastFill` and a 1.dp `edgeTop` border. Content is a `ColumnScope`.

- [ ] **Step 3: Implement the press modifiers**

Each owns `remember { MutableInteractionSource() }`, reads `collectIsPressedAsState()`, and animates scale with `animateFloatAsState(if (pressed) 0.975f else 1f, spring(dampingRatio = 1f, stiffness = 500f))`, applied with `graphicsLayer`. Then delegate to the matching Foundation modifier with that same interaction source and `LocalIndication.current`:

- `pressClick` → `clickable(interactionSource, indication, enabled, onClickLabel, role, onClick)`
- `pressSelect` → `selectable(selected, interactionSource, indication, enabled, role, onClick)`
- `pressToggle` → `toggleable(value, interactionSource, indication, enabled, role, onValueChange)`
- `pressCombinedClick` → `combinedClickable(interactionSource, indication, enabled, onClickLabel, role, onLongClickLabel, onLongClick, onClick)`

- [ ] **Step 4: Implement `SheenBar`, `SelectionMark`, haptics and the two remembered settings**

`SheenBar` draws a capsule track in `accent.copy(alpha = 0.14f)`, a fill of width `fraction * size.width`, and — only when `active && !rememberReduceMotion()` — a 35%-white translating highlight clipped to the fill via `clipRect`, driven by `rememberInfiniteTransition` over 1600 ms linear.

`SelectionMark` is a 26 dp `Canvas`: an `ink3` ring at rest; when selected, an accent circle scales in with `spring(0.78f, 550f)` and a two-segment check draws with `tween(220)`.

`FlitHaptics` calls `view.performHapticFeedback` with `CONFIRM` on API 30+, falling back to `LONG_PRESS`; `REJECT` on API 30+, falling back to `VIRTUAL_KEY`; `tick` uses `TEXT_HANDLE_MOVE`.

`rememberReduceMotion` reads `Settings.Global.ANIMATOR_DURATION_SCALE` and refreshes on `Lifecycle.Event.ON_RESUME`; `rememberHighContrast` reads `Settings.Secure.HIGH_TEXT_CONTRAST_ENABLED` the same way.

- [ ] **Step 5: Build, test and lint**

Run: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug --no-daemon`
Expected: BUILD SUCCESSFUL, all tests pass, 0 lint errors.

- [ ] **Step 6: Commit**

Explain the material system and why the palette is data rather than constants in the theme.

---

### Task 3: The field, the collapsing header, and Received

**Files:**
- Modify: `apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt` (root, `TopBar`, `ReceiveTab`, `DayDivider`, `ReceivedRow`, `Avatar`, `Monogram`)

**Interfaces:**
- Consumes: everything from Task 2.
- Produces: `TopBar(alias, refreshing, showRefresh, listState: LazyListState?, onRefresh, onOpenIdentity)`; `ReceiveTab(state, listState: LazyListState, onActions, askNotices, onAllowNotices)`; `FlitInsets.BarClearance: Dp` (a top-level `val` in `HomeScreen.kt`, 104.dp) used by later tasks.

- [ ] **Step 1: Put the field behind everything**

Replace the root `Surface(color = MaterialTheme.colorScheme.background)` with a `Box(Modifier.fillMaxSize())` containing `FrostField()` and the existing `Column`. Keep the snackbar, dialogs and sheets inside the same `Box`.

- [ ] **Step 2: Make the header collapse**

`TopBar` gains `listState: LazyListState?`. Inside, `val collapse by remember(listState) { derivedStateOf { listState?.let { GlassMath.collapseProgress(it.firstVisibleItemIndex, it.firstVisibleItemScrollOffset, 48) } ?: 0f } }`.

Draw a chrome band behind the row whose alpha is `collapse`, keep `statusBarsPadding()`, and give the title `graphicsLayer { val s = 1f - 0.43f * collapse; scaleX = s; scaleY = s; transformOrigin = TransformOrigin(0f, 0.5f) }`. The refresh control and identity chip stay at their current sizes.

Hoist `val receiveList = rememberLazyListState()` and `val sendList = rememberLazyListState()` in `HomeScreen`, pass the active one to `TopBar` and each tab.

- [ ] **Step 3: Restyle Received**

- Identity block becomes a `GlassSurface` panel with 20 dp padding: the 96 dp `Avatar` ringed by a 1.dp accent-wash circle, "This device" in label style above the name, fingerprint in footnote.
- Discovery becomes a pill row (dot + sentence) using `accent` when listening and `ink3` when not; keep the existing explanatory sentence underneath.
- `LazyColumn` takes `state = listState` and `contentPadding = PaddingValues(bottom = FlitInsets.BarClearance)`.
- `DayDivider` becomes a sticky glass chrome strip: `stickyHeader` with a 28 dp band that fades in as it pins.
- `ReceivedRow` uses `pressCombinedClick`, keeps `onClickLabel`/`onLongClickLabel`, keeps the folder/file distinction, and puts the glyph in a 40 dp accent-wash well.

- [ ] **Step 4: Build and lint**

Run: `.\gradlew.bat :app:compileDebugKotlin :app:lintDebug --no-daemon`
Expected: BUILD SUCCESSFUL, 0 lint errors, and grep confirms no hex colour literals in `HomeScreen.kt`.

- [ ] **Step 5: Commit**

Describe the field, the header, and the Received surface.

---

### Task 4: Send — peers, selection, and the payload dock

**Files:**
- Modify: `HomeScreen.kt` (`SendTab`, `PeerRow`, `SectionHeading`, `SendSlab`, `PayloadRow`, `SlabAction`, `QuietAction`, `Empty`, `SelectionBadge`)

**Interfaces:**
- Consumes: `pressSelect`, `pressClick`, `GlassSurface`, `SelectionMark`, `FlitHaptics`, `GlassMath.staggerDelay`, `FlitInsets.BarClearance`.
- Produces: no signature changes outside the file.

- [ ] **Step 1: Peer rows become selectable glass cards**

`PeerRow` uses `GlassSurface` (Panel, 22 dp) and `Modifier.pressSelect(selected, role = Role.Checkbox, onClick = onToggle)` — the checkbox role and selected state are non-negotiable. Replace `SelectionBadge` with `SelectionMark(selected)` and delete `SelectionBadge`. Keep `Monogram`, the name, and add a status line ("Ready" or "Waiting for you to accept") in footnote. On toggle, call `FlitHaptics.tick(LocalView.current)`.

- [ ] **Step 2: Restyle the tray into a floating dock**

`SendSlab` becomes a `GlassSurface` (Sheet, 28 dp) with a header row ("N items · total"), the payload rows, and a full-width 52 dp accent capsule button (`pressClick`, `Role.Button`, haptic confirm on send). `PayloadRow` keeps its 44 dp remove target and gains `pressClick`. Items animate in with `Modifier.animateItem()` plus `staggerDelay(index)` as an `AnimatedVisibility` delay, capped by the helper.

- [ ] **Step 3: Empty and quiet states**

`Empty` draws the radar at rest, breathing at 0.4 Hz only while `discovering && !rememberReduceMotion()`. `QuietAction` uses `pressClick` and `ink2`.

- [ ] **Step 4: Verify semantics and build**

Run: `git grep -n "Role.Checkbox" -- apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt` and confirm the peer row still declares it. Then `.\gradlew.bat :app:compileDebugKotlin :app:lintDebug --no-daemon`; expect success and 0 errors.

- [ ] **Step 5: Commit**

---

### Task 5: Transfers — the card stops inverting

**Files:**
- Modify: `HomeScreen.kt` (`TransferPanel`, `ProgressTrack`, `SharePanel`, `ErrorPanel`, `StartingRow`)

**Interfaces:**
- Consumes: `GlassSurface`, `SheenBar`, `SelectionMark`-style draw helper is not used here.
- Produces: `ProgressTrack` is deleted; `SheenBar` replaces it.

- [ ] **Step 1: Replace the ink slab**

`TransferPanel` becomes `GlassSurface` (Panel, 28 dp). Headline uses `headlineSmall` in `onBackground`, detail in `ink2`/`Danger`, and the Retry/Done/Cancel buttons stay `TextButton`s but tint `accent` or `ink2` instead of `paper`. Delete the `slab`, `paperText` and `slabDanger` locals.

- [ ] **Step 2: Progress and completion**

Replace the `ProgressTrack` call with `SheenBar(fraction = transfer.fraction, active = transfer.phase == "streaming", modifier = Modifier.fillMaxWidth().padding(end = 12.dp))`, and delete `ProgressTrack`.

When `transfer.finished && transfer.problem == null`, show a 22 dp check that draws over 260 ms after a 120 ms delay, and a one-shot accent halo (alpha 0.18 → 0) over 320 ms. Fire `FlitHaptics.confirm` once, keyed by `transfer.id`. Nothing loops.

- [ ] **Step 3: Share and error panels**

`SharePanel` uses Panel glass with the URL on an accent-wash well; `ErrorPanel` uses Panel glass with `danger` tinting; `StartingRow` uses the chrome material.

- [ ] **Step 4: Build and lint**

Run: `.\gradlew.bat :app:compileDebugKotlin :app:lintDebug --no-daemon`
Expected: success, 0 errors, and `git grep "onBackground" -- HomeScreen.kt` shows no remaining `color = slab` usage.

- [ ] **Step 5: Commit**

---

### Task 6: The floating tab bar

**Files:**
- Modify: `HomeScreen.kt` (root layout, `BottomBar`, `FlitInsets`)

**Interfaces:**
- Consumes: `GlassSurface`, `pressSelect`, `FlitHaptics`.
- Produces: `BottomBar(active, onSelect, modifier: Modifier = Modifier)`.

- [ ] **Step 1: Float the bar**

Root becomes a `Box`; the content `Column` fills it; `BottomBar` is aligned `BottomCenter` with `padding(horizontal = 20.dp)` and `navigationBarsPadding().padding(bottom = 12.dp)`. The snackbar host sits above the bar (bottom padding `FlitInsets.BarClearance`).

`BottomBar` is a `GlassSurface(Chrome, CircleShape)` 64 dp tall with 6 dp inner padding, `BoxWithConstraints` to measure halves, and an accent-wash pill `Box` whose x offset animates with `spring(0.78f, 550f)` between 0 and `maxWidth / 2`. Each item is `pressSelect(selected, role = Role.Tab, onClick = { onSelect(item); FlitHaptics.tick(view) })`.

- [ ] **Step 2: Clear content under the bar**

Confirm both `ReceiveTab` and `SendTab` use `contentPadding = PaddingValues(bottom = FlitInsets.BarClearance)`, and that the payload dock's bottom offset is `FlitInsets.BarClearance`. With the dock present, the list's bottom padding becomes `BarClearance + 96.dp` while the dock is visible.

- [ ] **Step 3: Verify roles and build**

Run: `git grep -n "Role.Tab" -- apps/android/app/src/main/java/dev/flit/android/HomeScreen.kt` (two occurrences expected: the selectable and the press wrapper) and `.\gradlew.bat :app:compileDebugKotlin :app:lintDebug --no-daemon`.

- [ ] **Step 4: Commit**

---

### Task 7: Sheets, dialogs and the consent moment

**Files:**
- Modify: `HomeScreen.kt` (the `ModalBottomSheet` call, `SettingsSheet`, `DesignOption`, `RenameDialog`, `AddressDialog`, `MessageDialog`, `FileActionsDialog`, `OfferSheet`)

**Interfaces:**
- Consumes: `GlassSurface`, `pressClick`, `pressToggle`, `SelectionMark`, `FlitHaptics`, `rememberReduceMotion`.
- Produces: no signature changes outside the file.

- [ ] **Step 1: The settings sheet becomes glass**

Keep `ModalBottomSheet` for its drag-to-dismiss and focus trapping, but set `containerColor = Color.Transparent`, `scrimColor = Color.Black.copy(alpha = 0.32f)`, and a custom drag handle. Inside, wrap `SettingsSheet` in `GlassSurface(Sheet, RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp))` with a 24 dp top padding. Section headings use the label style in `ink3`. Switches keep the whole row as the control (`pressToggle`, `Role.Switch`) and the switch itself stays `onCheckedChange = null` with cleared semantics.

- [ ] **Step 2: The Design choice becomes two tiles**

Replace the two `DesignOption` rows with a `Row` of two `GlassSurface` tiles, each 1:1-ish, showing a small palette swatch (three dots) and its name; selected gets an accent-wash background and a `SelectionMark`. Keep `Role.RadioButton` via a shared `pressSelect(selected, role = Role.RadioButton, onClick = …)`. Change the detail copy for Flit to "Frosted glass, the same on every phone" and for Material You to "Frosted glass in the wallpaper's colours".

- [ ] **Step 3: Dialogs share one shape**

Give every `AlertDialog` `shape = RoundedCornerShape(28.dp)`, `containerColor = FlitGlassPalette.colors.panelFill` composited over a solid ground (use `highContrastFill` when high contrast is on), and `tonalElevation = 0.dp`. Keep all existing button labels, callbacks and the keyboard behaviour.

- [ ] **Step 4: The consent sheet gets its own window**

Convert `OfferSheet` from `AlertDialog` to `Dialog(onDismissRequest = {}, properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false))` containing a `GlassSurface(Sheet, 32 dp)` that is not draggable. Keep the `remember` checkbox, the stalled logic and all callbacks. Add a 2 dp accent line across the top that shrinks from full width to zero over the remaining seconds (information, so it survives reduced motion). Accept is a full-width 52 dp accent capsule; Decline is a text button below it. Entrance: scale 0.96→1, alpha 0→1, 24 dp rise, `spring(0.85f, 380f)`.

- [ ] **Step 5: Build, lint and unit tests**

Run: `.\gradlew.bat :app:compileDebugKotlin :app:testDebugUnitTest :app:lintDebug --no-daemon`
Expected: success, 0 errors.

- [ ] **Step 6: Commit**

---

### Task 8: Motion audit, accessibility, and the record

**Files:**
- Modify: `docs/verification.md`
- Modify: any `HomeScreen.kt` site the audit finds missing motion or semantics

**Interfaces:**
- Consumes: everything.
- Produces: documentation only.

- [ ] **Step 1: Audit every interactive surface**

`git grep -n -E "\.clickable\(|\.selectable\(|\.toggleable\(|combinedClickable\(" -- apps/android/app/src/main/java/dev/flit/android` must return nothing in `HomeScreen.kt`; every hit is a press modifier instead. Confirm each one declares a role and, where it is icon-only, a `contentDescription`.

- [ ] **Step 2: Audit reduced motion**

Confirm the sheen, the radar, the stagger and the sheet springs all branch on `rememberReduceMotion()`. With animator duration scale at 0 (Developer options → Animator duration scale → Off), the app must still change state instantly and show no moving highlight.

- [ ] **Step 3: Audit high contrast**

Turn on Settings → Accessibility → High contrast text and confirm glass panels become near-opaque with a defined edge, and every text pair still reads.

- [ ] **Step 4: Record what changed, and what is not proven**

Add a section to `docs/verification.md`: the palette and contrast test, the material system, the motion tokens, the reduced-motion and high-contrast behaviour, and an explicit line that the visual and TalkBack passes on hardware are still outstanding until the user's test session. Do not claim a screenshot or a listen-through that has not happened.

- [ ] **Step 5: Full verification**

Run from `apps/android`:

```
.\gradlew.bat :app:assembleDebug :app:testDebugUnitTest :app:lintDebug --no-daemon
```

Expected: BUILD SUCCESSFUL, all unit tests pass, 0 lint errors. Then install on the connected phone if it is attached (`adb install -r app/build/outputs/apk/debug/app-debug.apk`) and look at both tabs, the settings sheet and a transfer card. If the phone is not attached, say so — the visual pass stays open rather than being claimed.

- [ ] **Step 6: Commit**

---

## Self-review

- **Spec coverage:** palette (§Palette → Task 1/2), type (§Type → Task 2), shape/material (§Shape → Task 2), field (§The field → Task 2/3), header, Receive, Send, Share, Settings, consent, tab bar, dialogs (§Screens → Tasks 3–7), motion and reduced motion (§Motion → Tasks 2, 4, 5, 8), code layout (§What changes → Tasks 1–8), acceptance (§Acceptance → Task 8).
- **Type consistency:** `GlassThickness`, `GlassColors`, `FrostField`, `GlassSurface`, `pressClick/Select/Toggle/CombinedClick`, `SheenBar`, `SelectionMark`, `FlitHaptics`, `rememberReduceMotion`, `rememberHighContrast`, `FlitInsets.BarClearance` are named once in Task 2/3 and used with those exact names later.
- **Review Focus:** bloom contrast (Task 1 test), bar overlap (Task 6 step 2), short-list collapse (Task 1 test + Task 3 clamp), reduced motion (Task 2 + Task 8), semantics under press wrappers (Task 4 step 4, Task 6 step 3).
- **Proportion:** the plan documents interfaces, values and the one algorithm (`GlassMath`); composable bodies are left to the implementer.
