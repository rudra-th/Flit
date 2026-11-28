package dev.flit.android

import android.content.Context
import android.net.Uri
import android.text.format.Formatter
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** What a staged folder ended up being. */
internal data class StagedFolder(
    /** The display name of the tree, as the file manager shows it. */
    val name: String,
    val files: Int,
    val bytes: Long,
    /** The copy the engine will read, named after the tree the person chose. */
    val root: File,
)

/**
 * A folder that is too big to send from the phone.
 *
 * Raised before a byte is copied, so a refusal costs nothing but the walk that
 * counted it.
 */
internal class FolderTooBig(message: String) : Exception(message)

/**
 * Turns a SAF tree into a directory the engine can read.
 *
 * The engine takes filesystem paths, and a `content://` tree is not one, so a
 * folder has to be mirrored into the cache before it can go. That copy can be
 * expensive, which is why the tree is counted first: the cap is stated to the
 * person, not discovered halfway through a copy they did not agree to.
 *
 * The walk stops counting files at [MAX_FILES] + 1 so a pathological tree
 * cannot keep the phone busy, and the message then says "more than".
 */
internal object FolderStaging {
    /** How many files one folder send may carry. */
    const val MAX_FILES = 500

    /** How many bytes one folder send may carry: 2 GiB. */
    const val MAX_BYTES = 2L * 1024L * 1024L * 1024L

    /**
     * Count, then copy [tree] into [container].
     *
     * The copy lands in `<container>/<tree name>`, because the engine names the
     * tree it sends after the directory it is given: the receiver must see the
     * folder the sender chose, not a cache directory.
     *
     * [onCounted] runs once, after the walk and before the first byte is
     * written, so the screen can say what is about to be copied. [active] is
     * asked between files: a copy that takes a minute must be stoppable, and a
     * cancelled one leaves nothing behind.
     */
    fun stage(
        context: Context,
        tree: Uri,
        container: File,
        active: () -> Boolean = { true },
        onCounted: (files: Int, bytes: Long) -> Unit,
    ): StagedFolder {
        val root = try {
            DocumentFile.fromTreeUri(context, tree)
        } catch (err: SecurityException) {
            throw IOException("That folder is no longer shared with Flit.", err)
        } ?: throw IOException("That folder could not be read.")
        val name = root.name?.takeIf { it.isNotBlank() } ?: "Folder"

        var files = 0
        var bytes = 0L
        var more = false

        fun count(dir: DocumentFile) {
            for (child in dir.listFiles()) {
                if (more || !active()) return
                if (child.isDirectory) {
                    count(child)
                    continue
                }
                files += 1
                bytes += child.length().coerceAtLeast(0L)
                if (files > MAX_FILES) {
                    // One past the cap is all the message needs; a folder with
                    // 50,000 files should not take a minute to refuse.
                    more = true
                    return
                }
            }
        }

        try {
            count(root)
        } catch (err: SecurityException) {
            throw IOException("That folder is no longer shared with Flit.", err)
        }
        if (!active()) throw CancellationException("Staging cancelled.")

        if (files > MAX_FILES) {
            throw FolderTooBig(
                if (more) {
                    "That folder has more than $MAX_FILES files. Flit sends up to " +
                        "$MAX_FILES at a time."
                } else {
                    "That folder has $files files. Flit sends up to $MAX_FILES at a time."
                },
            )
        }
        if (bytes > MAX_BYTES) {
            throw FolderTooBig(
                "That folder is ${Formatter.formatShortFileSize(context, bytes)}. " +
                    "Flit sends up to 2 GB at a time.",
            )
        }
        if (files == 0) {
            throw IOException("That folder is empty.")
        }

        onCounted(files, bytes)

        container.deleteRecursively()
        // The tree's own name is the directory the engine will send; a provider
        // that hands back a separator in it must not escape the cache.
        val dest = File(container, safe(name))
        if (!dest.mkdirs() && !dest.isDirectory) {
            throw IOException("Flit could not make room for that folder.")
        }

        try {
            copy(context, root, dest, active)
        } catch (err: Throwable) {
            // Half a tree is worse than none: the tray would offer names whose
            // bytes are missing, so the partial copy goes before the error does.
            container.deleteRecursively()
            throw err
        }

        return StagedFolder(name = name, files = files, bytes = bytes, root = dest)
    }

    /** A directory name that cannot leave the cache or fight the filesystem. */
    private fun safe(name: String): String {
        val cleaned = name.replace('/', '_').replace('\\', '_').trim()
        return cleaned.ifEmpty { "Folder" }
    }

    private fun copy(
        context: Context,
        dir: DocumentFile,
        target: File,
        active: () -> Boolean,
    ) {
        for (child in dir.listFiles()) {
            if (!active()) throw CancellationException("Staging cancelled.")
            val childName = child.name ?: continue
            // A provider may hand back a name with a separator in it; the file
            // must still land inside the folder that was chosen.
            val safeName = childName.replace('/', '_').replace('\\', '_')
            val next = File(target, safeName)
            if (child.isDirectory) {
                next.mkdirs()
                copy(context, child, next, active)
            } else {
                val input = try {
                    context.contentResolver.openInputStream(child.uri)
                } catch (err: SecurityException) {
                    throw IOException("\"$childName\" is no longer shared with Flit.", err)
                } ?: throw IOException("\"$childName\" could not be read.")
                input.use { source ->
                    next.outputStream().use { sink -> source.copyTo(sink) }
                }
            }
        }
    }
}
