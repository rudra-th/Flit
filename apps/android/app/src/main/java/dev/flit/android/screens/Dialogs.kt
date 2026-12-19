package dev.flit.android.screens

import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.flit.android.*
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ui.*

// -------------------------------------------------------------- dialogs --

/**
 * The plate every question shares. A 30 dp radius on the material's solid
 * dialog fill, a 34% dim on the window behind it, and one entrance: 0.97 to 1
 * and clear over 200 ms. It does not drag, because a question is not a sheet
 * that can be half-answered by accident, and the space around it is a door out.
 */
@Composable
internal fun FlitDialog(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    var entered by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { entered = true }
    val reveal by animateFloatAsState(
        targetValue = if (entered || reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 200),
        label = "dialog-in",
    )
    val scrim = remember { MutableInteractionSource() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DialogDim()
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .graphicsLayer {
                        alpha = reveal
                        scaleX = 0.97f + 0.03f * reveal
                        scaleY = 0.97f + 0.03f * reveal
                    }
                    .clip(RoundedCornerShape(30.dp))
                    .background(dialogPlate())
                    .padding(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 20.dp),
                content = content,
            )
        }
    }
}

/** The one title size on a plate, so every question opens the same way. */
@Composable
internal fun DialogTitle(text: String, maxLines: Int = 2) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * A capsule on a plate. The filled one is the answer the dialog exists for;
 * the quiet one is the way back; danger is the filled one in the error tone.
 * All three are 48 dp and share the capsule, so a destructive action is never
 * a smaller target than a safe one.
 */
@Composable
internal fun RowScope.DialogButton(
    label: String,
    filled: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true,
    danger: Boolean = false,
) {
    val colors = FlitPalette.colors
    val view = LocalView.current
    val fill = when {
        !enabled -> colors.ink3.copy(alpha = 0.06f)
        danger -> MaterialTheme.colorScheme.error
        filled -> MaterialTheme.colorScheme.primary
        else -> Color.Transparent
    }
    val labelColor = when {
        !enabled -> colors.ink3
        danger -> MaterialTheme.colorScheme.onError
        filled -> MaterialTheme.colorScheme.onPrimary
        else -> colors.ink2
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .clip(CircleShape)
            .background(fill)
            .then(
                if (!filled && !danger) {
                    Modifier.border(1.dp, colors.line.copy(alpha = 0.8f), CircleShape)
                } else {
                    Modifier
                },
            )
            .pressClick(
                enabled = enabled,
                role = Role.Button,
                onClick = {
                    if (filled || danger) FlitHaptics.confirm(view) else FlitHaptics.tick(view)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = labelColor,
        )
    }
}

/** Editing the name is a label change, not an identity change: say so once. */
@Composable
internal fun RenameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    val cleaned = draft.trim().split(Regex("\\s+")).joinToString(" ")

    FlitDialog(onDismiss = onDismiss) {
        DialogTitle("Name this phone")
        Spacer(Modifier.height(10.dp))
        Text(
            text = "Other devices show this name. Anyone can type any name, so " +
                "Flit pins the fingerprint, not the name.",
            style = MaterialTheme.typography.bodyMedium,
            color = FlitPalette.colors.ink2,
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { if (it.length <= MAX_NAME_CHARS) draft = it },
            singleLine = true,
            label = { Text("Name") },
            supportingText = { Text("${cleaned.length}/$MAX_NAME_CHARS") },
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogButton(label = "Cancel", filled = false, onClick = onDismiss)
            DialogButton(
                label = "Save",
                filled = true,
                enabled = cleaned.isNotEmpty(),
                onClick = { onSave(cleaned) },
            )
        }
    }
}

/** Longest name the engine will announce. */
private const val MAX_NAME_CHARS = 32

/**
 * A received text, kept in the hidden inbox and read here as text.
 *
 * The full text is selectable and scrolls in its own pane, so a long note
 * never pushes the actions off a small screen. Copy, Share, Save as `.txt`
 * and Delete are the four things a person might want; none of them is a file
 * operation until the person explicitly chooses Save.
 */
