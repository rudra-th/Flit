package dev.flit.android

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.media.ThumbnailUtils
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.LruCache
import android.webkit.MimeTypeMap
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import dev.flit.android.ffi.ReceivedFile
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Everything a person can do with a file that landed on this phone: open it,
 * hand it to another app, or throw it away. Every one of these goes through
 * [FileProvider], so nothing here needs a storage permission.
 */

/** Where the engine writes what it receives, as the UI sees it. */
internal fun receivedDir(context: Context): File =
    File(context.filesDir, "received")

/** A text arrival is held as a hidden inbox receipt, never a visible file. */
internal val ReceivedFile.isText: Boolean get() = kind == "text"

/**
 * The file behind a ledger row, resolved inside the receive root.
 *
 * [storedAs] is a root-relative path: the visible file name, or the hidden
 * `.flit/inbox/<id>.json` receipt for text. Anything that tries to leave the
 * root is refused, so a ledger row can never be used to read or delete outside
 * what Flit received.
 */
internal fun resolveReceived(context: Context, storedAs: String): File =
    resolveReceivedUnder(receivedDir(context), storedAs)

/** The testable half of [resolveReceived]: a path that stays under [root]. */
internal fun resolveReceivedUnder(root: File, storedAs: String): File {
    val relative = storedAs.replace('\\', '/')
    require(relative.isNotEmpty() && !relative.startsWith('/')) {
        "Not a received item: $storedAs"
    }
    val parts = relative.split('/')
    require(parts.none { it.isEmpty() || it == "." || it == ".." }) {
        "Not a received item: $storedAs"
    }
    val canonicalRoot = root.canonicalFile
    val target = File(canonicalRoot, relative).canonicalFile
    require(target.path.startsWith(canonicalRoot.path + File.separator)) {
        "Not a received item: $storedAs"
    }
    return target
}

/**
 * A short, cheap preview for list cards; the text sheet keeps the full text.
 *
 * Only a bounded prefix is read and flattened, so a very large receipt never
 * turns a list row into a main-thread scan of the whole string.
 */
internal fun textPreview(text: String, limit: Int = 220): String {
    if (limit <= 0) return ""
    val window = maxOf(limit * 8, 4096)
    val prefix = if (text.length <= window) text else text.take(window)
    val flattened = prefix.replace(Regex("\\s+"), " ").trim()
    val more = text.length > prefix.length
    return when {
        flattened.length > limit -> flattened.take(limit).trimEnd() + "\u2026"
        more && flattened.isNotEmpty() -> flattened + "\u2026"
        more -> "\u2026"
        else -> flattened
    }
}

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

/** Copy a received text to the system clipboard. */
internal fun copyText(context: Context, text: String): Boolean = runCatching {
    val manager = context.getSystemService(ClipboardManager::class.java) ?: return false
    manager.setPrimaryClip(ClipData.newPlainText("Flit text", text))
    true
}.getOrDefault(false)

/** Hand received text to another app as plain text, never as the hidden receipt. */
internal fun shareText(context: Context, text: String): Boolean = runCatching {
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }
    val chooser = Intent.createChooser(send, "Share text").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
    true
}.getOrDefault(false)

/**
 * Save received text as a visible `.txt` file, only when the person asks.
 *
 * On Android 10 and later this writes into `Download/Flit` through MediaStore,
 * which needs no storage permission. Older builds use Flit's own Downloads
 * folder. Collisions get `name (2).txt` instead of overwriting an earlier save.
 */
internal fun saveText(context: Context, label: String, text: String): String? {
    val stem = textFileStem(label)
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        saveTextToDownloads(context, stem, text)
    } else {
        saveTextToAppDownloads(context, stem, text)
    }
}

