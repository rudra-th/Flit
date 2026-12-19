package dev.flit.android.screens

import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import dev.flit.android.FlitInsets
import dev.flit.android.HomeState
import dev.flit.android.ManualTarget
import dev.flit.android.ffi.PeerInfo
import dev.flit.android.ffi.ShareInfo
import dev.flit.android.ui.*

// ------------------------------------------------------------------- Send --

/**
 * The composer: choose who, choose what, send. A short rail of destinations
 * sits at the top, one glass sheet holds every way to add something (files
 * first, the quick intents beneath it), and the rarer routes sit together in
 * a quiet card at the foot.
 *
 * The tray itself is no longer here. Anything staged is drawn by the shell as
 * a mini player above the dock, so leaving Send does not throw the payload
 * away, and the page keeps the whole height for the thing it is for: choosing
 * what to send.
 */
@Composable
internal fun SendScreen(
    state: HomeState,
    listState: LazyListState,
    railFocusAt: Int,
    onToggle: (String) -> Unit,
    onRetryEngine: () -> Unit,
    onPickFiles: () -> Unit,
    onPickPhotos: () -> Unit,
    onAddFolder: () -> Unit,
    onText: () -> Unit,
    onPaste: () -> Unit,
    onAppLocked: () -> Unit,
    onLookAgain: () -> Unit,
    onLookAround: () -> Unit,
    onAddress: () -> Unit,
    onShare: () -> Unit,
    onStopShare: () -> Unit,
    onOpenTray: () -> Unit,
) {
    // Opening Send with nobody listed is the moment the fallback matters: on
    // a network that filters multicast, one bounded scan finds the computer
    // the fast path could not hear. The view model throttles this.
    LaunchedEffect(Unit) {
        if (state.peers.isEmpty() && state.device != null) onLookAround()
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            // The dock, and everything above it, stay clear of the floating bar.
            .padding(bottom = FlitInsets.BarClearance),
        state = listState,
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 16.dp),
    ) {
        if (state.error != null) {
            item(key = "error") {
                ErrorPanel(message = state.error, onRetry = onRetryEngine)
            }
        } else if (state.device == null) {
            item(key = "starting") { StartingRow() }
        }

        val share = state.share
        if (share != null) {
            item(key = "share") {
                SharePanel(share = share, onStop = onStopShare)
            }
        }

        if (state.device != null) {
            item(key = "to") {
                DestinationRail(
                    peers = state.peers,
                    selected = state.selected,
                    manual = state.manual,
                    looking = state.looking,
                    railFocusAt = railFocusAt,
                    onToggle = onToggle,
                    onAddress = onAddress,
                    onLookAgain = onLookAgain,
                )
            }

            item(key = "compose") {
                IntentCard(
                    onFiles = onPickFiles,
                    onPhotos = onPickPhotos,
                    onText = onText,
                    onPaste = onPaste,
                    onFolder = onAddFolder,
                    onApp = onAppLocked,
                )
            }

            if (state.payload.isNotEmpty()) {
                item(key = "staged") {
                    StagedRow(
                        count = state.payload.size,
                        onOpenTray = onOpenTray,
                    )
                }
            }

            val canAddress = state.peers.isNotEmpty() || state.manual != null
            val canShare = share == null
            if (canAddress || canShare) {
                item(key = "other-ways") {
                    OtherWaysCard(
                        canAddress = canAddress,
                        canShare = canShare,
                        sharing = state.sharing,
                        onAddress = onAddress,
                        onShare = onShare,
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------- rail --

/**
 * The destinations, under one small heading. Each one is a compact chip: two
 * initials, a name and a state. With nobody nearby the rail becomes a single
 * card that says what is true and offers the fallback scan.
 */
@Composable
private fun DestinationRail(
    peers: List<PeerInfo>,
    selected: List<String>,
    manual: ManualTarget?,
    looking: Boolean,
    railFocusAt: Int,
    onToggle: (String) -> Unit,
    onAddress: () -> Unit,
    onLookAgain: () -> Unit,
) {
    val rail = rememberLazyListState()

    // The mini player's "Choose a device" bumps this number. Scrolling to the
    // first card is the whole answer: the next tap is a destination.
    LaunchedEffect(railFocusAt) {
        if (railFocusAt > 0) rail.animateScrollToItem(0)
    }

    val count = when {
        manual != null -> "by address"
        peers.isEmpty() -> "nothing yet"
        peers.size == 1 -> "1 device"
        else -> "${peers.size} devices"
    }
    SectionHeading(title = "To", trailing = count)

    if (peers.isEmpty() && manual == null) {
        NoPeersCard(
            looking = looking,
            onAddress = onAddress,
            onLookAgain = onLookAgain,
        )
        return
    }

    LazyRow(
        state = rail,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (manual != null) {
            item(key = "manual") {
                DestinationChip(
                    alias = "By address",
                    status = manual.addr,
                    selected = true,
                    onClick = onAddress,
                )
            }
        }
        items(peers, key = { it.deviceId }) { peer ->
            DestinationChip(
                alias = peer.alias,
                status = if (peer.source == "manual") "Added" else "Ready",
                selected = peer.deviceId in selected,
                onClick = { onToggle(peer.deviceId) },
            )
        }
        item(key = "look-again") {
            LookAgainButton(looking = looking, onClick = onLookAgain)
        }
    }
}

/** One destination: initials, name, state, and a check when it is chosen. */
@Composable
private fun DestinationChip(
    alias: String,
    status: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    val shape = RoundedCornerShape(20.dp)

    Box(modifier = Modifier.width(148.dp).height(64.dp)) {
        GlassSurface(
            modifier = Modifier
                .fillMaxSize()
                .pressSelect(
                    selected = selected,
                    role = Role.Checkbox,
                    onClick = {
                        FlitHaptics.tick(view)
                        onClick()
                    },
                ),
            thickness = GlassThickness.Panel,
            shape = shape,
            tint = if (selected) accent.copy(alpha = 0.14f) else null,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .padding(start = 10.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Monogram(name = alias, size = 34)
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = alias,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(5.dp)
                                .background(
                                    if (selected) accent else colors.ink3.copy(alpha = 0.55f),
                                    CircleShape,
                                ),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = status,
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (selected) {
                    Spacer(Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .background(accent, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        CheckGlyph(tint = MaterialTheme.colorScheme.onPrimary, size = 12)
                    }
                }
            }
        }
        if (selected) {
            // The wash says selected; the ring says it at the edge, where a
            // glance finds it without reading the card.
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .border(1.5.dp, accent, shape),
            )
        }
    }
}

/** The trailing circular look-again, quiet enough to be a footnote. */
@Composable
private fun LookAgainButton(looking: Boolean, onClick: () -> Unit) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier.size(48.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                .fillMaxSize()
                .pressClick(
                    onClickLabel = "Look again",
                    role = Role.Button,
                    onClick = onClick,
                ),
            thickness = GlassThickness.Chrome,
            shape = CircleShape,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth().height(48.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (looking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = accent,
                    )
                } else {
                    RefreshGlyph(tint = colors.ink2)
                }
            }
        }
    }
}

/**
 * Zero peers: one card, a sentence about the Wi-Fi, and the address route.
 * Discovery is the engine's job, so the copy never asks for a permission or a
 * switch; it says what is true and what to try instead.
 */
@Composable
private fun NoPeersCard(
    looking: Boolean,
    onAddress: () -> Unit,
    onLookAgain: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(26.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                RadarGlyph(tint = accent)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (looking) "Looking around\u2026" else "No one nearby yet",
                    style = MaterialTheme.typography.titleMedium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Open Flit on a computer on this Wi\u2011Fi. It announces itself; " +
                        "there is nothing to type.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .heightIn(min = 36.dp)
                        .pressClick(
                            onClickLabel = "Send to an address",
                            role = Role.Button,
                            onClick = {
                                FlitHaptics.tick(view)
                                onAddress()
                            },
                        ),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Text(
                        text = "Send to an address",
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            IconTap(label = "Look again", onClick = onLookAgain) {
                if (looking) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = accent,
                    )
                } else {
                    RefreshGlyph(tint = colors.ink2)
                }
            }
        }
    }
}

