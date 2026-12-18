package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Immutable
data class NetSwitchSemanticColors(
    val wifiAccent: Color,
    val wifiContainer: Color,
    val mobileAccent: Color,
    val mobileContainer: Color,
    val autoAccent: Color,
    val autoContainer: Color,
    val blockedAccent: Color,
    val blockedContainer: Color,
)

val LocalNetSwitchColors = staticCompositionLocalOf {
    NetSwitchSemanticColors(
        wifiAccent = ElectricCobalt,
        wifiContainer = ElectricCobaltContainerDark,
        mobileAccent = EmeraldMint,
        mobileContainer = EmeraldMintContainerDark,
        autoAccent = AmberGold,
        autoContainer = AmberGoldContainerDark,
        blockedAccent = CoralCrimson,
        blockedContainer = CoralCrimsonContainerDark,
    )
}

private val DarkSemanticColors = NetSwitchSemanticColors(
    wifiAccent = ElectricCobalt,
    wifiContainer = ElectricCobaltContainerDark,
    mobileAccent = EmeraldMint,
    mobileContainer = EmeraldMintContainerDark,
    autoAccent = AmberGold,
    autoContainer = AmberGoldContainerDark,
    blockedAccent = CoralCrimson,
    blockedContainer = CoralCrimsonContainerDark,
)

private val LightSemanticColors = NetSwitchSemanticColors(
    wifiAccent = ElectricCobaltDeep,
    wifiContainer = ElectricCobaltContainerLight,
    mobileAccent = EmeraldMintDeep,
    mobileContainer = EmeraldMintContainerLight,
    autoAccent = AmberGoldDeep,
    autoContainer = AmberGoldContainerLight,
    blockedAccent = CoralCrimsonDeep,
    blockedContainer = CoralCrimsonContainerLight,
)

private val DarkColorScheme = darkColorScheme(
    primary = ElectricCobalt,
    onPrimary = Color(0xFF001C3B),
    primaryContainer = ElectricCobaltContainerDark,
    onPrimaryContainer = Color(0xFFD5E6FF),
    secondary = EmeraldMint,
    onSecondary = Color(0xFF00291C),
    secondaryContainer = EmeraldMintContainerDark,
    onSecondaryContainer = Color(0xFFB5FCE0),
    tertiary = AmberGold,
    onTertiary = Color(0xFF2B1B00),
    tertiaryContainer = AmberGoldContainerDark,
    onTertiaryContainer = Color(0xFFFFE4B5),
    error = CoralCrimson,
    onError = Color(0xFF3E000E),
    errorContainer = CoralCrimsonContainerDark,
    onErrorContainer = Color(0xFFFFD9DF),
    background = ObsidianBackground,
    onBackground = Color(0xFFEDF2FA),
    surface = ObsidianSurface,
    onSurface = Color(0xFFEDF2FA),
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = Color(0xFF9AA9BF),
    outline = ObsidianOutline,
    outlineVariant = Color(0xFF202D40),
)

private val LightColorScheme = lightColorScheme(
    primary = ElectricCobaltDeep,
    onPrimary = Color.White,
    primaryContainer = ElectricCobaltContainerLight,
    onPrimaryContainer = Color(0xFF072B66),
    secondary = EmeraldMintDeep,
    onSecondary = Color.White,
    secondaryContainer = EmeraldMintContainerLight,
    onSecondaryContainer = Color(0xFF003B27),
    tertiary = AmberGoldDeep,
    onTertiary = Color.White,
    tertiaryContainer = AmberGoldContainerLight,
    onTertiaryContainer = Color(0xFF3E2400),
    error = CoralCrimsonDeep,
    onError = Color.White,
    errorContainer = CoralCrimsonContainerLight,
    onErrorContainer = Color(0xFF4F0012),
    background = MistBackground,
    onBackground = Color(0xFF0F1A2A),
    surface = MistSurface,
    onSurface = Color(0xFF0F1A2A),
    surfaceVariant = MistSurfaceVariant,
    onSurfaceVariant = Color(0xFF516075),
    outline = MistOutline,
    outlineVariant = Color(0xFFDCE3EE),
)

private val NetSwitchShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun NetSwitchTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    CompositionLocalProvider(LocalNetSwitchColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = NetSwitchShapes,
            content = content,
        )
    }
}
