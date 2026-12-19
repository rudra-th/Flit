package dev.flit.android.screens

import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.flit.android.*
import dev.flit.android.ffi.PeerInfo
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ui.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

// ---------------------------------------------------------------- Receive --

/** The beacon's ladder: what this phone is doing, in the order it happens. */
private enum class BeaconStage { Starting, Listening, Offer, Receiving, Saved, Failed, Down }

/**
 * This phone's presence: one beacon that says whether it can be found, what is
 * arriving, and how the last arrival ended. The record is not here; it lives
 * behind the bar's one capsule, because a list under the beacon would compete
 * with the only question this page answers.
 */
@Composable
internal fun ReceiveScreen(
    state: HomeState,
    /** The page's own scroll, which is zero while the block fits. */
    scroll: ScrollState,
    /** The receive lane whose landing has already been held. */
    heldSaved: Long,
    onHeldSaved: (Long) -> Unit,
    onRetryEngine: () -> Unit,
    onOpenRecent: () -> Unit,
    onDismissTransfer: () -> Unit,
) {
    val reduceMotion = rememberReduceMotion()
    val view = LocalView.current

    val down = state.error != null
    val active = state.transfers.lastOrNull { it.direction == "receive" && !it.done }
    val failed = state.transfers.lastOrNull {
        it.direction == "receive" && it.problem != null && !it.finished && !it.cancelled
    }
    val newest = state.transfers.lastOrNull { it.direction == "receive" && it.finished }

    // A landing is held once: the arc closes, the disc answers in the hand,
    // and the line stays for a beat. The lane's id is remembered above the
    // tab, because a tab change disposes this screen.
    var savedFiles by remember { mutableStateOf(0) }
    // -1 means the lane did not come through a consent sheet, so the screen
    // cannot prove how much of it was text and says only "Saved".
    var savedTexts by remember { mutableStateOf(-1) }
    var holding by remember { mutableStateOf(false) }
    LaunchedEffect(newest?.id) {
        val lane = newest ?: return@LaunchedEffect
        if (lane.id.toLong() == heldSaved) return@LaunchedEffect
        onHeldSaved(lane.id.toLong())
        val accepted = state.accepted?.takeIf { it.id == lane.id }
        savedFiles = accepted?.files ?: lane.files
        savedTexts = accepted?.texts ?: -1
        holding = true
        FlitHaptics.confirm(view)
        delay(FlitValues.BeaconSavedHoldMs)
        holding = false
    }

    val stage = when {
        down -> BeaconStage.Down
        state.offer != null -> BeaconStage.Offer
        active != null -> BeaconStage.Receiving
        failed != null -> BeaconStage.Failed
        holding -> BeaconStage.Saved
        state.device == null -> BeaconStage.Starting
        else -> BeaconStage.Listening
    }

    // Two one-shot answers: an offer lifts the disc as the question arrives,
    // and a landing lifts it as the arc closes. Both are single breaths, never
    // loops.
    val pulse = remember { Animatable(1f) }
    LaunchedEffect(stage, state.offer?.id, newest?.id) {
        if (reduceMotion) return@LaunchedEffect
        if (stage == BeaconStage.Offer || stage == BeaconStage.Saved) {
            pulse.snapTo(1f)
            pulse.animateTo(1.035f, tween(150, easing = FastOutSlowInEasing))
            pulse.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 320f))
        }
    }

    // The rings are the repeating animation the page is built around. They run
    // only while there is something to hear; a dead receiver draws none, and
    // reduced motion holds one faint still ring instead.
    val ringsLive = stage == BeaconStage.Listening && !reduceMotion
    val motion = rememberInfiniteTransition(label = "beacon")
    val ringPhase by motion.animateFloat(
        initialValue = 0f,
        targetValue = if (ringsLive) 1f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(FlitValues.BeaconRingPeriodMs, easing = LinearEasing),
        ),
        label = "ring-phase",
    )
    val breath by motion.animateFloat(
        initialValue = 1f,
        targetValue = if (reduceMotion || stage == BeaconStage.Down) 1f else 1.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(FlitValues.BeaconBreathMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "breath",
    )

    val arcLane = when (stage) {
        BeaconStage.Receiving -> active
        BeaconStage.Failed -> failed
        else -> null
    }
    val targetSweep = if (stage == BeaconStage.Saved) {
        1f
    } else {
        arcLane?.let { GlassMath.receiveFraction(it.sent, it.total) } ?: 0f
    }
    val sweep by animateFloatAsState(
        targetValue = targetSweep,
        animationSpec = if (reduceMotion) snap<Float>() else tween(360, easing = LinearEasing),
        label = "receive-arc",
    )

    val alias = state.device?.alias.orEmpty().ifEmpty { "This phone" }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(scroll)
                .heightIn(min = maxHeight)
                .padding(
                    start = 22.dp,
                    end = 22.dp,
                    top = 8.dp,
                    bottom = FlitInsets.BarClearance,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Beacon(
                alias = alias,
                stage = stage,
                ringPhase = ringPhase,
                breath = breath,
                pulse = pulse.value,
                sweep = sweep,
                reduceMotion = reduceMotion,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = alias,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(6.dp))
            BeaconStatus(
                stage = stage,
                state = state,
                active = active,
                failed = failed,
                savedFiles = savedFiles,
                savedTexts = savedTexts,
                onRetryEngine = onRetryEngine,
                onOpenRecent = onOpenRecent,
                onDismissTransfer = onDismissTransfer,
            )
            Spacer(Modifier.height(4.dp))
            PeerSlot(peers = state.peers, visible = !down)
        }
    }
}