// ------------------------------------------------------------ composer --

/**
 * One glass sheet for everything that can be sent: files as the primary row,
 * then the quick intents in a single compact row. Five cells across keep the
 * card short enough that the destinations and the fallbacks stay on one screen.
 */
@Composable
private fun IntentCard(
    onFiles: () -> Unit,
    onPhotos: () -> Unit,
    onText: () -> Unit,
    onPaste: () -> Unit,
    onFolder: () -> Unit,
    onApp: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .pressClick(
                        onClickLabel = "Choose files",
                        role = Role.Button,
                        onClick = {
                            FlitHaptics.tick(view)
                            onFiles()
                        },
                    )
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center,
                ) {
                    FileGlyph(tint = accent)
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Choose files",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Anything on this phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }
                Text(
                    text = "\u203A",
                    fontSize = 24.sp,
                    color = colors.ink3,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(1.dp)
                    .background(colors.line.copy(alpha = 0.7f)),
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                QuickIntent(
                    label = "Photos",
                    modifier = Modifier.weight(1f),
                    glyph = { PhotoGlyph(it) },
                    onClick = onPhotos,
                )
                QuickIntent(
                    label = "Text",
                    modifier = Modifier.weight(1f),
                    glyph = { TextGlyph(it) },
                    onClick = onText,
                )
                QuickIntent(
                    label = "Paste",
                    modifier = Modifier.weight(1f),
                    glyph = { PasteGlyph(it) },
                    onClick = onPaste,
                )
                QuickIntent(
                    label = "Folder",
                    modifier = Modifier.weight(1f),
                    glyph = { FolderGlyph(it) },
                    onClick = onFolder,
                )
                QuickIntent(
                    label = "Apps",
                    modifier = Modifier.weight(1f),
                    glyph = { AppGlyph(it) },
                    locked = true,
                    onClick = onApp,
                )
            }
        }
    }
}

