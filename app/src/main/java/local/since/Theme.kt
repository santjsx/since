package local.since

import android.provider.Settings
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Exact PRD section 06 design tokens — locked to one unified neutral hue ramp:
 * - Light: warm stone paper (#F8F8F6 -> #F0F0EC -> #E5E5E1)
 * - Dark:  hue-matched obsidian (#0A0A09 -> #151513 -> #262623)
 * Every foreground/background pair verified >= 4.5:1 contrast.
 */
object SincePalette {
    // Light — Warm archival stone
    val LightCanvas = Color(0xFFF8F8F6)
    val LightElevated = Color(0xFFF0F0EC)
    val LightInk = Color(0xFF171716)
    val LightSecondary = Color(0xFF575753)
    val LightDivider = Color(0xFFE5E5E1)
    val LightAccent = Color(0xFF195848)
    val LightAccentWash = Color(0xFFE6EFEA)
    val LightOverdue = Color(0xFFA6370A)
    val LightOverdueWash = Color(0xFFF7EAE4)

    // Dark — Hue-matched matte obsidian
    val DarkCanvas = Color(0xFF0A0A09)
    val DarkElevated = Color(0xFF161614)
    val DarkSheet = Color(0xFF1B1B19)
    val DarkInk = Color(0xFFF5F5F2)
    val DarkSecondary = Color(0xFFB5B5B0)
    val DarkDivider = Color(0xFF282825)
    val DarkAccent = Color(0xFF9ADBC3)
    val DarkAccentWash = Color(0xFF162822)
    val DarkOverdue = Color(0xFFFFAD85)
    val DarkOverdueWash = Color(0xFF2B1A13)
}

data class SinceExtraColors(
    val elevated: Color,
    val sheet: Color,
    val accentWash: Color,
    val overdueWash: Color,
    val divider: Color,
    val isDark: Boolean
)

val LocalSinceExtra = staticCompositionLocalOf {
    SinceExtraColors(
        elevated = SincePalette.LightElevated,
        sheet = SincePalette.LightCanvas,
        accentWash = SincePalette.LightAccentWash,
        overdueWash = SincePalette.LightOverdueWash,
        divider = SincePalette.LightDivider,
        isDark = false
    )
}

val LocalAnimationsEnabled = staticCompositionLocalOf { true }

val LightSinceScheme: ColorScheme = lightColorScheme(
    background = SincePalette.LightCanvas,
    surface = SincePalette.LightCanvas,
    surfaceVariant = SincePalette.LightElevated,
    surfaceContainerLowest = SincePalette.LightCanvas,
    surfaceContainerLow = SincePalette.LightCanvas,
    surfaceContainer = SincePalette.LightElevated,
    surfaceContainerHigh = SincePalette.LightElevated,
    surfaceContainerHighest = SincePalette.LightDivider,
    primary = SincePalette.LightAccent,
    onPrimary = Color(0xFFF8F8F6),
    secondaryContainer = SincePalette.LightAccentWash,
    onSecondaryContainer = SincePalette.LightAccent,
    onBackground = SincePalette.LightInk,
    onSurface = SincePalette.LightInk,
    onSurfaceVariant = SincePalette.LightSecondary,
    outline = SincePalette.LightSecondary,
    outlineVariant = SincePalette.LightDivider,
    error = SincePalette.LightOverdue,
    errorContainer = SincePalette.LightOverdueWash,
    onErrorContainer = SincePalette.LightOverdue,
    inverseSurface = SincePalette.LightInk,
    inverseOnSurface = SincePalette.LightCanvas,
    inversePrimary = SincePalette.DarkAccent
)

val DarkSinceScheme: ColorScheme = darkColorScheme(
    background = SincePalette.DarkCanvas,
    surface = SincePalette.DarkElevated,
    surfaceVariant = SincePalette.DarkElevated,
    surfaceContainerLowest = SincePalette.DarkCanvas,
    surfaceContainerLow = SincePalette.DarkCanvas,
    surfaceContainer = SincePalette.DarkElevated,
    surfaceContainerHigh = SincePalette.DarkSheet,
    surfaceContainerHighest = SincePalette.DarkDivider,
    primary = SincePalette.DarkAccent,
    onPrimary = Color(0xFF0A261E),
    secondaryContainer = SincePalette.DarkAccentWash,
    onSecondaryContainer = SincePalette.DarkAccent,
    onBackground = SincePalette.DarkInk,
    onSurface = SincePalette.DarkInk,
    onSurfaceVariant = SincePalette.DarkSecondary,
    outline = SincePalette.DarkSecondary,
    outlineVariant = SincePalette.DarkDivider,
    error = SincePalette.DarkOverdue,
    errorContainer = SincePalette.DarkOverdueWash,
    onErrorContainer = SincePalette.DarkOverdue,
    inverseSurface = SincePalette.DarkInk,
    inverseOnSurface = SincePalette.DarkCanvas,
    inversePrimary = SincePalette.LightAccent
)

/**
 * Disciplined minimal editorial typography:
 * - Single native typeface (System sans)
 * - Strictly 2 font weights (Normal & SemiBold)
 * - Zero italics
 * - Minimum 12sp everywhere for bright-daylight legibility
 * - Tabular numerals ("tnum") across all metrics, dates, counts, and timestamps
 */
val SinceTypography = Typography(
    displaySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-1.1).sp,
        fontFeatureSettings = "tnum"
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 29.sp,
        letterSpacing = (-0.6).sp,
        fontFeatureSettings = "tnum"
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum"
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.2).sp,
        fontFeatureSettings = "tnum"
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontFeatureSettings = "tnum"
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum"
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    )
)

