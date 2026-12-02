package com.zairvek.zaircut.engine

import android.content.Context
import android.graphics.Bitmap
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.audio.SpeedProvider
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import com.zairvek.zaircut.core.anim.ClipStateEvaluator
import com.zairvek.zaircut.core.anim.TrackSampler
import com.zairvek.zaircut.core.audio.Ducking
import com.zairvek.zaircut.core.audio.Pitch
import com.zairvek.zaircut.core.catalog.Filters
import com.zairvek.zaircut.core.color.ColorMath
import com.zairvek.zaircut.core.color.Lut3D
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.BackgroundType
import com.zairvek.zaircut.core.model.BlendMode
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.FitMode
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.Track
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.core.vision.Stabilizer
import com.zairvek.zaircut.engine.audio.ClipAudioParams
import com.zairvek.zaircut.engine.audio.ClipAudioProcessor
import com.zairvek.zaircut.engine.audio.GainCurve
import com.zairvek.zaircut.engine.gl.ClipRenderEffect
import com.zairvek.zaircut.engine.gl.ClipRenderSpec
import com.zairvek.zaircut.engine.gl.FaceProvider
import com.zairvek.zaircut.engine.gl.GraphicItem
import com.zairvek.zaircut.engine.gl.GraphicsLayerEffect
import com.zairvek.zaircut.engine.gl.GraphicsScene
import com.zairvek.zaircut.engine.gl.Mat3
import com.zairvek.zaircut.engine.gl.MaskProvider
import com.zairvek.zaircut.engine.gl.RenderMode
import com.zairvek.zaircut.engine.gl.TimedEffect
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min

/** Datos precalculados (E/S y cálculo) que necesita la composición. Se preparan fuera del hilo principal. */
class PreparedData(
    val luts: Map<String, FloatArray>,
    val lutSize: Int,
    val trackers: Map<String, TrackSampler>,
    val regionTrackers: Map<String, List<TrackSampler?>>,
    val stabilization: Map<String, Stabilizer.Data>,
    val faces: Map<String, FaceProvider>,
    val masks: Map<String, MaskProvider>,
    val freezeUris: Map<String, android.net.Uri>,
    val background: Bitmap?,
    val brushMasks: Map<String, Bitmap>,
    val normalizeGains: Map<String, Float>,
    val ducking: GainCurve?,
)

@UnstableApi
class CompositionFactory(private val context: Context, private val resolver: MediaResolver) {
    enum class Purpose { PREVIEW, EXPORT }

    data class Output(val composition: Composition, val width: Int, val height: Int, val durationUs: Long, val warnings: List<String>)

    companion object {
        private val lutCache = ConcurrentHashMap<String, FloatArray>()
        private val cubeCache = ConcurrentHashMap<String, Lut3D>()
    }

    // ------------------------------------------------------------------ preparación

