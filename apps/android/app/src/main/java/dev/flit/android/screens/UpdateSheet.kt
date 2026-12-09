package dev.flit.android.screens

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.flit.android.AndroidRelease
import dev.flit.android.UpdateUi
import dev.flit.android.ui.AccentCapsule
import dev.flit.android.ui.CheckGlyph
import dev.flit.android.ui.CloseGlyph
import dev.flit.android.ui.FlitPalette
import dev.flit.android.ui.GlassSurface
import dev.flit.android.ui.GlassThickness
import dev.flit.android.ui.RefreshGlyph
import dev.flit.android.ui.pressClick
import kotlin.math.roundToInt

/**
 * The quiet notice above the dock: one sentence, a glyph and a tap.
 *
 * It appears only after a check found something, and it is the same object
 * whether the news is a new version, a download in flight, a verified file
 * waiting for the installer or a failure worth retrying. The sheet repeats the
 * sentence with room for the details, so opening it never changes the story.
 */
@Composable
internal fun UpdateChip(
    update: UpdateUi,
    onOpen: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error

    val label = when (update) {
        is UpdateUi.Found -> "Flit ${update.release.version} is ready"
        is UpdateUi.Downloading -> {
            val percent = update.total
                ?.takeIf { it > 0L }
                ?.let { ((update.downloaded.toDouble() / it) * 100).roundToInt() }
            if (percent == null) {
                "Downloading the update"
            } else {
                "Downloading the update \u00b7 $percent%"
            }
        }
        is UpdateUi.Ready -> "Flit ${update.release.version} is ready to install"
        is UpdateUi.Failed -> "The update didn't finish"
        else -> return
    }

    GlassSurface(
        thickness = GlassThickness.Chrome,
        shape = CircleShape,
    ) {
        Row(
            modifier = Modifier
                .height(44.dp)
                .pressClick(
                    onClickLabel = "Open the update",
                    role = Role.Button,
                    onClick = onOpen,
                )
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when (update) {
                is UpdateUi.Ready -> CheckGlyph(tint = accent)
                is UpdateUi.Failed -> CloseGlyph(tint = danger)
                else -> RefreshGlyph(tint = accent)
            }
            Spacer(Modifier.width(9.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = if (update is UpdateUi.Failed) danger else FlitPalette.colors.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * The update, with room to say what will happen before it happens.
 *
 * One sheet tells the whole story of a version: what was found, how large it
 * is, what the download is doing, when the file is verified, and the moment
 * Android's own installer takes over. The only filled control is the next true
 * step; Not now is a quiet way out that leaves Settings in charge of asking
 * again.
 */
@Composable
internal fun UpdateSheet(
    update: UpdateUi,
    onDownload: () -> Unit,
    onInstall: () -> Unit,
    onRetry: () -> Unit,
    onNotNow: () -> Unit,
    onReadNotes: (AndroidRelease) -> Unit,
    onDismiss: () -> Unit,
) {
    if (update is UpdateUi.Idle) return

    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error
    val context = LocalContext.current

    SheetShell(onDismiss = onDismiss) {
        when (update) {
            is UpdateUi.Checking -> {
                Text(
                    text = "Checking for updates",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 1.8.dp,
                        color = accent,
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        text = "Asking the release page for the newest build\u2026",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }
                Spacer(Modifier.height(20.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = colors.ink2)
                    }
                }
            }

            is UpdateUi.Newest -> {
                Text(
                    text = "Flit is up to date",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "This is the newest build. Nothing needs to be installed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(18.dp))
                AccentCapsule(
                    label = "Done",
                    enabled = true,
                    onClick = onDismiss,
                )
            }

            is UpdateUi.Found -> {
                val release = update.release
                val size = Formatter.formatShortFileSize(context, release.size)
                Text(
                    text = "Flit ${release.version} is ready",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "$size \u00b7 version ${release.version}",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.ink3,
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "It downloads to this phone and is checked against its " +
                        "SHA-256 before anything opens. Android asks once whether " +
                        "Flit may install apps; after that the update goes straight in.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(2.dp))
                TextButton(onClick = { onReadNotes(release) }) {
                    Text("Read the notes", color = accent)
                }
                Spacer(Modifier.height(6.dp))
                AccentCapsule(
                    label = "Download and install",
                    enabled = true,
                    onClickLabel = "Download and install Flit ${release.version}",
                    onClick = onDownload,
                )
                NotNow(onNotNow)
            }

            is UpdateUi.Downloading -> {
                Text(
                    text = "Downloading the update",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(14.dp))
                val total = update.total ?: 0L
                val fraction = if (total > 0L) {
                    (update.downloaded.toDouble() / total).coerceIn(0.0, 1.0).toFloat()
                } else {
                    0f
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(accent.copy(alpha = 0.14f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction)
                            .height(2.dp)
                            .background(accent),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = if (total > 0L) {
                            "${Formatter.formatShortFileSize(context, update.downloaded)} " +
                                "of ${Formatter.formatShortFileSize(context, total)}"
                        } else {
                            "${Formatter.formatShortFileSize(context, update.downloaded)} so far"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFeatureSettings = "tnum",
                        ),
                        color = colors.ink3,
                    )
                    if (total > 0L) {
                        Text(
                            text = "${(fraction * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFeatureSettings = "tnum",
                            ),
                            color = colors.ink2,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "You can close this and keep using Flit; the download " +
                        "continues and only a file that matches its checksum is kept.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", color = colors.ink2)
                    }
                }
            }

            is UpdateUi.Ready -> {
                Text(
                    text = "Flit ${update.release.version} is ready to install",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "The file is verified. Android opens its own installer " +
                        "next; the first time, it asks whether Flit may install apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(18.dp))
                AccentCapsule(
                    label = "Install",
                    enabled = true,
                    onClickLabel = "Install Flit ${update.release.version}",
                    onClick = onInstall,
                )
                NotNow(onNotNow)
            }

            is UpdateUi.Failed -> {
                Text(
                    text = "The update didn't finish",
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = update.reason,
                    style = MaterialTheme.typography.bodySmall,
                    color = danger,
                )
                Spacer(Modifier.height(18.dp))
                AccentCapsule(
                    label = "Try again",
                    enabled = true,
                    onClick = onRetry,
                )
                NotNow(onNotNow)
            }

            is UpdateUi.Idle -> Unit
        }
    }
}

/** The quiet way out, at the same height as every other sheet's second verb. */
@Composable
private fun NotNow(onClick: () -> Unit) {
    val colors = FlitPalette.colors

    Spacer(Modifier.height(2.dp))
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        TextButton(onClick = onClick) {
            Text("Not now", color = colors.ink2)
        }
    }
}
