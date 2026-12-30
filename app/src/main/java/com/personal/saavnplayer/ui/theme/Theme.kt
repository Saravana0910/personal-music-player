package com.personal.saavnplayer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AmoledColorScheme = darkColorScheme(
    primary = MintAccent,
    onPrimary = MintOnAccent,
    primaryContainer = MintDimContainer,
    onPrimaryContainer = MintAccent,
    secondary = ResumeButtonBg,
    onSecondary = ResumeButtonContent,
    background = PureBlack,
    onBackground = TextPrimary,
    surface = CardSurface,
    onSurface = TextPrimary,
    surfaceVariant = CardSurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = SubtleCardBorder,
    outlineVariant = HairlineDivider,
    error = ErrorSoft
)

@Composable
fun PersonalMusicTheme(
    pureBlack: Boolean = true,
    content: @Composable () -> Unit
) {
    val scheme = if (pureBlack) AmoledColorScheme else AmoledColorScheme.copy(background = NearBlackBg)
    MaterialTheme(
        colorScheme = scheme,
        typography = AppTypography,
        content = content
    )
}
