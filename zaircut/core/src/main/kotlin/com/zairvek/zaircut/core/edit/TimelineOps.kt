package com.zairvek.zaircut.core.edit

import com.zairvek.zaircut.core.anim.KeyframeMath
import com.zairvek.zaircut.core.model.AnimationSet
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.EffectContent
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.KeyframeSet
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.SourceRange
import com.zairvek.zaircut.core.model.SpeedSettings
import com.zairvek.zaircut.core.model.StickerContent
import com.zairvek.zaircut.core.model.TextContent
import com.zairvek.zaircut.core.model.TextStyle
import com.zairvek.zaircut.core.model.Track
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.Transform
import com.zairvek.zaircut.core.model.VisualProps
import com.zairvek.zaircut.core.model.WordTiming
import com.zairvek.zaircut.core.speed.SpeedMath
import kotlin.math.max
import kotlin.math.min

class EditException(message: String) : IllegalArgumentException(message)

/**
 * Operaciones de edición puras: reciben un [Project] y devuelven otro nuevo.
 *
 * Reglas:
 * - La pista principal es magnética: sus clips van seguidos desde 0.
 * - Con [Sync.ripple] activado, al cambiar la duración de la pista principal se desplazan
 *   los elementos de las demás pistas situados después del punto editado, para que
 *   textos, música y superposiciones sigan sincronizados con el video.
 * - En las pistas libres no se permiten solapamientos dentro de una misma pista.
 */
object TimelineOps {
    const val MIN_CLIP_US = 100_000L
    const val DEFAULT_IMAGE_US = 3_000_000L
    const val DEFAULT_TEXT_US = 3_000_000L
    const val DEFAULT_FREEZE_US = 3_000_000L

    data class Sync(val ripple: Boolean = true)

    // ---------------------------------------------------------------- utilidades

    private fun Project.touch(): Project = copy(modifiedAtMs = System.currentTimeMillis())

    fun replaceTrack(p: Project, track: Track): Project =
        p.copy(tracks = p.tracks.map { if (it.id == track.id) track else it })

    fun replaceClip(p: Project, clip: Clip): Project {
        val (track, _) = p.findClip(clip.id) ?: throw EditException("Clip no encontrado: ${clip.id}")
        val newTrack = track.copy(clips = track.clips.map { if (it.id == clip.id) clip else it })
        return replaceTrack(p, if (track.type == TrackType.MAIN) relayoutMain(newTrack) else newTrack)
    }

    /** Recoloca la pista principal de forma contigua desde 0. */
    fun relayoutMain(track: Track): Track {
        var t = 0L
        val clips = track.clips.map { c -> val r = c.copy(startUs = t); t += c.durationUs; r }
        return track.copy(clips = clips)
    }

    /** Duración de línea de tiempo de un clip de medio según su tramo y velocidad. */
    fun mediaDuration(source: SourceRange, speed: SpeedSettings): Long =
        max(1L, SpeedMath.outputDurationUs(source.lengthUs, speed))

    private fun sortTrack(t: Track) = t.copy(clips = t.clips.sortedBy { it.startUs })

    /** Desplaza los elementos de las pistas no principales que empiezan en o después de [fromUs]. */
    fun rippleOthers(p: Project, fromUs: Long, deltaUs: Long): Project {
        if (deltaUs == 0L) return p
        val tracks = p.tracks.map { t ->
            if (t.type == TrackType.MAIN) t else {
                val moved = t.clips.map { c ->
                    when {
                        c.startUs >= fromUs -> c.copy(startUs = max(if (deltaUs < 0) fromUs + deltaUs else 0L, c.startUs + deltaUs).coerceAtLeast(0))
                        else -> c
                    }
                }
                resolveOverlaps(t.copy(clips = moved))
            }
        }
        val markers = p.markers.map { m -> if (m.timeUs >= fromUs) m.copy(timeUs = max(0L, m.timeUs + deltaUs)) else m }
        return p.copy(tracks = tracks, markers = markers)
    }

    /** Elimina solapamientos empujando hacia la derecha los clips posteriores. */
    fun resolveOverlaps(t: Track): Track {
        if (t.type == TrackType.MAIN) return relayoutMain(t)
        val sorted = t.clips.sortedBy { it.startUs }
        var end = Long.MIN_VALUE
        val out = sorted.map { c ->
            val s = if (c.startUs < end) end else c.startUs
            end = s + c.durationUs
            c.copy(startUs = s)
        }
        return t.copy(clips = out)
    }

    private fun isFree(track: Track, startUs: Long, endUs: Long, ignoreId: String? = null): Boolean =
        track.clips.none { it.id != ignoreId && it.startUs < endUs && startUs < it.endUs }

    private fun trackTypeFor(kind: ClipKind): TrackType = when (kind) {
        ClipKind.VIDEO, ClipKind.IMAGE -> TrackType.OVERLAY
        ClipKind.AUDIO -> TrackType.AUDIO
        ClipKind.TEXT -> TrackType.TEXT
        ClipKind.STICKER -> TrackType.STICKER
        ClipKind.EFFECT -> TrackType.EFFECT
    }

