package com.zairvek.zaircut.ui.editor

import android.view.SurfaceView
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Snackbar
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.core.anim.ClipStateEvaluator
import com.zairvek.zaircut.core.anim.KeyframeMath
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.FitMode
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.KeyframeSet
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.LocalSettings
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.ToolButton
import com.zairvek.zaircut.ui.common.ToolRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.editor.panels.PanelHost
import com.zairvek.zaircut.ui.export.ExportDialog
import kotlin.math.max
import kotlin.math.min

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun EditorScreen(projectId: String, preferAutosave: Boolean) {
    val vm: EditorViewModel = viewModel(key = "editor_$projectId")
    val settings = LocalSettings.current
    val nav = LocalNav.current
    LaunchedEffect(projectId) { vm.load(projectId, preferAutosave, settings.autosaveSeconds) }
    DisposableEffect(projectId) { onDispose { vm.closeEditor() } }

    val project by vm.project.collectAsState()
    val position by vm.position.collectAsState()
    val playing by vm.preview.playing.collectAsState()
    val previewError by vm.preview.error.collectAsState()
    val previewBusy by vm.preview.busy.collectAsState()
    val selection by vm.selection.collectAsState()
    val panel by vm.panel.collectAsState()
    val message by vm.message.collectAsState()
    val busy by vm.busy.collectAsState()
    val missing by vm.missing.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    val dirty by vm.dirty.collectAsState()
    val kfMode by vm.keyframeMode.collectAsState()
    var fullscreen by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var showExport by remember { mutableStateOf(false) }
    var askExit by remember { mutableStateOf(false) }
    // «Añadir» abre directamente la galería del sistema (selección múltiple)
    val addPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) vm.importInto(uris, "main", copy = settings.copyImports)
    }
    val tool: (String) -> Unit = { id ->
        if (id == "add_main") addPicker.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageAndVideo))
        else onTool(vm, id)
    }

    BackHandler {
        when {
            panel != null -> vm.panel.value = null
            selection != null -> vm.selection.value = null
            fullscreen -> fullscreen = false
            else -> { vm.save(silent = true); nav.back() }
        }
    }

    // resultados de herramientas de IA pendientes de insertar en este proyecto
    LaunchedEffect(project != null) {
        if (project == null) return@LaunchedEffect
        for (item in com.zairvek.zaircut.ui.ai.PendingInserts.take(projectId)) insertPending(vm, item)
    }

    val p = project
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        if (p == null) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return@Surface }
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding()) {
            val landscape = maxWidth > maxHeight * 1.15f
            val top: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.save(silent = true); nav.back() }) { Icon(Icons.Filled.Close, t("Cerrar (se guarda solo)", "Close (saved automatically)")) }
                    Column(Modifier.weight(1f)) {
                        Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(if (dirty) t("Guardando…", "Saving…") else t("Guardado", "Saved"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { showSearch = true }) { Icon(Icons.Filled.Search, t("Buscar herramienta", "Search tool")) }
                    Button(onClick = { vm.save(silent = true); vm.preview.pause(); showExport = true }, shape = RoundedCornerShape(50),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp)) { Text(t("Exportar", "Export"), fontWeight = androidx.compose.ui.text.font.FontWeight.Bold) }
                }
            }
            val previewArea: @Composable (Modifier) -> Unit = { m ->
                // fondo gris muy oscuro alrededor: deja ver los bordes del lienzo (que es negro)
                Box(m.fillMaxWidth().background(Color(0xFF1A1A22)), contentAlignment = Alignment.Center) {
                    PreviewSurface(vm, p, selection, position, kfMode)
                    ScrubFrame(vm, p)
                    if (previewBusy) CircularProgressIndicator(Modifier.align(Alignment.TopEnd).padding(8.dp).size(20.dp), strokeWidth = 2.dp)
                    previewError?.let { Text(it, Modifier.align(Alignment.BottomCenter).background(Color(0xCC000000)).padding(8.dp), color = Color.White, style = MaterialTheme.typography.bodySmall) }
                    if (p.tracks.all { it.clips.isEmpty() }) Button(onClick = { tool("add_main") }, shape = RoundedCornerShape(50)) {
                        Icon(Icons.Filled.Add, null); Spacer(Modifier.width(6.dp)); Text(t("Añadir videos y fotos", "Add videos and photos"))
                    }
                }
            }
            val transport: @Composable () -> Unit = {
                // tiempo · [fotograma anterior] [reproducir] [fotograma siguiente] · deshacer, rehacer, keyframe, pantalla completa
                Row(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(TimeFormat.short(position), style = MaterialTheme.typography.labelLarge)
                        Text(" / ${TimeFormat.short(p.durationUs)}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { vm.stepFrame(-1) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.SkipPrevious, t("Fotograma anterior", "Previous frame")) }
                    IconButton(onClick = { vm.preview.toggle() }, modifier = Modifier.size(48.dp).clip(androidx.compose.foundation.shape.CircleShape).background(MaterialTheme.colorScheme.onSurface)) { Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) t("Pausa", "Pause") else t("Reproducir", "Play"), tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(28.dp)) }
                    IconButton(onClick = { vm.stepFrame(1) }, modifier = Modifier.size(40.dp)) { Icon(Icons.Filled.SkipNext, t("Fotograma siguiente", "Next frame")) }
                    Spacer(Modifier.weight(1f))
                    Row(horizontalArrangement = Arrangement.End) {
                        IconButton(onClick = vm::undo, enabled = canUndo, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Filled.Undo, t("Deshacer", "Undo"), Modifier.size(20.dp)) }
                        IconButton(onClick = vm::redo, enabled = canRedo, modifier = Modifier.size(36.dp)) { Icon(Icons.AutoMirrored.Filled.Redo, t("Rehacer", "Redo"), Modifier.size(20.dp)) }
                        val sel = vm.selectedClip
                        if (sel != null && sel.second.kind != ClipKind.EFFECT && sel.second.kind != ClipKind.AUDIO) {
                            val local = position - sel.second.startUs
                            val hasKf = sel.second.visual.keyframes.allTimes().any { kotlin.math.abs(it - local) < 40_000 }
                            IconButton(onClick = { toggleKeyframe(vm, sel.second, position) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Filled.Diamond, t("Añadir o quitar keyframe", "Add or remove keyframe"), Modifier.size(20.dp), tint = if (hasKf) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        IconButton(onClick = { fullscreen = !fullscreen }, modifier = Modifier.size(36.dp)) { Icon(if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen, t("Pantalla completa", "Full screen"), Modifier.size(22.dp)) }
                    }
                }
            }
            // la línea de tiempo ocupa lo que necesitan sus pistas (150–300 dp); la vista previa, el resto
            val tlRows = timelineRows(p)
            val tlContent = 26 + 12 + tlRows.sumOf { (when (it.type) { TrackType.MAIN -> 64; TrackType.OVERLAY -> 50; TrackType.AUDIO -> 44; else -> 36 } + 4).toInt() }
            val tlHeight = tlContent.coerceIn(150, 300).dp
            val panelHeight = (maxHeight * 0.46f).coerceAtLeast(260.dp)
            val bottom: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    if (panel != null) {
                        PanelHost(vm, panel!!, if (landscape) Modifier.weight(1f) else Modifier.height(panelHeight))
                    } else {
                        Timeline(p, position, selection, vm.resolver, vm.container.thumbnails, vm.container.waveforms, TimelineCallbacks(
                            seek = { us, scrub -> vm.seek(us, scrub) },
                            select = { vm.selection.value = it },
                            move = { id, tr, st -> vm.edit(Tr.t("Mover", "Move")) { TimelineOps.move(it, id, tr, st) } },
                            trimStart = { id, s -> vm.edit(Tr.t("Recortar", "Trim")) { TimelineOps.trimStart(it, id, s) } },
                            trimEnd = { id, e -> vm.edit(Tr.t("Recortar", "Trim")) { TimelineOps.trimEnd(it, id, e) } },
                            transitionTap = { id -> vm.selection.value = id; vm.panel.value = "transition" },
                            addMedia = { vm.selection.value = null; tool("add_main") },
                            toggleTrack = { id, what -> vm.edit(Tr.t("Pista", "Track")) { pr -> val tr = pr.track(id)!!; if (what == "hide") TimelineOps.setTrackFlags(pr, id, hidden = !tr.hidden) else TimelineOps.setTrackFlags(pr, id, muted = !tr.muted) } },
                        ), if (landscape) Modifier.weight(1f) else Modifier.height(tlHeight))
                        val sel = vm.selectedClip
                        EditorToolbar(sel?.second?.kind, sel?.first?.type == TrackType.MAIN, hidden = hiddenTools(sel?.second), onTool = tool,
                            onEdit = {
                                // «Editar»: selecciona el clip principal bajo el cursor (o el primero)
                                val main = p.mainTrack.clips
                                val c = main.firstOrNull { position >= it.startUs && position < it.endUs } ?: main.lastOrNull { position >= it.startUs } ?: main.firstOrNull()
                                if (c != null) vm.selection.value = c.id else tool("add_main")
                            },
                            onDeselect = { vm.selection.value = null })
                    }
                }
            }
            if (landscape) {
                Row(Modifier.fillMaxSize()) {
                    Column(Modifier.weight(if (fullscreen) 1f else 1.1f).fillMaxHeight()) {
                        top(); previewArea(Modifier.weight(1f)); transport()
                    }
                    if (!fullscreen) bottom(Modifier.weight(1f).fillMaxHeight())
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    top()
                    previewArea(Modifier.weight(1f))
                    transport()
                    if (!fullscreen) bottom(Modifier)
                }
            }

            busy?.let { b ->
                Surface(Modifier.align(Alignment.Center).padding(24.dp), shape = RoundedCornerShape(16.dp), tonalElevation = 6.dp) {
                    Column(Modifier.padding(20.dp).width(280.dp)) {
                        Text(b.title, style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(12.dp))
                        if (b.progress >= 0f) LinearProgressIndicator(progress = { b.progress }, Modifier.fillMaxWidth()) else LinearProgressIndicator(Modifier.fillMaxWidth())
                        if (b.detail.isNotEmpty()) Text(b.detail, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
                        if (b.progress >= 0f) Text("${(b.progress * 100).toInt()} %", style = MaterialTheme.typography.labelLarge)
                        if (b.cancellable) TextButton(onClick = vm::cancelTask, modifier = Modifier.align(Alignment.End)) { Text(t("Cancelar", "Cancel")) }
                    }
                }
            }
            message?.let { msg ->
                LaunchedEffect(msg) { kotlinx.coroutines.delay(3500); if (vm.message.value == msg) vm.message.value = null }
                Snackbar(Modifier.align(Alignment.BottomCenter).padding(12.dp), action = { TextButton(onClick = { vm.message.value = null }) { Text("OK") } }) { Text(msg) }
            }
        }
    }

    if (missing.isNotEmpty()) MissingMediaDialog(vm, missing)
    if (showSearch) ToolSearchDialog(onPick = { id -> showSearch = false; tool(id) }, onDismiss = { showSearch = false })
    if (showExport && p != null) ExportDialog(p, vm, onDismiss = { showExport = false })
}

