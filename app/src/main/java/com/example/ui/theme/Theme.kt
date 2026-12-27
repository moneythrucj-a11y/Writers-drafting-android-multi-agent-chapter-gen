package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = ChampagnePrimary,
    onPrimary = ChampagneOnPrimary,
    primaryContainer = ChampagneContainer,
    onPrimaryContainer = ChampagneOnContainer,
    secondary = CopperSecondary,
    onSecondary = CopperOnSecondary,
    secondaryContainer = CopperContainer,
    onSecondaryContainer = CopperOnContainer,
    tertiary = EmeraldTertiary,
    onTertiary = EmeraldOnTertiary,
    tertiaryContainer = EmeraldContainer,
    onTertiaryContainer = EmeraldOnContainer,
    background = MidnightBackground,
    onBackground = MidnightText,
    surface = MidnightSurface,
    onSurface = MidnightText,
    surfaceVariant = MidnightContainerHigh,
    onSurfaceVariant = MidnightMuted,
    surfaceContainerLowest = MidnightBackground,
    surfaceContainerLow = MidnightSurface,
    surfaceContainer = MidnightCard,
    surfaceContainerHigh = MidnightContainerHigh,
    surfaceContainerHighest = MidnightContainerHighest,
    outline = MidnightOutline,
    outlineVariant = MidnightOutlineVariant,
    error = CrimsonErrorContainer,
    onError = CrimsonOnErrorContainer,
    errorContainer = CrimsonError,
    onErrorContainer = CrimsonErrorContainer
)

private val LightColorScheme = lightColorScheme(
    primary = InkPrimary,
    onPrimary = InkOnPrimary,
    primaryContainer = InkPrimaryContainer,
    onPrimaryContainer = InkOnPrimaryContainer,
    secondary = AmberSecondary,
    onSecondary = AmberOnSecondary,
    secondaryContainer = AmberContainer,
    onSecondaryContainer = AmberOnContainer,
    tertiary = SageTertiary,
    onTertiary = SageOnTertiary,
    tertiaryContainer = SageContainer,
    onTertiaryContainer = SageOnContainer,
    background = ParchmentBackground,
    onBackground = CharcoalText,
    surface = ParchmentSurface,
    onSurface = CharcoalText,
    surfaceVariant = LinenContainer,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = AlabasterCard,
    surfaceContainerLow = ParchmentBackground,
    surfaceContainer = AlabasterCard,
    surfaceContainerHigh = LinenContainer,
    surfaceContainerHighest = LinenContainerHigh,
    outline = ParchmentOutline,
    outlineVariant = ParchmentOutlineVariant,
    error = CrimsonError,
    onError = AlabasterCard,
    errorContainer = CrimsonErrorContainer,
    onErrorContainer = CrimsonOnErrorContainer
)

val QuillShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun QuillForgeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = QuillShapes,
        content = content
    )
}
