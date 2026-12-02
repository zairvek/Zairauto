package com.zairvek.zaircut.core.autocut

import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.FilterRef
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.KeyframeSet
import com.zairvek.zaircut.core.model.Marker
import com.zairvek.zaircut.core.model.MarkerKind
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.SourceRange
import com.zairvek.zaircut.core.model.Track
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.TransitionSpec
import com.zairvek.zaircut.core.model.VisualProps
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * AI Auto Cut / Reel Maker (local). La app analiza cada medio (cambios de plano, nitidez,
 * movimiento, rostros, energía de audio) y este planificador elige los mejores tramos,
 * los ordena, los ajusta al ritmo de la música y propone transiciones, filtro y textos.
 * El resultado es un storyboard revisable que se convierte en un proyecto editable.
 */
object AutoCut {
    enum class Focus { BALANCED, PEOPLE, ACTION, SCENERY, SPEECH }
    enum class Mood(val transitions: List<String>, val filter: String?, val musicMood: String) {
        EPIC(listOf("zoom_in", "flash", "whip"), "cin_teal_orange", "EPIC"),
        SPORT(listOf("whip", "glitch", "zoom_in"), "viv_pop", "ENERGETIC"),
        VLOG(listOf("slide_left", "dissolve", "zoom_in"), "nat_fresh", "HAPPY"),
        GAMING(listOf("glitch", "rgb_split", "flash"), "viv_neon", "GAMING"),
        CALM(listOf("dissolve", "fade_white", "blur"), "por_glow", "CHILL"),
        TRAVEL(listOf("slide_left", "whip", "dissolve"), "cin_golden", "TRAVEL"),
    }

    /** Análisis por ventana de un medio (lo calcula la app). */
    data class SegmentScore(
        val startUs: Long,
        val endUs: Long,
        val sharpness: Float = 0.5f,
        val motion: Float = 0.5f,
        val faces: Float = 0f,
        val audioEnergy: Float = 0f,
        val speech: Float = 0f,
        /** Cambio de plano al inicio de la ventana. */
        val shotChange: Boolean = false,
    )

    data class MediaAnalysis(val asset: MediaAsset, val segments: List<SegmentScore>)

    data class Options(
        val targetDurationUs: Long = 30_000_000,
        val aspectW: Int = 9,
        val aspectH: Int = 16,
        val mood: Mood = Mood.VLOG,
        val focus: Focus = Focus.BALANCED,
        val beatsUs: List<Long> = emptyList(),
        val withTransitions: Boolean = true,
        val withFilter: Boolean = true,
        val minShotUs: Long = 900_000,
        val maxShotUs: Long = 4_000_000,
        val photoUs: Long = 2_000_000,
    )

    data class Shot(
        val asset: MediaAsset,
        val sourceInUs: Long,
        val sourceOutUs: Long,
        val score: Float,
        val transition: String?,
        val reason: String,
    ) {
        val durationUs: Long get() = sourceOutUs - sourceInUs
    }

    data class Storyboard(val shots: List<Shot>, val options: Options) {
        val durationUs: Long get() = shots.sumOf { it.durationUs }
    }

    fun score(s: SegmentScore, focus: Focus): Float {
        val w = when (focus) {
            Focus.BALANCED -> floatArrayOf(0.3f, 0.25f, 0.25f, 0.2f, 0f)
            Focus.PEOPLE -> floatArrayOf(0.2f, 0.1f, 0.6f, 0.1f, 0f)
            Focus.ACTION -> floatArrayOf(0.2f, 0.55f, 0.1f, 0.15f, 0f)
            Focus.SCENERY -> floatArrayOf(0.55f, 0.15f, 0f, 0.1f, 0f)
            Focus.SPEECH -> floatArrayOf(0.15f, 0.05f, 0.3f, 0.1f, 0.4f)
        }
        val motionTerm = if (focus == Focus.SCENERY) 1f - abs(s.motion - 0.3f) else s.motion
        return w[0] * s.sharpness + w[1] * motionTerm + w[2] * s.faces + w[3] * s.audioEnergy + w[4] * s.speech
    }

