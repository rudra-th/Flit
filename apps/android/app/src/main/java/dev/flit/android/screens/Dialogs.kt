package dev.flit.android.screens

import android.text.format.Formatter
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import dev.flit.android.*
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ui.*
import java.io.File

// -------------------------------------------------------------- dialogs --


/** Editing the name is a label change, not an identity change: say so once. */
@Composable
internal fun RenameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    val cleaned = draft.trim().split(Regex("\\s+")).joinToString(" ")

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Name this phone") },
        text = {
            Column {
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
            }
        },
        confirmButton = {
            TextButton(
                enabled = cleaned.isNotEmpty(),
                onClick = { onSave(cleaned) },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Longest name the engine will announce. */
private const val MAX_NAME_CHARS = 32

/**
 * What can be done with a received file. The name is the title; the actions
 * are two quiet rows, and the destructive one wears the error colour.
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

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                Text(
                    text = "$size · received " + whenChanged(file.modified.toLong()),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(10.dp))
                if (!file.folder) {
                    TextButton(
                        onClick = onShare,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Share", modifier = Modifier.fillMaxWidth())
                    }
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (file.folder) "Delete folder" else "Delete",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}

/**
 * A message, sent as a file.
 *
 * The engine has one payload path, so a note is saved on the other device as
 * an ordinary text file. The dialog says that instead of pretending a chat
 * exists on the other side.
 */
@Composable
internal fun MessageDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Write a message") },
        text = {
            Column {
                Text(
                    text = "The other device saves it as message.txt. A link, an " +
                        "address, a note — it arrives as text.",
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
            }
        },
        confirmButton = {
            TextButton(
                enabled = draft.isNotBlank(),
                onClick = { onAdd(draft) },
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Send to an address") },
        text = {
            Column {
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
            }
        },
        confirmButton = {
            TextButton(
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
            ) {
                Text("Use")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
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

