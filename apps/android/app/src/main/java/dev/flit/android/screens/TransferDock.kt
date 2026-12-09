package dev.flit.android.screens

import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.flit.android.*
import dev.flit.android.ui.*
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// ------------------------------------------------------------ mini player --

/** What the strip is saying about the lane it names. */
internal enum class StripMode { Active, Failed, Sent }

/**
 * The staged payload as a now-playing bar: one line, one count, one Send.
 *
 * It sits above the tab capsule on every screen, so leaving Send does not
 * throw away the thing being sent. The bar itself opens the tray; the capsule
 * is the send. When no device is chosen the capsule says so and takes the
 * person to the rail instead of starting something that cannot start.
 */
@Composable
internal fun PayloadStrip(
    payload: List<PayloadItem>,
    destinationChosen: Boolean,
    preparing: String?,
    onOpen: () -> Unit,
    onSend: () -> Unit,
    onChooseDevice: () -> Unit,
    onCancelFolder: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val context = LocalContext.current

    val count = when (payload.size) {
        0 -> "Nothing staged"
        1 -> "1 item"
        else -> "${payload.size} items"
    }
    val total = payload.mapNotNull { it.bytes }
        .takeIf { it.size == payload.size && it.isNotEmpty() }
        ?.sum()
    val summary = if (preparing != null) {
        preparing
    } else {
        buildString {
            append(count)
            if (total != null) {
                append(" \u00b7 ")
                append(Formatter.formatShortFileSize(context, total))
            }
        }
    }

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        thickness = GlassThickness.Chrome,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .pressClick(
                    onClickLabel = "Open what is staged",
                    role = Role.Button,
                    onClick = onOpen,
                )
                .padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FileGlyph(tint = accent)
            Spacer(Modifier.width(10.dp))
            Text(
                text = summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            if (preparing != null) {
                TextButton(onClick = onCancelFolder) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink2,
                    )
                }
            } else {
                StripCapsule(
                    label = if (destinationChosen) "Send" else "Choose a device",
                    filled = destinationChosen,
                    onClick = if (destinationChosen) onSend else onChooseDevice,
                )
            }
        }
    }
}

/**
 * The lane as a strip: the same 56 dp surface the payload used, wearing the
 * state of the send. Active is a progress line and a percentage; failure keeps
 * the reason and Retry; completion holds the drawn check for 2.4 s and leaves.
 */