/** Inserta un resultado de IA; para Edit Speech además silencia la voz original en ese tramo. */
@androidx.annotation.OptIn(UnstableApi::class)
fun insertPending(vm: EditorViewModel, item: com.zairvek.zaircut.ui.ai.PendingInserts.Item) {
    if (item.kind.startsWith("speech:")) {
        val (_, s, e) = item.kind.split(":")
        val startUs = s.toLong(); val endUs = e.toLong()
        val id = vm.addGeneratedFile(item.file, item.origin, "audio", "Voz: " + item.label.take(20), startUs, com.zairvek.zaircut.core.model.AudioRole.VOICE, item.license) ?: return
        vm.edit(Tr.t("Edit Speech", "Edit Speech")) { p0 ->
            var p = p0
            // ajustar la velocidad si la nueva frase no cabe en el hueco
            val newClip = p.findClip(id)?.second
            val gap = (endUs - startUs).coerceAtLeast(300_000)
            if (newClip != null && newClip.durationUs > gap * 1.05) {
                val rate = (newClip.durationUs.toFloat() / gap).coerceAtMost(1.6f)
                p = TimelineOps.setSpeed(p, id, newClip.speed.copy(rate = rate, preservePitch = true), TimelineOps.Sync(false))
            }
            // silenciar el habla original en el tramo
            for (t in p.tracks) for (c in t.clips) {
                if (c.id == id || !c.hasMediaAudio || c.endUs <= startUs || c.startUs >= endUs) continue
                val a = (startUs - c.startUs).coerceIn(0, c.durationUs); val b = (endUs - c.startUs).coerceIn(0, c.durationUs)
                val ramp = 40_000L
                val kf = (c.audio.volumeKeyframes.filter { it.timeUs < a - ramp || it.timeUs > b + ramp } + listOf(
                    Keyframe((a - ramp).coerceAtLeast(0), c.audio.volume, com.zairvek.zaircut.core.model.Easing.LINEAR), Keyframe(a, 0f, com.zairvek.zaircut.core.model.Easing.HOLD),
                    Keyframe(b, 0f, com.zairvek.zaircut.core.model.Easing.LINEAR), Keyframe((b + ramp).coerceAtMost(c.durationUs), c.audio.volume))).sortedBy { it.timeUs }
                p = TimelineOps.updateClip(p, c.id) { it.copy(audio = it.audio.copy(volumeKeyframes = kf)) }
            }
            p
        }
        val dur = vm.current.findClip(id)?.second?.durationUs ?: 0
        vm.message.value = Tr.t("Voz regenerada: ${TimeFormat.short(dur)} para un hueco de ${TimeFormat.short(endUs - startUs)}", "Voice regenerated: ${TimeFormat.short(dur)} for a ${TimeFormat.short(endUs - startUs)} gap")
    } else {
        val id = vm.addGeneratedFile(item.file, item.origin, item.kind, item.label, atUs = if (item.kind == "main") vm.current.durationUs else vm.position.value, license = item.license, role = if (item.kind == "audio") com.zairvek.zaircut.core.model.AudioRole.MUSIC else com.zairvek.zaircut.core.model.AudioRole.VOICE) ?: return
        if (item.filterId != null || item.retouch || item.sticker != null) vm.edit(Tr.t("Cámara", "Camera")) { p0 ->
            var p = TimelineOps.updateClip(p0, id) { c -> c.copy(visual = c.visual.copy(filter = item.filterId?.let { com.zairvek.zaircut.core.model.FilterRef(it, 1f) } ?: c.visual.filter, retouch = if (item.retouch) com.zairvek.zaircut.core.model.RetouchSettings(smoothSkin = 0.4f) else c.visual.retouch)) }
            item.sticker?.let { st -> val c = p.findClip(id)!!.second; p = TimelineOps.addSticker(p, st, c.startUs, c.durationUs).first }
            p
        }
        // la belleza de la cámara necesita el rostro detectado para tener efecto
        if (item.retouch && vm.current.findClip(id)?.second?.kind == ClipKind.VIDEO) com.zairvek.zaircut.ui.editor.panels.detectFacesFor(vm, id)
    }
}

