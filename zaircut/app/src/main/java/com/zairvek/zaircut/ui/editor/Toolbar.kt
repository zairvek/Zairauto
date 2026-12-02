package com.zairvek.zaircut.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.ui.common.LocalLang

/** Grupo de herramientas de la barra inferior. Con una sola herramienta, tocarlo la abre directamente. */
data class ToolGroup(val id: String, val icon: ImageVector, val es: String, val en: String, val tools: List<String>)

/**
 * Organización de las herramientas en dos niveles: una fila corta de categorías y, al tocar una, sus
 * herramientas. Con un clip seleccionado se muestran solo las que se le aplican, también agrupadas.
 */
object ToolGroups {
    val general = listOf(
        ToolGroup("edit", Icons.Filled.ContentCut, "Editar", "Edit", emptyList()), // selecciona el clip del cursor
        ToolGroup("media", Icons.Filled.VideoLibrary, "Añadir", "Add", listOf("add_main", "camera", "intro")),
        ToolGroup("audio", Icons.Filled.MusicNote, "Audio", "Audio", listOf("audio", "voiceover", "ducking", "beats")),
        ToolGroup("text", Icons.Filled.TextFields, "Texto", "Text", listOf("text", "captions")),
        ToolGroup("stickers", Icons.Filled.EmojiEmotions, "Stickers", "Stickers", listOf("stickers")),
        ToolGroup("overlay", Icons.Filled.PictureInPicture, "Capas", "Layers", listOf("overlay")),
        ToolGroup("effects", Icons.Filled.AutoFixHigh, "Efectos", "Effects", listOf("effects_layer")),
        ToolGroup("filters", Icons.Filled.FilterVintage, "Filtros", "Filters", listOf("filters_all", "adjust_all")),
        ToolGroup("format", Icons.Filled.AspectRatio, "Formato", "Format", listOf("canvas")),
        ToolGroup("ai", Icons.Filled.AutoAwesome, "IA", "AI", listOf("ai")),
        ToolGroup("more", Icons.Filled.MoreHoriz, "Más", "More", listOf("progress", "cover", "watermark", "template_save")),
    )

    /** Grupos para clips de video o imagen. El resto de tipos tiene pocas herramientas y se muestran en una sola fila. */
    val visualClip = listOf(
        ToolGroup("split", Icons.AutoMirrored.Filled.CallSplit, "Dividir", "Split", listOf("split")),
        ToolGroup("speed", Icons.Filled.Speed, "Velocidad", "Speed", listOf("speed")),
        ToolGroup("cut", Icons.Filled.ContentCut, "Cortar", "Cut", listOf("delete_range", "duplicate", "freeze", "repeat", "reverse", "replace", "to_overlay", "timeline_info")),
        ToolGroup("audio", Icons.AutoMirrored.Filled.VolumeUp, "Audio", "Audio", listOf("volume", "extract_audio", "denoise", "voice_fx", "eq", "transcribe", "loop_role")),
        ToolGroup("look", Icons.Filled.Palette, "Color", "Color", listOf("filter", "color", "effects", "retouch")),
        ToolGroup("frame", Icons.Filled.Crop, "Imagen", "Frame", listOf("transform", "crop", "opacity", "mask", "chroma", "cutout", "mosaic", "tracking", "stabilize", "ai_camera")),
        ToolGroup("motion", Icons.Filled.Animation, "Animar", "Animate", listOf("animation", "keyframes", "transition")),
        ToolGroup("ai", Icons.Filled.AutoAwesome, "IA", "AI", listOf("ai_remover", "ai_enhancer", "cutout", "retouch", "transcribe")),
        ToolGroup("delete", Icons.Filled.Delete, "Borrar", "Delete", listOf("delete")),
    )
}

/**
 * Barra inferior de herramientas. Sin selección: categorías del proyecto. Con un clip: sus herramientas
 * (agrupadas si es video o imagen). [onTool] recibe el identificador de la herramienta.
 */
@Composable
fun EditorToolbar(selectedKind: ClipKind?, isMain: Boolean, onTool: (String) -> Unit, onEdit: () -> Unit, onDeselect: () -> Unit, hidden: Set<String> = emptySet()) {
    val en = LocalLang.current == "en"
    var open by remember(selectedKind) { mutableStateOf<ToolGroup?>(null) }
    val byId = remember { (EditorTools.general + EditorTools.clip).associateBy { it.id } }
    val applicable = remember(selectedKind, isMain, hidden) { EditorTools.forKind(selectedKind, isMain).map { it.id }.filter { it !in hidden }.toSet() }

    val groups: List<ToolGroup> = when {
        selectedKind == null -> ToolGroups.general
        selectedKind == ClipKind.VIDEO || selectedKind == ClipKind.IMAGE ->
            ToolGroups.visualClip.map { g -> g.copy(tools = g.tools.filter { it in applicable }) }.filter { it.tools.isNotEmpty() }
        else -> EditorTools.forKind(selectedKind, isMain).filter { it.id !in hidden }.let { list ->
            // pocos elementos: cada herramienta es su propio botón, con Borrar al final
            (list.filter { it.id != "delete" } + list.filter { it.id == "delete" }).map { ToolGroup(it.id, it.icon, it.es, it.en, listOf(it.id)) }
        }
    }

    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)) {
        val g = open
        if (g != null) {
            // segundo nivel: herramientas de la categoría abierta
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                BarButton(Icons.AutoMirrored.Filled.ArrowBack, if (en) "Back" else "Volver", subtle = true) { open = null }
                g.tools.mapNotNull { byId[it] }.forEach { tool -> BarButton(tool.icon, if (en) tool.en else tool.es) { onTool(tool.id) } }
            }
        } else {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (selectedKind != null) BarButton(Icons.AutoMirrored.Filled.ArrowBack, if (en) "Done" else "Listo", subtle = true) { onDeselect() }
                groups.forEach { grp ->
                    val danger = grp.id == "delete"
                    BarButton(grp.icon, if (en) grp.en else grp.es, danger = danger) {
                        when {
                            grp.id == "edit" -> onEdit()
                            grp.tools.size == 1 -> onTool(grp.tools.first())
                            else -> open = grp
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, subtle: Boolean = false, danger: Boolean = false, onClick: () -> Unit) {
    val tint = when { danger -> MaterialTheme.colorScheme.error; subtle -> MaterialTheme.colorScheme.onSurfaceVariant; else -> MaterialTheme.colorScheme.onSurface }
    Column(Modifier.width(68.dp).clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (subtle) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(4.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = tint, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
    }
}