/**
 * The disc, its rim, the rings that leave it, and the one arc that replaces
 * them while something is arriving. The square is not clipped: the rings need
 * the room, and the monogram is the only thing inside the lens.
 */
@Composable
private fun Beacon(
    alias: String,
    stage: BeaconStage,
    ringPhase: Float,
    breath: Float,
    pulse: Float,
    sweep: Float,
    reduceMotion: Boolean,
) {
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error
    val arcStage = stage == BeaconStage.Receiving ||
        stage == BeaconStage.Saved ||
        stage == BeaconStage.Failed
    val ringsLive = stage == BeaconStage.Listening && !reduceMotion
    val ringsStill = !arcStage && stage != BeaconStage.Offer &&
        (reduceMotion || stage == BeaconStage.Starting || stage == BeaconStage.Down)
    val scale = breath * pulse
    val initials = remember(alias) { initialsOf(alias) }

    Box(
        modifier = Modifier.size(FlitValues.BeaconSquareDp.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centre = Offset(size.width / 2f, size.height / 2f)
            val rim = FlitValues.BeaconRingStartDp.dp.toPx()
            val hairline = 1.dp.toPx()

            // The rim: the disc is a lens, and this is the light along its edge.
            drawCircle(
                color = accent.copy(alpha = 0.38f),
                radius = rim,
                center = centre,
                style = Stroke(width = hairline),
            )

            when {
                ringsLive -> {
                    // Three phases, one third apart, so the beacon always has
                    // three rings in the air.
                    for (i in 0..2) {
                        val phase = (ringPhase + i / 3f) % 1f
                        drawCircle(
                            color = accent.copy(alpha = GlassMath.beaconRingAlpha(phase)),
                            radius = GlassMath.beaconRing(phase).dp.toPx(),
                            center = centre,
                            style = Stroke(width = hairline),
                        )
                    }
                }
                ringsStill -> drawCircle(
                    color = accent.copy(alpha = 0.10f),
                    radius = rim + 3.dp.toPx(),
                    center = centre,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
                stage == BeaconStage.Offer -> drawCircle(
                    color = accent.copy(alpha = 0.85f),
                    radius = rim,
                    center = centre,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
                arcStage -> {
                    val width = 3.dp.toPx()
                    val radius = rim + 4.dp.toPx()
                    drawArc(
                        color = (if (stage == BeaconStage.Failed) danger else accent)
                            .copy(alpha = 0.9f),
                        startAngle = -90f,
                        sweepAngle = 360f * sweep.coerceIn(0f, 1f),
                        useCenter = false,
                        topLeft = Offset(centre.x - radius, centre.y - radius),
                        size = Size(radius * 2f, radius * 2f),
                        style = Stroke(width = width, cap = StrokeCap.Round),
                    )
                }
            }
        }

        GlassSurface(
            modifier = Modifier
                .size(FlitValues.BeaconDiscDp.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            thickness = GlassThickness.Lens,
            shape = CircleShape,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(FlitValues.BeaconDiscDp.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 44.sp,
                        lineHeight = 48.sp,
                        letterSpacing = (-1.5).sp,
                    ),
                    color = accent,
                    // The name is spelled out under the disc; the initials are
                    // its picture and would be read as noise.
                    modifier = Modifier.clearAndSetSemantics { },
                )
            }
        }
    }
}

/**
 * The one line under the name, and the one action it may carry: Retry for a
 * receiver that is down, Open Recent for a receive that failed. Nothing else
 * is added to this page.
 */
@Composable
private fun BeaconStatus(
    stage: BeaconStage,
    state: HomeState,
    active: TransferUi?,
    failed: TransferUi?,
    savedFiles: Int,
    savedTexts: Int,
    onRetryEngine: () -> Unit,
    onOpenRecent: () -> Unit,
    onDismissTransfer: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val danger = MaterialTheme.colorScheme.error

    when (stage) {
        BeaconStage.Down -> {
            Text(
                text = "Receiver stopped \u00b7 ${state.error.orEmpty()}",
                style = MaterialTheme.typography.bodySmall,
                color = danger,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(12.dp))
            CapsuleButton(label = "Retry", onClick = onRetryEngine)
        }

        BeaconStage.Failed -> {
            Text(
                text = failed?.problem ?: "The transfer stopped.",
                style = MaterialTheme.typography.bodySmall,
                color = danger,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
            Spacer(Modifier.height(12.dp))
            // There is no Retry: a partial save must not be copied twice.
            CapsuleButton(label = "Open Recent") {
                onOpenRecent()
                onDismissTransfer()
            }
        }

        BeaconStage.Receiving -> active?.let { lane ->
            val percent = (GlassMath.receiveFraction(lane.sent, lane.total) * 100f)
                .roundToInt()
            Text(
                text = if (lane.files > 0) {
                    "Receiving ${lane.filesDone} of ${lane.files} \u00b7 $percent%"
                } else {
                    "Receiving \u00b7 $percent%"
                },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFeatureSettings = "tnum",
                ),
            )
        }

        BeaconStage.Saved -> Text(
            text = if (savedTexts >= 0) {
                GlassMath.savedLine(savedFiles, savedTexts)
            } else {
                "Saved"
            },
            style = MaterialTheme.typography.titleMedium,
            color = accent,
        )

        else -> {
            val listening = state.device?.discovery == "running"
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(if (listening) accent else colors.ink3, CircleShape),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        stage == BeaconStage.Starting -> "Starting"
                        state.device?.discovery == "running" -> "Discoverable"
                        state.device?.discovery == "unavailable" ->
                            "Discovery is unavailable"
                        else -> "Discovery is off"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (listening) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        colors.ink2
                    },
                )
            }
        }
    }
}