@Composable
internal fun TransferStrip(
    transfer: TransferUi,
    mode: StripMode,
    celebrated: Boolean,
    onCelebrated: (ULong) -> Unit,
    onOpen: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error
    val context = LocalContext.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }

    val percent = (transfer.fraction * 100f).roundToInt().coerceIn(0, 100)
    val files = if (transfer.files == 1) "1 file" else "${transfer.files} files"

    val title = when (mode) {
        StripMode.Active -> transfer.label
        StripMode.Failed -> if (transfer.finished) "Partly sent" else "Didn't send"
        StripMode.Sent -> "Sent"
    }
    val detail = when (mode) {
        StripMode.Active -> when (transfer.phase) {
            "waiting" -> "Waiting for the other device to accept\u2026"
            "finishing" -> "Checking what arrived\u2026"
            "streaming" -> if (transfer.files > 0) {
                "Sending \u00b7 ${transfer.filesDone} of ${transfer.files} files"
            } else {
                "Sending"
            }
            else -> "Getting ready\u2026"
        }
        StripMode.Failed -> transfer.problem.orEmpty()
            .replaceFirstChar { it.uppercaseChar() }
        StripMode.Sent -> if (transfer.total > 0L) {
            "$files \u00b7 ${size(transfer.total)}"
        } else {
            files
        }
    }

    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        thickness = GlassThickness.Chrome,
        shape = RoundedCornerShape(20.dp),
    ) {
        if (mode == StripMode.Active) {
            // A track and a fill: the two pixels are the honest fraction, not
            // decoration, and they sit at the very top of the strip.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(accent.copy(alpha = 0.14f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(transfer.fraction.coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(accent),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (mode == StripMode.Active) 54.dp else 56.dp)
                .pressClick(
                    onClickLabel = "Open the transfer",
                    role = Role.Button,
                    onClick = onOpen,
                )
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (mode) {
                StripMode.Active -> SendGlyph(tint = accent)
                StripMode.Failed -> CloseGlyph(tint = danger)
                StripMode.Sent -> CompletionMark(
                    id = transfer.id,
                    celebrated = celebrated,
                    onCelebrated = onCelebrated,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (mode == StripMode.Failed) danger else {
                        MaterialTheme.colorScheme.onBackground
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = if (mode == StripMode.Failed) danger else colors.ink3,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            when (mode) {
                StripMode.Active -> if (transfer.total > 0L) {
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.ink2,
                    )
                }
                StripMode.Failed -> Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!transfer.finished) {
                        TextButton(onClick = onRetry) {
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelMedium,
                                color = danger,
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .pressClick(
                                onClickLabel = "Dismiss this send",
                                role = Role.Button,
                                onClick = onDismiss,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        CloseGlyph(tint = colors.ink3)
                    }
                }
                StripMode.Sent -> Unit
            }
        }
    }
}

/** A small capsule: the strip's one live action, shaped like the big one. */
@Composable
private fun StripCapsule(label: String, filled: Boolean, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val colors = FlitPalette.colors

    Box(
        modifier = Modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(if (filled) accent else colors.accentSoft)
            .then(
                if (filled) {
                    Modifier
                } else {
                    Modifier.border(1.dp, accent.copy(alpha = 0.32f), CircleShape)
                },
            )
            .pressClick(onClickLabel = label, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (filled) MaterialTheme.colorScheme.onPrimary else accent,
            maxLines = 1,
        )
    }
}

// ------------------------------------------------------------------ tray --

/**
 * The full tray behind the strip: every row, its size and a way out. It is a
 * sheet rather than a page, because the palette is the page and this is the
 * detail of the one thing staged.
 */
@Composable
internal fun PayloadTray(
    payload: List<PayloadItem>,
    destinationChosen: Boolean,
    preparing: String?,
    onDismiss: () -> Unit,
    onRemove: (Long) -> Unit,
    onClear: () -> Unit,
    onSend: () -> Unit,
    onChooseDevice: () -> Unit,
    onCancelFolder: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val context = LocalContext.current

    val count = when (payload.size) {
        0 -> "Nothing yet"
        1 -> "1 item"
        else -> "${payload.size} items"
    }
    val total = payload.mapNotNull { it.bytes }
        .takeIf { it.size == payload.size && it.isNotEmpty() }
        ?.sum()
    val summary = buildString {
        append(count)
        if (total != null) {
            append(" \u00b7 ")
            append(Formatter.formatShortFileSize(context, total))
        }
    }

    SheetShell(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "To send",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (payload.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text(
                        text = "Clear",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (preparing != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 1.8.dp,
                    color = accent,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = preparing,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink2,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancelFolder) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink2,
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                payload.forEachIndexed { index, item ->
                    StaggerIn(index = index) {
                        PayloadRow(item = item, onRemove = { onRemove(item.id) })
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        AccentCapsule(
            label = if (destinationChosen) "Send" else "Choose a device",
            enabled = preparing == null && payload.isNotEmpty(),
            onClickLabel = if (destinationChosen) "Send" else "Choose a device",
            onClick = if (destinationChosen) onSend else onChooseDevice,
        )
    }
}

/**
 * The lanes behind the transfer strip. The transfer card keeps its copy and
 * its verbs; this only gives it a sheet to live in while the strip is small.
 */
@Composable
internal fun TransferSheet(
    transfers: List<TransferUi>,
    celebrated: ULong?,
    onCelebrated: (ULong) -> Unit,
    onCancel: (ULong) -> Unit,
    onRetry: (ULong) -> Unit,
    onDismissTransfer: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FlitPalette.colors

    SheetShell(onDismiss = onDismiss) {
        Text(
            text = "Sending",
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Every device is its own session. A failure keeps the files " +
                "until the last lane settles.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(4.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
        ) {
            transfers.take(LANES_SHOWN).forEach { lane ->
                TransferPanel(
                    transfer = lane,
                    celebrated = celebrated == lane.id,
                    onCelebrated = onCelebrated,
                    onCancel = { onCancel(lane.id) },
                    onRetry = { onRetry(lane.id) },
                    onDismiss = onDismissTransfer,
                )
            }
        }
    }
}

/** How many lanes the sheet names before it stops. */
private const val LANES_SHOWN = 3

/**
 * The bottom sheet both sheets share: a grabber, a solid plate and the
 * navigation inset, over the dimmed app. A dialog cannot be translucent, so
 * the plate is the flattened glass every dialog already uses.
 */
@Composable
internal fun SheetShell(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FlitPalette.colors
    val scrim = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DialogDim()
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            // The space above the sheet is a door out, not a dead area.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clickable(
                        interactionSource = scrim,
                        indication = null,
                        onClickLabel = "Close",
                    ) {
                        onDismiss()
                    },
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                    .background(dialogPlate())
                    .navigationBarsPadding()
                    .padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.ink3.copy(alpha = 0.30f)),
                )
                Spacer(Modifier.height(14.dp))
                content()
            }
        }
    }
}

