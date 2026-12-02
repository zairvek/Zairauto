package com.zairvek.zaircut.ui.editor

import android.app.Application
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.AppContainer
import com.zairvek.zaircut.ZairCutApp
import com.zairvek.zaircut.core.edit.EditException
import com.zairvek.zaircut.core.edit.History
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.Track
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.engine.MediaResolver
import com.zairvek.zaircut.engine.PreviewController
import com.zairvek.zaircut.engine.ProjectFiles
import com.zairvek.zaircut.engine.VoiceActivity
import com.zairvek.zaircut.ui.common.Tr
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Tarea larga en curso (IA, inversión, análisis) con progreso y cancelación. */
data class BusyTask(val title: String, val progress: Float = -1f, val detail: String = "", val cancellable: Boolean = true)

@UnstableApi
class EditorViewModel(app: Application) : AndroidViewModel(app) {
    val container: AppContainer = (app as ZairCutApp).container
    private val _project = com.zairvek.zaircut.ui.common.ObservedStateFlow<Project?>(null)
    val project: StateFlow<Project?> = _project
    val selection = com.zairvek.zaircut.ui.common.ObservedStateFlow<String?>(null)
    val panel = MutableStateFlow<String?>(null)
    val message = MutableStateFlow<String?>(null)
    val busy = MutableStateFlow<BusyTask?>(null)
    val missing = MutableStateFlow<List<MediaAsset>>(emptyList())
    val canUndo = MutableStateFlow(false)
    val canRedo = MutableStateFlow(false)
    val dirty = MutableStateFlow(false)
    /** Modo keyframe: los cambios de transformación crean keyframes en el cursor. */
    val keyframeMode = com.zairvek.zaircut.ui.common.ObservedStateFlow(false)
    /** Pestaña con la que se abre el panel de audio la próxima vez. */
    var audioTab = "library"
    val recovered = MutableStateFlow(false)

    private val history = History()
    private var liveBase: Project? = null
    private var job: Job? = null
    private var autosaveJob: Job? = null
    lateinit var files: ProjectFiles; private set
    lateinit var resolver: MediaResolver; private set
    val preview = PreviewController(app, viewModelScope)
    private var vad: VoiceActivity? = null
    private var loadedId: String? = null

    val position: StateFlow<Long> get() = preview.positionUs
    /** Posición mientras se arrastra la línea de tiempo (la vista previa muestra un fotograma rápido). */
    val scrub = com.zairvek.zaircut.ui.common.ObservedStateFlow<Long?>(null)
    val current: Project get() = _project.value ?: error("Proyecto no cargado")
    val selectedClip: Pair<Track, Clip>? get() = selection.value?.let { _project.value?.findClip(it) }

    fun load(id: String, preferAutosave: Boolean, autosaveSeconds: Int) {
        if (loadedId == id) return
        loadedId = id
        files = ProjectFiles(getApplication(), id)
        resolver = MediaResolver(getApplication(), files)
        vad = VoiceActivity(getApplication(), resolver)
        viewModelScope.launch {
            val l = withContext(Dispatchers.IO) { runCatching { container.projects.open(id, preferAutosave) } }
            l.onFailure { message.value = Tr.t("No se pudo abrir el proyecto: ", "Could not open project: ") + it.message }
            l.onSuccess { loaded ->
                _project.value = loaded.project
                recovered.value = loaded.recoveredFromAutosave
                if (loaded.recoveredFromAutosave) { dirty.value = true; message.value = Tr.t("Se recuperaron los cambios autoguardados", "Autosaved changes recovered") }
                refreshPreview()
                checkMissing()
            }
            autosaveJob = launch {
                // Se guarda de verdad (archivo del proyecto, escritura atómica) unos segundos después del último
                // cambio. Antes solo se escribía la copia de recuperación y la etiqueta se quedaba en «Guardando…».
                // cada edición publica un proyecto nuevo: collectLatest reinicia la espera con cada cambio
                _project.collectLatest { cur ->
                    if (cur == null || !dirty.value) return@collectLatest
                    delay(2000)
                    val p = _project.value ?: return@collectLatest
                    if (!dirty.value) return@collectLatest
                    val ok = withContext(Dispatchers.IO) { runCatching { container.projects.save(p) } }
                    ok.exceptionOrNull()?.let { com.zairvek.zaircut.data.DiagLog.error("GUARDAR", "No se pudo guardar el proyecto", it) }
                    // solo se marca como guardado si no hubo otro cambio mientras se escribía
                    if (ok.isSuccess && _project.value === p) dirty.value = false
                }
            }
        }
    }