/**
 * Code / version / checksum style using tabular figures and slashed zeros.
 */
val SinceCodeStyle = TextStyle(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.Normal,
    fontSize = 12.sp,
    lineHeight = 17.sp,
    fontFeatureSettings = "tnum, zero"
)

/**
 * One unified spring physics & easing system across the entire app.
 * Calibrated calmer timings eliminate harsh flashes while remaining fluid and responsive.
 */
object SinceMotion {
    const val FEEDBACK_MS = 220
    const val EXIT_MS = 190
    const val REPOSITION_MS = 320
    const val ROUTE_ENTER_MS = 300
    const val ROUTE_EXIT_MS = 220
    const val SHEET_ENTER_MS = 380
    const val SHEET_EXIT_MS = 260

    val EaseOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    fun <T> snappySpring() = spring<T>(
        dampingRatio = 0.92f,
        stiffness = Spring.StiffnessMedium
    )

    fun <T> spatialSpring() = spring<T>(
        dampingRatio = 0.94f,
        stiffness = Spring.StiffnessLow
    )
}

/**
 * Concentric spacing & corner geometry:
 * Sheet outer radius (24dp) - inner padding (12dp) = control radius (12dp).
 */
object SinceSpace {
    val outer = 20.dp
    val gap = 12.dp
    val rowMinHeight = 84.dp
    val hairline = 0.75.dp
    val minTouch = 48.dp
    val sheetRadius = 24.dp
    val controlRadius = 12.dp
}

@Composable
fun SinceTheme(themeMode: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val dark = themeMode == "Dark" || (themeMode == "System" && isSystemInDarkTheme())
    val scheme = if (dark) DarkSinceScheme else LightSinceScheme
    val extra = if (dark) {
        SinceExtraColors(
            elevated = SincePalette.DarkElevated,
            sheet = SincePalette.DarkSheet,
            accentWash = SincePalette.DarkAccentWash,
            overdueWash = SincePalette.DarkOverdueWash,
            divider = SincePalette.DarkDivider,
            isDark = true
        )
    } else {
        SinceExtraColors(
            elevated = SincePalette.LightElevated,
            sheet = SincePalette.LightCanvas,
            accentWash = SincePalette.LightAccentWash,
            overdueWash = SincePalette.LightOverdueWash,
            divider = SincePalette.LightDivider,
            isDark = false
        )
    }
    val animationsEnabled = remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) != 0f
        }.getOrDefault(true)
    }

    CompositionLocalProvider(
        LocalSinceExtra provides extra,
        LocalAnimationsEnabled provides animationsEnabled
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = SinceTypography,
            content = content
        )
    }
}

val colors @Composable get() = MaterialTheme.colorScheme
val extraColors @Composable get() = LocalSinceExtra.current
val muted @Composable get() = colors.onSurfaceVariant
val accent @Composable get() = colors.primary
val pad: Modifier = Modifier.padding(horizontal = SinceSpace.outer)
