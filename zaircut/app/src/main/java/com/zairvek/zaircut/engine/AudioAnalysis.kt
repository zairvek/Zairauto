package com.zairvek.zaircut.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint


import com.zairvek.zaircut.core.audio.Ducking
import com.zairvek.zaircut.core.audio.Loudness
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.BrushStroke
import com.zairvek.zaircut.core.model.Clip

import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.ProjectJson
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.engine.audio.GainCurve
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

/** Máscara dibujada a mano (trazos en coordenadas 0..1) a un bitmap blanco/negro. */
object BrushMask {
    fun render(strokes: List<BrushStroke>, w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.BLACK)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        for (s in strokes) {
            p.color = if (s.erase) Color.BLACK else Color.WHITE
            p.strokeWidth = s.radius * 2 * w
            val pts = s.points
            if (pts.size < 2) continue
            if (pts.size == 2) { p.style = Paint.Style.FILL; c.drawCircle(pts[0] * w, pts[1] * h, s.radius * w, p); p.style = Paint.Style.STROKE; continue }
            val path = android.graphics.Path()
            path.moveTo(pts[0] * w, pts[1] * h)
            var i = 2
            while (i + 1 < pts.size) { path.lineTo(pts[i] * w, pts[i + 1] * h); i += 2 }
            c.drawPath(path, p)
        }
        return b
    }
}

/** Ganancias de normalización calculadas (derived/loudness.json). */
object LoudnessCache {
    private val ser = MapSerializer(String.serializer(), Float.serializer())
    fun key(c: Clip) = "${c.source?.mediaId}|${c.source?.inUs}|${c.source?.outUs}"
    fun file(files: ProjectFiles) = File(files.derived, "loudness.json")
    fun load(files: ProjectFiles): Map<String, Float> = runCatching { ProjectJson.json.decodeFromString(ser, file(files).readText()) }.getOrDefault(emptyMap())

    /** Calcula las ganancias que falten (decodifica audio; usar fuera del hilo principal). */
    fun computeMissing(context: Context, p: Project, resolver: MediaResolver, progress: (Float) -> Unit = {}) {
        val cur = load(resolver.files).toMutableMap()
        val todo = p.tracks.flatMap { it.clips }.filter { it.audio.normalize && it.source != null && key(it) !in cur }
        todo.forEachIndexed { i, c ->
            val src = c.source!!
            val a = p.asset(src.mediaId) ?: return@forEachIndexed
            runCatching {
                val pcm = AudioDecoder.decode(context, resolver.uriFor(a), src.inUs, src.outUs, targetRate = 22050)
                cur[key(c)] = Loudness.normalizationGain(pcm.samples, pcm.channels, pcm.sampleRate, -14.0)
            }
            progress((i + 1f) / todo.size)
        }
        file(resolver.files).writeText(ProjectJson.json.encodeToString(ser, cur))
    }
}

/**
 * Actividad de voz para reducir la música mientras alguien habla. Se calcula el RMS de cada
 * recurso de voz cada 50 ms (caché en derived/vad_<id>.bin) y se proyecta a la línea de tiempo.
 */
class VoiceActivity(private val context: Context, private val resolver: MediaResolver) {
    private val hopUs = 50_000L
    private val cache = HashMap<String, FloatArray>()

    private fun rmsFor(mediaId: String, p: Project): FloatArray? {
        cache[mediaId]?.let { return it }
        val f = File(resolver.files.derived, "vad_$mediaId.bin")
        if (f.exists()) runCatching {
            DataInputStream(f.inputStream().buffered()).use { i -> val n = i.readInt(); FloatArray(n) { i.readFloat() } }
        }.getOrNull()?.let { cache[mediaId] = it; return it }
        val a = p.asset(mediaId) ?: return null
        val pcm = runCatching { AudioDecoder.decode(context, resolver.uriFor(a), targetRate = 16000, mono = true) }.getOrNull() ?: return null
        val rms = Ducking.rmsDb(pcm.samples, 1, (16000 * hopUs / 1_000_000L).toInt())
        DataOutputStream(f.outputStream().buffered()).use { o -> o.writeInt(rms.size); rms.forEach { o.writeFloat(it) } }
        cache[mediaId] = rms
        return rms
    }

    /** Clips de voz: pistas con papel VOZ, audio de video y grabaciones de voz en off. */
    fun voiceClips(p: Project): List<Clip> = p.tracks.flatMap { t ->
        t.clips.filter { c ->
            val role = if (c.audio.role != AudioRole.AUTO) c.audio.role else if (t.audioRole != AudioRole.AUTO) t.audioRole else if (t.type == TrackType.AUDIO) AudioRole.MUSIC else AudioRole.VOICE
            role == AudioRole.VOICE && c.hasMediaAudio && !c.audio.muted && !t.muted && c.source != null
        }
    }

    /** Calcula (si falta) y devuelve la curva de ganancia para la música. */
    fun curve(p: Project): GainCurve? {
        val voices = voiceClips(p)
        if (voices.isEmpty()) return null
        val dur = p.durationUs
        val n = (dur / hopUs + 1).toInt()
        val level = FloatArray(n) { -90f }
        for (c in voices) {
            val src = c.source!!
            val rms = rmsFor(src.mediaId, p) ?: continue
            val len = src.lengthUs
            var t = c.startUs
            while (t < c.endUs) {
                val local = t - c.startUs
                val srcOff = SpeedMath.outputToSourceUs(local, len, c.speed)
                val srcUs = if (c.reversed) src.outUs - srcOff else src.inUs + srcOff
                val v = rms.getOrElse((srcUs / hopUs).toInt()) { -90f }
                val idx = (t / hopUs).toInt()
                if (idx in 0 until n) level[idx] = maxOf(level[idx], v)
                t += hopUs
            }
        }
        val d = p.ducking
        val env = Ducking.envelope(level, hopUs, amountDb = d.amountDb, attackUs = d.attackUs, releaseUs = d.releaseUs)
        return GainCurve { tl -> env.getOrElse((tl / hopUs).toInt().coerceIn(0, env.size - 1)) { 1f } }
    }

}

