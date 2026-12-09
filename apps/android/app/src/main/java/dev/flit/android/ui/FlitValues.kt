package dev.flit.android.ui

/**
 * Every colour the phone paints, as plain ARGB, so the JVM can test it.
 *
 * The theme turns these into Compose colours; nothing here imports Compose.
 * That is the point: a colour that cannot be read by a unit test cannot be
 * proven to be legible, and the glass makes legibility the interesting part.
 */
object FlitValues {
    // Light. The ground is a deep porcelain rather than paper, so a white
    // sheet reads as a sheet and the blooms have somewhere to sit.
    val Ground = 0xFFE7ECEF.toInt()
    val BloomAccent = 0xFF0F7A58.toInt()
    val BloomCool = 0xFF4A7DFF.toInt()
    val BloomWarm = 0xFFC98B4B.toInt()
    val Ink = 0xFF14171B.toInt()
    val Ink2 = 0xFF3D454D.toInt()
    val Ink3 = 0xFF59626C.toInt()
    val Accent = 0xFF0B6B4F.toInt()
    val AccentBright = 0xFF18A578.toInt()
    val Danger = 0xFFB3261E.toInt()
    val DangerSoft = 0xFFFCEBE8.toInt()
    val Caution = 0xFF8A5A00.toInt()
    val Line = 0xFFD6DCE1.toInt()

    // Dark. Near-black, not grey: the glass is the only lit thing on it.
    val NightGround = 0xFF080A0C.toInt()
    val NightBloomAccent = 0xFF46CEA3.toInt()
    val NightBloomCool = 0xFF4C7DFF.toInt()
    val NightBloomWarm = 0xFFC98B4B.toInt()
    val NightInk = 0xFFF2F4F6.toInt()
    val NightInk2 = 0xFFAFB7C0.toInt()
    val NightInk3 = 0xFF8C969F.toInt()
    val NightAccent = 0xFF4FD6A9.toInt()
    val NightAccentBright = 0xFF6FE3BC.toInt()
    val NightDanger = 0xFFFF8A80.toInt()
    val NightDangerSoft = 0xFF3A1D1A.toInt()
    val NightCaution = 0xFFE0B15C.toInt()
    val NightLine = 0xFF2A2F36.toInt()

    // Alphas. A bloom is a colour diluted into the ground; a glass fill is a
    // white sheet over whatever the field already drew.
    const val BloomAccentAlpha = 0.15f
    const val BloomCoolAlpha = 0.09f
    const val BloomWarmAlpha = 0.13f
    const val NightBloomAccentAlpha = 0.13f
    const val NightBloomCoolAlpha = 0.08f
    const val NightBloomWarmAlpha = 0.05f

    const val ChromeFillAlpha = 0.66f
    const val PanelFillAlpha = 0.82f
    const val SheetFillAlpha = 0.90f
    const val LensFillAlpha = 0.94f
    const val NightChromeFillAlpha = 0.10f
    const val NightPanelFillAlpha = 0.075f
    const val NightSheetFillAlpha = 0.13f
    const val NightLensFillAlpha = 0.18f

    /** A selected row or device: the accent diluted into the glass. */
    const val AccentWashAlpha = 0.12f
    const val NightAccentWashAlpha = 0.18f

    /** A white wash across the top 40% of a panel, so glass has a light. */
    const val GlassSheenTopAlpha = 0.14f
    const val GlassSheenBottomAlpha = 0f
    const val NightGlassSheenTopAlpha = 0.14f
    const val NightGlassSheenBottomAlpha = 0f

    const val EdgeTopAlpha = 0.90f
    const val EdgeBottomAlpha = 0.10f
    const val NightEdgeTopAlpha = 0.10f
    const val NightEdgeBottomAlpha = 0.03f

    // Two shadows, not one: a tight contact and a wide ambient. Both are black
    // at these alphas; in the dark the lit edge is what carries the depth.
    const val ShadowContactAlpha = 0.12f
    const val ShadowAmbientAlpha = 0.06f
    const val NightShadowContactAlpha = 0.12f
    const val NightShadowAmbientAlpha = 0.06f
    const val InnerShadowAlpha = 0.04f

    /** Photographic grain, under the blooms, never animated. */
    const val GrainAlpha = 0.022f
    const val GrainSize = 64
    const val GrainSeed = 0x464C4954L

    const val HighContrastFillAlpha = 0.94f
    const val HighContrastBloomScale = 0.5f

    /** The dim behind a floating plate: enough to hold it, never enough to hide the app. */
    const val ScrimAlpha = 0.34f

    // The beacon. The disc is the lens; the square is the room its rings need,
    // and the numbers live here so the geometry is provable in a JVM test
    // rather than tuned by eye.
    const val BeaconDiscDp = 184
    const val BeaconSquareDp = 320
    const val BeaconRingStartDp = 92
    const val BeaconRingSpreadDp = 68
    const val BeaconRingAlpha = 0.22f
    const val BeaconRingPeriodMs = 3600
    const val BeaconBreathMs = 2400

    /** How long a landed receive holds its line before the rings resume. */
    const val BeaconSavedHoldMs = 2400L
}
