package com.zairvek.zaircut.core.beat

import com.zairvek.zaircut.core.audio.Biquad
import com.zairvek.zaircut.core.audio.Fft
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Detección de pulsos y picos (local). Basado en flujo espectral + estimación de tempo por
 * autocorrelación + seguimiento de pulsos por programación dinámica (Ellis, 2007).
 */
object BeatDetector {
    enum class Mode { BEAT, DRUM, MELODY, PEAK, DOWNBEAT }

    data class Result(
        val bpm: Float,
        /** Tiempos en µs relativos al inicio del audio analizado. */
        val beatsUs: List<Long>,
        val downbeatsUs: List<Long>,
        val onsetsUs: List<Long>,
        val peaksUs: List<Long>,
        /** Fuerza normalizada de cada pulso (0..1). */
        val beatStrength: List<Float>,
    ) {
        fun markers(mode: Mode): List<Long> = when (mode) {
            Mode.BEAT -> beatsUs
            Mode.DOWNBEAT -> downbeatsUs
            Mode.PEAK -> peaksUs
            Mode.DRUM, Mode.MELODY -> onsetsUs
        }
    }

    private const val HOP = 512
    private const val N_FFT = 2048

    fun analyze(mono: FloatArray, sampleRate: Int, mode: Mode = Mode.BEAT, cancelled: () -> Boolean = { false }): Result {
        val x = when (mode) {
            Mode.DRUM -> mono.copyOf().also { Biquad(1).set(Biquad.Type.LOWPASS, sampleRate, 180.0, 0.8).process(it, it.size) }
            Mode.MELODY -> mono.copyOf().also { Biquad(1).set(Biquad.Type.HIGHPASS, sampleRate, 400.0, 0.7).process(it, it.size) }
            else -> mono
        }
        val env = onsetEnvelope(x, cancelled)
        val fps = sampleRate.toDouble() / HOP
        val usPerFrame = 1_000_000.0 / fps
        if (env.size < 8) return Result(0f, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())

        val period = estimatePeriod(env, fps)
        val bpm = (60.0 * fps / period).toFloat()
        val beats = trackBeats(env, period)
        val onsets = pickPeaks(env, 0.25)
        val maxEnv = env.maxOrNull()?.takeIf { it > 0 } ?: 1.0
        val strength = beats.map { (env.getOrElse(it) { 0.0 } / maxEnv).toFloat() }
        // compases de 4: elegir la fase con más energía
        var bestPhase = 0
        var bestE = -1.0
        for (ph in 0 until 4) {
            val e = beats.indices.filter { it % 4 == ph }.sumOf { env[beats[it]] }
            if (e > bestE) { bestE = e; bestPhase = ph }
        }
        val downbeats = beats.filterIndexed { i, _ -> i % 4 == bestPhase }
        val peaks = pickPeaks(env, 0.6).let { p ->
            // como mucho un pico por cada 2 pulsos para que sirva de punto de corte
            val minGap = (period * 2).toInt()
            val out = ArrayList<Int>()
            for (i in p) if (out.isEmpty() || i - out.last() >= minGap) out += i
            out
        }
        // El flujo espectral alcanza su máximo cuando el ataque está a ~3/4 de la ventana:
        // se compensa ese adelanto para que los marcadores caigan sobre el golpe real.
        val latencyUs = 0.75 * N_FFT * 1_000_000.0 / sampleRate
        fun us(frames: List<Int>) = frames.map { (it * usPerFrame + latencyUs).toLong() }
        return Result(bpm, us(beats), us(downbeats), us(onsets), us(peaks), strength)
    }

