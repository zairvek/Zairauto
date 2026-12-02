package com.zairvek.zaircut.ai

import android.content.Context
import android.graphics.Bitmap



import com.google.mlkit.vision.common.InputImage

import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.segmentation.Segmentation
import com.google.mlkit.vision.segmentation.selfie.SelfieSegmenterOptions
import com.zairvek.zaircut.core.audio.NoiseReducer
import com.zairvek.zaircut.core.audio.Pcm
import com.zairvek.zaircut.core.audio.Wav
import com.zairvek.zaircut.core.autocut.AutoCut
import com.zairvek.zaircut.core.beat.BeatDetector
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.core.vision.FrameInterpolator
import com.zairvek.zaircut.core.vision.Gray
import com.zairvek.zaircut.core.vision.Inpaint
import com.zairvek.zaircut.core.vision.LkTracker
import com.zairvek.zaircut.core.vision.Reframe
import com.zairvek.zaircut.core.vision.Similarity
import com.zairvek.zaircut.core.vision.Stabilizer
import com.zairvek.zaircut.core.vision.TrackData
import com.zairvek.zaircut.core.vision.TrackPoint
import com.zairvek.zaircut.engine.AudioDecoder
import com.zairvek.zaircut.engine.DerivedJson
import com.zairvek.zaircut.engine.FaceFrame
import com.zairvek.zaircut.engine.FaceTrack
import com.zairvek.zaircut.engine.MaskSequenceFile
import com.zairvek.zaircut.engine.MediaResolver
import kotlinx.coroutines.tasks.await
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

typealias Progress = (Float, String) -> Unit

/** Comprueba la cancelación de la corrutina actual (lanza CancellationException). */
suspend fun checkCancel() = kotlinx.coroutines.currentCoroutineContext().let { if (it[kotlinx.coroutines.Job]?.isActive == false) throw kotlinx.coroutines.CancellationException() }

fun Bitmap.scaledMax(maxSide: Int): Bitmap {
    val k = maxSide.toFloat() / max(width, height)
    return if (k >= 1f) this else Bitmap.createScaledBitmap(this, (width * k).roundToInt().coerceAtLeast(2), (height * k).roundToInt().coerceAtLeast(2), true)
}

fun Bitmap.toGray(): Gray { val px = IntArray(width * height); getPixels(px, 0, width, 0, 0, width, height); return Gray.fromArgb(px, width, height) }

/** Tiempo del original para un tiempo local del clip (velocidad e inversión incluidas). */
fun Clip.sourceAt(localUs: Long): Long {
    val src = source ?: return localUs
    val off = SpeedMath.outputToSourceUs(localUs, src.lengthUs, speed)
    return if (reversed) src.outUs - off else src.inUs + off
}

/** Procesamiento local en el dispositivo: no envía nada a internet. */
class LocalAi(private val context: Context, private val resolver: MediaResolver) {

    // ------------------------------------------------------------ inversión
    /** Genera una versión invertida (video y audio) del recurso completo. */
    suspend fun reverse(asset: MediaAsset, out: File, progress: Progress) {
        require(asset.kind == MediaKind.VIDEO || asset.kind == MediaKind.AUDIO)
        val uri = resolver.uriFor(asset)
        val audio = if (asset.hasAudio || asset.kind == MediaKind.AUDIO) runCatching { AudioDecoder.decode(context, uri) }.getOrNull() else null
        if (asset.kind == MediaKind.AUDIO) {
            val rev = reversePcm(audio ?: error("Sin audio"))
            Wav.write(out, rev); progress(1f, ""); return
        }
        FrameReader(context, uri).use { fr ->
            if (fr.frameCount <= 0) error("No se pudo contar los fotogramas")
            val probe = fr.frames(0, 1).first()
            val alreadyRotated = (fr.rotation % 180 != 0) && probe.width == fr.height
            val scale = min(1f, 1920f / max(probe.width, probe.height))
            val ew = (probe.width * scale).toInt(); val eh = (probe.height * scale).toInt()
            val enc = FrameEncoder(out, ew, eh, fr.fps, rotation = if (alreadyRotated) 0 else fr.rotation)
            if (audio != null) enc.withAudio()
            try {
                // el audio primero: espera en memoria (es pequeño) y el video va directo al archivo
                if (audio != null) enc.addAudio(reversePcm(audio))
                val chunk = 8
                var end = fr.frameCount
                while (end > 0) {
                    checkCancel()
                    val start = max(0, end - chunk)
                    val frames = fr.frames(start, end - start)
                    for (b in frames.asReversed()) { val s = if (scale < 1f) Bitmap.createScaledBitmap(b, ew, eh, true) else b; enc.addFrame(s); if (s !== b) s.recycle(); b.recycle() }
                    end = start
                    progress(1f - end.toFloat() / fr.frameCount, "")
                }
                enc.finish()
            } catch (e: Throwable) { enc.abort(); throw e }
        }
    }

