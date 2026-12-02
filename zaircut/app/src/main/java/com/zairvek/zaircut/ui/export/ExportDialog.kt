package com.zairvek.zaircut.ui.export

import androidx.compose.material.icons.filled.Close
import android.content.Intent
import android.media.MediaCodecList
import android.media.MediaFormat
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.core.export.ExportMath
import com.zairvek.zaircut.core.model.ExportSettings
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.VideoCodec
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.engine.ExportKind
import com.zairvek.zaircut.engine.ExportManager
import com.zairvek.zaircut.engine.ExportRequest
import com.zairvek.zaircut.engine.ExportState
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalSettings
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LiveSlider
import com.zairvek.zaircut.ui.common.SectionTitle
import com.zairvek.zaircut.ui.common.ToggleRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.editor.EditorViewModel
import kotlinx.coroutines.launch

/** Comprueba si algún codificador admite el tamaño y la frecuencia pedidos. */
fun encoderSupports(mime: String, w: Int, h: Int, fps: Int): Boolean = runCatching {
    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder && it.supportedTypes.any { t -> t.equals(mime, true) } }.any { info ->
        val caps = info.getCapabilitiesForType(mime).videoCapabilities
        caps.areSizeAndRateSupported(w, h, fps.toDouble()) || caps.areSizeAndRateSupported(h, w, fps.toDouble())
    }
}.getOrDefault(false)

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ExportDialog(p: Project, vm: EditorViewModel, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val settings = LocalSettings.current
    val state by ExportManager.state.collectAsState()
    var kind by remember { mutableStateOf(ExportKind.VIDEO) }
    var short by remember { mutableStateOf(p.export.shortSide.takeIf { it > 0 } ?: settings.exportShortSide) }
    var fps by remember { mutableStateOf(settings.exportFps) }
    var codec by remember { mutableStateOf(if (settings.exportHevc) VideoCodec.H265 else VideoCodec.H264) }
    var customBitrate by remember { mutableStateOf(false) }
    var bitrateMbps by remember { mutableFloatStateOf(10f) }
    var folder by remember { mutableStateOf(settings.exportFolderUri) }
    var name by remember { mutableStateOf(p.name) }
    var stable by remember { mutableStateOf(p.export.stableMode) }
    var watermark by remember { mutableStateOf(p.export.includeWatermark) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val container = LocalContainer.current
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            folder = uri.toString()
            scope.launch { container.settings.update { it.copy(exportFolderUri = uri.toString()) } }
        }
    }
    val notifPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val (w, h) = p.canvas.sizeFor(short)
    val mime = if (codec == VideoCodec.H265) MediaFormat.MIMETYPE_VIDEO_HEVC else MediaFormat.MIMETYPE_VIDEO_AVC
    val supported = remember(w, h, fps, codec) { encoderSupports(mime, w, h, fps) }
    val hevcAvailable = remember { encoderSupports(MediaFormat.MIMETYPE_VIDEO_HEVC, 1280, 720, 30) }
    val autoBr = ExportMath.recommendedBitrate(w, h, fps, codec)
    val br = if (customBitrate) (bitrateMbps * 1_000_000).toInt() else autoBr
    val est = ExportMath.estimateBytes(p.durationUs, br, 192_000, kind != ExportKind.AUDIO_ONLY)
    val maxSourceFps = p.media.filter { it.kind.name == "VIDEO" }.maxOfOrNull { it.frameRate } ?: 30f

    Dialog(onDismissRequest = { if (state !is ExportState.Running && state !is ExportState.Preparing) { ExportManager.reset(); onDismiss() } }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize()) {
            // cabecera fija
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                androidx.compose.material3.IconButton(onClick = { if (state !is ExportState.Running && state !is ExportState.Preparing) { ExportManager.reset(); onDismiss() } }) {
                    androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Filled.Close, t("Cerrar", "Close"))
                }
                Text(t("Exportar video", "Export video"), style = MaterialTheme.typography.titleLarge)
            }
            // opciones desplazables; el botón de exportar queda siempre visible abajo
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
                when (val s = state) {
                    is ExportState.Preparing, is ExportState.Running -> {
                        val prog = (s as? ExportState.Running)?.progress
                        val msg = if (s is ExportState.Running) s.message else (s as ExportState.Preparing).message
                        Spacer(Modifier.height(24.dp))
                        Text(msg, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleMedium)
                        if (prog != null) LinearProgressIndicator(progress = { prog }, Modifier.fillMaxWidth().padding(16.dp)) else LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
                        (s as? ExportState.Running)?.etaMs?.let { Text(t("Tiempo restante estimado: ", "Estimated time left: ") + TimeFormat.short(it * 1000), Modifier.padding(horizontal = 16.dp)) }
                        Hint(t("Puedes salir de la app: la exportación sigue en segundo plano con una notificación.", "You can leave the app: export continues in the background with a notification."))
                        OutlinedButton(onClick = { ExportManager.cancel() }, modifier = Modifier.padding(16.dp)) { Text(t("Cancelar exportación", "Cancel export")) }
                        return@Column
                    }
                    is ExportState.Done -> {
                        Text(t("Exportación completada", "Export complete"), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        Text(s.displayPath, Modifier.padding(horizontal = 16.dp))
                        Text(ExportMath.humanBytes(s.sizeBytes), Modifier.padding(horizontal = 16.dp))
                        Text(t("Comprobación: ", "Check: ") + s.check, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(s.uri, ctx.contentResolver.getType(s.uri) ?: "video/mp4").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)) }) { Text(t("Ver resultado", "View result")) }
                            OutlinedButton(onClick = { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType(ctx.contentResolver.getType(s.uri) ?: "video/mp4").putExtra(Intent.EXTRA_STREAM, s.uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), Tr.t("Compartir", "Share"))) }) { Text(t("Compartir", "Share")) }
                        }
                        TextButton(onClick = { ExportManager.reset(); onDismiss() }, modifier = Modifier.padding(8.dp)) { Text(t("Cerrar", "Close")) }
                        return@Column
                    }
                    is ExportState.Failed -> {
                        Text(s.message, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
                        Text(s.detail.take(400), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
                        Hint(t("Prueba el modo estable, una resolución menor o H.264.", "Try stable mode, a lower resolution or H.264."))
                        TextButton(onClick = { ExportManager.reset() }, modifier = Modifier.padding(8.dp)) { Text(t("Volver", "Back")) }
                        return@Column
                    }
                    is ExportState.Cancelled -> { Text(t("Exportación cancelada. El proyecto no ha cambiado.", "Export cancelled. The project is unchanged."), Modifier.padding(16.dp)); TextButton(onClick = { ExportManager.reset() }) { Text("OK") } }
                    ExportState.Idle -> {}
                }
                SectionTitle(t("Tipo", "Type"))
                ChoiceChips(listOf(ExportKind.VIDEO to "Video MP4", ExportKind.AUDIO_ONLY to t("Solo audio (M4A)", "Audio only (M4A)"), ExportKind.GIF to "GIF", ExportKind.FRAME to t("Fotograma actual (PNG)", "Current frame (PNG)")), kind, { kind = it })
                if (kind == ExportKind.VIDEO || kind == ExportKind.FRAME) {
                    SectionTitle(t("Resolución", "Resolution"))
                    ChoiceChips(ExportMath.RESOLUTIONS.map { it to (if (it == 2160) "4K" else "${it}p") }, short, { short = it })
                }
                if (kind == ExportKind.VIDEO) {
                    SectionTitle("FPS")
                    ChoiceChips(ExportMath.FPS.map { it to "$it" }, fps, { fps = it })
                    if (fps > maxSourceFps + 1) Hint(t("El material original tiene ${maxSourceFps.toInt()} FPS: el video no tendrá más fotogramas reales. Para más fluidez usa AI Enhancer → Interpolación.", "The source is ${maxSourceFps.toInt()} FPS: the video won't get more real frames. For smoother motion use AI Enhancer → Interpolation."))
                    SectionTitle(t("Códec", "Codec"))
                    ChoiceChips(listOf(VideoCodec.H264 to "H.264 (compatible)", VideoCodec.H265 to "H.265 / HEVC"), codec, { if (it == VideoCodec.H264 || hevcAvailable) codec = it })
                    if (!hevcAvailable) Hint(t("Este dispositivo no tiene codificador H.265.", "This device has no H.265 encoder."))
                    Text("${w}×$h · " + (if (supported) t("admitido por el codificador", "supported by the encoder") else t("puede no estar admitido: se usará la opción más cercana", "may not be supported: the closest option will be used")), Modifier.padding(horizontal = 16.dp), color = if (supported) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error)
                    ToggleRow(t("Bitrate personalizado", "Custom bitrate"), customBitrate, { customBitrate = it }, t("Automático: ${ExportMath.humanBitrate(autoBr)}", "Auto: ${ExportMath.humanBitrate(autoBr)}"))
                    if (customBitrate) LiveSlider(t("Bitrate de video", "Video bitrate"), bitrateMbps, 1f..100f, format = { "%.0f Mb/s".format(it) }, onLive = { bitrateMbps = it }) { bitrateMbps = it }
                    ToggleRow(t("Modo de exportación estable", "Stable export mode"), stable, { stable = it }, t("Más compatible si un dispositivo falla con orientación vertical o 4K.", "More compatible if a device fails with portrait or 4K."))
                    ToggleRow(t("Incluir mi marca de agua", "Include my watermark"), watermark, { watermark = it }, t("Solo si configuraste una en el editor; ZairCut no añade ninguna.", "Only if you set one in the editor; ZairCut adds none."))
                    Text(t("Tamaño estimado: ", "Estimated size: ") + ExportMath.humanBytes(est) + " · " + TimeFormat.short(p.durationUs), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
                }
                if (kind == ExportKind.GIF) Hint(t("GIF a 480 px y 15 FPS, máximo 15 s desde el cursor.", "GIF at 480 px and 15 FPS, up to 15 s from the playhead."))
                SectionTitle(t("Destino", "Destination"))
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(t("Nombre del archivo", "File name")) }, singleLine = true)
                ChoiceChips(listOf(false to t("Galería", "Gallery"), true to t("Carpeta elegida", "Chosen folder")), folder != null, { useFolder -> if (useFolder) pickFolder.launch(null) else folder = null })
                folder?.let { Text(Uri.parse(it).lastPathSegment ?: it, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall) }
                @Suppress("UNUSED_VARIABLE") val unused = ExportSettings()
            }
            if (state is ExportState.Idle) {
                androidx.compose.material3.HorizontalDivider()
                Button(onClick = {
                    val pp = p.copy(export = p.export.copy(shortSide = short, fps = fps, codec = codec, videoBitrate = if (customBitrate) br else 0, stableMode = stable, includeWatermark = watermark))
                    if (android.os.Build.VERSION.SDK_INT >= 33 && androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) notifPerm.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                    vm.edit(Tr.t("Ajustes de exportación", "Export settings")) { it.copy(export = pp.export) }
                    vm.save(true)
                    val at = vm.position.value
                    ExportManager.start(ctx, pp, ExportRequest(kind, short, fps, codec, if (customBitrate) br else 0, 192_000, folder, name,
                        fromUs = if (kind == ExportKind.FRAME || kind == ExportKind.GIF) at else 0, toUs = if (kind == ExportKind.GIF) at + 15_000_000 else Long.MAX_VALUE, stableMode = stable))
                }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).height(56.dp), shape = androidx.compose.foundation.shape.RoundedCornerShape(50)) {
                    Text(t("Exportar", "Export"), style = MaterialTheme.typography.titleMedium, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                }
            }
            }
        }
    }
}
