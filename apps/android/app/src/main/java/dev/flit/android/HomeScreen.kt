package dev.flit.android

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import dev.flit.android.ffi.OfferEvent
import dev.flit.android.ffi.PeerInfo
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ffi.ShareInfo
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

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
private object FlitInsets {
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

/** Two initials in a quiet circle: recognition, not proof. */
@Composable
private fun Monogram(name: String, size: Int = 36) {
    val letters = remember(name) {
        val words = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val first = words.firstOrNull()?.take(1).orEmpty()
        val last = if (words.size > 1) words.last().take(1) else ""
        (first + last).uppercase().ifEmpty { "?" }
    }

    Box(
        modifier = Modifier
            .size(size.dp)
            // The initials are a picture of the name always spelled out beside
            // them, so reading "SP" first is noise.
            .clearAndSetSemantics { }
            .background(FlitPalette.colors.raised, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = letters,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onBackground,
        )
    }
}

/** A 48 dp tap target around a 24 dp glyph: the icon is small, the target is not. */
@Composable
private fun IconTap(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .pressClick(
                enabled = enabled,
                onClickLabel = label,
                role = Role.Button,
                onClick = onClick,
            )
            // `onClickLabel` names the action, not the button. An icon with no
            // text would otherwise be announced as an unnamed button.
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        // A glyph has nothing to say; the spinner inside the refresh button
        // would otherwise be a second node with a progress state of its own.
        Box(modifier = Modifier.clearAndSetSemantics { }) {
            content()
        }
    }
}

// ---------------------------------------------------------------- Receive --

/**
 * This phone's live receive face: whether it is discoverable, and what has
 * landed. The identity itself lives in Settings, so this panel is about the
 * moment rather than the device.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReceiveTab(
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

private sealed interface LedgerRow {
    data class Day(val label: String) : LedgerRow
    data class File(val file: ReceivedFile) : LedgerRow
}

/** Received files, grouped under the day they landed, newest day first. */
private fun ledgerRows(files: List<ReceivedFile>): List<LedgerRow> {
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
private fun SendTab(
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

/** A section's name, quiet: Small type, its count at the right. */
@Composable
private fun SectionHeading(title: String, trailing: String?) {
    val colors = FlitPalette.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = colors.ink3,
        )
        Spacer(Modifier.weight(1f))
        if (trailing != null) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                color = colors.ink3,
            )
        }
    }
}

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