    /** Flujo espectral log con rectificación de media onda. */
    fun onsetEnvelope(x: FloatArray, cancelled: () -> Boolean = { false }): DoubleArray {
        val fft = Fft(N_FFT)
        val win = Fft.hann(N_FFT)
        val bins = N_FFT / 2 + 1
        val frames = max(0, (x.size - N_FFT) / HOP + 1)
        val prev = DoubleArray(bins)
        val env = DoubleArray(frames)
        val re = DoubleArray(N_FFT)
        val im = DoubleArray(N_FFT)
        for (t in 0 until frames) {
            if (t % 256 == 0 && cancelled()) throw InterruptedException()
            val off = t * HOP
            for (i in 0 until N_FFT) { re[i] = x[off + i] * win[i]; im[i] = 0.0 }
            fft.transform(re, im)
            var flux = 0.0
            for (k in 1 until bins) {
                val m = ln(1.0 + 100.0 * sqrt(re[k] * re[k] + im[k] * im[k]))
                val d = m - prev[k]
                if (d > 0 && t > 0) flux += d
                prev[k] = m
            }
            env[t] = flux
        }
        // quitar tendencia (media móvil) y normalizar
        val w = 16
        val out = DoubleArray(frames)
        var sum = 0.0
        for (i in 0 until frames) {
            sum += env[i]
            if (i >= w) sum -= env[i - w]
            val mean = sum / minOf(i + 1, w)
            out[i] = max(0.0, env[i] - mean)
        }
        val sd = sqrt(out.sumOf { it * it } / max(1, frames))
        if (sd > 0) for (i in out.indices) out[i] /= sd
        return out
    }

    /** Periodo del pulso en fotogramas de análisis, con preferencia suave por ~120 BPM. */
    fun estimatePeriod(env: DoubleArray, fps: Double): Double {
        val minLag = (fps * 60 / 200).toInt().coerceAtLeast(1)
        val maxLag = (fps * 60 / 55).toInt().coerceAtMost(env.size - 1)
        var best = minLag
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            var ac = 0.0
            for (i in lag until env.size) ac += env[i] * env[i - lag]
            ac /= (env.size - lag)
            val bpm = 60 * fps / lag
            val prior = exp(-0.5 * (ln(bpm / 120.0) / ln(2.0) / 0.9).let { it * it })
            val score = ac * prior
            if (score > bestScore) { bestScore = score; best = lag }
        }
        // refinamiento parabólico
        return best.toDouble()
    }

    /** Programación dinámica: maximiza energía en pulsos con penalización por desviarse del periodo. */
    fun trackBeats(env: DoubleArray, period: Double, tightness: Double = 100.0): List<Int> {
        val n = env.size
        if (n == 0) return emptyList()
        val score = DoubleArray(n)
        val backlink = IntArray(n) { -1 }
        val lo = (period / 2).toInt().coerceAtLeast(1)
        val hi = (period * 2).toInt()
        for (t in 0 until n) {
            var best = Double.NEGATIVE_INFINITY
            var bestPrev = -1
            for (prevOff in lo..hi) {
                val p = t - prevOff
                if (p < 0) break
                val penalty = -tightness * ln(prevOff / period).let { it * it }
                val s = score[p] + penalty
                if (s > best) { best = s; bestPrev = p }
            }
            score[t] = env[t] + if (bestPrev >= 0) best else 0.0
            backlink[t] = bestPrev
        }
        // último pulso: máximo de la puntuación en el último periodo
        val tailStart = max(0, n - period.toInt() - 1)
        var t = (tailStart until n).maxByOrNull { score[it] } ?: (n - 1)
        val beats = ArrayList<Int>()
        while (t >= 0) { beats += t; t = backlink[t] }
        return beats.reversed()
    }

    private fun pickPeaks(env: DoubleArray, relThreshold: Double): List<Int> {
        val mx = env.maxOrNull() ?: return emptyList()
        val thr = mx * relThreshold
        val out = ArrayList<Int>()
        for (i in 1 until env.size - 1) {
            if (env[i] > thr && env[i] >= env[i - 1] && env[i] > env[i + 1]) {
                if (out.isEmpty() || i - out.last() > 3) out += i
            }
        }
        return out
    }
}