internal fun textFileStem(label: String): String {
    val leaf = label.substringAfterLast('/').substringAfterLast('\\')
    val stripped = if (leaf.endsWith(".txt", ignoreCase = true)) {
        leaf.dropLast(4)
    } else {
        leaf
    }
    return stripped
        .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_")
        .trim()
        .trimEnd('.')
        .take(80)
        .trim()
        .trimEnd('.')
        .ifBlank { "text" }
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun saveTextToDownloads(context: Context, stem: String, text: String): String? =
    runCatching {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val relative = "Download/Flit/"
        val name = nextTextName(stem) { candidate ->
            resolver.query(
                collection,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND " +
                    "${MediaStore.MediaColumns.DISPLAY_NAME}=?",
                arrayOf(relative, candidate),
                null,
            )?.use { it.moveToFirst() } ?: false
        } ?: return@runCatching null

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: return@runCatching null
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } != null
        }.getOrDefault(false)
        if (!written) {
            runCatching { resolver.delete(uri, null, null) }
            return@runCatching null
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        name
    }.getOrNull()

private fun saveTextToAppDownloads(context: Context, stem: String, text: String): String? =
    runCatching {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val dir = File(base, "Flit").apply { if (!exists()) mkdirs() }
        val name = nextTextName(stem) { candidate -> File(dir, candidate).exists() }
            ?: return@runCatching null
        File(dir, name).writeText(text, Charsets.UTF_8)
        name
    }.getOrNull()

private fun nextTextName(stem: String, exists: (String) -> Boolean): String? {
    for (index in 1..9_999) {
        val candidate = nextTextNameFor(stem, index)
        if (!exists(candidate)) return candidate
    }
    return null
}

/** The `n`th candidate for an explicit `.txt` save: `message.txt`, then `message (2).txt`. */
internal fun nextTextNameFor(stem: String, index: Int): String =
    if (index <= 1) "$stem.txt" else "$stem ($index).txt"

/**
 * Delete from disk. Folders go wholesale; the engine writes only inside the
 * received folder, so nothing outside it can be reached this way.
 */
internal fun deleteReceived(context: Context, storedAs: String) {
    runCatching { resolveReceived(context, storedAs).deleteRecursively() }
}

// ------------------------------------------------------------------ media --

/** What kind of picture a received file is, from its name alone. */
internal enum class MediaKind { Image, Video, None }

private val IMAGE_EXTENSIONS = setOf(
    "jpg", "jpeg", "jpe", "jfif", "png", "gif", "webp", "bmp", "heic", "heif", "avif",
)

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "m4v", "mov", "webm", "mkv", "avi", "3gp", "3g2", "mpg", "mpeg", "ogv",
)

/** The media viewer handles images and video; everything else stays a file. */
internal fun mediaKindFor(name: String): MediaKind {
    val extension = name.substringAfterLast('.', "").lowercase()
    return when (extension) {
        in IMAGE_EXTENSIONS -> MediaKind.Image
        in VIDEO_EXTENSIONS -> MediaKind.Video
        else -> MediaKind.None
    }
}

internal val ReceivedFile.mediaKind: MediaKind
    get() = when {
        folder || isText -> MediaKind.None
        else -> mediaKindFor(name)
    }

internal val ReceivedFile.isImage: Boolean get() = mediaKind == MediaKind.Image
internal val ReceivedFile.isVideo: Boolean get() = mediaKind == MediaKind.Video
internal val ReceivedFile.isMedia: Boolean get() = mediaKind != MediaKind.None

/**
 * The images and videos in the ledger, newest first, in the order the viewer
 * pages through them. Folders, text receipts and ordinary files never enter.
 */
internal fun mediaList(files: List<ReceivedFile>): List<ReceivedFile> =
    files.filter { it.isMedia }.sortedByDescending { it.modified }

/** Clock text for a video length: `0:07`, `1:02`, `1:01:02`. */
internal fun formatDuration(ms: Long): String {
    val total = if (ms <= 0L) 0L else ms / 1000L
    val hours = total / 3600L
    val minutes = (total % 3600L) / 60L
    val seconds = total % 60L
    val tail = seconds.toString().padStart(2, '0')
    return if (hours > 0L) "$hours:${minutes.toString().padStart(2, '0')}:$tail"
    else "$minutes:$tail"
}

