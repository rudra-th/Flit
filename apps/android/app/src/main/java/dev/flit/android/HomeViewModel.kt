package dev.flit.android

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.SystemClock
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.core.content.pm.PackageInfoCompat
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.flit.android.ffi.DeviceInfo
import dev.flit.android.ffi.MobileEngine
import dev.flit.android.ffi.OfferEvent
import dev.flit.android.ffi.OfferListener
import dev.flit.android.ffi.PeerInfo
import dev.flit.android.ffi.ReceivedFile
import dev.flit.android.ffi.ShareInfo
import dev.flit.android.ffi.TransferEvent
import dev.flit.android.ffi.TransferListener
import dev.flit.android.ffi.randomName
import dev.flit.android.ui.Design
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Longest name the engine will announce. */
private const val MAX_NAME_CHARS = 32

/** What the screen draws. One object, one recomposition per refresh. */
data class HomeState(
    val device: DeviceInfo? = null,
    val peers: List<PeerInfo> = emptyList(),
    /** Device ids ticked as destinations. A send goes to every one of them. */
    val selected: List<String> = emptyList(),
    /** A typed address chosen as the destination instead of a peer. */
    val manual: ManualTarget? = null,
    /** What is waiting to be sent. Either half of a send may come first. */
    val payload: List<PayloadItem> = emptyList(),
    /** The sends this session has started, oldest first. */
    val transfers: List<TransferUi> = emptyList(),
    /** What has landed in the receive folder, including hidden text receipts. */
    val received: List<ReceivedFile> = emptyList(),
    /**
     * Where each received file was also copied, by [ReceivedFile.storedAs]:
     * the folder it went to, or the folder that refused it. A file with no
     * entry had nowhere to go on this phone; text is never copied.
     */
    val copies: Map<String, CopyNote> = emptyMap(),
    /** The chosen receive folder's own name, or null for Flit's folders. */
    val receiveTreeName: String? = null,
    /** A row removed for undo; the disk delete waits until the snackbar goes. */
    val removed: ReceivedFile? = null,
    /** A transfer offered right now, waiting for an answer. */
    val offer: OfferEvent? = null,
    /**
     * The arrival whose consent was given, drawn until Done. Kept separately
     * from [offer] because the question closes the moment it is answered, and
     * the sheet still has to show what the answer set in motion.
     */
    val accepted: AcceptedOffer? = null,
    /** Accept every offer without asking. Persisted. */
    val autoAccept: Boolean = false,
    /** Fingerprints accepted on their own. Persisted. */
    val trusted: List<String> = emptyList(),
    /**
     * The name each trusted device had when it was trusted, keyed by
     * lowercase fingerprint. Persisted: a trusted phone that is not on the
     * network right now should still read as a phone, not as "Trusted device".
     */
    val trustedNames: Map<String, String> = emptyMap(),
    /** A browser share the person could read out to another computer. */
    val share: ShareInfo? = null,
    /** A share is being opened; the picker's files are still being copied. */
    val sharing: Boolean = false,
    val error: String? = null,
    /** One sentence to show once, then clear. */
    val notice: String? = null,
    val refreshing: Boolean = false,
    /** A manual subnet scan is running, which is what the look-again spinner means. */
    val looking: Boolean = false,
    /**
     * A folder is being counted or copied, and this is what to say meanwhile.
     * The tray shows it instead of its action row, so nothing looks idle while
     * the disk is busy.
     */
    val preparing: String? = null,
    /**
     * Bumped when another app hands Flit a share. The screen watches it and
     * comes back to Send, which is where the staged payload is.
     */
    val openSendAt: Int = 0,
    /**
     * Bumped when a notification is tapped. The screen watches it and comes
     * back to Received, which is where the file it named is.
     */
    val openReceivedAt: Int = 0,
    /**
     * Whether the system has already been asked about notifications. Asked
     * once, from the Received list, and never again after a no.
     */
    val noticesAsked: Boolean = false,
    /** Flit's own palette by default, or the wallpaper's on Android 12+ if chosen. */
    val design: String = Design.DEFAULT,
    /** Whether this install has no name yet, so the first-run screen owns the app. */
    val needsName: Boolean = false,
    /** What the first-run field holds: a generated name, or one being typed. */
    val nameDraft: String = "",
    /** Whether a first name is being saved and the receiver is starting. */
    val naming: Boolean = false,
    /** What stopped the first name, said under the field. */
    val nameError: String? = null,
    /** Follow the phone's mode, or overrule it. */
    val theme: String = ThemeMode.SYSTEM,
    /** Whether the person asked for less movement than the system already has. */
    val reduceMotion: Boolean = false,
    /** Whether a transfer may tap back. */
    val haptics: Boolean = true,
    /** Whether Send asks once more before the engine is told to start. */
    val confirmSend: Boolean = false,
    /** Whether the device last sent to comes back ticked next time. */
    val rememberDevice: Boolean = false,
    /** Whether the screen stays awake while a transfer runs. */
    val keepAwake: Boolean = false,
    /** Whether a finished transfer posts a notice. */
    val notifyTransfers: Boolean = true,
    /** Whether launch asks the release page for a newer build. */
    val checkUpdates: Boolean = true,
    /** The fingerprint of the device last sent to, when remembering is on. */
    val lastDevice: String? = null,
    /** The Wi-Fi interface the engine is listening on, when there is one. */
    val interfaceName: String? = null,
    /** Whether the multicast lock is held, which is what hearing peers needs. */
    val multicastHeld: Boolean = false,
    /**
     * The last failure, kept after [error] clears so the Network screen can
     * still say what went wrong while everything is working again.
     */
    val lastError: String? = null,
    /** The send waiting behind the confirmation sheet, if one is up. */
    val pendingSend: PendingSend? = null,
    /** The update path's shared state: the chip, the sheet and Settings. */
    val update: UpdateUi = UpdateUi.Idle,
    /**
     * Not now, for this session. The next launch checks again; Settings still
     * shows the release that was found.
     */
    val updateDismissed: Boolean = false,
)

/**
 * What the update path is doing.
 *
 * The states are the grammar of one sentence: quiet, asking, current, found,
 * moving, ready, failed. Nothing here decides what the UI draws; the chip and
 * the sheet read the same value, so they can never tell two stories.
 */
sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object Newest : UpdateUi
    data class Found(val release: AndroidRelease) : UpdateUi
    data class Downloading(val downloaded: Long, val total: Long?) : UpdateUi
    data class Ready(val path: String, val release: AndroidRelease) : UpdateUi
    data class Failed(val reason: String) : UpdateUi
}

/** What the confirmation sheet says about the send it is holding. */
data class PendingSend(
    val items: Int,
    val files: Int,
    val bytes: Long,
    val targets: List<String>,
)

/** The state fields that are really a settings row, copied in one place. */
private fun HomeState.withSettings(settings: Settings): HomeState = copy(
    design = settings.design,
    theme = settings.theme,
    reduceMotion = settings.reduceMotion,
    haptics = settings.haptics,
    confirmSend = settings.confirmSend,
    rememberDevice = settings.rememberDevice,
    keepAwake = settings.keepAwake,
    notifyTransfers = settings.notifyTransfers,
    checkUpdates = settings.checkUpdates,
    lastDevice = settings.lastDevice,
)

/** One read of the engine, plus the two network facts the panel asks for. */
private data class EngineRead(
    val device: DeviceInfo,
    val peers: List<PeerInfo>,
    val share: ShareInfo?,
    val interfaceName: String?,
    val multicastHeld: Boolean,
)

/** A destination the person typed: an address and the key it must prove. */
data class ManualTarget(
    val addr: String,
    val fingerprint: String,
)

/**
 * What an accepted offer needs after the question is gone.
 *
 * The transfer lane carries the bytes, but it may not have started yet, and the
 * sheet has to say who is sending and what is coming while it waits.
 */
data class AcceptedOffer(
    val id: ULong,
    val alias: String,
    val first: String,
    val items: Int,
    val files: Int,
    val texts: Int,
    val bytes: Long,
)

/**
 * One thing waiting to be sent.
 *
 * Files are held as the `content://` URI they were picked from; nothing is
 * copied until a send actually starts. A typed message has no URI: its text is
 * the payload, and `name` is the label the wire still carries for it while a
 * new receiver keeps it as first-class text.
 */
data class PayloadItem(
    /** Stable across recompositions, so a row's remove button knows its row. */
    val id: Long,
    val uri: Uri,
    val name: String,
    /** Null when the provider will not say how big the file is. */
    val bytes: Long?,
    /** How many files this row is, so a folder is honest about what it costs. */
    val files: Int = 1,
    val isDir: Boolean = false,
    /** Set when this row is typed rather than picked. */
    val text: String? = null,
    /**
     * Where a folder was already copied. Set only for [isDir]; a picked file is
     * copied when the send starts, so it has no path yet.
     */
    val outbox: String? = null,
)