/** One thing in the tray: its name, its size, and a way out. */
@Composable
private fun PayloadRow(item: PayloadItem, onRemove: () -> Unit) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val known = item.bytes
    val sizeText = when {
        item.text != null -> "message"
        item.isDir && known != null ->
            "${item.files} files \u00b7 ${Formatter.formatShortFileSize(context, known)}"
        known != null -> Formatter.formatShortFileSize(context, known)
        else -> "size unknown"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sizeText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.ink3,
                maxLines = 1,
            )
        }
        IconTap(label = "Remove ${item.name}", onClick = onRemove) {
            CloseGlyph(tint = colors.ink3)
        }
    }
}

// -------------------------------------------------------------- transfer --

/**
 * The transfer in flight, or the one that just ended, as the mini player with
 * its room expanded. It carries sends only: an arrival is already the beacon.
 * The same two-pixel track sits at the same top edge, the same phase sentence
 * names what is happening and the same tabular percentage sits at the end of
 * the row, so opening the strip does not change the story, only the space.
 */
@Composable
private fun TransferPanel(
    transfer: TransferUi,
    celebrated: Boolean,
    onCelebrated: (ULong) -> Unit,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }
    val onGlass = MaterialTheme.colorScheme.onBackground
    val danger = MaterialTheme.colorScheme.error
    val accent = MaterialTheme.colorScheme.primary

    val percent = (transfer.fraction * 100f).roundToInt().coerceIn(0, 100)
    val files = if (transfer.files == 1) "1 file" else "${transfer.files} files"
    val settled = transfer.done

    val headline = when {
        transfer.problem != null && transfer.finished -> "Partly sent"
        transfer.problem != null -> "Didn't send"
        transfer.cancelled -> "Cancelled"
        transfer.finished -> "Sent"
        else -> transfer.label
    }
    val phase = when (transfer.phase) {
        "waiting" -> "Waiting for the other device to accept\u2026"
        "finishing" -> "Checking what arrived\u2026"
        "streaming" -> if (transfer.files > 0) {
            "Sending \u00b7 ${transfer.filesDone} of ${transfer.files} files"
        } else {
            "Sending"
        }
        else -> "Getting ready\u2026"
    }
    val detail = when {
        transfer.problem != null -> transfer.problem.orEmpty()
            .replaceFirstChar { it.uppercaseChar() }
        transfer.cancelled -> "Stopped. Nothing else was sent."
        transfer.finished -> if (transfer.total > 0L) {
            "$files \u00b7 ${size(transfer.total)}"
        } else {
            files
        }
        else -> phase
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 4.dp),
        thickness = GlassThickness.Panel,
        // The sheet is 36 dp at its top; an 8 dp gap gives the card its 28,
        // one step in so the two corners never share a radius.
        shape = RoundedCornerShape(28.dp),
    ) {
        if (!settled) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(accent.copy(alpha = 0.14f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(transfer.fraction.coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(accent),
                )
            }
        }

        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                when {
                    transfer.finished && transfer.problem == null -> CompletionMark(
                        id = transfer.id,
                        celebrated = celebrated,
                        onCelebrated = onCelebrated,
                    )
                    transfer.problem != null || transfer.cancelled ->
                        CloseGlyph(tint = danger)
                    else -> SendGlyph(tint = accent)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (transfer.problem != null) danger else onGlass,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = if (transfer.problem != null) danger else colors.ink3,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!settled && transfer.total > 0L) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$percent%",
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.ink2,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                if (transfer.problem != null && !transfer.finished) {
                    TextButton(onClick = onRetry) {
                        Text(text = "Retry", color = danger)
                    }
                }
                TextButton(onClick = if (settled) onDismiss else onCancel) {
                    Text(
                        text = if (settled) "Done" else "Cancel",
                        color = if (settled) accent else colors.ink2,
                    )
                }
            }
        }
    }
}

