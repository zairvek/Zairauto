package com.zairvek.zaircut.ui.library

import android.media.MediaPlayer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.core.catalog.Effects
import com.zairvek.zaircut.core.catalog.Filters
import com.zairvek.zaircut.core.catalog.Stickers
import com.zairvek.zaircut.core.catalog.Transitions
import com.zairvek.zaircut.core.synth.MusicGenerator
import com.zairvek.zaircut.core.synth.SfxGenerator
import com.zairvek.zaircut.core.template.TextTemplates
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.data.LibraryItem
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Biblioteca de recursos: categorías, búsqueda, vista previa, favoritos y descargas/importaciones con su licencia. */
@Composable
fun LibraryTab() {
    val container = LocalContainer.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    var cat by rememberSaveable { mutableStateOf("music") }
    var q by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    val items by container.library.items.collectAsState()
    val favs by container.library.favorites.collectAsState()
    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    val importFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { msg = runCatching { withContext(Dispatchers.IO) { container.library.importFile(uri, "font") }; Tr.t("Fuente importada", "Font imported") }.getOrElse { it.message } } }
    val importLut = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { msg = runCatching { withContext(Dispatchers.IO) { container.library.importFile(uri, "lut") }; Tr.t("LUT importada", "LUT imported") }.getOrElse { it.message } } }
    val importAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) scope.launch { msg = runCatching { withContext(Dispatchers.IO) { container.library.importFile(uri, "music") }; Tr.t("Audio importado", "Audio imported") }.getOrElse { it.message } } }

    Column(Modifier.fillMaxSize()) {
        Text(t("Recursos", "Library"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
        OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text(t("Buscar recursos", "Search resources")) }, singleLine = true)
        ChoiceChips(listOf("music" to t("Música", "Music"), "sfx" to t("Sonidos", "Sounds"), "fav" to t("Favoritos", "Favorites"), "filters" to t("Filtros", "Filters"), "effects" to t("Efectos", "Effects"),
            "transitions" to t("Transiciones", "Transitions"), "stickers" to "Stickers", "text" to t("Textos", "Texts"), "fonts" to t("Fuentes", "Fonts"), "lut" to "LUT"), cat, { cat = it }, Modifier.padding(vertical = 8.dp))
        msg?.let { Text(it, Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.primary) }
        fun match(s: String) = q.isBlank() || s.contains(q, ignoreCase = true)
        LazyColumn(Modifier.fillMaxSize()) {
            when (cat) {
                "music", "sfx", "fonts", "lut" -> {
                    item {
                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            when (cat) {
                                "music" -> {
                                    Button(enabled = !busy, onClick = { busy = true; scope.launch {
                                        withContext(Dispatchers.Default) {
                                            for (m in listOf(MusicGenerator.Mood.HAPPY, MusicGenerator.Mood.CHILL, MusicGenerator.Mood.EPIC)) {
                                                val r = MusicGenerator.generate(MusicGenerator.Request(m, 45f, seed = System.currentTimeMillis() % 1000))
                                                container.library.saveAudio("music", r.title, r.pcm, "Generado en el dispositivo por ZairCut", "Propia: uso libre, también comercial", listOf(m.name.lowercase()))
                                            }
                                        }; busy = false } }) { Text(t("Generar 3 pistas", "Generate 3 tracks")) }
                                    Button(onClick = { importAudio.launch(arrayOf("audio/*")) }) { Text(t("Importar", "Import")) }
                                }
                                "sfx" -> Button(enabled = !busy, onClick = { busy = true; scope.launch {
                                    withContext(Dispatchers.Default) { SfxGenerator.Kind.entries.forEach { k -> container.library.saveAudio("sfx", k.es, SfxGenerator.generate(k), "Generado en el dispositivo por ZairCut", "Propia: uso libre, también comercial", listOf(k.name.lowercase())) } }
                                    busy = false } }) { Text(t("Generar paquete de sonidos", "Generate sound pack")) }
                                "fonts" -> Button(onClick = { importFont.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*")) }) { Text(t("Importar fuente .ttf/.otf", "Import .ttf/.otf font")) }
                                "lut" -> Button(onClick = { importLut.launch(arrayOf("*/*")) }) { Text(t("Importar LUT .cube", "Import .cube LUT")) }
                            }
                        }
                        Hint(when (cat) {
                            "music", "sfx" -> t("Lo generado en el dispositivo es propio y libre de derechos. Lo importado queda registrado como \"archivo del usuario\".", "On-device generated audio is yours and royalty-free. Imports are recorded as \"user file\".")
                            "fonts" -> t("Usa fuentes con licencia que permita su uso en video.", "Use fonts licensed for video use.")
                            else -> t("Las LUT 3D en formato .cube aparecen en Filtro → LUT.", "3D .cube LUTs appear in Filter → LUT.")
                        })
                    }
                    val kinds = when (cat) { "music" -> setOf("music", "voice"); "sfx" -> setOf("sfx"); "fonts" -> setOf("font"); else -> setOf("lut") }
                    items(items.filter { it.kind in kinds && match(it.title) }, key = { it.id }) { it2 -> LibraryRow(it2, favs.contains("lib:${it2.id}"), onFav = { container.library.toggleFavorite("lib:${it2.id}") }, onPlay = if (it2.kind in setOf("music", "sfx", "voice")) ({ runCatching { player.reset(); player.setDataSource(container.library.file(it2).path); player.prepare(); player.start() } }) else null, onDelete = { container.library.remove(it2) }) }
                }
                "fav" -> {
                    items(items.filter { "lib:${it.id}" in favs }, key = { it.id }) { it2 -> LibraryRow(it2, true, { container.library.toggleFavorite("lib:${it2.id}") }, { runCatching { player.reset(); player.setDataSource(container.library.file(it2).path); player.prepare(); player.start() } }, { container.library.remove(it2) }) }
                    items(Filters.all.filter { "filter:${it.id}" in favs }, key = { "f" + it.id }) { f -> Text((if (lang == "en") f.nameEn else f.nameEs) + " · " + t("filtro", "filter"), Modifier.padding(16.dp, 10.dp)) }
                    items(Stickers.all().filter { "sticker:${it.id}" in favs }, key = { "s" + it.id }) { s -> Text(s.nameEs, Modifier.padding(16.dp, 10.dp)) }
                }
                "filters" -> items(Filters.all.filter { match(it.nameEs) || match(it.nameEn) }, key = { it.id }) { f -> CatalogRow(if (lang == "en") f.nameEn else f.nameEs, f.category, "filter:${f.id}" in favs) { container.library.toggleFavorite("filter:${f.id}") } }
                "effects" -> items(Effects.all.filter { match(it.nameEs) || match(it.nameEn) }, key = { it.id }) { e -> CatalogRow((if (lang == "en") e.nameEn else e.nameEs) + if (e.animated) " ✦" else "", e.category, "effect:${e.id}" in favs) { container.library.toggleFavorite("effect:${e.id}") } }
                "transitions" -> items(Transitions.all.filter { match(it.nameEs) || match(it.nameEn) }, key = { it.id }) { tr -> CatalogRow(if (lang == "en") tr.nameEn else tr.nameEs, tr.category, "transition:${tr.id}" in favs) { container.library.toggleFavorite("transition:${tr.id}") } }
                "stickers" -> items(Stickers.all().filter { match(it.nameEs) || match(it.nameEn) }, key = { it.id }) { s -> CatalogRow(if (s.id.startsWith("emoji:")) s.nameEs else (if (lang == "en") s.nameEn else s.nameEs) + if (s.animated) " ✦" else "", s.category, "sticker:${s.id}" in favs) { container.library.toggleFavorite("sticker:${s.id}") } }
                "text" -> items(TextTemplates.all.filter { match(it.nameEs) || match(it.nameEn) }, key = { it.id }) { tt -> CatalogRow(if (lang == "en") tt.nameEn else tt.nameEs, tt.category, "text:${tt.id}" in favs) { container.library.toggleFavorite("text:${tt.id}") } }
            }
            item { Hint(t("Todos los filtros, efectos, transiciones, stickers y plantillas de ZairCut son propios (código del proyecto), sin licencias de terceros.", "All ZairCut filters, effects, transitions, stickers and templates are original (project code), with no third-party licenses.")) }
        }
    }
}

@Composable
private fun LibraryRow(it2: LibraryItem, fav: Boolean, onFav: () -> Unit, onPlay: (() -> Unit)?, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onPlay != null) IconButton(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, t("Escuchar", "Listen")) }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(it2.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (it2.durationUs > 0) TimeFormat.short(it2.durationUs) + " · " else "") + it2.license, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
        }
        IconButton(onClick = onFav) { Icon(if (fav) Icons.Filled.Star else Icons.Filled.StarBorder, t("Favorito", "Favorite")) }
        IconButton(onClick = onDelete) { Icon(Icons.Filled.Delete, t("Eliminar", "Delete")) }
    }
}

@Composable
private fun CatalogRow(name: String, category: String, fav: Boolean, onFav: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(name, style = MaterialTheme.typography.bodyLarge); Text(category, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        IconButton(onClick = onFav) { Icon(if (fav) Icons.Filled.Star else Icons.Filled.StarBorder, t("Favorito", "Favorite")) }
    }
}