/** Ejecuta una herramienta: acciones directas o apertura de su panel. */
@androidx.annotation.OptIn(UnstableApi::class)
fun onTool(vm: EditorViewModel, id: String) {
    val sel = vm.selectedClip
    val pos = vm.position.value
    // herramientas de clip abiertas desde la búsqueda sin nada seleccionado: se avisa en lugar de no hacer nada
    if (sel == null && id in setOf("split", "delete", "duplicate", "freeze", "extract_audio", "to_overlay")) {
        vm.message.value = Tr.t("Primero toca un clip en la línea de tiempo para seleccionarlo.", "First tap a clip on the timeline to select it.")
        return
    }
    when (id) {
        "split" -> sel?.let { (_, c) -> vm.edit(Tr.t("Dividir", "Split")) { p -> TimelineOps.split(p, c.id, pos).first } }
        "delete" -> sel?.let { (_, c) -> vm.edit(Tr.t("Eliminar", "Delete")) { p -> TimelineOps.delete(p, c.id) }; vm.selection.value = null }
        "duplicate" -> sel?.let { (_, c) -> vm.edit(Tr.t("Duplicar", "Duplicate")) { p -> TimelineOps.duplicate(p, c.id).first } }
        "freeze" -> sel?.let { (_, c) -> vm.edit(Tr.t("Congelar", "Freeze")) { p -> TimelineOps.freezeFrame(p, c.id, pos).first } }
        "extract_audio" -> sel?.let { (_, c) -> vm.edit(Tr.t("Extraer audio", "Extract audio")) { p -> TimelineOps.extractAudio(p, c.id).first } }
        "to_overlay" -> sel?.let { (t, c) ->
            vm.edit(Tr.t("Cambiar de pista", "Switch track")) { p ->
                if (t.type == TrackType.MAIN) {
                    val ov = p.tracks.firstOrNull { it.type == TrackType.OVERLAY } ?: p.copy(tracks = p.tracks + com.zairvek.zaircut.core.model.Track(com.zairvek.zaircut.core.model.Ids.new("trk"), TrackType.OVERLAY, "Superposición 1")).let { return@edit TimelineOps.move(it, c.id, it.tracks.last().id, c.startUs) }
                    TimelineOps.move(p, c.id, ov.id, c.startUs)
                } else TimelineOps.move(p, c.id, p.mainTrack.id, c.startUs)
            }
        }
        "camera" -> vm.panel.value = "camera_hint"
        else -> vm.panel.value = id
    }
}

