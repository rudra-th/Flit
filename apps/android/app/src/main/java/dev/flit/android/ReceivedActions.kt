package dev.flit.android

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import dev.flit.android.ffi.ReceivedFile
import java.io.File
import org.json.JSONObject

/**
 * Everything a person can do with a file that landed on this phone: open it,
 * hand it to another app, or throw it away. Every one of these goes through
 * [FileProvider], so nothing here needs a storage permission.
 */

/** Where the engine writes what it receives, as the UI sees it. */
internal fun receivedDir(context: Context): File =
    File(context.filesDir, "received")

/** The file behind a ledger row. Names are relative paths the engine validated. */
internal fun resolveReceived(context: Context, name: String): File =
    File(receivedDir(context), name)

/**
 * The mime a viewer will accept, from the extension. Unknown extensions get
 * the generic octet stream, which is what the system's chooser needs to
 * offer "open with" instead of refusing outright.
 */
internal fun mimeFor(name: String): String {
    val extension = name.substringAfterLast('.', "").lowercase()
    if (extension.isEmpty()) return "application/octet-stream"
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
        ?: "application/octet-stream"
}

/** A uri another app is allowed to read, until it is done reading. */
internal fun sharedUri(context: Context, file: File): Uri =
    FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

/** Open a received file in whatever app handles its type. */
internal fun openReceived(context: Context, file: File) {
    val uri = sharedUri(context, file)
    val view = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, mimeFor(file.name))
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(view) }
        .onFailure {
            android.widget.Toast.makeText(
                context,
                "Nothing on this phone opens this kind of file.",
                android.widget.Toast.LENGTH_SHORT,
            ).show()
        }
}

/** Hand a received file to another app's share sheet. */
internal fun shareReceived(context: Context, file: File) {
    val uri = sharedUri(context, file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = mimeFor(file.name)
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(send, "Share " + file.name).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(chooser) }
}

/**
 * Delete from disk. Folders go wholesale; the engine writes only inside the
 * received folder, so nothing outside it can be reached this way.
 */
internal fun deleteReceived(context: Context, name: String) {
    resolveReceived(context, name).deleteRecursively()
}

/**
 * Copies a received file out of Flit, where the rest of the phone can see it.
 *
 * Two destinations. With no folder chosen, files go into the public store —
 * pictures in Pictures/Flit, videos in Movies/Flit, everything else in
 * Download/Flit — which is the folder the Files app already lists. With a
 * folder chosen, the same relative tree is recreated inside it, so a folder
 * sent as `notes/` arrives as `notes/` in the place the person picked.
 *
 * The app's own copy stays the ledger: it is what Open opens and Delete
 * deletes, and a revoked folder grant can never take it away. Each file is
 * copied once, remembered by name, size and mtime, so a refresh never leaves a
 * second copy and a restart never copies what is already there.
 *
 * Own-app writes to MediaStore need no permission on API 29+, which is the
 * floor for the public store. On older builds, and with no folder chosen, the
 * files stay in the received folder and remain openable from the ledger.
 */