/** A quiet footer action: text, 48 dp tall, no fill, no outline. */
@Composable
private fun QuietAction(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    val colors = FlitPalette.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .heightIn(min = 48.dp)
            .pressClick(enabled = enabled, role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "+  $label",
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

/**
 * One received file: its extension in mono, its name, its size and its day.
 * Tap opens it in the app that owns its type; long-press offers share and
 * delete, because those two are worth doing but not worth a visible affordance.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ReceivedRow(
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
private fun DayDivider(label: String, band: Float = 0f) {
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

/**
 * The tray: always on screen, because either half of a send may come first.
 *
 * Empty, it says nothing is chosen and offers the ways in. Full, it lists what
 * is going and names how many devices are ticked. Its send button is the only
 * filled accent control on the screen, and it is disabled until both halves of
 * the decision exist.
 */
@Composable
private fun SendDock(
    payload: List<PayloadItem>,
    deviceCount: Int,
    typed: String?,
    enabled: Boolean,
    preparing: String?,
    onPick: () -> Unit,
    onFolder: () -> Unit,
    onText: () -> Unit,
    onRemove: (Long) -> Unit,
    onClear: () -> Unit,
    onClearTarget: () -> Unit,
    onSend: () -> Unit,
    onCancelFolder: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val accent = MaterialTheme.colorScheme.primary

    val destination = when {
        typed != null -> "To $typed"
        deviceCount == 1 -> "To 1 device"
        deviceCount > 1 -> "To $deviceCount devices"
        else -> "No device chosen"
    }
    val count = when (payload.size) {
        0 -> "nothing yet"
        1 -> "1 item"
        else -> "${payload.size} items"
    }
    // A total is only honest when every row knows its size; a provider that
    // will not say leaves the header at the count rather than a guess.
    val total = payload.mapNotNull { it.bytes }
        .takeIf { it.size == payload.size && it.isNotEmpty() }
        ?.sum()
    val canSend = enabled && payload.isNotEmpty() && (typed != null || deviceCount > 0)
    val reason = when {
        !enabled -> null
        // The dock's own sentence already says this when there is nothing
        // chosen; repeating it beside three buttons made both hard to read.
        payload.isEmpty() -> null
        typed == null && deviceCount == 0 -> "Choose a device first."
        else -> null
    }
    val sendLabel = if (typed == null && deviceCount > 1) {
        "Send to $deviceCount devices"
    } else {
        "Send"
    }

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        thickness = GlassThickness.Sheet,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = buildString {
                            append("To send \u00b7 ")
                            append(count)
                            if (total != null) {
                                append(" \u00b7 ")
                                append(Formatter.formatShortFileSize(context, total))
                            }
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.ink3,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = destination,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (typed != null) {
                    IconTap(label = "Clear the address", onClick = onClearTarget) {
                        CloseGlyph(tint = colors.ink2)
                    }
                }
                if (payload.isNotEmpty()) {
                    TextButton(onClick = onClear) {
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelMedium,
                            color = accent,
                        )
                    }
                }
            }

            if (payload.isEmpty()) {
                // The sentence has to agree with the line above it: telling
                // someone to tick a device they have already ticked reads like
                // the app is not listening.
                val chosen = typed != null || deviceCount > 0
                Text(
                    text = if (chosen) {
                        "Nothing chosen yet. Pick files or write a message, and they " +
                            "go to the device ticked above."
                    } else {
                        "Nothing chosen yet. Pick files or write a message, then " +
                            "tick a device above."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 8.dp, end = 8.dp),
                )
            } else {
                Spacer(Modifier.height(8.dp))
                payload.take(PAYLOAD_ROWS).forEachIndexed { index, item ->
                    StaggerIn(index = index) {
                        PayloadRow(item = item, onRemove = { onRemove(item.id) })
                    }
                }
                if (payload.size > PAYLOAD_ROWS) {
                    Text(
                        text = "+ ${payload.size - PAYLOAD_ROWS} more",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(start = 2.dp, top = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            if (preparing != null) {
                // Counting and copying happen before anything is sent; saying
                // so is the difference between a slow phone and a broken one,
                // and the cancel is what makes a slow folder not a trap.
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 8.dp, end = 2.dp, bottom = 4.dp),
                ) {
                    Text(
                        text = preparing,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onCancelFolder) {
                        Text(
                            text = "Cancel",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.ink2,
                        )
                    }
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DockAction(label = "Files", onClick = onPick, tint = accent)
                    DockAction(label = "Folder", onClick = onFolder, tint = accent)
                    DockAction(label = "Message", onClick = onText, tint = accent)
                    Spacer(Modifier.weight(1f))
                }
                // Its own line: sharing a row with three buttons made every
                // word of it wrap.
                if (reason != null) {
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            // A capsule, not a card: the one filled control on the screen.
            AccentCapsule(
                label = sendLabel,
                enabled = canSend && preparing == null,
                onClickLabel = sendLabel,
                onClick = onSend,
            )
        }
    }
}

/** How many payload rows the dock names before it counts the rest. */
private const val PAYLOAD_ROWS = 3

/** One thing in the tray: its name, its size, and a way out. */
@Composable
private fun PayloadRow(item: PayloadItem, onRemove: () -> Unit) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val known = item.bytes
    val sizeText = when {
        item.text != null -> "message"
        item.isDir && known != null ->
            "${item.files} files · ${Formatter.formatShortFileSize(context, known)}"
        known != null -> Formatter.formatShortFileSize(context, known)
        else -> "size unknown"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = sizeText,
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = colors.ink3,
                maxLines = 1,
            )
        }
        IconTap(label = "Remove ${item.name}", onClick = onRemove) {
            CloseGlyph(tint = colors.ink3)
        }
    }
}

/**
 * A row's first appearance, delayed by its index and capped by GlassMath so a
 * long tray never turns into a waterfall. Reduced motion shows it at once.
 */
@Composable
private fun StaggerIn(index: Int, content: @Composable () -> Unit) {
    val reduceMotion = rememberReduceMotion()
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val delay = if (reduceMotion) 0 else GlassMath.staggerDelay(index).toInt()
    val alpha by animateFloatAsState(
        targetValue = if (shown || reduceMotion) 1f else 0f,
        animationSpec = tween(durationMillis = 180, delayMillis = delay),
        label = "stagger-alpha",
    )
    val rise by animateFloatAsState(
        targetValue = if (shown || reduceMotion) 0f else 12f,
        animationSpec = tween(durationMillis = 220, delayMillis = delay),
        label = "stagger-rise",
    )

    Box(
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha
            translationY = rise.dp.toPx()
        },
    ) {
        content()
    }
}

/** A quiet action in the dock: text only, no fill. */
@Composable
private fun DockAction(
    label: String,
    onClick: () -> Unit,
    tint: Color,
    enabled: Boolean = true,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = tint,
            disabledContentColor = tint.copy(alpha = 0.32f),
        ),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

// --------------------------------------------------------------- settings --


/**
 * Who this phone is, and what it does with what arrives. Every group is a sheet
 * of glass with its name above it: the page is long, so the eye needs landmarks
 * more than it needs another list.
 */
