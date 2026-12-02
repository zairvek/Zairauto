package com.zairvek.zaircut.ui.editor.panels

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.editor.EditorTools
import com.zairvek.zaircut.ui.editor.EditorViewModel

/** Contenedor de paneles: ocupa la parte inferior para que la vista previa siga visible. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun PanelHost(vm: EditorViewModel, id: String, modifier: Modifier = Modifier) {
    val def = (EditorTools.general + EditorTools.clip).firstOrNull { it.id == id }
    val lang = LocalLang.current
    val title = def?.let { if (lang == "en") it.en else it.es } ?: when (id) { "camera_hint" -> t("Cámara", "Camera"); else -> id }
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainer,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 10.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                androidx.compose.material3.Button(onClick = { vm.panel.value = null }, shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp)) {
                    Icon(Icons.Filled.Check, null); androidx.compose.foundation.layout.Spacer(Modifier.padding(start = 4.dp)); Text(t("Listo", "Done"))
                }
            }
            def?.let { Hint(if (lang == "en") it.descEn else it.descEs) }
            HorizontalDivider()
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                val handled = basicPanel(vm, id) || mediaPanel(vm, id) || aiPanel(vm, id)
                if (!handled) Text(t("Herramienta no disponible", "Tool not available"), Modifier.padding(16.dp))
            }
        }
    }
}
