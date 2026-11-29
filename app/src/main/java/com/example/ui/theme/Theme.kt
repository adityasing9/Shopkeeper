package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = EmeraldDeep,
    onPrimary = Color.White,
    primaryContainer = EmeraldSoftContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = TerracottaPrimary,
    onSecondary = Color.White,
    secondaryContainer = TerracottaContainer,
    onSecondaryContainer = TerracottaOnContainer,
    tertiary = BrassGold,
    onTertiary = Color.White,
    tertiaryContainer = BrassContainer,
    onTertiaryContainer = BrassOnContainer,
    background = IvoryBackground,
    onBackground = EspressoInk,
    surface = WarmSurface,
    onSurface = EspressoInk,
    surfaceVariant = WarmSurfaceVariant,
    onSurfaceVariant = MutedStone,
    surfaceContainerLowest = WarmSurface,
    surfaceContainerLow = Color(0xFFFCF9F5),
    surfaceContainer = Color(0xFFF6F1E8),
    surfaceContainerHigh = WarmSurfaceVariant,
    outline = WarmOutline,
    outlineVariant = WarmOutlineVariant,
    error = AlertCrimson,
    onError = Color.White,
    errorContainer = AlertCrimsonContainer,
    onErrorContainer = AlertOnContainer
)

private val DarkColorScheme = darkColorScheme(
    primary = SageMint,
    onPrimary = SageMintOnPrimary,
    primaryContainer = SageContainer,
    onPrimaryContainer = SageOnContainer,
    secondary = AmberTerracottaDark,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberContainerDark,
    onSecondaryContainer = AmberOnContainerDark,
    tertiary = GoldLightDark,
    onTertiary = Color(0xFF2F2205),
    tertiaryContainer = GoldContainerDark,
    onTertiaryContainer = GoldOnContainerDark,
    background = ForestObsidian,
    onBackground = WarmOffWhite,
    surface = PineSurface,
    onSurface = WarmOffWhite,
    surfaceVariant = PineSurfaceVariant,
    onSurfaceVariant = MutedSageText,
    surfaceContainerLowest = Color(0xFF0C1210),
    surfaceContainerLow = Color(0xFF141E1A),
    surfaceContainer = PineSurface,
    surfaceContainerHigh = PineSurfaceVariant,
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkError,
    onError = Color(0xFF4E0E0E),
    errorContainer = DarkErrorContainer,
    onErrorContainer = DarkOnErrorContainer
)

val ShopKeepShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun ShopKeepTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = ShopKeepTypography,
        shapes = ShopKeepShapes,
        content = content
    )
}
