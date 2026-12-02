package com.zairvek.zaircut.core.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

fun dbToGain(db: Float): Float = 10f.pow(db / 20f)
fun gainToDb(g: Float): Float = if (g <= 1e-9f) -180f else 20f * log10(g)

/** Filtro biquad (fórmulas de RBJ), un estado por canal. */
class Biquad(private val channels: Int) {
    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0; private var a1 = 0.0; private var a2 = 0.0
    private val z1 = DoubleArray(channels)
    private val z2 = DoubleArray(channels)

    enum class Type { LOWPASS, HIGHPASS, BANDPASS, PEAK, LOWSHELF, HIGHSHELF }

    fun set(type: Type, sampleRate: Int, freq: Double, q: Double = 0.707, gainDb: Double = 0.0): Biquad {
        val f = freq.coerceIn(10.0, sampleRate * 0.49)
        val a = 10.0.pow(gainDb / 40.0)
        val w0 = 2 * PI * f / sampleRate
        val cw = cos(w0)
        val sw = sin(w0)
        val alpha = sw / (2 * q)
        var nb0: Double; var nb1: Double; var nb2: Double; val na0: Double; var na1: Double; var na2: Double
        when (type) {
            Type.LOWPASS -> { nb0 = (1 - cw) / 2; nb1 = 1 - cw; nb2 = (1 - cw) / 2; na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha }
            Type.HIGHPASS -> { nb0 = (1 + cw) / 2; nb1 = -(1 + cw); nb2 = (1 + cw) / 2; na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha }
            Type.BANDPASS -> { nb0 = alpha; nb1 = 0.0; nb2 = -alpha; na0 = 1 + alpha; na1 = -2 * cw; na2 = 1 - alpha }
            Type.PEAK -> { nb0 = 1 + alpha * a; nb1 = -2 * cw; nb2 = 1 - alpha * a; na0 = 1 + alpha / a; na1 = -2 * cw; na2 = 1 - alpha / a }
            Type.LOWSHELF -> {
                val sq = 2 * sqrt(a) * alpha
                nb0 = a * ((a + 1) - (a - 1) * cw + sq); nb1 = 2 * a * ((a - 1) - (a + 1) * cw); nb2 = a * ((a + 1) - (a - 1) * cw - sq)
                na0 = (a + 1) + (a - 1) * cw + sq; na1 = -2 * ((a - 1) + (a + 1) * cw); na2 = (a + 1) + (a - 1) * cw - sq
            }
            Type.HIGHSHELF -> {
                val sq = 2 * sqrt(a) * alpha
                nb0 = a * ((a + 1) + (a - 1) * cw + sq); nb1 = -2 * a * ((a - 1) + (a + 1) * cw); nb2 = a * ((a + 1) + (a - 1) * cw - sq)
                na0 = (a + 1) - (a - 1) * cw + sq; na1 = 2 * ((a - 1) - (a + 1) * cw); na2 = (a + 1) - (a - 1) * cw - sq
            }
        }
        b0 = nb0 / na0; b1 = nb1 / na0; b2 = nb2 / na0; a1 = na1 / na0; a2 = na2 / na0
        return this
    }

    /** Procesa muestras intercaladas in situ. */
    fun process(buf: FloatArray, frames: Int) {
        for (f in 0 until frames) for (c in 0 until channels) {
            val i = f * channels + c
            val x = buf[i].toDouble()
            val y = b0 * x + z1[c]
            z1[c] = b1 * x - a1 * y + z2[c]
            z2[c] = b2 * x - a2 * y
            buf[i] = y.toFloat()
        }
    }

    fun reset() { z1.fill(0.0); z2.fill(0.0) }
}

/** Ecualizador gráfico de 10 bandas. */
class Equalizer(private val channels: Int, private val sampleRate: Int) {
    companion object {
        val FREQS = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
        val PRESETS: Map<String, List<Float>> = mapOf(
            "flat" to List(10) { 0f },
            "voice" to listOf(-6f, -4f, -2f, 0f, 2f, 4f, 4f, 3f, 1f, 0f),
            "bass" to listOf(6f, 5f, 4f, 2f, 0f, 0f, 0f, 0f, 0f, 0f),
            "treble" to listOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f),
            "podcast" to listOf(-8f, -5f, -2f, 0f, 1f, 3f, 4f, 3f, 0f, -2f),
            "warm" to listOf(3f, 3f, 2f, 1f, 0f, 0f, -1f, -1f, -2f, -2f),
            "bright" to listOf(-2f, -1f, 0f, 0f, 0f, 1f, 2f, 3f, 4f, 4f),
        )
    }

    private val bands = FREQS.map { Biquad(channels) }
    private var active = false

    fun setGains(gainsDb: List<Float>) {
        active = gainsDb.any { abs(it) > 0.01f }
        for (i in bands.indices) {
            val g = gainsDb.getOrElse(i) { 0f }.toDouble()
            when (i) {
                0 -> bands[i].set(Biquad.Type.LOWSHELF, sampleRate, FREQS[i] * 1.5, 0.707, g)
                bands.lastIndex -> bands[i].set(Biquad.Type.HIGHSHELF, sampleRate, FREQS[i] * 0.7, 0.707, g)
                else -> bands[i].set(Biquad.Type.PEAK, sampleRate, FREQS[i], 1.1, g)
            }
        }
    }

    fun process(buf: FloatArray, frames: Int) { if (active) bands.forEach { it.process(buf, frames) } }
    fun reset() = bands.forEach { it.reset() }
}

