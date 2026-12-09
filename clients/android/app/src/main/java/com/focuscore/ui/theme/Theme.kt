package com.focuscore.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * FocusCore's Material 3 theme.
 *
 * Dark mode uses an AMOLED pure-black canvas with elevated charcoal cards and
 * sheets and a calm periwinkle-blue accent. Light mode keeps FocusCore's warm
 * neutral paper identity while aligning typography, radii, and surface roles.
 */
private val LightColors = lightColorScheme(
    primary = Color(0xFF4A63B8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFE3E8F8),
    onPrimaryContainer = Color(0xFF1F2B52),
    secondary = Color(0xFF6B6D76),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFECEAE4),
    onSecondaryContainer = Color(0xFF1C1D20),
    tertiary = Color(0xFF3D7A68),
    onTertiary = Color(0xFFFFFFFF),
    background = Color(0xFFF6F5F2),
    onBackground = Color(0xFF1C1D20),
    surface = Color(0xFFF6F5F2),
    onSurface = Color(0xFF1C1D20),
    surfaceVariant = Color(0xFFECEAE4),
    onSurfaceVariant = Color(0xFF6B6D76),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF0EEEA),
    surfaceContainerHigh = Color(0xFFECEAE4),
    surfaceContainerHighest = Color(0xFFE4E2DB),
    outline = Color(0xFFA5A39C),
    outlineVariant = Color(0xFFE2E0DA),
    error = Color(0xFFB54A44),
    onError = Color(0xFFFFFFFF),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5674F4),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF1E2642),
    onPrimaryContainer = Color(0xFFDDE5FF),
    secondary = Color(0xFF8E8E95),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF212124),
    onSecondaryContainer = Color(0xFFF5F5F7),
    tertiary = Color(0xFF5BB59C),
    onTertiary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = Color(0xFFFFFFFF),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF212124),
    onSurfaceVariant = Color(0xFF8E8E95),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF1A1A1C),
    surfaceContainer = Color(0xFF151517),
    surfaceContainerHigh = Color(0xFF212124),
    surfaceContainerHighest = Color(0xFF2A2A2E),
    outline = Color(0xFF48484F),
    outlineVariant = Color(0xFF26262A),
    error = Color(0xFFE57373),
    onError = Color(0xFF2A0E0E),
)

/** Phase accents that are not part of Material's standard color roles. */
object FocusColors {
    private val breakLight = Color(0xFF3D7A68)
    private val breakDark = Color(0xFF5BB59C)
    private val breakSoftLight = Color(0xFFE3EFEA)
    private val breakSoftDark = Color(0x245BB59C)
    private val pauseLight = Color(0xFFB07D2B)
    private val pauseDark = Color(0xFFE0A952)
    private val pauseSoftLight = Color(0xFFF4ECDD)
    private val pauseSoftDark = Color(0x24E0A952)
    private val successLight = Color(0xFF3B7A57)
    private val successDark = Color(0xFF5CB88A)
    private val successSoftLight = Color(0xFFE3EFE7)
    private val successSoftDark = Color(0x245CB88A)
    private val errorLight = Color(0xFFB54A44)
    private val errorDark = Color(0xFFE57373)
    private val errorSoftLight = Color(0xFFF5E4E3)
    private val errorSoftDark = Color(0x24E57373)

    @Composable
    fun breakAccent(): Color = if (isSystemInDarkTheme()) breakDark else breakLight

    @Composable
    fun breakSoft(): Color = if (isSystemInDarkTheme()) breakSoftDark else breakSoftLight

    @Composable
    fun pauseAccent(): Color = if (isSystemInDarkTheme()) pauseDark else pauseLight

    @Composable
    fun pauseSoft(): Color = if (isSystemInDarkTheme()) pauseSoftDark else pauseSoftLight

    @Composable
    fun successAccent(): Color = if (isSystemInDarkTheme()) successDark else successLight

    @Composable
    fun successSoft(): Color = if (isSystemInDarkTheme()) successSoftDark else successSoftLight

    @Composable
    fun errorAccent(): Color = if (isSystemInDarkTheme()) errorDark else errorLight

    @Composable
    fun errorSoft(): Color = if (isSystemInDarkTheme()) errorSoftDark else errorSoftLight

    @Composable
    fun onAccent(): Color = if (isSystemInDarkTheme()) Color(0xFF0C0F17) else Color.White
}

private val AppTypography = Typography(
    headlineLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 36.sp,
        lineHeight = 42.sp,
        letterSpacing = (-0.7).sp,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.3).sp,
        fontFeatureSettings = "tnum",
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    labelSmall = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.4.sp,
        fontFeatureSettings = "tnum",
    ),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

/**
 * FocusCore's Material 3 theme.
 *
 * Preserves FocusCore's warm-paper light mode and AMOLED black dark mode; when
 * [dynamicColor] is enabled on Android 12+, only primary accent roles adapt.
 */
@Composable
fun FocusCoreTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val base = if (darkTheme) DarkColors else LightColors
    val colorScheme = if (dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val dynamic = if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        base.copy(
            primary = dynamic.primary,
            onPrimary = dynamic.onPrimary,
            primaryContainer = dynamic.primaryContainer,
            onPrimaryContainer = dynamic.onPrimaryContainer,
        )
    } else {
        base
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}