@Composable
private fun SettingsTab(
    state: HomeState,
    listState: LazyListState,
    onRename: () -> Unit,
    onSetAutoAccept: (Boolean) -> Unit,
    onSetDesign: (String) -> Unit,
    onForgetTrusted: (String) -> Unit,
    onChooseFolder: () -> Unit,
    onForgetFolder: () -> Unit,
    onSay: (String) -> Unit,
) {
    val colors = FlitPalette.colors
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val device = state.device
    val version = remember {
        runCatching {
            context.packageManager
                .getPackageInfo(context.packageName, 0)
                .versionName
        }.getOrNull()
    }
    val copy: (String, String) -> Unit = { text, said ->
        clipboard.setText(AnnotatedString(text))
        Toast.makeText(context, said, Toast.LENGTH_SHORT).show()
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
        item(key = "identity") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Monogram(name = device?.alias.orEmpty(), size = 62)
                Spacer(Modifier.width(16.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = device?.alias ?: "This device",
                        style = MaterialTheme.typography.displaySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "This phone",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }
                TextButton(onClick = onRename) {
                    Text("Change")
                }
            }
            Text(
                text = "Other devices see this name. Anyone can type any name, so " +
                    "the fingerprint \u2014 not the name \u2014 is what Flit pins on " +
                    "the first send.",
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
                modifier = Modifier.padding(top = 10.dp, start = 2.dp, end = 2.dp),
            )
        }

        item(key = "this-phone") {
            SettingsCard(title = "Identity") {
                SettingLine(
                    title = "Fingerprint",
                    detail = groupedFingerprint(device?.fingerprint.orEmpty()),
                    mono = true,
                    actionLabel = "Copy",
                    onAction = { copy(device?.fingerprint.orEmpty(), "Fingerprint copied") },
                )
                CardRule()
                Text(
                    text = "Other devices pin this, not the name. Compare it out " +
                        "loud the first time you send.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
                )
            }
        }

        item(key = "network") {
            SettingsCard(title = "Network") {
                val dot = when (device?.discovery) {
                    "running" -> MaterialTheme.colorScheme.primary
                    "unavailable" -> colors.caution
                    else -> colors.ink3
                }
                val verdict = when (device?.discovery) {
                    "running" -> "Ready on this Wi\u2011Fi"
                    "unavailable" -> "Multicast is blocked"
                    null -> "Starting\u2026"
                    else -> "Discovery is off"
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .background(dot, CircleShape),
                    )
                    Spacer(Modifier.width(9.dp))
                    Text(
                        text = verdict,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                CardRule()
                SettingLine(
                    title = "Address",
                    detail = device?.addr.orEmpty(),
                    mono = true,
                    actionLabel = "Copy",
                    onAction = { copy(device?.addr.orEmpty(), "Address copied") },
                )
                Text(
                    text = if (device?.discovery == "unavailable") {
                        "Discovery is how other devices find this one; receiving is " +
                            "not affected. The other device can send to the address above."
                    } else {
                        "Discovery is how other devices find this one. Nothing about " +
                            "it leaves the network."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 8.dp, bottom = 12.dp),
                )
            }
        }

        item(key = "save-to") {
            SettingsCard(title = "Save to") {
                SettingLine(
                    title = state.receiveTreeName ?: "Flit's folders",
                    detail = if (state.receiveTreeName == null) {
                        "Files land in the Files app: Download/Flit, Pictures/Flit, " +
                            "Movies/Flit."
                    } else {
                        "Copies land in this folder. Flit keeps its own copy for " +
                            "opening and deleting."
                    },
                    actionLabel = "Choose",
                    onAction = onChooseFolder,
                )
                if (state.receiveTreeName != null) {
                    CardRule()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onForgetFolder) {
                            Text("Forget folder")
                        }
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Copies already made stay where they are.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                }
            }
        }

        item(key = "design") {
            SettingsCard(title = "Design") {
                val youAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                val glass = FlitGlassPalette.colors
                val scheme = MaterialTheme.colorScheme
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 10.dp)
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DesignTile(
                        title = "Flit",
                        detail = "Frosted glass, the same on every phone",
                        selected = state.design != Design.MATERIAL_YOU,
                        swatch = listOf(
                            glass.bloomA.copy(alpha = 1f),
                            glass.bloomB.copy(alpha = 1f),
                            glass.bloomC.copy(alpha = 1f),
                        ),
                        onClick = { onSetDesign(Design.DEFAULT) },
                    )
                    DesignTile(
                        title = "Material You",
                        detail = if (youAvailable) {
                            "Frosted glass in the wallpaper's colours"
                        } else {
                            "Needs Android 12 or later; this phone keeps Flit's colours."
                        },
                        selected = state.design == Design.MATERIAL_YOU && youAvailable,
                        enabled = youAvailable,
                        swatch = listOf(
                            scheme.primary,
                            scheme.secondary,
                            scheme.tertiary,
                        ),
                        onClick = { onSetDesign(Design.MATERIAL_YOU) },
                    )
                }
            }
        }

        item(key = "receiving") {
            SettingsCard(title = "Receiving") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 8.dp)
                        // The label is in the column; the row is the switch, so a
                        // tap anywhere on the sentence flips it and TalkBack reads
                        // the sentence as the switch's name.
                        .pressToggle(
                            value = state.autoAccept,
                            role = Role.Switch,
                            onValueChange = onSetAutoAccept,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Accept files without asking",
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "Off asks before every send, apart from the devices " +
                                "you trusted below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.ink3,
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Switch(
                        checked = state.autoAccept,
                        onCheckedChange = null,
                        // The stock switch is white on a white sheet in this
                        // theme; these colours keep the track a drawn thing in
                        // both light and night.
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary,
                            checkedBorderColor = Color.Transparent,
                            uncheckedThumbColor = MaterialTheme.colorScheme.onBackground
                                .copy(alpha = 0.62f),
                            uncheckedTrackColor = colors.ink3.copy(alpha = 0.20f),
                            uncheckedBorderColor = Color.Transparent,
                        ),
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                CardRule()
                Text(
                    text = "Trusted devices",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (state.trusted.isEmpty()) {
                    Text(
                        text = "None yet. Tick \u201cAlways accept\u201d on a transfer " +
                            "to add one.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                        modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
                    )
                } else {
                    state.trusted.forEach { fingerprint ->
                        // A live peer name is the current one; the saved
                        // name keeps the row legible when that device is
                        // off the network. Neither grants anything.
                        val alias = state.peers
                            .firstOrNull { it.fingerprint.equals(fingerprint, ignoreCase = true) }
                            ?.alias
                            ?.takeIf { it.isNotBlank() }
                            ?: state.trustedNames[fingerprint.lowercase()]
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 54.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = alias ?: "Trusted device",
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = shortFingerprint(fingerprint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.ink3,
                                    fontFamily = FontFamily.Monospace,
                                )
                            }
                            TextButton(onClick = { onForgetTrusted(fingerprint) }) {
                                Text("Forget")
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
        }

        item(key = "about") {
            SettingsCard(title = "About") {
                SettingLine(
                    title = "Check for updates",
                    detail = "Opens the release page in your browser. Installing stays " +
                        "a deliberate sideload.",
                    actionLabel = "Open",
                    onAction = { openReleases(context, onSay) },
                )
                CardRule()
                Text(
                    text = "Flit $version \u00b7 preview. Files stay on the devices; " +
                        "transfers are encrypted on this Wi\u2011Fi.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                    modifier = Modifier.padding(top = 10.dp, bottom = 12.dp),
                )
            }
        }

        item(key = "tail") {
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * A named group of settings: the quiet word above, then one sheet of glass
 * holding the rows. Rows are ordinary children, so a group can be a field, a
 * switch or a list without knowing it is inside a card.
 */
@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    SectionHeading(title = title, trailing = null)
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(26.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            content = content,
        )
    }
}

/** The hairline between two rows of the same card. */
@Composable
private fun CardRule() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
            .height(1.dp)
            .background(FlitPalette.colors.line.copy(alpha = 0.7f)),
    )
}