    private fun defaultTrackName(type: TrackType, n: Int): String = when (type) {
        TrackType.MAIN -> "Principal"
        TrackType.OVERLAY -> "Superposición $n"
        TrackType.AUDIO -> "Audio $n"
        TrackType.TEXT -> "Texto $n"
        TrackType.STICKER -> "Stickers $n"
        TrackType.EFFECT -> "Efectos $n"
    }

    /**
     * Coloca [clip] en una pista libre del tipo adecuado (o crea una nueva).
     * Las pistas nuevas de superposición se añaden encima de las existentes.
     */
    fun placeOnFreeTrack(p: Project, clip: Clip, preferTrackId: String? = null, role: AudioRole = AudioRole.AUTO): Pair<Project, String> {
        val type = trackTypeFor(clip.kind)
        val candidates = buildList {
            preferTrackId?.let { id -> p.track(id)?.let { if (it.type == type) add(it) } }
            addAll(p.tracks.filter { it.type == type && it.id != preferTrackId && !it.locked })
        }
        val target = candidates.firstOrNull { isFree(it, clip.startUs, clip.endUs) && (role == AudioRole.AUTO || it.audioRole == role || it.clips.isEmpty()) }
        return if (target != null) {
            val t = sortTrack(target.copy(clips = target.clips + clip, audioRole = if (role != AudioRole.AUTO) role else target.audioRole))
            replaceTrack(p, t) to t.id
        } else {
            val n = p.tracks.count { it.type == type } + 1
            val t = Track(Ids.new("trk"), type, defaultTrackName(type, n), listOf(clip), audioRole = role)
            p.copy(tracks = p.tracks + t) to t.id
        }
    }

    // ---------------------------------------------------------------- creación

    fun addMedia(p: Project, assets: List<MediaAsset>): Project {
        val known = p.media.map { it.id }.toSet()
        return p.copy(media = p.media + assets.filter { it.id !in known }).touch()
    }

    fun clipFromAsset(asset: MediaAsset, startUs: Long, imageDurationUs: Long = DEFAULT_IMAGE_US): Clip = when (asset.kind) {
        MediaKind.IMAGE -> Clip(
            id = Ids.new("clp"), kind = ClipKind.IMAGE, startUs = startUs, durationUs = imageDurationUs,
            source = SourceRange(asset.id, 0, imageDurationUs),
        )
        MediaKind.VIDEO -> {
            val src = SourceRange(asset.id, 0, max(asset.durationUs, MIN_CLIP_US))
            Clip(id = Ids.new("clp"), kind = ClipKind.VIDEO, startUs = startUs, durationUs = src.lengthUs, source = src)
        }
        MediaKind.AUDIO -> {
            val src = SourceRange(asset.id, 0, max(asset.durationUs, MIN_CLIP_US))
            Clip(id = Ids.new("clp"), kind = ClipKind.AUDIO, startUs = startUs, durationUs = src.lengthUs, source = src)
        }
    }

    /** Añade recursos visuales al final (o en [index]) de la pista principal. */
    fun insertIntoMain(p: Project, assets: List<MediaAsset>, index: Int? = null, imageDurationUs: Long = DEFAULT_IMAGE_US, sync: Sync = Sync()): Pair<Project, List<String>> {
        val visual = assets.filter { it.kind != MediaKind.AUDIO }
        if (visual.isEmpty()) return p to emptyList()
        var proj = addMedia(p, assets)
        val main = proj.mainTrack
        val at = (index ?: main.clips.size).coerceIn(0, main.clips.size)
        val insertTime = main.clips.getOrNull(at)?.startUs ?: main.endUs
        val newClips = visual.map { clipFromAsset(it, 0, imageDurationUs) }
        val total = newClips.sumOf { it.durationUs }
        val clips = main.clips.toMutableList().apply { addAll(at, newClips) }
        if (sync.ripple && at < main.clips.size) proj = rippleOthers(proj, insertTime, total)
        proj = replaceTrack(proj, relayoutMain(proj.mainTrack.copy(clips = clips)))
        return proj.touch() to newClips.map { it.id }
    }

    fun addOverlay(p: Project, asset: MediaAsset, atUs: Long, imageDurationUs: Long = DEFAULT_IMAGE_US): Pair<Project, String> {
        require(asset.kind != MediaKind.AUDIO) { "Un audio no puede ser superposición" }
        val clip = clipFromAsset(asset, atUs, imageDurationUs).let {
            it.copy(visual = it.visual.copy(transform = Transform(scale = 0.5f)))
        }
        val (proj, _) = placeOnFreeTrack(addMedia(p, listOf(asset)), clip)
        return proj.touch() to clip.id
    }

    fun addAudio(p: Project, asset: MediaAsset, atUs: Long, role: AudioRole = AudioRole.MUSIC): Pair<Project, String> {
        val clip = clipFromAsset(asset, atUs).let { it.copy(kind = ClipKind.AUDIO, audio = it.audio.copy(role = role)) }
        val (proj, _) = placeOnFreeTrack(addMedia(p, listOf(asset)), clip, role = role)
        return proj.touch() to clip.id
    }

