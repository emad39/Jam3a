package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val MajlisLightColors = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoft,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = GoldAntique,
    onSecondary = Color.White,
    secondaryContainer = GoldSoft,
    onSecondaryContainer = GoldDark,
    tertiary = ChoiceTeal,
    onTertiary = Color.White,
    background = SandBackground,
    onBackground = InkDark,
    surface = SandSurface,
    onSurface = InkDark,
    surfaceVariant = SandSurfaceVariant,
    onSurfaceVariant = InkMuted,
    outline = SandOutline,
    outlineVariant = SandSurfaceVariant,
    error = ErrorTerracotta,
    onError = Color.White,
    errorContainer = ErrorContainer,
    onErrorContainer = ErrorTerracotta
)

private val MajlisDarkColors = darkColorScheme(
    primary = GoldBright,
    onPrimary = EmeraldOnContainer,
    primaryContainer = EmeraldMedium,
    onPrimaryContainer = SandSurface,
    secondary = GoldAntique,
    onSecondary = EmeraldOnContainer,
    secondaryContainer = Color(0xFF3E3014),
    onSecondaryContainer = GoldSoft,
    tertiary = Color(0xFF7FC4DC),
    onTertiary = Color(0xFF0A2A36),
    background = NightEmeraldBg,
    onBackground = NightSandText,
    surface = NightEmeraldSurface,
    onSurface = NightSandText,
    surfaceVariant = NightEmeraldSurfaceVariant,
    onSurfaceVariant = NightSandMuted,
    outline = Color(0xFF355548),
    outlineVariant = Color(0xFF233E33),
    error = Color(0xFFF28B82),
    onError = Color(0xFF5A120C),
    errorContainer = Color(0xFF5A1D18),
    onErrorContainer = Color(0xFFFADAD7)
)

private val MajlisShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun MajlisTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MajlisDarkColors else MajlisLightColors

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = MajlisTypography,
            shapes = MajlisShapes,
            content = content
        )
    }
}
