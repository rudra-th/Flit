package dev.flit.android

import android.Manifest
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.screens.*
import dev.flit.android.ui.*
import java.io.File

/** The three panels: this phone's presence, sending something, and the device. */
private enum class FlitTab(val label: String) {
    Receive("Receive"),
    Send("Send"),
    Settings("Settings"),
}

/**
 * Space the floating tab bar needs at the bottom of a scrolling list. The bar
 * is 64 dp, sits 12 dp above the navigation inset and is inset 20 dp from the
 * sides; a list that ends at the screen edge would hide its last row under it.
 */
internal object FlitInsets {
    val BarClearance = 104.dp
}

/**
 * The whole app, one activity, three panels.
 *
 * Receive is the phone's face: whether it can be found, and what is arriving.
 * Send is the working surface: devices one tap away from the file picker.
 * Settings is who this phone is, where it answers, what it accepts and what
 * build it is. Recent is the record behind the bar's one capsule — a place,
 * pushed over everything, rather than a fourth tab.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    state: HomeState,
    onRefresh: () -> Unit,
    onRestartEngine: () -> Unit,
    onRename: (String) -> Unit,
    onNoticeShown: () -> Unit,
    onToggle: (String) -> Unit,
    onAddPayload: (List<Uri>) -> Unit,
    onAddFolder: (Uri) -> Unit,
    onAddText: (String) -> Unit,
    onCancelFolder: () -> Unit,
    onRemovePayload: (Long) -> Unit,
    onClearPayload: () -> Unit,
    onSend: () -> Unit,
    onShare: (List<Uri>) -> Unit,
    onStopShare: () -> Unit,
    onCancelSend: (ULong) -> Unit,
    onRetrySend: (ULong) -> Unit,
    onDismissTransfer: () -> Unit,
    onUseAddress: (String, String) -> Unit,
    onClearTarget: () -> Unit,
    onRemoveReceived: (ReceivedFile) -> Unit,
    onUndoRemove: () -> Unit,
    onAnswerOffer: (List<String>, Boolean) -> Unit,
    onDoneReceiving: () -> Unit,
    onSetAutoAccept: (Boolean) -> Unit,
    onSetDesign: (String) -> Unit,
    onForgetTrusted: (String) -> Unit,
    onChooseReceiveTree: (Uri) -> Unit,
    onForgetReceiveTree: () -> Unit,
    onNoticesAsked: () -> Unit,
    onSay: (String) -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(FlitTab.Receive.name) }
    var renaming by remember { mutableStateOf(false) }
    /** The record: everything that crossed, both directions, over the tabs. */
    var recentOpen by rememberSaveable { mutableStateOf(false) }
    var addressing by remember { mutableStateOf(false) }
    var texting by remember { mutableStateOf(false) }
    /** The ledger row whose actions are on the table, if any. */
    var fileActions by remember { mutableStateOf<ReceivedFile?>(null) }
    /**
     * The transfer whose completion has already been celebrated. It lives above
     * the tab content on purpose: leaving Send must not make the check draw and
     * the haptic fire a second time when the tab comes back.
     */
    var celebrated by remember { mutableStateOf<ULong?>(null) }
    /** The picker was opened for a browser share, not a device send. */
    var sharingPicked by rememberSaveable { mutableStateOf(false) }
    val snacks = remember { SnackbarHostState() }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        // Read the mode first and clear it even when the picker came back
        // empty: a cancelled browser share must not make the next ordinary
        // pick open a share instead of sending.
        val forBrowser = sharingPicked
        sharingPicked = false
        if (uris.isNotEmpty()) {
            if (forBrowser) onShare(uris) else onAddPayload(uris)
        }
    }

    // A tree is copied while it is staged, so the grant only has to outlive the
    // walk: no persistable permission is taken, and nothing in the tray
    // depends on a folder that may be revoked later.
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { tree ->
        if (tree != null) onAddFolder(tree)
    }

    // The receive destination, unlike a send, does have to outlive the walk:
    // the view model takes the grant and keeps it, so the folder is still
    // there after a restart.
    val receivePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree(),
    ) { tree ->
        if (tree != null) onChooseReceiveTree(tree)
    }

    // A share from another app stages the payload before the screen exists;
    // this brings Send forward so it is seen rather than guessed at. A send
    // notice is the same floor, and it puts the record away if it was open.
    LaunchedEffect(state.openSendAt) {
        if (state.openSendAt > 0) {
            tab = FlitTab.Send.name
            recentOpen = false
        }
    }

    // A tap on a "files saved" notification opens the record: the file now
    // lives in Recent, so a tab alone would be a door to the wrong room.
    LaunchedEffect(state.openReceivedAt) {
        if (state.openReceivedAt > 0) {
            tab = FlitTab.Receive.name
            recentOpen = true
        }
    }

    // Android 13 asks about notifications at runtime. The card in Received is
    // the only place that asks, and the answer is checked again on every
    // return, because it can also be changed in the system settings.
    var noticesAllowed by remember { mutableStateOf(Notices.allowed(context)) }
    val noticesPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        noticesAllowed = granted
        onNoticesAsked()
        if (!granted) {
            onSay(
                "Notifications are off. Flit still receives files; they are in " +
                    "Received when you open it.",
            )
        }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        noticesAllowed = Notices.allowed(context)
    }

    // Renaming restarts the receiver, so the sentence arrives after the engine
    // is already coming back up. A toast keeps it out of the screen's layout.
    LaunchedEffect(state.notice) {
        val notice = state.notice ?: return@LaunchedEffect
        Toast.makeText(context, notice, Toast.LENGTH_SHORT).show()
        onNoticeShown()
    }

    // The undo offer lives as long as the removed row does: undo restores the
    // list, the timeout deletes the file, and either clears [removed]. The
    // action's result is what restores — showSnackbar returns only after the
    // tap, and nothing else would call [onUndoRemove].
    LaunchedEffect(state.removed) {
        val removed = state.removed
        if (removed == null) {
            snacks.currentSnackbarData?.dismiss()
            return@LaunchedEffect
        }
        val result = snacks.showSnackbar(
            message = "Deleted " + removed.name,
            actionLabel = "Undo",
            duration = SnackbarDuration.Indefinite,
        )
        if (result == SnackbarResult.ActionPerformed) {
            onUndoRemove()
        }
    }

    val active = FlitTab.valueOf(tab)
    val receiveList = rememberLazyListState()
    val sendList = rememberLazyListState()
    val settingsList = rememberLazyListState()

    // The bar reads one tab's scroll at a time. The objects are remembered so
    // a recomposition does not re-create the reader and lose its snapshot;
    // the reads themselves happen inside the bar's derived state, so a scroll
    // redraws the bar rather than the whole screen.
    val barScroll = remember(active, receiveList, sendList, settingsList) {
        when (active) {
            FlitTab.Receive -> TopBarScroll.of(receiveList)
            FlitTab.Send -> TopBarScroll.of(sendList)
            FlitTab.Settings -> TopBarScroll.of(settingsList)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        FrostField()
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                title = active.label,
                scroll = barScroll,
                onOpenRecent = { recentOpen = true },
            )

            Column(modifier = Modifier.weight(1f)) {
                // A tab change is a move, not a swap: the outgoing screen fades
                // and the incoming one follows the direction of travel, while
                // the pill above springs on its own. Reduced motion turns the
                // same change into one frame.
                val reduceMotion = rememberReduceMotion()
                val shift = with(LocalDensity.current) { 8.dp.roundToPx() }
                AnimatedContent(
                    targetState = active,
                    transitionSpec = {
                        if (reduceMotion) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val forward = targetState.ordinal > initialState.ordinal
                            val offset = if (forward) shift else -shift
                            (fadeIn(tween(180)) +
                                slideInHorizontally(tween(180)) { offset })
                                .togetherWith(fadeOut(tween(120)))
                        }
                    },
                    label = "tab-content",
                    modifier = Modifier.fillMaxSize(),
                ) { tab ->
                    when (tab) {
                        FlitTab.Receive -> ReceiveTab(
                            state = state,
                            listState = receiveList,
                            onActions = { fileActions = it },
                            askNotices = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                !noticesAllowed && !state.noticesAsked,
                            onAllowNotices = {
                                noticesPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
                        )
                        FlitTab.Send -> SendTab(
                            state = state,
                            listState = sendList,
                            celebrated = celebrated,
                            onCelebrated = { celebrated = it },
                            onToggle = onToggle,
                            onRetryEngine = onRestartEngine,
                            onPick = { picker.launch(arrayOf("*/*")) },
                            onFolder = { folderPicker.launch(null) },
                            onShare = {
                                sharingPicked = true
                                picker.launch(arrayOf("*/*"))
                            },
                            onStopShare = onStopShare,
                            onCancelSend = onCancelSend,
                            onRetrySend = onRetrySend,
                            onDismissTransfer = onDismissTransfer,
                            onAddress = { addressing = true },
                            onText = { texting = true },
                            onClearTarget = onClearTarget,
                            onSend = onSend,
                            onRemovePayload = onRemovePayload,
                            onClearPayload = onClearPayload,
                            onCancelFolder = onCancelFolder,
                        )
                        FlitTab.Settings -> SettingsTab(
                            state = state,
                            listState = settingsList,
                            onRename = { renaming = true },
                            onSetAutoAccept = onSetAutoAccept,
                            onSetDesign = onSetDesign,
                            onForgetTrusted = onForgetTrusted,
                            onChooseFolder = { receivePicker.launch(null) },
                            onForgetFolder = onForgetReceiveTree,
                            onSay = onSay,
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snacks,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = FlitInsets.BarClearance),
            )
        }

        // The bar floats over the field, and the lists scroll underneath it.
        BottomBar(
            active = active,
            onSelect = { tab = it.name },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        )

        if (renaming) {
            RenameDialog(
                current = state.device?.alias.orEmpty(),
                onDismiss = { renaming = false },
                onSave = { name ->
                    renaming = false
                    onRename(name)
                },
            )
        }

        if (addressing) {
            AddressDialog(
                onDismiss = { addressing = false },
                onUse = { addr, fingerprint ->
                    addressing = false
                    onUseAddress(addr, fingerprint)
                },
            )
        }

        if (texting) {
            MessageDialog(
                onDismiss = { texting = false },
                onAdd = { message ->
                    texting = false
                    onAddText(message)
                },
            )
        }

        // Recent is a place, not a question: it takes the whole screen, dock
        // included, and arrives from the end edge like the next screen would.
        val panelReduceMotion = rememberReduceMotion()
        AnimatedVisibility(
            visible = recentOpen,
            enter = if (panelReduceMotion) {
                fadeIn(tween(120))
            } else {
                fadeIn(tween(260)) + slideInHorizontally(tween(260)) { it }
            },
            exit = if (panelReduceMotion) {
                fadeOut(tween(120))
            } else {
                fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { it }
            },
        ) {
            RecentPanel(
                state = state,
                onDismiss = { recentOpen = false },
                onFileActions = { file ->
                    recentOpen = false
                    fileActions = file
                },
            )
        }

        fileActions?.let { file ->
            FileActionsDialog(
                file = file,
                onDismiss = { fileActions = null },
                onShare = {
                    fileActions = null
                    shareReceived(context, resolveReceived(context, file.name))
                },
                onDelete = {
                    fileActions = null
                    onRemoveReceived(file)
                },
            )
        }

        if (state.offer != null || state.accepted != null) {
            OfferSheet(
                offer = state.offer,
                accepted = state.accepted,
                transfer = state.accepted?.let { accepted ->
                    state.transfers.firstOrNull { it.id == accepted.id }
                },
                folder = state.receiveTreeName,
                onAccept = { ids, remember -> onAnswerOffer(ids, remember) },
                onDecline = { onAnswerOffer(emptyList(), false) },
                onDone = onDoneReceiving,
            )
        }
    }
}