internal class DestinationWriter(
    context: Context,
    /** The chosen SAF tree, or null for Flit's own folders. */
    private val tree: Uri?,
    /** What that tree calls itself, for the sentence that says where. */
    private val treeName: String?,
) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("flit-media", Context.MODE_PRIVATE)

    /** Where each already-copied file went, by name, size and mtime. */
    private val copied: MutableMap<String, String> = loadCopied()

    /**
     * One copy at a time.
     *
     * A poll, a resume and a folder change can all ask for the same files at
     * once; without this, two passes would insert the same photo twice or
     * write the same document into the tree under two names.
     */
    private val lock = Any()

    /**
     * Copy every not-yet-copied file, and say where each one now is.
     *
     * The notes cover the whole list, not only what this call wrote: a row
     * that was copied last week should still say where it went, and a row that
     * could not be copied says why. A missing note means there was nowhere to
     * copy it on this phone.
     */
    fun writeAll(files: List<ReceivedFile>): Map<String, CopyNote> {
        if (tree == null && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyMap()

        synchronized(lock) {
            val notes = mutableMapOf<String, CopyNote>()
            val dirs = mutableMapOf<String, DocumentFile>()
            var changed = false
            for (file in files) {
                if (file.folder) continue
                val key = keyOf(file)
                copied[key]?.let { label ->
                    notes[file.name] = CopyNote(label, ok = true)
                    continue
                }

                val source = resolveReceived(app, file.name)
                if (!source.isFile) continue
                val label = when {
                    tree != null -> copyToTree(file, source, dirs)
                    // RELATIVE_PATH, IS_PENDING and the Downloads collection
                    // all arrived in API 29. The early return above already
                    // keeps older phones out of here; stating it again is what
                    // makes the requirement visible to a reader and to lint.
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
                        copyToPublic(file, source)
                    else -> null
                }
                if (label == null) {
                    // The sentence has to name the folder that refused, which
                    // is the tree when one is chosen and otherwise the public
                    // collection this file was headed for.
                    notes[file.name] = CopyNote(destinationFor(file), ok = false)
                } else {
                    notes[file.name] = CopyNote(label, ok = true)
                    copied[key] = label
                    changed = true
                }
            }
            if (changed) {
                val json = JSONObject()
                copied.forEach { (key, label) -> json.put(key, label) }
                prefs.edit().putString(KEY_COPIED, json.toString()).apply()
            }
            return notes
        }
    }

    /** Where a copy would land, for the sentence that names the destination. */
    fun folder(): String = treeName?.takeIf { it.isNotBlank() } ?: "that folder"

    /** The destination this file was headed for, for a failure sentence. */
    private fun destinationFor(file: ReceivedFile): String =
        if (tree != null) folder() else publicFolderFor(file.name)

    /** Recreate the file's relative path under the chosen tree and copy it. */
    private fun copyToTree(
        file: ReceivedFile,
        source: File,
        dirs: MutableMap<String, DocumentFile>,
    ): String? = runCatching {
        val root = DocumentFile.fromTreeUri(app, tree!!) ?: return null
        val parts = file.name.split('/').filter { it.isNotEmpty() }
        if (parts.isEmpty()) return null

        val dir = treeDir(root, parts.dropLast(1), dirs) ?: return null
        val leaf = parts.last()
        val existing = dir.findFile(leaf)?.takeIf { it.isFile }
        // The same name and the same size is the same file: the copy made
        // before a restart, not a reason to write it again.
        if (existing != null && existing.length() == file.bytes.toLong()) {
            return folder()
        }
        val created = existing == null
        val target = existing ?: dir.createFile(mimeFor(leaf), leaf) ?: return null

        // "wt" truncates; some providers only accept "w". A file that is
        // already there keeps its name rather than becoming "name (1).ext".
        val out = runCatching { app.contentResolver.openOutputStream(target.uri, "wt") }
            .getOrNull()
            ?: runCatching { app.contentResolver.openOutputStream(target.uri, "w") }.getOrNull()
        if (out == null) {
            // A file created but never written is an empty file in someone's
            // folder: take it back out rather than leave a lie there.
            if (created) target.delete()
            return null
        }
        runCatching {
            out.use { stream -> source.inputStream().use { it.copyTo(stream) } }
        }.onFailure {
            if (created) target.delete()
            return null
        }
        folder()
    }.getOrNull()

    /**
     * The directory for a relative path, made once per pass.
     *
     * A folder send is hundreds of files under a handful of directories;
     * asking the provider for the same folder once per file would be the
     * slowest part of the copy by far.
     */
    private fun treeDir(
        root: DocumentFile,
        parts: List<String>,
        cache: MutableMap<String, DocumentFile>,
    ): DocumentFile? {
        var dir = root
        var path = ""
        for (part in parts) {
            path = if (path.isEmpty()) part else "$path/$part"
            val known = cache[path]
            if (known != null) {
                dir = known
                continue
            }
            val next = dir.findFile(part)?.takeIf { it.isDirectory }
                ?: dir.createDirectory(part)
                ?: return null
            cache[path] = next
            dir = next
        }
        return dir
    }

    /** The public store, in the collection this file's type belongs to. */
    @RequiresApi(Build.VERSION_CODES.Q)
    private fun copyToPublic(file: ReceivedFile, source: File): String? = runCatching {
        val mime = mimeFor(file.name)
        val collection = when {
            mime.startsWith("video/") ->
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            mime.startsWith("image/") ->
                MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val relative = when {
            mime.startsWith("video/") -> "Movies/Flit"
            mime.startsWith("image/") -> "Pictures/Flit"
            else -> "Download/Flit"
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, source.name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val resolver = app.contentResolver
        val uri = resolver.insert(collection, values) ?: return null

        // A row inserted and never finished is a file that looks present in
        // the Files app and cannot be opened: delete it if the bytes fail.
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                source.inputStream().use { it.copyTo(out) }
            } != null
        }.getOrDefault(false)
        if (!written) {
            runCatching { resolver.delete(uri, null, null) }
            return null
        }

        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        relative
    }.getOrNull()

    private fun keyOf(file: ReceivedFile): String = file.name + ":" + file.bytes + ":" + file.modified

    /**
     * The copy ledger, from whichever shape it was written in.
     *
     * Before a folder could be chosen, this was a bare set of keys for the
     * public store. Those files are still there and still must not be copied
     * twice, so each key is adopted with the folder it was written to.
     */
    private fun loadCopied(): MutableMap<String, String> {
        prefs.getString(KEY_COPIED, null)?.let { raw ->
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@let
            return json.keys().asSequence()
                .associateWith { json.optString(it) }
                .toMutableMap()
        }
        val legacy = prefs.getStringSet(KEY_IMPORTED, null) ?: return mutableMapOf()
        // A key is `name:bytes:mtime`; the name may itself contain a colon, so
        // the two trailing fields are dropped rather than the first taken.
        return legacy.associateWith { key ->
            publicFolderFor(key.substringBeforeLast(':').substringBeforeLast(':'))
        }.toMutableMap()
    }

    private fun publicFolderFor(name: String): String = when {
        mimeFor(name).startsWith("video/") -> "Movies/Flit"
        mimeFor(name).startsWith("image/") -> "Pictures/Flit"
        else -> "Download/Flit"
    }

    private companion object {
        const val KEY_COPIED = "copied"
        /** The pre-0.2 key: a set of names, sizes and mtimes, with no folder. */
        const val KEY_IMPORTED = "imported"
    }
}

/** Where a received file was also written, or where it failed to go. */
data class CopyNote(val folder: String, val ok: Boolean)
