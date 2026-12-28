package ragini.mobile.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val RaginiColorScheme = darkColorScheme(
    primary = RaginiColors.accent,
    onPrimary = RaginiColors.onAccent,
    primaryContainer = RaginiColors.accentDim,
    onPrimaryContainer = RaginiColors.paper,
    secondary = RaginiColors.accent2,
    onSecondary = RaginiColors.onAccent,
    secondaryContainer = RaginiColors.ink3,
    onSecondaryContainer = RaginiColors.paper,
    tertiary = RaginiColors.info,
    onTertiary = RaginiColors.bg,
    background = RaginiColors.bg,
    onBackground = RaginiColors.paper,
    surface = RaginiColors.card,
    onSurface = RaginiColors.paper,
    surfaceVariant = RaginiColors.cardAlt,
    onSurfaceVariant = RaginiColors.paperDim,
    surfaceTint = RaginiColors.card,
    surfaceContainerLowest = RaginiColors.bg,
    surfaceContainerLow = RaginiColors.card,
    surfaceContainer = RaginiColors.card,
    surfaceContainerHigh = RaginiColors.cardAlt,
    surfaceContainerHighest = RaginiColors.ink3,
    error = RaginiColors.bad,
    onError = RaginiColors.bg,
    errorContainer = RaginiColors.badSoft,
    onErrorContainer = RaginiColors.badText,
    outline = RaginiColors.border2,
    outlineVariant = RaginiColors.border,
    scrim = RaginiColors.scrim,
)

private val RaginiTypography = Typography(
    headlineMedium = RaginiText.h1,
    titleLarge = RaginiText.h2,
    bodyLarge = RaginiText.body,
    bodyMedium = RaginiText.body,
    bodySmall = RaginiText.dim,
    labelSmall = RaginiText.label,
)

/** Always dark: the design has no light version. */
@Composable
fun RaginiTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = RaginiColorScheme,
        typography = RaginiTypography,
        content = content,
    )
}
