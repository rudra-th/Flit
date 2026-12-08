package dev.flit.android.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.flit.android.*
import dev.flit.android.ui.*

// ------------------------------------------------------------------ dock --

/**
 * The tray: always on screen, because either half of a send may come first.
 *
 * Empty, it says nothing is chosen and offers the ways in. Full, it lists what
 * is going and names how many devices are ticked. Its send button is the only
 * filled accent control on the screen, and it is disabled until both halves of
 * the decision exist.
 */
@Composable
internal fun SendDock(
    payload: List<PayloadItem>,
    deviceCount: Int,
    typed: String?,
    enabled: Boolean,
    preparing: String?,
    onPick: () -> Unit,
    onFolder: () -> Unit,
    onText: () -> Unit,
    onRemove: (Long) -> Unit,
    onClear: () -> Unit,
    onClearTarget: () -> Unit,
    onSend: () -> Unit,
    onCancelFolder: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary

    val destination = when {
        typed != null -> "To $typed"
        deviceCount == 1 -> "To 1 device"
        deviceCount > 1 -> "To $deviceCount devices"
        else -> "No device chosen"
    }
    val count = when (payload.size) {
        0 -> "nothing yet"
        1 -> "1 item"
        else -> "${payload.size} items"
    }
    // A total is only honest when every row knows its size; a provider that
    // will not say leaves the header at the count rather than a guess.
    val total = payload.mapNotNull { it.bytes }
        .takeIf { it.size == payload.size && it.isNotEmpty() }
        ?.sum()
    val canSend = enabled && payload.isNotEmpty() && (typed != null || deviceCount > 0)
    val reason = when {
        !enabled -> null
        // The dock's own sentence already says this when there is nothing
        // chosen; repeating it beside three buttons made both hard to read.
        payload.isEmpty() -> null
        typed == null && deviceCount == 0 -> "Choose a device first."
        else -> null
    }
    val sendLabel = if (typed == null && deviceCount > 1) {
        "Send to $deviceCount devices"
    } else {
        "Send"
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        thickness = GlassThickness.Sheet,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append("To send \u00b7 ")
                            append(count)
                            if (total != null) {
                                append(" \u00b7 ")
                                append(Formatter.formatShortFileSize(context, total))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = destination,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (typed != null) {
                    IconTap(label = "Clear the address", onClick = onClearTarget) {
                        CloseGlyph(tint = colors.ink2)
                    }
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

            if (payload.isEmpty()) {
                // The sentence has to agree with the line above it: telling
                // someone to tick a device they have already ticked reads like
                // the app is not listening.
                val chosen = typed != null || deviceCount > 0
                Text(
                    text = if (chosen) {
                        "Nothing chosen yet. Pick files or write a message, and they " +
                            "go to the device ticked above."
                    } else {
                        "Nothing chosen yet. Pick files or write a message, then " +
                            "tick a device above."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 8.dp, end = 8.dp),
                )
            } else {
                Spacer(Modifier.height(8.dp))
                payload.take(PAYLOAD_ROWS).forEachIndexed { index, item ->
                    StaggerIn(index = index) {
                        PayloadRow(item = item, onRemove = { onRemove(item.id) })
                    }
                }
                if (payload.size > PAYLOAD_ROWS) {
                    Text(
                        text = "+ ${payload.size - PAYLOAD_ROWS} more",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (preparing != null) {
                // Counting and copying happen before anything is sent; saying
                // so is the difference between a slow phone and a broken one,
                // and the cancel is what makes a slow folder not a trap.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp, end = 2.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = preparing,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DockAction(label = "Files", onClick = onPick, tint = accent)
                    DockAction(label = "Folder", onClick = onFolder, tint = accent)
                    DockAction(label = "Message", onClick = onText, tint = accent)
                    Spacer(Modifier.weight(1f))
                }
                // Its own line: sharing a row with three buttons made every
                // word of it wrap.
                if (reason != null) {
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // A capsule, not a card: the one filled control on the screen.
            AccentCapsule(
                label = sendLabel,
                enabled = canSend && preparing == null,
                onClickLabel = sendLabel,
                onClick = onSend,
            )
        }
    }
}

/** How many payload rows the dock names before it counts the rest. */
private const val PAYLOAD_ROWS = 3

/** One thing in the tray: its name, its size, and a way out. */
@Composable
private fun PayloadRow(item: PayloadItem, onRemove: () -> Unit) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val known = item.bytes
    val sizeText = when {
        item.text != null -> "message"
        item.isDir && known != null ->
            "${item.files} files · ${Formatter.formatShortFileSize(context, known)}"
        known != null -> Formatter.formatShortFileSize(context, known)
        else -> "size unknown"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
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


/** A quiet action in the dock: text only, no fill. */
@Composable
private fun DockAction(
    label: String,
    onClick: () -> Unit,
    tint: Color,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = tint,
            disabledContentColor = tint.copy(alpha = 0.32f),
        ),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

