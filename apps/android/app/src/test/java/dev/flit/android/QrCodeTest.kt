package dev.flit.android

import dev.flit.android.ui.qrPixels
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The browser share QR is drawn dark on white so either theme's camera can read it. */
class QrCodeTest {
    @Test
    fun `share address becomes a dark on white code with a quiet zone`() {
        val pixels = qrPixels("http://10.0.0.2:47822/", 256)
        assertNotNull(pixels)
        val code = pixels!!
        assertTrue(code.any { it == 0xFF0B1210.toInt() })
        assertTrue(code.any { it == 0xFFFFFFFF.toInt() })
        // The outer quiet zone stays white even in the dark theme.
        assertTrue(code.take(4).all { it == 0xFFFFFFFF.toInt() })
        assertTrue(code.takeLast(4).all { it == 0xFFFFFFFF.toInt() })
    }

    @Test
    fun `different addresses produce different codes`() {
        val first = qrPixels("http://10.0.0.2:47822/", 256)
        val second = qrPixels("http://10.0.0.3:47822/", 256)
        assertNotNull(first)
        assertNotNull(second)
        assertFalse(first.contentEquals(second))
        assertArrayEquals(first!!, qrPixels("http://10.0.0.2:47822/", 256))
    }

    @Test
    fun `empty or impossible input returns no code instead of throwing`() {
        assertNull(qrPixels("", 256))
        assertNull(qrPixels("http://10.0.0.2:47822/", 0))
    }
}
