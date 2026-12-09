package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val AirLinkDarkScheme = darkColorScheme(
    primary = Cyan400,
    onPrimary = Navy950,
    primaryContainer = Navy800,
    onPrimaryContainer = Cyan300,
    secondary = Sky400,
    onSecondary = Navy950,
    secondaryContainer = Navy850,
    onSecondaryContainer = TextPrimary,
    tertiary = Blue500,
    background = Navy950,
    onBackground = TextPrimary,
    surface = Navy900,
    onSurface = TextPrimary,
    surfaceVariant = Navy850,
    onSurfaceVariant = TextSecondary,
    outline = NavyBorder,
    error = Rose400,
    onError = Navy950
)

private val AirLinkShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun AirLinkXTheme(
    isArabic: Boolean = false,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = AirLinkDarkScheme,
        typography = airLinkTypography(isArabic),
        shapes = AirLinkShapes,
        content = content
    )
}
