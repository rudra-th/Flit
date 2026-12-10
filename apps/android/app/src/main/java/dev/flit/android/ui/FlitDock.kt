package dev.flit.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The three panels: this phone's presence, sending something, and the device. */
internal enum class FlitTab(val label: String) {
    Receive("Receive"),
    Send("Send"),
    Settings("Settings"),
}

private val DockHeight = 64.dp
private val DockPad = 6.dp
private val IndicatorRadius = 22.dp
private const val MaxMagnify = 0.30f

/**
 * One floating glass capsule: 64 dp tall, fully rounded, 20 dp side margins,
 * 410 dp maximum, with a full-cell selection lens that springs between equal
 * cells.
 *
 * Touch down swells the lens and gives one light tick. Slide past touch slop
 * and the lens tracks the finger 1:1, clamped inside the pane, ticking as it
 * crosses each tab. Release hands it to a slightly bouncy spring carrying the
 * finger's velocity and commits the tab. A plain tap is never consumed, so the
 * cell's own clickable still commits it and TalkBack still finds three tabs.
 *
 * The glass is real where the platform can blur: the shell records the page
 * into a [GraphicsLayer] and this surface re-draws it, blurred, on API 31+.
 * Below 31 the same tint reads as a solid frosted slab, so nothing depends on
 * the blur.
 */
