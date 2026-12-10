package dev.flit.android.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Shader
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

// ------------------------------------------------------------------ tokens --

/**
 * How thick a sheet of glass is, which sets its fill, shadow and edge. Three
 * flat thicknesses for surfaces that sit on the field, plus the lens: the one
 * surface that floats above them, at the beacon's disc and the dock's lifted
 * glyph.
 */
enum class GlassThickness { Chrome, Panel, Sheet, Lens }

/** The material palette, resolved for the current mode. */
data class GlassColors(
    val ground: Color,
    val bloomA: Color,
    val bloomB: Color,
    val bloomC: Color,
    val chromeFill: Color,
    val panelFill: Color,
    val sheetFill: Color,
    val lensFill: Color,
    val highContrastFill: Color,
    /** A white wash from the top of a panel to its bottom, so glass has a light. */
    val sheenTop: Color,
    val sheenBottom: Color,
    val edgeTop: Color,
    val edgeBottom: Color,
    val shadowContact: Color,
    val shadowAmbient: Color,
    /** The window dim behind a dialog or a sheet. */
    val scrim: Color,
)

/**
 * A nested radius is the parent's minus the gap: 32 outer with 8 padding
 * gives 24 inner, and 24 with 6 gives 18. No nested pair shares a radius.
 */
internal fun innerRadius(outer: Dp, gap: Dp): Dp = (outer - gap).coerceAtLeast(0.dp)

// ------------------------------------------------------------------- field --

/**
 * The ground, its grain and the three colour blooms behind every panel.
 * Static: it reads no state, so it draws once per size and never costs a
 * frame. The grain is a 64-pixel tile generated once from a fixed seed; it
 * removes gradient banding and gives the surface a photographic texture.
 */
@Composable
fun FrostField(modifier: Modifier = Modifier) {
    val glass = FlitGlassPalette.colors
    val highContrast = rememberHighContrast()
    val grain = remember(highContrast) {
        if (highContrast) null else grainBitmap()
    }
    val grainBrush = remember(grain) { grain?.let { GrainBrush(it) } }
    val bloomScale = if (highContrast) FlitValues.HighContrastBloomScale else 1f

    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(glass.ground)
                grainBrush?.let { drawRect(brush = it) }
                fun bloom(colour: Color, x: Float, y: Float, radius: Float) {
                    val softened = colour.copy(alpha = colour.alpha * bloomScale)
                    val centre = Offset(size.width * x, size.height * y)
                    val r = size.width * radius
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(softened, Color.Transparent),
                            center = centre,
                            radius = r,
                        ),
                        radius = r,
                        center = centre,
                    )
                }
                bloom(glass.bloomA, 0.15f, 0.05f, 1.15f)
                bloom(glass.bloomB, 1.05f, 0.45f, 1.0f)
                bloom(glass.bloomC, 0.35f, 1.05f, 1.1f)
            },
    )
}

/** A 64-pixel white-noise tile, its alpha uniform below the grain constant. */
private fun grainBitmap(): Bitmap {
    val side = FlitValues.GrainSize
    val random = java.util.Random(FlitValues.GrainSeed)
    val pixels = IntArray(side * side)
    val peak = FlitValues.GrainAlpha * 255f
    for (i in pixels.indices) {
        val alpha = (random.nextFloat() * peak).toInt()
        pixels[i] = (alpha shl 24) or 0x00FFFFFF
    }
    return Bitmap.createBitmap(pixels, side, side, Bitmap.Config.ARGB_8888)
}

/**
 * A bitmap shader repeated in both directions. Nearest filtering is the
 * default for a new paint, which is what keeps the grain crisp instead of a
 * smear.
 */
private class GrainBrush(private val bitmap: Bitmap) : ShaderBrush() {
    override fun createShader(size: Size): Shader =
        BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
}

// ------------------------------------------------------------------- glass --

/**
 * Real backdrop sampling, the one thing Compose cannot do by itself.
 *
 * The page records itself into a [GraphicsLayer]; a floating sheet re-draws
 * that layer offset, clipped to its own shape, through a blur effect. Above API
 * 31 the dock shows what is actually behind it. Below 31, or when [GlassTrueBlur]
 * is flipped off, only the tint remains, which is why every call site passes a
 * tint that is legible on its own.
 */
