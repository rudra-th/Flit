package dev.flit.android.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.flit.android.ThemeMode

/**
 * How the app is painted. Stored by name, never by index, so a setting written
 * by this build still means the same thing after a rename or a reorder.
 */
object Design {
    /** Flit's own frosted glass, the same on every phone. */
    const val DEFAULT = "default"

    /** The wallpaper's colours, on Android 12 and later. */
    const val MATERIAL_YOU = "material"
}

/**
 * One face, the one the phone already draws: the system sans. Flit is a
 * utility that looks like it belongs to the device, so the hierarchy comes
 * from weight, size and tracking rather than a bundled display face.
 */
private val Sans = FontFamily.SansSerif

// The screens reach past Material's slots for a few tones. They stay resolved
// per mode here so a sheet, a lane and a card stay one palette.
private val LocalFlitColors = staticCompositionLocalOf { lightExtraColors() }

private val LocalGlassColors = staticCompositionLocalOf { lightGlassColors() }

/** The person's own reduced-motion answer, ORed with the animator scale. */
internal val LocalReduceMotion = staticCompositionLocalOf { false }

/** The tones the screens reach for beyond Material's slots, resolved by mode. */
private fun lightExtraColors() = FlitColors(
    ink2 = Color(FlitValues.Ink2),
    ink3 = Color(FlitValues.Ink3),
    line = Color(FlitValues.Line),
    card = Color.White,
    raised = Color(0xFFEDEFF2),
    paper = Color(FlitValues.Ground),
    accentSoft = Color(FlitValues.Accent).copy(alpha = FlitValues.AccentWashAlpha),
    dangerSoft = Color(FlitValues.DangerSoft),
    caution = Color(FlitValues.Caution),
)

private fun nightExtraColors() = FlitColors(
    ink2 = Color(FlitValues.NightInk2),
    ink3 = Color(FlitValues.NightInk3),
    line = Color(FlitValues.NightLine),
    card = Color(0xFF161A1E),
    raised = Color(0xFF1D2227),
    paper = Color(FlitValues.NightGround),
    accentSoft = Color(FlitValues.NightAccent).copy(alpha = FlitValues.NightAccentWashAlpha),
    dangerSoft = Color(FlitValues.NightDangerSoft),
    caution = Color(FlitValues.NightCaution),
)

private fun lightGlassColors() = glassColors(
    ground = Color(FlitValues.Ground),
    bloomA = Color(FlitValues.BloomAccent),
    bloomB = Color(FlitValues.BloomCool),
    bloomC = Color(FlitValues.BloomWarm),
    dark = false,
)

private fun nightGlassColors() = glassColors(
    ground = Color(FlitValues.NightGround),
    bloomA = Color(FlitValues.NightBloomAccent),
    bloomB = Color(FlitValues.NightBloomCool),
    bloomC = Color(FlitValues.NightBloomWarm),
    dark = true,
)

/** Colours the screens need beyond Material's slots. */
data class FlitColors(
    val ink2: Color,
    val ink3: Color,
    val line: Color,
    val card: Color,
    val raised: Color,
    val paper: Color,
    val accentSoft: Color,
    val dangerSoft: Color,
    val caution: Color,
)

object FlitPalette {
    val colors: FlitColors
        @Composable get() = LocalFlitColors.current
}

object FlitGlassPalette {
    val colors: GlassColors
        @Composable get() = LocalGlassColors.current
}

private fun glassColors(
    ground: Color,
    bloomA: Color,
    bloomB: Color,
    bloomC: Color,
    dark: Boolean,
): GlassColors = GlassColors(
    ground = ground,
    bloomA = bloomA.copy(
        alpha = if (dark) FlitValues.NightBloomAccentAlpha else FlitValues.BloomAccentAlpha,
    ),
    bloomB = bloomB.copy(
        alpha = if (dark) FlitValues.NightBloomCoolAlpha else FlitValues.BloomCoolAlpha,
    ),
    bloomC = bloomC.copy(
        alpha = if (dark) FlitValues.NightBloomWarmAlpha else FlitValues.BloomWarmAlpha,
    ),
    chromeFill = Color.White.copy(
        alpha = if (dark) FlitValues.NightChromeFillAlpha else FlitValues.ChromeFillAlpha,
    ),
    panelFill = Color.White.copy(
        alpha = if (dark) FlitValues.NightPanelFillAlpha else FlitValues.PanelFillAlpha,
    ),
    sheetFill = Color.White.copy(
        alpha = if (dark) FlitValues.NightSheetFillAlpha else FlitValues.SheetFillAlpha,
    ),
    lensFill = Color.White.copy(
        alpha = if (dark) FlitValues.NightLensFillAlpha else FlitValues.LensFillAlpha,
    ),
    highContrastFill = if (dark) {
        Color(FlitValues.NightGround).copy(alpha = FlitValues.HighContrastFillAlpha)
    } else {
        Color.White.copy(alpha = FlitValues.HighContrastFillAlpha)
    },
    sheenTop = Color.White.copy(
        alpha = if (dark) FlitValues.NightGlassSheenTopAlpha else FlitValues.GlassSheenTopAlpha,
    ),
    sheenBottom = Color.White.copy(
        alpha = if (dark) {
            FlitValues.NightGlassSheenBottomAlpha
        } else {
            FlitValues.GlassSheenBottomAlpha
        },
    ),
    edgeTop = Color.White.copy(
        alpha = if (dark) FlitValues.NightEdgeTopAlpha else FlitValues.EdgeTopAlpha,
    ),
    edgeBottom = if (dark) {
        Color.White.copy(alpha = FlitValues.NightEdgeBottomAlpha)
    } else {
        Color.Black.copy(alpha = FlitValues.EdgeBottomAlpha)
    },
    shadowContact = Color.Black.copy(
        alpha = if (dark) FlitValues.NightShadowContactAlpha else FlitValues.ShadowContactAlpha,
    ),
    shadowAmbient = Color.Black.copy(
        alpha = if (dark) FlitValues.NightShadowAmbientAlpha else FlitValues.ShadowAmbientAlpha,
    ),
    scrim = Color.Black.copy(alpha = FlitValues.ScrimAlpha),
)

