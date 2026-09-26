package eth.arisaka.writer.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import eth.arisaka.writer.R
import androidx.compose.ui.unit.dp

private val WriterLightColors = lightColorScheme(
    primary = Color(0xFF3459A5),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF102C68),
    secondary = Color(0xFF56617B),
    secondaryContainer = Color(0xFFDEE6F9),
    onSecondaryContainer = Color(0xFF29354D),
    background = Color(0xFFF8FAFF),
    onBackground = Color(0xFF1B1D24),
    surface = Color(0xFFF8FAFF),
    onSurface = Color(0xFF1B1D24),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F4FC),
    surfaceContainer = Color(0xFFEAEFFA),
    onSurfaceVariant = Color(0xFF505663),
    outline = Color(0xFF737987),
)

private val WriterDarkColors = darkColorScheme(
    primary = Color(0xFFB4C5FF),
    onPrimary = Color(0xFF082D74),
    primaryContainer = Color(0xFF24468D),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFFC0C8DF),
    secondaryContainer = Color(0xFF3C465F),
    onSecondaryContainer = Color(0xFFDEE6F9),
    background = Color(0xFF11131A),
    onBackground = Color(0xFFE4E7F0),
    surface = Color(0xFF11131A),
    onSurface = Color(0xFFE4E7F0),
    surfaceContainerLowest = Color(0xFF0C0E14),
    surfaceContainerLow = Color(0xFF191D27),
    surfaceContainer = Color(0xFF222734),
    onSurfaceVariant = Color(0xFFC1C6D3),
    outline = Color(0xFF8B919F),
)

/** Bundled because some Android skins map the system monospace font to a proportional one. */
val CodeFont = FontFamily(Font(R.font.jetbrains_mono))

/** An editor shows code as written: `=>` must not turn into an arrow glyph. */
const val NO_LIGATURES = "calt 0, liga 0"

@Composable
fun WriterTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) WriterDarkColors else WriterLightColors,
        shapes = Shapes(
            small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
            large = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
        ),
        content = content,
    )
}
