package dev.flit.android

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The sentence a finished send leaves in the shade.
 *
 * It is the only thing a person sees after the foreground progress has gone,
 * so a partial batch has to say so instead of rounding up to a success.
 */
class NoticesTextTest {
    @Test
    fun `a whole batch is counted, not pluralised by machine`() {
        assertEquals("3 files sent", Notices.sentLine(3, 0))
        assertEquals("1 file sent", Notices.sentLine(1, 0))
    }

    @Test
    fun `a partial batch says what did and did not leave`() {
        assertEquals("2 files sent \u00b7 1 file failed", Notices.sentLine(3, 1))
    }

    @Test
    fun `a batch that left nothing is not called sent`() {
        assertEquals("Nothing sent \u00b7 2 files failed", Notices.sentLine(2, 2))
    }
}