/** A quiet capsule for the one action a status can carry. */
@Composable
private fun CapsuleButton(label: String, onClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .height(40.dp)
            .width(IntrinsicSize.Max)
            .clip(CircleShape)
            .pressClick(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(thickness = GlassThickness.Chrome, shape = CircleShape) {
            Row(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
            }
        }
    }
}

/**
 * Up to two neighbours by name, then a count. The slot holds its air, so the
 * beacon never jumps when one appears.
 */
@Composable
private fun PeerSlot(peers: List<PeerInfo>, visible: Boolean) {
    val colors = FlitPalette.colors

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 38.dp),
        contentAlignment = Alignment.Center,
    ) {
        val available = maxWidth
        val chipMax = (available - 8.dp) / 2

        AnimatedVisibility(
            visible = visible && peers.isNotEmpty(),
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 },
            exit = fadeOut(tween(120)),
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (peers.size > 2) {
                    PeerChip(
                        text = buildAnnotatedString { append("${peers.size} devices nearby") },
                        max = available,
                    )
                } else {
                    peers.take(2).forEach { peer ->
                        PeerChip(
                            text = buildAnnotatedString {
                                withStyle(SpanStyle(color = colors.ink2)) {
                                    append(peer.alias)
                                }
                                withStyle(SpanStyle(color = colors.ink3)) {
                                    append(" \u00b7 nearby")
                                }
                            },
                            max = chipMax,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PeerChip(text: AnnotatedString, max: Dp) {
    Box(
        modifier = Modifier
            .height(32.dp)
            .widthIn(max = max)
            .width(IntrinsicSize.Max)
            .clip(CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(thickness = GlassThickness.Chrome, shape = CircleShape) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelMedium,
                color = FlitPalette.colors.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

/** The first letter of the first and last word, the same monogram everywhere. */
private fun initialsOf(name: String): String {
    val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val first = words.firstOrNull()?.take(1).orEmpty()
    val last = if (words.size > 1) words.last().take(1) else ""
    return (first + last).uppercase().ifEmpty { "?" }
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
 * One received item.
 *
 * A text arrival is a card of its own: a text glyph, a short preview, who
 * sent it and when. It never presents the offered wire label as a `.txt`
 * file, because a current receiver keeps it in the hidden inbox. A file row
 * keeps its extension monogram, name, size and day. Tap opens the item in the
 * right place; long-press offers its actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ReceivedRow(
    file: ReceivedFile,
    /** Where else this file was written, or why it could not be. */
    copy: CopyNote?,
    onOpen: (ReceivedFile) -> Unit,
    onActions: (ReceivedFile) -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary

    if (file.isText) {
        val sender = file.sender.trim()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .pressCombinedClick(
                    onClickLabel = "Read text",
                    onClick = { onOpen(file) },
                    onLongClickLabel = "Text actions",
                    onLongClick = { onActions(file) },
                )
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accent.copy(alpha = 0.10f), RoundedCornerShape(13.dp)),
                contentAlignment = Alignment.Center,
            ) {
                TextGlyph(tint = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (sender.isEmpty()) "Text" else "Text from $sender",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = textPreview(file.text).ifEmpty { "(empty)" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.ink2,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "received " + whenChanged(file.modified.toLong()),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.ink3,
                )
            }
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .pressCombinedClick(
                onClickLabel = when {
                    file.isImage -> "View image ${file.name}"
                    file.isVideo -> "Play video ${file.name}"
                    else -> "Open ${file.name}"
                },
                onClick = { onOpen(file) },
                onLongClickLabel = "More actions",
                onLongClick = { onActions(file) },
            )
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileBadge(file = file, accent = accent)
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

/**
 * The 40 dp square at the start of a file row.
 *
 * Images and videos get a decoded thumbnail, or their extension monogram when
 * the frame cannot be read or is still on its way; videos also wear their
 * length in the corner. Folders and ordinary files keep the monogram.
 */
@Composable
private fun FileBadge(file: ReceivedFile, accent: Color) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val targetPx = with(density) { 40.dp.roundToPx() }.coerceAtLeast(32)
    var loaded by remember(file.storedAs, file.modified) { mutableStateOf<ThumbResult?>(null) }

    LaunchedEffect(file.storedAs, file.modified, targetPx) {
        if (file.isMedia) {
            loaded = runCatching {
                ReceivedThumbnails.load(context.applicationContext, file, targetPx)
            }.getOrNull()
        }
    }

    val bitmap = loaded?.bitmap
    val duration = loaded?.durationMs
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(accent.copy(alpha = 0.10f)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null && !bitmap.isRecycled) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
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
        if (file.isVideo && duration != null) {
            Text(
                text = formatDuration(duration),
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 9.sp,
                    lineHeight = 11.sp,
                    fontFeatureSettings = "tnum",
                ),
                color = Color.White,
                maxLines = 1,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(2.dp)
                    .background(Color.Black.copy(alpha = 0.68f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 3.dp, vertical = 1.dp),
            )
        }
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

