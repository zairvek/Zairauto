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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zairvek.zaircut.data.ThemeMode

val Accent = Color(0xFFFF3D6E)
val Accent2 = Color(0xFF00E5FF)
/** Segundo color de los degradados de marca (rosa → violeta). */
val AccentDeep = Color(0xFF7C3AED)

private val Dark = darkColorScheme(
    primary = Accent, onPrimary = Color.White, secondary = Accent2, onSecondary = Color.Black,
    background = Color(0xFF09090C), onBackground = Color(0xFFF2F2F5),
    surface = Color(0xFF111116), onSurface = Color(0xFFF2F2F5),
    surfaceVariant = Color(0xFF1E1E26), onSurfaceVariant = Color(0xFFA4A6B3),
    surfaceContainerLowest = Color(0xFF060608), surfaceContainerLow = Color(0xFF0F0F14),
    surfaceContainer = Color(0xFF15151C), surfaceContainerHigh = Color(0xFF1C1C25), surfaceContainerHighest = Color(0xFF24242F),
    outline = Color(0xFF3A3B47), outlineVariant = Color(0xFF26262F), error = Color(0xFFFF6B6B),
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
        val shapes = androidx.compose.material3.Shapes(
            extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp), small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            medium = androidx.compose.foundation.shape.RoundedCornerShape(16.dp), large = androidx.compose.foundation.shape.RoundedCornerShape(22.dp),
            extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp))
        MaterialTheme(colorScheme = if (dark) Dark else Light, typography = typo, shapes = shapes, content = content)
    }
}