    fun checkMissing() = viewModelScope.launch {
        val p = _project.value ?: return@launch
        missing.value = withContext(Dispatchers.IO) { p.media.filter { !resolver.isAvailable(it) } }
    }

    fun refreshPreview(debounceMs: Long = 120) { _project.value?.let { preview.update(it, resolver, if (it.ducking.enabled) vad else null, debounceMs) } }

    // --------------------------------------------------------------- edición

    /** Aplica una edición con historial (deshacer). */
    fun edit(label: String, f: (Project) -> Project): Boolean {
        val before = liveBase ?: _project.value ?: return false
        return try {
            val after = f(_project.value!!)
            if (liveBase == null) history.push(label, before) else { history.push(label, liveBase!!); liveBase = null }
            set(after)
            true
        } catch (e: EditException) {
            message.value = e.message; false
        } catch (e: IllegalArgumentException) {
            message.value = e.message; false
        }
    }

    /** Cambio en vivo (deslizadores): actualiza sin historial hasta [commit]. */
    fun live(f: (Project) -> Project) {
        val p = _project.value ?: return
        if (liveBase == null) liveBase = p
        runCatching { set(f(p), live = true) }.onFailure { message.value = it.message }
    }

    fun commit(label: String) {
        val base = liveBase ?: return
        liveBase = null
        if (base != _project.value) { history.push(label, base); updateFlags() }
    }

    fun updateClip(label: String, clipId: String, f: (Clip) -> Clip) = edit(label) { TimelineOps.updateClip(it, clipId, f) }

    /**
     * Guarda los ajustes de exportación sin reconstruir la vista previa: no cambian lo que se ve, y
     * reconstruirla al empezar a exportar compite con la exportación por los decodificadores.
     */
    fun setExportSettings(export: com.zairvek.zaircut.core.model.ExportSettings) {
        val p = _project.value ?: return
        if (p.export == export) return
        dirty.value = true
        _project.value = p.copy(export = export, modifiedAtMs = System.currentTimeMillis())
    }
    fun liveClip(clipId: String, f: (Clip) -> Clip) = live { TimelineOps.updateClip(it, clipId, f) }

    private fun set(p: Project, live: Boolean = false) {
        dirty.value = true // antes que el proyecto: el guardado automático lo comprueba al recibir el cambio
        _project.value = p.copy(modifiedAtMs = System.currentTimeMillis())
        updateFlags()
        if (selection.value != null && p.findClip(selection.value!!) == null) selection.value = null
        // los cambios en vivo (deslizadores, gestos) esperan a que el dedo se detenga antes de preparar
        refreshPreview(if (live) 350 else 120)
    }

    private fun updateFlags() { canUndo.value = history.canUndo; canRedo.value = history.canRedo }

    fun undo() { val p = _project.value ?: return; history.undo(p)?.let { liveBase = null; dirty.value = true; _project.value = it; updateFlags(); refreshPreview(); message.value = Tr.t("Deshecho", "Undone") } }
    fun redo() { val p = _project.value ?: return; history.redo(p)?.let { liveBase = null; dirty.value = true; _project.value = it; updateFlags(); refreshPreview() } }

    fun save(silent: Boolean = false) = viewModelScope.launch {
        val p = _project.value ?: return@launch
        withContext(Dispatchers.IO) {
            container.projects.save(p)
            runCatching { coverBitmap(p)?.let { container.projects.saveThumb(p.id, it) } }
        }
        dirty.value = false
        if (!silent) message.value = Tr.t("Proyecto guardado", "Project saved")
    }

