package dev.flit.android.screens

import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import dev.flit.android.*
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ui.*
import java.io.File
import java.time.format.DateTimeFormatter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

// ---------------------------------------------------------------- Receive --

/**
 * This phone's live receive face: whether it is discoverable, and what has
 * landed. The identity itself lives in Settings, so this panel is about the
 * moment rather than the device.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReceiveTab(
    state: HomeState,
    listState: LazyListState,
    onActions: (ReceivedFile) -> Unit,
    /** Android has not been asked yet, and this version of it can be. */
    askNotices: Boolean,
    onAllowNotices: () -> Unit,
) {
    val colors = FlitPalette.colors

    // The day header picks up its chrome band once the list has begun to
    // scroll, which is exactly when it can pin. Quantised so the band arrives
    // in visible steps rather than recomposing on every scrolled pixel.
    val pinned by remember(listState) {
        derivedStateOf {
            val progress = GlassMath.collapseProgress(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                48,
            )
            (progress * 20f).roundToInt() / 20f
        }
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
        item(key = "note") {
            val listening = state.device?.discovery == "running"
            val accent = MaterialTheme.colorScheme.primary
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (listening) accent.copy(alpha = 0.10f) else colors.ink3.copy(alpha = 0.06f),
                        )
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .background(if (listening) accent else colors.ink3, CircleShape),
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = if (listening) {
                            "Discoverable as ${state.device?.alias.orEmpty()}"
                        } else {
                            "Discovery is off"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (listening) MaterialTheme.colorScheme.onBackground else colors.ink2,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Anyone on this Wi\u2011Fi can see this phone. Nothing leaves " +
                        "the network.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp),
                )
            }
        }

        // Asked here, once, and not on first launch: a permission dialog before
        // the person has received anything is a dialog about nothing. It comes
        // before the ledger because it is about the next arrival, not about a
        // file that is already on disk. After a no the row is gone for good —
        // the system will not ask again either.
        if (askNotices) {
            item(key = "notices") {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 20.dp),
                    thickness = GlassThickness.Panel,
                    shape = RoundedCornerShape(24.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.06f),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Get told when a file arrives",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "One notification for an offer, and one when " +
                                    "a file has landed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.ink3,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onAllowNotices) {
                            Text("Allow", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }

        item(key = "received") {
            SectionHeading(
                title = "Received",
                trailing = when {
                    state.received.isEmpty() -> null
                    state.received.size == 1 -> "1 file"
                    else -> "${state.received.size} files"
                },
            )
        }

        // A copy is written out as each file lands, so the answer to "where did
        // it go?" is a folder the person chose or one the Files app already
        // knows. Android 9 and older have no permission-free way into the
        // public store, and saying so is better than a path that does not
        // exist. It is only worth saying once a file has actually landed.
        if (state.received.isNotEmpty()) {
            item(key = "where") {
                Text(
                    text = when {
                        state.receiveTreeName != null ->
                            "Copies are also saved in ${state.receiveTreeName}."
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                            "Copies are in the Files app: Download/Flit for documents, " +
                                "Pictures/Flit and Movies/Flit for photos and video."
                        else ->
                            "Files stay inside Flit on this version of Android. " +
                                "Open one and share it to save it elsewhere."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
            }
        }

        if (state.received.isEmpty()) {
            item(key = "empty-received") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "Nothing yet",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Files sent to ${state.device?.alias ?: "this phone"} " +
                            "land here and stay on the phone.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.ink2,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                }
            }
        } else {
            ledgerRows(state.received).forEach { row ->
                when (row) {
                    is LedgerRow.Day -> stickyHeader(key = "day${row.label}") {
                        DayDivider(row.label, band = pinned)
                    }
                    is LedgerRow.File -> item(
                        key = "file${row.file.name}${row.file.modified}",
                    ) {
                        ReceivedRow(
                            file = row.file,
                            copy = state.copies[row.file.name],
                            onActions = onActions,
                        )
                    }
                }
            }
        }
    }
}

internal sealed interface LedgerRow {
    data class Day(val label: String) : LedgerRow
    data class File(val file: ReceivedFile) : LedgerRow
}

/** Received files, grouped under the day they landed, newest day first. */
internal fun ledgerRows(files: List<ReceivedFile>): List<LedgerRow> {
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val rows = mutableListOf<LedgerRow>()
    var lastDay: LocalDate? = null
    for (file in files.sortedByDescending { it.modified }) {
        val day = Instant.ofEpochSecond(file.modified.toLong()).atZone(zone).toLocalDate()
        if (day != lastDay) {
            rows += LedgerRow.Day(
                when (day) {
                    today -> "Today"
                    today.minusDays(1) -> "Yesterday"
                    else -> day.format(DateTimeFormatter.ofPattern("d MMM"))
                },
            )
            lastDay = day
        }
        rows += LedgerRow.File(file)
    }
    return rows
}

/** The name's initials in a quiet accent wash, ringed like a lens. */
@Composable
private fun Avatar(alias: String?) {
    val accent = MaterialTheme.colorScheme.primary
    val initials = alias.orEmpty()
        .split(Regex("\\s+"))
        .filter { it.isNotEmpty() }
        .take(2)
        .joinToString("") { it.first().uppercase() }
        .ifEmpty { "?" }

    Box(
        modifier = Modifier
            .size(96.dp)
            // The name is the next line down; the circle is its picture.
            .clearAndSetSemantics { }
            .border(1.dp, accent.copy(alpha = 0.22f), CircleShape)
            .padding(5.dp)
            .background(accent.copy(alpha = 0.10f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.displaySmall,
            color = accent,
        )
    }
}

/**
 * One received file: its extension in mono, its name, its size and its day.
 * Tap opens it in the app that owns its type; long-press offers share and
 * delete, because those two are worth doing but not worth a visible affordance.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReceivedRow(
    file: ReceivedFile,
    /** Where else this file was written, or why it could not be. */
    copy: CopyNote?,
    onActions: (ReceivedFile) -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .pressCombinedClick(
                onClickLabel = "Open ${file.name}",
                onClick = { if (!file.folder) openReceived(context, resolveReceived(context, file.name)) },
                onLongClickLabel = "More actions",
                onLongClick = { onActions(file) },
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .background(accent.copy(alpha = 0.10f), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (file.folder) {
                    "DIR"
                } else {
                    file.name.substringAfterLast('.', "").uppercase().ifEmpty { "FILE" }
                },
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                letterSpacing = 0.4.sp,
                color = accent,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // The app copy is the ledger and never moves. This line is the
            // second copy: where it went, or the one sentence that explains
            // why the folder refused it.
            if (copy != null) {
                Text(
                    text = if (copy.ok) {
                        "Also in ${copy.folder}"
                    } else {
                        "Kept in Flit \u00b7 could not write to ${copy.folder}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (copy.ok) colors.ink3 else colors.caution,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = Formatter.formatShortFileSize(context, file.bytes.toLong()) +
                " \u00b7 " + whenChanged(file.modified.toLong()),
            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
            color = colors.ink3,
        )
    }
}

@Composable
internal fun DayDivider(label: String, band: Float = 0f) {
    val colors = FlitPalette.colors
    val glass = FlitGlassPalette.colors

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(glass.chromeFill.copy(alpha = glass.chromeFill.alpha * band))
            .heightIn(min = 28.dp)
            .padding(start = 2.dp, top = 8.dp, bottom = 4.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink3,
        )
    }
}

