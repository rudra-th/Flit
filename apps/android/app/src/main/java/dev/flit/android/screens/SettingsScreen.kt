package dev.flit.android.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchColors
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.flit.android.*
import dev.flit.android.ui.*

// --------------------------------------------------------------- settings --

/**
 * Eight categories, each a sheet of glass with a sentence-case name above it.
 * The page is long on purpose: every control on it changes something, and a
 * setting that hides behind another page is a setting nobody finds.
 *
 * The first card opens with the identity block, because who this phone is
 * decides what every other row means.
 */
@Composable
internal fun SettingsScreen(
    state: HomeState,
    listState: LazyListState,
    onRename: () -> Unit,
    onSetTheme: (String) -> Unit,
    onSetDesign: (String) -> Unit,
    onSetReduceMotion: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetConfirmSend: (Boolean) -> Unit,
    onSetRememberDevice: (Boolean) -> Unit,
    onSetKeepAwake: (Boolean) -> Unit,
    onSetNotifyTransfers: (Boolean) -> Unit,
    onSetCheckUpdates: (Boolean) -> Unit,
    onSetAutoAccept: (Boolean) -> Unit,
    onChooseFolder: () -> Unit,
    onForgetFolder: () -> Unit,
    onForgetTrusted: (String) -> Unit,
    onForgetAllTrusted: () -> Unit,
    onClearSentHistory: () -> Unit,
    onResetIdentity: () -> Unit,
    onCheckUpdate: () -> Unit,
    onAskNotifications: () -> Unit,
    onSay: (String) -> Unit,
) {
    val colors = FlitPalette.colors
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val device = state.device
    val version = remember(context) { versionLabel(context) }
    val manager = remember(context) {
        context.getSystemService(android.app.NotificationManager::class.java)
    }
    var panel by remember { mutableStateOf<SettingsPanel?>(null) }
    var resetOpen by remember { mutableStateOf(false) }
    var forgetAllOpen by remember { mutableStateOf(false) }

    // Notification access can change outside the app, so the one fact that
    // reads it is re-read whenever the screen comes back.
    var resumeTick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { resumeTick++ }
    val notificationsOn = remember(resumeTick, manager) {
        manager?.areNotificationsEnabled() == true
    }
    val blocked = state.notifyTransfers &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        !notificationsOn &&
        state.noticesAsked

    val copy: (String, String) -> Unit = { text, said ->
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            bottom = FlitInsets.BarClearance,
        ),
    ) {
        item(key = "this-phone") {
            SettingsCard(title = "This phone") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Monogram(name = device?.alias.orEmpty(), size = 62)
                    Spacer(Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = device?.alias ?: "This device",
                            style = MaterialTheme.typography.displaySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "This device",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = shortFingerprint(device?.fingerprint.orEmpty())
                                .ifBlank { "No fingerprint yet" },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                            ),
                            color = colors.ink3,
                        )
                    }
                }
                Text(
                    text = "Other devices see this name. Anyone can type any name, " +
                        "so the fingerprint \u2014 not the name \u2014 is what Flit " +
                        "pins on the first send.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 6.dp, bottom = 10.dp),
                )
                CardRule()
                SettingLine(
                    title = "Name",
                    detail = device?.alias ?: "This device",
                    actionLabel = "Change",
                    onAction = onRename,
                )
                CardRule()
                SettingLine(
                    title = "Fingerprint",
                    detail = groupedFingerprint(device?.fingerprint.orEmpty())
                        .ifBlank { "Starting\u2026" },
                    mono = true,
                    actionLabel = "Copy",
                    onAction = {
                        copy(device?.fingerprint.orEmpty(), "Fingerprint copied")
                    },
                )
                CardRule()
                SettingLine(
                    title = "Trusted devices",
                    detail = when (state.trusted.size) {
                        0 -> "No device is trusted yet."
                        1 -> "1 device skips the question."
                        else -> "${state.trusted.size} devices skip the question."
                    },
                    actionLabel = "Open",
                    onAction = { panel = SettingsPanel.Trusted },
                )
                CardRule()
                SettingLine(
                    title = "Reset identity",
                    detail = "A new key, a new fingerprint, and no device trusted.",
                    actionLabel = "Reset",
                    onAction = { resetOpen = true },
                )
            }
        }

        item(key = "receiving") {
            SettingsCard(title = "Receiving") {
                SwitchRow(
                    title = "Accept without asking",
                    detail = "Off asks before every send, apart from the keys you " +
                        "trusted in This phone.",
                    checked = state.autoAccept,
                    onCheckedChange = onSetAutoAccept,
                )
                CardRule()
                SettingLine(
                    title = state.receiveTreeName ?: "Flit's folders",
                    detail = if (state.receiveTreeName == null) {
                        "Files land in the Files app: Download/Flit, Pictures/Flit, " +
                            "Movies/Flit."
                    } else {
                        "Copies land in this folder. Flit keeps its own copy for " +
                            "opening and deleting."
                    },
                    actionLabel = "Choose",
                    onAction = onChooseFolder,
                )
                if (state.receiveTreeName != null) {
                    CardRule()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onForgetFolder) {
                            Text("Forget folder")
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Copies already made stay where they are.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                }
                CardRule()
                SwitchRow(
                    title = "Notify when a transfer ends",
                    detail = when {
                        blocked -> "Blocked for Flit. Allow notifications in Android " +
                            "settings, or the two quiet notices cannot appear."
                        !state.notifyTransfers ->
                            "Off. The consent question still appears; it is not a notice."
                        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ->
                            "On. Low importance and silent."
                        !state.noticesAsked ->
                            "On. Android asks for permission the first time it is needed."
                        else -> "On. Low importance and silent."
                    },
                    checked = state.notifyTransfers,
                    onCheckedChange = { enabled ->
                        onSetNotifyTransfers(enabled)
                        if (enabled) onAskNotifications()
                    },
                )
                if (blocked) {
                    CardRule()
                    SettingLine(
                        title = "Notification permission",
                        detail = "Android is refusing Flit's two transfer notices.",
                        actionLabel = "Settings",
                        onAction = { openNotificationSettings(context) },
                    )
                }
                CardRule()
                SwitchRow(
                    title = "Keep the screen awake",
                    detail = "Only while a transfer or an offer is live.",
                    checked = state.keepAwake,
                    onCheckedChange = onSetKeepAwake,
                )
            }
        }

        item(key = "sending") {
            SettingsCard(title = "Sending") {
                SwitchRow(
                    title = "Confirm before sending",
                    detail = "A sheet names the count, the size and the destination " +
                        "before anything leaves.",
                    checked = state.confirmSend,
                    onCheckedChange = onSetConfirmSend,
                )
                CardRule()
                SwitchRow(
                    title = "Remember the last device",
                    detail = "The last device you sent to is ticked when it appears " +
                        "again. It still has to prove its key.",
                    checked = state.rememberDevice,
                    onCheckedChange = onSetRememberDevice,
                )
            }
        }

        item(key = "appearance") {
            SettingsCard(title = "Appearance") {
                ThemeSegments(selected = state.theme, onSelect = onSetTheme)
                CardRule()
                Text(
                    text = "Palette",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(top = 12.dp),
                )
                val youAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                // What the app is actually drawing with, not what the file
                // says: below Android 12 a stored Material You choice cannot
                // be honoured, and the card must show the palette in front of
                // the person rather than a selection that never applied.
                val effective = if (youAvailable) state.design else Design.DEFAULT
                val glass = FlitGlassPalette.colors
                val scheme = MaterialTheme.colorScheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 10.dp)
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DesignTile(
                        title = "Flit green",
                        detail = "The same green on every phone, frosted glass.",
                        selected = effective != Design.MATERIAL_YOU,
                        swatch = listOf(
                            glass.bloomA.copy(alpha = 1f),
                            glass.bloomB.copy(alpha = 1f),
                            glass.bloomC.copy(alpha = 1f),
                        ),
                        onClick = { onSetDesign(Design.DEFAULT) },
                    )
                    DesignTile(
                        title = "Material You",
                        detail = if (youAvailable) {
                            "Frosted glass in the wallpaper's colours"
                        } else {
                            "Needs Android 12 or later; this phone keeps Flit's colours."
                        },
                        selected = effective == Design.MATERIAL_YOU && youAvailable,
                        enabled = youAvailable,
                        swatch = listOf(
                            scheme.primary,
                            scheme.secondary,
                            scheme.tertiary,
                        ),
                        onClick = { onSetDesign(Design.MATERIAL_YOU) },
                    )
                }
                CardRule()
                SwitchRow(
                    title = "Reduce motion",
                    detail = "The rings, the breath, the check and the page pushes " +
                        "stop moving. Android's animator scale also decides.",
                    checked = state.reduceMotion,
                    onCheckedChange = onSetReduceMotion,
                )
                CardRule()
                SwitchRow(
                    title = "Haptics",
                    detail = "Every tick and confirm, including the new dock scrub.",
                    checked = state.haptics,
                    onCheckedChange = onSetHaptics,
                )
            }
        }

        item(key = "network") {
            SettingsCard(title = "Network") {
                val dot = when (device?.discovery) {
                    "running" -> MaterialTheme.colorScheme.primary
                    "unavailable" -> colors.caution
                    else -> colors.ink3
                }
                val verdict = when (device?.discovery) {
                    "running" -> "Ready on this Wi\u2011Fi"
                    "unavailable" -> "Multicast is blocked"
                    null -> "Starting\u2026"
                    else -> "Discovery is off"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .padding(top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(dot, CircleShape),
                    )
                    Spacer(Modifier.width(9.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Discovery",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = verdict,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = if (device?.discovery == "unavailable") {
                                "Receiving is not affected; the address below " +
                                    "reaches this phone directly."
                            } else {
                                "A fact, not a switch. The engine announces this " +
                                    "phone so the other side needs nothing typed."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                }
                CardRule()
                SettingLine(
                    title = "Address",
                    detail = device?.addr.orEmpty().ifBlank { "Not known" },
                    mono = true,
                    actionLabel = "Copy",
                    onAction = { copy(device?.addr.orEmpty(), "Address copied") },
                )
                CardRule()
                SettingLine(
                    title = "Network check",
                    detail = "Wi\u2011Fi interface, multicast lock, peers heard and the " +
                        "last engine error.",
                    actionLabel = "Open",
                    onAction = { panel = SettingsPanel.Network },
                )
            }
        }

        item(key = "updates") {
            SettingsCard(title = "Updates") {
                SwitchRow(
                    title = "Check at launch",
                    detail = "Silent and once per launch. Off keeps the app quiet " +
                        "until you ask.",
                    checked = state.checkUpdates,
                    onCheckedChange = onSetCheckUpdates,
                )
                CardRule()
                SettingLine(
                    title = "Check now",
                    detail = "Opens the latest release on GitHub, where the APK " +
                        "lives. Android still asks before the first install.",
                    actionLabel = "Open",
                    onAction = onCheckUpdate,
                )
                CardRule()
                SettingLine(
                    title = "Version",
                    detail = version,
                    mono = true,
                )
            }
        }

        item(key = "privacy") {
            SettingsCard(title = "Privacy") {
                val settledSends = state.transfers.count {
                    it.direction == "send" && it.done
                }
                SettingLine(
                    title = "Forget all trusted devices",
                    detail = when {
                        state.trusted.isEmpty() -> "No key is trusted on this phone."
                        state.autoAccept -> state.trusted.size.let { count ->
                            if (count == 1) {
                                "1 key is pinned. Accept without asking still takes " +
                                    "the next device."
                            } else {
                                "$count keys are pinned. Accept without asking still " +
                                    "takes the next device."
                            }
                        }
                        state.trusted.size == 1 ->
                            "1 key will have to prove itself again."
                        else -> "${state.trusted.size} keys will have to prove " +
                            "themselves again."
                    },
                    actionLabel = if (state.trusted.isEmpty()) null else "Forget",
                    onAction = if (state.trusted.isEmpty()) {
                        null
                    } else {
                        { forgetAllOpen = true }
                    },
                )
                CardRule()
                SettingLine(
                    title = "Clear sent history",
                    detail = if (settledSends == 0) {
                        "No send has settled this session."
                    } else {
                        "Removes this session's $settledSends settled send" +
                            (if (settledSends == 1) "" else "s") +
                            " from Recent. Received files stay."
                    },
                    actionLabel = if (settledSends == 0) null else "Clear",
                    onAction = if (settledSends == 0) null else onClearSentHistory,
                )
            }
        }

        item(key = "about") {
            SettingsCard(title = "About") {
                SettingLine(
                    title = "Source code",
                    detail = "The whole app, both sides, on GitHub.",
                    actionLabel = "Open",
                    onAction = { openUrl(context, SOURCE, onSay) },
                )
                CardRule()
                SettingLine(
                    title = "License",
                    detail = "MIT or Apache\u20112.0, at your option.",
                    actionLabel = "Open",
                    onAction = { openUrl(context, LICENSE, onSay) },
                )
                CardRule()
                SettingLine(
                    title = "Copy diagnostics",
                    detail = "Version, build, ABI, network state and the last error, " +
                        "as plain text.",
                    actionLabel = "Copy",
                    onAction = {
                        copy(diagnostics(state, version), "Diagnostics copied")
                    },
                )
                Text(
                    text = "Flit $version \u00b7 preview. Files stay on the devices; " +
                        "transfers are encrypted on this Wi\u2011Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
                )
            }
        }

        item(key = "tail") {
            Spacer(Modifier.height(8.dp))
        }
    }

    when (panel) {
        SettingsPanel.Trusted -> TrustedPanel(
            state = state,
            onDismiss = { panel = null },
            onForget = onForgetTrusted,
        )
        SettingsPanel.Network -> NetworkPanel(
            state = state,
            onDismiss = { panel = null },
            onSay = onSay,
        )
        null -> Unit
    }

    if (resetOpen) {
        ResetIdentityDialog(
            onDismiss = { resetOpen = false },
            onConfirm = {
                resetOpen = false
                onResetIdentity()
            },
        )
    }

    if (forgetAllOpen) {
        ConfirmDialog(
            title = "Forget every trusted device?",
            body = if (state.autoAccept) {
                "Every key pinned on this phone will be removed. Accept without " +
                    "asking is on, so the next device that sends will still be " +
                    "accepted without a question; switch it off in Receiving if " +
                    "you want to be asked. Nothing already received is touched."
            } else {
                "Every key pinned on this phone will be removed. Each device " +
                    "will have to prove itself and be trusted again. Nothing " +
                    "already received is touched."
            },
            confirmLabel = "Forget all",
            onConfirm = {
                forgetAllOpen = false
                onForgetAllTrusted()
            },
            onDismiss = { forgetAllOpen = false },
        )
    }
}

