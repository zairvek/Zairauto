package com.zairvek.zaircut.engine

import com.zairvek.zaircut.ui.common.Tr
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.export.ExportMath
import com.zairvek.zaircut.core.gif.GifEncoder
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.VideoCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

enum class ExportKind { VIDEO, AUDIO_ONLY, GIF, FRAME }

data class ExportRequest(
    val kind: ExportKind = ExportKind.VIDEO,
    val shortSide: Int = 1080,
    val fps: Int = 30,
    val codec: VideoCodec = VideoCodec.H264,
    val videoBitrate: Int = 0,
    val audioBitrate: Int = 192_000,
    /** Carpeta elegida (árbol SAF); null = galería (Movies/ZairCut o Pictures/ZairCut). */
    val folderUri: String? = null,
    val fileName: String = "",
    /** Rango para GIF/fotograma/selección. */
    val fromUs: Long = 0,
    val toUs: Long = Long.MAX_VALUE,
    val stableMode: Boolean = false,
)

sealed interface ExportState {
    data object Idle : ExportState
    data class Preparing(val message: String) : ExportState
    data class Running(val progress: Float, val etaMs: Long?, val message: String) : ExportState
    data class Done(val uri: Uri, val displayPath: String, val sizeBytes: Long, val check: String) : ExportState
    data class Failed(val message: String, val detail: String) : ExportState
    data object Cancelled : ExportState
}

class InsufficientStorageException(val needed: Long, val free: Long) :
    Exception("Espacio insuficiente: se necesitan ${ExportMath.humanBytes(needed)} y hay ${ExportMath.humanBytes(free)} libres")

/** Exporta proyectos con Transformer de Media3 aplicando exactamente la misma composición que la vista previa. */
@UnstableApi
private const val TAG = "zaircut-export"

