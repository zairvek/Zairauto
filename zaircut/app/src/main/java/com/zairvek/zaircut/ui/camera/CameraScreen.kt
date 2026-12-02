package com.zairvek.zaircut.ui.camera

import android.Manifest
import android.content.ContentValues
import android.content.pm.PackageManager
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.zairvek.zaircut.core.catalog.Stickers
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.FilterRef
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.model.RetouchSettings
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.ToggleRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Filtros de cámara: matriz de color para la vista en vivo y el filtro equivalente que se guarda en el clip. */
private data class CamFilter(val id: String?, val es: String, val matrix: FloatArray?)

private val camFilters = listOf(
    CamFilter(null, "Normal", null),
    CamFilter("bw_classic", "B/N", ColorMatrix().apply { setSaturation(0f) }.array),
    CamFilter("ret_sepia", "Sepia", floatArrayOf(0.39f, 0.77f, 0.19f, 0f, 10f, 0.35f, 0.69f, 0.17f, 0f, 5f, 0.27f, 0.53f, 0.13f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
    CamFilter("cin_golden", "Dorado", floatArrayOf(1.1f, 0f, 0f, 0f, 10f, 0f, 1.02f, 0f, 0f, 0f, 0f, 0f, 0.82f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
    CamFilter("cin_night", "Noche", floatArrayOf(0.8f, 0f, 0f, 0f, 0f, 0f, 0.9f, 0f, 0f, 0f, 0f, 0f, 1.15f, 0f, 0f, 0f, 0f, 0f, 1f, 0f)),
    CamFilter("viv_pop", "Pop", ColorMatrix().apply { setSaturation(1.45f) }.array),
)

@Composable
fun CameraScreen(projectId: String?) {
    val ctx = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val nav = LocalNav.current
    val container = LocalContainer.current
    val scope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var micGranted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val perms = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r -> granted = r[Manifest.permission.CAMERA] == true || granted; micGranted = r[Manifest.permission.RECORD_AUDIO] == true || micGranted }
    LaunchedEffect(Unit) { if (!granted || !micGranted) perms.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }
    var video by remember { mutableStateOf(true) }
    var front by remember { mutableStateOf(false) }
    var ratio by remember { mutableStateOf(AspectRatio.RATIO_16_9) }
    var filter by remember { mutableStateOf(camFilters.first()) }
    var sticker by remember { mutableStateOf<String?>(null) }
    var beauty by remember { mutableStateOf(false) }
    var toGallery by remember { mutableStateOf(false) }
    var recording by remember { mutableStateOf<Recording?>(null) }
    var elapsed by remember { mutableStateOf(0L) }
    val captured = remember { mutableStateListOf<Pair<File, MediaKind>>() }
    var error by remember { mutableStateOf<String?>(null) }
    val previewView = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    val outDir = remember { File(ctx.filesDir, "camera").apply { mkdirs() } }

    LaunchedEffect(granted, video, front, ratio) {
        if (!granted) return@LaunchedEffect
        val provider = ProcessCameraProvider.getInstance(ctx).await()
        val sel = ResolutionSelector.Builder().setAspectRatioStrategy(if (ratio == AspectRatio.RATIO_16_9) AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY else AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
        val preview = Preview.Builder().setResolutionSelector(sel).build().also { it.surfaceProvider = previewView.surfaceProvider }
        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        provider.unbindAll()
        runCatching {
            if (video) {
                val rec = Recorder.Builder().setQualitySelector(QualitySelector.from(Quality.FHD, androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(Quality.SD))).build()
                val vc = VideoCapture.withOutput(rec)
                provider.bindToLifecycle(owner, selector, preview, vc); videoCapture = vc; imageCapture = null
            } else {
                val ic = ImageCapture.Builder().setResolutionSelector(sel).build()
                provider.bindToLifecycle(owner, selector, preview, ic); imageCapture = ic; videoCapture = null
            }
        }.onFailure { error = Tr.t("No se pudo abrir la cámara: ", "Could not open camera: ") + it.message; com.zairvek.zaircut.data.DiagLog.error("CAMARA", "No se pudo abrir la cámara", it) }
    }
    LaunchedEffect(filter) {
        if (Build.VERSION.SDK_INT >= 31) previewView.setRenderEffect(filter.matrix?.let { RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(it)) })
    }
    LaunchedEffect(recording) { val t0 = System.currentTimeMillis(); while (recording != null) { elapsed = (System.currentTimeMillis() - t0) * 1000; delay(200) } }
    DisposableEffect(Unit) { onDispose { recording?.stop() } }

    fun saveToGallery(f: File, kind: MediaKind) {
        if (!toGallery) return
        runCatching {
            val (col, mime) = if (kind == MediaKind.VIDEO) MediaStore.Video.Media.EXTERNAL_CONTENT_URI to "video/mp4" else MediaStore.Images.Media.EXTERNAL_CONTENT_URI to "image/jpeg"
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, f.name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, (if (kind == MediaKind.VIDEO) "Movies" else "Pictures") + "/ZairCut") }
            ctx.contentResolver.insert(col, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { o -> f.inputStream().use { it.copyTo(o) } } }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black).safeDrawingPadding()) {
        if (!granted) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t("ZairCut necesita permiso de cámara para grabar. Puedes seguir editando sin él.", "ZairCut needs camera permission to record. You can keep editing without it."), color = Color.White)
                Button(onClick = { perms.launch(arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)) }) { Text(t("Permitir", "Allow")) }
            }
            return@Box
        }
        AndroidView({ previewView }, Modifier.fillMaxSize())
        sticker?.let { Text(it.removePrefix("emoji:"), Modifier.align(Alignment.Center), fontSize = 72.sp) }
        Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, t("Volver", "Back"), tint = Color.White) }
            Text(if (recording != null) "● " + TimeFormat.short(elapsed) else "", color = Color.Red, modifier = Modifier.weight(1f))
            IconButton(onClick = { front = !front }) { Icon(Icons.Filled.Cameraswitch, t("Cambiar cámara", "Switch camera"), tint = Color.White) }
        }
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(8.dp)) {
            ChoiceChips(listOf(true to t("Video", "Video"), false to t("Foto", "Photo")), video, { if (recording == null) video = it })
            ChoiceChips(listOf(AspectRatio.RATIO_16_9 to "16:9", AspectRatio.RATIO_4_3 to "4:3"), ratio, { if (recording == null) ratio = it })
            ChoiceChips(camFilters.map { it to it.es }, filter, { filter = it })
            ChoiceChips(listOf<String?>(null) .map { it to t("Sin sticker", "No sticker") } + Stickers.emojis.take(12).map { it to it.removePrefix("emoji:") }, sticker, { sticker = it })
            ToggleRow(t("Retoque de piel (se aplica en el editor)", "Skin retouch (applied in the editor)"), beauty, { beauty = it })
            ToggleRow(t("Guardar también en la galería", "Also save to gallery"), toGallery, { toGallery = it })
            if (!micGranted && video) Text(t("Sin permiso de micrófono el video se graba sin sonido.", "Without microphone permission video is recorded without sound."), color = Color.White, style = MaterialTheme.typography.bodySmall)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Text("${captured.size}", color = Color.White)
                IconButton(onClick = {
                    error = null
                    if (!video) {
                        val f = File(outDir, "foto_${System.currentTimeMillis()}.jpg")
                        imageCapture?.takePicture(ImageCapture.OutputFileOptions.Builder(f).build(), ContextCompat.getMainExecutor(ctx), object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(r: ImageCapture.OutputFileResults) { captured += f to MediaKind.IMAGE; saveToGallery(f, MediaKind.IMAGE) }
                            override fun onError(e: ImageCaptureException) { error = e.message; com.zairvek.zaircut.data.DiagLog.error("CAMARA", "Error al tomar foto", e) }
                        })
                    } else if (recording == null) {
                        val vc = videoCapture ?: return@IconButton
                        val f = File(outDir, "video_${System.currentTimeMillis()}.mp4")
                        var pending = vc.output.prepareRecording(ctx, FileOutputOptions.Builder(f).build())
                        if (micGranted) pending = pending.withAudioEnabled()
                        recording = pending.start(ContextCompat.getMainExecutor(ctx)) { ev ->
                            if (ev is VideoRecordEvent.Finalize) {
                                if (ev.hasError() && ev.error != VideoRecordEvent.Finalize.ERROR_SOURCE_INACTIVE) { error = Tr.t("Error al grabar: ", "Recording error: ") + ev.error; com.zairvek.zaircut.data.DiagLog.error("CAMARA", "Error al grabar: ${ev.error}", ev.cause) }
                                if (f.exists() && f.length() > 0) { captured += f to MediaKind.VIDEO; saveToGallery(f, MediaKind.VIDEO) }
                            }
                        }
                    } else { recording?.stop(); recording = null }
                }, modifier = Modifier.size(84.dp).background(Color.White, CircleShape)) {
                    Icon(if (!video) Icons.Filled.PhotoCamera else if (recording != null) Icons.Filled.Stop else Icons.Filled.FiberManualRecord, t("Capturar", "Capture"), Modifier.size(48.dp), tint = if (video) Color.Red else Color.Black)
                }
                Button(enabled = captured.isNotEmpty() && recording == null, onClick = {
                    if (projectId != null) {
                        // el editor está abierto: le pasamos las capturas para no pisar sus cambios
                        val files = container.projects.files(projectId)
                        for ((f, _) in captured) {
                            val dst = File(files.derived, f.name); f.copyTo(dst, overwrite = true); f.delete()
                            com.zairvek.zaircut.ui.ai.PendingInserts.add(com.zairvek.zaircut.ui.ai.PendingInserts.Item(projectId, dst, "main", Tr.t("Cámara", "Camera"), MediaOrigin.CAMERA, "Grabación del usuario", filter.id, beauty, sticker))
                        }
                        captured.clear(); nav.back(); return@Button
                    }
                    scope.launch {
                        val id = withContext(Dispatchers.IO) {
                            val p0 = container.projects.create(Tr.t("Grabación", "Recording"), CanvasSettings(if (ratio == AspectRatio.RATIO_16_9) 9 else 3, if (ratio == AspectRatio.RATIO_16_9) 16 else 4))
                            val files = container.projects.files(p0.id)
                            val assets = captured.map { (f, _) ->
                                val dst = File(files.derived, f.name); f.copyTo(dst, overwrite = true); f.delete()
                                container.importer.importFile(dst, MediaOrigin.CAMERA, files)
                            }
                            var (p, ids) = TimelineOps.insertIntoMain(p0, assets)
                            for (cid in ids) p = TimelineOps.updateClip(p, cid) { c ->
                                c.copy(visual = c.visual.copy(filter = filter.id?.let { FilterRef(it, 1f) }, retouch = if (beauty) RetouchSettings(smoothSkin = 0.4f) else c.visual.retouch))
                            }
                            sticker?.let { s -> p = TimelineOps.addSticker(p, s, p.mainTrack.clips.firstOrNull { it.id in ids }?.startUs ?: 0, ids.sumOf { id -> p.findClip(id)?.second?.durationUs ?: 0L }).first }
                            container.projects.save(p); p.id
                        }
                        captured.clear()
                        if (projectId != null) nav.back() else nav.replace(Route.Editor(id))
                    }
                }) { Text(t("Usar", "Use")) }
            }
            error?.let { Text(it, color = Color(0xFFFF6B6B)) }
        }
    }
}
