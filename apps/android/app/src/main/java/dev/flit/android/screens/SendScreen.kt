package dev.flit.android.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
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
 * The palette of intents: a short rail of destinations, then six ways to put
 * something on it. A destination is chosen first or last; nothing in the grid
 * needs one, because staging and sending are still two decisions.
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
    onAddress: () -> Unit,
    onShare: () -> Unit,
    onStopShare: () -> Unit,
    onOpenTray: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary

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

        item(key = "to") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "To",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.ink3,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = when {
                        state.manual != null -> "by address"
                        state.peers.isEmpty() -> "nothing yet"
                        state.peers.size == 1 -> "1 device"
                        else -> "${state.peers.size} devices"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFeatureSettings = "tnum",
                    ),
                    color = colors.ink3,
                )
            }
        }

        item(key = "rail") {
            DestinationRail(
                peers = state.peers,
                selected = state.selected,
                manual = state.manual,
                refreshing = state.refreshing,
                railFocusAt = railFocusAt,
                onToggle = onToggle,
                onAddress = onAddress,
                onLookAgain = onLookAgain,
            )
        }

        item(key = "palette") {
            IntentGrid(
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
                val count = if (state.payload.size == 1) {
                    "1 item staged"
                } else {
                    "${state.payload.size} items staged"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .heightIn(min = 48.dp)
                        .pressClick(
                            onClickLabel = "Open what is staged",
                            role = Role.Button,
                            onClick = onOpenTray,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = count,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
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

        if (state.device != null) {
            if (state.peers.isNotEmpty() || state.manual != null) {
                item(key = "address") {
                    PaletteAction(
                        label = "Send to an address",
                        onClick = onAddress,
                    )
                }
            }
            if (share == null) {
                item(key = "browser") {
                    PaletteAction(
                        label = if (state.sharing) {
                            "Opening a browser share\u2026"
                        } else {
                            "Share with a browser"
                        },
                        enabled = !state.sharing,
                        onClick = onShare,
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------- rail --

/**
 * The destination rail. It is deliberately shorter than the palette: a
 * destination is a name and a state, not a page. The look-again button trails
 * the cards, and at zero peers the rail becomes one card that says what to do.
 */
@Composable
private fun DestinationRail(
    peers: List<PeerInfo>,
    selected: List<String>,
    manual: ManualTarget?,
    refreshing: Boolean,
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

    if (peers.isEmpty() && manual == null) {
        NoPeersCard(
            refreshing = refreshing,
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
                DestinationCard(
                    alias = "By address",
                    status = manual.addr,
                    selected = true,
                    onClick = onAddress,
                )
            }
        }
        items(peers, key = { it.deviceId }) { peer ->
            DestinationCard(
                alias = peer.alias,
                status = if (peer.source == "manual") "Added" else "Ready",
                selected = peer.deviceId in selected,
                onClick = { onToggle(peer.deviceId) },
            )
        }
        item(key = "look-again") {
            LookAgainButton(refreshing = refreshing, onClick = onLookAgain)
        }
    }
}

/** One destination: two initials, a name, and whether it is ready. */
@Composable
private fun DestinationCard(
    alias: String,
    status: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current
    val shape = RoundedCornerShape(24.dp)

    Box(modifier = Modifier.width(92.dp).height(112.dp)) {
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Monogram(name = alias, size = 34)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = alias,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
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
private fun LookAgainButton(refreshing: Boolean, onClick: () -> Unit) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .width(56.dp)
            .height(112.dp),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            modifier = Modifier
                .size(48.dp)
                .pressClick(
                    onClickLabel = "Look again",
                    role = Role.Button,
                    onClick = onClick,
                ),
            thickness = GlassThickness.Chrome,
            shape = CircleShape,
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (refreshing) {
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
    refreshing: Boolean,
    onAddress: () -> Unit,
    onLookAgain: () -> Unit,
) {
    val colors = FlitPalette.colors

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "No one nearby yet",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconTap(label = "Look again", onClick = onLookAgain) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        RefreshGlyph(tint = colors.ink2)
                    }
                }
            }
            Text(
                text = "Open Flit on a computer on this Wi\u2011Fi. It announces itself; " +
                    "there is nothing to type.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
                modifier = Modifier.padding(end = 6.dp),
            )
            TextButton(
                onClick = onAddress,
                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
            ) {
                Text(
                    text = "Send to an address",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}

// ------------------------------------------------------------- palette --

/** Six ways in, three rows of two. */
@Composable
private fun IntentGrid(
    onFiles: () -> Unit,
    onPhotos: () -> Unit,
    onText: () -> Unit,
    onPaste: () -> Unit,
    onFolder: () -> Unit,
    onApp: () -> Unit,
) {
    val tile = 1f / 1.15f

    Column(
        modifier = Modifier.padding(top = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IntentTile(
                label = "Files",
                footnote = "Anything on this phone.",
                modifier = Modifier.weight(1f).aspectRatio(tile),
                glyph = { FileGlyph(it) },
                onClick = onFiles,
            )
            IntentTile(
                label = "Photos",
                footnote = "The picker, no permission.",
                modifier = Modifier.weight(1f).aspectRatio(tile),
                glyph = { PhotoGlyph(it) },
                onClick = onPhotos,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IntentTile(
                label = "Text",
                footnote = "A note, a link, an address.",
                modifier = Modifier.weight(1f).aspectRatio(tile),
                glyph = { TextGlyph(it) },
                onClick = onText,
            )
            IntentTile(
                label = "Paste",
                footnote = "What is on the clipboard now.",
                modifier = Modifier.weight(1f).aspectRatio(tile),
                glyph = { PasteGlyph(it) },
                onClick = onPaste,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            IntentTile(
                label = "Folder",
                footnote = "The tree, kept whole.",
                modifier = Modifier.weight(1f).aspectRatio(tile),
                glyph = { FolderGlyph(it) },
                onClick = onFolder,
            )
            IntentTile(
                label = "App",
                footnote = "Still building.",
                modifier = Modifier.weight(1f).aspectRatio(tile),
                glyph = { AppGlyph(it) },
                locked = true,
                onClick = onApp,
            )
        }
    }
}

/**
 * One intent. The App tile keeps every pixel of the others' weight: a control
 * that is visibly smaller reads as a broken control, while a lock badge reads
 * as a promise. It lifts on press like the rest, then says its one line.
 */
@Composable
private fun IntentTile(
    label: String,
    footnote: String,
    glyph: @Composable (androidx.compose.ui.graphics.Color) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    locked: Boolean = false,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    GlassSurface(
        modifier = modifier.pressClick(
            onClickLabel = label,
            role = Role.Button,
            onClick = {
                FlitHaptics.tick(view)
                onClick()
            },
        ),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.10f)),
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    glyph(accent)
                }
                if (locked) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(colors.raised),
                        contentAlignment = Alignment.Center,
                    ) {
                        LockGlyph(tint = colors.ink2)
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = footnote,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A quiet footer action, with no plus and no fill. */
@Composable
private fun PaletteAction(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    val colors = FlitPalette.colors

    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 0.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) colors.ink2 else colors.ink3,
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
