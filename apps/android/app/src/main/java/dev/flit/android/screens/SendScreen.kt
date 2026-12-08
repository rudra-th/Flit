package dev.flit.android.screens

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.flit.android.*
import dev.flit.android.ffi.PeerInfo
import dev.flit.android.ffi.ShareInfo
import dev.flit.android.ui.*
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// ------------------------------------------------------------------- Send --

/**
 * Devices are the content: a list of names, each row a checkbox and nothing
 * else. Ticking one is half of a decision, so a tap never opens a picker and
 * can never be a dead end.
 *
 * The tray under the list is always drawn. A device can be ticked first and
 * given a payload afterwards, or a payload staged and sent to several devices.
 * A computer that has nothing installed is still a destination: "Share with a
 * browser" opens the same picker and then holds the address that computer
 * needs.
 */
@Composable
internal fun SendTab(
    state: HomeState,
    listState: LazyListState,
    celebrated: ULong?,
    onCelebrated: (ULong) -> Unit,
    onToggle: (String) -> Unit,
    onRetryEngine: () -> Unit,
    onPick: () -> Unit,
    onFolder: () -> Unit,
    onShare: () -> Unit,
    onStopShare: () -> Unit,
    onCancelSend: (ULong) -> Unit,
    onRetrySend: (ULong) -> Unit,
    onDismissTransfer: () -> Unit,
    onAddress: () -> Unit,
    onText: () -> Unit,
    onClearTarget: () -> Unit,
    onSend: () -> Unit,
    onRemovePayload: (Long) -> Unit,
    onClearPayload: () -> Unit,
    onCancelFolder: () -> Unit,
) {
    val lanes = state.transfers.filterNot { it.id == state.accepted?.id }

    // Lanes sit above the list's anchor, so a new one can arrive already half
    // above the viewport. Starting a transfer is the one moment the list should
    // follow the app rather than the thumb.
    val newest = state.transfers.firstOrNull()?.id
    LaunchedEffect(newest) {
        if (newest != null) listState.animateScrollToItem(0)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            // The dock, and everything above it, stay clear of the floating bar.
            .padding(bottom = FlitInsets.BarClearance),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            state = listState,
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
        ) {
            // One send is one session per device, so several lanes can run at
            // once. The oldest come first, and the tail is only a count.
            items(lanes.take(LANES_SHOWN), key = { "lane-${it.id}" }) { lane ->
                TransferPanel(
                    transfer = lane,
                    celebrated = celebrated == lane.id,
                    onCelebrated = onCelebrated,
                    onCancel = { onCancelSend(lane.id) },
                    onRetry = { onRetrySend(lane.id) },
                    onDismiss = onDismissTransfer,
                )
            }
            if (lanes.size > LANES_SHOWN) {
                item(key = "more-lanes") {
                    Text(
                        text = "+ ${lanes.size - LANES_SHOWN} more",
                        style = MaterialTheme.typography.bodySmall,
                        color = FlitPalette.colors.ink3,
                        modifier = Modifier.padding(start = 4.dp, top = 2.dp),
                    )
                }
            }

            val share = state.share
            if (share != null) {
                item(key = "share") {
                    SharePanel(share = share, onStop = onStopShare)
                }
            }

            if (state.error != null) {
                item(key = "error") {
                    // Retry restarts the receiver. It used to open the file
                    // picker, which is the one thing a person whose app will
                    // not start does not want.
                    ErrorPanel(message = state.error, onRetry = onRetryEngine)
                }
            }

            if (state.device == null) {
                if (state.error == null) {
                    item(key = "starting") { StartingRow() }
                }
            } else {
                item(key = "nearby") {
                    SectionHeading(
                        title = "Nearby",
                        trailing = when {
                            state.refreshing && state.peers.isEmpty() -> "looking"
                            state.peers.isEmpty() -> "nothing yet"
                            state.peers.size == 1 -> "1 device"
                            else -> "${state.peers.size} devices"
                        },
                    )
                }

                if (state.peers.isEmpty()) {
                    item(key = "empty") {
                        Empty(discovering = state.device.discovery == "running")
                    }
                } else {
                    items(state.peers, key = { it.deviceId }) { peer ->
                        PeerRow(
                            peer = peer,
                            selected = peer.deviceId in state.selected,
                            onToggle = { onToggle(peer.deviceId) },
                        )
                    }
                }

                item(key = "address") {
                    QuietAction(
                        label = "Send to an address",
                        onClick = onAddress,
                    )
                }

                // One address at a time: while a share is open, its panel owns
                // the way out, and a second invitation would replace it without
                // saying so.
                if (state.share == null) {
                    item(key = "browser") {
                        QuietAction(
                            label = if (state.sharing) {
                                "Opening a browser share\u2026"
                            } else {
                                "Share with a browser"
                            },
                            onClick = onShare,
                            enabled = !state.sharing,
                        )
                    }
                }
            }
        }

        SendDock(
            payload = state.payload,
            deviceCount = state.peers.count { it.deviceId in state.selected },
            typed = state.manual?.addr,
            enabled = state.device != null,
            preparing = state.preparing,
            onPick = onPick,
            onFolder = onFolder,
            onText = onText,
            onRemove = onRemovePayload,
            onClear = onClearPayload,
            onClearTarget = onClearTarget,
            onSend = onSend,
            onCancelFolder = onCancelFolder,
        )
    }
}

