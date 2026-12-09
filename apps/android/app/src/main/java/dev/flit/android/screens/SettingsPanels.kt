package dev.flit.android.screens

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.flit.android.HomeState
import dev.flit.android.ui.BackGlyph
import dev.flit.android.ui.CardRule
import dev.flit.android.ui.FlitGlassPalette
import dev.flit.android.ui.FlitPalette
import dev.flit.android.ui.IconTap
import dev.flit.android.ui.Monogram
import dev.flit.android.ui.dialogPlate
import dev.flit.android.ui.shortFingerprint

// ---------------------------------------------------------------- panels --

/**
 * A settings panel is a whole page pushed over the app, not a sheet: the
 * trusted list can be long, and the network facts deserve to be read rather
 * than skimmed. It keeps the app's own header band so the way back is exactly
 * where a back arrow lives on every other surface.
 */
@Composable
internal fun SettingsSheet(
    title: String,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = FlitPalette.colors

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(FlitGlassPalette.colors.ground),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .height(60.dp)
                        .padding(start = 8.dp, end = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconTap(label = "Back to settings", onClick = onDismiss) {
                        BackGlyph(tint = colors.ink2)
                    }
                    Spacer(Modifier.width(2.dp))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.displaySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 32.dp),
                    content = content,
                )
            }
        }
    }
}

/**
 * Every key this phone will accept without asking again. The name is whatever
 * the device last called itself; the fingerprint is what was actually pinned,
 * and the number under each name is the only part that proves anything.
 */
@Composable
internal fun TrustedPanel(
    state: HomeState,
    onDismiss: () -> Unit,
    onForget: (String) -> Unit,
) {
    val colors = FlitPalette.colors

    SettingsSheet(title = "Trusted devices", onDismiss = onDismiss) {
        Text(
            text = "A trusted key skips the consent question. It never skips the " +
                "handshake: the other device still has to prove it holds this key.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(18.dp))

        if (state.trusted.isEmpty()) {
            Text(
                text = "No device is trusted yet.",
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Tick \u201cAlways accept\u201d on a transfer, or switch on " +
                    "Accept without asking, to pin a device the first time it sends.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
            )
            return@SettingsSheet
        }

        state.trusted.forEachIndexed { index, fingerprint ->
            if (index > 0) CardRule()
            val alias = state.peers
                .firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) }
                ?.alias
                ?.takeIf { it.isNotBlank() }
                ?: state.trustedNames[fingerprint.lowercase()]
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Monogram(name = alias.orEmpty(), size = 34)
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alias ?: "Trusted device",
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = shortFingerprint(fingerprint),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                        ),
                        color = colors.ink3,
                    )
                }
                TextButton(onClick = { onForget(fingerprint) }) {
                    Text("Forget")
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Text(
            text = "Forgetting a key means the next transfer from that device " +
                "asks again. Nothing already received is touched.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
    }
}

/**
 * What the network looks like from inside the engine: the interface it found,
 * whether it can hear multicast, who is around, and the last thing that went
 * wrong. A missing fact says so rather than drawing a zero.
 */
@Composable
internal fun NetworkPanel(
    state: HomeState,
    onDismiss: () -> Unit,
    onSay: (String) -> Unit,
) {
    val colors = FlitPalette.colors
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val addr = state.device?.addr

    SettingsSheet(title = "Network check", onDismiss = onDismiss) {
        Fact(
            title = "Wi\u2011Fi interface",
            value = state.interfaceName ?: "Not known",
        )
        CardRule()
        Fact(
            title = "Multicast",
            value = if (state.multicastHeld) "Lock held" else "Not held",
            detail = if (state.multicastHeld) {
                "This phone can hear other devices announce themselves."
            } else {
                "Announcements may be missed. Sending still works, and the address " +
                    "below reaches this phone directly."
            },
        )
        CardRule()
        Fact(
            title = "Address",
            value = addr ?: "Not known",
            mono = true,
            actionLabel = if (addr == null) null else "Copy",
            onAction = if (addr == null) {
                null
            } else {
                {
                    clipboard.setText(AnnotatedString(addr))
                    Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                }
            },
        )
        CardRule()
        Fact(
            title = "Peers heard",
            value = when (state.peers.size) {
                0 -> "None right now"
                1 -> "1 device"
                else -> "${state.peers.size} devices"
            },
            detail = state.peers.joinToString(", ") { it.alias }.takeIf { it.isNotBlank() },
        )
        CardRule()
        Fact(
            title = "Last engine error",
            value = state.lastError ?: "None this session",
            detail = if (state.lastError == null) {
                "A recovered fault is still kept here until the app restarts, so a " +
                    "flaky minute does not disappear without a trace."
            } else {
                null
            },
        )

        Spacer(Modifier.height(18.dp))
        Text(
            text = "Discovery is how other devices find this phone. The engine has " +
                "no switch for it, so this panel reports what is true instead of " +
                "pretending a toggle would change it.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
        Spacer(Modifier.height(10.dp))
        TextButton(
            onClick = {
                onSay("Network facts copied")
                clipboard.setText(AnnotatedString(networkFacts(state)))
            },
        ) {
            Text("Copy these facts")
        }
    }
}

/** One labelled fact inside a settings panel. */
@Composable
private fun Fact(
    title: String,
    value: String,
    mono: Boolean = false,
    detail: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = FlitPalette.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelSmall,
                color = colors.ink3,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = value,
                style = if (mono) {
                    MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    MaterialTheme.typography.bodyLarge
                },
            )
            if (detail != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(10.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

/** The same facts the panel shows, as one plain-text block for a bug report. */
private fun networkFacts(state: HomeState): String = buildString {
    appendLine("interface: ${state.interfaceName ?: "unknown"}")
    appendLine("multicast: ${if (state.multicastHeld) "held" else "not held"}")
    appendLine("address: ${state.device?.addr ?: "unknown"}")
    appendLine("peers: ${state.peers.size}")
    appendLine("last error: ${state.lastError ?: "none"}")
}

// --------------------------------------------------------------- dialogs --

/**
 * The one confirm that changes who this phone is. It says the consequence in
 * the same breath as the action, because a fingerprint that becomes a stranger
 * is not something a person should discover after tapping.
 */
@Composable
internal fun ResetIdentityDialog(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Reset this phone's identity?") },
        text = {
            Column {
                Text(
                    text = "The key that proves who this phone is will be deleted, " +
                        "every trusted device will be forgotten, and the receiver will " +
                        "restart with a new fingerprint.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FlitPalette.colors.ink2,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "Every other device will meet a stranger and must be " +
                        "trusted again. Files already received stay where they are.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FlitPalette.colors.ink2,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = "Reset identity",
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** A destructive choice with room for a sentence about what it really does. */
@Composable
internal fun ConfirmDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text(title) },
        text = {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = FlitPalette.colors.ink2,
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirmLabel,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