/** Añade o quita un keyframe de transformación y opacidad en el cursor. */
@androidx.annotation.OptIn(UnstableApi::class)
fun toggleKeyframe(vm: EditorViewModel, c: Clip, positionUs: Long) {
    val local = (positionUs - c.startUs).coerceIn(0, c.durationUs)
    val k = c.visual.keyframes
    val exists = k.allTimes().any { kotlin.math.abs(it - local) < 40_000 }
    vm.updateClip(if (exists) Tr.t("Quitar keyframe", "Remove keyframe") else Tr.t("Añadir keyframe", "Add keyframe"), c.id) { cl ->
        val kk = cl.visual.keyframes
        val st = ClipStateEvaluator.evaluate(cl, local, includeAnimations = false)
        val nk = if (exists) KeyframeSet(
            KeyframeMath.remove(kk.x, local, 40_000), KeyframeMath.remove(kk.y, local, 40_000), KeyframeMath.remove(kk.scale, local, 40_000),
            KeyframeMath.remove(kk.rotation, local, 40_000), KeyframeMath.remove(kk.opacity, local, 40_000), kk.extra.mapValues { KeyframeMath.remove(it.value, local, 40_000) },
        ) else KeyframeSet(
            KeyframeMath.upsert(kk.x, Keyframe(local, st.x)), KeyframeMath.upsert(kk.y, Keyframe(local, st.y)), KeyframeMath.upsert(kk.scale, Keyframe(local, st.scale)),
            KeyframeMath.upsert(kk.rotation, Keyframe(local, st.rotation)), KeyframeMath.upsert(kk.opacity, Keyframe(local, st.opacity)), kk.extra,
        )
        cl.copy(visual = cl.visual.copy(keyframes = nk))
    }
    vm.keyframeMode.value = true
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PreviewSurface(vm: EditorViewModel, p: Project, selection: String?, position: Long, kfMode: Boolean) {
    val aspect = p.canvas.aspect
    Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f).clip(RoundedCornerShape(2.dp)), contentAlignment = Alignment.Center) {
        AndroidView(factory = { ctx -> SurfaceView(ctx).also { vm.preview.attach(it) } }, modifier = Modifier.fillMaxSize(), onRelease = { vm.preview.detach(it) })
        val sel = selection?.let { p.findClip(it) }
        if (sel != null && sel.second.isVisual && sel.second.kind != ClipKind.EFFECT && sel.second.contains(position)) {
            val c = sel.second
            val local = position - c.startUs
            val st = ClipStateEvaluator.evaluate(c, local, includeAnimations = false)
            // tamaño aproximado del elemento en fracciones del lienzo
            val (fw, fh) = itemSize(p, c)
            // el gesto se crea una vez por clip: lee siempre la posición y el estado actuales
            val pos by rememberUpdatedState(position)
            val geo by rememberUpdatedState(Triple(st, fw, fh))
            Canvas(Modifier.fillMaxSize().pointerInput(c.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat(); val h = size.height.toFloat()
                    val (s0, fw0, fh0) = geo
                    val center = Offset(s0.x * w, s0.y * h)
                    val handle = handlePos(center, Offset(fw0 * s0.scale * w / 2, fh0 * s0.scale * h / 2), s0.rotation, w, h, 16.dp.toPx())
                    var changed = false
                    if ((down.position - handle).getDistance() < 36.dp.toPx()) {
                        // asa blanca: arrastrarla escala y gira el elemento alrededor de su centro
                        var prev = down.position
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) break
                            val v0 = prev - center; val v1 = ch.position - center
                            if (v0.getDistance() > 4f && v1.getDistance() > 4f && ch.position != prev) {
                                val zoom = v1.getDistance() / v0.getDistance()
                                var rot = Math.toDegrees(kotlin.math.atan2(v1.y, v1.x).toDouble() - kotlin.math.atan2(v0.y, v0.x).toDouble()).toFloat()
                                if (rot > 180f) rot -= 360f
                                if (rot < -180f) rot += 360f
                                changed = true
                                vm.liveClip(c.id) { cl -> applyTransformDelta(cl, pos - cl.startUs, 0f, 0f, zoom, rot, vm.keyframeMode.value) }
                            }
                            prev = ch.position
                            ch.consume()
                        }
                    } else {
                        // un dedo mueve; dos dedos escalan y giran
                        do {
                            val ev = awaitPointerEvent()
                            val pan = ev.calculatePan(); val zoom = ev.calculateZoom(); val rot = ev.calculateRotation()
                            if (pan != Offset.Zero || zoom != 1f || rot != 0f) {
                                changed = true
                                vm.liveClip(c.id) { cl -> applyTransformDelta(cl, pos - cl.startUs, pan.x / w, pan.y / h, zoom, rot, vm.keyframeMode.value) }
                                ev.changes.forEach { it.consume() }
                            }
                        } while (ev.changes.any { it.pressed })
                    }
                    if (changed) vm.commit(Tr.t("Transformar", "Transform"))
                }
            }) {
                val w = size.width; val h = size.height
                val cx = st.x * w; val cy = st.y * h
                val bw = fw * st.scale * w; val bh = fh * st.scale * h
                rotate(st.rotation, Offset(cx, cy)) {
                    drawRect(Color.White, Offset(cx - bw / 2, cy - bh / 2), androidx.compose.ui.geometry.Size(bw, bh), style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))))
                }
                // asa de escalar y girar: en la esquina del recuadro, pero siempre dentro de la vista previa para
                // poder agarrarla aunque el elemento ocupe todo el ancho
                val hc = handlePos(Offset(cx, cy), Offset(bw / 2, bh / 2), st.rotation, w, h, 16.dp.toPx())
                drawCircle(Color.Black.copy(alpha = 0.45f), 13.dp.toPx(), hc)
                drawCircle(if (kfMode) Color(0xFFFFD400) else Color.White, 11.dp.toPx(), hc)
                drawArc(Color.Black, 200f, 230f, false, Offset(hc.x - 5.dp.toPx(), hc.y - 5.dp.toPx()), androidx.compose.ui.geometry.Size(10.dp.toPx(), 10.dp.toPx()), style = Stroke(1.8.dp.toPx()))
            }
        }
    }
}