/** Limitador de picos con seguimiento de envolvente (sin anticipación). */
class Limiter(private val channels: Int, sampleRate: Int, var ceilingDb: Float = -1f, releaseMs: Float = 80f) {
    private val releaseCoef = exp(-1.0 / (sampleRate * releaseMs / 1000.0)).toFloat()
    private var gain = 1f

    fun process(buf: FloatArray, frames: Int) {
        val ceiling = dbToGain(ceilingDb)
        for (f in 0 until frames) {
            var peak = 0f
            for (c in 0 until channels) peak = max(peak, abs(buf[f * channels + c]))
            val target = if (peak * gain > ceiling) ceiling / max(peak, 1e-9f) else 1f
            gain = if (target < gain) target else gain * releaseCoef + target * (1 - releaseCoef)
            for (c in 0 until channels) {
                val i = f * channels + c
                buf[i] = (buf[i] * gain).coerceIn(-ceiling, ceiling)
            }
        }
    }

    fun reset() { gain = 1f }
}

/** Compresor simple con umbral, relación, ataque y liberación. */
class Compressor(private val channels: Int, sampleRate: Int, var thresholdDb: Float = -18f, var ratio: Float = 3f, attackMs: Float = 10f, releaseMs: Float = 120f, var makeupDb: Float = 0f) {
    private val att = exp(-1.0 / (sampleRate * attackMs / 1000.0)).toFloat()
    private val rel = exp(-1.0 / (sampleRate * releaseMs / 1000.0)).toFloat()
    private var env = 0f

    fun process(buf: FloatArray, frames: Int) {
        val makeup = dbToGain(makeupDb)
        for (f in 0 until frames) {
            var peak = 0f
            for (c in 0 until channels) peak = max(peak, abs(buf[f * channels + c]))
            env = if (peak > env) att * env + (1 - att) * peak else rel * env + (1 - rel) * peak
            val levelDb = gainToDb(env)
            val over = levelDb - thresholdDb
            val gr = if (over > 0) -over * (1 - 1 / ratio) else 0f
            val g = dbToGain(gr) * makeup
            for (c in 0 until channels) buf[f * channels + c] *= g
        }
    }
}

/** Medición de sonoridad aproximada a ITU-R BS.1770 (ponderación K + puerta). */
object Loudness {
    /** Sonoridad integrada en LUFS de audio intercalado. */
    fun integratedLufs(samples: FloatArray, channels: Int, sampleRate: Int): Double {
        val frames = samples.size / channels
        if (frames == 0) return -70.0
        val buf = samples.copyOf(frames * channels)
        Biquad(channels).set(Biquad.Type.HIGHSHELF, sampleRate, 1681.0, 0.707, 4.0).process(buf, frames)
        Biquad(channels).set(Biquad.Type.HIGHPASS, sampleRate, 38.0, 0.5).process(buf, frames)
        val block = (sampleRate * 0.4).toInt()
        val hop = (sampleRate * 0.1).toInt()
        val blocks = ArrayList<Double>()
        var start = 0
        while (start + block <= frames) {
            var sum = 0.0
            for (f in start until start + block) for (c in 0 until channels) { val v = buf[f * channels + c].toDouble(); sum += v * v }
            blocks += sum / block
            start += hop
        }
        if (blocks.isEmpty()) {
            var sum = 0.0
            for (v in buf) sum += v.toDouble() * v
            blocks += sum / frames
        }
        fun lufs(ms: Double) = -0.691 + 10 * log10(max(ms, 1e-12))
        val abs = blocks.filter { lufs(it) > -70.0 }
        if (abs.isEmpty()) return -70.0
        val relGate = lufs(abs.average()) - 10.0
        val gated = abs.filter { lufs(it) > relGate }
        return lufs((if (gated.isEmpty()) abs else gated).average())
    }

    fun peak(samples: FloatArray): Float = samples.maxOfOrNull { abs(it) } ?: 0f

