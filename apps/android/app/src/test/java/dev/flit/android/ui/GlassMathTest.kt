package dev.flit.android.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Legibility on glass is not a matter of taste when it can be measured. These
 * pin the two things that can silently break it: text over a bloom, and a
 * header that collapses from a list which cannot scroll.
 */
class GlassMathTest {
    private val white = 0xFFFFFFFF.toInt()

    @Test
    fun half_white_over_black_lands_mid_grey() {
        val mid = GlassMath.blend(white, 0xFF000000.toInt(), 0.5f)
        val red = (mid ushr 16) and 0xFF
        assertTrue("red channel was $red", red in 0x7F..0x81)
        assertEquals(0xFF, (mid ushr 24) and 0xFF)
    }

    @Test
    fun black_on_white_is_twenty_one_to_one() {
        assertEquals(21.0, GlassMath.contrastRatio(0xFF000000.toInt(), white), 0.05)
    }

    @Test
    fun every_light_text_tone_clears_four_and_a_half_on_every_bloom() {
        val blooms = listOf(
            FlitValues.BloomAccent to FlitValues.BloomAccentAlpha,
            FlitValues.BloomCool to FlitValues.BloomCoolAlpha,
            FlitValues.BloomWarm to FlitValues.BloomWarmAlpha,
        )
        for ((bloom, alpha) in blooms) {
            val glass = GlassMath.blend(
                white,
                GlassMath.blend(bloom, FlitValues.Ground, alpha),
                FlitValues.PanelFillAlpha,
            )
            assertTrue("ink over $bloom", GlassMath.contrastRatio(FlitValues.Ink, glass) >= 4.5)
            assertTrue("ink2 over $bloom", GlassMath.contrastRatio(FlitValues.Ink2, glass) >= 4.5)
            // Ink3 is the label and micro tone: WCAG asks 3:1 of it, not 4.5.
            assertTrue("ink3 over $bloom", GlassMath.contrastRatio(FlitValues.Ink3, glass) >= 3.0)
        }
    }

    @Test
    fun every_light_text_tone_clears_its_threshold_on_the_bare_field() {
        // Not every word sits on glass: section names, explanations and the
        // header are painted straight onto the ground and its blooms. The
        // deeper porcelain is only an improvement if this stays true.
        val fields = mutableListOf(FlitValues.Ground)
        for ((bloom, alpha) in listOf(
            FlitValues.BloomAccent to FlitValues.BloomAccentAlpha,
            FlitValues.BloomCool to FlitValues.BloomCoolAlpha,
            FlitValues.BloomWarm to FlitValues.BloomWarmAlpha,
        )) {
            fields += GlassMath.blend(bloom, FlitValues.Ground, alpha)
        }
        for (field in fields) {
            assertTrue("ink on $field", GlassMath.contrastRatio(FlitValues.Ink, field) >= 4.5)
            assertTrue("ink2 on $field", GlassMath.contrastRatio(FlitValues.Ink2, field) >= 4.5)
            assertTrue("ink3 on $field", GlassMath.contrastRatio(FlitValues.Ink3, field) >= 3.0)
        }
    }

    @Test
    fun every_dark_text_tone_clears_four_and_a_half_on_every_bloom() {
        val blooms = listOf(
            FlitValues.NightBloomAccent to FlitValues.NightBloomAccentAlpha,
            FlitValues.NightBloomCool to FlitValues.NightBloomCoolAlpha,
            FlitValues.NightBloomWarm to FlitValues.NightBloomWarmAlpha,
        )
        for ((bloom, alpha) in blooms) {
            val glass = GlassMath.blend(
                white,
                GlassMath.blend(bloom, FlitValues.NightGround, alpha),
                FlitValues.NightPanelFillAlpha,
            )
            assertTrue("night ink", GlassMath.contrastRatio(FlitValues.NightInk, glass) >= 4.5)
            assertTrue("night ink2", GlassMath.contrastRatio(FlitValues.NightInk2, glass) >= 4.5)
            assertTrue("night ink3", GlassMath.contrastRatio(FlitValues.NightInk3, glass) >= 3.0)
        }
    }

    @Test
    fun nested_radii_are_the_parent_minus_the_gap() {
        assertEquals(24.dp, innerRadius(32.dp, 8.dp))
        assertEquals(18.dp, innerRadius(24.dp, 6.dp))
        assertEquals(0.dp, innerRadius(8.dp, 12.dp))
    }

    @Test
    fun collapse_runs_from_zero_to_one_over_the_range() {
        assertEquals(0f, GlassMath.collapseProgress(0, 0, 48), 0.001f)
        assertEquals(0.5f, GlassMath.collapseProgress(0, 24, 48), 0.001f)
        assertEquals(1f, GlassMath.collapseProgress(0, 48, 48), 0.001f)
        assertEquals(1f, GlassMath.collapseProgress(0, 96, 48), 0.001f)
    }

    @Test
    fun collapse_is_complete_once_the_list_has_scrolled_past_the_first_row() {
        assertEquals(1f, GlassMath.collapseProgress(1, 0, 48), 0.001f)
        assertEquals(0f, GlassMath.collapseProgress(0, 30, 0), 0.001f)
    }