    fun plan(analyses: List<MediaAnalysis>, opt: Options): Storyboard {
        // candidatos: tramos de cada video delimitados por cambios de plano y por la duración máxima
        data class Cand(val asset: MediaAsset, val start: Long, val end: Long, val score: Float, val order: Int)
        val cands = ArrayList<Cand>()
        analyses.forEachIndexed { mi, a ->
            if (a.asset.kind == MediaKind.IMAGE) {
                cands += Cand(a.asset, 0, opt.photoUs, 0.5f + 0.5f * (a.segments.firstOrNull()?.let { score(it, opt.focus) } ?: 0.5f), mi * 1000)
                return@forEachIndexed
            }
            if (a.segments.isEmpty()) {
                val len = min(a.asset.durationUs, opt.maxShotUs)
                val st = max(0L, (a.asset.durationUs - len) / 2)
                cands += Cand(a.asset, st, st + len, 0.4f, mi * 1000)
                return@forEachIndexed
            }
            // agrupar ventanas en planos
            var groupStart = 0
            for (i in 1..a.segments.size) {
                val boundary = i == a.segments.size || a.segments[i].shotChange || (a.segments[i].endUs - a.segments[groupStart].startUs) > opt.maxShotUs
                if (!boundary) continue
                val g = a.segments.subList(groupStart, i)
                // dentro del plano, la mejor subventana contigua de hasta maxShot
                val best = g.maxByOrNull { score(it, opt.focus) }!!
                val center = (best.startUs + best.endUs) / 2
                val len = min(opt.maxShotUs, g.last().endUs - g.first().startUs)
                var s = max(g.first().startUs, center - len / 2)
                var e = min(g.last().endUs, s + len)
                s = max(g.first().startUs, e - len)
                if (e - s >= opt.minShotUs) cands += Cand(a.asset, s, e, g.map { score(it, opt.focus) }.average().toFloat() * 0.5f + score(best, opt.focus) * 0.5f, mi * 1000 + groupStart)
                groupStart = i
            }
        }
        if (cands.isEmpty()) return Storyboard(emptyList(), opt)

        // elegir por puntuación hasta llenar la duración (un mínimo por medio para variedad)
        val chosen = ArrayList<Cand>()
        val byAsset = cands.groupBy { it.asset.id }
        byAsset.values.mapNotNull { list -> list.maxByOrNull { it.score } }.sortedByDescending { it.score }.forEach { c ->
            if (chosen.sumOf { it.end - it.start } < opt.targetDurationUs) chosen += c
        }
        for (c in cands.sortedByDescending { it.score }) {
            if (chosen.sumOf { it.end - it.start } >= opt.targetDurationUs) break
            if (c !in chosen) chosen += c
        }
        // orden cronológico de origen (respeta la narrativa del usuario)
        chosen.sortBy { it.order * 1_000_000_000L + it.start / 1000 }

        // ajustar la duración total y alinear cortes a pulsos
        val total = chosen.sumOf { it.end - it.start }
        val scale = if (total > opt.targetDurationUs) opt.targetDurationUs.toDouble() / total else 1.0
        val shots = ArrayList<Shot>()
        var t = 0L
        val beats = opt.beatsUs.sorted()
        chosen.forEachIndexed { i, c ->
            var len = max(opt.minShotUs, ((c.end - c.start) * scale).toLong())
            if (beats.isNotEmpty()) {
                val wantEnd = t + len
                val nearest = beats.minByOrNull { abs(it - wantEnd) }!!
                if (abs(nearest - wantEnd) < len / 2 && nearest - t >= opt.minShotUs / 2) len = nearest - t
            }
            val maxLen = if (c.asset.kind == MediaKind.IMAGE) len else min(len, c.asset.durationUs - c.start)
            len = max(100_000L, maxLen)
            val transition = if (i > 0 && opt.withTransitions) opt.mood.transitions[i % opt.mood.transitions.size] else null
            shots += Shot(c.asset, c.start, c.start + len, c.score, transition, if (c.asset.kind == MediaKind.IMAGE) "foto" else "plano con puntuación %.2f".format(c.score))
            t += len
        }
        return Storyboard(shots, opt)
    }

    /** Convierte el storyboard (posiblemente editado por el usuario) en un proyecto. */
    fun toProject(sb: Storyboard, name: String, music: MediaAsset? = null, now: Long = System.currentTimeMillis()): Project {
        val opt = sb.options
        var t = 0L
        val clips = sb.shots.map { s ->
            val c = if (s.asset.kind == MediaKind.IMAGE) {
                Clip(Ids.new("clp"), ClipKind.IMAGE, t, s.durationUs, SourceRange(s.asset.id, 0, s.durationUs),
                    visual = VisualProps(keyframes = KeyframeSet(scale = listOf(Keyframe(0, 1f), Keyframe(s.durationUs, 1.08f)))))
            } else {
                Clip(Ids.new("clp"), ClipKind.VIDEO, t, s.durationUs, SourceRange(s.asset.id, s.sourceInUs, s.sourceOutUs))
            }
            t += c.durationUs
            c.copy(
                transitionIn = s.transition?.let { TransitionSpec(it, 400_000) },
                visual = c.visual.copy(filter = if (opt.withFilter) opt.mood.filter?.let { FilterRef(it, 0.7f) } else null),
                audio = c.audio.copy(volume = if (music != null) 0.35f else 1f),
            )
        }
        var p = Project(
            id = Ids.new("prj"), name = name, createdAtMs = now, modifiedAtMs = now,
            canvas = CanvasSettings(opt.aspectW, opt.aspectH),
            media = (sb.shots.map { it.asset } + listOfNotNull(music)).distinctBy { it.id },
            tracks = listOf(Track(Ids.new("trk"), TrackType.MAIN, "Principal", clips)),
            markers = opt.beatsUs.filter { it < t }.map { Marker(Ids.new("mrk"), it, MarkerKind.BEAT) },
        )
        if (music != null) {
            val musicClip = Clip(Ids.new("aud"), ClipKind.AUDIO, 0, min(t, music.durationUs), SourceRange(music.id, 0, min(t, music.durationUs)), label = "Música")
                .let { it.copy(audio = it.audio.copy(fadeOutUs = min(1_500_000L, it.durationUs / 4), role = AudioRole.MUSIC)) }
            p = TimelineOps.placeOnFreeTrack(p, musicClip, role = AudioRole.MUSIC).first
        }
        return p
    }

    /** AI Beats: ajusta los cortes de la pista principal a marcadores de ritmo. */
    fun snapCutsToBeats(p: Project, beatsUs: List<Long>, maxShiftUs: Long = 400_000): Project {
        if (beatsUs.isEmpty()) return p
        var proj = p
        val sorted = beatsUs.sorted()
        // recorrer cortes de izquierda a derecha; cada ajuste desplaza los siguientes
        var i = 0
        while (i < proj.mainTrack.clips.size - 1) {
            val c = proj.mainTrack.clips[i]
            val cut = c.endUs
            val nearest = sorted.minByOrNull { abs(it - cut) }!!
            val shift = nearest - cut
            if (shift != 0L && abs(shift) <= maxShiftUs && c.durationUs + shift >= TimelineOps.MIN_CLIP_US) {
                proj = runCatching { TimelineOps.trimEnd(proj, c.id, nearest, TimelineOps.Sync(ripple = false)) }.getOrDefault(proj)
            }
            i++
        }
        return proj
    }
}