    private fun reversePcm(p: Pcm): Pcm {
        val ch = p.channels; val n = p.frames
        val out = FloatArray(p.samples.size)
        for (f in 0 until n) for (c in 0 until ch) out[f * ch + c] = p.samples[(n - 1 - f) * ch + c]
        return Pcm(out, ch, p.sampleRate)
    }

    // ------------------------------------------------------------ reducción de ruido
    suspend fun denoise(asset: MediaAsset, out: File, strength: Float, progress: Progress) {
        val pcm = AudioDecoder.decode(context, resolver.uriFor(asset), progress = { progress(it * 0.3f, "Decodificando") })
        checkCancel()
        val res = NoiseReducer.process(pcm.samples, pcm.channels, NoiseReducer.Options(strength = strength), progress = { progress(0.3f + it * 0.65f, "Reduciendo ruido") })
        Wav.write(out, Pcm(res, pcm.channels, pcm.sampleRate))
        progress(1f, "")
    }

    // ------------------------------------------------------------ pulsos
    suspend fun beats(asset: MediaAsset, mode: BeatDetector.Mode, progress: Progress): BeatDetector.Result {
        val pcm = AudioDecoder.decode(context, resolver.uriFor(asset), targetRate = 22050, mono = true, progress = { progress(it * 0.6f, "") })
        checkCancel()
        return BeatDetector.analyze(pcm.samples, pcm.sampleRate, mode).also { progress(1f, "") }
    }

    // ------------------------------------------------------------ segmentación (recorte de persona)
    /** Máscara de persona por fotograma con ML Kit Selfie Segmentation (modelo incluido en la APK). */
    suspend fun segmentPerson(asset: MediaAsset, clip: Clip, out: File, fps: Float = 15f, progress: Progress) {
        val seg = Segmentation.getClient(SelfieSegmenterOptions.Builder().setDetectorMode(SelfieSegmenterOptions.STREAM_MODE).build())
        try {
            if (asset.kind == MediaKind.IMAGE) {
                val bmp = resolver.bitmap(asset, 512) ?: error("No se pudo leer la imagen")
                val (mw, mh) = maskSize(bmp.width, bmp.height)
                val w = MaskSequenceFile.Writer(out, mw, mh, 1f)
                w.add(segmentFrame(seg, bmp, mw, mh)); w.close(); progress(1f, ""); return
            }
            FrameReader(context, resolver.uriFor(asset)).use { fr ->
                val src = clip.source ?: error("Clip sin origen")
                val first = fr.frameAt(src.inUs, 384) ?: error("No se pudo leer el video")
                val (mw, mh) = maskSize(first.width, first.height)
                val writer = MaskSequenceFile.Writer(out, mw, mh, fps)
                val total = (src.outUs / 1e6 * fps).toInt() + 1
                val blank = ByteArray(mw * mh)
                for (i in 0 until total) {
                    checkCancel()
                    val t = (i / fps * 1e6).toLong()
                    if (t < src.inUs - 200_000) { writer.add(blank); continue }
                    val bmp = fr.frameAt(t, 384) ?: run { writer.add(blank); null } ?: continue
                    writer.add(segmentFrame(seg, bmp, mw, mh))
                    bmp.recycle()
                    progress(i.toFloat() / total, "")
                }
                writer.close()
            }
        } finally { seg.close() }
    }