/**
 * The power-of-two sample size for an image shown fit-center in a
 * [targetWidth] by [targetHeight] box.
 *
 * The image is fitted into the box first, so a wide picture on a tall screen
 * is sampled for the width it will actually occupy rather than for the full
 * screen height. The second loop keeps the decoded bitmap under [maxDecode]
 * on its longest side, which is where texture memory starts to hurt.
 */
internal fun sampleSizeFor(
    width: Int,
    height: Int,
    targetWidth: Int,
    targetHeight: Int,
    maxDecode: Int = 4096,
): Int {
    if (width <= 0 || height <= 0) return 1
    if (targetWidth <= 0 || targetHeight <= 0 || maxDecode <= 0) return 1
    val fit = minOf(
        targetWidth.toDouble() / width.toDouble(),
        targetHeight.toDouble() / height.toDouble(),
    )
    if (fit <= 0.0) return 1
    val neededWidth = width.toDouble() * fit
    val neededHeight = height.toDouble() * fit
    var sample = 1
    while (sample <= (1 shl 29) &&
        width.toDouble() / (sample * 2) >= neededWidth &&
        height.toDouble() / (sample * 2) >= neededHeight
    ) {
        sample *= 2
    }
    while (sample <= (1 shl 29) && maxOf(width, height) / sample > maxDecode) {
        sample *= 2
    }
    return sample
}

/** Decode an image with [BitmapFactory], subsampled to the target box. */
internal fun decodeSampledBitmap(path: String, targetWidth: Int, targetHeight: Int): Bitmap? =
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSizeFor(
                bounds.outWidth,
                bounds.outHeight,
                targetWidth,
                targetHeight,
            )
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        BitmapFactory.decodeFile(path, options)
    }.getOrNull()

private fun scaleDownBitmap(bitmap: Bitmap, maxDimension: Int): Bitmap {
    val largest = maxOf(bitmap.width, bitmap.height)
    if (largest <= maxDimension) return bitmap
    val ratio = maxDimension.toFloat() / largest
    val width = (bitmap.width * ratio).toInt().coerceAtLeast(1)
    val height = (bitmap.height * ratio).toInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(bitmap, width, height, true)
    if (scaled !== bitmap) bitmap.recycle()
    return scaled
}

private fun readDurationMs(path: String): Long? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
            ?.toLongOrNull()
            ?.takeIf { it > 0L }
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

/** One frame of a video, scaled down to [maxDimension] on its longest side. */
internal fun videoFrame(path: String, maxDimension: Int): Bitmap? {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(path)
        val frame = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            ?: retriever.frameAtTime
        frame?.let { scaleDownBitmap(it, maxDimension) }
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { retriever.release() }
    }
}

@Suppress("DEPRECATION")
private fun videoThumbnailFrame(path: String, sizePx: Int): Bitmap? {
    val raw = runCatching {
        ThumbnailUtils.createVideoThumbnail(path, MediaStore.Video.Thumbnails.MINI_KIND)
    }.getOrNull() ?: return videoFrame(path, sizePx)
    return runCatching { scaleDownBitmap(raw, sizePx) }.getOrNull()
}

/** A loaded list thumbnail and, for video, its length once known. */
internal data class ThumbResult(val bitmap: Bitmap?, val durationMs: Long?)

/**
 * Small thumbnails for ledger rows, decoded off the main thread and kept in a
 * bounded cache so scrolling the record never decodes the same frame twice.
 *
 * Text receipts and folders are refused before the disk is touched. A file
 * that cannot be decoded simply returns no bitmap; the row keeps its monogram.
 */
internal object ReceivedThumbnails {
    private const val CACHE_KIB = 8 * 1024

