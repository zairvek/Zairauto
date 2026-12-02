package com.zairvek.zaircut.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.zairvek.zaircut.core.audio.Pcm
import com.zairvek.zaircut.core.audio.Wav
import com.zairvek.zaircut.core.color.Lut3D
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.template.ProjectTemplate
import com.zairvek.zaircut.engine.gl.FontResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** Recurso de la biblioteca del usuario con sus condiciones de uso. */
@Serializable
data class LibraryItem(
    val id: String,
    val kind: String,            // music, sfx, voice, font, lut, template
    val title: String,
    val path: String,            // relativo a filesDir/library
    val license: String,
    val origin: String,          // "Generado en el dispositivo", "Importado por el usuario", "IA remota: proveedor"
    val createdAtMs: Long,
    val durationUs: Long = 0,
    val tags: List<String> = emptyList(),
)

/**
 * Biblioteca local: favoritos, música y efectos generados, fuentes y LUT importadas,
 * plantillas propias. Todo vive en filesDir/library y se puede borrar desde Ajustes.
 */
class UserLibrary(private val context: Context) {
    val root = File(context.filesDir, "library").apply { mkdirs() }
    private val indexFile = File(root, "index.json")
    private val favFile = File(root, "favorites.txt")
    private val ser = ListSerializer(LibraryItem.serializer())
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<LibraryItem>> = _items
    private val _favorites = MutableStateFlow(favFile.takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() }?.toSet() ?: emptySet())
    val favorites: StateFlow<Set<String>> = _favorites

    init { registerFonts() }

    private fun load(): List<LibraryItem> = runCatching { ProjectJson.json.decodeFromString(ser, indexFile.readText()) }.getOrDefault(emptyList())
    private fun persist(list: List<LibraryItem>) { indexFile.writeText(ProjectJson.json.encodeToString(ser, list)); _items.value = list }

    fun file(item: LibraryItem) = File(root, item.path)

    fun toggleFavorite(id: String) {
        val s = _favorites.value.toMutableSet(); if (!s.add(id)) s.remove(id)
        _favorites.value = s; favFile.writeText(s.joinToString("\n"))
    }

    @Synchronized
    fun add(item: LibraryItem) = persist(_items.value.filter { it.id != item.id } + item)

    @Synchronized
    fun remove(item: LibraryItem) { file(item).delete(); persist(_items.value.filter { it.id != item.id }); if (item.kind == "font") registerFonts() }

    fun saveAudio(kind: String, title: String, pcm: Pcm, origin: String, license: String, tags: List<String> = emptyList()): LibraryItem {
        val id = "lib_" + System.currentTimeMillis()
        val rel = "$kind/$id.wav"
        val f = File(root, rel).apply { parentFile?.mkdirs() }
        Wav.write(f, pcm)
        val item = LibraryItem(id, kind, title, rel, license, origin, System.currentTimeMillis(), pcm.durationUs, tags)
        add(item)
        return item
    }

    fun importFile(uri: Uri, kind: String): LibraryItem {
        var name = "archivo"
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) name = c.getString(0) ?: name }
        val ext = name.substringAfterLast('.', "").lowercase()
        when (kind) {
            "font" -> require(ext == "ttf" || ext == "otf") { "Solo se admiten fuentes .ttf u .otf" }
            "lut" -> require(ext == "cube") { "Solo se admiten LUT .cube" }
        }
        val id = "lib_" + System.currentTimeMillis()
        val rel = "$kind/${id}_${name.replace(Regex("[^A-Za-z0-9._-]"), "_")}"
        val f = File(root, rel).apply { parentFile?.mkdirs() }
        context.contentResolver.openInputStream(uri)?.use { i -> f.outputStream().use { i.copyTo(it) } } ?: throw IllegalStateException("No se pudo leer el archivo")
        if (kind == "lut") runCatching { Lut3D.parseCube(f.readText()) }.onFailure { f.delete(); throw IllegalArgumentException("LUT no válida: ${it.message}") }
        if (kind == "font") runCatching { android.graphics.Typeface.createFromFile(f) }.onFailure { f.delete(); throw IllegalArgumentException("Fuente no válida") }
        val item = LibraryItem(id, kind, name.substringBeforeLast('.'), rel, "Archivo del usuario: el usuario declara tener derecho de uso", "Importado por el usuario", System.currentTimeMillis())
        add(item)
        if (kind == "font") registerFonts()
        return item
    }

    fun fonts() = _items.value.filter { it.kind == "font" }
    fun luts() = _items.value.filter { it.kind == "lut" }

    private fun registerFonts() { FontResolver.userFonts = fonts().associate { it.id to file(it).absolutePath } }

    // plantillas propias
    private val tplDir = File(root, "templates").apply { mkdirs() }
    fun saveTemplate(t: ProjectTemplate) { File(tplDir, "${t.id}.json").writeText(ProjectJson.json.encodeToString(ProjectTemplate.serializer(), t)) }
    fun templates(): List<ProjectTemplate> = tplDir.listFiles { f -> f.extension == "json" }?.mapNotNull { runCatching { ProjectJson.json.decodeFromString(ProjectTemplate.serializer(), it.readText()) }.getOrNull() } ?: emptyList()
    fun deleteTemplate(id: String) { File(tplDir, "$id.json").delete() }

    fun sizeBytes(kind: String? = null): Long = (if (kind == null) root else File(root, kind)).walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
