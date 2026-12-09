package dev.flit.android

import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.security.MessageDigest
import org.json.JSONObject

/**
 * One Android build from the shared release manifest.
 *
 * The version string is for people; [versionCode] is the only thing that
 * decides whether this is newer. A release that renames itself without a code
 * bump is not an update, and a code that jumps without a rename is.
 */
data class AndroidRelease(
    val version: String,
    val versionCode: Long,
    val size: Long,
    val url: String,
    val sha256: String,
)

/** The release manifest, with the phone's own entry when there is one. */
internal data class Manifest(
    val version: String,
    val android: AndroidRelease?,
)

/**
 * Reading and comparing a manifest, with no Android types in the way.
 *
 * Desktop and phone read the same file. The desktop entry is signed and the
 * phone entry is hashed; each platform checks what it can and ignores the
 * other's fields. A release for another platform is not an error and must
 * read as "nothing for me", never as a broken file.
 */
internal object UpdateManifest {
    /**
     * The manifest in [raw], or null when it cannot be understood at all.
     *
     * A bad Android entry does not take the whole file down: another platform
     * can still use it, and this phone should simply see no update. Only text
     * that is not JSON, or names no version anywhere, is null.
     *
     * [allowFile] exists for a debug build pointed at a manifest on this
     * phone's own storage, where the APK sits beside it. Release builds accept
     * HTTPS only.
     */
    fun parse(raw: String, allowFile: Boolean = BuildConfig.DEBUG): Manifest? {
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val version = json.optString("version").trim()
        val entry = json.optJSONObject("platforms")?.optJSONObject("android")
        val android = entry?.let { readRelease(it, version, allowFile) }
        if (version.isEmpty() && android == null) return null
        return Manifest(
            version = version.ifEmpty { android?.version.orEmpty() },
            android = android,
        )
    }

    /** The release this phone may install, or null when it is not newer. */
    fun newer(manifest: Manifest, currentCode: Long): AndroidRelease? =
        manifest.android?.takeIf { it.versionCode > currentCode }

    private fun readRelease(
        json: JSONObject,
        manifestVersion: String,
        allowFile: Boolean,
    ): AndroidRelease? {
        val version = json.optString("version").trim().ifEmpty { manifestVersion }
        if (version.isEmpty()) return null

        // A string code is a typo, not a number to coerce: `optLong` would
        // quietly read "7" and hide the mistake until release day.
        val code = json.opt("versionCode")
        if (code !is Number) return null
        val versionCode = code.toLong()
        if (versionCode <= 0L) return null

        val sizeValue = json.opt("size")
        if (sizeValue !is Number) return null
        val size = sizeValue.toLong()
        if (size <= 0L) return null

        val url = json.optString("url").trim()
        val https = url.startsWith("https://")
        if (!https && !(allowFile && url.startsWith("file:"))) return null

        val sha = json.optString("sha256").trim().lowercase()
        if (!SHA256_SHAPE.matches(sha)) return null

        return AndroidRelease(version, versionCode, size, url, sha)
    }

    private val SHA256_SHAPE = Regex("^[0-9a-f]{64}$")
}

/** A failure whose message is written for the person reading the sheet. */
internal class UpdateProblem(message: String, cause: Throwable? = null) :
    Exception(message, cause)

/**
 * Fetching, downloading and honouring the manifest.
 *
 * The check is one plain GET with no identifier and nothing about the phone
 * in it. The download goes to a `.part` name, is hashed while it streams, and
 * only becomes the file the installer sees after the digest matches. A
 * half-written APK must never reach Android's package installer.
 */
internal object UpdateCheck {
    /** The newer release, or null when this phone is current. */
    fun check(
        currentCode: Long,
        url: String = BuildConfig.UPDATE_MANIFEST_URL,
    ): AndroidRelease? {
        val raw = try {
            read(url)
        } catch (err: UpdateProblem) {
            throw err
        } catch (err: Exception) {
            throw UpdateProblem(
                "The update list could not be reached, so nothing was changed.",
                err,
            )
        }
        val manifest = UpdateManifest.parse(raw)
            ?: throw UpdateProblem("The update list could not be read.")
        return UpdateManifest.newer(manifest, currentCode)
    }