/** How many sends the screen draws before it stops naming them. */
private const val LANES_SHOWN = 3


@Composable
private fun PeerRow(peer: PeerInfo, selected: Boolean, onToggle: () -> Unit) {
    val colors = FlitPalette.colors
    val view = LocalView.current
    val accent = MaterialTheme.colorScheme.primary

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            // The row is a checkbox, so TalkBack must hear which state it is
            // in; a click alone says "double tap" without saying what a tap
            // did. The press wrapper keeps that role and adds the spring.
            .pressSelect(
                selected = selected,
                role = Role.Checkbox,
                onClick = {
                    FlitHaptics.tick(view)
                    onToggle()
                },
            ),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(22.dp),
        // The wash belongs to the glass, like every other selection in the
        // material, so it reaches the rounded edge instead of stopping at the
        // content's padding.
        tint = if (selected) accent.copy(alpha = 0.10f) else null,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Monogram(name = peer.alias, size = 40)
            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = peer.alias,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (peer.source == "manual") {
                        "${peer.deviceType} \u00b7 Added by address"
                    } else {
                        "${peer.deviceType} \u00b7 Ready to send"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    maxLines = 1,
                )
            }

            Spacer(Modifier.width(10.dp))
            SelectionMark(selected = selected)
        }
    }
}

/**
 * The transfer in flight, or the one that just ended, in the same glass the
 * send dock is made of — the dock does not disappear, it becomes the transfer.
 *
 * A send and an arrival are the same row: the direction changes the words, not
 * the shape. Only a send can be stopped from here; a receive was already
 * answered on its own sheet, and Done is the only thing left to say.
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

    val receiving = transfer.direction == "receive"
    val headline = when {
        transfer.problem != null && transfer.finished ->
            if (receiving) "Partly received" else "Partly sent"
        transfer.problem != null -> "Failed"
        transfer.cancelled -> "Cancelled"
        transfer.finished -> if (receiving) "Received" else "Sent"
        receiving -> "Receiving"
        else -> "Sending"
    }

    // A byte count cannot describe the two ends of a transfer: hashing a large
    // file and waiting for the other person to say yes both look like zero
    // bytes a second. The engine names the phase, so the row says it.
    val phase = when (transfer.phase) {
        "waiting" ->
            if (receiving) "The sender is starting\u2026"
            else "Waiting for the other device to accept\u2026"
        "finishing" ->
            if (receiving) "Saving and checking\u2026" else "Checking what arrived\u2026"
        "streaming" -> null
        else -> "Getting ready\u2026"
    }
    val moving = if (transfer.rate > 0L) " \u00b7 ${size(transfer.rate)}/s" else ""
    val counts = "${transfer.filesDone} of ${transfer.files} files"

    val detail = when {
        transfer.problem != null && transfer.finished -> "$counts made it."
        // The engine's error is a fragment ("nobody answered the offer on the
        // other device"); as a standalone line it reads as a sentence.
        transfer.problem != null -> transfer.problem.orEmpty()
            .replaceFirstChar { it.uppercaseChar() }
        transfer.cancelled ->
            if (receiving) "Stopped. What arrived is in Received." else "Stopped. Nothing else was sent."
        transfer.finished ->
            "$counts \u00b7 ${size(transfer.total)}"
        phase != null -> phase
        transfer.total > 0L ->
            "${size(transfer.sent)} of ${size(transfer.total)} \u00b7 $counts$moving"
        else -> "Getting ready\u2026"
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 4.dp),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 18.dp, bottom = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.headlineSmall,
                    color = if (transfer.problem != null) danger else onGlass,
                    modifier = Modifier.weight(1f),
                )
                if (transfer.finished && transfer.problem == null) {
                    CompletionMark(
                        id = transfer.id,
                        celebrated = celebrated,
                        onCelebrated = onCelebrated,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = if (transfer.problem != null && !transfer.finished) {
                        danger
                    } else {
                        colors.ink2
                    },
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                // The fraction is the engine's, not a decoration: it appears
                // once there is a total to divide by, and holds the trailing
                // edge in tabular figures so the digits do not jitter.
                if (!transfer.done && transfer.total > 0L) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${(transfer.fraction * 100f).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall
                            .copy(fontFeatureSettings = "tnum"),
                        color = colors.ink3,
                    )
                }
            }

            if (!transfer.done) {
                Spacer(Modifier.height(16.dp))
                SheenBar(
                    fraction = transfer.fraction,
                    active = transfer.phase == "streaming",
                    label = detail,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp),
                )
            }

            // A finished row keeps Done; a send can be stopped; an arrival
            // that is still landing has nothing left to decide.
            if (transfer.done || !receiving) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    // A failed send left its session open on the receiver, so
                    // trying again continues where this stopped. A partial
                    // save is not offered: retrying would copy what landed.
                    if (!receiving && transfer.problem != null && !transfer.finished) {
                        TextButton(onClick = onRetry) {
                            Text(text = "Retry", color = danger)
                        }
                    }
                    TextButton(onClick = if (transfer.done) onDismiss else onCancel) {
                        Text(
                            text = if (transfer.done) "Done" else "Cancel",
                            color = if (transfer.done) accent else colors.ink2,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The completion moment: one check drawn along its path after a short beat, and
 * a single soft halo that fades once. It speaks to the hand as well as the eye,
 * and it never loops.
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
    // A finished lane that has already been celebrated comes back with the
    // check drawn; only a new completion animates and speaks.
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

/**
 * Nobody here yet: two machines and a dotted path between them, the near one
 * in the accent because this phone is the near one.
 */
