package com.zairvek.zaircut.data

import android.content.Context
import android.graphics.Bitmap
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.engine.ProjectFiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class ProjectSummary(
    val id: String,
    val name: String,
    val modifiedAtMs: Long,
    val createdAtMs: Long,
    val durationUs: Long,
    val clipCount: Int,
    val aspect: String,
    val thumb: File?,
    /** Hay un autoguardado más reciente que el último guardado manual. */
    val hasRecovery: Boolean,
    val isDraft: Boolean,
    val sizeBytes: Long,
)

enum class ProjectSort { MODIFIED, NAME, CREATED, DURATION }

/**
 * Proyectos en filesDir/projects/<id>/. Guardado atómico (archivo temporal + renombrado),
 * copia del guardado anterior (.bak) y autoguardado periódico para recuperación tras cierres.
 */
class ProjectStore(private val context: Context) {
    private val _projects = MutableStateFlow<List<ProjectSummary>>(emptyList())
    val projects: StateFlow<List<ProjectSummary>> = _projects

    fun files(id: String) = ProjectFiles(context, id)

    suspend fun refresh(sort: ProjectSort = ProjectSort.MODIFIED) = withContext(Dispatchers.IO) {
        val list = ProjectFiles.root(context).listFiles()?.filter { it.isDirectory }?.mapNotNull { dir -> summary(dir.name) } ?: emptyList()
        _projects.value = when (sort) {
            ProjectSort.MODIFIED -> list.sortedByDescending { it.modifiedAtMs }
            ProjectSort.NAME -> list.sortedBy { it.name.lowercase() }
            ProjectSort.CREATED -> list.sortedByDescending { it.createdAtMs }
            ProjectSort.DURATION -> list.sortedByDescending { it.durationUs }
        }
    }

    private fun summary(id: String): ProjectSummary? {
        val f = files(id)
        val p = readBest(f) ?: return null
        val recovery = f.autosave.exists() && f.json.exists() && f.autosave.lastModified() > f.json.lastModified() + 1000
        val size = f.dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        return ProjectSummary(p.id, p.name, p.modifiedAtMs, p.createdAtMs, p.durationUs, p.tracks.sumOf { it.clips.size },
            "${p.canvas.aspectW}:${p.canvas.aspectH}", f.thumb.takeIf { it.exists() }, recovery || f.lock.exists(), p.tracks.all { it.clips.isEmpty() }, size)
    }

    /** Lee project.json; si está dañado usa la copia .bak o el autoguardado. */
    private fun readBest(f: ProjectFiles): Project? {
        for (file in listOf(f.json, f.backup, f.autosave)) {
            if (!file.exists()) continue
            runCatching { return ProjectJson.decode(file.readText()) }
        }
        return null
    }

    fun create(name: String, canvas: CanvasSettings = CanvasSettings()): Project {
        val now = System.currentTimeMillis()
        val p = Project(id = Ids.new("prj"), name = name, createdAtMs = now, modifiedAtMs = now, canvas = canvas)
        save(p)
        return p
    }

    data class Loaded(val project: Project, val recoveredFromAutosave: Boolean, val crashed: Boolean)

    /** Abre un proyecto. Si se cerró de forma inesperada y hay autoguardado más nuevo, lo indica. */
    fun open(id: String, preferAutosave: Boolean = false): Loaded {
        val f = files(id)
        val crashed = f.lock.exists()
        val main = runCatching { ProjectJson.decode(f.json.readText()) }.getOrNull()
        val auto = if (f.autosave.exists()) runCatching { ProjectJson.decode(f.autosave.readText()) }.getOrNull() else null
        val useAuto = auto != null && (main == null || (preferAutosave && auto.modifiedAtMs > main.modifiedAtMs))
        val p = if (useAuto) auto!! else main ?: runCatching { ProjectJson.decode(f.backup.readText()) }.getOrNull()
            ?: throw IllegalStateException("No se pudo leer el proyecto")
        f.lock.writeText(System.currentTimeMillis().toString())
        return Loaded(p, useAuto, crashed)
    }

    fun hasNewerAutosave(id: String): Boolean {
        val f = files(id)
        if (!f.autosave.exists()) return false
        val main = runCatching { ProjectJson.decode(f.json.readText()) }.getOrNull() ?: return true
        val auto = runCatching { ProjectJson.decode(f.autosave.readText()) }.getOrNull() ?: return false
        return auto.modifiedAtMs > main.modifiedAtMs
    }

    fun close(id: String) { files(id).lock.delete() }

    /** Guardado manual o al salir: atómico, conserva el anterior como .bak y limpia el autoguardado. */
    @Synchronized
    fun save(p: Project) {
        val f = files(p.id)
        val tmp = File(f.dir, "project.json.tmp")
        tmp.writeText(ProjectJson.encode(p))
        if (f.json.exists()) f.json.copyTo(f.backup, overwrite = true)
        if (!tmp.renameTo(f.json)) { f.json.delete(); tmp.renameTo(f.json) }
        f.autosave.delete()
    }

    /** Autoguardado (no toca project.json). */
    @Synchronized
    fun autosave(p: Project) {
        val f = files(p.id)
        val tmp = File(f.dir, "autosave.json.tmp")
        tmp.writeText(ProjectJson.encode(p))
        if (!tmp.renameTo(f.autosave)) { f.autosave.delete(); tmp.renameTo(f.autosave) }
    }

    fun saveThumb(id: String, bmp: Bitmap) {
        files(id).thumb.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
    }

    fun rename(id: String, name: String) {
        val l = open(id); close(id)
        save(l.project.copy(name = name.trim().ifEmpty { l.project.name }, modifiedAtMs = System.currentTimeMillis()))
    }

    /** Duplica el proyecto completo (incluidos derivados) con id y nombre nuevos. */
    fun duplicate(id: String, newName: String): Project {
        val src = files(id)
        val p = open(id).project.also { close(id) }
        val now = System.currentTimeMillis()
        val copy = p.copy(id = Ids.new("prj"), name = newName, createdAtMs = now, modifiedAtMs = now)
        val dst = files(copy.id)
        src.derived.copyRecursively(dst.derived, overwrite = true)
        if (src.thumb.exists()) src.thumb.copyTo(dst.thumb, overwrite = true)
        save(copy)
        return copy
    }

    fun delete(id: String) { files(id).dir.deleteRecursively() }

    fun exists(id: String) = files(id).json.exists() || files(id).autosave.exists()
}