    private fun maskSize(w: Int, h: Int): Pair<Int, Int> { val k = 256f / max(w, h); return (w * k).roundToInt().coerceAtLeast(16) to (h * k).roundToInt().coerceAtLeast(16) }

    private suspend fun segmentFrame(seg: com.google.mlkit.vision.segmentation.Segmenter, bmp: Bitmap, mw: Int, mh: Int): ByteArray {
        val m = seg.process(InputImage.fromBitmap(bmp, 0)).await()
        val buf = m.buffer; buf.rewind()
        val w = m.width; val h = m.height
        val conf = FloatArray(w * h); buf.asFloatBuffer().get(conf)
        val out = ByteArray(mw * mh)
        for (y in 0 until mh) for (x in 0 until mw) {
            val sx = (x * w / mw).coerceIn(0, w - 1); val sy = (y * h / mh).coerceIn(0, h - 1)
            out[y * mw + x] = (conf[sy * w + sx] * 255f).toInt().coerceIn(0, 255).toByte()
        }
        return out
    }

    // ------------------------------------------------------------ rostros
    suspend fun faces(asset: MediaAsset, clip: Clip, out: File, fps: Float = 10f, progress: Progress): FaceTrack {
        val det = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL).setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE).setMinFaceSize(0.12f).build())
        val frames = ArrayList<FaceFrame>()
        try {
            val times = if (asset.kind == MediaKind.IMAGE) listOf(0L) else {
                val src = clip.source ?: error("Clip sin origen")
                val n = ((src.lengthUs / 1e6) * fps).toInt().coerceAtLeast(1)
                (0..n).map { src.inUs + (it / fps * 1e6).toLong() }.filter { it <= src.outUs }
            }
            val reader = if (asset.kind == MediaKind.VIDEO) FrameReader(context, resolver.uriFor(asset)) else null
            try {
                times.forEachIndexed { i, t ->
                    checkCancel()
                    val bmp = (if (reader != null) reader.frameAt(t, 640) else resolver.bitmap(asset, 640)) ?: return@forEachIndexed
                    val faces = det.process(InputImage.fromBitmap(bmp, 0)).await()
                    val f = faces.maxByOrNull { it.boundingBox.width() * it.boundingBox.height() }
                    if (f != null) {
                        val w = bmp.width.toFloat(); val h = bmp.height.toFloat()
                        val b = f.boundingBox
                        fun lm(type: Int, fx: Float, fy: Float) = f.getLandmark(type)?.position?.let { listOf(it.x / w, it.y / h) } ?: listOf(fx, fy)
                        val le = lm(FaceLandmark.LEFT_EYE, (b.left + b.width() * 0.3f) / w, (b.top + b.height() * 0.38f) / h)
                        val re = lm(FaceLandmark.RIGHT_EYE, (b.left + b.width() * 0.7f) / w, (b.top + b.height() * 0.38f) / h)
                        val ml = f.getLandmark(FaceLandmark.MOUTH_LEFT)?.position; val mr = f.getLandmark(FaceLandmark.MOUTH_RIGHT)?.position; val mb = f.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position
                        val mouth = if (ml != null && mr != null) listOf((ml.x + mr.x) / 2 / w, ((ml.y + mr.y) / 2 + (mb?.y ?: ml.y)) / 2 / h, abs(mr.x - ml.x) * 1.3f / w, b.height() * 0.18f / h)
                            else listOf(b.exactCenterX() / w, (b.top + b.height() * 0.78f) / h, b.width() * 0.4f / w, b.height() * 0.15f / h)
                        frames += FaceFrame(t, listOf(b.exactCenterX() / w, b.exactCenterY() / h, b.width() / w, b.height() / h), le + re, mouth)
                    }
                    if (reader != null) bmp.recycle()
                    progress((i + 1f) / times.size, "")
                }
            } finally { reader?.close() }
        } finally { det.close() }
        val track = FaceTrack(frames)
        DerivedJson.writeFaces(out, track)
        return track
    }

    // ------------------------------------------------------------ AI Camera
    /** Reencuadre: detecta rostros y genera keyframes de posición y escala del clip. */
    suspend fun aiCamera(asset: MediaAsset, clip: Clip, canvasAspect: Float, motion: Reframe.Motion, zoom: Float, faceFile: File, highlightsUs: List<Long>, progress: Progress): com.zairvek.zaircut.core.model.KeyframeSet {
        val track = faces(asset, clip, faceFile, 8f) { p, d -> progress(p * 0.9f, d) }
        val dets = track.frames.map { f ->
            // del tiempo del original al tiempo local del clip
            val src = clip.source!!
            val local = SpeedMath.sourceToOutputUs((if (clip.reversed) src.outUs - f.timeUs else f.timeUs - src.inUs).coerceAtLeast(0), src.lengthUs, clip.speed)
            Reframe.Detection(local, f.face[0], f.face[1], f.face[2], 1f, false)
        }
        val fa = asset.displayWidth.toFloat() / max(1, asset.displayHeight)
        return Reframe.plan(dets, clip.durationUs, Reframe.Options(fa, canvasAspect, motion, zoom, highlightsUs)).also { progress(1f, "") }
    }

    // ------------------------------------------------------------ seguimiento
    /**
     * Sigue la caja (normalizada en el fotograma) desde el tiempo local [startLocalUs] hasta el final
     * del clip. Devuelve la trayectoria en tiempos locales del clip.
     */
    suspend fun track(asset: MediaAsset, clip: Clip, box: android.graphics.RectF, startLocalUs: Long, progress: Progress): TrackData {
        val fps = 15f
        val pts = ArrayList<TrackPoint>()
        FrameReader(context, resolver.uriFor(asset)).use { fr ->
            val step = (1e6 / fps).toLong()
            var local = startLocalUs
            val first = fr.frameAt(clip.sourceAt(local), 320) ?: error("No se pudo leer el video")
            val gw = first.width; val gh = first.height
            val t = LkTracker()
            t.start(first.toGray(), box.left * gw, box.top * gh, box.width() * gw, box.height() * gh)
            pts += TrackPoint(local, t.cx / gw, t.cy / gh, 1f, 0f, 1f)
            val total = max(1L, clip.durationUs - startLocalUs)
            while (true) {
                local += step
                if (local >= clip.durationUs) break
                checkCancel()
                val bmp = fr.frameAt(clip.sourceAt(local), 320) ?: break
                val ok = t.update(bmp.toGray())
                pts += TrackPoint(local, t.cx / gw, t.cy / gh, t.scale, t.rotation, if (ok) t.confidence else 0f)
                bmp.recycle()
                progress(((local - startLocalUs).toFloat() / total).coerceIn(0f, 1f), if (!ok) "Objetivo perdido: revisa y corrige" else "")
                if (!ok && pts.takeLast(8).all { it.confidence < 0.3f }) break
            }
        }
        return TrackData(clip.id, pts, box.width(), box.height())
    }

    // ------------------------------------------------------------ estabilización
    suspend fun stabilize(asset: MediaAsset, clip: Clip, strength: Float, progress: Progress): Stabilizer.Data {
        val src = clip.source ?: error("Clip sin origen")
        FrameReader(context, resolver.uriFor(asset)).use { fr ->
            val fps = min(30f, fr.fps)
            val step = (1e6 / fps).toLong()
            val times = ArrayList<Long>(); val motions = ArrayList<Similarity>()
            var t = src.inUs
            var prev: Gray? = null
            var scaleToSrc = 1f
            val total = src.lengthUs
            while (t <= src.outUs) {
                checkCancel()
                val bmp = fr.frameAt(t, 320) ?: break
                scaleToSrc = asset.displayWidth.toFloat().coerceAtLeast(1f) / bmp.width
                val g = bmp.toGray(); bmp.recycle()
                times += t
                if (prev != null) {
                    val lk = LkTracker(maxPoints = 120)
                    val feats = lk.goodFeatures(prev, 8f, 8f, prev.w - 16f, prev.h - 16f)
                    val a = ArrayList<FloatArray>(); val b = ArrayList<FloatArray>()
                    for ((p0, p1) in lk.flow(prev, g, feats)) { a += p0; b += p1 }
                    motions += Similarity.ransac(a, b)?.second ?: Similarity(1f, 0f, 0f, 0f)
                }
                prev = g
                t += step
                progress(((t - src.inUs).toFloat() / total).coerceIn(0f, 1f), "")
            }
            val corr = Stabilizer.smooth(times, motions, strength, fps).map { it.copy(dx = it.dx * scaleToSrc, dy = it.dy * scaleToSrc) }
            return Stabilizer.Data(clip.id, asset.displayWidth, asset.displayHeight, corr)
        }
    }

    // ------------------------------------------------------------ AI Remover local
    /**
     * Borra la zona marcada (máscara de trazos en coordenadas 0..1) en todo el tramo del clip
     * y genera un video nuevo. Usa mediana temporal (cámara fija) y difusión para el resto.
     */
    suspend fun remove(asset: MediaAsset, clip: Clip, strokes: List<com.zairvek.zaircut.core.model.BrushStroke>, out: File, follow: Boolean, progress: Progress) {
        val src = clip.source ?: error("Clip sin origen")
        if (asset.kind == MediaKind.IMAGE) {
            val bmp = (resolver.bitmap(asset, 2048) ?: error("No se pudo leer")).copy(Bitmap.Config.ARGB_8888, true)
            val w = bmp.width; val h = bmp.height
            val mask = rasterMask(strokes, w, h)
            val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
            Inpaint.fill(px, w, h, mask); bmp.setPixels(px, 0, w, 0, 0, w, h)
            out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            progress(1f, ""); return
        }
        FrameReader(context, resolver.uriFor(asset)).use { fr ->
            val fps = min(30f, fr.fps)
            val probe = fr.frameAt(src.inUs, 1280) ?: error("No se pudo leer el video")
            val w = probe.width; val h = probe.height
            val baseMask = rasterMask(strokes, w, h)
            val enc = FrameEncoder(out, w, h, fps)
            val audio = if (asset.hasAudio) runCatching { AudioDecoder.decode(context, resolver.uriFor(asset), src.inUs, src.outUs) }.getOrNull() else null
            if (audio != null) enc.withAudio()
            try {
                val step = (1e6 / fps).toLong()
                val window = ArrayDeque<IntArray>()
                var tracker: LkTracker? = null
                var dx = 0f; var dy = 0f
                var t = src.inUs
                val bbox = maskBox(baseMask, w, h)
                while (t <= src.outUs) {
                    checkCancel()
                    val bmp = fr.frameAt(t, 1280) ?: break
                    val frame = if (bmp.width != w || bmp.height != h) Bitmap.createScaledBitmap(bmp, w, h, true) else bmp
                    val px = IntArray(w * h); frame.getPixels(px, 0, w, 0, 0, w, h)
                    if (follow && bbox != null) {
                        val g = Gray.fromArgb(px, w, h)
                        if (tracker == null) { tracker = LkTracker(); tracker.start(g, bbox[0], bbox[1], bbox[2], bbox[3]) }
                        else if (tracker.update(g)) { dx = tracker.cx - (bbox[0] + bbox[2] / 2); dy = tracker.cy - (bbox[1] + bbox[3] / 2) }
                    }
                    val mask = if (dx != 0f || dy != 0f) shiftMask(baseMask, w, h, dx.roundToInt(), dy.roundToInt()) else baseMask
                    // mediana con fotogramas anteriores donde la zona estaba libre (cámara fija)
                    window.addLast(px.copyOf()); if (window.size > 6) window.removeFirst()
                    val filled = if (window.size >= 3 && !follow) Inpaint.temporalMedian(window.toList(), List(window.size) { k -> if (k == window.size - 1) mask.copyOf() else mask }, window.size - 1, 5) else px
                    val remaining = BooleanArray(w * h) { mask[it] && filled[it] == px[it] }
                    Inpaint.fill(filled, w, h, remaining, 120)
                    val outBmp = Bitmap.createBitmap(filled, w, h, Bitmap.Config.ARGB_8888)
                    enc.addFrame(outBmp); outBmp.recycle()
                    if (frame !== bmp) frame.recycle(); bmp.recycle()
                    t += step
                    progress(((t - src.inUs).toFloat() / src.lengthUs).coerceIn(0f, 1f), "")
                }
                if (audio != null) enc.addAudio(audio)
                enc.finish()
            } catch (e: Throwable) { enc.abort(); throw e }
        }
    }

    fun rasterMask(strokes: List<com.zairvek.zaircut.core.model.BrushStroke>, w: Int, h: Int): BooleanArray {
        val b = com.zairvek.zaircut.engine.BrushMask.render(strokes, w, h)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); b.recycle()
        return BooleanArray(w * h) { ((px[it] shr 16) and 0xFF) > 127 }
    }

    private fun maskBox(m: BooleanArray, w: Int, h: Int): FloatArray? {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (i in m.indices) if (m[i]) { val x = i % w; val y = i / w; if (x < x0) x0 = x; if (y < y0) y0 = y; if (x > x1) x1 = x; if (y > y1) y1 = y }
        return if (x1 < 0) null else floatArrayOf(x0.toFloat(), y0.toFloat(), (x1 - x0 + 1).toFloat(), (y1 - y0 + 1).toFloat())
    }

    private fun shiftMask(m: BooleanArray, w: Int, h: Int, dx: Int, dy: Int): BooleanArray {
        val o = BooleanArray(m.size)
        for (y in 0 until h) for (x in 0 until w) { val sx = x - dx; val sy = y - dy; if (sx in 0 until w && sy in 0 until h) o[y * w + x] = m[sy * w + sx] }
        return o
    }

    // ------------------------------------------------------------ AI Enhancer: interpolación de movimiento
    /** Duplica los FPS del tramo del clip generando fotogramas intermedios por flujo óptico de bloques. */
    suspend fun interpolate(asset: MediaAsset, clip: Clip, out: File, maxSide: Int = 1280, progress: Progress) {
        val src = clip.source ?: error("Clip sin origen")
        FrameReader(context, resolver.uriFor(asset)).use { fr ->
            val fps = min(30f, fr.fps)
            val step = (1e6 / fps).toLong()
            var t = src.inUs
            var prevBmp = fr.frameAt(t, maxSide) ?: error("No se pudo leer el video")
            val w = prevBmp.width; val h = prevBmp.height
            val enc = FrameEncoder(out, w, h, fps * 2)
            val audio = if (asset.hasAudio) runCatching { AudioDecoder.decode(context, resolver.uriFor(asset), src.inUs, src.outUs) }.getOrNull() else null
            if (audio != null) enc.withAudio()
            try {
                val fs = 0.25f
                val sw = (w * fs).toInt().coerceAtLeast(16); val sh = (h * fs).toInt().coerceAtLeast(16)
                var prevPx = IntArray(w * h).also { prevBmp.getPixels(it, 0, w, 0, 0, w, h) }
                var prevSmall = Bitmap.createScaledBitmap(prevBmp, sw, sh, true).toGray()
                enc.addFrame(prevBmp)
                while (true) {
                    t += step
                    if (t > src.outUs) break
                    checkCancel()
                    val b = fr.frameAt(t, maxSide) ?: break
                    val cur = if (b.width != w || b.height != h) Bitmap.createScaledBitmap(b, w, h, true) else b
                    val curPx = IntArray(w * h).also { cur.getPixels(it, 0, w, 0, 0, w, h) }
                    val curSmall = Bitmap.createScaledBitmap(cur, sw, sh, true).toGray()
                    val flow = FrameInterpolator.blockFlow(prevSmall, curSmall, 8, 6)
                    val mid = FrameInterpolator.interpolate(prevPx, curPx, w, h, 0.5f, flow, sw, sh, 1f / fs)
                    val midBmp = Bitmap.createBitmap(mid, w, h, Bitmap.Config.ARGB_8888)
                    enc.addFrame(midBmp); midBmp.recycle()
                    enc.addFrame(cur)
                    prevBmp.recycle(); prevBmp = cur; prevPx = curPx; prevSmall = curSmall
                    if (b !== cur) b.recycle()
                    progress(((t - src.inUs).toFloat() / src.lengthUs).coerceIn(0f, 1f), "")
                }
                if (audio != null) enc.addAudio(audio)
                enc.finish()
            } catch (e: Throwable) { enc.abort(); throw e }
        }
    }

    // ------------------------------------------------------------ análisis para Auto Cut
    suspend fun analyzeForAutoCut(asset: MediaAsset, progress: Progress): AutoCut.MediaAnalysis {
        if (asset.kind == MediaKind.IMAGE) {
            val b = resolver.bitmap(asset, 160) ?: return AutoCut.MediaAnalysis(asset, emptyList())
            val g = b.toGray()
            return AutoCut.MediaAnalysis(asset, listOf(AutoCut.SegmentScore(0, 2_000_000, sharpness = sharpness(g))))
        }
        val det = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST).build())
        val segs = ArrayList<AutoCut.SegmentScore>()
        val rms = runCatching { AudioDecoder.decode(context, resolver.uriFor(asset), targetRate = 8000, mono = true) }.getOrNull()?.let { com.zairvek.zaircut.core.audio.Ducking.rmsDb(it.samples, 1, 4000) }
        try {
            FrameReader(context, resolver.uriFor(asset)).use { fr ->
                val win = 500_000L
                var t = 0L
                var prev: Gray? = null
                var prevHist: FloatArray? = null
                while (t < asset.durationUs) {
                    checkCancel()
                    val b = fr.frameAt(t + win / 2, 160) ?: break
                    val g = b.toGray()
                    val faces = runCatching { det.process(InputImage.fromBitmap(b, 0)).await() }.getOrDefault(emptyList())
                    val faceScore = faces.sumOf { (it.boundingBox.width() * it.boundingBox.height()).toDouble() }.toFloat() / (b.width * b.height) * 4f
                    val motion = if (prev != null && prev.w == g.w) { var s = 0f; for (i in g.px.indices) s += abs(g.px[i] - prev.px[i]); (s / g.px.size * 6f).coerceIn(0f, 1f) } else 0.3f
                    val hist = histogram(g)
                    val shot = prevHist != null && histDiff(prevHist, hist) > 0.45f
                    val energy = rms?.getOrNull((t / win).toInt())?.let { ((it + 50f) / 40f).coerceIn(0f, 1f) } ?: 0f
                    segs += AutoCut.SegmentScore(t, min(asset.durationUs, t + win), sharpness(g), motion, faceScore.coerceIn(0f, 1f), energy, 0f, shot)
                    prev = g; prevHist = hist; b.recycle()
                    t += win
                    progress((t.toFloat() / asset.durationUs).coerceIn(0f, 1f), "")
                }
            }
        } finally { det.close() }
        return AutoCut.MediaAnalysis(asset, segs)
    }

    private fun sharpness(g: Gray): Float {
        var sum = 0.0; var sum2 = 0.0; var n = 0
        for (y in 1 until g.h - 1) for (x in 1 until g.w - 1) {
            val l = 4 * g[x, y] - g[x - 1, y] - g[x + 1, y] - g[x, y - 1] - g[x, y + 1]
            sum += l; sum2 += l * l; n++
        }
        val v = sum2 / max(1, n) - (sum / max(1, n)).let { it * it }
        return (sqrt(v) * 6).toFloat().coerceIn(0f, 1f)
    }

    private fun histogram(g: Gray): FloatArray { val h = FloatArray(16); for (v in g.px) h[(v * 15.99f).toInt().coerceIn(0, 15)]++; for (i in h.indices) h[i] /= g.px.size; return h }
    private fun histDiff(a: FloatArray, b: FloatArray): Float { var s = 0f; for (i in a.indices) s += abs(a[i] - b[i]); return s / 2 }
}