    private val cache = object : LruCache<String, Bitmap>(CACHE_KIB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.byteCount / 1024).coerceAtLeast(1)
    }
    private val durations = ConcurrentHashMap<String, Long>()

    suspend fun load(context: Context, file: ReceivedFile, sizePx: Int): ThumbResult =
        withContext(Dispatchers.IO) {
            val kind = file.mediaKind
            if (kind == MediaKind.None) return@withContext ThumbResult(null, null)
            val target = sizePx.coerceIn(32, 1024)
            val path = runCatching {
                resolveReceived(context.applicationContext, file.storedAs).path
            }.getOrNull() ?: return@withContext ThumbResult(null, null)
            val key = "${file.storedAs}:${file.modified}:$target"
            val duration = if (kind == MediaKind.Video) durationFor(file, path) else null
            val bitmap = when (kind) {
                MediaKind.Image -> cache.get(key) ?: decodeSampledBitmap(path, target, target)
                    ?.let { runCatching { scaleDownBitmap(it, target) }.getOrNull() }
                    ?.also { cache.put(key, it) }
                MediaKind.Video -> cache.get(key) ?: videoThumbnailFrame(path, target)
                    ?.also { cache.put(key, it) }
                MediaKind.None -> null
            }
            ThumbResult(bitmap, duration)
        }

    /** A larger first frame for the video page's poster, decoded fresh. */
    internal fun poster(context: Context, file: ReceivedFile, maxDimension: Int = 960): Bitmap? {
        if (!file.isVideo) return null
        val path = runCatching {
            resolveReceived(context.applicationContext, file.storedAs).path
        }.getOrNull() ?: return null
        return videoFrame(path, maxDimension)
    }

    private fun durationFor(file: ReceivedFile, path: String): Long? {
        val key = "${file.storedAs}:${file.modified}"
        durations[key]?.let { return it }
        val ms = readDurationMs(path)
        if (ms != null) durations[key] = ms
        return ms
    }
}

/**
 * The explicit Save fallback on phones before the public MediaStore
 * collections: copy one received file into Flit's own Downloads folder.
 *
 * Returns the folder label when the copy landed, or null. Automatic arrival
 * copies still go through [DestinationWriter]; this exists only for the
 * viewer's Save tap where the automatic path has nowhere to write.
 */
internal fun saveReceivedToAppDownloads(context: Context, file: ReceivedFile): String? = runCatching {
    val source = resolveReceived(context, file.storedAs)
    if (!source.isFile) return@runCatching null
    val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    val dir = File(base, "Flit").apply { if (!exists()) mkdirs() }
    val leaf = file.name.substringAfterLast('/').ifBlank { source.name }
    val target = nextFileTarget(dir, leaf) ?: return@runCatching null
    source.inputStream().use { input ->
        target.outputStream().use { output -> input.copyTo(output) }
    }
    "Downloads/Flit"
}.getOrNull()

private fun nextFileTarget(dir: File, leaf: String): File? {
    val dot = leaf.lastIndexOf('.')
    val stem = if (dot > 0) leaf.substring(0, dot) else leaf
    val extension = if (dot > 0) leaf.substring(dot) else ""
    for (index in 1..9_999) {
        val name = if (index <= 1) leaf else "$stem ($index)$extension"
        val candidate = File(dir, name)
        if (!candidate.exists()) return candidate
    }
    return null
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
                // Text is held in the hidden inbox and belongs to the text
                // sheet; folders are copied without being touched here.
                if (file.folder || file.isText) continue
                val key = keyOf(file)
                copied[key]?.let { label ->
                    notes[file.storedAs] = CopyNote(label, ok = true)
                    continue
                }

                val source = runCatching { resolveReceived(app, file.storedAs) }
                    .getOrNull()
                    ?.takeIf { it.isFile }
                    ?: continue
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
                    notes[file.storedAs] = CopyNote(destinationFor(file), ok = false)
                } else {
                    notes[file.storedAs] = CopyNote(label, ok = true)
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

    private fun keyOf(file: ReceivedFile): String =
        file.storedAs + ":" + file.bytes + ":" + file.modified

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