    fun addText(p: Project, text: String, atUs: Long, durationUs: Long = DEFAULT_TEXT_US, style: TextStyle = TextStyle(), y: Float = 0.5f, trackId: String? = null): Pair<Project, String> {
        val clip = Clip(
            id = Ids.new("txt"), kind = ClipKind.TEXT, startUs = atUs, durationUs = max(MIN_CLIP_US, durationUs),
            text = TextContent(text, style), visual = VisualProps(transform = Transform(y = y)),
        )
        val (proj, _) = placeOnFreeTrack(p, clip, trackId)
        return proj.touch() to clip.id
    }

    fun addSticker(p: Project, assetId: String, atUs: Long, durationUs: Long = DEFAULT_TEXT_US, mediaId: String? = null): Pair<Project, String> {
        val clip = Clip(
            id = Ids.new("stk"), kind = ClipKind.STICKER, startUs = atUs, durationUs = max(MIN_CLIP_US, durationUs),
            sticker = StickerContent(assetId, mediaId),
        )
        val (proj, _) = placeOnFreeTrack(p, clip)
        return proj.touch() to clip.id
    }

    fun addEffectClip(p: Project, effectId: String, atUs: Long, durationUs: Long = DEFAULT_TEXT_US, intensity: Float = 0.5f): Pair<Project, String> {
        val clip = Clip(
            id = Ids.new("efx"), kind = ClipKind.EFFECT, startUs = atUs, durationUs = max(MIN_CLIP_US, durationUs),
            effect = EffectContent(effectId, intensity),
        )
        val (proj, _) = placeOnFreeTrack(p, clip)
        return proj.touch() to clip.id
    }

    // ---------------------------------------------------------------- dividir y recortar

    /** Divide el clip en [atTimelineUs]. Devuelve (proyecto, id izquierdo, id derecho). */
    fun split(p: Project, clipId: String, atTimelineUs: Long): Triple<Project, String, String> {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        val local = atTimelineUs - clip.startUs
        if (local < MIN_CLIP_US || clip.durationUs - local < MIN_CLIP_US) throw EditException("El punto de corte está demasiado cerca de un extremo")
        val (left, right) = splitClip(clip, local)
        val clips = track.clips.flatMap { if (it.id == clipId) listOf(left, right) else listOf(it) }
        val t = track.copy(clips = clips)
        return Triple(replaceTrack(p, if (track.type == TrackType.MAIN) relayoutMain(t) else t).touch(), left.id, right.id)
    }

    internal fun splitClip(clip: Clip, localUs: Long): Pair<Clip, Clip> {
        val rightId = Ids.new(clip.id.substringBefore('_').ifEmpty { "clp" })
        var leftSource = clip.source
        var rightSource = clip.source
        var leftSpeed = clip.speed
        var rightSpeed = clip.speed
        if (clip.source != null && (clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.AUDIO)) {
            val src = clip.source
            val srcOffset = SpeedMath.outputToSourceUs(localUs, src.lengthUs, clip.speed)
            val (ls, rs) = SpeedMath.split(clip.speed, src.lengthUs, srcOffset)
            leftSpeed = ls; rightSpeed = rs
            if (clip.reversed) {
                // En un clip invertido el tiempo del original avanza al revés: la parte izquierda
                // de la línea de tiempo corresponde al final del tramo original.
                leftSource = src.copy(inUs = src.outUs - srcOffset)
                rightSource = src.copy(outUs = src.outUs - srcOffset)
            } else {
                leftSource = src.copy(outUs = src.inUs + srcOffset)
                rightSource = src.copy(inUs = src.inUs + srcOffset)
            }
        }
        val k = clip.visual.keyframes
        val t = clip.visual.transform
        fun sp(f: List<Keyframe>, base: Float) = KeyframeMath.split(f, localUs, base)
        val sx = sp(k.x, t.x); val sy = sp(k.y, t.y); val ss = sp(k.scale, t.scale); val sr = sp(k.rotation, t.rotation); val so = sp(k.opacity, clip.visual.opacity)
        val extra = k.extra.mapValues { sp(it.value, 0f) }
        val leftK = KeyframeSet(sx.first, sy.first, ss.first, sr.first, so.first, extra.mapValues { it.value.first })
        val rightK = KeyframeSet(sx.second, sy.second, ss.second, sr.second, so.second, extra.mapValues { it.value.second })
        val vol = KeyframeMath.split(clip.audio.volumeKeyframes, localUs, clip.audio.volume)

        val leftDur = if (leftSource != null && clip.kind != ClipKind.IMAGE && clip.source != null) mediaDuration(leftSource, leftSpeed) else localUs
        val rightDur = if (rightSource != null && clip.kind != ClipKind.IMAGE && clip.source != null) mediaDuration(rightSource, rightSpeed) else clip.durationUs - localUs

        val (leftText, rightText) = splitText(clip.text, localUs)

        val left = clip.copy(
            durationUs = leftDur, source = leftSource, speed = leftSpeed,
            visual = clip.visual.copy(keyframes = leftK),
            audio = clip.audio.copy(fadeOutUs = 0, volumeKeyframes = vol.first),
            animation = AnimationSet(inAnim = clip.animation.inAnim, loopAnim = clip.animation.loopAnim),
            text = leftText
        )
        val right = clip.copy(
            id = rightId, startUs = clip.startUs + leftDur, durationUs = rightDur, source = rightSource, speed = rightSpeed,
            visual = clip.visual.copy(keyframes = rightK),
            audio = clip.audio.copy(fadeInUs = 0, volumeKeyframes = vol.second),
            animation = AnimationSet(outAnim = clip.animation.outAnim, loopAnim = clip.animation.loopAnim),
            transitionIn = null,
            text = rightText
        )
        return left to right
    }