class BackdropState internal constructor(val layer: GraphicsLayer) {
    /** Where the recorded content starts, in root coordinates. */
    var origin: Offset = Offset.Zero
}

@Composable
fun rememberBackdropState(): BackdropState {
    val layer = rememberGraphicsLayer()
    return remember(layer) { BackdropState(layer) }
}

/**
 * Attach to the content root whose pixels should appear behind glass. It draws
 * the content unchanged on the same frame, so recording costs a layer, not a
 * screenshot.
 */
fun Modifier.recordBackdrop(state: BackdropState): Modifier = this
    .onGloballyPositioned { state.origin = it.positionInRoot() }
    .drawWithContent {
        state.layer.record { this@drawWithContent.drawContent() }
        drawLayer(state.layer)
    }

/** Single switch: flip to false to fall back to the tint on every device. */
internal const val GlassTrueBlur = true

/**
 * Re-draws the recorded content inside this surface, blurred on API 31+. The
 * tint underneath is always painted, so the fallback is a finished look rather
 * than a hole.
 */
@Composable
fun BackdropBlur(
    state: BackdropState,
    shape: Shape,
    tint: Color,
    modifier: Modifier = Modifier,
    radius: Dp = 8.dp,
) {
    val density = LocalDensity.current
    Box(modifier.clip(shape).background(tint)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurPx = with(density) { radius.toPx() }.coerceAtLeast(0.1f)
            var localOrigin = remember { Offset.Zero }
            Canvas(
                Modifier
                    .matchParentSize()
                    .onGloballyPositioned { localOrigin = it.positionInRoot() }
                    .graphicsLayer {
                        renderEffect = BlurEffect(blurPx, blurPx, TileMode.Clamp)
                    },
            ) {
                translate(
                    -localOrigin.x + state.origin.x,
                    -localOrigin.y + state.origin.y,
                ) {
                    drawLayer(state.layer)
                }
            }
        }
    }
}

/**
 * One sheet of the material. Two shadows are drawn before the clip, a tight
 * contact and a wide ambient, so the panel sits on the field instead of
 * floating over it. A tint is drawn between the fill and the edge, so a
 * selection wash is a property of the glass rather than paint over it.
 *
 * When [backdrop] is present on API 31+, the page's pixels replace the flat
 * fill: the tint becomes the layer the blur sits on, and the sheen and edge
 * stay where they were. Below 31, or with no backdrop, the fill is unchanged.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    thickness: GlassThickness = GlassThickness.Panel,
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color? = null,
    backdrop: BackdropState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val glass = FlitGlassPalette.colors
    val highContrast = rememberHighContrast()
    val fill = if (highContrast) {
        glass.highContrastFill
    } else {
        when (thickness) {
            GlassThickness.Chrome -> glass.chromeFill
            GlassThickness.Panel -> glass.panelFill
            GlassThickness.Sheet -> glass.sheetFill
            GlassThickness.Lens -> glass.lensFill
        }
    }
    val edge = if (highContrast) 1.dp else 0.8.dp
    val live = GlassTrueBlur && backdrop != null &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(modifier) {
        // Compose maps elevation to blur rather than taking a radius, so the
        // pair is two layers: 6 dp for the contact, 28 dp for the ambient.
        Box(
            Modifier
                .matchParentSize()
                .shadow(
                    elevation = 6.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = glass.shadowContact,
                    spotColor = glass.shadowContact,
                ),
        )
        Box(
            Modifier
                .matchParentSize()
                .shadow(
                    elevation = 28.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = glass.shadowAmbient,
                    spotColor = glass.shadowAmbient,
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(shape),
        ) {
            if (live) {
                // The page itself, blurred, behind the sheet's own sheen and
                // edge. The tint is the layer underneath, so a device with no
                // blur still gets the finished fill below.
                BackdropBlur(
                    state = backdrop!!,
                    shape = RectangleShape,
                    tint = fill,
                    modifier = Modifier.matchParentSize(),
                    radius = 8.dp,
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (live) Modifier else Modifier.background(fill))
                    // The wash that makes a flat fill read as a lit sheet: the
                    // top 40% carries a white sheen, the rest is clear.
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0f to glass.sheenTop,
                                0.4f to glass.sheenBottom,
                                1f to glass.sheenBottom,
                            ),
                        ),
                    )
                    .then(if (tint == null) Modifier else Modifier.background(tint))
                    .drawBehind {
                        // A 4% inner shadow along the bottom edge: the sheet has
                        // thickness, and the edge it rests on is the dark one.
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.82f to Color.Transparent,
                                    1f to Color.Black.copy(
                                        alpha = FlitValues.InnerShadowAlpha,
                                    ),
                                ),
                            ),
                        )
                    }
                    .border(
                        edge,
                        Brush.verticalGradient(listOf(glass.edgeTop, glass.edgeBottom)),
                        shape,
                    ),
                content = content,
            )
        }
    }
}

// ------------------------------------------------------------------ dialog --

/**
 * The 34% window dim behind a plate. Compose's dialog window carries its own
 * dim, but the platform default is a different darkness on every version; a
 * dialog and a sheet should dim the app by the same amount of the same black.
 * The dialog's own view is the DialogWindowProvider, and a wrapper view is
 * accepted too so this keeps working if the composition host moves.
 */
