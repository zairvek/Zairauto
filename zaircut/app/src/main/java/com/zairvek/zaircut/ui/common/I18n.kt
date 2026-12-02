package com.zairvek.zaircut.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/** Idioma activo de la interfaz: "es" o "en". */
val LocalLang = staticCompositionLocalOf { "es" }

/** Texto en el idioma activo. Los textos viven junto a su uso, en español e inglés. */
@Composable
@ReadOnlyComposable
fun t(es: String, en: String): String = if (LocalLang.current == "en") en else es

fun resolveLang(setting: String): String = when (setting) {
    "es", "en" -> setting
    else -> if (Locale.getDefault().language == "es") "es" else if (Locale.getDefault().language == "en") "en" else "es"
}

/** Para código no composable (mensajes de error, notificaciones). */
object Tr {
    @Volatile var lang = "es"
    fun t(es: String, en: String) = if (lang == "en") en else es
}
