package dev.flit.android

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.content.IntentCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.flit.android.ui.FlitHaptics
import dev.flit.android.ui.FlitTheme

/**
 * One activity, one screen. The engine lives in [HomeViewModel], which is why
 * rotating the phone does not tear down the receiver and re-announce as a new
 * peer for two seconds.
 */
class MainActivity : ComponentActivity() {
    /** Held by the activity, not the composition, so [onResume] can reach it. */
    private val home: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // The window draws behind the status and navigation bars; the screen
        // pads itself with the safe area instead of guessing the heights.
        enableEdgeToEdge()

        // Both channels exist before anything can need one.
        Notices.channels(this)

        setContent {
            // The palette is a preference, so it is read before the theme
            // rather than inside it: changing the setting has to repaint the
            // same composition, not restart it.
            val state by home.state.collectAsStateWithLifecycle()

            // Haptics are a preference the helpers cannot reach themselves:
            // the object is written here each composition, before any gesture
            // in the frame below can tick.
            SideEffect {
                FlitHaptics.enabled = state.haptics
            }

            // A transfer is the one moment the screen must not fall asleep:
            // its progress is the only place the countdown lives.
            KeepAwake(
                active = state.keepAwake &&
                    (
                        state.offer != null || state.accepted != null ||
                            state.transfers.any { lane -> !lane.done }
                        ),
            )

            FlitTheme(
                design = state.design,
                mode = state.theme,
                reduceMotion = state.reduceMotion,
            ) {
                if (state.needsName) {
                    OnboardingScreen(
                        draft = state.nameDraft,
                        working = state.naming,
                        error = state.nameError,
                        onChange = home::setNameDraft,
                        onShuffle = home::shuffleName,
                        onBegin = { home.begin(state.nameDraft) },
                    )
                } else {
                    HomeScreen(
                        state = state,
                        onLookAgain = { home.lookAround(force = true) },
                        onLookAround = { home.lookAround() },
                        onRestartEngine = home::start,
                        onRename = home::rename,
                        onNoticeShown = home::clearNotice,
                        onToggle = home::toggle,
                        onAddPayload = home::addPayload,
                        onAddFolder = home::addFolder,
                        onAddText = home::addText,
                        onCancelFolder = home::cancelFolder,
                        onRemovePayload = home::removePayload,
                        onClearPayload = home::clearPayload,
                        onSend = home::send,
                        onConfirmSend = home::confirmSend,
                        onCancelPendingSend = home::cancelPendingSend,
                        onShare = home::shareToBrowser,
                        onStopShare = home::stopShare,
                        onCancelSend = home::cancelSend,
                        onRetrySend = home::retry,
                        onDismissTransfer = home::dismissTransfer,
                        onUseAddress = home::useAddress,
                        onClearTarget = home::clearTarget,
                        onRemoveReceived = home::removeReceived,
                        onUndoRemove = home::undoRemoveReceived,
                        onSaveReceived = home::saveReceived,
                        onAnswerOffer = home::answerOffer,
                        onDoneReceiving = home::doneReceiving,
                        onSetAutoAccept = home::setAutoAccept,
                        onSetDesign = home::setDesign,
                        onSetTheme = home::setTheme,
                        onSetReduceMotion = home::setReduceMotion,
                        onSetHaptics = home::setHaptics,
                        onSetConfirmSend = home::setConfirmSend,
                        onSetRememberDevice = home::setRememberDevice,
                        onSetKeepAwake = home::setKeepAwake,
                        onSetNotifyTransfers = home::setNotifyTransfers,
                        onSetCheckUpdates = home::setCheckUpdates,
                        onForgetTrusted = home::forgetTrusted,
                        onForgetAllTrusted = home::forgetAllTrusted,
                        onClearSentHistory = home::clearSentHistory,
                        onResetIdentity = home::resetIdentity,
                        onCheckUpdate = { home.checkForUpdates(userAsked = true) },
                        onDownloadUpdate = home::downloadUpdate,
                        onInstallUpdate = home::installUpdate,
                        onRetryUpdate = home::retryUpdate,
                        onDismissUpdate = home::dismissUpdate,
                        onReadUpdateNotes = { release ->
                            val opened = runCatching {
                                startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("$RELEASES/tag/v${release.version}"),
                                    ),
                                )
                            }.isSuccess
                            if (!opened) {
                                home.say("No browser is available to open the release notes.")
                            }
                        },
                        onChooseReceiveTree = home::chooseReceiveTree,
                        onForgetReceiveTree = home::forgetReceiveTree,
                        onNoticesAsked = home::markNoticesAsked,
                        onSay = home::say,
                    )
                }
            }
        }

        // The launch that carried the share is the one that is composed above.
        takeShare(intent)
        takeTarget(intent)
    }

    /**
     * Hold the screen on while a transfer is moving, and let it go after.
     *
     * The flag belongs to the window, so it survives a recomposition but must
     * not survive the activity; the dispose arm is what makes leaving the
     * screen safe.
     */
    @Composable
    private fun KeepAwake(active: Boolean) {
        DisposableEffect(active) {
            if (active) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            onDispose {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    /**
     * A second share arrives here, because the activity is `singleTask`.
     *
     * The new intent replaces the old one so [takeShare] has one source, and
     * the screen is already up, so the payload only has to be staged.
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        takeShare(intent)
        takeTarget(intent)
    }

    /**
     * A tap on one of Flit's own notifications.
     *
     * The activity is already in front by the time this runs; the extra only
     * says where inside it the toast pointed. It is removed so a relaunch of
     * the same intent does not open the list a second time.
     */
    private fun takeTarget(intent: Intent?) {
        val target = intent?.getStringExtra(Notices.EXTRA_TARGET) ?: return
        intent.removeExtra(Notices.EXTRA_TARGET)
        home.openFromNotification(target)
    }

    /** Whether the screen is on, which is what decides between a sheet and a
     * notification for the same event. */
    override fun onStart() {
        super.onStart()
        home.setVisible(true)
    }

    override fun onStop() {
        home.setVisible(false)
        super.onStop()
    }

    /**
     * Another app's share: files, or a link or a note.
     *
     * Nothing is sent from here. The files become the tray's payload and the
     * screen comes forward to Send, so the device is still chosen by a person
     * and the share cannot skip the "what am I sending" step.
     */
    private fun takeShare(intent: Intent?) {
        intent ?: return
        val action = intent.action
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return

        val single = IntentCompat.getParcelableExtra(
            intent,
            Intent.EXTRA_STREAM,
            Uri::class.java,
        )
        val streams = if (action == Intent.ACTION_SEND_MULTIPLE) {
            // Some senders put one Uri in a MULTIPLE intent; a list that is
            // empty is not the same as "this app shared no files".
            IntentCompat.getParcelableArrayListExtra(
                intent,
                Intent.EXTRA_STREAM,
                Uri::class.java,
            ).orEmpty().ifEmpty { listOfNotNull(single) }
        } else {
            listOfNotNull(single)
        }
        // A sender may put the file in ClipData instead of EXTRA_STREAM, and
        // the system copies one into the other on the way out, so both can
        // name the same file. Merge them before anything is staged.
        val clip = intent.clipData
        val clipped = if (clip == null) {
            emptyList()
        } else {
            (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
        }
        val uris = mergeShared(
            streams.map { it.toString() },
            clipped.map { it.toString() },
        ).map { Uri.parse(it) }
        // A browser can hand the text over as a Spanned, which getStringExtra
        // would quietly drop.
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()

        // The intent is spent. A rotation re-delivers the same intent, and the
        // tray must not end up with two copies of what was shared once.
        intent.action = null
        intent.removeExtra(Intent.EXTRA_STREAM)
        intent.removeExtra(Intent.EXTRA_TEXT)
        intent.clipData = null

        when {
            uris.isNotEmpty() -> {
                home.addPayload(uris)
                home.openSend()
            }
            !text.isNullOrBlank() -> {
                home.addText(text)
                home.openSend()
            }
        }
    }

    /**
     * A file can land while the screen is off or another app is in front, and
     * the engine has no event for a receive. A browser share can also run out
     * its ten minutes while the app is away. Re-reading both here is what makes
     * the list and the address match the truth when someone comes back.
     */
    override fun onResume() {
        super.onResume()
        home.refreshAll()
    }
}

/**
 * The streams one share carries, from both places a sender can put them.
 *
 * `EXTRA_STREAM` is the documented home for a shared file and `ClipData` is
 * the other one; the system copies one into the other on the way out of the
 * sending app, so the same URI can arrive twice. The sender's order is kept
 * and a file is staged once.
 */
internal fun mergeShared(first: List<String>, second: List<String>): List<String> {
    val seen = HashSet<String>(first.size + second.size)
    return (first + second).filter { it.isNotBlank() && seen.add(it) }
}

/** Where the releases live. The desktop updater reads the same page. */
private const val RELEASES = "https://github.com/rudra-th/Flit/releases"
