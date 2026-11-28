package dev.flit.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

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

        setContent {
            FlitTheme {
                val state by home.state.collectAsStateWithLifecycle()

                HomeScreen(
                    state = state,
                    onRefresh = home::refreshAll,
                    onRename = home::rename,
                    onNoticeShown = home::clearNotice,
                    onToggle = home::toggle,
                    onAddPayload = home::addPayload,
                    onAddText = home::addText,
                    onRemovePayload = home::removePayload,
                    onClearPayload = home::clearPayload,
                    onSend = home::send,
                    onShare = home::shareToBrowser,
                    onStopShare = home::stopShare,
                    onCancelSend = home::cancelSend,
                    onDismissTransfer = home::dismissTransfer,
                    onUseAddress = home::useAddress,
                    onClearTarget = home::clearTarget,
                    onRemoveReceived = home::removeReceived,
                    onUndoRemove = home::undoRemoveReceived,
                    onAnswerOffer = home::answerOffer,
                    onSetAutoAccept = home::setAutoAccept,
                    onForgetTrusted = home::forgetTrusted,
                )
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
