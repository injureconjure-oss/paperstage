package app.paper.core.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import app.paper.backgrounds.Contrast
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape

/** Interface theme. Fully independent from per-note backgrounds. */
data class PaperPalette(
    val id: String, val name: String, val dark: Boolean,
    val surface: Color, val surfaceVariant: Color, val onSurface: Color,
    val muted: Color, val accent: Color, val onAccent: Color, val outline: Color
)

object PaperPalettes {
    val PaperWhite = PaperPalette("paper_white", "Paper White", false,
        Color(0xFFF7F4EE), Color(0xFFEDE8DD), Color(0xFF1F1B16), Color(0xFF7A7367), Color(0xFF3B4A5E), Color.White, Color(0xFFD9D2C3))
    val Midnight = PaperPalette("midnight", "Midnight", true,
        Color(0xFF0E1116), Color(0xFF181C23), Color(0xFFE8E6E1), Color(0xFF8B909A), Color(0xFF8FA6C4), Color(0xFF0E1116), Color(0xFF2A303A))
    val FrenchBurgundy = PaperPalette("french_burgundy", "French Burgundy", true,
        Color(0xFF2A0E14), Color(0xFF3A1620), Color(0xFFF1E4DF), Color(0xFFB59490), Color(0xFFD9A79B), Color(0xFF2A0E14), Color(0xFF55262F))
    val Atlantic = PaperPalette("atlantic", "Atlantic", false,
        Color(0xFFEAF1F8), Color(0xFFD8E5F2), Color(0xFF12263A), Color(0xFF5E7790), Color(0xFF2F5C8F), Color.White, Color(0xFFBBD0E4))
    val Archive = PaperPalette("archive", "Archive", false,
        Color(0xFFEFE6D2), Color(0xFFE3D6B9), Color(0xFF2E2416), Color(0xFF7D6E54), Color(0xFF7A3B2E), Color(0xFFF7EFDD), Color(0xFFCDBD99))
    val Graphite = PaperPalette("graphite", "Graphite", true,
        Color(0xFF1B1C1E), Color(0xFF27292C), Color(0xFFE4E4E2), Color(0xFF8E9094), Color(0xFFB8BCC2), Color(0xFF1B1C1E), Color(0xFF3A3D41))
    val WarmSand = PaperPalette("warm_sand", "Warm Sand", false,
        Color(0xFFF1E6D6), Color(0xFFE6D6BF), Color(0xFF33261A), Color(0xFF8A755D), Color(0xFFA2623A), Color.White, Color(0xFFD3BEA0))
    val all = listOf(PaperWhite, Midnight, FrenchBurgundy, Atlantic, Archive, Graphite, WarmSand)
    fun byId(id: String) = all.firstOrNull { it.id == id } ?: PaperWhite
}

val LocalPalette = staticCompositionLocalOf { PaperPalettes.PaperWhite }
val LocalCardRadius = staticCompositionLocalOf { 18 }
val LocalCardStyle = staticCompositionLocalOf { "FILLED" }
val LocalThemeSettings = staticCompositionLocalOf { ThemeSettings() }

val SerifDisplay = FontFamily.Serif
val PaperTypography = Typography(
    headlineLarge = TextStyle(fontFamily = SerifDisplay, fontWeight = FontWeight.Medium, fontSize = 34.sp, letterSpacing = (-0.5).sp),
    titleMedium = TextStyle(fontFamily = SerifDisplay, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 11.sp, letterSpacing = 0.3.sp),
)

/** Turns the saved settings into a concrete palette (theme + light/dark mode + accent + contrast). */
@Composable
fun resolvePalette(s: ThemeSettings): PaperPalette {
    val sys = isSystemInDarkTheme()
    var p = PaperPalettes.byId(s.paletteId)
    p = when (s.mode) {
        ThemeMode.AUTO -> if (sys) (if (p.dark) p else PaperPalettes.Midnight) else (if (!p.dark) p else PaperPalettes.PaperWhite)
        ThemeMode.LIGHT -> if (p.dark) PaperPalettes.PaperWhite else p
        ThemeMode.DARK -> if (p.dark) p else PaperPalettes.Midnight
        ThemeMode.PALETTE -> p
    }
    s.accent?.let {
        val a = Color(it)
        p = p.copy(accent = a, onAccent = if (Contrast.luminance(a) > 0.5f) Color(0xFF1A1A1A) else Color.White)
    }
    if (s.contrast == 1) p = p.copy(
        onSurface = if (p.dark) Color.White else Color.Black,
        muted = if (p.dark) Color(0xFFD0D0D0) else Color(0xFF3A3A3A),
        outline = if (p.dark) Color(0xFF8A8A8A) else Color(0xFF6A6A6A)
    )
    return p
}

@Composable
fun PaperTheme(settings: ThemeSettings, applySystemBars: Boolean = true, content: @Composable () -> Unit) {
    val palette = resolvePalette(settings)
    val radius = settings.radius
    val scheme = if (palette.dark) darkColorScheme(
        primary = palette.accent, onPrimary = palette.onAccent, background = palette.surface, onBackground = palette.onSurface,
        surface = palette.surface, onSurface = palette.onSurface, surfaceVariant = palette.surfaceVariant,
        onSurfaceVariant = palette.muted, outline = palette.outline)
    else lightColorScheme(
        primary = palette.accent, onPrimary = palette.onAccent, background = palette.surface, onBackground = palette.onSurface,
        surface = palette.surface, onSurface = palette.onSurface, surfaceVariant = palette.surfaceVariant,
        onSurfaceVariant = palette.muted, outline = palette.outline)
    val view = LocalView.current
    if (applySystemBars && !view.isInEditMode) SideEffect {
        val w = (view.context as? Activity)?.window
        if (w != null) {
            val c = WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = !palette.dark; c.isAppearanceLightNavigationBars = !palette.dark
        }
    }
    CompositionLocalProvider(LocalPalette provides palette, LocalCardRadius provides radius,
        LocalCardStyle provides settings.cardStyle, LocalThemeSettings provides settings) {
        MaterialTheme(colorScheme = scheme, typography = PaperTypography,
            shapes = Shapes(medium = RoundedCornerShape(radius.dp)), content = content)
    }
}
