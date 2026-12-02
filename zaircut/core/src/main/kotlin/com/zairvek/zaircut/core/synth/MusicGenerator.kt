package com.zairvek.zaircut.core.synth

import com.zairvek.zaircut.core.audio.Biquad
import com.zairvek.zaircut.core.audio.Limiter
import com.zairvek.zaircut.core.audio.Pcm
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Generador procedural de música (local, sin red, sin IA). Produce pistas instrumentales
 * propias —libres de derechos al generarse en el dispositivo— a partir de ambiente, tempo,
 * duración y semilla. Cada variante usa otra semilla. Se ofrece como alternativa local a
 * la generación con IA, y así se indica en la interfaz.
 */
object MusicGenerator {
    enum class Mood(val es: String, val en: String) {
        HAPPY("Alegre", "Happy"), CHILL("Relajado", "Chill"), EPIC("Épico", "Epic"), SAD("Melancólico", "Sad"),
        ENERGETIC("Enérgico", "Energetic"), ROMANTIC("Romántico", "Romantic"), SUSPENSE("Suspenso", "Suspense"),
        CORPORATE("Corporativo", "Corporate"), GAMING("Gaming", "Gaming"), TRAVEL("Viajes", "Travel"),
    }

    data class Request(
        val mood: Mood,
        val durationSec: Float,
        val bpm: Int = 0,
        val seed: Long = 1,
        val sampleRate: Int = 44100,
        val intensity: Float = 0.7f,
    )

    data class Result(val pcm: Pcm, val bpm: Int, val beatTimesUs: List<Long>, val title: String)

    private data class Style(val bpm: IntRange, val scale: IntArray, val progression: List<Int>, val drums: Int, val brightness: Double, val swing: Double)

