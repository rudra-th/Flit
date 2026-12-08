package dev.flit.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------------------------------------------------------------- controls --
/** Two initials in a quiet circle: recognition, not proof. */
@Composable
internal fun Monogram(name: String, size: Int = 36) {
    val letters = remember(name) {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val first = words.firstOrNull()?.take(1).orEmpty()
        val last = if (words.size > 1) words.last().take(1) else ""
        (first + last).uppercase().ifEmpty { "?" }
    }

    Box(
        modifier = Modifier
            .size(size.dp)
            // The initials are a picture of the name always spelled out beside
            // them, so reading "SP" first is noise.
            .clearAndSetSemantics { }
            .background(FlitPalette.colors.raised, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letters,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** A 48 dp tap target around a 24 dp glyph: the icon is small, the target is not. */
@Composable
internal fun IconTap(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .pressClick(
                enabled = enabled,
                onClickLabel = label,
                role = Role.Button,
                onClick = onClick,
            )
            // `onClickLabel` names the action, not the button. An icon with no
            // text would otherwise be announced as an unnamed button.
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // A glyph has nothing to say; the spinner inside the refresh button
        // would otherwise be a second node with a progress state of its own.
        Box(modifier = Modifier.clearAndSetSemantics { }) {
            content()
        }
    }
}

/** A section's name, quiet: Small type, its count at the right. */
@Composable
internal fun SectionHeading(title: String, trailing: String?) {
    val colors = FlitPalette.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink3,
        )
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.ink3,
            )
        }
    }
}

/** A quiet footer action: text, 48 dp tall, no fill, no outline. */
@Composable
internal fun QuietAction(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val colors = FlitPalette.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .heightIn(min = 48.dp)
            .pressClick(enabled = enabled, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "+  $label",
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) colors.ink2 else colors.ink3,
        )
    }
}

/**
 * A row's first appearance, delayed by its index and capped by GlassMath so a
 * long tray never turns into a waterfall. Reduced motion shows it at once.
 */
@Composable
internal fun StaggerIn(index: Int, content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delay = if (reduceMotion) 0 else GlassMath.staggerDelay(index).toInt()
    val alpha by animateFloatAsState(
        targetValue = if (shown || reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = 180, delayMillis = delay),
        label = "stagger-alpha",
    )
    val rise by animateFloatAsState(
        targetValue = if (shown || reduceMotion) 0f else 12f,
        animationSpec = tween(durationMillis = 220, delayMillis = delay),
        label = "stagger-rise",
    )

    Box(
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha
            translationY = rise.dp.toPx()
        },
    ) {
        content()
    }
}

/**
 * A named group of settings: the quiet word above, then one sheet of glass
 * holding the rows. Rows are ordinary children, so a group can be a field, a
 * switch or a list without knowing it is inside a card.
 */
@Composable
internal fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionHeading(title = title, trailing = null)
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(26.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            content = content,
        )
    }
}

/** The hairline between two rows of the same card. */
@Composable
internal fun CardRule() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .height(1.dp)
            .background(FlitPalette.colors.line.copy(alpha = 0.7f)),
    )
}

/**
 * One line inside a settings card: a name, a sentence under it, and at most one
 * button at the right. The button is the control, not the row, so scrolling
 * past a setting never changes it.
 */
@Composable
internal fun SettingLine(
    title: String,
    detail: String,
    mono: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = FlitPalette.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = detail,
                style = if (mono) {
                    MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        letterSpacing = 0.2.sp,
                    )
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = colors.ink3,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(10.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * One palette as a tile: the colours it would paint with, its name, and the
 * mark that says it is the chosen one. The whole tile is the radio, because a
 * 26 dp ring is a small thing to ask a thumb to find.
 */
@Composable
internal fun RowScope.DesignTile(
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean = true,
    swatch: List<Color>,
    onClick: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    GlassSurface(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .pressSelect(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = {
                    FlitHaptics.tick(view)
                    onClick()
                },
            ),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
        tint = if (selected && enabled) accent.copy(alpha = 0.10f) else null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                swatch.forEach { colour ->
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(colour, CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        colors.ink3
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SelectionMark(selected = selected && enabled)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
            )
        }
    }
}

/**
 * A dialog's plate. A dialog cannot be translucent: the dimmed screen sits
 * behind it, and text sliding under a half-seen card is unreadable. The panel's
 * own fill is laid over the ground it covers, so the plate is solid; high
 * contrast swaps in the near-opaque one. Every dialog shares it, so they are
 * one shape as well as one material.
 */
@Composable
internal fun dialogPlate(): Color {
    val glass = FlitGlassPalette.colors
    if (rememberHighContrast()) return glass.highContrastFill
    // A dialog window cannot be translucent, so the glass is flattened against
    // the ground it would have shown. `compositeOver` is the same formula the
    // contrast test proves, without a second copy of it.
    return glass.panelFill.compositeOver(glass.ground)
}

/**
 * The material's yes: a 52 dp accent capsule, the one filled control on a
 * screen or a sheet. A disabled capsule keeps the shape and loses the colour,
 * so the same control can say "wait" without moving.
 */
@Composable
internal fun AccentCapsule(
    label: String,
    enabled: Boolean,
    onClickLabel: String? = null,
    onClick: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    // A disabled capsule is an outline on glass, not a grey bar: it keeps the
    // shape of the thing it will become, and the fill arrives when it does.
    val fill by animateColorAsState(
        targetValue = if (enabled) accent else colors.ink3.copy(alpha = 0.06f),
        animationSpec = tween(180),
        label = "capsuleFill",
    )
    val outline by animateColorAsState(
        targetValue = if (enabled) Color.Transparent else colors.ink3.copy(alpha = 0.20f),
        animationSpec = tween(180),
        label = "capsuleOutline",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, outline, CircleShape)
            .pressClick(
                enabled = enabled,
                onClickLabel = onClickLabel,
                role = Role.Button,
                onClick = {
                    FlitHaptics.confirm(view)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                // Muted, not invisible: a disabled Send still says what it is.
                colors.ink2
            },
        )
    }
}

@Composable
internal fun ErrorPanel(message: String, onRetry: () -> Unit) {
    val colors = FlitPalette.colors
    val danger = MaterialTheme.colorScheme.error
    val accent = MaterialTheme.colorScheme.primary

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp)) {
            Text(
                text = "The receiver did not start",
                style = MaterialTheme.typography.titleMedium,
                color = danger,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink2,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text("Retry", color = accent) }
            }
        }
    }
}

@Composable
internal fun StartingRow() {
    val colors = FlitPalette.colors

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
        thickness = GlassThickness.Chrome,
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.8.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Opening the receiver\u2026",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink2,
            )
        }
    }
}

/** The first 8 hex characters, grouped as a person reads them off a screen. */
internal fun shortFingerprint(fingerprint: String): String =
    fingerprint.take(8).chunked(4).joinToString(" ")

/** The whole fingerprint, in groups, for where it is checked in full. */
internal fun groupedFingerprint(fingerprint: String): String =
    fingerprint.chunked(4).joinToString(" ")

/** "14:32" today, "16 Nov" before that: a time only means something with a day. */
internal fun whenChanged(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return "just now"
    val zone = ZoneId.systemDefault()
    val moment = Instant.ofEpochSecond(epochSeconds).atZone(zone)
    return if (moment.toLocalDate() == LocalDate.now(zone)) {
        moment.format(DateTimeFormatter.ofPattern("HH:mm"))
    } else {
        moment.format(DateTimeFormatter.ofPattern("d MMM"))
    }
}
