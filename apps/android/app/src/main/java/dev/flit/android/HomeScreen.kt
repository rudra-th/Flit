package dev.flit.android

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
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
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.screens.*
import dev.flit.android.ui.*
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Space the floating tab bar needs at the bottom of a scrolling list. The bar
 * is 64 dp, sits 6 dp above the navigation inset and is inset 20 dp from the
 * sides; a list that ends at the screen edge would hide its last row under it.
 */
internal object FlitInsets {
    val BarClearance = 108.dp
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
    onLookAgain: () -> Unit,
    onLookAround: () -> Unit,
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
    onConfirmSend: () -> Unit,
    onCancelPendingSend: () -> Unit,
    onShare: (List<Uri>) -> Unit,
    onStopShare: () -> Unit,
    onCancelSend: (ULong) -> Unit,
    onRetrySend: (ULong) -> Unit,
    onDismissTransfer: () -> Unit,
    onUseAddress: (String, String) -> Unit,
    onClearTarget: () -> Unit,
    onRemoveReceived: (ReceivedFile) -> Unit,
    onUndoRemove: () -> Unit,
    onSaveReceived: (ReceivedFile) -> Unit,
    onAnswerOffer: (List<String>, Boolean) -> Unit,
    onDoneReceiving: () -> Unit,
    onSetAutoAccept: (Boolean) -> Unit,
    onSetDesign: (String) -> Unit,
    onSetTheme: (String) -> Unit,
    onSetReduceMotion: (Boolean) -> Unit,
    onSetHaptics: (Boolean) -> Unit,
    onSetConfirmSend: (Boolean) -> Unit,
    onSetRememberDevice: (Boolean) -> Unit,
    onSetKeepAwake: (Boolean) -> Unit,
    onSetNotifyTransfers: (Boolean) -> Unit,
    onSetCheckUpdates: (Boolean) -> Unit,
    onForgetTrusted: (String) -> Unit,
    onForgetAllTrusted: () -> Unit,
    onClearSentHistory: () -> Unit,
    onResetIdentity: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit,
    onRetryUpdate: () -> Unit,
    onDismissUpdate: () -> Unit,
    onReadUpdateNotes: (AndroidRelease) -> Unit,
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
    /** The update sheet, which only exists while there is an update to discuss. */
    var updateOpen by rememberSaveable { mutableStateOf(false) }
    /**
     * The receive lane whose landing has already been held on the beacon. It
     * lives above the tab content so leaving Receive mid-hold does not make the
     * same completion announce itself again on the way back.
     */
    var receiveHeld by rememberSaveable { mutableStateOf(0L) }
    var addressing by remember { mutableStateOf(false) }
    var texting by remember { mutableStateOf(false) }
    /** The ledger row whose actions are on the table, if any. */
    var fileActions by remember { mutableStateOf<ReceivedFile?>(null) }
    /** The received text being read, copied or saved, if any. */
    var textSheet by remember { mutableStateOf<ReceivedFile?>(null) }
    /** The media row the in-app viewer opened at, by its stored path. */
    var viewerAt by rememberSaveable { mutableStateOf<String?>(null) }
    /**
     * The transfer whose completion has already been celebrated. It lives above
     * the tab content on purpose: leaving Send must not make the check draw and
     * the haptic fire a second time when the tab comes back.
     */
    var celebrated by remember { mutableStateOf<ULong?>(null) }
    /** The picker was opened for a browser share, not a device send. */
    var sharingPicked by rememberSaveable { mutableStateOf(false) }
    /** The rail's "choose a device" pulse: bumped by the mini player. */
    var railFocusAt by rememberSaveable { mutableStateOf(0) }
    /** The staged payload's full sheet, opened from the strip. */
    var trayOpen by rememberSaveable { mutableStateOf(false) }
    /** The transfer card behind the strip, opened by tapping it. */
    var transferOpen by rememberSaveable { mutableStateOf(false) }
    /**
     * The send whose strip has already been put away. It is a UI note, not a
     * state change: the lane stays in Recent after its strip leaves.
     */
    var hiddenSend by rememberSaveable { mutableStateOf(0L) }
    val snacks = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // Notification access is asked once, at the moment the person asks for a
    // notice: switching the preference on, or the first offer that would have
    // produced one. A refusal is remembered and Settings shows the way back.
    val notifications = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { onNoticesAsked() }
    val askNotifications: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            !state.noticesAsked &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    LaunchedEffect(state.offer?.id) {
        if (state.offer != null && state.notifyTransfers) askNotifications()
    }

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

