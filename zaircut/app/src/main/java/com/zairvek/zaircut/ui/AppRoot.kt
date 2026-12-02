package com.zairvek.zaircut.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import com.zairvek.zaircut.AppContainer
import com.zairvek.zaircut.data.AppSettings
import com.zairvek.zaircut.engine.EngineConfig
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.resolveLang
import com.zairvek.zaircut.ui.editor.EditorScreen
import com.zairvek.zaircut.ui.home.HomeScreen
import com.zairvek.zaircut.ui.theme.ZairCutTheme
import kotlinx.coroutines.flow.MutableStateFlow

sealed interface Route {
    data class Home(val tab: Int = 0) : Route
    data class Editor(val projectId: String, val preferAutosave: Boolean = false) : Route
    data class Camera(val projectId: String?) : Route
    data class AiTool(val toolId: String, val projectId: String? = null) : Route
    data class TemplateApply(val templateId: String) : Route
    data object AutoCut : Route
    data object Storage : Route
    data object Providers : Route
    data object Cloud : Route
    data object About : Route
}

/** Navegación simple con pila propia (sin dependencias extra). */
class AppNav {
    val stack = mutableStateListOf<Route>(Route.Home())
    val incoming = MutableStateFlow<List<Uri>?>(null)
    val incomingPackage = MutableStateFlow<Uri?>(null)
    val current: Route get() = stack.last()
    fun go(r: Route) { stack.add(r) }
    fun replace(r: Route) { stack.removeAt(stack.lastIndex); stack.add(r) }
    fun back(): Boolean { if (stack.size <= 1) return false; stack.removeAt(stack.lastIndex); return true }
    fun home(tab: Int = 0) { stack.clear(); stack.add(Route.Home(tab)) }
}

val LocalContainer = staticCompositionLocalOf<AppContainer> { error("sin contenedor") }
val LocalNav = staticCompositionLocalOf<AppNav> { error("sin navegación") }
val LocalSettings = staticCompositionLocalOf { AppSettings() }

@Composable
fun AppRoot(container: AppContainer, nav: AppNav) {
    val settings by container.settings.flow.collectAsState(initial = AppSettings())
    val lang = resolveLang(settings.language.tag)
    Tr.lang = lang
    EngineConfig.previewShortSide = settings.previewShortSide
    CompositionLocalProvider(LocalContainer provides container, LocalNav provides nav, LocalLang provides lang, LocalSettings provides settings) {
        ZairCutTheme(settings.theme, settings.largeText, settings.showHints) {
            BackHandler(enabled = nav.stack.size > 1) { nav.back() }
            when (val r = nav.current) {
                is Route.Home -> HomeScreen(r.tab)
                is Route.Editor -> EditorScreen(r.projectId, r.preferAutosave)
                is Route.Camera -> com.zairvek.zaircut.ui.camera.CameraScreen(r.projectId)
                is Route.AiTool -> com.zairvek.zaircut.ui.ai.AiToolScreen(r.toolId, r.projectId)
                is Route.TemplateApply -> com.zairvek.zaircut.ui.home.TemplateApplyScreen(r.templateId)
                Route.AutoCut -> com.zairvek.zaircut.ui.ai.AutoCutScreen()
                Route.Storage -> com.zairvek.zaircut.ui.settings.StorageScreen()
                Route.Providers -> com.zairvek.zaircut.ui.settings.ProvidersScreen()
                Route.Cloud -> com.zairvek.zaircut.ui.settings.CloudScreen()
                Route.About -> com.zairvek.zaircut.ui.settings.AboutScreen()
            }
        }
    }
}