@Composable
fun DialogDim() {
    val view = LocalView.current
    val alpha = FlitGlassPalette.colors.scrim.alpha
    SideEffect {
        val provider = view as? DialogWindowProvider
            ?: view.parent as? DialogWindowProvider
        provider?.window?.setDimAmount(alpha)
    }
}

// ------------------------------------------------------------------ press --

/**
 * Press feedback on pointer-down, which is the only moment that feels
 * immediate. Each wrapper owns the interaction source so the scale and the
 * gesture share one signal, and every role the previous modifier declared is
 * passed through untouched.
 */
@Composable
private fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier {
    val reduceMotion = rememberReduceMotion()
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        // With animation off the press still answers, it just answers in one
        // frame instead of travelling there.
        targetValue = if (pressed) 0.975f else 1f,
        animationSpec = if (reduceMotion) snap() else FlitSpring.snappy,
        label = "press",
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

@Composable
fun Modifier.pressClick(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.pressScale(source).clickable(
        interactionSource = source,
        indication = LocalIndication.current,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = role,
        onClick = onClick,
    )
}

@Composable
fun Modifier.pressSelect(
    selected: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.pressScale(source).selectable(
        selected = selected,
        interactionSource = source,
        indication = LocalIndication.current,
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}

@Composable
fun Modifier.pressToggle(
    value: Boolean,
    enabled: Boolean = true,
    role: Role? = null,
    onValueChange: (Boolean) -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.pressScale(source).toggleable(
        value = value,
        interactionSource = source,
        indication = LocalIndication.current,
        enabled = enabled,
        role = role,
        onValueChange = onValueChange,
    )
}

@Composable
fun Modifier.pressCombinedClick(
    enabled: Boolean = true,
    onClickLabel: String? = null,
    onClick: () -> Unit,
    onLongClickLabel: String? = null,
    onLongClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    return this.pressScale(source).combinedClickable(
        interactionSource = source,
        indication = LocalIndication.current,
        enabled = enabled,
        onClickLabel = onClickLabel,
        role = null,
        onLongClickLabel = onLongClickLabel,
        onLongClick = onLongClick,
        onClick = onClick,
    )
}

// ---------------------------------------------------------------- progress --

/**
 * The transfer's progress. The fill is honest — it never invents a fraction —
 * and the highlight only exists while bytes are actually moving, and only if
 * the person has left animation on.
 */
@Composable
fun SheenBar(
    fraction: Float,
    active: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
    label: String? = null,
) {
    val reduceMotion = rememberReduceMotion()
    val shown by animateFloatAsState(
        targetValue = fraction.coerceIn(0f, 1f),
        animationSpec = if (reduceMotion) snap() else FlitTween.progress,
        label = "progress",
    )
    val transition = rememberInfiniteTransition(label = "sheen")
    val travel by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1600, easing = LinearEasing)),
        label = "sheen-x",
    )
    val accent = MaterialTheme.colorScheme.primary
    val described = label

    Canvas(
        modifier
            .fillMaxWidth()
            .height(height)
            .progressSemantics(fraction.coerceIn(0f, 1f))
            .then(
                if (described == null) {
                    Modifier
                } else {
                    Modifier.semantics { stateDescription = described }
                },
            ),
    ) {
        val radius = CornerRadius(size.height / 2f)
        drawRoundRect(color = accent.copy(alpha = 0.14f), cornerRadius = radius)
        val filled = size.width * shown
        if (filled <= 0f) return@Canvas
        drawRoundRect(
            color = accent,
            size = Size(filled, size.height),
            cornerRadius = radius,
        )
        if (active && !reduceMotion) {
            val band = size.height * 3f
            val start = -band + (size.width + band * 2f) * travel
            clipRect(left = 0f, top = 0f, right = filled, bottom = size.height) {
                drawRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.35f),
                            Color.Transparent,
                        ),
                        startX = start,
                        endX = start + band,
                    ),
                    size = Size(filled, size.height),
                )
            }
        }
    }
}