    // The photo picker is the system's, not a storage permission: it hands
    // back exactly the images a person chose and nothing else.
    val photosPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(),
    ) { uris ->
        if (uris.isNotEmpty()) onAddPayload(uris)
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
            message = if (removed.isText) "Deleted text" else "Deleted " + removed.name,
            actionLabel = "Undo",
            duration = SnackbarDuration.Indefinite,
        )
        if (result == SnackbarResult.ActionPerformed) {
            onUndoRemove()
        }
    }

    val active = FlitTab.valueOf(tab)
    // The page records itself so the dock can sample it. The floating stack is
    // a sibling and stays outside this layer.
    val backdrop = rememberBackdropState()
    val receiveScroll = rememberScrollState()
    val sendList = rememberLazyListState()
    val settingsList = rememberLazyListState()

    // The strip is the one surface every tab shares: a payload that is staged
    // or a send that is moving must survive a trip to Receive or Settings.
    val destinationChosen = state.manual != null ||
        state.peers.any { it.deviceId in state.selected }
    val latestSend = state.transfers.lastOrNull { it.direction == "send" }
    val visibleSend = latestSend?.takeIf {
        !it.cancelled && it.id.toLong() != hiddenSend
    }
    val stripMode = when {
        visibleSend == null -> null
        !visibleSend.done -> StripMode.Active
        visibleSend.problem != null -> StripMode.Failed
        visibleSend.finished -> StripMode.Sent
        else -> null
    }
    val showPayloadStrip = state.payload.isNotEmpty() || state.preparing != null
    val showStrip = stripMode != null || showPayloadStrip
    val stripReduceMotion = rememberReduceMotion()
    val stripLift by animateDpAsState(
        targetValue = if (showStrip) 64.dp else 0.dp,
        animationSpec = if (stripReduceMotion) snap() else tween(180),
        label = "strip-lift",
    )

    // The update notice is a lane of its own, above the strip. It is absent
    // while the app is asking or already current: a background check that
    // found nothing is not news. A dismissed notice stays away for this
    // session; Settings can always ask again.
    val chipUpdate = state.update.takeIf {
        !state.updateDismissed &&
            it !is UpdateUi.Idle &&
            it !is UpdateUi.Checking &&
            it !is UpdateUi.Newest
    }
    val updateLift by animateDpAsState(
        targetValue = if (chipUpdate != null) 52.dp else 0.dp,
        animationSpec = if (stripReduceMotion) snap() else tween(180),
        label = "update-lift",
    )

    // A hand-off to the installer empties the update state. The sheet can only
    // say something true while there is something to say, so it leaves then.
    LaunchedEffect(state.update) {
        if (state.update is UpdateUi.Idle) updateOpen = false
    }

    // A sent strip holds for 2.4 seconds and then leaves. The lane itself
    // stays: Recent still has the row, and the outbox is not read again.
    LaunchedEffect(visibleSend?.id, visibleSend?.finished) {
        val lane = visibleSend ?: return@LaunchedEffect
        if (!lane.finished || lane.problem != null) return@LaunchedEffect
        delay(2400)
        hiddenSend = lane.id.toLong()
    }

    val chooseDevice: () -> Unit = {
        trayOpen = false
        transferOpen = false
        recentOpen = false
        tab = FlitTab.Send.name
        railFocusAt += 1
    }

    // The bar reads one tab's scroll at a time. The objects are remembered so
    // a recomposition does not re-create the reader and lose its snapshot;
    // the reads themselves happen inside the bar's derived state, so a scroll
    // redraws the bar rather than the whole screen.
    val barScroll = remember(active, receiveScroll, sendList, settingsList) {
        when (active) {
            FlitTab.Receive -> TopBarScroll.of(receiveScroll)
            FlitTab.Send -> TopBarScroll.of(sendList)
            FlitTab.Settings -> TopBarScroll.of(settingsList)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        FrostField()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .recordBackdrop(backdrop),
        ) {
            TopBar(
                title = active.label,
                scroll = barScroll,
                onOpenRecent = { recentOpen = true },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    // The strip floats over the page, so the page gives it the
                    // same room the dock already has: 64 dp is the strip (56)
                    // and its 8 dp gap, and the update chip adds its own 52.
                    // Nothing is ever hidden behind the floating stack while
                    // a payload or an update is present.
                    .padding(bottom = stripLift + updateLift),
            ) {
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
                        FlitTab.Receive -> ReceiveScreen(
                            state = state,
                            scroll = receiveScroll,
                            heldSaved = receiveHeld,
                            onHeldSaved = { receiveHeld = it },
                            onRetryEngine = onRestartEngine,
                            onOpenRecent = { recentOpen = true },
                            onDismissTransfer = onDismissTransfer,
                        )
                        FlitTab.Send -> SendScreen(
                            state = state,
                            listState = sendList,
                            railFocusAt = railFocusAt,
                            onToggle = onToggle,
                            onRetryEngine = onRestartEngine,
                            onPickFiles = { picker.launch(arrayOf("*/*")) },
                            onPickPhotos = {
                                photosPicker.launch(
                                    PickVisualMediaRequest(
                                        ActivityResultContracts.PickVisualMedia.ImageOnly,
                                    ),
                                )
                            },
                            onAddFolder = { folderPicker.launch(null) },
                            onText = { texting = true },
                            onPaste = {
                                when (val clip = readClipboard(context)) {
                                    is ClipboardPayload.Text -> onAddText(clip.text)
                                    is ClipboardPayload.File -> onAddPayload(listOf(clip.uri))
                                    ClipboardPayload.Empty ->
                                        onSay("The clipboard is empty.")
                                }
                            },
                            onAppLocked = { onSay("Apps are still being built.") },
                            onLookAgain = onLookAgain,
                            onLookAround = onLookAround,
                            onAddress = { addressing = true },
                            onShare = {
                                sharingPicked = true
                                picker.launch(arrayOf("*/*"))
                            },
                            onStopShare = onStopShare,
                            onOpenTray = { trayOpen = true },
                        )
                        FlitTab.Settings -> SettingsScreen(
                            state = state,
                            listState = settingsList,
                            onRename = { renaming = true },
                            onSetTheme = onSetTheme,
                            onSetDesign = onSetDesign,
                            onSetReduceMotion = onSetReduceMotion,
                            onSetHaptics = onSetHaptics,
                            onSetConfirmSend = onSetConfirmSend,
                            onSetRememberDevice = onSetRememberDevice,
                            onSetKeepAwake = onSetKeepAwake,
                            onSetNotifyTransfers = onSetNotifyTransfers,
                            onSetCheckUpdates = onSetCheckUpdates,
                            onSetAutoAccept = onSetAutoAccept,
                            onChooseFolder = { receivePicker.launch(null) },
                            onForgetFolder = onForgetReceiveTree,
                            onForgetTrusted = onForgetTrusted,
                            onForgetAllTrusted = onForgetAllTrusted,
                            onClearSentHistory = onClearSentHistory,
                            onResetIdentity = onResetIdentity,
                            onCheckUpdate = {
                                updateOpen = true
                                onCheckUpdate()
                            },
                            onAskNotifications = askNotifications,
                            onSay = onSay,
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snacks,
                modifier = Modifier
                    .padding(horizontal = 12.dp)
                    .padding(bottom = FlitInsets.BarClearance + stripLift + updateLift),
            )
        }

        // The strip and the bar are one floating stack: a staged payload or a
        // send in flight sits eight dp over the capsule, the way a now-playing
        // bar sits over a tab bar. Both are outside the pages, so changing
        // tabs never moves them.
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // The notice remembers its last sentence through the exit, so the
            // chip fades as a whole instead of emptying before it leaves.
            var chipShown by remember { mutableStateOf<UpdateUi?>(null) }
            LaunchedEffect(chipUpdate) {
                if (chipUpdate != null) chipShown = chipUpdate
            }
            AnimatedVisibility(
                visible = chipUpdate != null,
                modifier = Modifier.padding(horizontal = 20.dp),
                enter = if (stripReduceMotion) {
                    fadeIn(tween(120))
                } else {
                    fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 3 }
                },
                exit = if (stripReduceMotion) {
                    fadeOut(tween(100))
                } else {
                    fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 3 }
                },
            ) {
                chipShown?.let { update ->
                    Box(modifier = Modifier.padding(bottom = 8.dp)) {
                        UpdateChip(
                            update = update,
                            onOpen = { updateOpen = true },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = showStrip,
                modifier = Modifier.padding(horizontal = 20.dp),
                enter = if (stripReduceMotion) {
                    fadeIn(tween(120))
                } else {
                    fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 3 }
                },
                exit = if (stripReduceMotion) {
                    fadeOut(tween(100))
                } else {
                    fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 3 }
                },
            ) {
                Box(modifier = Modifier.padding(bottom = 8.dp)) {
                    val lane = visibleSend
                    val mode = stripMode
                    if (lane != null && mode != null) {
                        TransferStrip(
                            transfer = lane,
                            mode = mode,
                            celebrated = transferOpen || celebrated == lane.id,
                            onCelebrated = { celebrated = it },
                            onOpen = { transferOpen = true },
                            onRetry = { onRetrySend(lane.id) },
                            onDismiss = {
                                hiddenSend = lane.id.toLong()
                                onDismissTransfer()
                            },
                        )
                    } else {
                        PayloadStrip(
                            payload = state.payload,
                            destinationChosen = destinationChosen,
                            preparing = state.preparing,
                            onOpen = { trayOpen = true },
                            onSend = onSend,
                            onChooseDevice = chooseDevice,
                            onCancelFolder = onCancelFolder,
                        )
                    }
                }
            }

            FlitDock(
                active = active,
                haptics = state.haptics,
                backdrop = backdrop,
                onSelect = { tab = it.name },
                modifier = Modifier.fillMaxWidth(),
            )
        }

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

        if (trayOpen) {
            PayloadTray(
                payload = state.payload,
                destinationChosen = destinationChosen,
                preparing = state.preparing,
                onDismiss = { trayOpen = false },
                onRemove = onRemovePayload,
                onClear = onClearPayload,
                onSend = {
                    trayOpen = false
                    onSend()
                },
                onChooseDevice = chooseDevice,
                onCancelFolder = onCancelFolder,
            )
        }

        val sheetSends = state.transfers.filter { it.direction == "send" }
        if (transferOpen && sheetSends.isNotEmpty()) {
            TransferSheet(
                transfers = sheetSends,
                celebrated = celebrated,
                onCelebrated = { celebrated = it },
                onCancel = onCancelSend,
                onRetry = onRetrySend,
                onDismissTransfer = {
                    transferOpen = false
                    onDismissTransfer()
                },
                onDismiss = { transferOpen = false },
            )
        }

        state.pendingSend?.let { pending ->
            ConfirmSendSheet(
                pending = pending,
                onConfirm = onConfirmSend,
                onCancel = onCancelPendingSend,
            )
        }

        if (updateOpen && state.update !is UpdateUi.Idle) {
            UpdateSheet(
                update = state.update,
                onDownload = onDownloadUpdate,
                onInstall = onInstallUpdate,
                onRetry = onRetryUpdate,
                onNotNow = {
                    updateOpen = false
                    onDismissUpdate()
                },
                onReadNotes = onReadUpdateNotes,
                onDismiss = { updateOpen = false },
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
                onOpen = { file ->
                    when {
                        file.isText -> textSheet = file
                        file.isMedia -> viewerAt = file.storedAs
                        file.folder -> Unit
                        else -> runCatching {
                            openReceived(context, resolveReceived(context, file.storedAs))
                        }
                    }
                },
                onFileActions = { file ->
                    if (file.isText) {
                        textSheet = file
                    } else {
                        recentOpen = false
                        fileActions = file
                    }
                },
            )
        }

        fileActions?.let { file ->
            FileActionsDialog(
                file = file,
                onDismiss = { fileActions = null },
                onShare = {
                    fileActions = null
                    if (!file.isText) {
                        runCatching {
                            shareReceived(context, resolveReceived(context, file.storedAs))
                        }
                    }
                },
                onDelete = {
                    fileActions = null
                    onRemoveReceived(file)
                },
            )
        }

        textSheet?.let { file ->
            TextSheetDialog(
                file = file,
                onDismiss = { textSheet = null },
                onCopy = {
                    val ok = copyText(context, file.text)
                    if (!ok) {
                        Toast.makeText(context, "Could not copy the text.", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ok
                },
                onShare = {
                    val ok = shareText(context, file.text)
                    if (!ok) {
                        Toast.makeText(context, "Nothing on this phone shares text.", Toast.LENGTH_SHORT)
                            .show()
                    }
                    ok
                },
                onSave = {
                    val app = context.applicationContext
                    scope.launch {
                        val saved = withContext(Dispatchers.IO) {
                            saveText(app, file.name, file.text)
                        }
                        Toast.makeText(
                            context,
                            if (saved != null) {
                                "Saved as $saved"
                            } else {
                                "Could not save the text."
                            },
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
                onDelete = {
                    textSheet = null
                    recentOpen = false
                    onRemoveReceived(file)
                },
            )
        }

        viewerAt?.let { storedAs ->
            val media = mediaList(state.received)
            if (media.isEmpty()) {
                LaunchedEffect(Unit) { viewerAt = null }
            } else {
                MediaViewer(
                    files = media,
                    startStoredAs = storedAs,
                    onClose = { viewerAt = null },
                    onShare = { file ->
                        runCatching {
                            shareReceived(context, resolveReceived(context, file.storedAs))
                        }
                    },
                    onOpenWith = { file ->
                        runCatching {
                            openReceived(context, resolveReceived(context, file.storedAs))
                        }
                    },
                    onSave = onSaveReceived,
                    onDelete = { file ->
                        viewerAt = null
                        onRemoveReceived(file)
                    },
                )
            }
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