    private fun splitText(t: TextContent?, localUs: Long): Pair<TextContent?, TextContent?> {
        if (t == null || t.words.isEmpty()) return t to t
        val lw = t.words.filter { it.startUs < localUs }
        val rw = t.words.filter { it.startUs >= localUs }.map { it.copy(startUs = it.startUs - localUs, endUs = it.endUs - localUs) }
        val l = t.copy(text = lw.joinToString(" ") { it.text }.ifBlank { t.text }, words = lw)
        val r = t.copy(text = rw.joinToString(" ") { it.text }.ifBlank { t.text }, words = rw)
        return l to r
    }

    /**
     * Mueve el borde izquierdo del clip a [newStartUs] (tiempo de línea de tiempo).
     * Para clips de medio ajusta el punto de entrada del original respetando sus límites.
     */
    fun trimStart(p: Project, clipId: String, newStartUs: Long, sync: Sync = Sync()): Project {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        var deltaUs = newStartUs - clip.startUs // >0 acorta, <0 alarga
        deltaUs = min(deltaUs, clip.durationUs - MIN_CLIP_US)
        val updated: Clip
        if (clip.source != null && (clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.AUDIO)) {
            val src = clip.source
            val asset = p.asset(src.mediaId)
            val maxLen = asset?.durationUs?.takeIf { it > 0 } ?: Long.MAX_VALUE
            // convertir delta de salida a delta del original con la velocidad del extremo
            val speedAtStart = SpeedMath.speedAtOutput(0, src.lengthUs, clip.speed)
            val srcDelta = (deltaUs * speedAtStart).toLong()
            val newSrc = if (!clip.reversed) {
                val newIn = (src.inUs + srcDelta).coerceIn(0, src.outUs - MIN_CLIP_US)
                src.copy(inUs = newIn)
            } else {
                val newOut = (src.outUs - srcDelta).coerceIn(src.inUs + MIN_CLIP_US, maxLen)
                src.copy(outUs = newOut)
            }
            val newDur = mediaDuration(newSrc, clip.speed)
            val realDelta = clip.durationUs - newDur
            updated = clip.copy(
                startUs = if (track.type == TrackType.MAIN) clip.startUs else max(0L, clip.startUs + realDelta),
                durationUs = newDur, source = newSrc,
                visual = clip.visual.copy(keyframes = shiftKeyframes(clip.visual.keyframes, -realDelta)),
                            )
        } else {
            val newDur = max(MIN_CLIP_US, clip.durationUs - deltaUs)
            val realDelta = clip.durationUs - newDur
            updated = clip.copy(
                startUs = if (track.type == TrackType.MAIN) clip.startUs else max(0L, clip.startUs + realDelta),
                durationUs = newDur, visual = clip.visual.copy(keyframes = shiftKeyframes(clip.visual.keyframes, -realDelta)),
                            )
        }
        return applyResize(p, track, clip, updated, sync)
    }

    /** Mueve el borde derecho del clip a [newEndUs]. */
    fun trimEnd(p: Project, clipId: String, newEndUs: Long, sync: Sync = Sync()): Project {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        val wanted = max(MIN_CLIP_US, newEndUs - clip.startUs)
        val updated = if (clip.source != null && (clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.AUDIO)) {
            val src = clip.source
            val asset = p.asset(src.mediaId)
            val maxLen = asset?.durationUs?.takeIf { it > 0 } ?: Long.MAX_VALUE
            val speedAtEnd = SpeedMath.speedAtOutput(clip.durationUs - 1, src.lengthUs, clip.speed)
            val srcDelta = ((wanted - clip.durationUs) * speedAtEnd).toLong()
            val newSrc = if (!clip.reversed) {
                src.copy(outUs = (src.outUs + srcDelta).coerceIn(src.inUs + MIN_CLIP_US, maxLen))
            } else {
                src.copy(inUs = (src.inUs - srcDelta).coerceIn(0, src.outUs - MIN_CLIP_US))
            }
            clip.copy(durationUs = mediaDuration(newSrc, clip.speed), source = newSrc)
        } else {
            clip.copy(durationUs = wanted)
        }
        return applyResize(p, track, clip, updated, sync)
    }

    private fun shiftKeyframes(k: KeyframeSet, deltaUs: Long): KeyframeSet {
        if (k.isEmpty || deltaUs == 0L) return k
        fun s(f: List<Keyframe>) = f.map { it.copy(timeUs = it.timeUs + deltaUs) }
        return KeyframeSet(s(k.x), s(k.y), s(k.scale), s(k.rotation), s(k.opacity), k.extra.mapValues { s(it.value) })
    }

