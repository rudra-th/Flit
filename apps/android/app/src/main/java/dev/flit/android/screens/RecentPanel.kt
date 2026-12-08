package dev.flit.android.screens

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.flit.android.*
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ui.*
import java.io.File

// ----------------------------------------------------------------- Recent --

/**
 * Everything that crossed, in the order it matters: what landed on this phone
 * first, grouped by the day it landed, then what this session sent. A receive
 * appears once, as the file it left, so the two lists never describe the same
 * byte twice.
 *
 * A panel rather than a sheet: the list can be long, and a tall sheet leaves
 * half a header showing above it. This arrives like the next screen and leaves
 * the same way, over the dock.
 */
@Composable
internal fun RecentPanel(
    state: HomeState,
    onDismiss: () -> Unit,
    onFileActions: (ReceivedFile) -> Unit,
) {
    val colors = FlitPalette.colors
    val sends = state.transfers.filter { it.direction == "send" }
    BackHandler(onBack = onDismiss)

    Box(modifier = Modifier.fillMaxSize()) {
        FrostField()

        Column(modifier = Modifier.fillMaxSize()) {
            // The same 60 dp band as the app's header, so the title's place is
            // taken by the record rather than by a second kind of chrome.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .height(60.dp)
                    .padding(start = 8.dp, end = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconTap(label = "Back to Flit", onClick = onDismiss) {
                    BackGlyph(tint = colors.ink2)
                }
                Spacer(Modifier.width(2.dp))
                Text(
                    text = "Recent",
                    style = MaterialTheme.typography.displaySmall,
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    bottom = 32.dp,
                ),
            ) {
                item(key = "recent-note") {
                    Text(
                        text = "What has landed on this phone, and what this " +
                            "session sent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }

                if (sends.isEmpty() && state.received.isEmpty()) {
                    item(key = "recent-empty") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 56.dp, bottom = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val accent = MaterialTheme.colorScheme.primary
                            EmptyGlyph(
                                near = accent.copy(alpha = 0.5f),
                                far = colors.ink3.copy(alpha = 0.18f),
                            )
                            Spacer(Modifier.height(18.dp))
                            Text(
                                text = "Nothing has crossed yet",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = "Send something to another device, or wait for " +
                                    "one to send to this phone.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.ink2,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            )
                        }
                    }
                }

                if (state.received.isNotEmpty()) {
                    item(key = "recent-received-head") {
                        SectionHeading(
                            title = "Received",
                            trailing = if (state.received.size == 1) {
                                "1 file"
                            } else {
                                "${state.received.size} files"
                            },
                        )
                    }
                    ledgerRows(state.received).forEach { row ->
                        when (row) {
                            is LedgerRow.Day -> item(key = "rday${row.label}") {
                                DayDivider(row.label)
                            }
                            is LedgerRow.File -> item(
                                key = "rfile${row.file.name}${row.file.modified}",
                            ) {
                                ReceivedRow(
                                    file = row.file,
                                    copy = state.copies[row.file.name],
                                    onActions = onFileActions,
                                )
                            }
                        }
                    }
                }

                if (sends.isNotEmpty()) {
                    item(key = "recent-sent-head") {
                        SectionHeading(
                            title = "Sent from this phone",
                            trailing = if (sends.size == 1) "1 send" else "${sends.size} sends",
                        )
                    }
                    items(sends, key = { "send${it.id}" }) { transfer ->
                        HistorySendRow(transfer = transfer)
                    }
                }
            }
        }
    }
}

/** One send in history: what left, how much of it, and where it ended. */
@Composable
private fun HistorySendRow(transfer: TransferUi) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error
    val status = when {
        transfer.cancelled -> "Stopped"
        transfer.problem != null -> "Failed"
        transfer.finished -> "Sent"
        else -> "In progress"
    }
    val size = when {
        transfer.total > 0L -> Formatter.formatShortFileSize(context, transfer.total)
        transfer.sent > 0L -> Formatter.formatShortFileSize(context, transfer.sent)
        else -> null
    }
    val detail = listOfNotNull(size, status).joinToString(" \u00b7 ")
    val settled = transfer.done

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(accent.copy(alpha = 0.10f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            SendGlyph(tint = accent)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = transfer.label,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = if (settled && (transfer.cancelled || transfer.problem != null)) {
                    danger
                } else {
                    colors.ink3
                },
            )
        }
    }
}