/**
 * How far the active screen has scrolled, reduced to the two numbers the bar
 * needs. The getters read the screen's own state lazily, so the bar can watch
 * a list without the whole shell composing on every scrolled pixel.
 */
internal class TopBarScroll(
    private val indexOf: () -> Int,
    private val offsetOf: () -> Int,
) {
    val index: Int get() = indexOf()
    val offset: Int get() = offsetOf()

    companion object {
        fun of(state: LazyListState) = TopBarScroll(
            indexOf = { state.firstVisibleItemIndex },
            offsetOf = { state.firstVisibleItemScrollOffset },
        )

        /** A page that scrolls as one column has no rows: only an offset. */
        fun of(state: ScrollState) = TopBarScroll(
            indexOf = { 0 },
            offsetOf = { state.value },
        )
    }
}

/**
 * The active title, which collapses into chrome as the content moves, and the
 * one way into the record. The wordmark and look-again are not here: the
 * title says where the person is, and Send owns looking again.
 */
@Composable
private fun TopBar(
    title: String,
    scroll: TopBarScroll?,
    onOpenRecent: () -> Unit,
) {
    val glass = FlitGlassPalette.colors

    // The screen decides how much of the chrome has arrived. Reading it
    // through derivedStateOf keeps this bar from recomposing the shell on
    // every scrolled pixel.
    val collapse by remember(scroll) {
        derivedStateOf {
            scroll?.let {
                GlassMath.collapseProgress(it.index, it.offset, 48)
            } ?: 0f
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(glass.chromeFill.copy(alpha = glass.chromeFill.alpha * collapse))
            .statusBarsPadding()
            .heightIn(min = 60.dp)
            .padding(start = 20.dp, end = 12.dp, top = 6.dp, bottom = 6.dp),
    ) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer()
        val wordStyle = MaterialTheme.typography.labelMedium
        // The capsule is allowed to give up its word, but only after the title
        // has had a fair chance to ellipsize first. Measuring the word at the
        // current font scale is how the bar knows which one gives way.
        val wordWidth = remember(density.fontScale, wordStyle) {
            with(density) {
                measurer.measure("Recent", wordStyle, maxLines = 1).size.width.toDp()
            }
        }
        val fullCapsule = 12.dp * 2 + 24.dp + 6.dp + wordWidth
        val compact = maxWidth - fullCapsule < 72.dp

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.displaySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer {
                        val scale = 1f - 0.45f * collapse
                        scaleX = scale
                        scaleY = scale
                        transformOrigin = TransformOrigin(0f, 0.5f)
                    },
            )
            Spacer(Modifier.width(12.dp))
            RecentCapsule(compact = compact, onClick = onOpenRecent)
        }
    }
}