    /** Ganancia para llevar el audio a [targetLufs] sin superar [ceilingDb] de pico. */
    fun normalizationGain(samples: FloatArray, channels: Int, sampleRate: Int, targetLufs: Double = -14.0, ceilingDb: Float = -1f): Float {
        val l = integratedLufs(samples, channels, sampleRate)
        if (l <= -69.0) return 1f
        val g = 10.0.pow((targetLufs - l) / 20.0).toFloat()
        val pk = peak(samples)
        val maxG = if (pk > 0) dbToGain(ceilingDb) / pk else g
        return min(g, maxG).coerceIn(0.05f, 20f)
    }
}

/** Envolvente de reducción automática de música mientras hay voz. */
object Ducking {
    /**
     * A partir de los niveles RMS de voz por ventana ([voiceRmsDb], una muestra cada [hopUs])
     * devuelve la ganancia de la música por ventana (0..1) con ataque y liberación.
     */
    fun envelope(voiceRmsDb: FloatArray, hopUs: Long, thresholdDb: Float = -38f, amountDb: Float = -12f, attackUs: Long = 150_000, releaseUs: Long = 400_000, holdUs: Long = 250_000): FloatArray {
        val n = voiceRmsDb.size
        val active = BooleanArray(n) { voiceRmsDb[it] > thresholdDb }
        // mantener activa la voz un poco tras cada palabra para no "bombear"
        val holdFrames = (holdUs / hopUs).toInt()
        val held = BooleanArray(n)
        var last = -1_000_000
        for (i in 0 until n) { if (active[i]) last = i; held[i] = i - last <= holdFrames }
        val duck = dbToGain(amountDb)
        val aStep = if (attackUs <= 0) 1f else hopUs.toFloat() / attackUs
        val rStep = if (releaseUs <= 0) 1f else hopUs.toFloat() / releaseUs
        val out = FloatArray(n)
        var g = 1f
        for (i in 0 until n) {
            val target = if (held[i]) duck else 1f
            g = if (target < g) max(target, g - aStep * (1 - duck)) else min(target, g + rStep * (1 - duck))
            out[i] = g
        }
        return out
    }

    /** RMS en dB por ventanas de [hopFrames] muestras (mono mezclado). */
    fun rmsDb(samples: FloatArray, channels: Int, hopFrames: Int): FloatArray {
        val frames = samples.size / channels
        val n = (frames + hopFrames - 1) / hopFrames
        return FloatArray(n) { w ->
            var sum = 0.0
            var cnt = 0
            val s = w * hopFrames
            val e = min(frames, s + hopFrames)
            for (f in s until e) { var m = 0f; for (c in 0 until channels) m += samples[f * channels + c]; m /= channels; sum += m * m; cnt++ }
            gainToDb(sqrt(sum / max(1, cnt)).toFloat())
        }
    }
}

/** Ganancia de un clip en un instante: volumen, fundidos y keyframes de volumen. */
object GainEnvelope {
    fun gainAt(localUs: Long, durationUs: Long, volume: Float, fadeInUs: Long, fadeOutUs: Long, keyframeVolume: Float? = null): Float {
        var g = keyframeVolume ?: volume
        if (fadeInUs > 0 && localUs < fadeInUs) g *= (localUs.toFloat() / fadeInUs).coerceIn(0f, 1f).let { it * it }
        if (fadeOutUs > 0 && localUs > durationUs - fadeOutUs) g *= ((durationUs - localUs).toFloat() / fadeOutUs).coerceIn(0f, 1f).let { it * it }
        return g
    }
}

/** Efectos de voz que no dependen del tono (el cambio de tono lo hace el motor con Sonic). */
class VoiceFx(private val channels: Int, private val sampleRate: Int, val kind: Kind) {
    enum class Kind { NONE, ROBOT, ECHO, REVERB, TELEPHONE, RADIO, UNDERWATER, CHORUS }

    private val delayLen = (sampleRate * 1.2).toInt()
    private val delay = Array(channels) { FloatArray(delayLen) }
    private var pos = 0
    private var phase = 0.0
    private val bp1 = Biquad(channels)
    private val bp2 = Biquad(channels)
    private val combs = Array(channels) { c -> intArrayOf(1116, 1188, 1277, 1356).map { (it + c * 23) * sampleRate / 44100 }.map { FloatArray(it) } }
    private val combPos = Array(channels) { IntArray(4) }
    private val combStore = Array(channels) { FloatArray(4) }
    private val aps = Array(channels) { c -> intArrayOf(556, 441).map { (it + c * 23) * sampleRate / 44100 }.map { FloatArray(it) } }
    private val apPos = Array(channels) { IntArray(2) }