    private fun applyResize(p: Project, track: Track, old: Clip, updated: Clip, sync: Sync): Project {
        var proj = p
        if (track.type == TrackType.MAIN) {
            val delta = updated.durationUs - old.durationUs
            if (sync.ripple) proj = rippleOthers(proj, old.endUs, delta)
            proj = replaceClip(proj, updated)
        } else {
            val others = track.clips.filter { it.id != old.id }
            val prevEnd = others.filter { it.endUs <= old.startUs }.maxOfOrNull { it.endUs } ?: 0L
            val nextStart = others.filter { it.startUs >= old.endUs }.minOfOrNull { it.startUs } ?: Long.MAX_VALUE
            var u = updated
            if (u.startUs < prevEnd) {
                val cut = prevEnd - u.startUs
                u = u.copy(startUs = prevEnd, durationUs = max(MIN_CLIP_US, u.durationUs - cut))
            }
            if (u.endUs > nextStart) u = u.copy(durationUs = max(MIN_CLIP_US, nextStart - u.startUs))
            proj = replaceTrack(proj, track.copy(clips = track.clips.map { if (it.id == old.id) u else it }))
        }
        return proj.touch()
    }

    // ---------------------------------------------------------------- eliminar

    fun delete(p: Project, clipId: String, sync: Sync = Sync()): Project {
        val (track, clip) = p.findClip(clipId) ?: return p
        var proj = replaceTrack(p, track.copy(clips = track.clips.filter { it.id != clipId }))
        if (track.type == TrackType.MAIN) {
            proj = replaceTrack(proj, relayoutMain(proj.mainTrack))
            if (sync.ripple) proj = rippleOthers(proj, clip.endUs, -clip.durationUs)
        } else if (track.clips.size == 1 && track.type != TrackType.MAIN) {
            // pista vacía: se conserva para no mover la disposición, salvo que esté vacía y sin nombre propio
            proj = proj.copy(tracks = proj.tracks.filter { it.id != track.id || it.clips.isNotEmpty() })
        }
        return proj.touch()
    }

