package com.zairvek.zaircut

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.zairvek.zaircut.ai.LocalAi
import com.zairvek.zaircut.ai.SpeechModels
import com.zairvek.zaircut.ai.Transcriber
import com.zairvek.zaircut.core.beat.BeatDetector
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.ChromaKeySettings
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.ColorAdjustments
import com.zairvek.zaircut.core.model.CurvePoint
import com.zairvek.zaircut.core.model.Easing
import com.zairvek.zaircut.core.model.FilterRef
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.KeyframeSet
import com.zairvek.zaircut.core.model.MaskSettings
import com.zairvek.zaircut.core.model.MaskShape
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.model.ProgressBarSettings
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.model.SpeedMode
import com.zairvek.zaircut.core.model.SpeedSettings
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.Transform
import com.zairvek.zaircut.core.model.TransitionSpec
import com.zairvek.zaircut.core.subtitle.Srt
import com.zairvek.zaircut.core.template.TextTemplates
import com.zairvek.zaircut.data.MediaImporter
import com.zairvek.zaircut.data.ProjectStore
import com.zairvek.zaircut.engine.EngineConfig
import com.zairvek.zaircut.engine.ExportKind
import com.zairvek.zaircut.engine.ExportRequest
import com.zairvek.zaircut.engine.ExportState
import com.zairvek.zaircut.engine.Exporter
import com.zairvek.zaircut.engine.MediaResolver
import com.zairvek.zaircut.engine.ProjectFiles
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import kotlin.math.abs

/**
 * Pruebas en dispositivo/emulador del motor real (Media3 Transformer, shaders, audio, IA local).
 * Los medios de prueba los genera CI con ffmpeg/espeak en /data/local/tmp/zc y se copian al iniciar.
 * Los resultados se guardan en Movies/ZairCut y un informe JSON en Download para que CI los verifique.
 */