/**
 * One quick intent: a glyph in a soft tile and its name. The locked cell keeps
 * the same size and weight as the rest; its faded tile and lock badge say why
 * it is not open yet, and a tap still says its one line.
 */
@Composable
private fun QuickIntent(
    label: String,
    glyph: @Composable (Color) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .pressClick(
                onClickLabel = if (locked) "$label, coming soon" else label,
                role = Role.Button,
                onClick = {
                    FlitHaptics.tick(view)
                    onClick()
                },
            )
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier.size(46.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(15.dp))
                    .background(
                        if (locked) colors.ink3.copy(alpha = 0.10f) else accent.copy(alpha = 0.12f),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                glyph(if (locked) colors.ink3 else accent)
            }
            if (locked) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(colors.raised)
                        .border(0.5.dp, colors.line, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    LockGlyph(tint = colors.ink2)
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (locked) colors.ink3 else colors.ink2,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A slim line pointing at what is already staged in the mini player. */
@Composable
private fun StagedRow(count: Int, onOpenTray: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    val colors = FlitPalette.colors
    val view = LocalView.current
    val label = if (count == 1) "1 item staged" else "$count items staged"

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .pressClick(
                onClickLabel = "Review staged items",
                role = Role.Button,
                onClick = {
                    FlitHaptics.tick(view)
                    onOpenTray()
                },
            ),
        thickness = GlassThickness.Chrome,
        shape = RoundedCornerShape(20.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .background(accent, CircleShape),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink2,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "Review",
                style = MaterialTheme.typography.labelMedium,
                color = accent,
            )
        }
    }
}

// ---------------------------------------------------------- other ways --

/** The two rarer routes, grouped in one quiet card under the composer. */
@Composable
private fun OtherWaysCard(
    canAddress: Boolean,
    canShare: Boolean,
    sharing: Boolean,
    onAddress: () -> Unit,
    onShare: () -> Unit,
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            if (canAddress) {
                WayLine(
                    title = "Send to an address",
                    detail = "Type the address the other device shows.",
                    onClick = onAddress,
                )
            }
            if (canAddress && canShare) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .height(1.dp)
                        .background(FlitPalette.colors.line.copy(alpha = 0.7f)),
                )
            }
            if (canShare) {
                WayLine(
                    title = if (sharing) {
                        "Opening a browser share\u2026"
                    } else {
                        "Share with a browser"
                    },
                    detail = "Put files on a link any computer can open.",
                    enabled = !sharing,
                    onClick = onShare,
                )
            }
        }
    }
}

/** One whole-row action: a name, a sentence, and a quiet chevron. */
@Composable
private fun WayLine(
    title: String,
    detail: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = FlitPalette.colors
    val view = LocalView.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .pressClick(
                enabled = enabled,
                onClickLabel = title,
                role = Role.Button,
                onClick = {
                    FlitHaptics.tick(view)
                    onClick()
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onBackground
                } else {
                    colors.ink3
                },
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = "\u203A",
            fontSize = 22.sp,
            color = colors.ink3,
        )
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
    val qr = remember(share.url) { qrImageBitmap(share.url, 512) }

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
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.Top,
            ) {
                if (qr != null) {
                    Column(
                        modifier = Modifier.width(120.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                                .padding(8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = qr,
                                contentDescription = "QR code for this share address",
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Scan with the other device's camera",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.ink3,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "$files \u00b7 $left",
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                        color = colors.ink2,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Any browser on this Wi\u2011Fi. Nothing to install.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }
            }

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