@Composable
internal fun FlitDock(
    active: FlitTab,
    haptics: Boolean,
    onSelect: (FlitTab) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: BackdropState? = null,
) {
    val colors = FlitPalette.colors
    val glass = FlitGlassPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val reduce = rememberReduceMotion()
    val view = LocalView.current
    val density = LocalDensity.current
    val tabs = FlitTab.entries
    val selectedIndex = active.ordinal.coerceAtLeast(0)

    val leftAnim = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var contentWidthPx by remember { mutableFloatStateOf(0f) }
    var initialized by remember { mutableStateOf(false) }

    // The finger owns the lens from the moment it lands: `pressed` is the
    // swell, `dragging` means the slide has passed touch slop and we consume.
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf(false) }
    var hoverIndex by remember { mutableIntStateOf(selectedIndex) }
    var pointerX by remember { mutableFloatStateOf(0f) }
    var pressedIndex by remember { mutableIntStateOf(-1) }
    // 1:1 drag position. Plain state because the pointer scope cannot suspend
    // on an Animatable; release hands this value to the spring.
    var dragLeft by remember { mutableFloatStateOf(0f) }

    val cancelSlop = with(density) { 64.dp.toPx() }
    val magnifyRadius = with(density) { 64.dp.toPx() }

    val pillScale by animateFloatAsState(
        targetValue = if (pressed && !reduce) 1.07f else 1f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 380f),
        label = "dockLensSwell",
    )

    // Idle selection: spring the lens into the active slot. Suppressed while
    // the finger owns it, or while the release spring is still running.
    LaunchedEffect(selectedIndex, contentWidthPx, tabs.size, pressed, settling, reduce) {
        if (contentWidthPx <= 0f || pressed || settling) return@LaunchedEffect
        val cell = contentWidthPx / tabs.size
        val target = cell * selectedIndex
        if (!initialized) {
            leftAnim.snapTo(target)
            initialized = true
            return@LaunchedEffect
        }
        val spec = if (reduce) {
            tween<Float>(140)
        } else {
            spring<Float>(dampingRatio = 0.72f, stiffness = 380f)
        }
        leftAnim.animateTo(target, spec)
    }

    val blurAvailable = GlassTrueBlur && backdrop != null &&
        android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
    val tint = glass.chromeFill

    Box(
        modifier
            .fillMaxWidth()
            // A soft scrim under the pane: content fades into the dock instead
            // of stopping at an empty band.
            .background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.52f to Color.Transparent,
                    1f to glass.ground.copy(alpha = 0.78f),
                ),
            )
            .navigationBarsPadding()
            .padding(start = 20.dp, end = 20.dp, bottom = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .widthIn(max = 410.dp)
                .fillMaxWidth()
                .height(DockHeight)
                .graphicsLayer {
                    shadowElevation = 18.dp.toPx()
                    shape = CircleShape
                    clip = false
                }
                .clip(CircleShape),
        ) {
            // 1 - the page itself where it can be sampled, or the tint alone.
            if (blurAvailable) {
                BackdropBlur(
                    state = backdrop!!,
                    shape = CircleShape,
                    tint = tint,
                    modifier = Modifier.matchParentSize(),
                    radius = 8.dp,
                )
            } else {
                Box(Modifier.matchParentSize().background(tint))
            }

            // 2 - a soft top highlight, so the pane catches light.
            Box(
                Modifier
                    .matchParentSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.White.copy(alpha = 0.07f),
                            0.55f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.10f),
                        ),
                    ),
            )

            // 3 - one hairline rim.
            Box(
                Modifier
                    .matchParentSize()
                    .border(0.5.dp, Color.White.copy(alpha = 0.10f), CircleShape),
            )

            Box(
                Modifier
                    .fillMaxSize()
                    .padding(DockPad)
                    .onSizeChanged { contentWidthPx = it.width.toFloat() }
                    .pointerInput(tabs.size, contentWidthPx, selectedIndex, reduce, haptics) {
                        if (contentWidthPx <= 0f) return@pointerInput
                        val cell = contentWidthPx / tabs.size
                        val maxLeft = (contentWidthPx - cell).coerceAtLeast(0f)
                        // The lens centres on the finger, clamped inside the pane.
                        fun lensLeft(px: Float): Float =
                            (px - cell / 2f).coerceIn(0f, maxLeft)

                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            if (down.type == PointerType.Mouse) return@awaitEachGesture

                            pressedIndex = (down.position.x / cell).toInt()
                                .coerceIn(0, tabs.size - 1)
                            pressed = true
                            hoverIndex = selectedIndex
                            pointerX = down.position.x
                            dragging = false
                            if (haptics) FlitHaptics.tick(view)

                            val tracker = VelocityTracker()
                            tracker.addPosition(down.uptimeMillis, down.position)

                            var cancelled = false
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                val pos = change.position
                                pointerX = pos.x
                                tracker.addPosition(change.uptimeMillis, pos)

                                // Press only swells the lens. Once the finger
                                // travels past touch slop the slide begins and
                                // we consume, so a plain tap still reaches the
                                // cell's own clickable.
                                val dx = abs(pos.x - down.position.x)
                                val dy = abs(pos.y - down.position.y)
                                if (!dragging) {
                                    if (dy > viewConfiguration.touchSlop && dy > dx) {
                                        // A vertical gesture is not ours.
                                        break
                                    }
                                    if (dx > viewConfiguration.touchSlop) dragging = true
                                }
                                if (dragging) {
                                    change.consume()
                                    dragLeft = lensLeft(pos.x)

                                    val hover = (pos.x / cell).toInt()
                                        .coerceIn(0, tabs.size - 1)
                                    if (hover != hoverIndex) {
                                        hoverIndex = hover
                                        if (haptics) FlitHaptics.scrub(view)
                                    }
                                }

                                if (abs(pos.y - down.position.y) > cancelSlop) {
                                    cancelled = true
                                    break
                                }
                                if (!change.pressed) break
                            }

                            val wasDragging = dragging
                            pressed = false
                            dragging = false
                            pressedIndex = -1
                            if (wasDragging) {
                                val target = if (cancelled) {
                                    selectedIndex
                                } else {
                                    (pointerX / cell).toInt().coerceIn(0, tabs.size - 1)
                                }
                                val vx = if (cancelled) {
                                    0f
                                } else {
                                    tracker.calculateVelocity().x
                                        .coerceIn(-4_000f, 4_000f)
                                }

                                // A slide was consumed, so it commits here and
                                // springs into the final slot carrying the
                                // finger's velocity. A plain tap was never
                                // consumed: the cell's clickable commits it, and
                                // the idle effect springs the lens across.
                                hoverIndex = target
                                if (!cancelled && target != selectedIndex) {
                                    onSelect(tabs[target])
                                }
                                settling = true
                                scope.launch {
                                    leftAnim.snapTo(dragLeft)
                                    val spec = if (reduce) {
                                        tween<Float>(140)
                                    } else {
                                        spring<Float>(dampingRatio = 0.72f, stiffness = 380f)
                                    }
                                    leftAnim.animateTo(
                                        targetValue = cell * target,
                                        animationSpec = spec,
                                        initialVelocity = if (reduce) 0f else vx,
                                    )
                                    settling = false
                                }
                            }
                        }
                    },
            ) {
                val cell = contentWidthPx / tabs.size
                val cellDp = with(density) { cell.toDp() }
                val lensShape = RoundedCornerShape(IndicatorRadius)

                // The lens is a real layer, not a drawing: it carries a soft
                // drop shadow and swells under the finger while the row never
                // recomposes (offset reads in layout, scale in draw).
                Box(
                    Modifier
                        .offset {
                            val x = if (dragging) dragLeft else leftAnim.value
                            IntOffset(x.roundToInt(), 0)
                        }
                        .width(cellDp)
                        .fillMaxHeight()
                        .graphicsLayer {
                            scaleX = pillScale
                            scaleY = pillScale
                            shadowElevation = if (pressed) 16.dp.toPx() else 6.dp.toPx()
                            shape = lensShape
                            clip = true
                        }
                        .background(accent.copy(alpha = 0.14f)),
                )

                Row(Modifier.fillMaxSize()) {
                    tabs.forEachIndexed { i, tab ->
                        val lit = if (pressed || settling) hoverIndex == i else selectedIndex == i
                        val center = cell * (i + 0.5f)
                        val dist = if (dragging) abs(center - pointerX) else Float.MAX_VALUE
                        val falloff = if (dragging && !reduce) {
                            val n = dist / magnifyRadius
                            exp(-(n * n))
                        } else {
                            0f
                        }
                        val iconScaleTarget = when {
                            dragging && !reduce -> 1f + MaxMagnify * falloff
                            lit -> 1.02f
                            else -> 1f
                        }
                        val iconScale by animateFloatAsState(
                            targetValue = iconScaleTarget,
                            animationSpec = tween(if (dragging) 90 else 180),
                            label = "dockIconScale",
                        )
                        val pressScale by animateFloatAsState(
                            targetValue = if (pressedIndex == i && !dragging) 0.97f else 1f,
                            animationSpec = tween(if (pressedIndex == i) 100 else 150),
                            label = "dockPress",
                        )
                        val tintColor by animateColorAsState(
                            targetValue = if (lit) accent else colors.ink3,
                            animationSpec = tween(160),
                            label = "dockTint",
                        )
                        val src = remember { MutableInteractionSource() }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .graphicsLayer {
                                    scaleX = pressScale
                                    scaleY = pressScale
                                }
                                .semantics { this.selected = lit }
                                .clickable(
                                    interactionSource = src,
                                    indication = null,
                                    role = Role.Tab,
                                    onClick = { onSelect(tab) },
                                ),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(23.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                        translationY = when {
                                            dragging && !reduce ->
                                                -3.dp.toPx() * falloff
                                            lit -> -1.dp.toPx()
                                            else -> 0f
                                        }
                                    },
                            ) {
                                when (tab) {
                                    FlitTab.Receive -> RadarGlyph(tint = tintColor)
                                    FlitTab.Send -> SendGlyph(tint = tintColor)
                                    FlitTab.Settings -> SlidersGlyph(tint = tintColor)
                                }
                            }
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = tintColor,
                                fontSize = 11.sp,
                                maxLines = 1,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
