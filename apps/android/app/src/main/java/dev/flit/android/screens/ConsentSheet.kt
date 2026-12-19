package dev.flit.android.screens

import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.flit.android.*
import dev.flit.android.ffi.OfferEvent
import dev.flit.android.ui.*
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

// ---------------------------------------------------------------- consent --

/**
 * The question consent exists for, and the arrival it becomes.
 *
 * The same dialog draws both moments. Answering does not take the sheet away:
 * the frame that asked stays and fills with the progress of what the answer set
 * in motion, so the files do not vanish and reappear somewhere else. It stays
 * until Done, because a finished arrival that closes itself is one a person is
 * never sure they saw.
 */
@Composable
internal fun OfferSheet(
    offer: OfferEvent?,
    accepted: AcceptedOffer?,
    transfer: TransferUi?,
    folder: String?,
    onAccept: (List<String>, Boolean) -> Unit,
    onDecline: () -> Unit,
    onDone: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val view = LocalView.current
    val size = { bytes: Long -> Formatter.formatShortFileSize(context, bytes) }

    // The question's own state. Keyed by the offer, so a second question never
    // inherits a tick from the first.
    var remember by remember(offer?.id) { mutableStateOf(false) }

    // An accepted offer whose sender never started. The engine has no event for
    // "nothing happened", and a sheet waiting forever is worse than one that
    // says the sender may have gone.
    var stalled by remember(accepted?.id) { mutableStateOf(false) }
    LaunchedEffect(accepted?.id, transfer?.id) {
        stalled = false
        if (accepted == null || transfer != null) return@LaunchedEffect
        delay(45_000)
        stalled = true
    }

    val arriving = accepted != null
    val alias = accepted?.alias ?: offer?.alias.orEmpty()
    val items = accepted?.items ?: offer?.items?.size ?: 0
    val texts = accepted?.texts ?: offer?.items?.count { it.kind == "text" } ?: 0
    val files = (accepted?.files ?: (items - texts)).coerceAtLeast(0)
    val first = accepted?.first ?: offer?.items?.firstOrNull()?.let { item ->
        if (item.kind == "text") "Text" else item.name
    }.orEmpty()
    val stalledNow = arriving && transfer == null && stalled
    val running = arriving && !stalledNow && (transfer == null || !transfer.done)
    val finished = arriving && transfer?.finished == true && transfer.problem == null
    val fraction = (transfer?.fraction ?: 0f).coerceIn(0f, 1f)
    val percent = (fraction * 100).roundToInt()
    val folderName = folder?.takeIf { it.isNotBlank() } ?: "Flit's folders"
    val count = Notices.itemCount(files, texts)

    // The question needs the room it would take, not the phone's whole disk.
    val question = offer
    val available = remember(question?.id) {
        runCatching {
            val dir = File(context.filesDir, "received")
            StatFs(dir.path).availableBytes
        }.getOrDefault(Long.MAX_VALUE)
    }
    val fits = question == null || question.bytes.toLong() <= available

    // The sheet draws its own entrance, so a question never appears between two
    // frames. With animation off it is simply there.
    val reduceMotion = rememberReduceMotion()
    var entered by remember(offer?.id, accepted?.id) { mutableStateOf(false) }
    LaunchedEffect(offer?.id, accepted?.id) { entered = true }
    val entrance by animateFloatAsState(
        targetValue = if (entered || reduceMotion) 1f else 0f,
        animationSpec = FlitSpring.sheet,
        label = "consent-in",
    )
    // One step above the dialog title: this is a question from a person, not a
    // label on a form, so the name gets a little more air than a plate's title.
    val sheetTitle = MaterialTheme.typography.titleLarge.copy(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.6).sp,
    )

    Dialog(
        // A question about accepting files is not something a stray back press
        // or a tap outside should answer; the two answers are the two controls.
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
        ),
    ) {
        DialogDim()
        Box(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .graphicsLayer {
                    alpha = entrance
                    scaleX = 0.96f + 0.04f * entrance
                    scaleY = 0.96f + 0.04f * entrance
                    translationY = (1f - entrance) * 24.dp.toPx()
                },
        ) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                thickness = GlassThickness.Sheet,
                shape = RoundedCornerShape(
                    topStart = 36.dp,
                    topEnd = 36.dp,
                    bottomStart = 30.dp,
                    bottomEnd = 30.dp,
                ),
                // A dialog window is dimmed, not frosted: a translucent sheet
                // here lets the page behind slide through the question. The
                // same solid plate every dialog uses keeps the sheet quiet
                // while the edge and shadow still belong to the glass family.
                tint = dialogPlate(),
            ) {
                if (question != null) OfferCountdown(key = question.id)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        // A long item list, a landscape window or a very large
                        // text scale can ask for more height than the dialog
                        // has; the answers stay reachable either way.
                        .verticalScroll(rememberScrollState())
                        .padding(
                            start = 22.dp,
                            end = 22.dp,
                            top = if (question != null) 18.dp else 22.dp,
                            bottom = 16.dp,
                        ),
                ) {
                    if (question != null) {
                        // Who is asking: the monogram and the alias are the
                        // only things a person can recognise, so they lead,
                        // and the size of the ask sits under the name.
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Monogram(name = question.alias, size = 44)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = question.alias,
                                    style = sheetTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "wants to send " +
                                        Notices.itemCount(
                                            files = question.items.count { it.kind != "text" },
                                            texts = question.items.count { it.kind == "text" },
                                        ) +
                                        " \u00b7 " + size(question.bytes.toLong()),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.ink3,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = when {
                                running -> "Receiving"
                                finished -> "Received"
                                else -> "Stopped"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                        )
                        Text(
                            text = when {
                                running -> "Receiving from $alias"
                                finished -> "$count from $alias"
                                else -> "Receiving from $alias stopped"
                            },
                            style = sheetTitle,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    Spacer(Modifier.height(18.dp))

                    if (question != null) {
                        Column {
                            question.items.take(4).forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            // A text item's wire name is the
                                            // offered label (often `.txt`);
                                            // this receiver keeps it as text,
                                            // so the question says "Text".
                                            text = if (item.kind == "text") {
                                                "Text"
                                            } else {
                                                item.name
                                            },
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        // A single file's size is already in
                                        // the title; only a list needs it per
                                        // row. Text shows its size here too.
                                        if (question.items.size > 1 || item.kind == "text") {
                                            Text(
                                                text = size(item.size.toLong()),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.ink3,
                                            )
                                        }
                                    }
                                }
                            }
                            if (question.items.size > 4) {
                                Text(
                                    text = "and ${question.items.size - 4} more",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.ink3,
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            if (question.fingerprint.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = "from",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.ink3,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = shortFingerprint(question.fingerprint),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.ink2,
                                        fontFamily = FontFamily.Monospace,
                                    )
                                }
                            } else {
                                Text(
                                    text = "This sender did not prove an identity, so this " +
                                        "phone cannot remember it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.ink3,
                                )
                            }
                            if (question.fingerprint.isNotEmpty()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        // The checkbox and its sentence are one
                                        // control; two nodes would make TalkBack
                                        // read an unnamed box and then the words
                                        // it belongs to.
                                        .pressToggle(
                                            value = remember,
                                            role = Role.Checkbox,
                                            onValueChange = {
                                                FlitHaptics.tick(view)
                                                remember = it
                                            },
                                        )
                                        .padding(vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(
                                        checked = remember,
                                        onCheckedChange = null,
                                        modifier = Modifier.clearAndSetSemantics { },
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Always accept from this device",
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            if (!fits) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "Not enough space on this phone for " +
                                        size(question.bytes.toLong()) + ".",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    } else {
                        Text(
                            text = when {
                                running && transfer == null -> "The sender is starting."
                                running -> if (items == 1) {
                                    "$first \u00b7 ${size(transfer?.sent ?: 0L)} of " +
                                        size(transfer?.total ?: 0L)
                                } else {
                                    "$first and ${items - 1} more \u00b7 " +
                                        "${size(transfer?.sent ?: 0L)} of " +
                                        size(transfer?.total ?: 0L)
                                }
                                finished -> when {
                                    texts > 0 && files > 0 ->
                                        "Files saved to $folderName. Text is in Flit."
                                    texts > 0 -> "Received. Text is in Flit."
                                    else -> "Saved to $folderName."
                                }
                                stalledNow ->
                                    "The sender did not start. It may have gone offline."
                                else -> transfer?.problem
                                    ?: "The sender stopped before everything arrived."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink2,
                        )

                        Spacer(Modifier.height(18.dp))
                        if (transfer == null && running) {
                            // Nothing has been measured yet, so the bar says
                            // "in progress" rather than inventing a fraction.
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                            )
                        } else {
                            SheenBar(
                                fraction = fraction,
                                active = running && transfer?.phase == "streaming",
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = when {
                                    !running -> if (finished) "Complete" else "Stopped"
                                    transfer == null || transfer.phase == "waiting" ->
                                        "Waiting for the sender"
                                    transfer.phase == "preparing" -> "Preparing"
                                    transfer.phase == "finishing" -> "Finishing"
                                    else -> "Receiving"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.ink3,
                            )
                            Text(
                                text = buildString {
                                    val rate = transfer?.rate ?: 0L
                                    if (running && rate > 0L) {
                                        append(size(rate))
                                        append("/s \u00b7 ")
                                    }
                                    append(percent)
                                    append("%")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.ink3,
                            )
                        }
                    }

                    Spacer(Modifier.height(20.dp))

                    // Accept is the one thing the sheet is for, so it is the
                    // only filled control on it. Decline is a plain word under
                    // it, not a rival.
                    if (question != null) {
                        AccentCapsule(
                            label = "Accept",
                            enabled = fits && question.items.isNotEmpty(),
                            onClick = { onAccept(question.items.map { it.id }, remember) },
                        )
                        TextButton(
                            onClick = {
                                FlitHaptics.reject(view)
                                onDecline()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("Decline", color = colors.ink2)
                        }
                    } else {
                        AccentCapsule(
                            label = if (running) "Receiving\u2026" else "Done",
                            enabled = !running,
                            onClick = onDone,
                        )
                    }
                }
            }
        }
    }
}

/**
 * The receiver waits sixty seconds for an answer; the line across the top says
 * how much of that is left. It is information rather than decoration, so it
 * keeps moving even when animation is switched off — a countdown that freezes
 * would tell the person the opposite of what is happening.
 */
@Composable
private fun OfferCountdown(key: ULong) {
    val accent = MaterialTheme.colorScheme.primary
    var started by remember(key) { mutableStateOf(false) }
    LaunchedEffect(key) { started = true }
    val left by animateFloatAsState(
        targetValue = if (started) 0f else 1f,
        animationSpec = tween(durationMillis = OFFER_WINDOW_MILLIS, easing = LinearEasing),
        label = "offer-left",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(2.dp)
            .background(accent.copy(alpha = 0.14f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(accent)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0f, 0.5f)
                    scaleX = left
                },
        )
    }
}

/** How long the receiver holds a question open, from `OFFER_TIMEOUT`. */
private const val OFFER_WINDOW_MILLIS = 60_000



