package com.zairvek.zaircut.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.zairvek.zaircut.data.ThemeMode

val Accent = Color(0xFFFF3D6E)
val Accent2 = Color(0xFF00E5FF)

private val Dark = darkColorScheme(
    primary = Accent, onPrimary = Color.White, secondary = Accent2, onSecondary = Color.Black,
    background = Color(0xFF0E0F13), onBackground = Color(0xFFEDEEF2),
    surface = Color(0xFF16181E), onSurface = Color(0xFFEDEEF2),
    surfaceVariant = Color(0xFF23262F), onSurfaceVariant = Color(0xFFB9BCC8),
    surfaceContainer = Color(0xFF1B1D24), surfaceContainerHigh = Color(0xFF22252D),
    outline = Color(0xFF4A4E5A), error = Color(0xFFFF6B6B),
)
private val Light = lightColorScheme(
    primary = Color(0xFFD81B5A), onPrimary = Color.White, secondary = Color(0xFF00838F), onSecondary = Color.White,
    background = Color(0xFFF7F7FA), onBackground = Color(0xFF15161A),
    surface = Color.White, onSurface = Color(0xFF15161A),
    surfaceVariant = Color(0xFFECEDF2), onSurfaceVariant = Color(0xFF4C4F5A),
    surfaceContainer = Color(0xFFF0F1F5), surfaceContainerHigh = Color(0xFFE7E8EE),
    outline = Color(0xFF8A8D99),
)

/** Colores fijos del editor (la línea de tiempo se lee mejor oscura también en tema claro). */
object TimelineColors {
    val video = Color(0xFF3949AB)
    val image = Color(0xFF5E35B1)
    val overlay = Color(0xFF00897B)
    val audio = Color(0xFF2E7D32)
    val voice = Color(0xFF1565C0)
    val text = Color(0xFFEF6C00)
    val sticker = Color(0xFFC2185B)
    val effect = Color(0xFF6D4C41)
    val selected = Color(0xFFFFFFFF)
    val playhead = Color(0xFFFFFFFF)
    val beat = Color(0xFFFFD400)
    val keyframe = Color(0xFFFFD400)
}

data class UiPrefs(val largeText: Boolean, val showHints: Boolean)
val LocalUiPrefs = staticCompositionLocalOf { UiPrefs(false, true) }

@Composable
fun ZairCutTheme(mode: ThemeMode, largeText: Boolean, showHints: Boolean, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.DARK -> true; ThemeMode.LIGHT -> false }
    val k = if (largeText) 1.15f else 1f
    val base = Typography()
    val typo = base.copy(
        titleLarge = base.titleLarge.copy(fontSize = (22 * k).sp, fontWeight = FontWeight.SemiBold),
        titleMedium = base.titleMedium.copy(fontSize = (18 * k).sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = base.bodyLarge.copy(fontSize = (17 * k).sp),
        bodyMedium = base.bodyMedium.copy(fontSize = (15.5f * k).sp),
        bodySmall = base.bodySmall.copy(fontSize = (13.5f * k).sp),
        labelLarge = base.labelLarge.copy(fontSize = (15 * k).sp, fontWeight = FontWeight.Medium),
        labelMedium = base.labelMedium.copy(fontSize = (13.5f * k).sp, fontWeight = FontWeight.Medium),
        labelSmall = TextStyle(fontSize = (12.5f * k).sp, fontWeight = FontWeight.Medium),
    )
    CompositionLocalProvider(LocalUiPrefs provides UiPrefs(largeText, showHints)) {
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = typo, content = content)
    }
}