    fun prepare(p: Project, purpose: Purpose, canvasW: Int, canvasH: Int, vad: VoiceActivity? = null): PreparedData {
        val lutSize = if (purpose == Purpose.EXPORT) EngineConfig.EXPORT_LUT else EngineConfig.PREVIEW_LUT
        val luts = HashMap<String, FloatArray>()
        val trackers = HashMap<String, TrackSampler>()
        val regionTrackers = HashMap<String, List<TrackSampler?>>()
        val stab = HashMap<String, Stabilizer.Data>()
        val faces = HashMap<String, FaceProvider>()
        val masks = HashMap<String, MaskProvider>()
        val freeze = HashMap<String, android.net.Uri>()
        val brush = HashMap<String, Bitmap>()
        val files = resolver.files

        for (t in p.tracks) for (c in t.clips) {
            val v = c.visual
            if (c.isVisual && (c.kind == ClipKind.VIDEO || c.kind == ClipKind.IMAGE)) {
                lutFor(c, lutSize, files)?.let { luts[c.id] = it }
                v.stabilization?.let { s -> DerivedJson.readStab(files.resolve(s.dataPath))?.let { stab[c.id] = it } }
                v.retouch?.faceTrackPath?.let { fp -> DerivedJson.readFaces(files.resolve(fp))?.let { DerivedJson.faceProvider(it) }?.let { faces[c.id] = it } }
                v.cutout?.maskMediaId?.let { mp -> val f = files.resolve(mp); if (f.exists()) runCatching { MaskSequenceFile.Reader(f) }.getOrNull()?.let { masks[c.id] = it } }
                val mask = v.mask
                if (mask != null && mask.strokes.isNotEmpty()) brush[c.id] = BrushMask.render(mask.strokes, 512, 512)
                if (v.mosaic.any { it.tracking != null }) {
                    regionTrackers[c.id] = v.mosaic.map { r -> r.tracking?.let { b -> DerivedJson.readTrack(files.resolve(b.dataPath))?.let { d -> TrackSampler { tl -> d.sample(tl - c.startUs)?.let { floatArrayOf(it.x, it.y) } } } } }
                }
            }
            val freezeAt = c.freezeAtUs
            if (freezeAt != null) {
                val a = p.asset(c.source?.mediaId)
                if (a != null && a.kind == MediaKind.VIDEO) runCatching { freeze[c.id] = resolver.freezeFrame(a, freezeAt) }
            }
            // seguimiento de textos/stickers: trayectoria del objetivo convertida a coordenadas del lienzo
            c.tracking?.let { b ->
                val target = p.findClip(b.targetClipId)?.second
                val data = DerivedJson.readTrack(files.resolve(b.dataPath))
                val asset = p.asset(target?.source?.mediaId)
                if (target != null && data != null && asset != null) {
                    trackers[b.targetClipId] = TrackSampler { tl ->
                        val local = tl - target.startUs
                        data.sample(local)?.let { pt -> frameToCanvas(target, local, pt.x, pt.y, asset, canvasW, canvasH).let { xy -> floatArrayOf(xy[0], xy[1], pt.scale, pt.rotation) } }
                    }
                }
            }
        }
        val bg = if (p.canvas.background.type == BackgroundType.IMAGE) p.asset(p.canvas.background.imageMediaId)?.let { resolver.bitmap(it, 1920) } else null
        val norm = HashMap<String, Float>()
        val loud = LoudnessCache.load(files)
        for (t in p.tracks) for (c in t.clips) if (c.audio.normalize && c.source != null) loud[LoudnessCache.key(c)]?.let { norm[c.id] = it }
        val duck = if (p.ducking.enabled && vad != null) vad.curve(p) else null
        return PreparedData(luts, lutSize, trackers, regionTrackers, stab, faces, masks, freeze, bg, brush, norm, duck)
    }

    private fun lutFor(c: Clip, size: Int, files: ProjectFiles): FloatArray? {
        val col = c.visual.color
        val f = c.visual.filter
        val needs = !col.isIdentity || f != null
        if (!needs) return null
        val key = "${col.hashCode()}|${f?.hashCode()}|$size"
        lutCache[key]?.let { return it }
        val filterFn: ((FloatArray) -> Unit)? = f?.let { fr ->
            fr.lutPath?.let { path ->
                val lut = cubeCache.getOrPut(path) { Lut3D.parseCube(files.resolve(path).takeIf { it.exists() }?.readText() ?: File(path).readText()) }
                return@let { c3: FloatArray -> val o = lut.sample(c3[0], c3[1], c3[2]); c3[0] = o[0]; c3[1] = o[1]; c3[2] = o[2] }
            } ?: Filters.byId(fr.id)?.fn
        }
        val palette = col.paletteLutPath?.let { path -> runCatching { cubeCache.getOrPut(path) { Lut3D.parseCube(files.resolve(path).readText()) } }.getOrNull() }
        val data = ColorMath.bakeLut(size, if (col.enabled) col else null, filterFn, f?.intensity ?: 0f, palette, col.paletteAmount)
        if (lutCache.size > 64) lutCache.clear()
        lutCache[key] = data
        return data
    }

    /** Punto del fotograma (0..1) de [target] a coordenadas del lienzo (0..1) en su tiempo local. */
    fun frameToCanvas(target: Clip, localUs: Long, fx: Float, fy: Float, asset: MediaAsset, W: Int, H: Int): FloatArray {
        val st = ClipStateEvaluator.evaluate(target, localUs)
        val crop = target.visual.crop
        val cw = (crop.right - crop.left).coerceAtLeast(0.01f); val ch = (crop.bottom - crop.top).coerceAtLeast(0.01f)
        val u = (fx - crop.left) / cw; val v = (fy - crop.top) / ch
        val fw0 = max(1, asset.displayWidth).toFloat(); val fh0 = max(1, asset.displayHeight).toFloat()
        val fa = cw * fw0 / (ch * fh0); val ca = W.toFloat() / H
        val fill = target.visual.fit == FitMode.FILL
        val (bw, bh) = if ((fa > ca) xor fill) W.toFloat() to W / fa else H * fa to H.toFloat()
        val w = bw * st.scale; val h = bh * st.scale
        val sx = if (target.visual.transform.flipH) -1f else 1f; val sy = if (target.visual.transform.flipV) -1f else 1f
        val m = Mat3.translate(st.x * W, st.y * H) * Mat3.rotate(st.rotation) * Mat3.scale(w * sx, h * sy) * Mat3.translate(-0.5f, -0.5f)
        val (px, py) = m.apply(u, v)
        return floatArrayOf(px / W, py / H)
    }