@Composable
private fun Empty(discovering: Boolean) {
    val colors = FlitPalette.colors

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 28.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Radar(discovering = discovering)
        Spacer(Modifier.height(18.dp))
        Text(
            text = "No one here yet",
            style = MaterialTheme.typography.headlineSmall,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (discovering) {
                "Open Flit on a computer on this Wi\u2011Fi. It announces itself; " +
                    "there is nothing to type."
            } else {
                "This phone is not hearing announcements, so nothing will appear " +
                    "on its own. Use an address instead."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = colors.ink2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
    }
}

/**
 * The empty state's radar. It breathes only while the phone is actually
 * listening, and it holds still when motion is reduced — the one loop in the
 * app that is not progress.
 */
@Composable
private fun Radar(discovering: Boolean) {
    val colors = FlitPalette.colors
    val reduceMotion = rememberReduceMotion()
    val near = MaterialTheme.colorScheme.primary
    val far = colors.ink3

    if (discovering && !reduceMotion) {
        val breath by rememberInfiniteTransition(label = "radar").animateFloat(
            initialValue = 0.94f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "radar-breath",
        )
        Box(
            modifier = Modifier.graphicsLayer {
                scaleX = breath
                scaleY = breath
            },
        ) {
            EmptyGlyph(near = near, far = far)
        }
    } else {
        EmptyGlyph(near = near, far = far)
    }
}


/**
 * A browser share, and the only thing it needs: an address to read.
 *
 * The address is the capability, so it is set in mono and is never truncated —
 * half a URL read out loud is a support call. The line under it says what the
 * other computer has to do, which is nothing but open a browser.
 */
@Composable
private fun SharePanel(share: ShareInfo, onStop: () -> Unit) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val onGlass = MaterialTheme.colorScheme.onBackground
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val view = LocalView.current

    val files = if (share.files == 1u) "1 file" else "${share.files} files"
    val left = if (share.minutes <= 1u) {
        "about a minute left"
    } else {
        "about ${share.minutes} minutes left"
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(
            modifier = Modifier.padding(start = 20.dp, end = 16.dp, top = 18.dp, bottom = 14.dp),
        ) {
            Text(
                text = "Read this on the other computer",
                style = MaterialTheme.typography.headlineSmall,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(accent.copy(alpha = 0.08f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    text = share.url,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = onGlass,
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = "$files \u00b7 $left",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.ink2,
            )
            Text(
                text = "Any browser on this Wi\u2011Fi. Nothing to install.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onStop) {
                    Text(text = "Stop", color = colors.ink2)
                }
                Spacer(Modifier.width(4.dp))
                Box(
                    modifier = Modifier
                        .height(44.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .pressClick(
                            onClickLabel = "Copy address",
                            role = Role.Button,
                            onClick = {
                                clipboard.setText(AnnotatedString(share.url))
                                FlitHaptics.confirm(view)
                                Toast.makeText(context, "Address copied", Toast.LENGTH_SHORT).show()
                            },
                        )
                        .padding(horizontal = 20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Copy address",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                }
            }
        }
    }
}