    /** Elimina el fragmento [fromUs, toUs) de un clip (fragmento intermedio). */
    fun deleteRange(p: Project, clipId: String, fromUs: Long, toUs: Long, sync: Sync = Sync()): Project {
        val (_, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        val a = fromUs.coerceIn(clip.startUs, clip.endUs)
        val b = toUs.coerceIn(clip.startUs, clip.endUs)
        if (b - a < MIN_CLIP_US / 2) return p
        var proj = p
        var middleId = clipId
        if (a - clip.startUs >= MIN_CLIP_US) {
            val (pp, _, r) = split(proj, middleId, a); proj = pp; middleId = r
        }
        val mid = proj.findClip(middleId)!!.second
        if (mid.endUs - b >= MIN_CLIP_US) {
            val (pp, l, _) = split(proj, middleId, b); proj = pp; middleId = l
        }
        return delete(proj, middleId, sync)
    }

    // ---------------------------------------------------------------- duplicar, reemplazar, repetir

    fun duplicate(p: Project, clipId: String, sync: Sync = Sync()): Pair<Project, String> {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        val copy = clip.copy(id = Ids.new(clip.id.substringBefore('_')), startUs = clip.endUs)
        return if (track.type == TrackType.MAIN) {
            val idx = track.clips.indexOfFirst { it.id == clipId }
            val clips = track.clips.toMutableList().apply { add(idx + 1, copy) }
            var proj = p
            if (sync.ripple) proj = rippleOthers(proj, clip.endUs, clip.durationUs)
            replaceTrack(proj, relayoutMain(track.copy(clips = clips))).touch() to copy.id
        } else {
            val (proj, _) = placeOnFreeTrack(p, copy, track.id)
            proj.touch() to copy.id
        }
    }

    /** Repite el clip [times] veces seguidas. */
    fun repeat(p: Project, clipId: String, times: Int, sync: Sync = Sync()): Project {
        var proj = p
        var last = clipId
        repeat(times.coerceIn(1, 50)) { val (pp, id) = duplicate(proj, last, sync); proj = pp; last = id }
        return proj
    }

    /**
     * Reemplaza el material del clip conservando efectos, posición y duración cuando el nuevo
     * material es suficientemente largo; si es más corto, la duración se ajusta.
     */
    fun replaceMedia(p: Project, clipId: String, asset: MediaAsset, sync: Sync = Sync()): Project {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        var proj = addMedia(p, listOf(asset))
        val newClip = when (asset.kind) {
            MediaKind.IMAGE -> clip.copy(source = SourceRange(asset.id, 0, clip.durationUs)).let {
                Clip(it.id, ClipKind.IMAGE, it.startUs, it.durationUs, it.source, SpeedSettings(), false, null, it.audio, it.visual, null, null, null, it.transitionIn, it.animation, it.tracking, null, it.label)
            }
            MediaKind.VIDEO, MediaKind.AUDIO -> {
                val needSrc = clip.source?.lengthUs ?: SpeedMath.outputDurationUs(clip.durationUs, clip.speed)
                val len = min(needSrc, asset.durationUs.takeIf { it > 0 } ?: needSrc)
                val src = SourceRange(asset.id, 0, max(MIN_CLIP_US, len))
                val kind = if (asset.kind == MediaKind.AUDIO) ClipKind.AUDIO else ClipKind.VIDEO
                val c = clip.copy(source = src, durationUs = mediaDuration(src, clip.speed))
                Clip(c.id, kind, c.startUs, c.durationUs, c.source, c.speed, false, null, c.audio, c.visual, null, null, null, c.transitionIn, c.animation, c.tracking, null, c.label)
            }
        }
        val delta = newClip.durationUs - clip.durationUs
        if (track.type == TrackType.MAIN && sync.ripple && delta != 0L) proj = rippleOthers(proj, clip.endUs, delta)
        return replaceClip(proj, newClip).touch()
    }

    // ---------------------------------------------------------------- duración y velocidad

    /** Ajusta la duración: en imágenes/textos/stickers directamente; en video/audio recorta el final. */
    fun setDuration(p: Project, clipId: String, durationUs: Long, sync: Sync = Sync()): Project {
        val (_, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        return trimEnd(p, clipId, clip.startUs + max(MIN_CLIP_US, durationUs), sync)
    }

    fun setDurationBatch(p: Project, clipIds: Collection<String>, durationUs: Long, sync: Sync = Sync()): Project =
        clipIds.fold(p) { acc, id -> if (acc.findClip(id) != null) setDuration(acc, id, durationUs, sync) else acc }

    fun setSpeed(p: Project, clipId: String, speed: SpeedSettings, sync: Sync = Sync()): Project {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        val src = clip.source ?: throw EditException("Este elemento no admite velocidad")
        if (clip.kind != ClipKind.VIDEO && clip.kind != ClipKind.AUDIO) throw EditException("Este elemento no admite velocidad")
        val newDur = mediaDuration(src, speed)
        val k = clip.visual.keyframes
        fun rs(f: List<Keyframe>) = KeyframeMath.rescale(f, clip.durationUs, newDur)
        val updated = clip.copy(
            durationUs = newDur, speed = speed,
            visual = clip.visual.copy(keyframes = KeyframeSet(rs(k.x), rs(k.y), rs(k.scale), rs(k.rotation), rs(k.opacity), k.extra.mapValues { rs(it.value) })),
            audio = clip.audio.copy(volumeKeyframes = rs(clip.audio.volumeKeyframes))
        )
        return applyResize(p, track, clip, updated, sync)
    }

    // ---------------------------------------------------------------- mover y reordenar

    fun reorderMain(p: Project, fromIndex: Int, toIndex: Int): Project {
        val main = p.mainTrack
        if (fromIndex !in main.clips.indices) return p
        val list = main.clips.toMutableList()
        val c = list.removeAt(fromIndex)
        list.add(toIndex.coerceIn(0, list.size), c)
        // la transición de entrada no tiene sentido en el primer clip
        val fixed = list.mapIndexed { i, cl -> if (i == 0 && cl.transitionIn != null) cl.copy(transitionIn = null) else cl }
        return replaceTrack(p, relayoutMain(main.copy(clips = fixed))).touch()
    }

    /**
     * Mueve un clip a otra pista y/o posición. Permite pasar elementos entre la pista
     * principal y las superposiciones.
     */
    fun move(p: Project, clipId: String, toTrackId: String, toStartUs: Long, sync: Sync = Sync()): Project {
        val (from, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        val to = p.track(toTrackId) ?: throw EditException("Pista no encontrada")
        if (to.locked) throw EditException("La pista está bloqueada")
        val compatible = when (to.type) {
            TrackType.MAIN, TrackType.OVERLAY -> clip.kind == ClipKind.VIDEO || clip.kind == ClipKind.IMAGE
            TrackType.AUDIO -> clip.kind == ClipKind.AUDIO
            TrackType.TEXT -> clip.kind == ClipKind.TEXT
            TrackType.STICKER -> clip.kind == ClipKind.STICKER
            TrackType.EFFECT -> clip.kind == ClipKind.EFFECT
        }
        if (!compatible) throw EditException("Ese elemento no puede ir en esa pista")

        // quitar del origen
        var proj = replaceTrack(p, from.copy(clips = from.clips.filter { it.id != clipId }))
        if (from.type == TrackType.MAIN) {
            proj = replaceTrack(proj, relayoutMain(proj.mainTrack))
            if (sync.ripple && to.type != TrackType.MAIN) proj = rippleOthers(proj, clip.endUs, -clip.durationUs)
        }
        val target = proj.track(toTrackId)!!
        return if (target.type == TrackType.MAIN) {
            // insertar en el índice cuyo centro queda después de la posición pedida
            val idx = target.clips.indexOfFirst { it.startUs + it.durationUs / 2 > toStartUs }.let { if (it < 0) target.clips.size else it }
            val moved = clip.copy(
                startUs = 0,
                visual = if (from.type != TrackType.MAIN) clip.visual.copy(transform = Transform()) else clip.visual,
                            )
            val clips = target.clips.toMutableList().apply { add(idx, moved) }
            if (sync.ripple && from.type != TrackType.MAIN) {
                val insertAt = target.clips.getOrNull(idx)?.startUs ?: target.endUs
                proj = rippleOthers(proj, insertAt, moved.durationUs)
            }
            replaceTrack(proj, relayoutMain(proj.track(toTrackId)!!.copy(clips = clips))).touch()
        } else {
            val moved = clip.copy(
                startUs = max(0L, toStartUs), transitionIn = null,
                visual = if (from.type == TrackType.MAIN && target.type == TrackType.OVERLAY) clip.visual.copy(transform = clip.visual.transform.copy(scale = 0.5f)) else clip.visual,
                            )
            val t = proj.track(toTrackId)!!
            if (isFree(t, moved.startUs, moved.endUs)) {
                replaceTrack(proj, sortTrack(t.copy(clips = t.clips + moved))).touch()
            } else {
                placeOnFreeTrack(proj, moved).first.touch()
            }
        }
    }

    // ---------------------------------------------------------------- congelar, invertir, extraer audio

    /** Inserta un fotograma congelado de [durationUs] en [atTimelineUs] dentro de un clip de video. */
    fun freezeFrame(p: Project, clipId: String, atTimelineUs: Long, durationUs: Long = DEFAULT_FREEZE_US, sync: Sync = Sync()): Pair<Project, String> {
        val (track, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        if (clip.kind != ClipKind.VIDEO || clip.source == null) throw EditException("Solo se puede congelar un video")
        val local = (atTimelineUs - clip.startUs).coerceIn(0, clip.durationUs)
        val srcOffset = SpeedMath.outputToSourceUs(local, clip.source.lengthUs, clip.speed)
        val srcTime = if (clip.reversed) clip.source.outUs - srcOffset else clip.source.inUs + srcOffset
        val freeze = Clip(
            id = Ids.new("frz"), kind = ClipKind.IMAGE, startUs = atTimelineUs, durationUs = max(MIN_CLIP_US, durationUs),
            source = SourceRange(clip.source.mediaId, 0, durationUs), freezeAtUs = srcTime,
            visual = clip.visual.copy(keyframes = KeyframeSet()), label = "Congelado",
        )
        if (track.type != TrackType.MAIN) {
            val (proj, _) = placeOnFreeTrack(p, freeze)
            return proj.touch() to freeze.id
        }
        var proj = p
        val canSplit = local >= MIN_CLIP_US && clip.durationUs - local >= MIN_CLIP_US
        val insertAfterId = if (canSplit) split(proj, clipId, atTimelineUs).also { proj = it.first }.second else if (local < MIN_CLIP_US) null else clipId
        val main = proj.mainTrack
        val idx = if (insertAfterId == null) main.clips.indexOfFirst { it.id == clipId } else main.clips.indexOfFirst { it.id == insertAfterId } + 1
        val clips = main.clips.toMutableList().apply { add(idx, freeze) }
        if (sync.ripple) proj = rippleOthers(proj, atTimelineUs, freeze.durationUs)
        return replaceTrack(proj, relayoutMain(main.copy(clips = clips))).touch() to freeze.id
    }

    /**
     * Marca el clip como invertido usando [reversedAsset], un archivo generado con el
     * contenido completo del original en orden inverso. El tramo usado se mantiene.
     */
    fun setReversed(p: Project, clipId: String, reversed: Boolean, reversedAsset: MediaAsset?): Project {
        val (_, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        if (clip.kind != ClipKind.VIDEO && clip.kind != ClipKind.AUDIO) throw EditException("Solo video o audio")
        var proj = p
        if (reversedAsset != null) proj = addMedia(proj, listOf(reversedAsset))
        val c = Clip(
            clip.id, clip.kind, clip.startUs, clip.durationUs, clip.source, clip.speed, reversed,
            reversedAsset?.id ?: clip.reversedMediaId, clip.audio, clip.visual, clip.text, clip.sticker, clip.effect,
            clip.transitionIn, clip.animation, clip.tracking, clip.freezeAtUs, clip.label,
        )
        return replaceClip(proj, c).touch()
    }

    /** Extrae el audio de un video a una pista de audio y silencia el video. */
    fun extractAudio(p: Project, clipId: String): Pair<Project, String> {
        val (_, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        if (clip.kind != ClipKind.VIDEO || clip.source == null) throw EditException("Solo se puede extraer audio de un video")
        val audioClip = Clip(
            id = Ids.new("aud"), kind = ClipKind.AUDIO, startUs = clip.startUs, durationUs = clip.durationUs,
            source = clip.source, speed = clip.speed, reversed = clip.reversed, reversedMediaId = clip.reversedMediaId,
            audio = clip.audio.copy(muted = false, role = AudioRole.VOICE), label = "Audio extraído",
        )
        var proj = replaceClip(p, clip.copy(audio = clip.audio.copy(muted = true)))
        val (pp, _) = placeOnFreeTrack(proj, audioClip, role = AudioRole.VOICE)
        proj = pp
        return proj.touch() to audioClip.id
    }

    // ---------------------------------------------------------------- propiedades en lote

    fun updateClip(p: Project, clipId: String, f: (Clip) -> Clip): Project {
        val (_, clip) = p.findClip(clipId) ?: throw EditException("Clip no encontrado")
        return replaceClip(p, f(clip)).touch()
    }

    /** Aplica la misma modificación visual a varios clips (p. ej. color o filtro en lote). */
    fun updateVisualBatch(p: Project, clipIds: Collection<String>, f: (VisualProps) -> VisualProps): Project =
        clipIds.fold(p) { acc, id -> acc.findClip(id)?.let { (_, c) -> replaceClip(acc, c.copy(visual = f(c.visual))) } ?: acc }.touch()

    fun setTrackFlags(p: Project, trackId: String, muted: Boolean? = null, hidden: Boolean? = null, locked: Boolean? = null, volume: Float? = null): Project {
        val t = p.track(trackId) ?: return p
        return replaceTrack(p, t.copy(muted = muted ?: t.muted, hidden = hidden ?: t.hidden, locked = locked ?: t.locked, volume = volume ?: t.volume)).touch()
    }

    /** Cambia el orden de apilado de una pista visual (superposiciones). */
    fun moveTrack(p: Project, trackId: String, newIndex: Int): Project {
        val list = p.tracks.toMutableList()
        val i = list.indexOfFirst { it.id == trackId }
        if (i < 0 || list[i].type == TrackType.MAIN) return p
        val t = list.removeAt(i)
        list.add(newIndex.coerceIn(0, list.size), t)
        return p.copy(tracks = list).touch()
    }

    fun removeEmptyTracks(p: Project): Project =
        p.copy(tracks = p.tracks.filter { it.type == TrackType.MAIN || it.clips.isNotEmpty() })

    fun setTransition(p: Project, clipId: String, transition: com.zairvek.zaircut.core.model.TransitionSpec?): Project {
        val main = p.mainTrack
        val idx = main.clips.indexOfFirst { it.id == clipId }
        if (idx <= 0) throw EditException("La transición se coloca entre dos clips de la pista principal")
        val prev = main.clips[idx - 1]
        val cur = main.clips[idx]
        val maxDur = min(prev.durationUs, cur.durationUs) / 2
        val t = transition?.copy(durationUs = transition.durationUs.coerceIn(100_000, max(100_000, maxDur)))
        return replaceClip(p, cur.copy(transitionIn = t)).touch()
    }

    /**
     * Proyecto que contiene solo el rango [fromUs, toUs) del original, desplazado a 0.
     * Se usa para exportar un fotograma, un GIF o una selección.
     */
    fun slice(p: Project, fromUs: Long, toUs: Long): Project {
        val a = fromUs.coerceIn(0, p.durationUs)
        val b = toUs.coerceIn(a + 1, maxOf(a + 1, p.durationUs))
        var proj = p
        // cortar en los extremos
        for (cut in listOf(a, b)) {
            for (t in proj.tracks) for (c in t.clips) {
                if (cut - c.startUs >= MIN_CLIP_US / 4 && c.endUs - cut >= MIN_CLIP_US / 4) {
                    proj = runCatching { split(proj, c.id, cut).first }.getOrDefault(proj)
                }
            }
        }
        val keep = { c: Clip -> c.startUs < b && c.endUs > a && (c.startUs >= a - 1000) }
        val tracks = proj.tracks.map { t ->
            val kept = t.clips.filter(keep)
            if (t.type == TrackType.MAIN) relayoutMain(t.copy(clips = kept.mapIndexed { i, c -> if (i == 0) c.copy(transitionIn = null) else c }))
            else t.copy(clips = kept.map { it.copy(startUs = (it.startUs - a).coerceAtLeast(0)) })
        }
        val main = tracks.first { it.type == TrackType.MAIN }
        val len = b - a
        // recortar lo que sobresalga del rango en la pista principal
        val fixedMain = main.copy(clips = main.clips.filter { it.startUs < len })
        return proj.copy(
            tracks = tracks.map { if (it.type == TrackType.MAIN) fixedMain else it.copy(clips = it.clips.filter { c -> c.startUs < len }.map { c -> if (c.endUs > len) c.copy(durationUs = maxOf(1L, len - c.startUs)) else c }) },
            markers = proj.markers.filter { it.timeUs in a until b }.map { it.copy(timeUs = it.timeUs - a) },
            progressBar = null,
        )
    }

    /** Palabras de subtítulo para un texto sin tiempos: reparto proporcional al número de letras. */
    fun distributeWords(text: String, durationUs: Long): List<WordTiming> {
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val weights = words.map { it.length + 1 }
        val total = weights.sum().toDouble()
        var t = 0L
        return words.mapIndexed { i, w ->
            val d = (durationUs * weights[i] / total).toLong()
            val wt = WordTiming(w, t, if (i == words.lastIndex) durationUs else t + d)
            t += d
            wt
        }
    }
}
