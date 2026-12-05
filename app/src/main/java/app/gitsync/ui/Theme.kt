package app.gitsync.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** Palette ported from the GitLab-style HTML mockup. */
@Immutable
data class Pal(
    val bgApp: Color, val bgSurface: Color, val bgRaised: Color,
    val border: Color, val borderStrong: Color,
    val text: Color, val muted: Color,
    val accent: Color, val ok: Color, val warn: Color, val danger: Color,
    val dark: Boolean,
)

val DarkPal = Pal(
    Color(0xFF141414), Color(0xFF1F1F1F), Color(0xFF2B2B2B),
    Color(0xFF3B3B3B), Color(0xFF5A5A5A),
    Color(0xFFECECEF), Color(0xFFA4A3A8),
    Color(0xFF1F75CB), Color(0xFF108548), Color(0xFFC17D10), Color(0xFFDD2B0E), true,
)

val LightPal = Pal(
    Color(0xFFFBFAFD), Color(0xFFFFFFFF), Color(0xFFF0F0F0),
    Color(0xFFDCDCDE), Color(0xFFBFBFC3),
    Color(0xFF333238), Color(0xFF737278),
    Color(0xFF1F75CB), Color(0xFF108548), Color(0xFFC17D10), Color(0xFFDD2B0E), false,
)

val LocalPal = staticCompositionLocalOf { DarkPal }

@Composable
fun pal(): Pal = LocalPal.current

@Composable
fun GitsyncTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) DarkPal else LightPal
    val scheme = if (dark) {
        darkColorScheme(
            primary = p.accent, background = p.bgApp, surface = p.bgSurface,
            onSurface = p.text, onBackground = p.text, surfaceVariant = p.bgRaised,
            onSurfaceVariant = p.muted, outline = p.border,
        )
    } else {
        lightColorScheme(
            primary = p.accent, background = p.bgApp, surface = p.bgSurface,
            onSurface = p.text, onBackground = p.text, surfaceVariant = p.bgRaised,
            onSurfaceVariant = p.muted, outline = p.border,
        )
    }
    CompositionLocalProvider(LocalPal provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
