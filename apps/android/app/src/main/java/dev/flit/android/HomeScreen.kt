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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.screens.*
import dev.flit.android.ui.*
import java.io.File

/** The three panels: send something, see what arrived, and change the device. */
private enum class FlitTab(val label: String) {
    Send("Send"),
    Received("Received"),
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
 * Send is the working surface: devices one tap away from the file picker.
 * Received is what has landed here. Settings is who this phone is, where it
 * answers, what it accepts and what build it is. History, from the header,
 * gathers both directions in one place.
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
    var tab by rememberSaveable { mutableStateOf(FlitTab.Send.name) }
    var renaming by remember { mutableStateOf(false) }
    /** The history panel: everything that crossed, both directions. */
    var historyOpen by rememberSaveable { mutableStateOf(false) }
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
    // this brings Send forward so it is seen rather than guessed at.
    LaunchedEffect(state.openSendAt) {
        if (state.openSendAt > 0) tab = FlitTab.Send.name
    }

    // A tap on a "files saved" notification opens the list the files are in.
    LaunchedEffect(state.openReceivedAt) {
        if (state.openReceivedAt > 0) tab = FlitTab.Received.name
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
    val activeList = when (active) {
        FlitTab.Received -> receiveList
        FlitTab.Send -> sendList
        FlitTab.Settings -> settingsList
    }

    Box(modifier = Modifier.fillMaxSize()) {
        FrostField()
        Column(modifier = Modifier.fillMaxSize()) {
            TopBar(
                refreshing = state.refreshing && active == FlitTab.Send,
                showRefresh = active == FlitTab.Send,
                listState = activeList,
                onRefresh = onRefresh,
                onOpenHistory = { historyOpen = true },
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
                        FlitTab.Received -> ReceiveTab(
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

        // History is a step, not a sheet: it takes the whole screen, tab bar
        // included, and comes in from the side like the next screen would.
        val panelReduceMotion = rememberReduceMotion()
        AnimatedVisibility(
            visible = historyOpen,
            enter = if (panelReduceMotion) {
                fadeIn(tween(120))
            } else {
                fadeIn(tween(200)) + slideInHorizontally(tween(260)) { it / 6 }
            },
            exit = if (panelReduceMotion) {
                fadeOut(tween(120))
            } else {
                fadeOut(tween(140)) + slideOutHorizontally(tween(200)) { it / 6 }
            },
        ) {
            HistoryPanel(
                state = state,
                onDismiss = { historyOpen = false },
                onFileActions = { file ->
                    historyOpen = false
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
 * Wordmark, the way into history, and look-again where it is meaningful. Every
 * panel shares it, so the header is about what the app holds rather than where
 * the person is standing.
 */
@Composable
private fun TopBar(
    refreshing: Boolean,
    showRefresh: Boolean,
    listState: LazyListState?,
    onRefresh: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val colors = FlitPalette.colors
    val glass = FlitGlassPalette.colors

    // The list decides how much of the chrome has arrived. Reading it through
    // derivedStateOf keeps this bar from recomposing on every scrolled pixel.
    val collapse by remember(listState) {
        derivedStateOf {
            listState?.let {
                GlassMath.collapseProgress(
                    it.firstVisibleItemIndex,
                    it.firstVisibleItemScrollOffset,
                    48,
                )
            } ?: 0f
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(glass.chromeFill.copy(alpha = glass.chromeFill.alpha * collapse))
            .statusBarsPadding()
            .height(60.dp)
            .padding(start = 20.dp, end = 10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Flit",
                style = MaterialTheme.typography.displaySmall,
                modifier = Modifier.graphicsLayer {
                    val scale = 1f - 0.43f * collapse
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0.5f)
                },
            )
            Spacer(Modifier.weight(1f))

            if (showRefresh) {
                IconTap(
                    label = if (refreshing) "Looking for devices" else "Look again",
                    onClick = onRefresh,
                    enabled = !refreshing,
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(15.dp),
                            strokeWidth = 1.8.dp,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        RefreshGlyph(tint = colors.ink2)
                    }
                }
            }

            Spacer(Modifier.width(4.dp))

            IconTap(label = "History", onClick = onOpenHistory) {
                HistoryGlyph(tint = colors.ink2)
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
                            FlitTab.Send -> SendGlyph(tint = tint)
                            FlitTab.Received -> RadarGlyph(tint = tint)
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