/**
 * One line inside a settings card: a name, a sentence under it, and at most one
 * button at the right. The button is the control, not the row, so scrolling
 * past a setting never changes it.
 */
@Composable
private fun SettingLine(
    title: String,
    detail: String,
    mono: Boolean = false,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val colors = FlitPalette.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .padding(top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = detail,
                style = if (mono) {
                    MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 17.sp,
                        letterSpacing = 0.2.sp,
                    )
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = colors.ink3,
            )
        }
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.width(10.dp))
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

// ---------------------------------------------------------------- History --

/**
 * Everything that crossed: the sends this session started above, the files on
 * disk below. A receive appears once, as the file it left, so the two lists
 * never describe the same byte twice.
 *
 * A panel rather than a sheet: the list can be long, and a tall sheet leaves
 * half a header showing above it. This arrives like the next screen and leaves
 * the same way, with the tab bar underneath.
 */
@Composable
private fun HistoryPanel(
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
            // The same 60 dp band as the app's header, so the wordmark's place
            // is taken by the title rather than by a second kind of chrome.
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
                    text = "History",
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
                item(key = "history-note") {
                    Text(
                        text = "Sends from this session, and everything that has " +
                            "landed on this phone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.ink3,
                    )
                }

                if (sends.isEmpty() && state.received.isEmpty()) {
                    item(key = "history-empty") {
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

                if (sends.isNotEmpty()) {
                    item(key = "history-sent-head") {
                        SectionHeading(
                            title = "Sent from this phone",
                            trailing = if (sends.size == 1) "1 send" else "${sends.size} sends",
                        )
                    }
                    items(sends, key = { "send${it.id}" }) { transfer ->
                        HistorySendRow(transfer = transfer)
                    }
                }

                if (state.received.isNotEmpty()) {
                    item(key = "history-received-head") {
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
                            is LedgerRow.Day -> item(key = "hday${row.label}") {
                                DayDivider(row.label)
                            }
                            is LedgerRow.File -> item(
                                key = "hfile${row.file.name}${row.file.modified}",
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

/**
 * One palette as a tile: the colours it would paint with, its name, and the
 * mark that says it is the chosen one. The whole tile is the radio, because a
 * 26 dp ring is a small thing to ask a thumb to find.
 */
@Composable
private fun RowScope.DesignTile(
    title: String,
    detail: String,
    selected: Boolean,
    enabled: Boolean = true,
    swatch: List<Color>,
    onClick: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    GlassSurface(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .pressSelect(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = {
                    FlitHaptics.tick(view)
                    onClick()
                },
            ),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
        tint = if (selected && enabled) accent.copy(alpha = 0.10f) else null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 12.dp, top = 14.dp, bottom = 14.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                swatch.forEach { colour ->
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(colour, CircleShape),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        colors.ink3
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SelectionMark(selected = selected && enabled)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.ink3,
            )
        }
    }
}

/** Where the releases live. `latest` is the same address the desktop updater
 * reads, so a person and an app arrive at the same page. */
private const val RELEASES = "https://github.com/rudra-th/Flit/releases/latest"

/**
 * Hand the update to the browser.
 *
 * The phone does not self-install: an app that can replace itself from a URL is
 * a much larger promise than this one makes, and installing stays a deliberate
 * sideload until a store exists.
 */
private fun openReleases(context: android.content.Context, onSay: (String) -> Unit) {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES))
    runCatching { context.startActivity(intent) }
        .onFailure { onSay("No browser is available to open the release page.") }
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

// -------------------------------------------------------------- dialogs --

/**
 * A dialog's plate. A dialog cannot be translucent: the dimmed screen sits
 * behind it, and text sliding under a half-seen card is unreadable. The panel's
 * own fill is laid over the ground it covers, so the plate is solid; high
 * contrast swaps in the near-opaque one. Every dialog shares it, so they are
 * one shape as well as one material.
 */
@Composable
private fun dialogPlate(): Color {
    val glass = FlitGlassPalette.colors
    if (rememberHighContrast()) return glass.highContrastFill
    // A dialog window cannot be translucent, so the glass is flattened against
    // the ground it would have shown. `compositeOver` is the same formula the
    // contrast test proves, without a second copy of it.
    return glass.panelFill.compositeOver(glass.ground)
}

/** Editing the name is a label change, not an identity change: say so once. */
@Composable
private fun RenameDialog(
    current: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(current) { mutableStateOf(current) }
    val cleaned = draft.trim().split(Regex("\\s+")).joinToString(" ")

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Name this phone") },
        text = {
            Column {
                Text(
                    text = "Other devices show this name. Anyone can type any name, so " +
                        "Flit pins the fingerprint, not the name.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FlitPalette.colors.ink2,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { if (it.length <= MAX_NAME_CHARS) draft = it },
                    singleLine = true,
                    label = { Text("Name") },
                    supportingText = { Text("${cleaned.length}/$MAX_NAME_CHARS") },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = cleaned.isNotEmpty(),
                onClick = { onSave(cleaned) },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** Longest name the engine will announce. */
private const val MAX_NAME_CHARS = 32

/**
 * What can be done with a received file. The name is the title; the actions
 * are two quiet rows, and the destructive one wears the error colour.
 */
@Composable
private fun FileActionsDialog(
    file: ReceivedFile,
    onDismiss: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
) {
    val colors = FlitPalette.colors
    val context = LocalContext.current
    val size = Formatter.formatShortFileSize(context, file.bytes.toLong())

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = {
            Text(
                text = file.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column {
                Text(
                    text = "$size · received " + whenChanged(file.modified.toLong()),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink3,
                )
                Spacer(Modifier.height(10.dp))
                if (!file.folder) {
                    TextButton(
                        onClick = onShare,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("Share", modifier = Modifier.fillMaxWidth())
                    }
                }
                TextButton(
                    onClick = onDelete,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (file.folder) "Delete folder" else "Delete",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}

/**
 * A message, sent as a file.
 *
 * The engine has one payload path, so a note is saved on the other device as
 * an ordinary text file. The dialog says that instead of pretending a chat
 * exists on the other side.
 */
@Composable
private fun MessageDialog(
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
) {
    var draft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Write a message") },
        text = {
            Column {
                Text(
                    text = "The other device saves it as message.txt. A link, an " +
                        "address, a note — it arrives as text.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FlitPalette.colors.ink2,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    label = { Text("Message") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = draft.isNotBlank(),
                onClick = { onAdd(draft) },
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** The way to reach a device whose announcement never arrived. */
@Composable
private fun AddressDialog(
    onDismiss: () -> Unit,
    onUse: (String, String) -> Unit,
) {
    var addr by remember { mutableStateOf("") }
    var fingerprint by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val cleanAddr = addr.trim()
    val cleanFingerprint = fingerprint.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = dialogPlate(),
        tonalElevation = 0.dp,
        titleContentColor = MaterialTheme.colorScheme.onBackground,
        textContentColor = MaterialTheme.colorScheme.onBackground,
        title = { Text("Send to an address") },
        text = {
            Column {
                Text(
                    text = "For a device on another network, or one whose announcement " +
                        "did not arrive. The fingerprint is still what proves who answers. " +
                        "On the other device, both are on its identity screen: Settings on " +
                        "Android, This device on desktop.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = FlitPalette.colors.ink2,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = addr,
                    onValueChange = {
                        addr = it
                        error = null
                    },
                    singleLine = true,
                    label = { Text("Address") },
                    placeholder = { Text("192.168.1.20:47821") },
                    isError = error != null && addressProblem(cleanAddr) != null,
                )
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = fingerprint,
                    onValueChange = {
                        fingerprint = it
                        error = null
                    },
                    singleLine = true,
                    label = { Text("Fingerprint") },
                    placeholder = { Text("64 hex characters") },
                    textStyle = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                    ),
                    isError = error != null && !FINGERPRINT_SHAPE.matches(cleanFingerprint),
                )
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = error.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = cleanAddr.isNotEmpty() && cleanFingerprint.isNotEmpty(),
                onClick = {
                    // The same two checks the desktop form makes, so a typo is
                    // named here instead of becoming a failed dial or handshake.
                    val problem = addressProblem(cleanAddr)
                        ?: if (FINGERPRINT_SHAPE.matches(cleanFingerprint)) {
                            null
                        } else {
                            "The fingerprint is the 64-character key shown on the other device."
                        }
                    if (problem == null) {
                        onUse(cleanAddr, cleanFingerprint.lowercase())
                    } else {
                        error = problem
                    }
                },
            ) {
                Text("Use")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}

/** 0-255 per octet, no leading zeros: what the engine's own parser accepts. */
private val IPV4_SHAPE =
    Regex("""^(?:(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)\.){3}(?:25[0-5]|2[0-4]\d|1\d\d|[1-9]?\d)$""")

/** Brackets and a port are required; the engine parses the IPv6 inside them. */
private val IPV6_SHAPE = Regex("""^\[[0-9a-fA-F:]+\]$""")

/** An Ed25519 fingerprint is 64 hex characters. */
private val FINGERPRINT_SHAPE = Regex("""^[0-9a-fA-F]{64}$""")

/** Why this address will not dial, or null if it will. */
private fun addressProblem(text: String): String? {
    val colon = text.lastIndexOf(':')
    if (colon <= 0) return "Include the port, like 192.168.1.20:47821."
    val host = text.substring(0, colon)
    val port = text.substring(colon + 1).toIntOrNull()
    if ((!IPV4_SHAPE.matches(host) && !IPV6_SHAPE.matches(host)) || port == null ||
        port !in 1..65535
    ) {
        return "An address looks like 192.168.1.20:47821."
    }
    if (host == "0.0.0.0" || host == "255.255.255.255") {
        return "That is not an address a device answers on."
    }
    return null
}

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
private fun OfferSheet(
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
    val first = accepted?.first ?: offer?.items?.firstOrNull()?.name.orEmpty()
    val stalledNow = arriving && transfer == null && stalled
    val running = arriving && !stalledNow && (transfer == null || !transfer.done)
    val finished = arriving && transfer?.finished == true && transfer.problem == null
    val fraction = (transfer?.fraction ?: 0f).coerceIn(0f, 1f)
    val percent = (fraction * 100).roundToInt()
    val folderName = folder?.takeIf { it.isNotBlank() } ?: "Flit's folders"
    val count = if (items == 1) "1 file" else "$items files"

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
                shape = RoundedCornerShape(32.dp),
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
                                    style = MaterialTheme.typography.titleLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "wants to send " +
                                        (if (question.items.size == 1) "1 item" else
                                            "${question.items.size} items") +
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
                            style = MaterialTheme.typography.titleLarge,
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
                                            text = item.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        // A single file's size is already in
                                        // the title; only a list needs it per
                                        // row.
                                        if (question.items.size > 1 || item.kind == "text") {
                                            Text(
                                                text = if (item.kind == "text") {
                                                    "Text"
                                                } else {
                                                    size(item.size.toLong())
                                                },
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
                                finished -> "Saved to $folderName."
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

/**
 * The material's yes: a 52 dp accent capsule, the one filled control on a sheet.
 * A disabled capsule keeps the shape and loses the colour, so the same control
 * can say "wait" without moving.
 */
/**
 * The material's yes: a 52 dp accent capsule, the one filled control on a
 * screen or a sheet. A disabled capsule keeps the shape and loses the colour,
 * so the same control can say "wait" without moving.
 */
@Composable
private fun AccentCapsule(
    label: String,
    enabled: Boolean,
    onClickLabel: String? = null,
    onClick: () -> Unit,
) {
    val colors = FlitPalette.colors
    val accent = MaterialTheme.colorScheme.primary
    val view = LocalView.current

    // A disabled capsule is an outline on glass, not a grey bar: it keeps the
    // shape of the thing it will become, and the fill arrives when it does.
    val fill by animateColorAsState(
        targetValue = if (enabled) accent else colors.ink3.copy(alpha = 0.06f),
        animationSpec = tween(180),
        label = "capsuleFill",
    )
    val outline by animateColorAsState(
        targetValue = if (enabled) Color.Transparent else colors.ink3.copy(alpha = 0.20f),
        animationSpec = tween(180),
        label = "capsuleOutline",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(CircleShape)
            .background(fill)
            .border(1.dp, outline, CircleShape)
            .pressClick(
                enabled = enabled,
                onClickLabel = onClickLabel,
                role = Role.Button,
                onClick = {
                    FlitHaptics.confirm(view)
                    onClick()
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (enabled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                // Muted, not invisible: a disabled Send still says what it is.
                colors.ink2
            },
        )
    }
}

// ------------------------------------------------------------ small parts --

@Composable
private fun ErrorPanel(message: String, onRetry: () -> Unit) {
    val colors = FlitPalette.colors
    val danger = MaterialTheme.colorScheme.error
    val accent = MaterialTheme.colorScheme.primary

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 18.dp),
        thickness = GlassThickness.Panel,
        shape = RoundedCornerShape(28.dp),
    ) {
        Column(modifier = Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp)) {
            Text(
                text = "The receiver did not start",
                style = MaterialTheme.typography.titleMedium,
                color = danger,
            )
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.ink2,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onRetry) { Text("Retry", color = accent) }
            }
        }
    }
}

@Composable
private fun StartingRow() {
    val colors = FlitPalette.colors

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp),
        thickness = GlassThickness.Chrome,
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(16.dp),
                strokeWidth = 1.8.dp,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = "Opening the receiver\u2026",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.ink2,
            )
        }
    }
}

/** The first 8 hex characters, grouped as a person reads them off a screen. */
internal fun shortFingerprint(fingerprint: String): String =
    fingerprint.take(8).chunked(4).joinToString(" ")

/** The whole fingerprint, in groups, for where it is checked in full. */
internal fun groupedFingerprint(fingerprint: String): String =
    fingerprint.chunked(4).joinToString(" ")

/** "14:32" today, "16 Nov" before that: a time only means something with a day. */
private fun whenChanged(epochSeconds: Long): String {
    if (epochSeconds <= 0L) return "just now"
    val zone = ZoneId.systemDefault()
    val moment = Instant.ofEpochSecond(epochSeconds).atZone(zone)
    return if (moment.toLocalDate() == LocalDate.now(zone)) {
        moment.format(DateTimeFormatter.ofPattern("HH:mm"))
    } else {
        moment.format(DateTimeFormatter.ofPattern("d MMM"))
    }
}

@Composable
private fun Dot(color: Color) {
    Box(
        modifier = Modifier
            .padding(horizontal = 8.dp)
            .size(3.dp)
            .background(color, CircleShape),
    )
}

// Glyphs. Each is a dozen lines of Canvas: the app needs a handful of marks
// and an icon artifact would add a dependency and a megabyte for the result.

private enum class ChevronDirection { Down, Right }

@Composable
private fun DeviceGlyph(kind: String, tint: Color) {
    Canvas(Modifier.size(26.dp)) {
        val stroke = 1.6.dp.toPx()
        val w = size.width
        val h = size.height

        if (kind == "phone") {
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.30f, h * 0.03f),
                size = Size(w * 0.40f, h * 0.94f),
                cornerRadius = CornerRadius(w * 0.11f),
                style = Stroke(stroke),
            )
            drawCircle(
                color = tint,
                radius = stroke * 0.85f,
                center = Offset(w * 0.50f, h * 0.85f),
            )
        } else {
            // A laptop: a screen with a base, and the base is the line that
            // makes it read as one rather than as a monitor.
            drawRoundRect(
                color = tint,
                topLeft = Offset(w * 0.12f, h * 0.10f),
                size = Size(w * 0.76f, h * 0.58f),
                cornerRadius = CornerRadius(w * 0.06f),
                style = Stroke(stroke),
            )
            drawLine(
                color = tint,
                start = Offset(w * 0.02f, h * 0.82f),
                end = Offset(w * 0.98f, h * 0.82f),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun Chevron(tint: Color, direction: ChevronDirection) {
    Canvas(
        when (direction) {
            ChevronDirection.Down -> Modifier.size(width = 12.dp, height = 7.dp)
            ChevronDirection.Right -> Modifier.size(width = 7.dp, height = 12.dp)
        },
    ) {
        val stroke = 1.6.dp.toPx()
        val (start, mid, end) = when (direction) {
            ChevronDirection.Down -> Triple(
                Offset(0f, 0f),
                Offset(size.width / 2f, size.height),
                Offset(size.width, 0f),
            )
            ChevronDirection.Right -> Triple(
                Offset(0f, 0f),
                Offset(size.width, size.height / 2f),
                Offset(0f, size.height),
            )
        }
        drawLine(color = tint, start = start, end = mid, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color = tint, start = mid, end = end, strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

@Composable
private fun CloseGlyph(tint: Color) {
    Canvas(Modifier.size(16.dp)) {
        val stroke = 1.7.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(size.width * 0.2f, size.height * 0.2f),
            end = Offset(size.width * 0.8f, size.height * 0.8f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.8f, size.height * 0.2f),
            end = Offset(size.width * 0.2f, size.height * 0.8f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

@Composable
private fun RefreshGlyph(tint: Color) {
    Canvas(Modifier.size(18.dp)) {
        val stroke = 1.6.dp.toPx()
        val inset = stroke
        drawArc(
            color = tint,
            startAngle = -55f,
            sweepAngle = 285f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = Size(size.width - inset * 2, size.height - inset * 2),
            style = Stroke(width = stroke, cap = StrokeCap.Round),
        )
        // The arrowhead sits on the open end of the arc, pointing along it.
        val tip = Offset(size.width * 0.86f, size.height * 0.14f)
        drawLine(
            color = tint,
            start = Offset(tip.x - size.width * 0.20f, tip.y),
            end = tip,
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = tip,
            end = Offset(tip.x, tip.y + size.height * 0.20f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** An arrow pointing back into the app. */
@Composable
private fun BackGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.8.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(size.width * 0.62f, size.height * 0.20f),
            end = Offset(size.width * 0.32f, size.height * 0.50f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.32f, size.height * 0.50f),
            end = Offset(size.width * 0.62f, size.height * 0.80f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * A clock face: history, without a gear or a list.
 */
@Composable
private fun HistoryGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.6.dp.toPx()
        val inset = stroke
        drawCircle(
            color = tint,
            radius = (size.width - inset * 2) / 2f,
            center = Offset(size.width / 2f, size.height / 2f),
            style = Stroke(width = stroke),
        )
        // Ten past two: a clock that is obviously a picture of a clock.
        drawLine(
            color = tint,
            start = Offset(size.width * 0.5f, size.height * 0.5f),
            end = Offset(size.width * 0.5f, size.height * 0.26f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.5f, size.height * 0.5f),
            end = Offset(size.width * 0.70f, size.height * 0.60f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Wi‑Fi arcs over a dot: the receiver, listening. */
@Composable
private fun RadarGlyph(tint: Color) {
    Canvas(Modifier.size(22.dp)) {
        val stroke = 1.7.dp.toPx()
        val cx = size.width / 2f
        val cy = size.height * 0.78f

        for (index in 0..2) {
            val radius = size.width * (0.16f + index * 0.24f)
            drawArc(
                color = tint,
                startAngle = -135f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(cx - radius, cy - radius),
                size = Size(radius * 2, radius * 2),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        drawCircle(color = tint, radius = stroke * 1.1f, center = Offset(cx, cy))
    }
}

/** The paper-plane arrow: a shaft and two barbs. */
@Composable
private fun SendGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        drawLine(
            color = tint,
            start = Offset(size.width * 0.10f, size.height * 0.90f),
            end = Offset(size.width * 0.88f, size.height * 0.12f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.88f, size.height * 0.12f),
            end = Offset(size.width * 0.88f, size.height * 0.58f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = Offset(size.width * 0.88f, size.height * 0.12f),
            end = Offset(size.width * 0.42f, size.height * 0.12f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/** Three tracks with knobs: settings without a gear. */
@Composable
private fun SlidersGlyph(tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val stroke = 1.7.dp.toPx()
        val knobs = listOf(0.62f, 0.30f, 0.52f)

        for (index in 0..2) {
            val y = size.height * (0.18f + index * 0.32f)
            drawLine(
                color = tint,
                start = Offset(size.width * 0.06f, y),
                end = Offset(size.width * 0.94f, y),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = tint,
                radius = stroke * 1.6f,
                center = Offset(size.width * knobs[index], y),
            )
        }
    }
}

/**
 * Two machines and a path between them: the near phone in the accent because
 * this phone is the near one, the far screen grey because it has not arrived.
 */
@Composable
private fun EmptyGlyph(near: Color, far: Color) {
    Canvas(Modifier.size(width = 120.dp, height = 64.dp)) {
        val stroke = 1.5.dp.toPx()

        // The near side: a phone.
        drawRoundRect(
            color = near,
            topLeft = Offset(size.width * 0.10f, size.height * 0.08f),
            size = Size(size.width * 0.18f, size.height * 0.74f),
            cornerRadius = CornerRadius(size.width * 0.035f),
            style = Stroke(stroke),
        )

        // The far side: a laptop, screen and base.
        drawRoundRect(
            color = far,
            topLeft = Offset(size.width * 0.70f, size.height * 0.10f),
            size = Size(size.width * 0.24f, size.height * 0.48f),
            cornerRadius = CornerRadius(size.width * 0.025f),
            style = Stroke(stroke),
        )
        drawLine(
            color = far,
            start = Offset(size.width * 0.67f, size.height * 0.70f),
            end = Offset(size.width * 0.97f, size.height * 0.70f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )

        // Three dots, not a line: nothing is connected yet.
        for (index in 0..2) {
            drawCircle(
                color = far.copy(alpha = 0.65f),
                radius = stroke * 0.85f,
                center = Offset(
                    size.width * (0.36f + index * 0.10f),
                    size.height * 0.42f,
                ),
            )
        }
    }
}