/** Herramientas que no tienen efecto sobre este elemento concreto y no se muestran. */
fun hiddenTools(c: Clip?): Set<String> {
    if (c == null) return emptySet()
    val out = HashSet<String>()
    val sid = c.sticker?.assetId ?: ""
    // emojis e imágenes conservan sus colores
    if (c.kind == ClipKind.STICKER && (sid.startsWith("emoji:") || sid.startsWith("media:") || c.sticker?.mediaId != null)) out += "sticker_color"
    return out
}

/** Posición del asa: esquina inferior derecha del recuadro girado, limitada al interior de la vista previa. */
fun handlePos(center: Offset, half: Offset, deg: Float, w: Float, h: Float, margin: Float): Offset {
    val p = center + rotateBy(half, deg)
    return Offset(p.x.coerceIn(margin, (w - margin).coerceAtLeast(margin)), p.y.coerceIn(margin, (h - margin).coerceAtLeast(margin)))
}

/** Gira un vector [deg] grados en el sentido de las agujas del reloj (coordenadas de pantalla, y hacia abajo). */
fun rotateBy(v: Offset, deg: Float): Offset {
    val r = Math.toRadians(deg.toDouble())
    val c = kotlin.math.cos(r).toFloat(); val s = kotlin.math.sin(r).toFloat()
    return Offset(v.x * c - v.y * s, v.x * s + v.y * c)
}