    /** Miniatura del proyecto: imagen de portada o fotograma del primer clip. */
    private fun coverBitmap(p: Project): Bitmap? {
        p.cover.imageMediaId?.let { id -> p.asset(id)?.let { return resolver.bitmap(it, 480) } }
        val c = p.mainTrack.clips.firstOrNull { it.startUs <= p.cover.timeUs && it.endUs > p.cover.timeUs } ?: p.mainTrack.clips.firstOrNull() ?: return null
        val a = p.asset(c.source?.mediaId) ?: return null
        return when (a.kind) {
            MediaKind.IMAGE -> resolver.bitmap(a, 480)
            MediaKind.VIDEO -> {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(getApplication(), resolver.uriFor(a))
                    val local = (p.cover.timeUs - c.startUs).coerceIn(0, c.durationUs)
                    val src = (c.source?.inUs ?: 0) + SpeedMath.outputToSourceUs(local, c.source?.lengthUs ?: 0, c.speed)
                    r.getScaledFrameAtTime(src, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 480)
                } finally { r.release() }
            }
            else -> null
        }
    }

    // --------------------------------------------------------------- medios

    fun importInto(uris: List<Uri>, target: String, role: AudioRole = AudioRole.MUSIC, copy: Boolean = false) = runTask(Tr.t("Importando", "Importing"), cancellable = false) { prog ->
        val assets = ArrayList<MediaAsset>()
        val errors = ArrayList<String>()
        uris.forEachIndexed { i, u ->
            runCatching { container.importer.import(u) }.onFailure { com.zairvek.zaircut.data.DiagLog.error("IMPORTAR", "No se pudo importar $u", it) }.onSuccess { a -> assets += if (copy) runCatching { container.importer.copyIntoProject(a, files) }.getOrDefault(a) else a }.onFailure { errors += it.message ?: "?" }
            prog((i + 1f) / uris.size, "")
        }
        withContext(Dispatchers.Main) {
            if (assets.isNotEmpty()) edit(Tr.t("Importar", "Import")) { p0 ->
                var p = p0
                val at = position.value
                when (target) {
                    "main" -> {
                        val idx = p.mainTrack.clips.indexOfFirst { it.endUs > at }.let { if (it < 0) null else it + 1 }
                        p = TimelineOps.insertIntoMain(p, assets.filter { it.kind != MediaKind.AUDIO }, idx).first
                        for (a in assets.filter { it.kind == MediaKind.AUDIO }) p = TimelineOps.addAudio(p, a, at, role).first
                    }
                    "overlay" -> for (a in assets) p = if (a.kind == MediaKind.AUDIO) TimelineOps.addAudio(p, a, at, role).first else TimelineOps.addOverlay(p, a, at).first
                    else -> for (a in assets) p = if (a.kind == MediaKind.AUDIO) TimelineOps.addAudio(p, a, at, role).first else TimelineOps.addOverlay(p, a, at).first
                }
                p
            }
            if (errors.isNotEmpty()) message.value = Tr.t("No se pudieron importar: ", "Could not import: ") + errors.take(2).joinToString("; ")
        }
    }

    /** Añade un archivo generado por la app (grabación, TTS, IA local) como clip. */
    fun addGeneratedFile(file: java.io.File, origin: MediaOrigin, kind: String, label: String, atUs: Long = position.value, role: AudioRole = AudioRole.VOICE, license: String? = null): String? {
        val a = runCatching { container.importer.importFile(file, origin, files) }.getOrElse { message.value = it.message; return null }.copy(license = license)
        var id: String? = null
        edit(label) { p ->
            val (np, cid) = when {
                a.kind == MediaKind.AUDIO -> TimelineOps.addAudio(p, a, atUs, role)
                kind == "main" -> TimelineOps.insertIntoMain(p, listOf(a)).let { it.first to it.second.first() }
                else -> TimelineOps.addOverlay(p, a, atUs)
            }
            id = cid
            TimelineOps.updateClip(np, cid) { it.copy(label = label) }
        }
        return id
    }

    /** Vuelve a vincular un recurso que se movió o borró. */
    fun relink(asset: MediaAsset, uri: Uri) = viewModelScope.launch {
        val r = withContext(Dispatchers.IO) { runCatching { container.importer.import(uri) } }
        r.onSuccess { n ->
            if (n.kind != asset.kind) { message.value = Tr.t("El archivo elegido es de otro tipo", "The chosen file has a different type"); return@onSuccess }
            edit(Tr.t("Volver a vincular", "Relink")) { p -> p.copy(media = p.media.map { if (it.id == asset.id) n.copy(id = asset.id) else it }) }
            checkMissing()
        }.onFailure { message.value = it.message }
    }

    fun autoRelink() = viewModelScope.launch {
        val miss = missing.value
        var fixed = 0
        val found = withContext(Dispatchers.IO) { miss.mapNotNull { a -> com.zairvek.zaircut.core.pack.Relink.bestMatch(a, container.importer.findCandidates(a))?.let { a to it } } }
        if (found.isNotEmpty()) edit(Tr.t("Volver a vincular", "Relink")) { p -> p.copy(media = p.media.map { m -> found.firstOrNull { it.first.id == m.id }?.let { fixed++; m.copy(uri = it.second.uri) } ?: m }) }
        message.value = Tr.t("Vinculados automáticamente: $fixed de ${miss.size}", "Relinked automatically: $fixed of ${miss.size}")
        checkMissing()
    }

    // --------------------------------------------------------------- tareas

    fun runTask(title: String, cancellable: Boolean = true, block: suspend (progress: (Float, String) -> Unit) -> Unit) {
        if (job?.isActive == true) { message.value = Tr.t("Espera a que termine la tarea actual", "Wait for the current task to finish"); return }
        busy.value = BusyTask(title, -1f, "", cancellable)
        job = viewModelScope.launch(Dispatchers.Default) {
            try {
                block { p, d -> busy.value = BusyTask(title, p, d, cancellable) }
            } catch (e: CancellationException) {
                message.value = Tr.t("Cancelado", "Cancelled")
            } catch (e: InterruptedException) {
                message.value = Tr.t("Cancelado", "Cancelled")
            } catch (e: Throwable) {
                com.zairvek.zaircut.data.DiagLog.error("TAREA", title, e)
                message.value = "$title: " + (e.message ?: e.javaClass.simpleName)
            } finally {
                busy.value = null
            }
        }
    }

    fun cancelTask() { job?.cancel() }
    fun isCancelled(): Boolean = job?.isActive == false

    /**
     * Arrastrar (scrubbing = true): si el reproductor dibuja al buscar en este dispositivo, se ven los fotogramas
     * reales mientras se arrastra; si no (emulador), se muestra el fotograma de la miniatura y al soltar se
     * prepara el reproductor en esa posición una sola vez.
     */
    fun seek(us: Long, scrubbing: Boolean = false) {
        if (scrubbing) {
            if (preview.playing.value) preview.pause()
            if (preview.canScrubLive) { scrub.value = null; preview.scrubTo(us) }
            else { scrub.value = us; preview.showPosition(us) }
        } else {
            scrub.value = null
            preview.seekTo(us)
        }
    }

    /** Fotograma anterior (-1) o siguiente (1). */
    fun stepFrame(dir: Int) { scrub.value = null; preview.stepFrame(dir) }

    fun closeEditor() {
        val p = _project.value
        if (p != null) {
            // guardado al salir: el proyecto nunca se pierde por cerrar
            runCatching { if (dirty.value) container.projects.save(p) }
            runCatching { coverBitmap(p)?.let { container.projects.saveThumb(p.id, it) } }
            container.projects.close(p.id)
        }
    }

    override fun onCleared() {
        autosaveJob?.cancel()
        _project.value?.let { p -> if (dirty.value) runCatching { container.projects.autosave(p) } }
        preview.release()
        super.onCleared()
    }
}