private enum class SettingsPanel { Trusted, Network }

// ----------------------------------------------------------------- rows --

/**
 * A preference is the whole row: the switch itself is the drawn state, and
 * the row is the target, so a thumb on the sentence changes the sentence.
 */
@Composable
private fun SwitchRow(
    title: String,
    detail: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = FlitPalette.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp)
            .pressToggle(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = flitSwitchColors(),
            modifier = Modifier.clearAndSetSemantics { },
        )
    }
}

@Composable
private fun flitSwitchColors(): SwitchColors {
    val colors = FlitPalette.colors
    return SwitchDefaults.colors(
        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
        checkedTrackColor = MaterialTheme.colorScheme.primary,
        checkedBorderColor = Color.Transparent,
        uncheckedThumbColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.62f),
        uncheckedTrackColor = colors.ink3.copy(alpha = 0.20f),
        uncheckedBorderColor = Color.Transparent,
    )
}

/** System, light or dark, as three equal choices in one drawn track. */
@Composable
private fun ThemeSegments(selected: String, onSelect: (String) -> Unit) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(16.dp)
    val choices = listOf(
        ThemeMode.SYSTEM to "System",
        ThemeMode.LIGHT to "Light",
        ThemeMode.DARK to "Dark",
    )

    Column(modifier = Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp)) {
        Text(
            text = "Theme",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .clip(shape)
                .background(colors.ink3.copy(alpha = 0.10f))
                .padding(3.dp),
        ) {
            choices.forEach { (value, label) ->
                val on = selected == value
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (on) accent else Color.Transparent)
                        .pressSelect(
                            selected = on,
                            role = Role.RadioButton,
                            onClick = { onSelect(value) },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (on) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            colors.ink2
                        },
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "System follows this phone's dark mode.",
            style = MaterialTheme.typography.bodySmall,
            color = colors.ink3,
        )
    }
}