/**
 * The completion moment: one check drawn along its path after a short beat,
 * and a single soft halo that fades once. It speaks to the hand as well as the
 * eye, and it never loops.
 */
@Composable
private fun CompletionMark(
    id: ULong,
    celebrated: Boolean,
    onCelebrated: (ULong) -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val reduceMotion = rememberReduceMotion()
    val view = LocalView.current
    var landed by remember(id) { mutableStateOf(celebrated) }

    LaunchedEffect(id, celebrated) {
        if (celebrated) {
            landed = true
            return@LaunchedEffect
        }
        if (!reduceMotion) delay(120)
        landed = true
        FlitHaptics.confirm(view)
        onCelebrated(id)
    }

    val draw by animateFloatAsState(
        targetValue = if (landed) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 260),
        label = "check-draw",
    )
    val halo by animateFloatAsState(
        targetValue = if (landed) 0f else 0.18f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 320),
        label = "check-halo",
    )

    Canvas(modifier = Modifier.size(26.dp)) {
        drawCircle(color = accent.copy(alpha = halo), radius = size.minDimension / 2f)
        val path = Path().apply {
            moveTo(size.width * 0.20f, size.height * 0.54f)
            lineTo(size.width * 0.43f, size.height * 0.74f)
            lineTo(size.width * 0.82f, size.height * 0.29f)
        }
        val measure = PathMeasure().apply { setPath(path, false) }
        val drawn = Path()
        measure.getSegment(0f, measure.length * draw, drawn, true)
        drawPath(
            path = drawn,
            color = accent,
            style = Stroke(
                width = 2.4.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            ),
        )
    }
}

// ------------------------------------------------------------ confirm --

/**
 * The gate between the Send capsule and the engine when the person asked to be
 * sure. It names the same three things the strip does — how many, how large,
 * and where — because a confirmation that hides one of them is a speed bump.
 */
@Composable
internal fun ConfirmSendSheet(
    pending: PendingSend,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current

    val items = if (pending.items == 1) "1 item" else "${pending.items} items"
    val files = if (pending.files == 1) "1 file" else "${pending.files} files"
    val size = if (pending.bytes > 0L) {
        " \u00b7 ${Formatter.formatShortFileSize(context, pending.bytes)}"
    } else {
        ""
    }
    val where = pending.targets.joinToString(", ").ifEmpty { "no destination" }

    SheetShell(onDismiss = onCancel) {
        Text(
            text = "Send?",
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "$items \u00b7 $files$size",
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
            color = colors.ink2,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "To $where",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(16.dp))
        AccentCapsule(
            label = "Send",
            enabled = true,
            onClickLabel = "Send",
            onClick = onConfirm,
        )
        TextButton(
            onClick = onCancel,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        ) {
            Text(
                text = "Cancel",
                style = MaterialTheme.typography.labelMedium,
                color = colors.ink2,
            )
        }
    }
}