    private val MAJOR = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 10)
    private val DORIAN = intArrayOf(0, 2, 3, 5, 7, 9, 10)
    private val HARM_MINOR = intArrayOf(0, 2, 3, 5, 7, 8, 11)

    private fun style(m: Mood): Style = when (m) {
        Mood.HAPPY -> Style(108..126, MAJOR, listOf(0, 4, 5, 3), 2, 0.8, 0.0)
        Mood.CHILL -> Style(78..92, DORIAN, listOf(0, 3, 5, 4), 1, 0.4, 0.12)
        Mood.EPIC -> Style(86..100, MINOR, listOf(0, 5, 2, 6), 3, 0.6, 0.0)
        Mood.SAD -> Style(66..80, MINOR, listOf(0, 5, 3, 4), 0, 0.3, 0.0)
        Mood.ENERGETIC -> Style(124..140, MINOR, listOf(0, 5, 6, 4), 3, 0.9, 0.0)
        Mood.ROMANTIC -> Style(70..84, MAJOR, listOf(0, 5, 3, 4), 0, 0.4, 0.08)
        Mood.SUSPENSE -> Style(90..104, HARM_MINOR, listOf(0, 0, 5, 4), 1, 0.3, 0.0)
        Mood.CORPORATE -> Style(100..116, MAJOR, listOf(0, 4, 5, 3), 2, 0.7, 0.0)
        Mood.GAMING -> Style(128..150, MINOR, listOf(0, 6, 5, 4), 3, 1.0, 0.0)
        Mood.TRAVEL -> Style(96..112, MAJOR, listOf(0, 3, 0, 4), 2, 0.7, 0.05)
    }

    fun generate(req: Request, progress: ((Float) -> Unit)? = null, cancelled: () -> Boolean = { false }): Result {
        val rnd = Random(req.seed * 7919 + req.mood.ordinal)
        val st = style(req.mood)
        val bpm = if (req.bpm > 0) req.bpm else st.bpm.first + rnd.nextInt(st.bpm.last - st.bpm.first + 1)
        val sr = req.sampleRate
        val frames = (req.durationSec * sr).toInt().coerceAtLeast(sr)
        val out = FloatArray(frames * 2)
        val beatSec = 60.0 / bpm
        val rootMidi = 45 + rnd.nextInt(7) // A2..D#3
        val prog = st.progression.shuffledIf(rnd, req.seed > 1)
        val beats = (frames / (beatSec * sr)).toInt() + 1
        val beatTimes = ArrayList<Long>()
        val melodyPattern = IntArray(16) { if (rnd.nextFloat() < 0.55f) rnd.nextInt(5) else -1 }
        val arpPattern = intArrayOf(0, 2, 1, 2, 0, 2, 1, 3).let { p -> if (rnd.nextBoolean()) p.reversedArray() else p }
        val fadeOutFrames = (sr * 1.5).toInt().coerceAtMost(frames / 3)

        for (b in 0 until beats) {
            if (b % 8 == 0) { if (cancelled()) throw InterruptedException(); progress?.invoke(b.toFloat() / beats) }
            val t0 = b * beatSec
            beatTimes += (t0 * 1_000_000).toLong()
            val bar = b / 4
            val chordDegree = prog[bar % prog.size]
            val chordRoot = rootMidi + degreeToSemis(st.scale, chordDegree)
            val section = (bar / 4) % 4 // intro, A, B, A
            val energy = when (section) { 0 -> 0.6; 1 -> 0.85; 2 -> 1.0; else -> 0.9 } * req.intensity

            // pad (acorde) al inicio de cada compás
            if (b % 4 == 0) {
                val notes = intArrayOf(0, 2, 4).map { chordRoot + 12 + degreeToSemis(st.scale, chordDegree + it) - degreeToSemis(st.scale, chordDegree) }
                for (n in notes) addTone(out, sr, t0, beatSec * 4, midiToHz(n), 0.07 * energy, Wave.PAD, attack = 0.25, release = 0.6)
            }
            // bajo
            if (st.drums > 0 || b % 2 == 0) addTone(out, sr, t0, beatSec * 0.9, midiToHz(chordRoot - 12), 0.22 * energy, Wave.BASS, attack = 0.01, release = 0.15)
            // arpegio / melodía
            val stepsPerBeat = if (bpm < 90) 2 else 2
            for (s in 0 until stepsPerBeat) {
                val step = (b * stepsPerBeat + s) % 16
                val swing = if (s % 2 == 1) st.swing * beatSec else 0.0
                val ts = t0 + s * beatSec / stepsPerBeat + swing
                if (section >= 1) {
                    val deg = melodyPattern[step]
                    if (deg >= 0) addTone(out, sr, ts, beatSec / stepsPerBeat * 0.9, midiToHz(chordRoot + 24 + degreeToSemis(st.scale, chordDegree + deg) - degreeToSemis(st.scale, chordDegree)), 0.06 * energy * (0.5 + st.brightness), Wave.PLUCK, attack = 0.005, release = 0.2)
                } else {
                    val deg = arpPattern[step % arpPattern.size]
                    addTone(out, sr, ts, beatSec / stepsPerBeat * 0.8, midiToHz(chordRoot + 12 + degreeToSemis(st.scale, chordDegree + deg) - degreeToSemis(st.scale, chordDegree)), 0.05 * energy, Wave.PLUCK, attack = 0.005, release = 0.2)
                }
            }
            // batería
            if (st.drums >= 1 && section >= 1 || st.drums >= 2) {
                if (b % 2 == 0 || st.drums >= 3) addKick(out, sr, t0, 0.5 * energy)
                if (b % 2 == 1 && st.drums >= 2) addSnare(out, sr, t0, 0.22 * energy, rnd)
                for (h in 0 until 2) addHat(out, sr, t0 + h * beatSec / 2, 0.05 * energy * (if (h == 1) 1.0 else 0.6), rnd)
            } else if (st.drums == 1 && b % 4 == 0) {
                addKick(out, sr, t0, 0.25 * energy)
            }
        }
        // tono general y limitador
        val lp = Biquad(2).set(Biquad.Type.LOWPASS, sr, 4000.0 + 8000.0 * st.brightness, 0.7)
        lp.process(out, frames)
        for (f in 0 until frames) {
            val fadeIn = (f / (sr * 0.05)).coerceAtMost(1.0)
            val fadeOut = if (f > frames - fadeOutFrames) (frames - f).toDouble() / fadeOutFrames else 1.0
            val g = (fadeIn * fadeOut).toFloat()
            out[2 * f] *= g; out[2 * f + 1] *= g
        }
        Limiter(2, sr, -1f).process(out, frames)
        progress?.invoke(1f)
        val title = "${req.mood.es} ${bpm} BPM #${req.seed}"
        return Result(Pcm(out, 2, sr), bpm, beatTimes.filter { it < frames * 1_000_000L / sr }, title)
    }

    private fun List<Int>.shuffledIf(rnd: Random, doIt: Boolean) = if (doIt && rnd.nextBoolean()) (listOf(this[0]) + drop(1).shuffled(rnd)) else this

    private fun degreeToSemis(scale: IntArray, degree: Int): Int {
        val oct = floor(degree.toDouble() / scale.size).toInt()
        val idx = Math.floorMod(degree, scale.size)
        return scale[idx] + 12 * oct
    }

    fun midiToHz(m: Int): Double = 440.0 * 2.0.pow((m - 69) / 12.0)

    private enum class Wave { PAD, BASS, PLUCK }

    private fun addTone(out: FloatArray, sr: Int, startSec: Double, durSec: Double, hz: Double, amp: Double, wave: Wave, attack: Double, release: Double) {
        val start = (startSec * sr).toInt()
        val len = ((durSec + release) * sr).toInt()
        val frames = out.size / 2
        val pan = when (wave) { Wave.PAD -> 0.0; Wave.BASS -> 0.0; Wave.PLUCK -> 0.25 }
        for (i in 0 until len) {
            val f = start + i
            if (f >= frames) break
            val t = i.toDouble() / sr
            val env = when {
                t < attack -> t / attack
                t < durSec -> if (wave == Wave.PLUCK) exp(-(t - attack) * 6) else 1.0
                else -> (if (wave == Wave.PLUCK) exp(-(durSec - attack) * 6) else 1.0) * exp(-(t - durSec) / (release / 4))
            }
            val ph = 2 * PI * hz * t
            val s = when (wave) {
                Wave.PAD -> 0.6 * sin(ph) + 0.25 * sin(2 * ph + 0.3) + 0.15 * sin(ph * 1.005)
                Wave.BASS -> 0.8 * sin(ph) + 0.2 * sin(2 * ph)
                Wave.PLUCK -> 0.7 * sin(ph) + 0.2 * sin(3 * ph) * exp(-t * 10) + 0.1 * sin(2 * ph)
            } * env * amp
            out[2 * f] += (s * (1 - pan)).toFloat()
            out[2 * f + 1] += (s * (1 + pan) * 0.95).toFloat()
        }
    }

    private fun addKick(out: FloatArray, sr: Int, t0: Double, amp: Double) {
        val start = (t0 * sr).toInt(); val len = (0.35 * sr).toInt(); val frames = out.size / 2
        var phase = 0.0
        for (i in 0 until len) {
            val f = start + i; if (f >= frames) break
            val t = i.toDouble() / sr
            val freq = 45 + 110 * exp(-t * 30)
            phase += 2 * PI * freq / sr
            val s = sin(phase) * exp(-t * 9) * amp
            out[2 * f] += s.toFloat(); out[2 * f + 1] += s.toFloat()
        }
    }

    private fun addSnare(out: FloatArray, sr: Int, t0: Double, amp: Double, rnd: Random) {
        val start = (t0 * sr).toInt(); val len = (0.2 * sr).toInt(); val frames = out.size / 2
        for (i in 0 until len) {
            val f = start + i; if (f >= frames) break
            val t = i.toDouble() / sr
            val s = ((rnd.nextDouble() * 2 - 1) * 0.7 + 0.3 * sin(2 * PI * 190 * t)) * exp(-t * 22) * amp
            out[2 * f] += s.toFloat(); out[2 * f + 1] += s.toFloat()
        }
    }

    private fun addHat(out: FloatArray, sr: Int, t0: Double, amp: Double, rnd: Random) {
        val start = (t0 * sr).toInt(); val len = (0.05 * sr).toInt(); val frames = out.size / 2
        var prev = 0.0
        for (i in 0 until len) {
            val f = start + i; if (f >= frames) break
            val t = i.toDouble() / sr
            val n = rnd.nextDouble() * 2 - 1
            val hp = n - prev; prev = n
            val s = hp * exp(-t * 80) * amp
            out[2 * f] += (s * 0.8).toFloat(); out[2 * f + 1] += s.toFloat()
        }
    }
}
