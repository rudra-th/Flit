package dev.flit.android.ui

/**
 * Every colour the phone paints, as plain ARGB, so the JVM can test it.
 *
 * The theme turns these into Compose colours; nothing here imports Compose.
 * That is the point: a colour that cannot be read by a unit test cannot be
 * proven to be legible, and the glass makes legibility the interesting part.
 */
object FlitValues {
    // Light. The ground is porcelain rather than paper: deep enough that a
    // white sheet reads as a sheet, not as more of the same wall.
    val Ground = 0xFFE4EAEE.toInt()
    val BloomAccent = 0xFF0B6B4F.toInt()
    val BloomCool = 0xFF4C7DFF.toInt()
    val BloomWarm = 0xFFCE9455.toInt()
    val Ink = 0xFF14161A.toInt()
    val Ink2 = 0xFF3C444C.toInt()
    val Ink3 = 0xFF4F5964.toInt()
    val Accent = 0xFF0B6B4F.toInt()
    val Danger = 0xFFB3261E.toInt()
    val DangerSoft = 0xFFFCEBE8.toInt()
    val Caution = 0xFF8A5A00.toInt()
    val Line = 0xFFD6DCE1.toInt()

    // Dark
    val NightGround = 0xFF0C0E11.toInt()
    val NightBloomAccent = 0xFF46CEA3.toInt()
    val NightBloomCool = 0xFF4C7DFF.toInt()
    val NightBloomWarm = 0xFFC9A227.toInt()
    val NightInk = 0xFFEDF0F3.toInt()
    val NightInk2 = 0xFFA5AEB7.toInt()
    val NightInk3 = 0xFF97A1AC.toInt()
    val NightAccent = 0xFF46CEA3.toInt()
    val NightDanger = 0xFFFF8A80.toInt()
    val NightDangerSoft = 0xFF3A1D1A.toInt()
    val NightCaution = 0xFFE0B15C.toInt()
    val NightLine = 0xFF2A2F36.toInt()

    // Alphas. A bloom is a colour diluted into the ground; a glass fill is a
    // white sheet over whatever the field already drew.
    const val BloomAccentAlpha = 0.16f
    const val BloomCoolAlpha = 0.12f
    const val BloomWarmAlpha = 0.09f
    const val NightBloomAccentAlpha = 0.14f
    const val NightBloomCoolAlpha = 0.10f
    const val NightBloomWarmAlpha = 0.07f
    const val ChromeFillAlpha = 0.62f
    const val PanelFillAlpha = 0.80f
    const val SheetFillAlpha = 0.90f
    const val NightChromeFillAlpha = 0.08f
    const val NightPanelFillAlpha = 0.06f
    const val NightSheetFillAlpha = 0.12f
    const val GlassSheenTopAlpha = 0.12f
    const val GlassSheenBottomAlpha = 0.02f
    const val NightGlassSheenTopAlpha = 0.03f
    const val NightGlassSheenBottomAlpha = 0f
    const val EdgeTopAlpha = 0.90f
    const val EdgeBottomAlpha = 0.10f
    const val NightEdgeTopAlpha = 0.10f
    const val NightEdgeBottomAlpha = 0.03f
    const val ShadowAlpha = 0.12f
    const val NightShadowAlpha = 0.45f
    const val HighContrastFillAlpha = 0.94f
}