    @Test
    fun a_column_that_fits_never_collapses_and_a_scrolled_one_does() {
        assertEquals(0f, GlassMath.collapseProgress(ScrollState(0), 48), 0.001f)
        assertEquals(0.5f, GlassMath.collapseProgress(ScrollState(24), 48), 0.001f)
        assertEquals(1f, GlassMath.collapseProgress(ScrollState(48), 48), 0.001f)
        assertEquals(1f, GlassMath.collapseProgress(ScrollState(96), 48), 0.001f)
        assertEquals(0f, GlassMath.collapseProgress(ScrollState(24), 0), 0.001f)
    }

    @Test
    fun stagger_stops_growing_after_six_items() {
        assertEquals(0L, GlassMath.staggerDelay(0))
        assertEquals(120L, GlassMath.staggerDelay(3))
        assertEquals(240L, GlassMath.staggerDelay(6))
        assertEquals(240L, GlassMath.staggerDelay(40))
    }

    @Test
    fun a_ring_leaves_the_disc_at_ninety_two_and_ends_at_the_square() {
        assertEquals(92f, GlassMath.beaconRing(0f), 0.001f)
        assertEquals(126f, GlassMath.beaconRing(0.5f), 0.001f)
        assertEquals(160f, GlassMath.beaconRing(1f), 0.001f)
        // A phase outside the cycle is clamped rather than drawn off the square.
        assertEquals(92f, GlassMath.beaconRing(-0.2f), 0.001f)
        assertEquals(160f, GlassMath.beaconRing(1.4f), 0.001f)
    }

    @Test
    fun a_ring_never_gets_brighter_as_it_fades_out() {
        val rim = GlassMath.beaconRingAlpha(0f)
        val middle = GlassMath.beaconRingAlpha(0.5f)
        val edge = GlassMath.beaconRingAlpha(1f)
        assertTrue("$rim $middle $edge", rim > middle && middle > edge)
        assertTrue(rim > 0f)
        assertEquals(0f, edge, 0.001f)
    }

    @Test
    fun a_receive_fraction_never_claims_more_than_landed() {
        assertEquals(0f, GlassMath.receiveFraction(0, 0), 0.001f)
        assertEquals(0f, GlassMath.receiveFraction(12, 0), 0.001f)
        assertEquals(0.42f, GlassMath.receiveFraction(42, 100), 0.001f)
        assertEquals(1f, GlassMath.receiveFraction(100, 100), 0.001f)
        assertEquals(1f, GlassMath.receiveFraction(120, 100), 0.001f)
    }

    @Test
    fun the_saved_line_counts_files_in_the_singular_and_the_plural() {
        assertEquals("Saved \u00b7 3 files", GlassMath.savedLine(3))
        assertEquals("Saved \u00b7 1 file", GlassMath.savedLine(1))
        assertEquals("Saved \u00b7 0 files", GlassMath.savedLine(0))
    }

    @Test
    fun the_saved_line_names_text_without_calling_it_a_file() {
        assertEquals("Received \u00b7 1 text", GlassMath.savedLine(0, 1))
        assertEquals("Received \u00b7 2 texts", GlassMath.savedLine(0, 2))
        assertEquals("Received \u00b7 1 file and 1 text", GlassMath.savedLine(1, 1))
        assertEquals("Received \u00b7 2 files and 3 texts", GlassMath.savedLine(2, 3))
    }

    @Test
    fun dock_index_takes_the_left_boundary_and_clamps_both_edges() {
        val inset = 6f
        val slot = 100f
        assertEquals(0, GlassMath.dockIndex(inset, inset, slot, 3))
        assertEquals(0, GlassMath.dockIndex(-40f, inset, slot, 3))
        assertEquals(0, GlassMath.dockIndex(inset + slot - 0.01f, inset, slot, 3))
        assertEquals(1, GlassMath.dockIndex(inset + slot, inset, slot, 3))
        assertEquals(2, GlassMath.dockIndex(inset + slot * 2.5f, inset, slot, 3))
        assertEquals(2, GlassMath.dockIndex(inset + slot * 3f, inset, slot, 3))
        assertEquals(2, GlassMath.dockIndex(inset + slot * 9f, inset, slot, 3))
    }

    @Test
    fun dock_index_survives_an_empty_bar() {
        assertEquals(0, GlassMath.dockIndex(120f, 6f, 0f, 3))
        assertEquals(0, GlassMath.dockIndex(120f, 6f, 90f, 0))
    }

    @Test
    fun a_pull_past_the_cancel_line_is_a_cancel_and_a_spring_back_is_not() {
        assertTrue(GlassMath.dockCancel(-49f, 48f))
        assertTrue(GlassMath.dockCancel(-120f, 48f))
        assertEquals(false, GlassMath.dockCancel(-48f, 48f))
        assertEquals(false, GlassMath.dockCancel(-47f, 48f))
        assertEquals(false, GlassMath.dockCancel(20f, 48f))
    }
}