@UnstableApi
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EngineDeviceTest {
    /** Ninguna prueba puede bloquear la ronda entera: si se cuelga, falla con su nombre y sigue la siguiente. */
    @get:org.junit.Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(480)
    @get:org.junit.Rule val watcher = object : org.junit.rules.TestWatcher() {
        override fun starting(d: org.junit.runner.Description) { android.util.Log.i("zaircut-test", "INICIO ${d.methodName}") }
        override fun finished(d: org.junit.runner.Description) { android.util.Log.i("zaircut-test", "FIN ${d.methodName}") }
    }

    companion object {
        lateinit var ctx: Context
        lateinit var media: File
        val report = JSONObject()

        @JvmStatic @BeforeClass fun setup() {
            ctx = InstrumentationRegistry.getInstrumentation().targetContext
            // Rastreo interno de Media3: si una exportación se bloquea, el error incluye el resumen por etapa.
            androidx.media3.effect.DebugTraceUtil.enableTracing = true
            media = File(ctx.cacheDir, "testmedia").apply { mkdirs() }
            val ui = InstrumentationRegistry.getInstrumentation().uiAutomation
            for (name in listOf("landscape.mp4", "tall.mp4", "portrait_rot.mp4", "sixty.mp4", "green.mp4", "photo.jpg", "music.m4a", "voice_es.wav", "noisy.wav")) {
                val pfd = ui.executeShellCommand("cat /data/local/tmp/zc/$name")
                val out = File(media, name)
                android.os.ParcelFileDescriptor.AutoCloseInputStream(pfd).use { i -> out.outputStream().use { i.copyTo(it) } }
            }
        }

        fun saveReport() {
            val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "zaircut-report.json"); put(MediaStore.MediaColumns.MIME_TYPE, "application/json"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Download") }
            ctx.contentResolver.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "${MediaStore.MediaColumns.DISPLAY_NAME}=?", arrayOf("zaircut-report.json"))
            ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { it.write(report.toString(2).toByteArray()) } }
        }
    }

    private fun f(name: String) = File(media, name)
    private fun importAll(vararg names: String): List<MediaAsset> = names.map { MediaImporter(ctx).import(Uri.fromFile(f(it)), MediaOrigin.IMPORTED, false) }
    private fun export(p: Project, req: ExportRequest): ExportState.Done {
        androidx.media3.effect.DebugTraceUtil.reset()
        val st = runBlocking { Exporter(ctx).export(p, req) { } }
        // el rastreo completo de Media3 no cabe en logcat ni en el resumen de CI: se guarda entero en el informe
        if (st is ExportState.Failed) { report.put("fallo_" + req.fileName, st.message + "\n" + st.detail); saveReport() }
        assertTrue("La exportación falló: $st", st is ExportState.Done)
        return st as ExportState.Done
    }
    private fun frame(uri: Uri, us: Long): Bitmap { val r = MediaMetadataRetriever(); try { r.setDataSource(ctx, uri); return r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)!! } finally { r.release() } }
    private fun meta(uri: Uri): Map<String, String?> { val r = MediaMetadataRetriever(); try { r.setDataSource(ctx, uri); return mapOf("duration" to r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION), "width" to r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH), "height" to r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT), "rotation" to r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION), "hasAudio" to r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO), "frames" to r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)) } finally { r.release() } }
    private fun color(b: Bitmap, fx: Float, fy: Float): Int = b.getPixel((b.width * fx).toInt().coerceIn(0, b.width - 1), (b.height * fy).toInt().coerceIn(0, b.height - 1))
    private fun isRed(c: Int) = ((c shr 16) and 0xFF) > 160 && ((c shr 8) and 0xFF) < 90 && (c and 0xFF) < 90
    private fun isBlue(c: Int) = (c and 0xFF) > 160 && ((c shr 16) and 0xFF) < 90 && ((c shr 8) and 0xFF) < 110
    private fun colorAsset(argb: Long) = MediaAsset(Ids.new("med"), MediaResolver.colorUri(argb), MediaKind.IMAGE, "color", 0, 64, 64, mimeType = "image/png")
    private fun newProject(name: String, w: Int = 9, h: Int = 16) = ProjectStore(ctx).create(name, CanvasSettings(w, h, 720, 30))

    /** Ejecuta una composición de Media3 tal cual (sin el motor de ZairCut) y devuelve el resultado. */
    private fun runRaw(comp: androidx.media3.transformer.Composition, name: String): String {
        val out = File(ctx.cacheDir, "diag_$name.mp4").apply { delete() }
        val latch = java.util.concurrent.CountDownLatch(1)
        var res = "SIN RESPUESTA EN 90 s"
        androidx.media3.effect.DebugTraceUtil.reset()
        val t0 = System.currentTimeMillis()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.media3.transformer.Transformer.Builder(ctx).addListener(object : androidx.media3.transformer.Transformer.Listener {
                override fun onCompleted(c: androidx.media3.transformer.Composition, r: androidx.media3.transformer.ExportResult) { res = "OK ${System.currentTimeMillis() - t0} ms, ${r.fileSizeBytes} B"; latch.countDown() }
                override fun onError(c: androidx.media3.transformer.Composition, r: androidx.media3.transformer.ExportResult, e: androidx.media3.transformer.ExportException) { res = "ERROR ${e.errorCodeName}: ${e.message} | ${e.cause?.message}".take(1500); latch.countDown() }
            }).build().start(comp, out.absolutePath)
        }
        latch.await(90, java.util.concurrent.TimeUnit.SECONDS)
        android.util.Log.i("zaircut-test", "diagnóstico $name: $res")
        return res
    }

    private fun rawImage(argb: Long, durMs: Long, fx: List<androidx.media3.common.Effect> = emptyList()) =
        androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.Builder().setUri(MediaResolver(ctx, ProjectFiles(ctx, "diag")).colorImage(argb)).setMimeType(androidx.media3.common.MimeTypes.IMAGE_PNG).setImageDurationMs(durMs).build())
            .setFrameRate(30).setEffects(androidx.media3.transformer.Effects(emptyList(), fx)).build()

    private fun rawSeq(vararg items: androidx.media3.transformer.EditedMediaItem) =
        androidx.media3.transformer.EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO)).addItems(items.toList()).build()

    /**
     * Diagnóstico: separa si un bloqueo de exportación viene de Media3 en este dispositivo o del motor de ZairCut.
     * No afirma nada; deja los resultados en el informe y en logcat.
     */
    @Test fun g_diagnostics() {
        val pres = listOf<androidx.media3.common.Effect>(androidx.media3.effect.Presentation.createForWidthAndHeight(640, 360, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT))
        val d = JSONObject()
        d.put("media3_1_imagen", runRaw(androidx.media3.transformer.Composition.Builder(listOf(rawSeq(rawImage(0xFF0000FF, 1000, pres)))).build(), "m1"))
        d.put("media3_2_imagenes", runRaw(androidx.media3.transformer.Composition.Builder(listOf(rawSeq(rawImage(0xFF0000FF, 1000, pres)), rawSeq(rawImage(0xFFFF0000, 1000, pres)))).build(), "m2"))
        val land = importAll("landscape.mp4").first()
        val vid = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(MediaResolver(ctx, ProjectFiles(ctx, "diag")).uriFor(land))).build()
        d.put("media3_video_y_imagen", runRaw(androidx.media3.transformer.Composition.Builder(listOf(
            androidx.media3.transformer.EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO, androidx.media3.common.C.TRACK_TYPE_AUDIO)).addItem(vid).build(),
            rawSeq(rawImage(0xFFFF0000, 4000, pres)))).build(), "m3"))
        // motor de ZairCut con una sola capa
        val p1 = TimelineOps.insertIntoMain(newProject("diag imagen", 16, 9), listOf(colorAsset(0xFF0000FF)), null, 1_000_000).first
        d.put("zaircut_1_imagen", runCatching { Exporter(ctx).let { e -> runBlocking { e.export(p1, ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "diag_zc1")) { } } }.toString().take(1500) }.getOrElse { it.toString() })
        val p2 = TimelineOps.insertIntoMain(newProject("diag video", 16, 9), listOf(land)).first
        d.put("zaircut_1_video", runCatching { Exporter(ctx).let { e -> runBlocking { e.export(p2, ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "diag_zc2")) { } } }.toString().take(1500) }.getOrElse { it.toString() })
        report.put("diagnostico", d); saveReport()
        assertTrue("Diagnóstico de exportación: ${d.toString(1)}", d.keys().asSequence().all { k -> d.getString(k).let { it.startsWith("OK") || it.startsWith("Done(") } })
    }

    /** Orden de capas: la superposición debe verse encima de la pista principal. */
    @Test fun j_compositorOrder() {
        var p = newProject("orden")
        p = TimelineOps.insertIntoMain(p, listOf(colorAsset(0xFF0000FF)), null, 2_000_000).first
        val (p2, ov) = TimelineOps.addOverlay(p, colorAsset(0xFFFF0000), 0, 2_000_000)
        p = TimelineOps.updateClip(p2, ov) { it.copy(visual = it.visual.copy(transform = Transform(scale = 0.4f), fit = com.zairvek.zaircut.core.model.FitMode.FILL)) }
        val done = export(p, ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "test_orden"))
        val b = frame(done.uri, 1_000_000)
        // la imagen cuadrada azul se encaja en 9:16 con bandas negras arriba y abajo: se mide en el borde izquierdo, a media altura
        val center = color(b, 0.5f, 0.5f); val corner = color(b, 0.05f, 0.5f)
        report.put("compositor_center", "#%06X".format(center and 0xFFFFFF)).put("compositor_corner", "#%06X".format(corner and 0xFFFFFF))
        saveReport()
        assertTrue("El borde debería ser azul (capa principal): #%06X".format(corner and 0xFFFFFF), isBlue(corner))
        assertTrue("Centro debería ser rojo (superposición encima). Si es azul, EngineConfig.compositorTopFirst está invertido: #%06X".format(center and 0xFFFFFF), isRed(center))
    }

    /** Superposición roja que empieza en 1 s y se mueve de x=0,25 a x=0,75 en su primer segundo, sobre fondo azul. */
    private fun keyframeProject(name: String): Project {
        var p = newProject(name, 16, 9)
        p = TimelineOps.insertIntoMain(p, listOf(colorAsset(0xFF0000FF)), null, 3_000_000).first
        val (p2, ov) = TimelineOps.addOverlay(p, colorAsset(0xFFFF0000), 1_000_000, 2_000_000)
        return TimelineOps.updateClip(p2, ov) { it.copy(visual = it.visual.copy(transform = Transform(scale = 0.2f), keyframes = KeyframeSet(x = listOf(Keyframe(0, 0.25f, Easing.LINEAR), Keyframe(1_000_000, 0.75f, Easing.LINEAR))))) }
    }

    /** [oculta antes de empezar, a la izquierda al empezar, a la derecha tras 1 s]. */
    private fun keyframeChecks(frameAt: (Long) -> Bitmap?): List<Boolean> {
        val before = frameAt(500_000); val early = frameAt(1_050_000); val late = frameAt(2_300_000)
        return listOf(before != null && !isRed(color(before, 0.25f, 0.5f)), early != null && isRed(color(early, 0.25f, 0.5f)), late != null && isRed(color(late, 0.75f, 0.5f)))
    }

    /**
     * Keyframes de una superposición que empieza a mitad del proyecto: averigua qué base de tiempos
     * reciben los efectos en la exportación (secuencia o clip) y comprueba que coincide con EngineConfig.
     */
    @Test fun k_keyframeTimestamps() {
        val original = EngineConfig.sequenceTimestamps
        val results = LinkedHashMap<String, List<Boolean>>()
        try {
            for (mode in listOf(original, !original)) {
                EngineConfig.sequenceTimestamps = mode
                val done = export(keyframeProject("keyframes"), ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "test_keyframes_" + if (mode) "secuencia" else "clip"))
                val r = keyframeChecks { frame(done.uri, it) }
                results[if (mode) "secuencia" else "clip"] = r
                if (r.all { it }) break
            }
        } finally { EngineConfig.sequenceTimestamps = original }
        report.put("kf_export", JSONObject(results.mapValues { it.value.toString() })); saveReport()
        val works = results.filterValues { r -> r.all { it } }.keys
        assertTrue("Ningún modo de marcas de tiempo funciona en la exportación: $results", works.isNotEmpty())
        assertTrue("EngineConfig.sequenceTimestamps debe ser ${works.first() == "secuencia"}: $results", works.contains(if (original) "secuencia" else "clip"))
    }

    /** Flujo completo: varios clips, 3 capas visuales, 2 pistas de audio, textos, subtítulos, máscaras, keyframes, velocidades. */
    @Test fun m_fullWorkflowSaveReopenExport() {
        val store = ProjectStore(ctx)
        var p = store.create("Flujo completo", CanvasSettings(9, 16, 720, 30))
        val (land, rot, sixty, green, photo, music, voice) = importAll("landscape.mp4", "portrait_rot.mp4", "sixty.mp4", "green.mp4", "photo.jpg", "music.m4a", "voice_es.wav").let { Seven(it) }
        assertEquals(90, rot.rotationDegrees % 180)
        assertEquals(360, rot.displayWidth)
        // pista principal: 4 clips con transición, filtro, color y dos velocidades
        val (pm, ids) = TimelineOps.insertIntoMain(p, listOf(land, photo, rot, sixty), null, 2_000_000); p = pm
        p = TimelineOps.setSpeed(p, ids[0], SpeedSettings(rate = 2f))
        p = TimelineOps.setSpeed(p, ids[3], SpeedSettings(mode = SpeedMode.CURVE, curve = listOf(CurvePoint(0f, 0.5f), CurvePoint(1f, 2f))))
        p = TimelineOps.setTransition(p, ids[1], TransitionSpec("fade_black", 500_000))
        p = TimelineOps.updateClip(p, ids[2]) { it.copy(visual = it.visual.copy(filter = FilterRef("cin_teal_orange", 0.8f), color = ColorAdjustments(contrast = 0.2f, saturation = 0.1f))) }
        // capa 2: video verde con chroma, máscara y keyframes (PiP)
        val (p1, ovId) = TimelineOps.addOverlay(p, green, 500_000); p = p1
        p = TimelineOps.updateClip(p, ovId) { it.copy(visual = it.visual.copy(chroma = ChromaKeySettings(0x00FF00, 0.4f), mask = MaskSettings(MaskShape.ELLIPSE, width = 0.9f, height = 0.9f, feather = 0.1f),
            keyframes = KeyframeSet(scale = listOf(Keyframe(0, 0.4f), Keyframe(2_000_000, 0.7f)), rotation = listOf(Keyframe(0, 0f), Keyframe(2_000_000, 15f))))) }
        // capa 3: foto en imagen con opacidad
        val (p3, picId) = TimelineOps.addOverlay(p, photo, 1_000_000, 2_500_000); p = p3
        p = TimelineOps.updateClip(p, picId) { it.copy(visual = it.visual.copy(opacity = 0.7f, transform = Transform(0.3f, 0.25f, 0.35f))) }
        // título, subtítulos importados de SRT y sticker
        val tt = TextTemplates.byId("title_bold")!!
        val (p4, titleId) = TimelineOps.addText(p, "ZairCut", 0, 2_000_000, tt.style, 0.2f); p = TimelineOps.updateClip(p4, titleId) { it.copy(animation = tt.animation) }
        val cues = Srt.parse("1\n00:00:01,000 --> 00:00:02,500\nHola desde ZairCut\n\n2\n00:00:03,000 --> 00:00:04,500\nSubtítulos de prueba\n")
        for (cu in cues) p = TimelineOps.placeOnFreeTrack(p, com.zairvek.zaircut.core.model.Clip(Ids.new("txt"), ClipKind.TEXT, cu.startUs, cu.endUs - cu.startUs, text = com.zairvek.zaircut.core.model.TextContent(cu.text, TextTemplates.byId("cap_box")!!.style, captionTrackId = "cap1"), visual = com.zairvek.zaircut.core.model.VisualProps(transform = Transform(y = 0.85f)))).first
        p = TimelineOps.addSticker(p, "emoji:🔥", 2_000_000, 1_500_000).first
        // 2 pistas de audio: música con fundido (papel música) y voz (papel voz) con reducción automática
        val (p5, musicId) = TimelineOps.addAudio(p, music, 0, AudioRole.MUSIC); p = TimelineOps.updateClip(p5, musicId) { it.copy(audio = it.audio.copy(fadeInUs = 500_000, fadeOutUs = 1_000_000, volume = 0.8f)) }
        p = TimelineOps.addAudio(p, voice, 1_000_000, AudioRole.VOICE).first
        p = p.copy(ducking = p.ducking.copy(enabled = true), progressBar = ProgressBarSettings(points = p.mainTrack.clips.mapIndexed { i, c -> com.zairvek.zaircut.core.model.ProgressPoint(c.startUs, "P${i + 1}") }))
        p = TimelineOps.addEffectClip(p, "vignette", 0, 2_000_000, 0.6f).first
        assertTrue(p.tracks.count { it.type == TrackType.AUDIO } >= 2)
        assertTrue(p.tracks.count { it.type == TrackType.OVERLAY } >= 2)
        // guardar, autoguardar una edición posterior, "cerrar" de golpe y recuperar
        store.save(p)
        val edited = TimelineOps.updateClip(p, titleId) { it.copy(text = it.text?.copy(text = "ZairCut!")) }
        store.autosave(edited)
        val store2 = ProjectStore(ctx)
        assertTrue(store2.hasNewerAutosave(p.id))
        val recovered = store2.open(p.id, preferAutosave = true)
        assertTrue(recovered.recoveredFromAutosave)
        assertEquals(ProjectJson.encode(edited.copy(modifiedAtMs = 0)), ProjectJson.encode(recovered.project.copy(modifiedAtMs = 0)))
        store2.save(recovered.project); store2.close(p.id)
        val reopened = store2.open(p.id).project; store2.close(p.id)
        assertEquals(recovered.project.copy(modifiedAtMs = 0), reopened.copy(modifiedAtMs = 0))
        // exportar y comprobar el archivo con otro decodificador (MediaMetadataRetriever) y luego ffprobe en CI
        val t0 = System.currentTimeMillis()
        val done = export(reopened, ExportRequest(ExportKind.VIDEO, 720, 30, fileName = "test_flujo_completo"))
        val m = meta(done.uri)
        report.put("full_export_ms", System.currentTimeMillis() - t0).put("full_meta", JSONObject(m)).put("full_expected_us", reopened.durationUs).put("full_check", done.check)
        saveReport()
        val dur = m["duration"]!!.toLong() * 1000
        assertTrue("Duración ${dur} vs ${reopened.durationUs}", abs(dur - reopened.durationUs) < 300_000)
        val (w, h) = (m["width"]!!.toInt() to m["height"]!!.toInt()).let { if ((m["rotation"]?.toIntOrNull() ?: 0) % 180 != 0) it.second to it.first else it }
        assertEquals(720, w); assertEquals(1280, h)
        assertEquals("yes", m["hasAudio"])
        // el título debe dibujarse (píxeles claros en la zona superior al inicio)
        val b = frame(done.uri, 700_000)
        var bright = 0
        for (x in b.width / 4 until b.width * 3 / 4 step 4) { val c = b.getPixel(x, (b.height * 0.2f).toInt()); if (((c shr 16) and 0xFF) > 200 && ((c shr 8) and 0xFF) > 200 && (c and 0xFF) > 200) bright++ }
        report.put("title_bright_pixels", bright); saveReport()
        assertTrue("No se ve el título", bright > 3)
    }

    @Test fun i_audioOnlyGifFrame() {
        var p = newProject("formatos", 1, 1)
        val (land, music) = importAll("landscape.mp4", "music.m4a").let { it[0] to it[1] }
        p = TimelineOps.insertIntoMain(p, listOf(land)).first
        p = TimelineOps.addAudio(p, music, 0).first
        val a = export(p, ExportRequest(ExportKind.AUDIO_ONLY, fileName = "test_solo_audio"))
        assertTrue(meta(a.uri)["hasAudio"] == "yes")
        val g = export(p, ExportRequest(ExportKind.GIF, 480, 15, fromUs = 0, toUs = 2_000_000, fileName = "test_gif"))
        val fr = export(p, ExportRequest(ExportKind.FRAME, 720, fromUs = 1_000_000, fileName = "test_frame"))
        report.put("audio_only", a.displayPath).put("gif", g.displayPath).put("frame", fr.displayPath); saveReport()
    }

    @Test fun h_sixtyFpsAndOrientation() {
        val (sixty, rot) = importAll("sixty.mp4", "portrait_rot.mp4").let { it[0] to it[1] }
        assertTrue(sixty.frameRate > 50f)
        // 60 FPS de un material de 60 FPS
        val p60 = TimelineOps.insertIntoMain(newProject("60fps", 16, 9), listOf(sixty)).first
        val d60 = export(p60, ExportRequest(ExportKind.VIDEO, 360, 60, fileName = "test_60fps"))
        val m = meta(d60.uri)
        val fps = (m["frames"]?.toIntOrNull() ?: 0) / (m["duration"]!!.toLong() / 1000f)
        // video con rotación de contenedor en un lienzo vertical: el resultado debe ser vertical y no negro
        val pr = TimelineOps.insertIntoMain(newProject("rotacion", 9, 16), listOf(rot)).first
        val dr = export(pr, ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "test_rotacion"))
        val mr = meta(dr.uri)
        val (w, h) = (mr["width"]!!.toInt() to mr["height"]!!.toInt()).let { if ((mr["rotation"]?.toIntOrNull() ?: 0) % 180 != 0) it.second to it.first else it }
        val b = frame(dr.uri, 1_000_000)
        var lit = 0; for (y in 0 until b.height step 16) for (x in 0 until b.width step 16) { val c = b.getPixel(x, y); if (((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF) > 120) lit++ }
        report.put("sixty_fps_measured", fps).put("sixty_meta", JSONObject(m)).put("rotation_out", "${w}x$h").put("rotation_lit_samples", lit); saveReport()
        assertTrue("FPS medidos $fps", fps > 50f)
        assertTrue("Salida vertical esperada: ${w}x$h", h > w)
        assertTrue("El video rotado no debe salir negro", lit > 20)
    }

    @Test fun a_lowStorageIsDetected() {
        var p = newProject("espacio")
        p = TimelineOps.insertIntoMain(p, listOf(colorAsset(0xFF222222)), null, 7_200_000_000L).first
        // dos horas a un bitrate absurdo para simular falta de espacio: debe fallar antes de codificar y sin tocar el proyecto
        val st = runBlocking { Exporter(ctx).export(p.copy(), ExportRequest(ExportKind.VIDEO, 720, 30, videoBitrate = Int.MAX_VALUE / 2, fileName = "test_espacio")) { } }
        assertTrue(st is ExportState.Failed && st.message.contains("Espacio insuficiente"))
        assertTrue(ProjectStore(ctx).exists(p.id))
    }

    @Test fun b_missingMediaDetected() {
        val tmp = File(ctx.cacheDir, "temporal.mp4"); f("landscape.mp4").copyTo(tmp, true)
        val a = MediaImporter(ctx).import(Uri.fromFile(tmp), MediaOrigin.IMPORTED, false)
        val p = TimelineOps.insertIntoMain(newProject("faltante"), listOf(a)).first
        val r = MediaResolver(ctx, ProjectFiles(ctx, p.id))
        assertTrue(r.isAvailable(a))
        tmp.delete()
        assertTrue("Debe detectarse el archivo borrado", !r.isAvailable(a))
    }

    @Test fun c_reverseDenoiseBeats() = runBlocking {
        val p = newProject("ia local")
        val files = ProjectFiles(ctx, p.id)
        val ai = LocalAi(ctx, MediaResolver(ctx, files))
        val (land, noisy, music) = importAll("landscape.mp4", "noisy.wav", "music.m4a").let { Triple(it[0], it[1], it[2]) }
        val rev = File(files.derived, "rev.mp4"); ai.reverse(land, rev) { _, _ -> }
        val ma = meta(Uri.fromFile(rev))
        assertTrue(abs(ma["duration"]!!.toLong() * 1000 - land.durationUs) < 300_000)
        val den = File(files.derived, "den.wav"); ai.denoise(noisy, den, 0.8f) { _, _ -> }
        assertTrue(den.length() > 1000)
        val beats = ai.beats(music, BeatDetector.Mode.BEAT) { _, _ -> }
        report.put("bpm_detected", beats.bpm).put("reverse_ms_ok", true); saveReport()
        assertTrue("BPM ${beats.bpm}", abs(beats.bpm - 120f) < 8f || abs(beats.bpm - 60f) < 4f)
    }

    @Test fun d_segmentationAndFacesRunOnDevice() = runBlocking {
        val p = newProject("mlkit")
        val files = ProjectFiles(ctx, p.id)
        val ai = LocalAi(ctx, MediaResolver(ctx, files))
        val land = importAll("landscape.mp4").first()
        val pp = TimelineOps.insertIntoMain(p, listOf(land)).first
        val clip = pp.mainTrack.clips.first()
        val mask = File(files.derived, "m.zcms"); ai.segmentPerson(land, clip, mask, 5f) { _, _ -> }
        val reader = com.zairvek.zaircut.engine.MaskSequenceFile.Reader(mask)
        assertTrue(reader.count > 5)
        val faces = ai.faces(land, clip, File(files.derived, "f.json"), 2f) { _, _ -> }
        report.put("mask_frames", reader.count).put("faces_frames", faces.frames.size); saveReport()
    }

    /** Transcripción real con Vosk (descarga el modelo español, ~39 MB): requiere red. */
    @Test fun e_transcriptionSpanish() = runBlocking {
        val info = SpeechModels.forLang("es")!!
        if (!SpeechModels.installed(ctx, info)) runCatching { SpeechModels.download(ctx, info) { _, _ -> } }
        assumeTrue("Sin red para descargar el modelo", SpeechModels.installed(ctx, info))
        var p = newProject("voz")
        val voice = importAll("voice_es.wav").first()
        p = TimelineOps.addAudio(p, voice, 0, AudioRole.VOICE).first
        val clip = p.tracks.first { it.type == TrackType.AUDIO }.clips.first()
        val tr = Transcriber(ctx, MediaResolver(ctx, ProjectFiles(ctx, p.id))).transcribe(p, clip, "es", false) { _, _ -> }
        report.put("transcript", tr.text).put("transcript_words", tr.words.size); saveReport()
        assertTrue("Texto reconocido: ${tr.text}", tr.words.size >= 3)
    }

    /**
     * Vista previa = exportación: reproduce el mismo proyecto con CompositionPlayer sobre un ImageReader,
     * busca a los mismos instantes y comprueba la animación. Averigua la base de tiempos del reproductor.
     */
    @Test fun l_previewMatchesExport() {
        val original = EngineConfig.previewSequenceTimestamps
        val results = LinkedHashMap<String, List<String>>()
        try {
            for (mode in listOf(original, !original)) {
                EngineConfig.previewSequenceTimestamps = mode
                val frames = previewFrames(keyframeProject("vista previa"), 640, 360)
                val r = listOf(500_000L, 1_300_000L, 1_600_000L, 2_400_000L).map { t -> frames[t]?.let { (pts, b) -> if (keyframeExpected(pts, b)) "ok@$pts" else "MAL@$pts" } ?: "falta@$t" }
                results[if (mode) "secuencia" else "clip"] = r
                if (r.all { it.startsWith("ok") }) break
            }
        } finally { EngineConfig.previewSequenceTimestamps = original }
        report.put("kf_preview", JSONObject(results.mapValues { it.value.toString() })); saveReport()
        val works = results.filterValues { r -> r.all { it.startsWith("ok") } }.keys
        assertTrue("La vista previa no reproduce la animación: $results", works.isNotEmpty())
        assertTrue("EngineConfig.previewSequenceTimestamps debe ser ${works.first() == "secuencia"}: $results", works.contains(if (original) "secuencia" else "clip"))
    }

    /**
     * Captura fotogramas reales de la vista previa (CompositionPlayer sobre un ImageReader) en los instantes pedidos.
     * Cada fotograma se identifica por su tiempo exacto con VideoFrameMetadataListener. Prueba, por orden:
     * búsqueda en pausa, búsqueda en modo arrastre (scrubbing) y reproducción; deja en el informe qué funcionó.
     */
    private fun previewFrames(p: Project, w: Int, h: Int, targetsUs: List<Long> = listOf(500_000L, 1_300_000L, 1_600_000L, 2_400_000L)): Map<Long, Pair<Long, Bitmap>> {
        val factory = com.zairvek.zaircut.engine.CompositionFactory(ctx, MediaResolver(ctx, ProjectFiles(ctx, p.id)))
        val prep = factory.prepare(p, com.zairvek.zaircut.engine.CompositionFactory.Purpose.PREVIEW, w, h)
        val out = factory.build(p, com.zairvek.zaircut.engine.CompositionFactory.Purpose.PREVIEW, prep, w, h, 30)
        val reader = android.media.ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 3,
            android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or android.hardware.HardwareBuffer.USAGE_CPU_READ_OFTEN)
        val thread = android.os.HandlerThread("vista-previa").apply { start() }
        val releaseToPts = java.util.concurrent.ConcurrentHashMap<Long, Long>()
        val received = java.util.concurrent.atomic.AtomicInteger()
        val matched = java.util.concurrent.atomic.AtomicInteger()
        val lastPts = java.util.concurrent.atomic.AtomicLong(-1)
        val latest = java.util.concurrent.atomic.AtomicReference<Bitmap?>()
        val best = java.util.concurrent.ConcurrentHashMap<Long, Triple<Long, Long, Bitmap>>() // objetivo -> (distancia, tiempo real, fotograma)
        reader.setOnImageAvailableListener({ r ->
            r.acquireLatestImage()?.use { img ->
                val plane = img.planes[0]
                val full = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, h, Bitmap.Config.ARGB_8888)
                full.copyPixelsFromBuffer(plane.buffer)
                val bmp = Bitmap.createBitmap(full, 0, 0, w, h)
                val ts = img.timestamp
                val pts = releaseToPts[ts] ?: releaseToPts.entries.minByOrNull { abs(it.key - ts) }?.takeIf { abs(it.key - ts) < 2_000_000 }?.value ?: -1L
                if (pts >= 0) {
                    matched.incrementAndGet()
                    // antes de que aparezca la superposición vale cualquier fotograma de 0,05 a 0,95 s
                    for (t in targetsUs) { val d = abs(pts - t); val tol = if (t < 1_000_000) 450_000 else 120_000; if (d <= tol && (best[t]?.first ?: Long.MAX_VALUE) > d) best[t] = Triple(d, pts, bmp) }
                }
                lastPts.set(pts); latest.set(bmp); received.incrementAndGet()
            }
        }, android.os.Handler(thread.looper))
        val inst = InstrumentationRegistry.getInstrumentation()
        lateinit var player: androidx.media3.transformer.CompositionPlayer
        inst.runOnMainSync {
            player = androidx.media3.transformer.CompositionPlayer.Builder(ctx).setVideoGraphFactory(androidx.media3.effect.MultipleInputVideoGraph.Factory()).build()
            player.setVideoFrameMetadataListener { pts, releaseNs, _, _ -> releaseToPts[releaseNs] = pts }
            player.setVideoSurface(reader.surface, androidx.media3.common.util.Size(w, h))
            player.setComposition(out.composition)
            player.prepare()
        }
        // Reproducción desde el principio: cada fotograma llega con su tiempo exacto.
        // (Las búsquedas en pausa se miden aparte en o_previewSeekDiagnostics.)
        inst.runOnMainSync { player.play() }
        val modes = JSONObject()
        val deadline = System.currentTimeMillis() + 60_000
        while (System.currentTimeMillis() < deadline && targetsUs.any { best[it] == null }) {
            var ended = false
            inst.runOnMainSync { ended = player.playbackState == androidx.media3.common.Player.STATE_ENDED }
            if (ended) break
            Thread.sleep(100)
        }
        inst.runOnMainSync { player.pause() }
        for (t in targetsUs) modes.put(t.toString(), if (best[t] != null) "reproducción" else "sin fotograma")
        var error: String? = null
        inst.runOnMainSync { error = player.playerError?.let { "${it.errorCodeName} ${it.message}" }; player.release() }
        reader.close(); thread.quitSafely()
        report.put("preview_frames_received", received.get()).put("preview_frames_with_time", matched.get()).put("preview_modes", modes).put("preview_error", error ?: "")
        return best.mapValues { it.value.second to it.value.third }
    }

    /** Lo que debe verse en un fotograma de keyframeProject según su tiempo real. */
    private fun keyframeExpected(pts: Long, b: Bitmap): Boolean = when {
        pts < 950_000 -> !isRed(color(b, 0.25f, 0.5f)) && !isRed(color(b, 0.75f, 0.5f))
        pts in 1_050_000..1_950_000 -> isRed(color(b, 0.25f + 0.5f * (pts - 1_000_000) / 1_000_000f, 0.5f))
        pts >= 2_050_000 -> isRed(color(b, 0.75f, 0.5f))
        else -> true // justo en un cambio no se exige nada
    }

    /** Reproduce una composición en CompositionPlayer sobre un ImageReader y cuenta los fotogramas que llegan. */
    private fun playCount(comp: androidx.media3.transformer.Composition, multi: Boolean = true, w: Int = 640, h: Int = 360, seconds: Long = 12): String {
        val reader = android.media.ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 3,
            android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or android.hardware.HardwareBuffer.USAGE_CPU_READ_OFTEN)
        val thread = android.os.HandlerThread("diag-vista").apply { start() }
        val n = java.util.concurrent.atomic.AtomicInteger()
        reader.setOnImageAvailableListener({ r -> r.acquireLatestImage()?.use { n.incrementAndGet() } }, android.os.Handler(thread.looper))
        val inst = InstrumentationRegistry.getInstrumentation()
        lateinit var player: androidx.media3.transformer.CompositionPlayer
        inst.runOnMainSync {
            player = androidx.media3.transformer.CompositionPlayer.Builder(ctx)
                .apply { if (multi) setVideoGraphFactory(androidx.media3.effect.MultipleInputVideoGraph.Factory()) }.build()
            player.setVideoSurface(reader.surface, androidx.media3.common.util.Size(w, h))
            player.setComposition(comp); player.prepare(); player.play()
        }
        val deadline = System.currentTimeMillis() + seconds * 1000
        var state = 0
        while (System.currentTimeMillis() < deadline) {
            inst.runOnMainSync { state = player.playbackState }
            if (state == androidx.media3.common.Player.STATE_ENDED) break
            Thread.sleep(200)
        }
        var info = ""
        inst.runOnMainSync { info = "estado=${player.playbackState} pos=${player.currentPosition} ms error=${player.playerError?.errorCodeName ?: "-"}"; player.release() }
        reader.close(); thread.quitSafely()
        val res = "fotogramas=${n.get()} $info"
        android.util.Log.i("zaircut-test", "diagnóstico vista previa: $res")
        return res
    }

    /**
     * Diagnóstico de la vista previa: separa Media3 sola, el grafo de varias entradas y el motor de ZairCut.
     * Deja los recuentos en el informe y falla si la vista previa de ZairCut con varias capas no avanza.
     */
    @Test fun n_previewDiagnostics() {
        val pres = listOf<androidx.media3.common.Effect>(androidx.media3.effect.Presentation.createForWidthAndHeight(640, 360, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT))
        val d = JSONObject()
        val c1 = androidx.media3.transformer.Composition.Builder(listOf(rawSeq(rawImage(0xFF0000FF, 3000, pres)))).build()
        d.put("media3_1_imagen_grafo_simple", playCount(c1, multi = false))
        d.put("media3_1_imagen_grafo_multiple", playCount(c1))
        d.put("media3_2_imagenes", playCount(androidx.media3.transformer.Composition.Builder(listOf(rawSeq(rawImage(0xFF0000FF, 3000, pres)), rawSeq(rawImage(0xFFFF0000, 3000, pres)))).build()))
        val land = importAll("landscape.mp4").first()
        val vid = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(MediaResolver(ctx, ProjectFiles(ctx, "diag")).uriFor(land))).setDurationUs(land.durationUs).build()
        // Media3 sola con el efecto de clip de ZairCut en lugar de Presentation
        fun zcFx(argb: Long, main: Boolean) = listOf<androidx.media3.common.Effect>(com.zairvek.zaircut.engine.gl.ClipRenderEffect(com.zairvek.zaircut.engine.gl.ClipRenderSpec(640, 360,
            clip = com.zairvek.zaircut.core.model.Clip("diag$argb", ClipKind.IMAGE, 0, 3_000_000), isMain = main)))
        d.put("media3_2_imagenes_efecto_zaircut", playCount(androidx.media3.transformer.Composition.Builder(listOf(rawSeq(rawImage(0xFFFF0000, 3000, zcFx(0xFFFF0000, false))), rawSeq(rawImage(0xFF0000FF, 3000, zcFx(0xFF0000FF, true))))).build()))
        d.put("media3_video", playCount(androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO, androidx.media3.common.C.TRACK_TYPE_AUDIO)).addItem(vid).build())).build()))
        fun zc(p: Project): androidx.media3.transformer.Composition {
            val f = com.zairvek.zaircut.engine.CompositionFactory(ctx, MediaResolver(ctx, ProjectFiles(ctx, p.id)))
            return f.build(p, com.zairvek.zaircut.engine.CompositionFactory.Purpose.PREVIEW, f.prepare(p, com.zairvek.zaircut.engine.CompositionFactory.Purpose.PREVIEW, 640, 360), 640, 360, 30).composition
        }
        d.put("zaircut_1_imagen", playCount(zc(TimelineOps.insertIntoMain(newProject("diag vista 1", 16, 9), listOf(colorAsset(0xFF0000FF)), null, 3_000_000).first)))
        d.put("zaircut_1_video", playCount(zc(TimelineOps.insertIntoMain(newProject("diag vista 2", 16, 9), listOf(land)).first)))
        d.put("zaircut_2_capas", playCount(zc(keyframeProject("diag vista 3"))))
        report.put("diagnostico_vista_previa", d); saveReport()
        val frames = Regex("fotogramas=(\\d+)").find(d.getString("zaircut_2_capas"))?.groupValues?.get(1)?.toInt() ?: 0
        assertTrue("Diagnóstico de vista previa: ${d.toString(1)}", frames > 10)
    }

    /** Un reproductor sobre un ImageReader que cuenta fotogramas. */
    private class ProbePlayer(ctx: Context, comp: androidx.media3.transformer.Composition, startMs: Long, w: Int = 640, h: Int = 360) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val reader: android.media.ImageReader = android.media.ImageReader.newInstance(w, h, android.graphics.PixelFormat.RGBA_8888, 3,
            android.hardware.HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or android.hardware.HardwareBuffer.USAGE_CPU_READ_OFTEN)
        val thread = android.os.HandlerThread("sonda").apply { start() }
        val n = java.util.concurrent.atomic.AtomicInteger()
        lateinit var player: androidx.media3.transformer.CompositionPlayer
        init {
            reader.setOnImageAvailableListener({ r -> r.acquireLatestImage()?.use { n.incrementAndGet() } }, android.os.Handler(thread.looper))
            inst.runOnMainSync {
                player = androidx.media3.transformer.CompositionPlayer.Builder(ctx).setVideoGraphFactory(androidx.media3.effect.MultipleInputVideoGraph.Factory()).build()
                player.setVideoSurface(reader.surface, androidx.media3.common.util.Size(w, h))
                player.setComposition(comp, startMs); player.prepare()
            }
        }
        fun main(block: (androidx.media3.transformer.CompositionPlayer) -> Unit) = inst.runOnMainSync { block(player) }
        fun framesDuring(ms: Long, block: (androidx.media3.transformer.CompositionPlayer) -> Unit = {}): Int { val b = n.get(); main(block); Thread.sleep(ms); return n.get() - b }
        fun playToEnd(maxMs: Long = 15_000): Int {
            val b = n.get(); main { it.play() }
            val deadline = System.currentTimeMillis() + maxMs
            var st = 0
            while (System.currentTimeMillis() < deadline) { main { st = it.playbackState }; if (st == androidx.media3.common.Player.STATE_ENDED) break; Thread.sleep(200) }
            return n.get() - b
        }
        fun state(): String { var s = ""; main { s = "estado=${it.playbackState} pos=${it.currentPosition} error=${it.playerError?.errorCodeName ?: "-"}" }; return s }
        fun ended(): Boolean { var e = false; main { e = it.playbackState == androidx.media3.common.Player.STATE_ENDED }; return e }
        fun release() { main { it.release() }; reader.close(); thread.quitSafely() }
    }

    /**
     * Tres formas de mover la vista previa: seekTo en pausa (Media3), preparar en la posición (lo que hace
     * PreviewController en pausa) y seekTo durante la reproducción.
     */
    private fun seekProbe(comp: androidx.media3.transformer.Composition): JSONObject {
        val r = JSONObject()
        ProbePlayer(ctx, comp, 0).apply {
            Thread.sleep(4000)
            r.put("seekTo_en_pausa_fotogramas", framesDuring(3000) { it.seekTo(1500) })
            release()
        }
        ProbePlayer(ctx, comp, 1500).apply {
            r.put("preparar_en_posicion_fotogramas", framesDuring(4000))
            r.put("reproducir_despues_fotogramas", playToEnd()); r.put("reproducir_despues_llega_al_final", ended()); r.put("reproducir_despues", state())
            release()
        }
        ProbePlayer(ctx, comp, 0).apply {
            Thread.sleep(3000)
            main { it.play() }; Thread.sleep(700)
            r.put("seekTo_reproduciendo_fotogramas", framesDuring(1500) { it.seekTo(500) })
            playToEnd(); r.put("seekTo_reproduciendo_llega_al_final", ended()); r.put("seekTo_reproduciendo", state())
            release()
        }
        android.util.Log.i("zaircut-test", "diagnóstico de búsqueda: $r")
        return r
    }

    /**
     * Mover la vista previa (arrastrar la línea de tiempo): compara Media3 sola y el motor de ZairCut, con
     * imágenes y con video. Exige que preparar en una posición muestre el fotograma y que después se pueda
     * reproducir hasta el final, que es lo que usa el editor.
     */
    @Test fun o_previewSeekDiagnostics() {
        val pres = listOf<androidx.media3.common.Effect>(androidx.media3.effect.Presentation.createForWidthAndHeight(640, 360, androidx.media3.effect.Presentation.LAYOUT_SCALE_TO_FIT))
        val d = JSONObject()
        d.put("media3_2_capas_imagen", seekProbe(androidx.media3.transformer.Composition.Builder(listOf(rawSeq(rawImage(0xFF0000FF, 3000, pres)), rawSeq(rawImage(0xFFFF0000, 3000, pres)))).build()))
        val land = importAll("landscape.mp4").first()
        val vid = androidx.media3.transformer.EditedMediaItem.Builder(androidx.media3.common.MediaItem.fromUri(MediaResolver(ctx, ProjectFiles(ctx, "diag")).uriFor(land))).setDurationUs(land.durationUs).build()
        d.put("media3_video", seekProbe(androidx.media3.transformer.Composition.Builder(listOf(androidx.media3.transformer.EditedMediaItemSequence.Builder(setOf(androidx.media3.common.C.TRACK_TYPE_VIDEO, androidx.media3.common.C.TRACK_TYPE_AUDIO)).addItem(vid).build())).build()))
        fun zc(p: Project): androidx.media3.transformer.Composition {
            val f = com.zairvek.zaircut.engine.CompositionFactory(ctx, MediaResolver(ctx, ProjectFiles(ctx, p.id)))
            return f.build(p, com.zairvek.zaircut.engine.CompositionFactory.Purpose.PREVIEW, f.prepare(p, com.zairvek.zaircut.engine.CompositionFactory.Purpose.PREVIEW, 640, 360), 640, 360, 30).composition
        }
        val zcImg = seekProbe(zc(keyframeProject("diag busqueda")))
        d.put("zaircut_2_capas_imagen", zcImg)
        val pv = TimelineOps.insertIntoMain(newProject("diag busqueda video", 16, 9), listOf(land)).first
        val (pv2, _) = TimelineOps.addOverlay(pv, colorAsset(0xFFFF0000), 500_000, 2_000_000)
        val zcVid = seekProbe(zc(pv2))
        d.put("zaircut_video_y_capa", zcVid)
        report.put("diagnostico_busqueda", d); saveReport()
        for ((name, r) in listOf("imagen" to zcImg, "video" to zcVid)) {
            assertTrue("[$name] Preparar en una posición debe mostrar el fotograma: ${d.toString(1)}", r.getInt("preparar_en_posicion_fotogramas") >= 1)
            assertTrue("[$name] Después debe reproducir hasta el final: ${d.toString(1)}", r.getBoolean("reproducir_despues_llega_al_final"))
        }
    }

    /** Diferencia media por canal (0–255) entre dos fotogramas, reducidos a 72×128. */
    private fun meanDiff(a: Bitmap, b: Bitmap): Double {
        val x = Bitmap.createScaledBitmap(a, 72, 128, true); val y = Bitmap.createScaledBitmap(b, 72, 128, true)
        var sum = 0L
        for (j in 0 until 128) for (i in 0 until 72) {
            val p = x.getPixel(i, j); val q = y.getPixel(i, j)
            sum += abs(((p shr 16) and 0xFF) - ((q shr 16) and 0xFF)) + abs(((p shr 8) and 0xFF) - ((q shr 8) and 0xFF)) + abs((p and 0xFF) - (q and 0xFF))
        }
        return sum / (72.0 * 128 * 3)
    }

    /**
     * Proyecto como el que falló en el teléfono del usuario: video vertical dividido en dos con transición,
     * dos efectos de capa (fuga de luz y resplandor), texto y sticker. La vista previa debe reproducirlo sin
     * error pasando por el cambio de clip, los efectos deben verse en la vista previa (el fotograma se parece
     * más a la exportación con efectos que a la exportación sin ellos) y el proyecto debe exportarse.
     */
    @Test fun p_userLikeProject() {
        val tall = importAll("tall.mp4").first()
        fun build(name: String, withFx: Boolean): Project {
            var p = newProject(name, 9, 16)
            p = TimelineOps.insertIntoMain(p, listOf(tall)).first
            val (p2, _, right) = TimelineOps.split(p, p.mainTrack.clips.first().id, 3_400_000)
            p = TimelineOps.setTransition(p2, right, com.zairvek.zaircut.core.model.TransitionSpec("dissolve", 500_000))
            if (withFx) {
                p = TimelineOps.addEffectClip(p, "light_leak", 2_300_000, 3_000_000, 0.9f).first
                p = TimelineOps.addEffectClip(p, "glow", 2_300_000, 3_000_000, 0.9f).first
            }
            p = TimelineOps.addText(p, "xd", 4_200_000, 1_500_000).first
            p = TimelineOps.addSticker(p, "emoji:😂", 3_000_000, 2_000_000).first
            return p
        }
        val withFx = build("como el usuario", true)
        val targets = listOf(1_000_000L, 2_900_000L, 3_600_000L, 4_500_000L)
        val frames = previewFrames(withFx, 360, 640, targets)
        val error = report.optString("preview_error")
        val r = JSONObject().put("error_vista_previa", error).put("fotogramas", frames.mapValues { it.value.first }.toString())
        // exportaciones de referencia, con y sin efectos
        val dFx = export(withFx, ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "test_usuario_efectos"))
        val dNo = export(build("como el usuario sin efectos", false), ExportRequest(ExportKind.VIDEO, 360, 30, fileName = "test_usuario_sin_efectos"))
        val pv = frames[2_900_000L]
        var visible: Boolean? = null
        if (pv != null) {
            val (pts, bmp) = pv
            val eFx = frame(dFx.uri, pts); val eNo = frame(dNo.uri, pts)
            val toFx = meanDiff(bmp, eFx); val toNo = meanDiff(bmp, eNo); val fxEffect = meanDiff(eFx, eNo)
            r.put("t", pts).put("vista_previa_vs_exportacion_con_efectos", toFx).put("vista_previa_vs_exportacion_sin_efectos", toNo).put("efecto_en_exportacion", fxEffect)
            visible = toFx < toNo
            // capturas para revisar a ojo
            for ((n, b) in listOf("vista_previa" to bmp, "exportada_con_efectos" to eFx, "exportada_sin_efectos" to eNo)) {
                val v = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, "usuario_$n.png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png"); put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/ZairCut") }
                ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
            }
        }
        r.put("efectos_visibles_en_vista_previa", visible.toString())
        report.put("proyecto_usuario", r); saveReport()
        android.util.Log.i("zaircut-test", "proyecto del usuario: $r")
        assertTrue("La vista previa falló: $r", error.isEmpty())
        assertTrue("La vista previa no pasó del cambio de clip (3,4 s): $r", frames[3_600_000L] != null && frames[4_500_000L] != null)
        assertTrue("Los efectos no se ven en la vista previa: $r", visible == true)
    }

    @Test fun f_engineFlags() {
        report.put("compositorTopFirst", EngineConfig.compositorTopFirst).put("sequenceTimestamps", EngineConfig.sequenceTimestamps).put("previewSequenceTimestamps", EngineConfig.previewSequenceTimestamps)
            .put("device", "${Build.MANUFACTURER} ${Build.MODEL} API ${Build.VERSION.SDK_INT} ${Build.SUPPORTED_ABIS.joinToString()}")
        saveReport()
    }

    private class Seven(l: List<MediaAsset>) {
        val a = l; operator fun component1() = a[0]; operator fun component2() = a[1]; operator fun component3() = a[2]; operator fun component4() = a[3]
        operator fun component5() = a[4]; operator fun component6() = a[5]; operator fun component7() = a[6]
    }
}
