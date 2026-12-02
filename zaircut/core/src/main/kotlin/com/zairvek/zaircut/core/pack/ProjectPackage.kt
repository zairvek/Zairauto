package com.zairvek.zaircut.core.pack

import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.model.ProjectSchema
import kotlinx.serialization.Serializable
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Paquete de proyecto (.zcpkg): ZIP con manifest.json, project.json y la carpeta media/.
 * Sirve para respaldo, mover proyectos entre dispositivos y la nube configurable.
 */
object ProjectPackage {
    const val EXTENSION = "zcpkg"
    const val MIME = "application/zip"

    @Serializable
    data class Manifest(
        val format: String = ProjectSchema.FORMAT_ID,
        val schemaVersion: Int = ProjectSchema.CURRENT,
        val appVersion: String = "",
        val projectId: String,
        val projectName: String,
        val createdAtMs: Long,
        val media: List<Entry>,
        val missing: List<String> = emptyList(),
    )

    @Serializable
    data class Entry(val mediaId: String, val path: String, val sizeBytes: Long, val displayName: String)

    fun safeName(name: String): String = name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(80).ifEmpty { "media" }

    /**
     * Escribe el paquete. [open] devuelve el contenido de cada recurso o null si falta.
     * Los proyectos auxiliares (LUT de paleta, datos de seguimiento) van en [extraFiles].
     */
    fun write(
        out: OutputStream,
        project: Project,
        appVersion: String,
        includeMedia: Boolean,
        open: (MediaAsset) -> InputStream?,
        extraFiles: Map<String, () -> InputStream?> = emptyMap(),
        progress: ((Float) -> Unit)? = null,
    ): Manifest {
        val entries = ArrayList<Entry>()
        val missing = ArrayList<String>()
        ZipOutputStream(out.buffered()).use { zip ->
            val total = project.media.size.coerceAtLeast(1)
            if (includeMedia) {
                project.media.forEachIndexed { i, m ->
                    val stream = runCatching { open(m) }.getOrNull()
                    if (stream == null) { missing += m.id; return@forEachIndexed }
                    val ext = m.displayName.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.let { ".$it" } ?: ""
                    val path = "media/${m.id}_${safeName(m.displayName.substringBeforeLast('.'))}$ext"
                    zip.putNextEntry(ZipEntry(path).apply { method = ZipEntry.STORED.takeIf { false } ?: ZipEntry.DEFLATED })
                    val n = stream.use { it.copyTo(zip) }
                    zip.closeEntry()
                    entries += Entry(m.id, path, n, m.displayName)
                    progress?.invoke((i + 1f) / total * 0.95f)
                }
            }
            for ((name, opener) in extraFiles) {
                val s = runCatching { opener() }.getOrNull() ?: continue
                zip.putNextEntry(ZipEntry("extra/$name")); s.use { it.copyTo(zip) }; zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("project.json"))
            zip.write(ProjectJson.encode(project, prettyPrint = true).toByteArray())
            zip.closeEntry()
            val manifest = Manifest(appVersion = appVersion, projectId = project.id, projectName = project.name, createdAtMs = System.currentTimeMillis(), media = entries, missing = missing)
            zip.putNextEntry(ZipEntry("manifest.json"))
            zip.write(ProjectJson.json.encodeToString(Manifest.serializer(), manifest).toByteArray())
            zip.closeEntry()
            progress?.invoke(1f)
            return manifest
        }
    }

    data class Imported(val project: Project, val manifest: Manifest, val extraDir: File)

    /**
     * Extrae un paquete en [dir]. Los recursos incluidos pasan a apuntar a sus copias
     * locales (file://). Rechaza rutas peligrosas (zip slip).
     */
    fun read(input: InputStream, dir: File, newProjectId: String? = null): Imported {
        dir.mkdirs()
        var projectJson: String? = null
        var manifestJson: String? = null
        val canonical = dir.canonicalFile
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (e.isDirectory) continue
                when (e.name) {
                    "project.json" -> projectJson = zip.readBytes().decodeToString()
                    "manifest.json" -> manifestJson = zip.readBytes().decodeToString()
                    else -> {
                        val f = File(dir, e.name).canonicalFile
                        require(f.path.startsWith(canonical.path + File.separator)) { "Entrada no válida en el paquete: ${e.name}" }
                        f.parentFile?.mkdirs()
                        f.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        }
        val pj = projectJson ?: throw IllegalArgumentException("El paquete no contiene project.json")
        val manifest = manifestJson?.let { ProjectJson.json.decodeFromString(Manifest.serializer(), it) }
            ?: throw IllegalArgumentException("El paquete no contiene manifest.json")
        var project = ProjectJson.decode(pj)
        val byId = manifest.media.associateBy { it.mediaId }
        project = project.copy(
            id = newProjectId ?: project.id,
            media = project.media.map { m ->
                val e = byId[m.id] ?: return@map m
                val f = File(dir, e.path)
                m.copy(uri = f.toURI().toString(), copiedPath = e.path)
            },
        )
        return Imported(project, manifest, File(dir, "extra"))
    }
}

/** Busca el archivo que mejor coincide con un recurso que se movió o renombró. */
object Relink {
    data class Candidate(val uri: String, val displayName: String, val sizeBytes: Long, val durationUs: Long, val lastModifiedMs: Long)

    fun bestMatch(asset: MediaAsset, candidates: List<Candidate>): Candidate? = candidates
        .map { c ->
            var s = 0
            if (c.displayName.equals(asset.displayName, ignoreCase = true)) s += 4
            if (asset.sizeBytes > 0 && c.sizeBytes == asset.sizeBytes) s += 5
            if (asset.durationUs > 0 && kotlin.math.abs(c.durationUs - asset.durationUs) < 50_000) s += 3
            if (asset.lastModifiedMs > 0 && c.lastModifiedMs == asset.lastModifiedMs) s += 1
            c to s
        }
        .filter { it.second >= 5 }
        .maxByOrNull { it.second }?.first
}