/** Tamaño base aproximado de un elemento (para el recuadro de selección). */
fun itemSize(p: Project, c: Clip): Pair<Float, Float> {
    val ca = p.canvas.aspect
    return when (c.kind) {
        ClipKind.VIDEO, ClipKind.IMAGE -> {
            val a = p.asset(c.source?.mediaId)
            val crop = c.visual.crop
            val fa = if (a != null && a.displayHeight > 0) a.displayWidth.toFloat() * crop.width / (a.displayHeight * crop.height) else ca
            val fill = c.visual.fit == FitMode.FILL
            if ((fa > ca) xor fill) 1f to ca / fa else fa / ca to 1f
        }
        ClipKind.TEXT -> {
            val tc = c.text
            val size = tc?.style?.size ?: 0.06f
            val lines = (tc?.text?.length ?: 10) / 22 + 1
            min(tc?.style?.maxWidth ?: 0.85f, (tc?.text?.length ?: 10).coerceAtMost(22) * size * 0.55f / ca) to size * 1.3f * lines
        }
        ClipKind.STICKER -> { val s = c.sticker?.size ?: 0.25f; s to s * ca }
        else -> 1f to 1f
    }
}

/** Aplica un gesto de mover/escalar/rotar al estado base o como keyframe en el cursor. */
fun applyTransformDelta(c: Clip, local: Long, dx: Float, dy: Float, zoom: Float, rot: Float, keyframe: Boolean): Clip {
    val t = c.visual.transform
    val k = c.visual.keyframes
    val useKf = keyframe || k.x.isNotEmpty() || k.y.isNotEmpty() || k.scale.isNotEmpty() || k.rotation.isNotEmpty()
    if (!useKf) {
        return c.copy(visual = c.visual.copy(transform = t.copy(x = (t.x + dx).coerceIn(-0.5f, 1.5f), y = (t.y + dy).coerceIn(-0.5f, 1.5f), scale = (t.scale * zoom).coerceIn(0.05f, 10f), rotation = (t.rotation + rot) % 360f)))
    }
    val st = ClipStateEvaluator.evaluate(c, local, includeAnimations = false)
    val l = local.coerceIn(0, c.durationUs)
    return c.copy(visual = c.visual.copy(keyframes = k.copy(
        x = KeyframeMath.upsert(k.x, Keyframe(l, st.x + dx)),
        y = KeyframeMath.upsert(k.y, Keyframe(l, st.y + dy)),
        scale = KeyframeMath.upsert(k.scale, Keyframe(l, (st.scale * zoom).coerceIn(0.05f, 10f))),
        rotation = KeyframeMath.upsert(k.rotation, Keyframe(l, st.rotation + rot)),
    )))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MissingMediaDialog(vm: EditorViewModel, missing: List<com.zairvek.zaircut.core.model.MediaAsset>) {
    var target by remember { mutableStateOf<com.zairvek.zaircut.core.model.MediaAsset?>(null) }
    var dismissed by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> val a = target; if (uri != null && a != null) vm.relink(a, uri) }
    val readPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { vm.autoRelink() }
    if (dismissed) return
    AlertDialog(
        onDismissRequest = { dismissed = true },
        icon = { Icon(Icons.Filled.Warning, null) },
        title = { Text(t("Archivos no encontrados", "Missing files")) },
        text = {
            Column {
                Text(t("Estos archivos se movieron o borraron. El proyecto se conserva; vuelve a vincularlos para verlos.", "These files were moved or deleted. The project is kept; relink them to see them."))
                LazyColumn(Modifier.heightIn(max = 260.dp)) {
                    items(missing, key = { it.id }) { a ->
                        Row(Modifier.fillMaxWidth().clickable { target = a; pick.launch(arrayOf(if (a.kind.name == "AUDIO") "audio/*" else if (a.kind.name == "IMAGE") "image/*" else "video/*")) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(a.displayName, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t("Elegir…", "Choose…"), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = {
            // buscar en la galería requiere permiso de lectura de medios
            if (android.os.Build.VERSION.SDK_INT >= 33) readPerm.launch(arrayOf(android.Manifest.permission.READ_MEDIA_VIDEO, android.Manifest.permission.READ_MEDIA_IMAGES, android.Manifest.permission.READ_MEDIA_AUDIO))
            else readPerm.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE))
        }) { Text(t("Buscar automáticamente", "Search automatically")) } },
        dismissButton = { TextButton(onClick = { dismissed = true }) { Text(t("Más tarde", "Later")) } },
    )
}

@Composable
private fun ToolSearchDialog(onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val lang = LocalLang.current
    AlertDialog(onDismissRequest = onDismiss, title = { Text(t("Buscar herramienta", "Search tool")) }, text = {
        Column {
            OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text(t("p. ej. velocidad, máscara, subtítulos", "e.g. speed, mask, captions")) }, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.heightIn(max = 360.dp)) {
                items(EditorTools.search(q, lang), key = { it.id }) { tool ->
                    Row(Modifier.fillMaxWidth().clickable { onPick(tool.id) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(tool.icon, null); Spacer(Modifier.width(12.dp))
                        Column {
                            Text(if (lang == "en") tool.en else tool.es, style = MaterialTheme.typography.bodyLarge)
                            Text(if (lang == "en") tool.descEn else tool.descEs, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (tool.kinds != null) Text(t("Selecciona antes un elemento compatible", "Select a compatible item first"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }, confirmButton = { TextButton(onClick = onDismiss) { Text(t("Cerrar", "Close")) } })
}



/**
 * Fotograma rápido mientras se arrastra la línea de tiempo: el de la pista principal en esa posición,
 * leído de la caché de miniaturas. Al soltar desaparece y la vista previa completa toma el relevo.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ScrubFrame(vm: EditorViewModel, p: Project) {
    val scrub by vm.scrub.collectAsState()
    val us = scrub ?: return
    var img by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(us / 50_000) {
        val c = p.mainTrack.clips.firstOrNull { us >= it.startUs && us < it.endUs } ?: p.mainTrack.clips.lastOrNull { us >= it.startUs } ?: return@LaunchedEffect
        val a = p.asset(c.source?.mediaId) ?: return@LaunchedEffect
        val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                if (a.kind == com.zairvek.zaircut.core.model.MediaKind.IMAGE) vm.resolver.bitmap(a, 720)
                else {
                    val local = (us - c.startUs).coerceIn(0, c.durationUs)
                    val src = c.freezeAtUs ?: ((c.source?.inUs ?: 0) + com.zairvek.zaircut.core.speed.SpeedMath.outputToSourceUs(local, c.source?.lengthUs ?: 0, c.speed))
                    vm.container.thumbnails.frame(a, vm.resolver.uriFor(a), src, 480)
                }
            }.getOrNull()
        }
        if (bmp != null) img = bmp.asImageBitmap()
    }
    val aspect = p.canvas.aspect
    img?.let {
        Box(Modifier.aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f).background(Color.Black), contentAlignment = Alignment.Center) {
            androidx.compose.foundation.Image(it, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Fit)
        }
    }
}
