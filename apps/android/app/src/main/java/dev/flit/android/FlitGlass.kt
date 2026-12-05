package dev.flit.android

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect

// ------------------------------------------------------------------ tokens --

/** How thick a sheet of glass is, which sets its fill, shadow and edge. */
enum class GlassThickness { Chrome, Panel, Sheet }

/** The material palette, resolved for the current mode. */
data class GlassColors(
    val ground: Color,
    val bloomA: Color,
    val bloomB: Color,
    val bloomC: Color,
    val chromeFill: Color,
    val panelFill: Color,
    val sheetFill: Color,
    val highContrastFill: Color,
    /** A white wash from the top of a panel to its bottom, so glass has a light. */
    val sheenTop: Color,
    val sheenBottom: Color,
    val edgeTop: Color,
    val edgeBottom: Color,
    val shadow: Color,
)

/**
 * Springs, not durations, for anything a finger can touch. A spring can be
 * interrupted mid-flight; a tween cannot.
 */
object FlitSpring {
    val snappy = spring<Float>(dampingRatio = 1f, stiffness = 500f)
    val settle = spring<Float>(dampingRatio = 1f, stiffness = 320f)
    val sheet = spring<Float>(dampingRatio = 0.85f, stiffness = 380f)
    val pill = spring<Float>(dampingRatio = 0.78f, stiffness = 550f)
}

object FlitTween {
    val fade = tween<Float>(durationMillis = 180, easing = CubicBezierEasing(0.4f, 0f, 0.2f, 1f))
    val progress = tween<Float>(durationMillis = 360, easing = LinearOutSlowInEasing)
}

// ------------------------------------------------------------------- field --

/**
 * The ground and the three colour blooms behind every panel. Static: it reads
 * no state, so it draws once per size and never costs a frame. The gradients
 * are already soft, which is what lets the glass read as frosted without a
 * backdrop blur the platform cannot give us cheaply.
 */
@Composable
fun FrostField(modifier: Modifier = Modifier) {
    val glass = FlitGlassPalette.colors
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(glass.ground)
                fun bloom(colour: Color, x: Float, y: Float, radius: Float) {
                    val centre = Offset(size.width * x, size.height * y)
                    val r = size.width * radius
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(colour, Color.Transparent),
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

// ------------------------------------------------------------------- glass --

/**
 * One sheet of the material. The shadow is drawn before the clip so a rounded
 * panel keeps it; drawing the clip first is what makes Compose shadows vanish.
 * A tint is drawn between the fill and the edge, so a selection wash is a
 * property of the glass rather than paint over it.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    thickness: GlassThickness = GlassThickness.Panel,
    shape: Shape = RoundedCornerShape(28.dp),
    tint: Color? = null,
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
        }
    }
    val elevation = when (thickness) {
        GlassThickness.Chrome -> 24.dp
        GlassThickness.Panel -> 30.dp
        GlassThickness.Sheet -> 40.dp
    }
    val edge = if (highContrast) 1.dp else 0.8.dp

    Column(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                clip = false,
                ambientColor = glass.shadow,
                spotColor = glass.shadow,
            )
            .clip(shape)
            .background(fill)
            // The wash that makes a flat fill read as a lit sheet: brighter at
            // the top edge, almost gone at the bottom, straight from the spec.
            .background(Brush.verticalGradient(listOf(glass.sheenTop, glass.sheenBottom)))
            .then(if (tint == null) Modifier else Modifier.background(tint))
            .border(edge, Brush.verticalGradient(listOf(glass.edgeTop, glass.edgeBottom)), shape),
        content = content,
    )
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
    fun tick(view: View) {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                HapticFeedbackConstants.TEXT_HANDLE_MOVE
            } else {
                HapticFeedbackConstants.VIRTUAL_KEY
            },
        )
    }

    fun confirm(view: View) {
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.LONG_PRESS
            },
        )
    }

    fun reject(view: View) {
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
    var reduce by remember { mutableStateOf(reduceMotionNow(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        reduce = reduceMotionNow(context)
    }
    return reduce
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
