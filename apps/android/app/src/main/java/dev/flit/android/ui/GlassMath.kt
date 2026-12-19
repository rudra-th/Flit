package dev.flit.android.ui

import androidx.compose.foundation.ScrollState
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The arithmetic behind the glass, kept as plain functions a JVM test can
 * prove. Two things here are load-bearing: the contrast of a text tone over a
 * bloom, and how far a header has collapsed when the page may not be able to
 * scroll at all. The one Compose type is [ScrollState], and it is read rather
 * than owned.
 */
object GlassMath {
    /** Composite an opaque foreground over an opaque background. Result is opaque. */
    fun blend(foreground: Int, background: Int, alpha: Float): Int {
        val a = alpha.coerceIn(0f, 1f)
        fun mix(shift: Int): Int {
            val f = (foreground ushr shift) and 0xFF
            val b = (background ushr shift) and 0xFF
            return (f * a + b * (1f - a)).roundToInt()
        }
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    fun relativeLuminance(argb: Int): Double {
        fun channel(shift: Int): Double {
            val c = ((argb ushr shift) and 0xFF) / 255.0
            return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    fun contrastRatio(a: Int, b: Int): Double {
        val la = relativeLuminance(a)
        val lb = relativeLuminance(b)
        return (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
    }

    /**
     * 0 at the top of the list, 1 once [range] pixels have scrolled away.
     * A list already scrolled past its first row is fully collapsed even
     * though its offset reads zero, and a list too short to scroll never
     * leaves 0.
     */
    fun collapseProgress(index: Int, offset: Int, range: Int): Float {
        if (index > 0) return 1f
        if (range <= 0) return 0f
        return (offset.toFloat() / range).coerceIn(0f, 1f)
    }

    /**
     * The same collapse for a page that scrolls as one column: there are no
     * rows, only how far the content has moved. A page that fits has a value
     * of zero, so its title stays large exactly while there is nothing to
     * scroll.
     */
    fun collapseProgress(scroll: ScrollState, range: Int): Float =
        collapseProgress(0, scroll.value, range)

    /**
     * Where a ring sits, in dp from the beacon's centre: it leaves the disc's
     * rim at 92 and reaches the square's edge at 160. Phase is clamped, so a
     * canvas loop that runs past one does not draw outside the beacon.
     */
    fun beaconRing(phase: Float): Float {
        val p = phase.coerceIn(0f, 1f)
        return FlitValues.BeaconRingStartDp + FlitValues.BeaconRingSpreadDp * p
    }

    /** A ring is brightest at the rim and gone by the time it reaches the edge. */
    fun beaconRingAlpha(phase: Float): Float =
        FlitValues.BeaconRingAlpha * (1f - phase.coerceIn(0f, 1f))

    /** How much of a receive has landed, from two byte counts. */
    fun receiveFraction(sent: Long, total: Long): Float = when {
        total <= 0L -> 0f
        sent >= total -> 1f
        else -> (sent.toDouble() / total.toDouble()).toFloat()
    }

    /** One sentence for the moment a receive lands, singular or plural. */
    fun savedLine(files: Int, texts: Int = 0): String = when {
        texts <= 0 ->
            if (files == 1) "Saved \u00b7 1 file" else "Saved \u00b7 $files files"
        files <= 0 -> "Received \u00b7 " + if (texts == 1) "1 text" else "$texts texts"
        else -> "Received \u00b7 " +
            (if (files == 1) "1 file" else "$files files") +
            " and " +
            (if (texts == 1) "1 text" else "$texts texts")
    }

    /** Entrance delay, capped so a long list never becomes a waterfall. */
    fun staggerDelay(index: Int, stepMs: Long = 40L, cap: Int = 6): Long =
        index.coerceIn(0, cap) * stepMs

    /**
     * Which of the dock's equal slots a finger at [x] means, where [inset] is
     * the bar's own padding and [slotWidth] is the width of one slot. The ends
     * clamp rather than wrap: sliding past the last tab must not land back on
     * the first, and a finger just outside the bar still means the edge tab.
     */
    fun dockIndex(x: Float, inset: Float, slotWidth: Float, count: Int): Int {
        if (count <= 0 || slotWidth <= 0f) return 0
        return ((x - inset) / slotWidth).toInt().coerceIn(0, count - 1)
    }

    /** A pull more than [threshold] above the dock means the gesture is off. */
    fun dockCancel(dragY: Float, threshold: Float): Boolean = dragY < -threshold
}