class Exporter(private val context: Context) {
    @Volatile private var transformer: Transformer? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        Handler(Looper.getMainLooper()).post { transformer?.cancel() }
    }

    fun isHevcSupported(): Boolean = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.any { it.isEncoder && it.supportedTypes.any { t -> t.equals(MimeTypes.VIDEO_H265, true) } }

    /** Ejecuta la exportación. Debe llamarse desde una corrutina; Transformer corre en el hilo principal. */
    suspend fun export(project: Project, req: ExportRequest, onState: (ExportState) -> Unit): ExportState {
        cancelled = false
        val files = ProjectFiles(context, project.id)
        val resolver = MediaResolver(context, files)
        val factory = CompositionFactory(context, resolver)
        val p = when (req.kind) {
            ExportKind.FRAME -> TimelineOps.slice(project, req.fromUs, req.fromUs + 120_000)
            ExportKind.GIF -> TimelineOps.slice(project, req.fromUs, minOf(req.toUs, req.fromUs + 15_000_000))
            else -> if (req.fromUs > 0 || req.toUs < project.durationUs) TimelineOps.slice(project, req.fromUs, minOf(req.toUs, project.durationUs)) else project
        }
        val short = when (req.kind) { ExportKind.GIF -> minOf(req.shortSide, 480); else -> req.shortSide }
        val fps = when (req.kind) { ExportKind.GIF -> minOf(req.fps, 15); else -> req.fps }
        val (w, h) = p.canvas.sizeFor(short)
        val codec = if (req.codec == VideoCodec.H265 && isHevcSupported()) VideoCodec.H265 else VideoCodec.H264
        val vbr = if (req.videoBitrate > 0) req.videoBitrate else ExportMath.recommendedBitrate(w, h, fps, codec)

        // espacio
        val estimate = ExportMath.estimateBytes(p.durationUs, vbr, req.audioBitrate, req.kind != ExportKind.AUDIO_ONLY)
        val free = StatFs(context.cacheDir.path).availableBytes
        if (!ExportMath.hasEnoughSpace(free, estimate)) {
            val e = InsufficientStorageException(ExportMath.requiredFreeBytes(estimate), free)
            return ExportState.Failed(e.message!!, "Libera espacio o elige menor resolución o bitrate.").also(onState)
        }

        onState(ExportState.Preparing("Analizando audio y preparando efectos…"))
        android.util.Log.i(TAG, "preparando ${req.kind} ${w}x$h@$fps ${codec} ${p.durationUs} us")
        val out = File(context.cacheDir, "export/${project.id}_${System.currentTimeMillis()}." + (if (req.kind == ExportKind.AUDIO_ONLY) "m4a" else "mp4")).apply { parentFile?.mkdirs() }
        val prepared = withContext(Dispatchers.IO) {
            LoudnessCache.computeMissing(context, p, resolver)
            val vad = if (p.ducking.enabled) VoiceActivity(context, resolver) else null
            factory.prepare(p, CompositionFactory.Purpose.EXPORT, w, h, vad)
        }
        if (cancelled) return ExportState.Cancelled.also(onState)
        val built = factory.build(p, CompositionFactory.Purpose.EXPORT, prepared, w, h, fps, audioOnly = req.kind == ExportKind.AUDIO_ONLY)
        android.util.Log.i(TAG, "composición lista: ${built.composition.sequences.size} secuencias")
        var lastLogged = -1

        val start = System.currentTimeMillis()
        val result = try {
            runTransformer(built.composition, out, codec, vbr, req) { prog ->
                val decile = (prog * 10).toInt()
                if (decile != lastLogged) { lastLogged = decile; android.util.Log.i(TAG, "progreso ${(prog * 100).toInt()} % tras ${System.currentTimeMillis() - start} ms") }
                onState(ExportState.Running(prog, ExportMath.etaMs(System.currentTimeMillis() - start, prog), "Exportando ${(prog * 100).toInt()} %"))
            }
        } catch (e: ExportException) {
            com.zairvek.zaircut.data.DiagLog.error("EXPORTAR", "Falló tras ${System.currentTimeMillis() - start} ms: ${e.errorCodeName} (${req.kind} ${w}x$h@$fps ${codec})", e)
            out.delete()
            return if (cancelled) ExportState.Cancelled.also(onState) else ExportState.Failed(
                "La exportación falló (${e.errorCodeName}). El proyecto no se ha modificado.",
                (e.message ?: "") + (e.cause?.let { "\n" + it.message } ?: ""),
            ).also(onState)
        } catch (e: kotlinx.coroutines.CancellationException) {
            out.delete(); transformer?.cancel(); throw e
        }
        android.util.Log.i(TAG, "codificado en ${System.currentTimeMillis() - start} ms, ${result.fileSizeBytes} bytes")
        if (cancelled) { out.delete(); return ExportState.Cancelled.also(onState) }

        onState(ExportState.Preparing("Guardando…"))
        return withContext(Dispatchers.IO) {
            try {
                val saved = when (req.kind) {
                    ExportKind.GIF -> saveGif(out, p, fps, req)
                    ExportKind.FRAME -> saveFrame(out, req)
                    else -> save(out, req, if (req.kind == ExportKind.AUDIO_ONLY) "audio/mp4" else "video/mp4", if (req.kind == ExportKind.AUDIO_ONLY) "m4a" else "mp4")
                }
                val check = verify(saved.first, req.kind, result, p.durationUs, w, h)
                ExportState.Done(saved.first, saved.second, result.fileSizeBytes, check)
            } catch (e: Exception) {
                ExportState.Failed("No se pudo guardar el archivo: ${e.message}", e.toString())
            } finally {
                out.delete()
            }
        }.also(onState)
    }

    private suspend fun runTransformer(comp: Composition, out: File, codec: VideoCodec, bitrate: Int, req: ExportRequest, onProgress: (Float) -> Unit): ExportResult =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val enc = DefaultEncoderFactory.Builder(context)
                    .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(bitrate).build())
                    .setEnableFallback(true)
                    .build()
                val handler = Handler(Looper.getMainLooper())
                val holder = ProgressHolder()
                var poll: Runnable? = null
                val t = Transformer.Builder(context)
                    .setVideoMimeType(if (codec == VideoCodec.H265) MimeTypes.VIDEO_H265 else MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .setEncoderFactory(enc)
                    .setPortraitEncodingEnabled(!req.stableMode)
                    // margen para dispositivos lentos: compilar shaders y preparar capas puede tardar varios segundos
                    .setMaxDelayBetweenMuxerSamplesMs(60_000)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            poll?.let { handler.removeCallbacks(it) }
                            if (cont.isActive) cont.resume(exportResult)
                        }
                        override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                            poll?.let { handler.removeCallbacks(it) }
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()
                transformer = t
                t.start(comp, out.absolutePath)
                poll = object : Runnable {
                    override fun run() {
                        if (t.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
                        handler.postDelayed(this, 300)
                    }
                }
                handler.post(poll!!)
                cont.invokeOnCancellation { handler.post { t.cancel() } }
            }
        }

    private fun baseName(req: ExportRequest, ext: String): String {
        val n = req.fileName.ifBlank { "ZairCut_" + java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT).format(java.util.Date()) }
        return n.replace(Regex("[\\\\/:*?\"<>|]"), "_") + "." + ext
    }

    /** Copia el resultado a la galería (MediaStore) o a la carpeta elegida (SAF). */
    private fun save(src: File, req: ExportRequest, mime: String, ext: String): Pair<Uri, String> {
        val name = baseName(req, ext)
        req.folderUri?.let { folder ->
            val dir = DocumentFile.fromTreeUri(context, Uri.parse(folder)) ?: throw IllegalStateException("Carpeta no disponible")
            val f = dir.createFile(mime, name) ?: throw IllegalStateException("No se pudo crear el archivo en la carpeta")
            context.contentResolver.openOutputStream(f.uri)?.use { o -> src.inputStream().use { it.copyTo(o) } }
            return f.uri to "${dir.name ?: "Carpeta"}/$name"
        }
        val isAudio = mime.startsWith("audio/")
        val isImage = mime.startsWith("image/")
        val collection = when {
            isAudio -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            isImage -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            else -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val rel = (if (isAudio) Environment.DIRECTORY_MUSIC else if (isImage) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_MOVIES) + "/ZairCut"
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(collection, values) ?: throw IllegalStateException("No se pudo crear el archivo en la galería")
        context.contentResolver.openOutputStream(uri)?.use { o -> src.inputStream().use { it.copyTo(o) } }
        values.clear(); values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        context.contentResolver.update(uri, values, null, null)
        return uri to "$rel/$name"
    }

    private fun saveFrame(mp4: File, req: ExportRequest): Pair<Uri, String> {
        val r = MediaMetadataRetriever()
        val bmp = try { r.setDataSource(mp4.absolutePath); r.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST) } finally { r.release() }
            ?: throw IllegalStateException("No se pudo leer el fotograma")
        val f = File(mp4.parentFile, mp4.nameWithoutExtension + ".png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return try { save(f, req, "image/png", "png") } finally { f.delete() }
    }

    private fun saveGif(mp4: File, p: Project, fps: Int, req: ExportRequest): Pair<Uri, String> {
        val r = MediaMetadataRetriever()
        val f = File(mp4.parentFile, mp4.nameWithoutExtension + ".gif")
        try {
            r.setDataSource(mp4.absolutePath)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) * 1000
            val step = 1_000_000L / fps
            var enc: GifEncoder? = null
            f.outputStream().buffered().use { os ->
                var t = 0L
                while (t < dur) {
                    if (cancelled) throw InterruptedException()
                    val b = r.getFrameAtTime(t, MediaMetadataRetriever.OPTION_CLOSEST) ?: break
                    val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
                    if (enc == null) enc = GifEncoder(os, b.width, b.height)
                    enc!!.addFrame(px, 1000.0 / fps)
                    b.recycle()
                    t += step
                }
                enc?.finish() ?: throw IllegalStateException("Sin fotogramas")
            }
        } finally { r.release() }
        return try { save(f, req, "image/gif", "gif") } finally { f.delete() }
    }

    /** Comprueba el archivo final: duración, tamaño y orientación. */
    private fun verify(uri: Uri, kind: ExportKind, res: ExportResult, expectedUs: Long, w: Int, h: Int): String {
        if (kind == ExportKind.GIF || kind == ExportKind.FRAME) return Tr.t("Guardado.", "Saved.")
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val dur = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0) * 1000
            val vw = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val vh = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val (dw, dh) = if (rot % 180 != 0) vh to vw else vw to vh
            val durOk = kotlin.math.abs(dur - expectedUs) < 250_000
            val sizeOk = kind == ExportKind.AUDIO_ONLY || (dw == w && dh == h)
            buildString {
                append(if (durOk) Tr.t("Duración correcta", "Duration correct") else Tr.t("Duración distinta a la esperada", "Duration differs from expected"))
                append(Tr.t(" (%.2f s de %.2f s)", " (%.2f s of %.2f s)").format(dur / 1e6, expectedUs / 1e6))
                if (kind == ExportKind.VIDEO) append(if (sizeOk) Tr.t("; tamaño ${dw}×$dh correcto", "; size ${dw}×$dh correct") else Tr.t("; tamaño ${dw}×$dh (esperado ${w}×$h)", "; size ${dw}×$dh (expected ${w}×$h)"))
                append(Tr.t("; códec ", "; codec ") + (res.videoMimeType ?: res.audioMimeType ?: "?"))
            }
        } catch (e: Exception) { Tr.t("No se pudo verificar: ", "Could not verify: ") + e.message } finally { r.release() }
    }
}