/** One send or receive, flattened for the row that draws it. */
data class TransferUi(
    val id: ULong,
    val label: String,
    val sent: Long,
    val total: Long,
    val filesDone: Int,
    val files: Int,
    /** `send` or `receive`. A lane is drawn from the same shape either way. */
    val direction: String = "send",
    /** `preparing`, `waiting`, `streaming` or `finishing`. */
    val phase: String = "preparing",
    /** Smoothed bytes per second, zero until the engine has two samples. */
    val rate: Long = 0,
    val finished: Boolean = false,
    val cancelled: Boolean = false,
    /** Why it failed, or which files were refused. */
    val problem: String? = null,
) {
    /** No more events will arrive for this transfer. */
    val done: Boolean get() = finished || cancelled || problem != null

    /** 0f..1f; 0f while the total is not known yet. */
    val fraction: Float
        get() = when {
            total <= 0L -> 0f
            sent >= total -> 1f
            else -> (sent.toDouble() / total.toDouble()).toFloat()
        }
}

/**
 * Owns the engine for as long as the screen exists.
 *
 * The engine is a Rust object: it holds a socket, a discovery listener and a
 * runtime. Nothing in this class talks to the protocol; it starts the object,
 * asks it who is nearby, and stops it when the process is done with it.
 */
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val _state = MutableStateFlow(HomeState())
    val state: StateFlow<HomeState> = _state.asStateFlow()

    private var engine: MobileEngine? = null
    private var multicast: WifiManager.MulticastLock? = null
    private var poller: Job? = null
    /** Uptime of the last subnet scan, so automatic looks stay rare. */
    private var lastLookAt = 0L
    /**
     * Bumped whenever a share is written from outside the poller. A poll that
     * started before the change carries the old number, so its answer cannot
     * erase a share that opened while it was in flight.
     */
    private var shareEpoch = 0
    /** Runs out the undo window; cancelled by undo, commits the disk delete. */
    private var deleteJob: Job? = null
    private var starting = false
    /** Whether the remembered device has already come back ticked this run. */
    private var rememberedApplied = false
    /** Hands out payload row ids; a row is removed by id, never by index. */
    private val payloadIds = AtomicLong()
    /**
     * How to start a lane again, by the lane it produced.
     *
     * The tray is emptied the moment the engine accepts a send, so a stall that
     * arrives forty-five seconds later has nothing left to read. The plan keeps
     * the same outbox paths and the same device, which is enough for the
     * receiver to adopt its open session and resume from the last byte it
     * committed.
     */
    private val retries = ConcurrentHashMap<ULong, () -> ULong>()
    /** The folder being counted or copied, so it can be stopped. */
    private var staging: Job? = null
    /** The directory that job is filling, so cancelling deletes only its own. */
    private var stagingDir: File? = null
    /** Preferences and the consent policy, read from the two files on disk. */
    private val store = Store(app)
    /** The destination the last receive was written to, and where it went. */
    private var writer: DestinationWriter? = null
    private var writerKey: String? = null
    /**
     * Whether the screen is on. A notification is for the moments the person is
     * somewhere else; an arrival they are already watching needs no toast.
     */
    @Volatile
    private var visible = false
    /**
     * The names already accounted for in the receive folder. Null until the
     * first read: what is in the folder at start is history, not news, and
     * announcing twenty old files on launch is the kind of first impression an
     * app never recovers from.
     */
    private var seenReceived: Set<String>? = null
    /** Whether this run has already spent its one launch check. */
    private var launchCheckDone = false
    /** The release a failed download belongs to, so Retry fetches the same one. */
    private var failedRelease: AndroidRelease? = null

    init {
        // A send that was in flight when the process died left its copies
        // behind. They are worthless without the tray that named them.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                File(getApplication<Application>().cacheDir, "outbox").deleteRecursively()
            }
        }
        start()
    }

    /**
     * Start receiving and announcing, once.
     *
     * A fresh install has no name file yet, so the first-run screen owns the
     * app until [begin] accepts one. Every other install goes straight in.
     */
    fun start() {
        if (starting || engine != null) return
        val app = getApplication<Application>()
        if (!File(app.filesDir, "name").exists()) {
            askForName()
            return
        }
        launchEngine(firstName = null)
    }

    /** The first-run screen's answer: save the name, then start with it. */
    fun begin(name: String) {
        if (starting || engine != null) return
        val cleaned = name.trim().split(Regex("\\s+")).joinToString(" ")
        if (cleaned.isEmpty() || cleaned.length > MAX_NAME_CHARS) {
            _state.update { it.copy(nameError = "Use a name with 1 to 32 characters.") }
            return
        }
        _state.update { it.copy(naming = true, nameError = null) }
        launchEngine(firstName = cleaned)
    }

    fun setNameDraft(name: String) {
        _state.update { it.copy(nameDraft = name, nameError = null) }
    }

    /** Ask the core for another two-word name; it writes nothing. */
    fun shuffleName() {
        viewModelScope.launch {
            val draft = withContext(Dispatchers.IO) {
                runCatching { randomName() }.getOrNull()
            }
            if (draft != null) {
                _state.update { it.copy(nameDraft = draft, nameError = null) }
            }
        }
    }

    /**
     * Open the first-run screen with a name already in the field. The file
     * check happens before this is called, so there is no flash of the
     * receiver under a screen that is about to take over.
     */
    private fun askForName() {
        if (_state.value.needsName) return
        _state.update { it.copy(needsName = true, naming = false, nameError = null) }
        viewModelScope.launch {
            val draft = withContext(Dispatchers.IO) {
                runCatching { randomName() }.getOrDefault("")
            }
            if (draft.isNotEmpty()) {
                _state.update {
                    if (it.nameDraft.isEmpty()) it.copy(nameDraft = draft) else it
                }
            }
        }
    }

    private fun launchEngine(firstName: String?) {
        if (starting || engine != null) return
        starting = true

        viewModelScope.launch {
            val app = getApplication<Application>()
            // Read the saved policy before the engine binds: the receiver
            // announces the moment it starts, and an offer must be answered by
            // the policy already in hand, not by one pushed a second later.
            val policy = withContext(Dispatchers.IO) { store.policy() }
            val autoAccept = policy.autoAccept
            val trusted = policy.trusted
            val trustedNames = policy.names
            val settings = withContext(Dispatchers.IO) { store.settings() }
            // The palette is about the screen, not the engine: it is applied
            // even if the engine fails to start, so the app never opens in a
            // look the person did not choose.
            _state.update { it.withSettings(settings) }
            // One silent check per launch, after the saved answer is known.
            // It runs on its own coroutine, so the receiver never waits for
            // GitHub to answer before it starts hearing the network.
            if (!launchCheckDone) {
                launchCheckDone = true
                if (settings.checkUpdates) checkForUpdates()
            }
            val started = withContext(Dispatchers.IO) {
                runCatching {
                    // Multicast is filtered by the Wi-Fi stack unless a lock is
                    // held: without it the phone announces itself but never
                    // hears anyone, which looks like a broken app.
                    multicast = acquireMulticast(app)
                    MobileEngine.start(
                        app.filesDir.absolutePath,
                        autoAccept,
                        trusted,
                        firstName,
                    )
                }
            }

            // The flag is cleared before either branch runs: a failure that
            // left it set would make the Retry button a no-op, which is worse
            // than the failure itself.
            starting = false

            started.onSuccess { open ->
                engine = open
                _state.update {
                    it.withSettings(settings).copy(
                        error = null,
                        autoAccept = autoAccept,
                        trusted = trusted,
                        trustedNames = trustedNames,
                        receiveTreeName = settings.receiveTreeName,
                        noticesAsked = settings.noticesAsked,
                        needsName = false,
                        naming = false,
                        nameError = null,
                    )
                }
                // The channels exist before the first offer can need one.
                Notices.channels(app)
                listen(open)
                listenOffers(open)
                poll()
                refreshReceived()
                // If multicast is filtered here, a launch would otherwise sit
                // on an empty peer list forever. One scan after the screen
                // settles is the fallback; lookAround throttles and checks
                // that this is a Wi-Fi or Ethernet link first.
                viewModelScope.launch {
                    delay(START_LOOK_DELAY_MS)
                    if (_state.value.peers.isEmpty()) lookAround()
                }
            }.onFailure { err ->
                val message = describe(err)
                _state.update {
                    if (firstName != null) {
                        // The first-run screen stays up with the reason; the
                        // name is already saved, so Try again only retries the
                        // receiver.
                        it.copy(naming = false, nameError = message)
                    } else {
                        it.copy(error = message, lastError = message)
                    }
                }
            }
        }
    }

    /** Read the engine once and publish it. Also called on a timer. */
    fun refresh() {
        val open = engine ?: return
        if (_state.value.refreshing) return
        _state.update { it.copy(refreshing = true) }
        val epoch = shareEpoch

        viewModelScope.launch {
            // The share rides along: a share that timed out, or whose browser
            // closed the page, must stop being an address on this screen in the
            // same breath as the peer list. The two network facts come along
            // too: the panel that shows them refreshes with the same read.
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    val manager = getApplication<Application>()
                        .getSystemService(ConnectivityManager::class.java)
                    val network = manager?.activeNetwork
                    val link = if (manager != null && network != null) {
                        runCatching { manager.getLinkProperties(network) }.getOrNull()
                    } else {
                        null
                    }
                    EngineRead(
                        device = open.device(),
                        peers = open.peers(),
                        share = open.share(),
                        interfaceName = link?.interfaceName,
                        multicastHeld = multicast?.isHeld == true,
                    )
                }
            }
            read.onSuccess { seen ->
                _state.update {
                    it.copy(
                        device = seen.device,
                        peers = seen.peers,
                        // A share opened while this read was in flight is
                        // newer than what the read saw; only the poller that
                        // started after it may report on it.
                        share = if (epoch == shareEpoch) seen.share else it.share,
                        interfaceName = seen.interfaceName,
                        multicastHeld = seen.multicastHeld,
                        error = null,
                        refreshing = false,
                    )
                }
                // The last device comes back ticked once, when it appears.
                // An untick during this run stays unticked: the screen is the
                // person's, and a poll must not undo their answer.
                val now = _state.value
                val remembered = now.lastDevice
                if (!rememberedApplied && now.rememberDevice && now.selected.isEmpty() &&
                    remembered != null
                ) {
                    val match = seen.peers.firstOrNull {
                        it.fingerprint.equals(remembered, ignoreCase = true)
                    }
                    if (match != null) {
                        rememberedApplied = true
                        _state.update { it.copy(selected = listOf(match.deviceId)) }
                    }
                }
            }.onFailure { err ->
                val message = describe(err)
                _state.update {
                    it.copy(error = message, lastError = message, refreshing = false)
                }
            }
        }
    }

    /** Read the engine and the receive folder once: what the header offers. */
    fun refreshAll() {
        refresh()
        refreshReceived()
    }

    /**
     * Look for devices the fast path could not hear.
     *
     * Multicast is the engine's fast path, and on a network that filters it
     * the peer table stays empty forever. The scan dials the local subnet once
     * and asks each address who it is, so "Look again" finally looks. Automatic
     * calls are throttled; a tap goes through unless a scan is already running.
     */
    fun lookAround(force: Boolean = false) {
        val open = engine ?: return
        if (_state.value.looking) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastLookAt < LOOK_GAP_MS) return
        if (!onLocalNetwork()) {
            if (force) {
                _state.update {
                    it.copy(notice = "Looking around needs Wi-Fi. Send to an address instead.")
                }
            }
            return
        }
        lastLookAt = now
        _state.update { it.copy(looking = true) }
        viewModelScope.launch {
            val found = withContext(Dispatchers.IO) { runCatching { open.lookAround() } }
            found.onSuccess { peers ->
                _state.update { it.copy(peers = peers, looking = false) }
            }.onFailure { err ->
                _state.update { it.copy(looking = false, notice = describe(err)) }
            }
        }
    }

    /** Whether Wi-Fi or Ethernet is up: the only links worth scanning for peers. */
    private fun onLocalNetwork(): Boolean {
        val manager = getApplication<Application>()
            .getSystemService(ConnectivityManager::class.java) ?: return false
        fun carriesLan(capabilities: NetworkCapabilities?): Boolean =
            capabilities != null && (
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
                )
        if (carriesLan(manager.getNetworkCapabilities(manager.activeNetwork))) return true
        // A VPN owns the active network; the Wi-Fi underneath is still there.
        return manager.allNetworks.any { carriesLan(manager.getNetworkCapabilities(it)) }
    }

    private fun poll() {
        poller?.cancel()
        poller = viewModelScope.launch {
            while (isActive) {
                refresh()
                // A file can land while the screen is open — an incoming send
                // has no event of its own — so the ledger rides along.
                refreshReceived()
                delay(POLL_MS)
            }
        }
    }

    /**
     * Attach the one listener this engine will have.
     *
     * Events arrive on a Rust thread. `MutableStateFlow.update` is safe there,
     * so nothing is posted back to the main loop just to store a number; the
     * receive folder is re-read when one of this phone's own sends ends, and
     * again whenever the screen comes back, because an incoming send has no
     * event of its own.
     */
    private fun listen(open: MobileEngine) {
        val app = getApplication<Application>()

        open.watch(object : TransferListener {
            override fun onEvent(event: TransferEvent) {
                // The row is cheap to update here; the receive folder is read
                // once, when a send ends, because that is when it changes.
                val landed = if (event.kind == "finished") {
                    runCatching { open.received() }.getOrDefault(emptyList())
                } else {
                    null
                }

                // A successful lane has nothing to try again, and a cancelled
                // one was stopped on purpose.
                if (event.kind == "finished" || event.kind == "cancelled") {
                    retries.remove(event.id)
                }

                _state.update { current ->
                    current.copy(
                        transfers = merge(current.transfers, event),
                        // A row waiting out its undo window is still on disk,
                        // so a fresh read must not put it back in front of the
                        // person as if it had never been removed.
                        received = landed?.filterNot {
                            it.storedAs == current.removed?.storedAs
                        } ?: current.received,
                        // A receive that stopped is no longer something the
                        // sheet can show as progress. Closing it leaves the
                        // failed lane, which names what happened.
                        accepted = if (event.kind == "failed" &&
                            current.accepted?.id == event.id
                        ) {
                            null
                        } else {
                            current.accepted
                        },
                    )
                }

                // A send that finished while the app was out of sight gets the
                // same one line a receive gets. A receive is announced by its
                // folder below, so only the send side speaks here; with the
                // screen in front the lane already said it.
                if (event.kind == "finished" && event.direction == "send" && !visible) {
                    val files = event.files.toInt()
                    Notices.sent(
                        app,
                        files,
                        failed = files - event.filesDone.toInt(),
                        enabled = _state.value.notifyTransfers,
                    )
                }

                // The tray is empty and every send has settled: nothing reads
                // the outbox any more, so the copies go. A failed send keeps
                // its tray, and therefore its files, for the retry.
                if (event.kind == "finished" || event.kind == "cancelled" ||
                    event.kind == "failed"
                ) {
                    // A failed send keeps its copies so Retry can read them;
                    // every other settled batch has nothing left to offer.
                    val settled = _state.value.let {
                        it.payload.isEmpty() && it.transfers.isNotEmpty() &&
                            it.transfers.all { lane -> lane.done } &&
                            it.transfers.none { lane ->
                                lane.direction == "send" &&
                                    lane.problem != null && !lane.finished
                            }
                    }
                    if (settled) {
                        runCatching { File(app.cacheDir, "outbox").deleteRecursively() }
                    }
                }

                when (event.kind) {
                    "started" -> TransferService.started(
                        app,
                        event.label,
                        receiving = event.direction == "receive",
                    )
                    "progress" -> TransferService.progress(
                        app,
                        event.sent.toLong(),
                        event.bytes.toLong(),
                    )
                }

                // A receive and a send can be on the wire together. The
                // foreground notification belongs to the process, not to one
                // transfer, so it only goes when nothing is still moving.
                if (event.kind == "finished" || event.kind == "failed" ||
                    event.kind == "cancelled"
                ) {
                    val active = _state.value.transfers.any { lane -> !lane.done }
                    if (!active) TransferService.finished(app)
                }
            }
        })
    }

    /**
     * Attach the offer listener: who is asking, and when the question closes.
     *
     * A second subscription, separate from [listen], because progress ticks and
     * consent questions are different things: one is drawn, the other is
     * answered. The engine closes an unanswered offer itself, so this listener
     * only has to take the sheet down.
     */
    private fun listenOffers(open: MobileEngine) {
        val app = getApplication<Application>()
        open.watchOffers(object : OfferListener {
            override fun onOffer(offer: OfferEvent) {
                _state.update { it.copy(offer = offer) }
                // A question the person can already see needs no toast, and a
                // toast on top of a sheet is two ways to answer one question.
                if (!visible) {
                    Notices.offer(
                        app,
                        offer.alias,
                        files = offer.items.count { it.kind != "text" },
                        texts = offer.items.count { it.kind == "text" },
                    )
                }
            }

            override fun onOfferClosed(id: ULong, outcome: String) {
                _state.update { current ->
                    if (current.offer?.id == id) {
                        current.copy(offer = null)
                    } else if (current.accepted?.id == id && outcome != "accepted") {
                        // The sender withdrew, or the engine refused the
                        // answer: the sheet has nothing left to show.
                        current.copy(accepted = null)
                    } else {
                        current
                    }
                }
                // The question is gone, so the notification that asked it goes
                // too: a tap on it would now land on nothing.
                Notices.clearOffer(app)
                if (outcome == "timed_out") {
                    _state.update { it.copy(notice = "That offer timed out.") }
                }
            }
        })
    }

    /** Turn one event into the next value of the lane it belongs to. */
    private fun merge(current: List<TransferUi>, event: TransferEvent): List<TransferUi> {
        val index = current.indexOfFirst { it.id == event.id }
        val base = if (index >= 0) {
            current[index]
        } else {
            TransferUi(
                id = event.id,
                label = event.label,
                sent = 0,
                total = 0,
                filesDone = 0,
                files = 0,
                direction = event.direction.ifEmpty { "send" },
                phase = event.phase.ifEmpty { "preparing" },
            )
        }

        // A receive and a send share one row. The direction is taken from the
        // events that carry it; failed and cancelled arrive without one, so
        // they keep the lane pointed the way it already was instead of turning
        // an arrival into a send halfway through.
        val directed = event.kind == "started" || event.kind == "progress" ||
            (event.kind == "finished" && event.direction == "receive")
        val direction = if (directed && event.direction.isNotEmpty()) {
            event.direction
        } else {
            base.direction
        }

        val next = when (event.kind) {
            "started" -> base.copy(
                label = event.label.ifEmpty { base.label },
                total = event.bytes.toLong(),
                files = event.files.toInt(),
                direction = direction,
                phase = event.phase.ifEmpty { base.phase },
            )
            "progress" -> base.copy(
                sent = event.sent.toLong(),
                total = event.bytes.toLong(),
                filesDone = event.filesDone.toInt(),
                files = if (event.files.toInt() > 0) event.files.toInt() else base.files,
                direction = direction,
                phase = event.phase.ifEmpty { base.phase },
                rate = event.rateBps.toLong(),
                // Bytes are moving again: the failure belonged to the attempt
                // that stopped, and a resumed transfer must not keep wearing
                // it while its bar fills.
                problem = null,
                finished = false,
                cancelled = false,
            )
            "finished" -> base.copy(
                sent = event.sent.toLong(),
                total = if (event.bytes.toLong() > 0) event.bytes.toLong() else base.total,
                filesDone = event.filesDone.toInt(),
                files = event.files.toInt(),
                direction = direction,
                phase = if (direction == "receive") "finishing" else base.phase,
                rate = 0,
                finished = true,
                problem = event.detail.ifEmpty { null },
            )
            "failed" -> base.copy(
                problem = event.detail.ifEmpty { "The transfer stopped." },
                rate = 0,
            )
            "cancelled" -> base.copy(cancelled = true, rate = 0)
            else -> base
        }

        return if (index >= 0) {
            current.toMutableList().also { it[index] = next }
        } else {
            current + next
        }
    }

    /**
     * Tick or untick a device. Ticking never opens a picker: the payload is
     * chosen in the tray, so a tap here is one half of a decision and not a
     * dead end when the picker is cancelled.
     */
    fun toggle(deviceId: String) {
        val current = _state.value
        val ticking = deviceId !in current.selected
        _state.update {
            it.copy(
                selected = if (deviceId in it.selected) {
                    it.selected - deviceId
                } else {
                    it.selected + deviceId
                },
                manual = null,
                pendingSend = null,
            )
        }
        // Ticking a device is the answer "remember the last device" writes
        // down; unticking is an answer too, and it must not be overruled by
        // the next poll.
        rememberedApplied = true
        if (ticking && current.rememberDevice) {
            current.peers.firstOrNull { it.deviceId == deviceId }?.let { peer ->
                rememberLastDevice(peer.fingerprint)
            }
        }
    }

    /** Use a typed address instead of discovered devices. */
    fun useAddress(addr: String, fingerprint: String) {
        rememberedApplied = true
        _state.update {
            it.copy(
                selected = emptyList(),
                manual = ManualTarget(addr, fingerprint),
                pendingSend = null,
            )
        }
    }

    /**
     * Another app handed Flit a share.
     *
     * The payload is already staged; this only brings the screen back to Send,
     * which is where the tray is, so the share lands in front of the person
     * instead of behind whichever destination they were reading.
     */
    fun openSend() {
        _state.update { it.copy(openSendAt = it.openSendAt + 1) }
    }

    /** A notification was tapped and it named the receive list. */
    fun openReceived() {
        _state.update { it.copy(openReceivedAt = it.openReceivedAt + 1) }
    }

    /**
     * A notification was tapped.
     *
     * The activity has already come forward; this only puts the screen where
     * the toast pointed. A question that closed while the toast sat in the
     * shade is the one case worth a sentence, because the tap would otherwise
     * do nothing at all.
     */
    fun openFromNotification(target: String) {
        when (target) {
            Notices.TARGET_RECEIVED -> openReceived()
            Notices.TARGET_SENT -> openSend()
            Notices.TARGET_OFFER ->
                if (_state.value.offer == null) {
                    _state.update { it.copy(notice = "That transfer already closed.") }
                }
        }
    }

    /** Whether the screen is on, so arrivals know whether to speak. */
    fun setVisible(on: Boolean) {
        visible = on
    }

    /**
     * The system was asked about notifications, and the answer is in.
     *
     * Written down whatever it was: a card that comes back after a no is a card
     * that nags, and Android will not ask twice anyway.
     */
    fun markNoticesAsked() {
        if (_state.value.noticesAsked) return
        _state.update { it.copy(noticesAsked = true) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                store.saveSettings(store.settings().copy(noticesAsked = true))
            }
        }
    }

    /** One sentence on screen, then gone. */
    fun say(text: String) {
        _state.update { it.copy(notice = text) }
    }

    /**
     * Choose how the app is painted.
     *
     * The state changes first so the screen repaints on this frame; the file
     * follows, and a failed write only means the choice does not outlive the
     * process, which is not worth taking the setting back for.
     */
    fun setDesign(design: String) {
        val next = if (design == Design.MATERIAL_YOU) Design.MATERIAL_YOU else Design.DEFAULT
        if (_state.value.design == next) return
        _state.update { it.copy(design = next) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { store.saveSettings(store.settings().copy(design = next)) }
            }
        }
    }

    /** Follow the phone's mode, or overrule it. */
    fun setTheme(mode: String) {
        val next = when (mode) {
            ThemeMode.LIGHT, ThemeMode.DARK -> mode
            else -> ThemeMode.SYSTEM
        }
        if (_state.value.theme == next) return
        _state.update { it.copy(theme = next) }
        saveSettings { it.copy(theme = next) }
    }

    /** Turn the springs and fades down below what the system already has. */
    fun setReduceMotion(enabled: Boolean) {
        if (_state.value.reduceMotion == enabled) return
        _state.update { it.copy(reduceMotion = enabled) }
        saveSettings { it.copy(reduceMotion = enabled) }
    }

    /** Whether a transfer may tap back. */
    fun setHaptics(enabled: Boolean) {
        if (_state.value.haptics == enabled) return
        _state.update { it.copy(haptics = enabled) }
        saveSettings { it.copy(haptics = enabled) }
    }

    /** Whether Send asks once more before the engine is told to start. */
    fun setConfirmSend(enabled: Boolean) {
        if (_state.value.confirmSend == enabled) return
        _state.update { it.copy(confirmSend = enabled, pendingSend = null) }
        saveSettings { it.copy(confirmSend = enabled) }
    }

    /** Whether the device last sent to comes back ticked next time. */
    fun setRememberDevice(enabled: Boolean) {
        if (_state.value.rememberDevice == enabled) return
        rememberedApplied = !enabled
        _state.update { it.copy(rememberDevice = enabled) }
        saveSettings { it.copy(rememberDevice = enabled) }
    }

    /** Whether the screen stays awake while a transfer runs. */
    fun setKeepAwake(enabled: Boolean) {
        if (_state.value.keepAwake == enabled) return
        _state.update { it.copy(keepAwake = enabled) }
        saveSettings { it.copy(keepAwake = enabled) }
    }

    /** Whether a finished transfer posts a notice. */
    fun setNotifyTransfers(enabled: Boolean) {
        if (_state.value.notifyTransfers == enabled) return
        _state.update { it.copy(notifyTransfers = enabled) }
        saveSettings { it.copy(notifyTransfers = enabled) }
    }

    /** Whether launch asks the release page for a newer build. */
    fun setCheckUpdates(enabled: Boolean) {
        if (_state.value.checkUpdates == enabled) return
        _state.update { it.copy(checkUpdates = enabled) }
        saveSettings { it.copy(checkUpdates = enabled) }
    }

    // ---------------------------------------------------------------- update --

    /**
     * Ask the release manifest for a newer build.
     *
     * A launch check is silent in both directions: a network that is down or a
     * manifest that will not parse leaves the app on [UpdateUi.Idle], because a
     * failed background check is not news. A check the person asked for is the
     * other way round: it clears Not now, reports the failure in the sheet, and
     * says "up to date" when that is the answer.
     */
    fun checkForUpdates(userAsked: Boolean = false) {
        val current = _state.value.update
        if (current is UpdateUi.Checking || current is UpdateUi.Downloading) return
        val code = currentVersionCode()
        if (code <= 0L) {
            if (userAsked) say("This build's version could not be read.")
            return
        }
        if (userAsked) failedRelease = null
        _state.update {
            it.copy(
                update = UpdateUi.Checking,
                updateDismissed = if (userAsked) false else it.updateDismissed,
            )
        }

        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching { UpdateCheck.check(code) }
            }
            outcome.onSuccess { release ->
                if (release == null) {
                    _state.update { it.copy(update = UpdateUi.Newest) }
                    if (userAsked) say("Flit is up to date.")
                } else {
                    failedRelease = null
                    _state.update {
                        it.copy(update = UpdateUi.Found(release), updateDismissed = false)
                    }
                }
            }.onFailure { err ->
                if (userAsked) {
                    failedRelease = null
                    _state.update { it.copy(update = UpdateUi.Failed(updateReason(err))) }
                } else {
                    _state.update { it.copy(update = UpdateUi.Idle) }
                }
            }
        }
    }

    /** Fetch the found release, verify it, and hand it to the installer. */
    fun downloadUpdate() {
        val release = (_state.value.update as? UpdateUi.Found)?.release
            ?: failedRelease
            ?: return
        failedRelease = release
        val app = getApplication<Application>()
        _state.update { it.copy(update = UpdateUi.Downloading(0L, release.size)) }

        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    UpdateCheck.download(
                        release = release,
                        dir = File(app.cacheDir, "updates"),
                    ) { done, total ->
                        _state.update {
                            it.copy(
                                update = UpdateUi.Downloading(
                                    done,
                                    total ?: release.size,
                                ),
                            )
                        }
                    }
                }
            }
            outcome.onSuccess { file ->
                _state.update {
                    it.copy(update = UpdateUi.Ready(file.absolutePath, release))
                }
                // Download and install is one button, so the verified file goes
                // straight to Android. If the permission is missing, the allow
                // screen opens and the sheet stays on Ready for the next tap.
                installUpdate()
            }.onFailure { err ->
                _state.update { it.copy(update = UpdateUi.Failed(updateReason(err))) }
            }
        }
    }

    /** Try the same step again, whichever one failed. */
    fun retryUpdate() {
        val release = failedRelease
        if (release != null) {
            _state.update { it.copy(update = UpdateUi.Found(release)) }
            downloadUpdate()
        } else {
            checkForUpdates(userAsked = true)
        }
    }

    /** Hide the chip for this session; the next launch asks again. */
    fun dismissUpdate() {
        _state.update { it.copy(updateDismissed = true) }
    }

    /**
     * Hand the verified file to the system installer.
     *
     * Android checks the signing key itself, so a tampered APK cannot replace
     * Flit even if it reached this line. The provider URI points at the final
     * name only: a `.part` file is never handed out.
     */
    fun installUpdate() {
        val ready = _state.value.update as? UpdateUi.Ready ?: return
        val app = getApplication<Application>()
        if (!canInstallPackages()) {
            openInstallSettings()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(
                sharedUri(app, File(ready.path)),
                "application/vnd.android.package-archive",
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
            .onSuccess {
                // The installer owns the file now. A return to Flit must not
                // launch the same update a second time.
                _state.update { it.copy(update = UpdateUi.Idle, updateDismissed = true) }
            }
            .onFailure {
                _state.update {
                    it.copy(update = UpdateUi.Failed("The installer could not be opened."))
                }
            }
    }

    /**
     * Android's per-app "install unknown apps" screen.
     *
     * The first install from a sideloaded app always passes through this
     * switch. It is Android's gate, not Flit's, and the sheet says so before
     * the button is pressed.
     */
    fun openInstallSettings() {
        val app = getApplication<Application>()
        val intent = Intent(
            android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:" + app.packageName),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(intent) }
            .onFailure {
                _state.update {
                    it.copy(
                        update = UpdateUi.Failed(
                            "Android's install settings could not be opened.",
                        ),
                    )
                }
            }
    }

    private fun canInstallPackages(): Boolean = runCatching {
        getApplication<Application>().packageManager.canRequestPackageInstalls()
    }.getOrDefault(false)

    private fun currentVersionCode(): Long = runCatching {
        val app = getApplication<Application>()
        PackageInfoCompat.getLongVersionCode(
            app.packageManager.getPackageInfo(app.packageName, 0),
        )
    }.getOrDefault(0L)

    private fun updateReason(err: Throwable): String =
        (err as? UpdateProblem)?.message
            ?: "The update could not be reached, so nothing was changed."

    /**
     * Write down the device last sent to, or forget it.
     *
     * The fingerprint is the identity; the name is only a label and can change
     * between two sends.
     */
    fun rememberLastDevice(fingerprint: String?) {
        val next = fingerprint?.trim()?.ifEmpty { null }
        if (_state.value.lastDevice == next) return
        _state.update { it.copy(lastDevice = next) }
        saveSettings { it.copy(lastDevice = next) }
    }

    /** The one shape every preference write takes: state first, then the file. */
    private fun saveSettings(edit: (Settings) -> Settings) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { store.saveSettings(store.settings().let(edit)) }
            }
        }
    }

    /** Forget the destination, whichever kind it was. */
    fun clearTarget() {
        _state.update { it.copy(selected = emptyList(), manual = null, pendingSend = null) }
    }

    /**
     * Stage picked documents as the payload.
     *
     * Only the name and size are read here; the bytes are copied when a send
     * starts, so backing out of the tray leaves nothing behind.
     */
    fun addPayload(uris: List<Uri>) {
        if (uris.isEmpty()) return
        val resolver = getApplication<Application>().contentResolver

        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        var name = "file"
                        var bytes: Long? = null
                        resolver.query(
                            uri,
                            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                            null,
                            null,
                            null,
                        )?.use { cursor ->
                            if (cursor.moveToFirst()) {
                                val nameAt = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                if (nameAt >= 0 && !cursor.isNull(nameAt)) {
                                    name = cursor.getString(nameAt) ?: name
                                }
                                val sizeAt = cursor.getColumnIndex(OpenableColumns.SIZE)
                                if (sizeAt >= 0 && !cursor.isNull(sizeAt)) {
                                    bytes = cursor.getLong(sizeAt)
                                }
                            }
                        }
                        PayloadItem(payloadIds.incrementAndGet(), uri, name, bytes)
                    }.getOrNull()
                }
            }

            _state.update { current ->
                val known = current.payload.map { it.uri }.toSet()
                current.copy(payload = current.payload + items.filter { it.uri !in known })
            }
        }
    }

    /**
     * Stage a typed message. The tray holds one: a second replaces the first,
     * because two would both carry the same offered label and one would be
     * renamed for no reason a person could explain. The offered name stays
     * `message.txt` on the wire for older receivers; new ones keep it as text.
     */
    fun addText(text: String, name: String = "message.txt") {
        if (text.isBlank()) return
        val bytes = text.toByteArray(Charsets.UTF_8).size.toLong()
        val item = PayloadItem(
            id = payloadIds.incrementAndGet(),
            uri = Uri.EMPTY,
            name = name,
            bytes = bytes,
            text = text,
        )
        _state.update { current ->
            current.copy(payload = current.payload.filterNot { it.text != null } + item)
        }
    }

    /**
     * Stage a folder picked as a SAF tree.
     *
     * The tree is counted first and copied second, so the cap is stated rather
     * than discovered halfway through. The copy lands in the cache under a
     * name no other row can take, and is deleted when the row goes, when the
     * tray is cleared, and when a send of it succeeds.
     */
    fun addFolder(tree: Uri) {
        val app = getApplication<Application>()
        if (_state.value.payload.any { it.uri == tree }) {
            _state.update { it.copy(notice = "That folder is already in the tray.") }
            return
        }
        val id = payloadIds.incrementAndGet()
        val container = File(outboxDir(app), "stage-$id")

        staging?.cancel()
        stagingDir = container
        staging = viewModelScope.launch {
            _state.update { it.copy(preparing = "Reading that folder…") }

            val staged = withContext(Dispatchers.IO) {
                runCatching {
                    FolderStaging.stage(
                        context = app,
                        tree = tree,
                        container = container,
                        active = { isActive },
                    ) { files, bytes ->
                        _state.update {
                            it.copy(
                                preparing = "Preparing $files files · " +
                                    Formatter.formatShortFileSize(app, bytes),
                            )
                        }
                    }
                }
            }

            val folder = staged.getOrNull()
            if (folder == null) {
                val failure = staged.exceptionOrNull()
                withContext(Dispatchers.IO) { container.deleteRecursively() }
                stagingDir = null
                if (failure is CancellationException) {
                    // The person cancelled; that is not an error to report.
                    _state.update { it.copy(preparing = null) }
                } else {
                    _state.update {
                        it.copy(
                            preparing = null,
                            notice = failure?.let(::describe) ?: "That folder could not be read.",
                        )
                    }
                }
                return@launch
            }

            if (_state.value.payload.any { it.uri == tree }) {
                // The tray gained this tree while it was being copied; the
                // later copy is the duplicate, so it is the one that goes.
                withContext(Dispatchers.IO) { container.deleteRecursively() }
                stagingDir = null
                _state.update { it.copy(preparing = null) }
                return@launch
            }

            val item = PayloadItem(
                id = id,
                uri = tree,
                name = folder.name,
                bytes = folder.bytes,
                files = folder.files,
                isDir = true,
                outbox = folder.root.absolutePath,
            )
            _state.update { current ->
                current.copy(payload = current.payload + item, preparing = null)
            }
            stagingDir = null
        }
    }

    /**
     * Stop the folder that is being counted or copied.
     *
     * The job is cancelled and the partial copy goes with it, so a person who
     * changed their mind is not left holding two gigabytes of cache. Only the
     * in-flight directory is deleted: a folder already in the tray is not the
     * one being cancelled.
     */
    fun cancelFolder() {
        val partial = stagingDir
        staging?.cancel()
        staging = null
        stagingDir = null
        _state.update { it.copy(preparing = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { partial?.deleteRecursively() }
        }
    }

    fun removePayload(id: Long) {
        val gone = _state.value.payload.firstOrNull { it.id == id } ?: return
        _state.update { current ->
            current.copy(
                payload = current.payload.filterNot { it.id == id },
                pendingSend = null,
            )
        }
        // The staged folder is the only payload with bytes on disk; deleting a
        // 2 GB tree belongs on a worker, not in the frame that drew the tap.
        gone.outbox?.let { path ->
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { File(path).deleteRecursively() }
            }
        }
    }

    /**
     * Empty the tray and the cache copy with it.
     *
     * A folder is the one payload that costs disk before a send starts, so
     * clearing the tray has to reach the filesystem; leaving it to the next
     * start would mean a phone quietly holding two gigabytes it never sent.
     */
    fun clearPayload() {
        // A staging job would keep writing into the directory this deletes.
        staging?.cancel()
        staging = null
        stagingDir = null
        _state.update { it.copy(payload = emptyList(), preparing = null, pendingSend = null) }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                File(getApplication<Application>().cacheDir, "outbox").deleteRecursively()
            }
        }
    }

    /**
     * Send everything in the tray to every ticked device.
     *
     * The payload and the destination are judged here, before anything is
     * copied, so a tap with nothing to send says so instead of starting work.
     * When the person asked to be sure, this only raises the sheet and the
     * engine hears nothing until [confirmSend].
     */
    fun send() {
        if (engine == null) return
        val current = _state.value
        val payload = current.payload
        if (payload.isEmpty()) {
            _state.update { it.copy(notice = "Choose something to send.") }
            return
        }
        val manual = current.manual
        val targets = current.selected.filter { id ->
            current.peers.any { it.deviceId == id }
        }
        if (manual == null && targets.isEmpty()) {
            _state.update { it.copy(notice = "Choose a device first.") }
            return
        }

        // The cache is the system's to clear under pressure. A folder whose
        // copy went away should say so here, not fail inside the engine with a
        // path nobody can read.
        val gone = payload.firstOrNull { it.outbox != null && !File(it.outbox).exists() }
        if (gone != null) {
            _state.update {
                it.copy(
                    payload = it.payload.filterNot { item -> item.id == gone.id },
                    notice = "The copy of ${gone.name} went away. Add it again.",
                )
            }
            return
        }

        // A sheet that is already up owns the send; a second tap under it must
        // not start a parallel batch the person never confirmed.
        if (current.pendingSend != null) return
        if (current.confirmSend) {
            _state.update {
                it.copy(
                    pendingSend = PendingSend(
                        items = payload.size,
                        files = payload.sumOf { item -> item.files },
                        bytes = payload.sumOf { item -> item.bytes ?: 0L },
                        targets = targets.map { id ->
                            current.peers.firstOrNull { peer -> peer.deviceId == id }?.alias
                                ?: id
                        } + listOfNotNull(manual?.addr),
                    ),
                )
            }
            return
        }
        performSend()
    }

    /** The sheet was answered yes: the send may start now. */
    fun confirmSend() {
        if (_state.value.pendingSend == null) return
        _state.update { it.copy(pendingSend = null) }
        performSend()
    }

    /** The sheet was put away without an answer. Nothing starts. */
    fun cancelPendingSend() {
        if (_state.value.pendingSend == null) return
        _state.update { it.copy(pendingSend = null) }
    }

    /**
     * The body of a send, once the gate has opened.
     *
     * Each destination is its own session and its own [runCatching], so one
     * device that packed up does not take the others down with it. File bytes
     * are copied into the cache once, before the fan-out; text travels in the
     * manifest and needs no copy.
     */
    private fun performSend() {
        val open = engine ?: return
        val current = _state.value
        val payload = current.payload
        if (payload.isEmpty()) return
        val manual = current.manual
        val targets = current.selected.filter { id ->
            current.peers.any { it.deviceId == id }
        }
        if (manual == null && targets.isEmpty()) return

        // A new send starts a clean set of lanes; finished ones have been read.
        _state.update { it.copy(transfers = it.transfers.filterNot { lane -> lane.done }) }

        viewModelScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                runCatching {
                    val paths = preparePaths(payload)
                    paths to payload.firstOrNull { it.text != null }
                }
            }
            val preparedValue = prepared.getOrNull()
            if (preparedValue == null) {
                _state.update { it.copy(notice = describe(prepared.exceptionOrNull()!!)) }
                return@launch
            }
            val (paths, message) = preparedValue
            if (paths.isEmpty() && message == null) {
                _state.update { it.copy(notice = "No file could be read.") }
                return@launch
            }

            val failures = withContext(Dispatchers.IO) {
                val failed = mutableListOf<Pair<String, String>>()
                suspend fun to(alias: String, run: suspend () -> Unit) {
                    runCatching { run() }.onFailure { failed += alias to describe(it) }
                }

                for (id in targets) {
                    val alias = current.peers.firstOrNull { it.deviceId == id }?.alias ?: id
                    to(alias) {
                        if (paths.isNotEmpty()) {
                            val lane = open.sendFiles(id, paths)
                            retries[lane] = { open.sendFiles(id, paths) }
                        }
                        if (message != null) {
                            val text = message.text.orEmpty()
                            val lane = open.sendText(id, text, message.name)
                            retries[lane] = { open.sendText(id, text, message.name) }
                        }
                    }
                }
                if (manual != null) {
                    to(manual.addr) {
                        if (paths.isNotEmpty()) {
                            val lane =
                                open.sendFilesTo(manual.addr, manual.fingerprint, paths)
                            retries[lane] = {
                                open.sendFilesTo(manual.addr, manual.fingerprint, paths)
                            }
                        }
                        if (message != null) {
                            val text = message.text.orEmpty()
                            val lane = open.sendTextTo(
                                manual.addr,
                                manual.fingerprint,
                                text,
                                message.name,
                            )
                            retries[lane] = {
                                open.sendTextTo(
                                    manual.addr,
                                    manual.fingerprint,
                                    text,
                                    message.name,
                                )
                            }
                        }
                    }
                }
                failed
            }

            val total = targets.size + if (manual != null) 1 else 0
            when {
                failures.isEmpty() -> _state.update { it.copy(payload = emptyList()) }
                failures.size == total -> _state.update {
                    it.copy(
                        notice = if (total == 1) {
                            failures[0].second
                        } else {
                            "Nothing left the phone. ${failures[0].first}: ${failures[0].second}"
                        },
                    )
                }
                // The tray keeps its payload when a device refused: the ones
                // that went already landed, and re-sending would leave copies.
                else -> _state.update {
                    it.copy(
                        notice = "Sent to ${total - failures.size} of $total. " +
                            "${failures[0].first}: ${failures[0].second}",
                    )
                }
            }
        }
    }

    /** Stop one lane the screen is showing. */
    fun cancelSend(id: ULong) {
        val open = engine ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { open.cancel(id) } }
        }
    }

    /**
     * Start a failed send again, in the slot it failed in.
     *
     * The receiver keeps an open session and its partial bytes when a sender
     * stalls, so the same plan adopts that session and continues from the
     * offset the receiver reports. A new lane replaces the failed one as soon
     * as the engine accepts it.
     */
    fun retry(id: ULong) {
        if (engine == null) return
        val plan = retries[id]
        if (plan == null) {
            _state.update {
                it.copy(notice = "That send cannot be tried again. Add the files again.")
            }
            return
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { plan() } }
            result.onSuccess { next ->
                retries[next] = plan
                _state.update { current ->
                    current.copy(
                        transfers = current.transfers.filterNot { lane -> lane.id == id },
                    )
                }
            }.onFailure { err ->
                _state.update { it.copy(notice = describe(err)) }
            }
        }
    }

    /** A finished lane has been read; clear every lane that is done. */
    fun dismissTransfer() {
        _state.update { current ->
            current.copy(transfers = current.transfers.filterNot { it.done })
        }
        // A plan for a lane that is no longer on screen cannot be used again.
        val current = _state.value
        retries.keys.retainAll(current.transfers.map { it.id }.toSet())
        // Dismissing a failure gives up on it, so the copies behind it are no
        // longer needed. A send still running is reading them, so they stay
        // until that one settles.
        val sending = current.transfers.any { lane ->
            lane.direction == "send" && !lane.done
        }
        if (!sending) {
            runCatching {
                File(getApplication<Application>().cacheDir, "outbox").deleteRecursively()
            }
        }
    }

    /**
     * Offer the files behind `uris` to a browser on this Wi-Fi.
     *
     * The phone serves; the other computer only reads, and installs nothing.
     * The files are copied into the cache exactly as a send's are, because a
     * picked file is a `content://` URI the engine cannot open.
     */
    fun shareToBrowser(uris: List<Uri>) {
        val open = engine ?: return
        if (_state.value.sharing) return
        _state.update { it.copy(sharing = true) }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val paths = copyOutbox(uris)
                    if (paths.isEmpty()) error("No file could be read.")
                    open.openShare(paths)
                }
            }

            result.onSuccess { info ->
                shareEpoch++
                _state.update { it.copy(share = info, sharing = false) }
            }.onFailure { err ->
                _state.update { it.copy(sharing = false, notice = describe(err)) }
            }
        }
    }

    /** Stop the browser share. The address stops answering at once. */
    fun stopShare() {
        val open = engine ?: return
        shareEpoch++
        _state.update { it.copy(share = null) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) { runCatching { open.closeShare() } }
        }
    }

    /**
     * Where a send's copies live while it is in flight.
     *
     * One directory, so clearing the tray is one delete and a process that dies
     * mid-send leaves nothing that cannot be swept on the next start.
     */
    private fun outboxDir(app: Application): File =
        File(app.cacheDir, "outbox").apply { if (!exists()) mkdirs() }

    /**
     * Turn the tray into the paths the engine reads.
     *
     * A staged folder already has its copy; a picked file is copied here, once,
     * however many devices are ticked. Text is not a path at all.
     */
    private fun preparePaths(payload: List<PayloadItem>): List<String> {
        val outbox = outboxDir(getApplication())
        return payload.mapNotNull { item ->
            when {
                item.text != null -> null
                item.outbox != null -> item.outbox
                else -> copyIn(outbox, item.uri)?.absolutePath
            }
        }
    }

    /** Copy picked `content://` documents into the cache and name them. */
    private fun copyOutbox(uris: List<Uri>): List<String> {
        val outbox = outboxDir(getApplication())
        return uris.mapNotNull { copyIn(outbox, it) }.map { it.absolutePath }
    }

    /**
     * Answer the offer on screen.
     *
     * `accepted` is the list of item ids that may be saved; empty declines the
     * whole transfer. `remember` trusts the sender's fingerprint, which only
     * works when it presented a certificate: a name is never remembered.
     */
    fun answerOffer(accepted: List<String>, remember: Boolean) {
        val open = engine ?: return
        val offer = _state.value.offer ?: return
        val fingerprint = offer.fingerprint
        val trusting = remember && accepted.isNotEmpty() && fingerprint.isNotEmpty()
        val accepting = accepted.isNotEmpty()
        // The question becomes the arrival in the same frame. The engine is
        // told on the next turn of the coroutine, but the person should see
        // their answer acted on before the round trip finishes.
        _state.update { current ->
            if (current.offer?.id == offer.id) {
                current.copy(
                    offer = null,
                    accepted = if (accepting) {
                        val firstItem = offer.items.firstOrNull()
                        val texts = offer.items.count { it.kind == "text" }
                        AcceptedOffer(
                            id = offer.id,
                            alias = offer.alias,
                            first = if (firstItem?.kind == "text") {
                                "Text"
                            } else {
                                firstItem?.name.orEmpty()
                            },
                            items = offer.items.size,
                            files = offer.items.size - texts,
                            texts = texts,
                            bytes = offer.bytes.toLong(),
                        )
                    } else {
                        null
                    },
                )
            } else {
                current
            }
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val answered = open.answerOffer(offer.id, accepted, trusting)
                    val granted = answered && trusting
                    if (!granted) {
                        Triple(answered, null, _state.value.trustedNames)
                    } else {
                        // The name is written only alongside the trust it
                        // labels, and only once the engine says the answer
                        // landed: a tap that arrived too late must not leave a
                        // name behind for a device that was never trusted.
                        val name = offer.alias.trim()
                        val names = if (name.isEmpty()) {
                            _state.value.trustedNames
                        } else {
                            _state.value.trustedNames + (fingerprint.lowercase() to name)
                        }
                        val trusted = open.trustedDevices()
                        savePolicy(_state.value.autoAccept, trusted, names)
                        Triple(answered, trusted, names)
                    }
                }
            }

            result.onSuccess { (answered, trusted, names) ->
                when {
                    !answered -> _state.update {
                        it.copy(accepted = null, notice = "That offer already closed.")
                    }
                    trusted != null -> _state.update {
                        it.copy(trusted = trusted, trustedNames = names)
                    }
                }
            }.onFailure { err ->
                _state.update { it.copy(accepted = null, notice = describe(err)) }
            }
        }
    }

    /**
     * Close the accepted sheet once the arrival is done.
     *
     * The lane and the sheet were the same transfer seen twice, so the lane
     * goes with the sheet: its history row is already in the list on disk.
     */
    fun doneReceiving() {
        val id = _state.value.accepted?.id ?: return
        _state.update {
            it.copy(
                accepted = null,
                transfers = it.transfers.filterNot { lane -> lane.id == id },
            )
        }
    }

    /** Accept every offer without asking, or stop doing that. Persisted. */
    fun setAutoAccept(enabled: Boolean) {
        val open = engine
        val trusted = _state.value.trusted
        val names = _state.value.trustedNames
        _state.update { it.copy(autoAccept = enabled) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    open?.setAutoAccept(enabled, trusted)
                    savePolicy(enabled, trusted, names)
                }
            }
        }
    }

    /** Stop accepting a device on its own. The next transfer asks again. */
    fun forgetTrusted(fingerprint: String) {
        val open = engine
        val autoAccept = _state.value.autoAccept
        val trusted = _state.value.trusted.filterNot { it == fingerprint }
        val names = _state.value.trustedNames - fingerprint.lowercase()
        _state.update { it.copy(trusted = trusted, trustedNames = names) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    open?.setAutoAccept(autoAccept, trusted)
                    savePolicy(autoAccept, trusted, names)
                }
            }
        }
    }

    /**
     * Forget every pinned key at once, keeping this phone's own identity.
     *
     * The consent model is per key, so emptying the list is not a bigger
     * promise than forgetting one: every device simply has to be trusted again
     * on its next offer. The auto-accept policy stays exactly where the person
     * put it, so an auto-accept phone will still take the next stranger
     * without a question; the confirm says so before this runs.
     */
    fun forgetAllTrusted() {
        val open = engine
        val autoAccept = _state.value.autoAccept
        _state.update { it.copy(trusted = emptyList(), trustedNames = emptyMap()) }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    open?.setAutoAccept(autoAccept, emptyList())
                    savePolicy(autoAccept, emptyList(), emptyMap())
                }
            }
        }
    }

    /**
     * Clear the sends this session remembers, and nothing that arrived.
     *
     * A lane that is still moving is not history yet, so it stays until it
     * settles; the received ledger lives in `received` and is untouched. The
     * outbox copies behind finished lanes go only when no send is reading them.
     */
    fun clearSentHistory() {
        _state.update { current ->
            current.copy(
                transfers = current.transfers.filterNot { lane ->
                    lane.direction == "send" && lane.done
                },
            )
        }
        val current = _state.value
        retries.keys.retainAll(current.transfers.map { it.id }.toSet())
        val sending = current.transfers.any { lane ->
            lane.direction == "send" && !lane.done
        }
        if (!sending) {
            runCatching {
                File(getApplication<Application>().cacheDir, "outbox").deleteRecursively()
            }
        }
    }

    /**
     * Write the policy the engine is now enforcing.
     *
     * The device records are the store's, not the engine's: the engine knows
     * only the keys it will accept, while the phone also remembers the name a
     * key had and (from a later version) whether it was pinned. A key the
     * engine reports that the store has never met is added, because a trust
     * that exists must not be dropped for want of a record.
     */
    private fun savePolicy(
        autoAccept: Boolean,
        trusted: List<String>,
        names: Map<String, String>,
    ) {
        val current = store.policy()
        val keys = trusted.map { it.lowercase() }.toSet()
        val devices = current.devices.map { record ->
            record.copy(
                trusted = keys.contains(record.fingerprint.lowercase()),
                alias = names[record.fingerprint.lowercase()] ?: record.alias,
            )
        }.toMutableList()
        for (key in trusted) {
            if (devices.none { it.fingerprint.equals(key, ignoreCase = true) }) {
                devices += DeviceRecord(
                    fingerprint = key,
                    alias = names[key.lowercase()].orEmpty(),
                    trusted = true,
                )
            }
        }
        store.savePolicy(Policy(autoAccept = autoAccept, devices = devices))
    }

    /**
     * Copy what has landed into the chosen folder, and say where each row went.
     *
     * The engine writes into Flit's own folder and nothing else: that copy is
     * the ledger, and it is what Open and Delete act on. A destination is a
     * second copy, so a folder that was revoked or unmounted leaves every row
     * intact and only the sentence beside it changes.
     */
    fun refreshReceived() {
        val open = engine ?: return
        val app = getApplication<Application>()
        viewModelScope.launch {
            val files = withContext(Dispatchers.IO) {
                runCatching { open.received() }.getOrDefault(emptyList())
            }
            val settings = withContext(Dispatchers.IO) { store.settings() }
            val notes = withContext(Dispatchers.IO) {
                writerFor(settings).writeAll(files)
            }
            // The engine has no event for a receive on this side of the FFI,
            // so the folder itself is the signal: stored paths that were not
            // here on the last read are the ones that just landed.
            val seen = seenReceived
            seenReceived = files.map { it.storedAs }.toSet()
            if (seen != null) {
                val fresh = files.filterNot { it.storedAs in seen }
                // The person is looking at the list; a toast about a row that
                // just appeared in front of them is noise.
                if (fresh.isNotEmpty() && !visible) {
                    val arrivedFiles = fresh.filterNot { it.isText }
                    val arrivedTexts = fresh.count { it.isText }
                    // The folder is named only when every file actually reached
                    // it: a copy that was refused is still a received file, but
                    // it is not in the folder the toast would claim. Text is
                    // never copied out, so it does not affect the file folder.
                    val folder = if (arrivedFiles.isNotEmpty() &&
                        arrivedFiles.all { notes[it.storedAs]?.ok == true }
                    ) {
                        notes[arrivedFiles.first().storedAs]?.folder
                            ?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                    Notices.saved(
                        app,
                        files = arrivedFiles.size,
                        texts = arrivedTexts,
                        folder = folder,
                        enabled = _state.value.notifyTransfers,
                    )
                }
            }
            // A row the person removed stays removed even when the folder is
            // re-read before the delete commits: it is still on disk.
            _state.update { current ->
                current.copy(
                    received = files.filterNot {
                        it.storedAs == current.removed?.storedAs
                    },
                    copies = notes,
                    receiveTreeName = settings.receiveTreeName,
                )
            }
        }
    }

    /** The writer for this destination, rebuilt only when the folder changes. */
    private fun writerFor(settings: Settings): DestinationWriter {
        val key = settings.receiveTree.orEmpty() + "|" + settings.receiveTreeName.orEmpty()
        val existing = writer
        if (existing != null && writerKey == key) return existing
        val made = DestinationWriter(
            getApplication<Application>(),
            settings.receiveTree?.let(Uri::parse),
            settings.receiveTreeName,
        )
        writer = made
        writerKey = key
        return made
    }

    /**
     * Explicit Save from the media viewer.
     *
     * Files normally copy out as they arrive; this asks the same writer again
     * (retrying a failed destination), and on older phones without the public
     * MediaStore collections falls back to Flit's own Downloads folder. The
     * outcome is always spoken as a notice, never silently swallowed.
     */
    fun saveReceived(file: ReceivedFile) {
        if (file.folder || file.isText) return
        viewModelScope.launch {
            val app = getApplication<Application>()
            val settings = withContext(Dispatchers.IO) { store.settings() }
            val note = withContext(Dispatchers.IO) {
                writerFor(settings).writeAll(listOf(file))[file.storedAs]
            }
            if (note != null) {
                _state.update { it.copy(copies = it.copies + (file.storedAs to note)) }
                say(if (note.ok) "Saved to ${note.folder}" else "Could not save to ${note.folder}")
                return@launch
            }
            val saved = withContext(Dispatchers.IO) { saveReceivedToAppDownloads(app, file) }
            if (saved != null) {
                val made = CopyNote(saved, ok = true)
                _state.update { it.copy(copies = it.copies + (file.storedAs to made)) }
                say("Saved to $saved")
            } else {
                say("Could not save ${file.name}.")
            }
        }
    }

    /**
     * Copy everything that arrives from now on into this folder.
     *
     * The grant is persisted so the folder survives a restart; a tree that
     * will not take the grant is refused outright, because a destination that
     * disappears on the next launch is worse than none.
     */
    fun chooseReceiveTree(tree: Uri) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            val name = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.takePersistableUriPermission(
                        tree,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                    DocumentFile.fromTreeUri(app, tree)?.name?.takeIf { it.isNotBlank() }
                }.getOrNull()
            }
            if (name == null) {
                _state.update { it.copy(notice = "That folder could not be opened.") }
                return@launch
            }
            withContext(Dispatchers.IO) {
                // The folder is the only thing this changes; everything else in
                // settings, including whether Android has been asked about
                // notifications, is carried over.
                store.saveSettings(
                    store.settings().copy(receiveTree = tree.toString(), receiveTreeName = name),
                )
            }
            writer = null
            writerKey = null
            _state.update { it.copy(receiveTreeName = name) }
            refreshReceived()
        }
    }

    /** Stop copying out, without touching anything already copied. */
    fun forgetReceiveTree() {
        viewModelScope.launch {
            val tree = withContext(Dispatchers.IO) { store.settings().receiveTree }
                ?: return@launch
            withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.releasePersistableUriPermission(
                        Uri.parse(tree),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                    )
                }
                store.saveSettings(
                    store.settings().copy(receiveTree = null, receiveTreeName = null),
                )
            }
            writer = null
            writerKey = null
            _state.update { it.copy(receiveTreeName = null) }
            refreshReceived()
        }
    }

    /**
     * Take a row out of the ledger now; the disk delete happens only when the
     * undo window closes. A second delete commits the first one immediately,
     * because only one snack can be pending.
     */
    fun removeReceived(file: ReceivedFile) {
        commitPendingDelete()
        _state.update {
            it.copy(
                removed = file,
                received = it.received.filterNot { row -> row.storedAs == file.storedAs },
            )
        }
        deleteJob = viewModelScope.launch {
            delay(UNDO_MS)
            commitPendingDelete()
        }
    }

    /** The undo tap: nothing was deleted, put the row back where it was. */
    fun undoRemoveReceived() {
        deleteJob?.cancel()
        deleteJob = null
        _state.update { it.copy(removed = null) }
        refreshReceived()
    }

    /** Delete the pending row for real, off the main thread. */
    private fun commitPendingDelete() {
        val file = _state.value.removed ?: return
        deleteJob?.cancel()
        deleteJob = null
        _state.update {
            it.copy(
                removed = null,
                received = it.received.filterNot { row -> row.storedAs == file.storedAs },
            )
        }
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                deleteReceived(getApplication(), file.storedAs)
            }
        }
    }

    /** Copy one picked document into the cache under a usable name. */
    private fun copyIn(dir: File, uri: Uri): File? = runCatching {
        val resolver = getApplication<Application>().contentResolver
        val raw = resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        val safe = (raw ?: "file")
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .take(120)
            .ifBlank { "file" }

        var target = File(dir, safe)
        var index = 2
        while (target.exists()) {
            target = File(dir, "$index-$safe")
            index += 1
        }

        resolver.openInputStream(uri)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null

        target
    }.getOrNull()

    override fun onCleared() {
        poller?.cancel()
        // The engine is about to abort anything in flight, so the foreground
        // service has nothing left to justify it.
        TransferService.finished(getApplication())
        // A row still waiting out its undo window deletes for real now: the
        // snackbar it belonged to dies with the screen.
        _state.value.removed?.let { pending ->
            runCatching { deleteReceived(getApplication(), pending.storedAs) }
        }
        val open = engine
        engine = null
        if (open != null) {
            // stop() closes the socket; destroy() frees the Rust object. Both on
            // a worker thread: the receiver joins its tasks on the way out.
            kotlin.concurrent.thread(name = "flit-stop") {
                runCatching { open.stop() }
                runCatching { open.destroy() }
            }
        }
        multicast?.let { lock ->
            runCatching { if (lock.isHeld) lock.release() }
        }
        multicast = null
        super.onCleared()
    }

    /**
     * Save a new name, then open a fresh receiver.
     *
     * The announce carries the name the engine started with, so a rename only
     * reaches the other screen after a restart. Doing it here keeps that rule
     * out of the UI, which just calls this and closes its dialog.
     */
    fun rename(name: String) {
        val open = engine ?: return
        engine = null
        poller?.cancel()
        TransferService.finished(getApplication())

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { open.rename(name) }
                    .also {
                        runCatching { open.stop() }
                        runCatching { open.destroy() }
                    }
            }

            result.onSuccess { saved ->
                _state.update { it.copy(notice = "This phone is now $saved.") }
            }.onFailure { err ->
                _state.update { it.copy(notice = describe(err)) }
            }
            start()
        }
    }

    /**
     * Throw this phone's identity away and become a stranger.
     *
     * A key is the whole of who this phone is, so a new key is the only honest
     * way to undo a fingerprint that should never have been trusted. The
     * engine is stopped first, because deleting a key under a running receiver
     * leaves it announcing an identity that no longer exists on disk.
     */
    fun resetIdentity() {
        val open = engine ?: return
        engine = null
        starting = false
        poller?.cancel()
        TransferService.finished(getApplication())
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                runCatching { open.stop() }
                runCatching { open.destroy() }
                runCatching { store.savePolicy(Policy()) }
                runCatching {
                    File(getApplication<Application>().filesDir, "identity.key").delete()
                }
            }
            _state.update {
                it.copy(
                    trusted = emptyList(),
                    trustedNames = emptyMap(),
                    autoAccept = false,
                    pendingSend = null,
                    notice = "This phone has a new identity. " +
                        "Every other device will meet a stranger.",
                )
            }
            start()
        }
    }

    /** The screen showed the notice; do not show it again. */
    fun clearNotice() {
        _state.update { it.copy(notice = null) }
    }

    private fun acquireMulticast(context: Context): WifiManager.MulticastLock? = try {
        @Suppress("DEPRECATION")
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wifi?.createMulticastLock("flit-discovery")?.apply {
            setReferenceCounted(false)
            acquire()
        }
    } catch (err: SecurityException) {
        // Without CHANGE_WIFI_MULTICAST_STATE the phone still sends; it just
        // will not hear the other side. The screen says so through the empty
        // state rather than crashing here.
        null
    }

    /**
     * One readable sentence out of whatever the FFI threw.
     *
     * UniFFI's generated `message` for a field-carrying variant is
     * `message=<text>`, which is a debug rendering, not a sentence.
     */
    private fun describe(err: Throwable): String {
        val raw = err.message.orEmpty()
        // A library that is missing a symbol is not a network fault and not
        // something Retry can fix: the APK carries an engine built by another
        // revision. JNA's own sentence ("Error looking up function
        // 'uniffi_flit_mobile_…'") is true, and useless to the person holding
        // the phone, so it is replaced rather than shown.
        val mismatched = err is UnsatisfiedLinkError ||
            err is NoClassDefFoundError ||
            raw.contains("looking up function", ignoreCase = true) ||
            raw.contains("dlopen failed", ignoreCase = true) ||
            raw.contains("cannot locate symbol", ignoreCase = true)
        if (mismatched) {
            return "This copy of Flit was packed with an engine from another " +
                "build, so the receiver cannot start. Install Flit again from the " +
                "released file — nothing on this phone is lost."
        }
        return raw
            .removePrefix("message=")
            .takeIf { it.isNotBlank() }
            ?: "The receiver stopped answering."
    }

    private companion object {
        /** Discovery announces every second; two seconds keeps the list fresh. */
        const val POLL_MS = 2_000L

        /** How long after the receiver starts before one automatic scan. */
        const val START_LOOK_DELAY_MS = 4_000L

        /** Automatic scans are rare; a scan is a burst of dials, not a poll. */
        const val LOOK_GAP_MS = 12_000L

        /** How long the undo offer stays on screen before the delete commits. */
        const val UNDO_MS = 5_000L
    }
}
