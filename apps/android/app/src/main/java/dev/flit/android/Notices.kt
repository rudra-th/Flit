package dev.flit.android

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * The two things this app says while nobody is looking.
 *
 * A phone that is in a pocket cannot show a sheet, and a file that arrives with
 * no word about it is a file the person finds days later. So exactly two
 * moments earn a notification: a device asking to send something, and a receive
 * that has finished. Progress has its own foreground notification and is
 * already on screen; anything else would be an app that talks to itself.
 *
 * The offer one is tappable, and tapping it is the whole point: the activity
 * comes forward and the question is already there to answer. A toast that only
 * says something happened is a toast that wastes the trip.
 */
internal object Notices {
    /** Which screen the tap wanted. Read by [MainActivity]. */
    const val EXTRA_TARGET = "dev.flit.android.target"
    const val TARGET_OFFER = "offer"
    const val TARGET_RECEIVED = "received"
    const val TARGET_SENT = "sent"

    private const val OFFERS = "offers"
    private const val SAVED = "saved"
    private const val SENT = "sent"

    /** One of each at a time: a second offer replaces the first, and the newest
     * receive is the one worth pointing at. */
    private const val OFFER_ID = 51
    private const val SAVED_ID = 52
    private const val SENT_ID = 53

    /** Create both channels. Cheap and idempotent, so it runs at every start. */
    fun channels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        manager.createNotificationChannel(
            NotificationChannel(
                OFFERS,
                "Incoming transfers",
                // A question needs to be seen; this is the one notification that
                // is allowed to make a sound.
                NotificationManager.IMPORTANCE_DEFAULT,
            ).apply {
                description = "A device asking to send you something"
                setShowBadge(true)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                SAVED,
                "Received items",
                // Already happened, nothing to do: the list is there when the
                // person opens it.
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Files and text that arrived in Flit"
                setShowBadge(false)
            },
        )
        manager.createNotificationChannel(
            NotificationChannel(
                SENT,
                "Sent files",
                // The same kind of word as a receive: it already happened.
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "A send that finished while the app was away"
                setShowBadge(false)
            },
        )
    }

    /**
     * Whether anything may be posted at all.
     *
     * Android 13 is the first version where this is the person's decision; on
     * older ones the only switch is the system's, and this cannot see it.
     */
    fun allowed(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED

    /** A device is asking to send something: files, text, or both. */
    fun offer(context: Context, from: String, files: Int, texts: Int) {
        if (!allowed(context)) return
        channels(context)
        val toast = base(context, OFFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(offerLine(from, files, texts))
            .setContentText("Tap to accept or decline.")
            .setContentIntent(tap(context, OFFER_ID, TARGET_OFFER))
            .setAutoCancel(true)
            .build()
        post(context, OFFER_ID, toast)
    }

    /** What arrived. Text is never claimed as a file saved to a folder. */
    fun saved(context: Context, files: Int, texts: Int, folder: String?, enabled: Boolean) {
        if (!enabled) return
        if (!allowed(context)) return
        channels(context)
        val title = savedLine(files, texts, folder)
        val builder = base(context, SAVED)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentIntent(tap(context, SAVED_ID, TARGET_RECEIVED))
            .setAutoCancel(true)
        if (texts > 0) {
            builder.setContentText(
                if (files > 0) "Open Flit to see what arrived." else "Open Flit to read it.",
            )
        }
        post(context, SAVED_ID, builder.build())
    }

    /** The ask, in words that keep files and text distinct. Tested on a JVM. */
    internal fun offerLine(from: String, files: Int, texts: Int): String {
        val who = from.trim().ifEmpty { "A device" }
        return "$who wants to send " + itemCount(files, texts)
    }

    /** The arrival, without pretending text was written to a folder. */
    internal fun savedLine(files: Int, texts: Int, folder: String?): String {
        val where = folder?.trim().orEmpty()
        return when {
            texts <= 0 -> if (where.isEmpty()) {
                "${count(files)} saved"
            } else {
                "${count(files)} saved to $where"
            }
            files <= 0 -> if (texts == 1) "1 text received" else "$texts texts received"
            else -> "${count(files)} and ${textCount(texts)} received"
        }
    }

    /** `1 file`, `2 texts`, or `2 files and 1 text`. */
    internal fun itemCount(files: Int, texts: Int): String = when {
        files > 0 && texts > 0 -> "${count(files)} and ${textCount(texts)}"
        texts > 0 -> textCount(texts)
        else -> count(files)
    }

    internal fun textCount(texts: Int): String = if (texts == 1) "1 text" else "$texts texts"

    /** The question was answered, or ran out: the notification goes with it. */
    fun clearOffer(context: Context) {
        context.getSystemService(NotificationManager::class.java)?.cancel(OFFER_ID)
    }

    /**
     * A send finished while the app was out of sight.
     *
     * The foreground notification that carried the progress has already gone
     * by then, so without this the last thing a person saw was a half-filled
     * bar that simply vanished. A partial batch says what did and did not
     * leave instead of calling the whole thing sent.
     */
    fun sent(context: Context, files: Int, failed: Int, enabled: Boolean) {
        if (!enabled) return
        if (!allowed(context)) return
        channels(context)
        val toast = base(context, SENT)
            .setSmallIcon(android.R.drawable.stat_sys_upload_done)
            .setContentTitle(sentLine(files, failed))
            .setContentIntent(tap(context, SENT_ID, TARGET_SENT))
            .setAutoCancel(true)
            .build()
        post(context, SENT_ID, toast)
    }

    /**
     * What a finished send says, without claiming a partial batch was a
     * success. Kept here rather than in the notification builder so the
     * wording can be read on a plain JVM.
     */
    internal fun sentLine(files: Int, failed: Int): String = when {
        failed <= 0 -> "${count(files)} sent"
        failed >= files -> "Nothing sent \u00b7 ${count(files)} failed"
        else -> "${count(files - failed)} sent \u00b7 ${count(failed)} failed"
    }

    private fun base(context: Context, channel: String): Notification.Builder =
        Notification.Builder(context, channel)

    private fun tap(context: Context, id: Int, target: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .putExtra(EXTRA_TARGET, target)
            // A tap on a notification is not a share, and must not be mistaken
            // for one by [MainActivity.takeShare].
            .setAction(Intent.ACTION_MAIN)
        return PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun post(context: Context, id: Int, toast: Notification) {
        runCatching {
            context.getSystemService(NotificationManager::class.java)?.notify(id, toast)
        }
    }

    /** `1 file`, `3 files`. A count of one with an `s` is machine-written. */
    private fun count(files: Int): String =
        if (files == 1) "1 file" else "$files files"
}