// ---------------------------------------------------------------- facts --

/** Where the source and the licence live. */
private const val SOURCE = "https://github.com/rudra-th/Flit"
private const val LICENSE = "https://github.com/rudra-th/Flit/blob/main/LICENSE-MIT"

/** "0.4.0 (6)", from the package that was actually installed. */
private fun versionLabel(context: Context): String {
    val info = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0)
    }.getOrNull() ?: return "Not known"
    val name = info.versionName ?: "Not known"
    return "$name (${PackageInfoCompat.getLongVersionCode(info)})"
}

/** Everything a bug report needs, as plain text the person can read first. */
private fun diagnostics(state: HomeState, version: String): String = buildString {
    appendLine("Flit $version")
    appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    appendLine("device: ${Build.MANUFACTURER} ${Build.MODEL}")
    appendLine("abi: ${Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"}")
    appendLine("design: ${state.design}")
    appendLine("theme: ${state.theme}")
    appendLine("discovery: ${state.device?.discovery ?: "unknown"}")
    appendLine("interface: ${state.interfaceName ?: "unknown"}")
    appendLine("multicast: ${if (state.multicastHeld) "held" else "not held"}")
    appendLine("address: ${state.device?.addr ?: "unknown"}")
    appendLine("peers: ${state.peers.size}")
    appendLine("trusted: ${state.trusted.size}")
    appendLine("last error: ${state.lastError ?: "none"}")
}

/** Hand a URL to the browser; Flit never renders a web page itself. */
private fun openUrl(context: Context, url: String, onSay: (String) -> Unit) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
    runCatching { context.startActivity(intent) }
        .onFailure { onSay("No browser is available to open that page.") }
}

/** Flit's own notification page, where a refusal can be undone. */
private fun openNotificationSettings(context: Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    runCatching { context.startActivity(intent) }
}