@Composable
internal fun TextSheetDialog(
    file: ReceivedFile,
    onDismiss: () -> Unit,
    onCopy: () -> Boolean,
    onShare: () -> Boolean,
    onSave: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val reduceMotion = rememberReduceMotion()
    var entered by remember(file.storedAs) { mutableStateOf(false) }
    LaunchedEffect(file.storedAs) { entered = true }
    val reveal by animateFloatAsState(
        targetValue = if (entered || reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 200),
        label = "text-sheet-in",
    )
    var copied by remember(file.storedAs) { mutableStateOf(false) }
    val scrim = remember { MutableInteractionSource() }
    val sender = file.sender.trim()
    val meta = listOfNotNull(
        sender.takeIf { it.isNotEmpty() }?.let { "From $it" },
        "received " + whenChanged(file.modified.toLong()),
    ).joinToString(" \u00b7 ")
    // A receipt can hold a large note (the wire caps a manifest at 64 MiB).
    // Laying out millions of characters in one Text would stall the sheet, so
    // the pane shows a generous prefix while Copy, Share and Save keep the
    // full text.
    val shown = remember(file.storedAs, file.text) {
        if (file.text.length <= TEXT_SHEET_DISPLAY_CHARS) {
            file.text
        } else {
            file.text.take(TEXT_SHEET_DISPLAY_CHARS)
        }
    }
    val clipped = file.text.length > shown.length

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        DialogDim()
        Box(modifier = Modifier.fillMaxSize()) {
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
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 560.dp)
                        .heightIn(max = maxHeight)
                        .graphicsLayer {
                            alpha = reveal
                            scaleX = 0.97f + 0.03f * reveal
                            scaleY = 0.97f + 0.03f * reveal
                        }
                        .clip(RoundedCornerShape(30.dp))
                        .background(dialogPlate())
                        .padding(start = 22.dp, end = 22.dp, top = 22.dp, bottom = 18.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(
                                    accent.copy(alpha = 0.10f),
                                    RoundedCornerShape(14.dp),
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            TextGlyph(tint = accent)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Text",
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = meta,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.ink3,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.04f))
                            .padding(14.dp)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        SelectionContainer {
                            Text(
                                text = shown.ifEmpty { "(empty)" },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                    if (clipped) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Showing the first $TEXT_SHEET_DISPLAY_CHARS " +
                                "characters. Copy, Share and Save use the full text.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogButton(
                            label = if (copied) "Copied" else "Copy",
                            filled = false,
                            onClick = { if (onCopy()) copied = true },
                        )
                        DialogButton(
                            label = "Share",
                            filled = false,
                            onClick = { onShare() },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DialogButton(
                            label = "Save as .txt",
                            filled = false,
                            onClick = onSave,
                        )
                        DialogButton(
                            label = "Delete",
                            filled = true,
                            danger = true,
                            onClick = onDelete,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row {
                        DialogButton(label = "Close", filled = true, onClick = onDismiss)
                    }
                }
            }
        }
    }
}

/** Largest slice of a long text laid out in the sheet's Text node. */
private const val TEXT_SHEET_DISPLAY_CHARS = 100_000

/**
 * What can be done with a received file. The name is the title; the actions
 * are full-width capsules, and the destructive one wears the error colour.
 * Cancel stays visible: a plate with a delete on it should not depend on the
 * person knowing that the space around it is a door.
 */
@Composable
internal fun FileActionsDialog(
    file: ReceivedFile,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val size = Formatter.formatShortFileSize(context, file.bytes.toLong())

    FlitDialog(onDismiss = onDismiss) {
        DialogTitle(file.name, maxLines = 1)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "$size \u00b7 received " + whenChanged(file.modified.toLong()),
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(18.dp))
        if (!file.folder && !file.isText) {
            Row {
                DialogButton(label = "Share", filled = false, onClick = onShare)
            }
            Spacer(Modifier.height(10.dp))
        }
        Row {
            DialogButton(
                label = if (file.folder) "Delete folder" else "Delete",
                filled = true,
                danger = true,
                onClick = onDelete,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row {
            DialogButton(label = "Cancel", filled = false, onClick = onDismiss)
        }
    }
}

/**
 * A message, sent as text.
 *
 * The wire still labels a typed note with the offered name for older
 * receivers, but a current Flit keeps it as first-class text. The dialog says
 * that plainly instead of promising a file or pretending a chat exists.
 */
@Composable
internal fun MessageDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }

    FlitDialog(onDismiss = onDismiss) {
        DialogTitle("Write a message")
        Spacer(Modifier.height(10.dp))
        Text(
            text = "The other device receives it as text. A link, an address, " +
                "a note \u2014 it arrives as text you can read, copy, or save.",
            style = MaterialTheme.typography.bodyMedium,
            color = FlitPalette.colors.ink2,
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            label = { Text("Message") },
            minLines = 4,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogButton(label = "Cancel", filled = false, onClick = onDismiss)
            DialogButton(
                label = "Add",
                filled = true,
                enabled = draft.isNotBlank(),
                onClick = { onAdd(draft) },
            )
        }
    }
}

