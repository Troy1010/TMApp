package tmapp

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Material 3 colors derived from the BudgetValue green and teal palette. */
object BudgetValueTheme {
    val caption = java.awt.Color(0x1D211E)
    val captionText = java.awt.Color(0xE1E5E0)

    private val colors = darkColorScheme(
        primary = Color(0xFF8DDD88),
        onPrimary = Color(0xFF00390B),
        primaryContainer = Color(0xFF1D5221),
        onPrimaryContainer = Color(0xFFA9F5A4),
        secondary = Color(0xFF7AD9CD),
        onSecondary = Color(0xFF003731),
        secondaryContainer = Color(0xFF005048),
        onSecondaryContainer = Color(0xFF96F6EA),
        background = Color(0xFF101512),
        onBackground = Color(0xFFE1E5E0),
        surface = Color(0xFF191E1A),
        onSurface = Color(0xFFE1E5E0),
        surfaceVariant = Color(0xFF414941),
        onSurfaceVariant = Color(0xFFC1C9C0),
        surfaceContainerLow = Color(0xFF1D221E),
        surfaceContainer = Color(0xFF222823),
        surfaceContainerHigh = Color(0xFF2D332E),
        outline = Color(0xFF8B948B),
        outlineVariant = Color(0xFF414941),
        error = Color(0xFFFFB4AB)
    )

    @Composable
    fun Apply(content: @Composable () -> Unit) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}