// -------------------------------------------------------------- selection --

/** The tick on a chosen device: a ring that fills and draws itself. */
@Composable
fun SelectionMark(selected: Boolean, modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    val progress by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reduceMotion) snap() else FlitSpring.pill,
        label = "mark",
    )
    val accent = MaterialTheme.colorScheme.primary
    val ring = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)

    Canvas(modifier.size(26.dp)) {
        val strokeWidth = 1.5.dp.toPx()
        drawCircle(
            color = ring,
            radius = size.minDimension / 2f - strokeWidth / 2f,
            style = Stroke(width = strokeWidth),
        )
        if (progress <= 0.01f) return@Canvas
        drawCircle(color = accent, radius = (size.minDimension / 2f) * progress)

        val check = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.68f)
            lineTo(size.width * 0.73f, size.height * 0.35f)
        }
        val measure = PathMeasure().apply { setPath(check, false) }
        val drawn = Path()
        measure.getSegment(0f, measure.length * progress, drawn, true)
        drawPath(
            path = drawn,
            color = Color.White,
            style = Stroke(
                width = 2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

// --------------------------------------------------------------- feedback --

/** Four moments deserve a tick, and nothing else does. */
object FlitHaptics {
    /** The person's own answer, set from the theme each composition. */
    @Volatile
    var enabled: Boolean = true

    fun tick(view: View) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            },
        )
    }

    /**
     * The dock has been held: the lens is now the control. It is the
     * platform's own long-press weight, the same one Android uses when a press
     * becomes a grab.
     */
    fun longPress(view: View) {
        if (!enabled) return
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
    }

    /** The lens crossed into another slot: one tick, not a stream of them. */
    fun scrub(view: View) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            },
        )
    }

    fun confirm(view: View) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.LONG_PRESS
            },
        )
    }

    fun reject(view: View) {
        if (!enabled) return
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.REJECT
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            },
        )
    }
}

// ----------------------------------------------------------------- system --

/** Animator duration scale at zero means every spring becomes a cut. */
@Composable
fun rememberReduceMotion(): Boolean {
    val context = LocalContext.current
    val requested = LocalReduceMotion.current
    var system by remember { mutableStateOf(reduceMotionNow(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        system = reduceMotionNow(context)
    }
    return system || requested
}

private fun reduceMotionNow(context: Context): Boolean =
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f

/** High contrast text is the system's own request for a thicker material. */
@Composable
fun rememberHighContrast(): Boolean {
    val context = LocalContext.current
    var contrast by remember { mutableStateOf(highContrastNow(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        contrast = highContrastNow(context)
    }
    return contrast
}

private fun highContrastNow(context: Context): Boolean =
    Settings.Secure.getInt(
        context.contentResolver,
        // Settings.Secure.ACCESSIBILITY_HIGH_TEXT_CONTRAST_ENABLED, spelled out
        // because the constant is not in every compile SDK the project may use.
        "high_text_contrast_enabled",
        0,
    ) == 1
