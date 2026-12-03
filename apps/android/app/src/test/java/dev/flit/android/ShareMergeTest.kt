package dev.flit.android

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The streams one share carries.
 *
 * A sender may put a file in `EXTRA_STREAM`, in `ClipData`, or in both, and
 * the system copies one into the other on the way out of the sending app.
 * Staging the same photo twice would be the tray telling a small lie about
 * what is about to leave.
 */
class ShareMergeTest {
    @Test
    fun `the same file in both places is staged once`() {
        assertEquals(
            listOf("content://media/1"),
            mergeShared(listOf("content://media/1"), listOf("content://media/1")),
        )
    }

    @Test
    fun `the senders order is kept`() {
        assertEquals(
            listOf("content://b", "content://a", "content://c"),
            mergeShared(listOf("content://b", "content://a"), listOf("content://c")),
        )
    }

    @Test
    fun `a file repeated inside one share is staged once`() {
        assertEquals(
            listOf("content://a"),
            mergeShared(listOf("content://a", "content://a"), emptyList()),
        )
    }

    @Test
    fun `a blank entry is not a file`() {
        assertEquals(
            listOf("content://a"),
            mergeShared(listOf("", "content://a"), listOf(" ")),
        )
    }
}
