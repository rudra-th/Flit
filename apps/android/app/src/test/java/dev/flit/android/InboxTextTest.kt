package dev.flit.android

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Text arrivals are kept as hidden inbox receipts. These checks pin the
 * wording that distinguishes text from files and the path rule that keeps a
 * ledger row inside the receive root.
 */
class InboxTextTest {
    @Test
    fun `preview flattens old text and leaves the full text alone`() {
        assertEquals("one two three", textPreview("  one\n\ttwo   three  "))
        val long = "a".repeat(40)
        val preview = textPreview(long, limit = 12)
        assertEquals("a".repeat(12) + "\u2026", preview)
    }

    @Test
    fun `saved text name is a clean txt leaf that never collides`() {
        assertEquals("message", textFileStem("message.txt"))
        assertEquals("clip by Ada", textFileStem("clip by Ada.txt"))
        assertEquals("not-saved", textFileStem("not-saved.txt"))
        assertEquals("message", textFileStem("notes/message.txt"))
        assertEquals("clip", textFileStem("clip"))
        assertEquals("what_", textFileStem("what?.txt"))
        assertEquals("text", textFileStem(""))
        assertEquals("message.txt", nextTextNameFor("message", 1))
        assertEquals("message (2).txt", nextTextNameFor("message", 2))
    }

    @Test
    fun `a receipt resolves inside the receive root and traversal is refused`() {
        val root = Files.createTempDirectory("flit-receive").toFile()
        try {
            val receipt = resolveReceivedUnder(root, ".flit/inbox/abc123.json")
            assertTrue(receipt.isAbsolute)
            assertTrue(receipt.path.startsWith(root.canonicalPath + File.separator))
            assertFalse(receipt.exists())

            val nested = resolveReceivedUnder(root, "notes/today.txt")
            assertTrue(nested.path.startsWith(root.canonicalPath + File.separator))

            for (bad in listOf("", "/etc/passwd", "../outside", "notes/../../outside", "a/./b", "a//b")) {
                val refused = runCatching { resolveReceivedUnder(root, bad) }.isFailure
                assertTrue("should refuse '$bad'", refused)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun `counts name text separately from files`() {
        assertEquals("1 file", Notices.itemCount(1, 0))
        assertEquals("2 files and 1 text", Notices.itemCount(2, 1))
        assertEquals("1 text", Notices.itemCount(0, 1))
        assertEquals("3 texts", Notices.itemCount(0, 3))
    }

    @Test
    fun `arrivals never claim text landed in a folder`() {
        assertEquals("Pixel wants to send 1 text", Notices.offerLine("Pixel", 0, 1))
        assertEquals("A device wants to send 2 files and 1 text", Notices.offerLine("", 2, 1))
        assertEquals("1 text received", Notices.savedLine(0, 1, null))
        assertEquals("1 file and 1 text received", Notices.savedLine(1, 1, "Downloads"))
        assertEquals("2 files saved to Downloads", Notices.savedLine(2, 0, "Downloads"))
    }
}
