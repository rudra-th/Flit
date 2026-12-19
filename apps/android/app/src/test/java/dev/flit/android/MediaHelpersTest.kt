package dev.flit.android

import dev.flit.android.ffi.ReceivedFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The viewer's pure helpers: what counts as media, how the pager is ordered,
 * how a video length reads and how an image is sampled for a fit-center box.
 */
class MediaHelpersTest {
    private fun item(
        name: String,
        storedAs: String = name,
        kind: String = "file",
        modified: ULong = 0u,
        folder: Boolean = false,
    ) = ReceivedFile(
        name = name,
        bytes = 1u,
        modified = modified,
        folder = folder,
        kind = kind,
        text = if (kind == "text") "note" else "",
        sender = "",
        storedAs = storedAs,
    )

    @Test
    fun `images and videos are media, text and folders and other files are not`() {
        assertEquals(MediaKind.Image, mediaKindFor("photo.JPG"))
        assertEquals(MediaKind.Image, mediaKindFor("shot.heic"))
        assertEquals(MediaKind.Video, mediaKindFor("clip.mp4"))
        assertEquals(MediaKind.Video, mediaKindFor("clip.MOV"))
        assertEquals(MediaKind.None, mediaKindFor("notes.txt"))
        assertEquals(MediaKind.None, mediaKindFor("no-extension"))
        assertTrue(item("a.png").isImage)
        assertTrue(item("a.webm").isVideo)
        assertFalse(item("a.txt").isMedia)
        assertFalse(item("a.png", kind = "text").isMedia)
        assertFalse(item("a.png", folder = true).isMedia)
    }

    @Test
    fun `media list keeps only images and videos newest first`() {
        val list = listOf(
            item("old.png", modified = 10u),
            item("readme.txt", modified = 50u),
            item("new.mp4", modified = 40u),
            item("clip.png", kind = "text", modified = 90u),
            item("dir.png", folder = true, modified = 99u),
            item("mid.jpg", modified = 30u),
        )
        assertEquals(
            listOf("new.mp4", "mid.jpg", "old.png"),
            mediaList(list).map { it.name },
        )
    }

    @Test
    fun `duration reads as clock text`() {
        assertEquals("0:00", formatDuration(0))
        assertEquals("0:00", formatDuration(999))
        assertEquals("0:07", formatDuration(7_000))
        assertEquals("1:02", formatDuration(62_000))
        assertEquals("1:01:01", formatDuration(3_661_000))
    }

    @Test
    fun `sample size fits the wide image to the screen width`() {
        // A 4:3 photo on a tall 1080x2400 screen is shown 1080x810; sampling
        // for the full height would decode it at full size instead.
        assertEquals(2, sampleSizeFor(4000, 3000, 1080, 2400))
    }

    @Test
    fun `sample size keeps small images whole and respects the decode cap`() {
        assertEquals(1, sampleSizeFor(400, 300, 1080, 2400))
        assertEquals(64, sampleSizeFor(4000, 3000, 40, 40))
        // An 8000 px original is halved enough to stay under the 4096 cap.
        assertTrue(sampleSizeFor(8000, 8000, 1080, 2400) >= 2)
    }
}
