package dev.flit.android.screens

import android.content.ClipboardManager
import android.content.Context
import android.net.Uri

/**
 * What the clipboard held the one time Paste was tapped.
 *
 * The system clipboard is read on the gesture, never in the background: from
 * Android 10 on, a background read is refused anyway, and a read this app did
 * not need would be a read this app should not take.
 */
internal sealed interface ClipboardPayload {
    data class Text(val text: String) : ClipboardPayload
    data class File(val uri: Uri) : ClipboardPayload
    data object Empty : ClipboardPayload
}

/**
 * Read the primary clip once, and classify it into the two things Flit can
 * send. A clip with a content URI is a file; text is a message; anything else
 * is empty, and the screen answers with the one sentence that is true.
 */
internal fun readClipboard(context: Context): ClipboardPayload {
    val manager = runCatching {
        context.getSystemService(ClipboardManager::class.java)
    }.getOrNull() ?: return ClipboardPayload.Empty

    val clip = runCatching { manager.primaryClip }.getOrNull() ?: return ClipboardPayload.Empty
    if (clip.itemCount == 0) return ClipboardPayload.Empty

    val item = runCatching { clip.getItemAt(0) }.getOrNull() ?: return ClipboardPayload.Empty
    item.uri?.let { uri -> return ClipboardPayload.File(uri) }

    val text = runCatching { item.text?.toString() }.getOrNull()
    return if (text.isNullOrEmpty()) {
        ClipboardPayload.Empty
    } else {
        ClipboardPayload.Text(text)
    }
}
