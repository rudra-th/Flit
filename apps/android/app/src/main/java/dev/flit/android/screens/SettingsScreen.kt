package dev.flit.android.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.flit.android.*
import dev.flit.android.ui.*

// --------------------------------------------------------------- settings --


/**
 * Who this phone is, and what it does with what arrives. Every group is a sheet
 * of glass with its name above it: the page is long, so the eye needs landmarks
 * more than it needs another list.
 */
@Composable
internal fun SettingsTab(
    state: HomeState,
    listState: LazyListState,
    onRename: () -> Unit,
    onSetAutoAccept: (Boolean) -> Unit,
    onSetDesign: (String) -> Unit,
    onForgetTrusted: (String) -> Unit,
    onChooseFolder: () -> Unit,
    onForgetFolder: () -> Unit,
    onSay: (String) -> Unit,
) {
    val colors = FlitPalette.colors
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val device = state.device
    val version = remember {
        runCatching {
            context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionName
        }.getOrNull()
    }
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
        item(key = "identity") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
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
                        text = "This phone",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }
                TextButton(onClick = onRename) {
                    Text("Change")
                }
            }
            Text(
                text = "Other devices see this name. Anyone can type any name, so " +
                    "the fingerprint \u2014 not the name \u2014 is what Flit pins on " +
                    "the first send.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
                modifier = Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp),
            )
        }

        item(key = "this-phone") {
            SettingsCard(title = "Identity") {
                SettingLine(
                    title = "Fingerprint",
                    detail = groupedFingerprint(device?.fingerprint.orEmpty()),
                    mono = true,
                    actionLabel = "Copy",
                    onAction = { copy(device?.fingerprint.orEmpty(), "Fingerprint copied") },
                )
                CardRule()
                Text(
                    text = "Other devices pin this, not the name. Compare it out " +
                        "loud the first time you send.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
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
                        .padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(dot, CircleShape),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = verdict,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                CardRule()
                SettingLine(
                    title = "Address",
                    detail = device?.addr.orEmpty(),
                    mono = true,
                    actionLabel = "Copy",
                    onAction = { copy(device?.addr.orEmpty(), "Address copied") },
                )
                Text(
                    text = if (device?.discovery == "unavailable") {
                        "Discovery is how other devices find this one; receiving is " +
                            "not affected. The other device can send to the address above."
                    } else {
                        "Discovery is how other devices find this one. Nothing about " +
                            "it leaves the network."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
            }
        }

        item(key = "save-to") {
            SettingsCard(title = "Save to") {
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
                            .padding(top = 4.dp, bottom = 6.dp),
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
            }
        }

        item(key = "design") {
            SettingsCard(title = "Design") {
                val youAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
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
                        title = "Flit",
                        detail = "Frosted glass, the same on every phone",
                        selected = state.design != Design.MATERIAL_YOU,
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
                        selected = state.design == Design.MATERIAL_YOU && youAvailable,
                        enabled = youAvailable,
                        swatch = listOf(
                            scheme.primary,
                            scheme.secondary,
                            scheme.tertiary,
                        ),
                        onClick = { onSetDesign(Design.MATERIAL_YOU) },
                    )
                }
            }
        }

        item(key = "receiving") {
            SettingsCard(title = "Receiving") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp)
                        // The label is in the column; the row is the switch, so a
                        // tap anywhere on the sentence flips it and TalkBack reads
                        // the sentence as the switch's name.
                        .pressToggle(
                            value = state.autoAccept,
                            role = Role.Switch,
                            onValueChange = onSetAutoAccept,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Accept files without asking",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Off asks before every send, apart from the devices " +
                                "you trusted below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = state.autoAccept,
                        onCheckedChange = null,
                        // The stock switch is white on a white sheet in this
                        // theme; these colours keep the track a drawn thing in
                        // both light and night.
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onBackground
                                .copy(alpha = 0.62f),
                            uncheckedTrackColor = colors.ink3.copy(alpha = 0.20f),
                            uncheckedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                CardRule()
                Text(
                    text = "Trusted devices",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (state.trusted.isEmpty()) {
                    Text(
                        text = "None yet. Tick \u201cAlways accept\u201d on a transfer " +
                            "to add one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                } else {
                    state.trusted.forEach { fingerprint ->
                        // A live peer name is the current one; the saved
                        // name keeps the row legible when that device is
                        // off the network. Neither grants anything.
                        val alias = state.peers
                            .firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) }
                            ?.alias
                            ?.takeIf { it.isNotBlank() }
                            ?: state.trustedNames[fingerprint.lowercase()]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alias ?: "Trusted device",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = shortFingerprint(fingerprint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.ink3,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            TextButton(onClick = { onForgetTrusted(fingerprint) }) {
                                Text("Forget")
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }

        item(key = "about") {
            SettingsCard(title = "About") {
                SettingLine(
                    title = "Check for updates",
                    detail = "Opens the release page in your browser. Installing stays " +
                        "a deliberate sideload.",
                    actionLabel = "Open",
                    onAction = { openReleases(context, onSay) },
                )
                CardRule()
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
}


/** Where the releases live. `latest` is the same address the desktop updater
 * reads, so a person and an app arrive at the same page. */
private const val RELEASES = "https://github.com/rudra-th/Flit/releases/latest"

/**
 * Hand the update to the browser.
 *
 * The phone does not self-install: an app that can replace itself from a URL is
 * a much larger promise than this one makes, and installing stays a deliberate
 * sideload until a store exists.
 */
private fun openReleases(context: android.content.Context, onSay: (String) -> Unit) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES))
    runCatching { context.startActivity(intent) }
        .onFailure { onSay("No browser is available to open the release page.") }
}