    /**
     * Download [release] into [dir] and return the verified file.
     *
     * [onProgress] is called from the downloading thread, at most every half
     * megabyte, so the screen updates without being redrawn per socket read.
     */
    fun download(
        release: AndroidRelease,
        dir: File,
        onProgress: (Long, Long?) -> Unit,
    ): File {
        if (!dir.exists() && !dir.mkdirs()) {
            throw UpdateProblem("There is nowhere on this phone to keep the update.")
        }
        val safe = release.version.replace(Regex("[^A-Za-z0-9._-]"), "-")
        val target = File(dir, "Flit-$safe.apk")
        val part = File(dir, target.name + ".part")
        part.delete()

        try {
            val source = open(release.url)
            val total = source.length?.takeIf { it > 0 } ?: release.size
            val digest = MessageDigest.getInstance("SHA-256")
            var done = 0L
            var reported = 0L

            source.stream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        digest.update(buffer, 0, read)
                        done += read
                        if (done - reported >= REPORT_BYTES) {
                            reported = done
                            onProgress(done, total)
                        }
                    }
                    output.flush()
                }
            }
            onProgress(done, total)

            val computed = digest.digest().joinToString("") {
                "%02x".format(it.toInt() and 0xff)
            }
            if (!computed.equals(release.sha256, ignoreCase = true)) {
                part.delete()
                throw UpdateProblem(
                    "The download did not match its checksum, so nothing was " +
                        "installed.",
                )
            }

            if (target.exists() && !target.delete()) {
                part.delete()
                throw UpdateProblem("The old update file could not be replaced.")
            }
            if (!part.renameTo(target)) {
                part.delete()
                throw UpdateProblem("The verified update could not be saved.")
            }
            return target
        } catch (err: UpdateProblem) {
            part.delete()
            throw err
        } catch (err: Exception) {
            part.delete()
            throw UpdateProblem(
                "The download was interrupted, so nothing was installed.",
                err,
            )
        }
    }

    private fun read(url: String): String {
        val source = open(url)
        return source.stream.use { it.readBytes().toString(Charsets.UTF_8) }
    }

    private class Source(val stream: InputStream, val length: Long?)

    /**
     * A stream over HTTPS, or over a local file in a debug build.
     *
     * The manifest URL is a build field, so a debug APK can point at a file
     * pushed to its own external files directory. A release build never takes
     * that branch: the manifest and the APK must both be HTTPS.
     */
    private fun open(url: String): Source {
        val uri = runCatching { URI(url) }.getOrNull()
            ?: throw UpdateProblem("The update address is not a link.")
        return when {
            uri.scheme.equals("https", ignoreCase = true) -> {
                val connection = runCatching {
                    uri.toURL().openConnection() as HttpURLConnection
                }.getOrNull() ?: throw UpdateProblem("The update address is not a link.")
                connection.connectTimeout = CONNECT_TIMEOUT_MS
                connection.readTimeout = READ_TIMEOUT_MS
                connection.instanceFollowRedirects = true
                // A name, not an identifier: GitHub wants a user agent, and
                // nothing about this phone belongs in it.
                connection.setRequestProperty("User-Agent", "Flit")
                try {
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        connection.disconnect()
                        throw UpdateProblem(
                            "The update server answered $code, so nothing was " +
                                "changed.",
                        )
                    }
                    Source(
                        stream = connection.inputStream,
                        length = connection.contentLengthLong.takeIf { it > 0 },
                    )
                } catch (err: UpdateProblem) {
                    throw err
                } catch (err: Exception) {
                    connection.disconnect()
                    throw UpdateProblem(
                        "The update could not be reached, so nothing was changed.",
                        err,
                    )
                }
            }
            uri.scheme.equals("file", ignoreCase = true) && BuildConfig.DEBUG -> {
                val file = runCatching { File(uri) }.getOrNull()
                    ?: throw UpdateProblem("The local update file is not a path.")
                if (!file.isFile) {
                    throw UpdateProblem("The local update file is missing.")
                }
                Source(file.inputStream(), file.length())
            }
            else -> throw UpdateProblem("Updates are fetched over HTTPS only.")
        }
    }

    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val REPORT_BYTES = 512L * 1024L
}
