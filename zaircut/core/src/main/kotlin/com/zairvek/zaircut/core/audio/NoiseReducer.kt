package com.zairvek.zaircut.core.audio

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Reducción de ruido por puerta espectral (procesamiento local, sin red).
 *
 * 1. Se estima el perfil de ruido por banda como un percentil bajo de la magnitud a lo
 *    largo del tiempo (asume ruido estacionario: ventilador, viento suave, zumbido).
 * 2. Cada celda tiempo-frecuencia recibe una ganancia suave según su relación con el perfil.
 * 3. La máscara se suaviza en tiempo y frecuencia para evitar el ruido "musical".
 * 4. Reconstrucción por suma con solapamiento (ventana de Hann, 75 %).
 */
object NoiseReducer {
    data class Options(
        val strength: Float = 0.7f,
        val fftSize: Int = 2048,
        val noisePercentile: Float = 0.15f,
        val thresholdMul: Float = 3.0f,
    )

    /** [samples] intercaladas; devuelve un arreglo nuevo del mismo tamaño. */
    fun process(samples: FloatArray, channels: Int, opt: Options = Options(), progress: ((Float) -> Unit)? = null, cancelled: () -> Boolean = { false }): FloatArray {
        val frames = samples.size / channels
        val out = FloatArray(samples.size)
        for (c in 0 until channels) {
            val mono = FloatArray(frames) { samples[it * channels + c] }
            val res = processMono(mono, opt, { p -> progress?.invoke((c + p) / channels) }, cancelled)
            for (f in 0 until frames) out[f * channels + c] = res[f]
        }
        return out
    }

    fun processMono(x: FloatArray, opt: Options, progress: ((Float) -> Unit)? = null, cancelled: () -> Boolean = { false }): FloatArray {
        val n = opt.fftSize
        val hop = n / 4
        val fft = Fft(n)
        val win = Fft.hann(n)
        val bins = n / 2 + 1
        val padded = FloatArray(x.size + 2 * n)
        System.arraycopy(x, 0, padded, n, x.size)
        val frameCount = max(1, (padded.size - n) / hop + 1)
        // espectros
        val mags = Array(frameCount) { FloatArray(bins) }
        val phRe = Array(frameCount) { FloatArray(bins) }
        val phIm = Array(frameCount) { FloatArray(bins) }
        val re = DoubleArray(n)
        val im = DoubleArray(n)
        for (t in 0 until frameCount) {
            if (cancelled()) throw InterruptedException()
            val off = t * hop
            for (i in 0 until n) { re[i] = (padded.getOrElse(off + i) { 0f }) * win[i]; im[i] = 0.0 }
            fft.transform(re, im)
            for (k in 0 until bins) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                mags[t][k] = m.toFloat()
                if (m > 1e-12) { phRe[t][k] = (re[k] / m).toFloat(); phIm[t][k] = (im[k] / m).toFloat() } else { phRe[t][k] = 1f; phIm[t][k] = 0f }
            }
            if (t % 64 == 0) progress?.invoke(0.45f * t / frameCount)
        }
        // perfil de ruido por banda
        val noise = FloatArray(bins)
        val col = FloatArray(frameCount)
        for (k in 0 until bins) {
            for (t in 0 until frameCount) col[t] = mags[t][k]
            col.sort()
            noise[k] = col[((frameCount - 1) * opt.noisePercentile).toInt()]
        }
        // máscara
        val s = opt.strength.coerceIn(0f, 1f)
        val floor = 1f - 0.92f * s
        val mask = Array(frameCount) { t ->
            FloatArray(bins) { k ->
                val thr = noise[k] * opt.thresholdMul
                val m = mags[t][k]
                if (m <= thr) floor else {
                    val r = ((m - thr) / (thr + 1e-9f)).coerceIn(0f, 1f)
                    floor + (1f - floor) * r
                }
            }
        }
        // suavizado 3x3
        val smooth = Array(frameCount) { FloatArray(bins) }
        for (t in 0 until frameCount) for (k in 0 until bins) {
            var sum = 0f; var cnt = 0
            for (dt in -1..1) for (dk in -1..1) {
                val tt = t + dt; val kk = k + dk
                if (tt in 0 until frameCount && kk in 0 until bins) { sum += mask[tt][kk]; cnt++ }
            }
            smooth[t][k] = sum / cnt
        }
        // reconstrucción
        val y = DoubleArray(padded.size)
        val norm = DoubleArray(padded.size)
        for (t in 0 until frameCount) {
            if (cancelled()) throw InterruptedException()
            for (k in 0 until bins) {
                val m = mags[t][k] * smooth[t][k]
                re[k] = (m * phRe[t][k]).toDouble(); im[k] = (m * phIm[t][k]).toDouble()
                if (k in 1 until n / 2) { re[n - k] = re[k]; im[n - k] = -im[k] }
            }
            fft.transform(re, im, inverse = true)
            val off = t * hop
            for (i in 0 until n) {
                val idx = off + i
                if (idx < y.size) { y[idx] += re[i] * win[i]; norm[idx] += win[i] * win[i] }
            }
            if (t % 64 == 0) progress?.invoke(0.45f + 0.55f * t / frameCount)
        }
        return FloatArray(x.size) { i ->
            val idx = i + n
            val nv = norm[idx]
            if (nv > 1e-6) (y[idx] / nv).toFloat() else 0f
        }.also { progress?.invoke(1f) }
    }

    /** Relación señal/ruido estimada (dB) para mostrar antes/después. */
    fun estimateSnrDb(x: FloatArray, sampleRate: Int): Float {
        val hop = sampleRate / 20
        val rms = Ducking.rmsDb(x, 1, hop).sorted()
        if (rms.isEmpty()) return 0f
        val lo = rms[(rms.size * 0.1).toInt().coerceAtMost(rms.size - 1)]
        val hi = rms[(rms.size * 0.9).toInt().coerceAtMost(rms.size - 1)]
        return min(90f, hi - lo)
    }
}