/** The way to reach a device whose announcement never arrived. */
@Composable
internal fun AddressDialog(
    onDismiss: () -> Unit,
    onUse: (String, String) -> Unit,
) {
    var addr by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val cleanAddr = addr.trim()
    val cleanFingerprint = fingerprint.trim()

    FlitDialog(onDismiss = onDismiss) {
        DialogTitle("Send to an address")
        Spacer(Modifier.height(10.dp))
        Text(
            text = "For a device on another network, or one whose announcement " +
                "did not arrive. The fingerprint is still what proves who answers. " +
                "On the other device, both are on its identity screen: Settings on " +
                "Android, This device on desktop.",
            style = MaterialTheme.typography.bodyMedium,
            color = FlitPalette.colors.ink2,
        )
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(
            value = addr,
            onValueChange = {
                addr = it
                error = null
            },
            singleLine = true,
            label = { Text("Address") },
            placeholder = { Text("192.168.1.20:47821") },
            isError = error != null && addressProblem(cleanAddr) != null,
        )
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = fingerprint,
            onValueChange = {
                fingerprint = it
                error = null
            },
            singleLine = true,
            label = { Text("Fingerprint") },
            placeholder = { Text("64 hex characters") },
            textStyle = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
            ),
            isError = error != null && !FINGERPRINT_SHAPE.matches(cleanFingerprint),
        )
        if (error != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                text = error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            DialogButton(label = "Cancel", filled = false, onClick = onDismiss)
            DialogButton(
                label = "Use",
                filled = true,
                enabled = cleanAddr.isNotEmpty() && cleanFingerprint.isNotEmpty(),
                onClick = {
                    // The same two checks the desktop form makes, so a typo is
                    // named here instead of becoming a failed dial or handshake.
                    val problem = addressProblem(cleanAddr)
                        ?: if (FINGERPRINT_SHAPE.matches(cleanFingerprint)) {
                            null
                        } else {
                            "The fingerprint is the 64-character key shown on the other device."
                        }
                    if (problem == null) {
                        onUse(cleanAddr, cleanFingerprint.lowercase())
                    } else {
                        error = problem
                    }
                },
            )
        }
    }
}

/** 0-255 per octet, no leading zeros: what the engine's own parser accepts. */
private val IPV4_SHAPE =
    Regex("""^(?:(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$""")

/** Brackets and a port are required; the engine parses the IPv6 inside them. */
private val IPV6_SHAPE = Regex("""^\[[0-9a-fA-F:]+\]$""")

/** An Ed25519 fingerprint is 64 hex characters. */
private val FINGERPRINT_SHAPE = Regex("""^[0-9a-fA-F]{64}$""")

/** Why this address will not dial, or null if it will. */
private fun addressProblem(text: String): String? {
    val colon = text.lastIndexOf(':')
    if (colon <= 0) return "Include the port, like 192.168.1.20:47821."
    val host = text.substring(0, colon)
    val port = text.substring(colon + 1).toIntOrNull()
    if ((!IPV4_SHAPE.matches(host) && !IPV6_SHAPE.matches(host)) || port == null ||
        port !in 1..65535
    ) {
        return "An address looks like 192.168.1.20:47821."
    }
    if (host == "0.0.0.0" || host == "255.255.255.255") {
        return "That is not an address a device answers on."
    }
    return null
}