    init {
        when (kind) {
            Kind.TELEPHONE -> { bp1.set(Biquad.Type.HIGHPASS, sampleRate, 400.0, 0.8); bp2.set(Biquad.Type.LOWPASS, sampleRate, 3200.0, 0.8) }
            Kind.RADIO -> { bp1.set(Biquad.Type.HIGHPASS, sampleRate, 600.0, 0.9); bp2.set(Biquad.Type.LOWPASS, sampleRate, 4500.0, 0.9) }
            Kind.UNDERWATER -> { bp1.set(Biquad.Type.LOWPASS, sampleRate, 600.0, 0.9); bp2.set(Biquad.Type.LOWPASS, sampleRate, 900.0, 0.7) }
            else -> {}
        }
    }

    fun process(buf: FloatArray, frames: Int) {
        when (kind) {
            Kind.NONE -> return
            Kind.TELEPHONE -> { bp1.process(buf, frames); bp2.process(buf, frames); for (i in 0 until frames * channels) buf[i] = (buf[i] * 1.6f).coerceIn(-0.9f, 0.9f) }
            Kind.RADIO -> { bp1.process(buf, frames); bp2.process(buf, frames); for (i in 0 until frames * channels) buf[i] = (tanh(buf[i] * 2.5) * 0.6).toFloat() }
            Kind.UNDERWATER -> { bp1.process(buf, frames); bp2.process(buf, frames); modDelay(buf, frames, 0.012, 0.004, 0.7, 0.5) }
            Kind.CHORUS -> modDelay(buf, frames, 0.02, 0.006, 1.2, 0.45)
            Kind.ROBOT -> {
                val inc = 2 * PI * 50 / sampleRate
                for (f in 0 until frames) {
                    val m = sin(phase).toFloat(); phase += inc
                    for (c in 0 until channels) { val i = f * channels + c; buf[i] = buf[i] * (0.35f + 0.65f * m) }
                }
                if (phase > 2 * PI * 1000) phase %= 2 * PI
                echo(buf, frames, 0.012, 0.45, 0.6f)
            }
            Kind.ECHO -> echo(buf, frames, 0.32, 0.45, 0.5f)
            Kind.REVERB -> reverb(buf, frames, 0.84f, 0.35f)
        }
    }

    private fun echo(buf: FloatArray, frames: Int, delaySec: Double, feedback: Double, mix: Float) {
        val d = (delaySec * sampleRate).toInt().coerceIn(1, delayLen - 1)
        for (f in 0 until frames) {
            for (c in 0 until channels) {
                val i = f * channels + c
                val rd = (pos - d + delayLen) % delayLen
                val delayed = delay[c][rd]
                delay[c][pos] = (buf[i] + delayed * feedback).toFloat()
                buf[i] = buf[i] + delayed * mix
            }
            pos = (pos + 1) % delayLen
        }
    }

    private fun modDelay(buf: FloatArray, frames: Int, baseSec: Double, depthSec: Double, rateHz: Double, mix: Double) {
        val inc = 2 * PI * rateHz / sampleRate
        for (f in 0 until frames) {
            val d = (baseSec + depthSec * sin(phase)) * sampleRate
            phase += inc
            for (c in 0 until channels) {
                val i = f * channels + c
                delay[c][pos] = buf[i]
                val rp = pos - d
                val i0 = Math.floorMod(rp.toInt(), delayLen)
                val i1 = (i0 + 1) % delayLen
                val frac = rp - kotlin.math.floor(rp)
                val v = delay[c][i0] * (1 - frac) + delay[c][i1] * frac
                buf[i] = (buf[i] * (1 - mix * 0.5) + v * mix).toFloat()
            }
            pos = (pos + 1) % delayLen
        }
        if (phase > 2 * PI * 1000) phase %= 2 * PI
    }

    private fun reverb(buf: FloatArray, frames: Int, roomSize: Float, wet: Float) {
        val damp = 0.3f
        for (f in 0 until frames) for (c in 0 until channels) {
            val i = f * channels + c
            val input = buf[i] * 0.3f
            var out = 0f
            for (k in 0 until 4) {
                val line = combs[c][k]
                val p = combPos[c][k]
                val y = line[p]
                combStore[c][k] = y * (1 - damp) + combStore[c][k] * damp
                line[p] = input + combStore[c][k] * roomSize
                combPos[c][k] = (p + 1) % line.size
                out += y
            }
            for (k in 0 until 2) {
                val line = aps[c][k]
                val p = apPos[c][k]
                val bufOut = line[p]
                val y = -out + bufOut
                line[p] = out + bufOut * 0.5f
                apPos[c][k] = (p + 1) % line.size
                out = y
            }
            buf[i] = buf[i] * (1 - wet * 0.5f) + out * wet
        }
    }
}

/** Fórmulas de tono para el cambio de voz. */
object Pitch {
    fun semitonesToRatio(st: Float): Float = 2f.pow(st / 12f)
}