    // ------------------------------------------------------------------ composición

    private var seqTimestamps = EngineConfig.sequenceTimestamps

    fun build(p: Project, purpose: Purpose, prepared: PreparedData, canvasW: Int, canvasH: Int, fps: Int, audioOnly: Boolean = false): Output {
        val warnings = ArrayList<String>()
        seqTimestamps = if (purpose == Purpose.PREVIEW) EngineConfig.previewSequenceTimestamps else EngineConfig.sequenceTimestamps
        val duration = max(p.durationUs, 100_000L)
        if (audioOnly) {
            // solo audio: el audio de los videos y las pistas de audio, sin procesar imagen
            val seqs = ArrayList<EditedMediaItemSequence>()
            for (t in p.tracks.filter { it.type == TrackType.MAIN || it.type == TrackType.OVERLAY }) {
                val fake = t.copy(type = TrackType.AUDIO, clips = t.clips.filter { it.kind == ClipKind.VIDEO && !it.audio.muted }.map { it.copy(kind = ClipKind.AUDIO, audio = if (it.audio.role == AudioRole.AUTO) it.audio.copy(role = AudioRole.VOICE) else it.audio) })
                if (fake.clips.isNotEmpty()) audioSequence(p, fake, prepared, duration)?.let(seqs::add)
            }
            for (t in p.tracks.filter { it.type == TrackType.AUDIO && it.clips.isNotEmpty() }) audioSequence(p, t, prepared, duration)?.let(seqs::add)
            require(seqs.isNotEmpty()) { "El proyecto no tiene audio" }
            return Output(Composition.Builder(seqs).build(), 0, 0, duration, warnings)
        }
        val visualTracks = p.tracks.filter { !it.hidden && (it.type == TrackType.MAIN || it.type == TrackType.OVERLAY) }
        val main = p.tracks.first { it.type == TrackType.MAIN }

        // secuencias de video de abajo hacia arriba
        val bottomToTop = ArrayList<EditedMediaItemSequence>()
        bottomToTop += visualSequence(p, if (main.hidden) main.copy(clips = emptyList()) else main, true, prepared, canvasW, canvasH, fps, duration, warnings)
        for (t in visualTracks.filter { it.type == TrackType.OVERLAY }) {
            if (t.clips.none { isVideoLayerClip(it) }) continue
            bottomToTop += visualSequence(p, t, false, prepared, canvasW, canvasH, fps, duration, warnings)
        }
        val videoSeqs = if (EngineConfig.compositorTopFirst) bottomToTop.reversed() else bottomToTop

        // secuencias de audio
        val audioSeqs = ArrayList<EditedMediaItemSequence>()
        for (t in p.tracks.filter { it.type == TrackType.AUDIO && it.clips.isNotEmpty() }) audioSequence(p, t, prepared, duration)?.let(audioSeqs::add)
        // audio sustituto (reducción de ruido / voz regenerada) de clips de video
        replacementAudioSequence(p, prepared, duration)?.let(audioSeqs::add)

        // efectos a nivel de composición: capa de ajuste (pista de efectos) y gráficos
        val compEffects = ArrayList<Effect>()
        if (purpose == Purpose.EXPORT && fps < 30) compEffects += FrameDropEffect.createDefaultFrameDropEffect(fps.toFloat())
        val timed = p.tracks.filter { it.type == TrackType.EFFECT && !it.hidden }.flatMap { it.clips }.mapNotNull { c ->
            c.effect?.let { TimedEffect(c.startUs, c.endUs, it.effectId, it.intensity, it.params["speed"] ?: 0.5f) }
        }
        if (timed.isNotEmpty()) compEffects += ClipRenderEffect(ClipRenderSpec(canvasW, canvasH, RenderMode.ADJUSTMENT, timedEffects = timed))
        val scene = graphicsScene(p, prepared, purpose, duration)
        if (!scene.isEmpty) compEffects += GraphicsLayerEffect(scene, canvasW, canvasH)

        val hasHdr = p.media.any { it.isHdr }
        val comp = Composition.Builder(videoSeqs + audioSeqs)
            .setEffects(Effects(emptyList(), compEffects))
            .apply { if (hasHdr) setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL) }
            .build()
        if (hasHdr) warnings += "El material HDR se convierte a SDR (mapeo de tonos por OpenGL)."
        return Output(comp, canvasW, canvasH, duration, warnings)
    }

    private fun isVideoLayerClip(c: Clip) = (c.kind == ClipKind.VIDEO) || (c.kind == ClipKind.IMAGE && c.visual.blend == BlendMode.NORMAL)

    private fun visualSequence(p: Project, track: Track, isMain: Boolean, prep: PreparedData, W: Int, H: Int, fps: Int, duration: Long, warnings: MutableList<String>): EditedMediaItemSequence {
        val clips = track.clips.filter { if (isMain) it.kind == ClipKind.VIDEO || it.kind == ClipKind.IMAGE else isVideoLayerClip(it) }.sortedBy { it.startUs }
        val items = ArrayList<EditedMediaItem>()
        var t = 0L
        var anyAudio = false
        for ((i, c) in clips.withIndex()) {
            if (c.startUs > t + 1000) { items += filler(c.startUs - t, isMain, p, prep, W, H, fps); t = c.startUs }
            val next = clips.getOrNull(i + 1)
            val item = clipItem(p, track, c, isMain, prep, W, H, fps, if (isMain) next?.transitionIn else null, warnings) ?: run { items += filler(c.durationUs, isMain, p, prep, W, H, fps); null }
            if (item != null) { items += item; if (c.kind == ClipKind.VIDEO) anyAudio = true }
            t = c.startUs + c.durationUs
        }
        if (duration > t + 1000) items += filler(duration - t, isMain, p, prep, W, H, fps)
        val types = if (anyAudio) setOf(C.TRACK_TYPE_AUDIO, C.TRACK_TYPE_VIDEO) else setOf(C.TRACK_TYPE_VIDEO)
        // Con tipos de pista explícitos, Media3 genera silencio para los elementos sin audio (imágenes).
        return EditedMediaItemSequence.Builder(types).addItems(items).build()
    }

    private fun filler(durUs: Long, isMain: Boolean, p: Project, prep: PreparedData, W: Int, H: Int, fps: Int): EditedMediaItem {
        val uri = if (isMain) resolver.colorImage(if (p.canvas.background.type == BackgroundType.COLOR) p.canvas.background.color else 0xFF000000) else resolver.transparent()
        val item = MediaItem.Builder().setUri(uri).setMimeType(MimeTypes.IMAGE_PNG).setImageDurationMs(max(1L, durUs / 1000)).build()
        val spec = ClipRenderSpec(W, H, if (isMain) RenderMode.CLIP else RenderMode.TRANSPARENT_FILLER, clip = if (isMain) Clip("filler", ClipKind.IMAGE, 0, durUs, visual = com.zairvek.zaircut.core.model.VisualProps(fit = FitMode.FILL)) else null, isMain = isMain, background = p.canvas.background, backgroundBitmap = prep.background, sequenceTimestamps = false)
        return EditedMediaItem.Builder(item).setDurationUs(durUs).setFrameRate(fps).setEffects(Effects(emptyList(), listOf(ClipRenderEffect(spec)))).build()
    }

    private fun clipItem(p: Project, track: Track, c: Clip, isMain: Boolean, prep: PreparedData, W: Int, H: Int, fps: Int, transitionOut: com.zairvek.zaircut.core.model.TransitionSpec?, warnings: MutableList<String>): EditedMediaItem? {
        val asset = p.asset(c.source?.mediaId)
        val spec = ClipRenderSpec(
            outWidth = W, outHeight = H, mode = RenderMode.CLIP, clip = c, isMain = isMain,
            background = p.canvas.background, backgroundBitmap = if (isMain) prep.background else null,
            lutSize = prep.lutSize, lut = prep.luts[c.id], brushMask = prep.brushMasks[c.id],
            transitionOutId = transitionOut?.id, transitionOutUs = transitionOut?.durationUs ?: 0,
            tracker = c.tracking?.let { prep.trackers[it.targetClipId] },
            regionTrackers = prep.regionTrackers[c.id] ?: emptyList(),
            stabilization = prep.stabilization[c.id],
            stabilizationZoom = prep.stabilization[c.id]?.let { Stabilizer.requiredZoom(it.corrections, it.width, it.height) } ?: 1f,
            faces = prep.faces[c.id], cutout = prep.masks[c.id],
            sequenceTimestamps = seqTimestamps,
        )
        if (c.kind == ClipKind.IMAGE) {
            val uri = prep.freezeUris[c.id] ?: asset?.let { resolver.uriFor(it) } ?: return null
            val mime = if (prep.freezeUris[c.id] != null) MimeTypes.IMAGE_PNG else asset?.mimeType?.takeIf { it.startsWith("image/") }
            val item = MediaItem.Builder().setUri(uri).apply { if (mime != null) setMimeType(mime) }.setImageDurationMs(max(1L, c.durationUs / 1000)).build()
            return EditedMediaItem.Builder(item).setDurationUs(c.durationUs).setFrameRate(fps)
                .setEffects(Effects(emptyList(), listOf(ClipRenderEffect(spec.copy(sequenceTimestamps = seqTimestamps))))).build()
        }
        val source = c.source
        if (asset == null || source == null) { warnings += "Falta el recurso de un clip"; return null }
        val revAsset = c.reversedMediaId?.let { p.asset(it) }
        val useReversed = c.reversed && revAsset != null
        val playAsset = if (useReversed) revAsset!! else asset
        val (a, b) = if (useReversed) (asset.durationUs - source.outUs).coerceAtLeast(0) to (asset.durationUs - source.inUs) else source.inUs to source.outUs
        val item = MediaItem.Builder().setUri(resolver.uriFor(playAsset))
            .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionUs(a).setEndPositionUs(b).build())
            .build()
        val audioProcs = ArrayList<AudioProcessor>()
        val videoFx = ArrayList<Effect>()
        // La velocidad va en EditedMediaItem.setSpeed (API oficial de Media3 1.11): la curva se interpreta en
        // tiempo del clip y funciona en todas las capas, en exportación y en vista previa. El tono lo
        // conserva Media3 si se pide; aquí solo queda el cambio de tono propio del clip.
        val pitchRatio = Pitch.semitonesToRatio(c.audio.pitchSemitones)
        if (kotlin.math.abs(pitchRatio - 1f) > 0.001f) audioProcs += SonicAudioProcessor().apply { setPitch(pitchRatio) }
        val replaced = c.audio.denoise && c.audio.denoisedMediaId != null
        audioProcs += ClipAudioProcessor(ClipAudioParams(
            props = c.audio, clipStartUs = c.startUs, clipDurationUs = c.durationUs,
            trackGain = if (track.muted) 0f else track.volume, normalizeGain = prep.normalizeGains[c.id] ?: 1f,
            ducking = if (roleOf(c, track) == AudioRole.MUSIC) prep.ducking else null,
            silent = track.muted || c.audio.muted || replaced,
        ))
        videoFx += ClipRenderEffect(spec)
        // CompositionPlayer exige la duración del archivo original (aplica él mismo el recorte y la velocidad)
        return EditedMediaItem.Builder(item).setDurationUs(max(playAsset.durationUs, b).coerceAtLeast(1)).setEffects(Effects(audioProcs, videoFx))
            .apply { if (!c.speed.isIdentity) setSpeed(androidx.media3.common.SpeedParameters(speedProvider(c), c.speed.preservePitch)).setFrameRate(fps) }
            .build()
    }

    private fun roleOf(c: Clip, t: Track): AudioRole = if (c.audio.role != AudioRole.AUTO) c.audio.role else if (t.audioRole != AudioRole.AUTO) t.audioRole else if (t.type == TrackType.AUDIO) AudioRole.MUSIC else AudioRole.VOICE

    private fun speedProvider(c: Clip): SpeedProvider {
        val len = c.source?.lengthUs ?: 0
        val steps = SpeedMath.steps(len, c.speed)
        return object : SpeedProvider {
            override fun getSpeed(timeUs: Long): Float {
                for (s in steps) if (timeUs < s.sourceStartUs + s.sourceLengthUs) return s.speed
                return steps.lastOrNull()?.speed ?: 1f
            }
            override fun getNextSpeedChangeTimeUs(timeUs: Long): Long {
                for (s in steps) if (s.sourceStartUs > timeUs) return s.sourceStartUs
                return C.TIME_UNSET
            }
        }
    }

    private fun audioSequence(p: Project, t: Track, prep: PreparedData, duration: Long): EditedMediaItemSequence? {
        val b = EditedMediaItemSequence.Builder(setOf(C.TRACK_TYPE_AUDIO))
        var cur = 0L
        var count = 0
        for (c in t.clips.sortedBy { it.startUs }) {
            val source = c.source ?: continue
            val asset = p.asset(source.mediaId) ?: continue
            if (c.startUs > cur + 1000) b.addGap(c.startUs - cur)
            val revAsset = c.reversedMediaId?.let { p.asset(it) }
            val useReversed = c.reversed && revAsset != null
            val play = if (useReversed) revAsset!! else asset
            val (s, e) = if (useReversed) (asset.durationUs - source.outUs).coerceAtLeast(0) to (asset.durationUs - source.inUs) else source.inUs to source.outUs
            val denAsset = c.audio.denoisedMediaId?.let { p.asset(it) }
            val src = if (c.audio.denoise && denAsset != null) denAsset else play
            val item = MediaItem.Builder().setUri(resolver.uriFor(src))
                .setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionUs(s).setEndPositionUs(e).build()).build()
            val procs = ArrayList<AudioProcessor>()
            val pitchRatio = Pitch.semitonesToRatio(c.audio.pitchSemitones)
            if (kotlin.math.abs(pitchRatio - 1f) > 0.001f) procs += SonicAudioProcessor().apply { setPitch(pitchRatio) }
            procs += ClipAudioProcessor(ClipAudioParams(c.audio, c.startUs, c.durationUs, if (t.muted) 0f else t.volume, prep.normalizeGains[c.id] ?: 1f,
                if (roleOf(c, t) == AudioRole.MUSIC) prep.ducking else null, t.muted || c.audio.muted))
            b.addItem(EditedMediaItem.Builder(item).setDurationUs(max(src.durationUs, e).coerceAtLeast(1)).setRemoveVideo(true).setEffects(Effects(procs, emptyList()))
                .apply { if (!c.speed.isIdentity) setSpeed(androidx.media3.common.SpeedParameters(speedProvider(c), c.speed.preservePitch)) }
                .build())
            cur = c.startUs + c.durationUs
            count++
        }
        if (count == 0) return null
        if (duration > cur + 1000) b.addGap(duration - cur)
        return b.build()
    }

    /** Clips de video cuyo audio se sustituye por una versión procesada (p. ej. sin ruido). */
    private fun replacementAudioSequence(p: Project, prep: PreparedData, duration: Long): EditedMediaItemSequence? {
        val clips = p.tracks.filter { (it.type == TrackType.MAIN || it.type == TrackType.OVERLAY) && !it.muted }.flatMap { t -> t.clips.map { t to it } }
            .filter { (_, c) -> c.kind == ClipKind.VIDEO && !c.audio.muted && c.audio.denoise && c.audio.denoisedMediaId != null && p.asset(c.audio.denoisedMediaId) != null }
            .sortedBy { it.second.startUs }
        if (clips.isEmpty()) return null
        val fake = Track("replacement", TrackType.AUDIO, clips = clips.map { it.second.copy(kind = ClipKind.AUDIO) }.let { list ->
            // evitar solapamientos entre pistas: se conserva el primero
            val out = ArrayList<Clip>(); var end = 0L
            for (c in list) if (c.startUs >= end) { out += c; end = c.endUs }
            out
        })
        return audioSequence(p, fake, prep, duration)
    }

    private fun graphicsScene(p: Project, prep: PreparedData, purpose: Purpose, duration: Long): GraphicsScene {
        val items = ArrayList<GraphicItem>()
        p.tracks.forEachIndexed { ti, t ->
            if (t.hidden) return@forEachIndexed
            when (t.type) {
                TrackType.TEXT, TrackType.STICKER -> t.clips.forEach { items += GraphicItem(it, ti * 100_000 + items.size) }
                TrackType.OVERLAY -> t.clips.filter { it.kind == ClipKind.IMAGE && it.visual.blend != BlendMode.NORMAL }.forEach { items += GraphicItem(it, ti * 100_000 + items.size) }
                else -> {}
            }
        }
        val wm = p.watermark?.takeIf { it.enabled && (purpose == Purpose.PREVIEW || p.export.includeWatermark) }
        return GraphicsScene(items, prep.trackers, p.progressBar, wm, duration) { id -> p.asset(id)?.let { resolver.bitmap(it, 1440) } }
    }
}