/** The clock and the word, never a count: the record is a place, not a statistic. */
@Composable
private fun RecentCapsule(compact: Boolean, onClick: () -> Unit) {
    val colors = FlitPalette.colors

    Box(
        modifier = Modifier
            .height(48.dp)
            .width(IntrinsicSize.Max)
            .clip(CircleShape)
            .pressClick(role = Role.Button, onClick = onClick)
            .then(
                if (compact) {
                    Modifier.semantics { contentDescription = "Recent" }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        GlassSurface(
            thickness = GlassThickness.Chrome,
            shape = CircleShape,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RecentGlyph(tint = colors.ink2)
                if (!compact) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Recent",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink2,
                    )
                }
            }
        }
    }
}


// ------------------------------------------------------------- bottom bar --

@Composable
private fun BottomBar(
    active: FlitTab,
    onSelect: (FlitTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val reduceMotion = rememberReduceMotion()

    GlassSurface(
        modifier = modifier.height(64.dp),
        thickness = GlassThickness.Chrome,
        shape = CircleShape,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(6.dp)) {
            val itemWidth = maxWidth / FlitTab.entries.size
            val pillX by animateDpAsState(
                targetValue = itemWidth * active.ordinal,
                animationSpec = if (reduceMotion) {
                    snap()
                } else {
                    spring(dampingRatio = 0.78f, stiffness = 550f)
                },
                label = "tab-pill",
            )

            Box(
                modifier = Modifier
                    .offset(x = pillX)
                    .width(itemWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.10f)),
            )

            Row(modifier = Modifier.fillMaxSize()) {
                FlitTab.entries.forEach { item ->
                    val selected = item == active
                    val tint by animateColorAsState(
                        targetValue = if (selected) accent else colors.ink3,
                        animationSpec = if (reduceMotion) snap() else tween(160),
                        label = "tab-${item.name}",
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            // Three tabs, one selected: without the selected state
                            // TalkBack cannot say which panel is the current one.
                            .pressSelect(
                                selected = selected,
                                role = Role.Tab,
                                onClick = { onSelect(item) },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        when (item) {
                            FlitTab.Receive -> RadarGlyph(tint = tint)
                            FlitTab.Send -> SendGlyph(tint = tint)
                            FlitTab.Settings -> SlidersGlyph(tint = tint)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = tint,
                        )
                    }
                }
            }
        }
    }
}