@Composable
fun FlitTheme(
    design: String = Design.DEFAULT,
    mode: String = ThemeMode.SYSTEM,
    reduceMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    val systemDark = isSystemInDarkTheme()
    // Follow the phone unless the person said otherwise; a mode this build
    // does not know is the phone's answer, not a reason to guess.
    val dark = when (mode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        else -> systemDark
    }
    val context = LocalContext.current

    // Dynamic colour is an Android 12 promise, not a Compose one: asking for it
    // on an older phone would throw, so the setting degrades to Flit's own
    // palette instead of taking the screen down with it.
    val dynamic = design == Design.MATERIAL_YOU &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    val scheme = if (dynamic) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else if (dark) {
        darkColorScheme(
            primary = Color(FlitValues.NightAccent),
            onPrimary = Color(0xFF06231B),
            background = Color(FlitValues.NightGround),
            onBackground = Color(FlitValues.NightInk),
            surface = Color(0xFF161A1E),
            onSurface = Color(FlitValues.NightInk),
            surfaceVariant = Color(0xFF1D2227),
            onSurfaceVariant = Color(FlitValues.NightInk2),
            outline = Color(FlitValues.NightLine),
            error = Color(FlitValues.NightDanger),
            onError = Color(0xFF2B0F0C),
            errorContainer = Color(FlitValues.NightDangerSoft),
        )
    } else {
        lightColorScheme(
            primary = Color(FlitValues.Accent),
            onPrimary = Color.White,
            background = Color(FlitValues.Ground),
            onBackground = Color(FlitValues.Ink),
            surface = Color.White,
            onSurface = Color(FlitValues.Ink),
            surfaceVariant = Color(0xFFEDEFF2),
            onSurfaceVariant = Color(FlitValues.Ink2),
            outline = Color(FlitValues.Line),
            error = Color(FlitValues.Danger),
            onError = Color.White,
            errorContainer = Color(FlitValues.DangerSoft),
        )
    }

    val extra = if (dark) nightExtraColors() else lightExtraColors()

    val glass = if (dynamic) {
        glassColors(
            ground = scheme.background,
            bloomA = scheme.primary,
            bloomB = scheme.tertiary,
            bloomC = scheme.secondary,
            dark = dark,
        )
    } else if (dark) {
        nightGlassColors()
    } else {
        lightGlassColors()
    }

    CompositionLocalProvider(
        LocalFlitColors provides extra,
        LocalGlassColors provides glass,
        LocalReduceMotion provides reduceMotion,
        // MaterialTheme alone leaves the default content colour black, which
        // is invisible on the night ground: every text without an explicit
        // colour is painted with this.
        LocalContentColor provides scheme.onBackground,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography(
                // Display: the name at the top of Settings, a panel's title.
                displaySmall = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 34.sp,
                    lineHeight = 40.sp,
                    letterSpacing = (-0.8).sp,
                ),
                // Title: a panel's own headline, a sheet's title.
                titleLarge = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 24.sp,
                    lineHeight = 30.sp,
                    letterSpacing = (-0.5).sp,
                ),
                // Headline: the state word of a transfer, a card's name.
                headlineSmall = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    letterSpacing = (-0.2).sp,
                ),
                // A row's title over body size, so a list stays dense while its
                // names still carry weight.
                titleMedium = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.5.sp,
                    lineHeight = 23.sp,
                ),
                // Body: the sentence a person actually reads.
                bodyLarge = TextStyle(
                    fontFamily = Sans,
                    fontSize = 15.5.sp,
                    lineHeight = 23.sp,
                ),
                bodyMedium = TextStyle(
                    fontFamily = Sans,
                    fontSize = 15.5.sp,
                    lineHeight = 23.sp,
                ),
                // Footnote: sizes, counts, the sentence under a name.
                bodySmall = TextStyle(
                    fontFamily = Sans,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    letterSpacing = 0.1.sp,
                ),
                // Section headers and small row titles.
                titleSmall = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.3.sp,
                ),
                // Buttons and group headers.
                labelLarge = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.3.sp,
                ),
                labelMedium = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.3.sp,
                ),
                // Counts and timestamps.
                labelSmall = TextStyle(
                    fontFamily = Sans,
                    fontWeight = FontWeight.Medium,
                    fontSize = 10.5.sp,
                    lineHeight = 14.sp,
                    letterSpacing = 0.5.sp,
                ),
            ),
            content = content,
        )
    }
}
