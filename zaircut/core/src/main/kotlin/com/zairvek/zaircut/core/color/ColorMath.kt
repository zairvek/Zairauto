package com.zairvek.zaircut.core.color

import com.zairvek.zaircut.core.model.ColorAdjustments
import com.zairvek.zaircut.core.model.ColorAdjustmentsDelta
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Ajustes de color en CPU. El motor "hornea" todos los ajustes por píxel (más filtro y
 * transferencia de paleta) en una LUT 3D que el shader aplica: así la previsualización,
 * la exportación y las pruebas usan exactamente la misma fórmula.
 */
object ColorMath {
    fun luma(r: Float, g: Float, b: Float) = 0.2126f * r + 0.7152f * g + 0.0722f * b

    private fun smooth(x: Float) = x * x * (3 - 2 * x)

    /** Aplica los ajustes a un color RGB 0..1 (in situ sobre [c]). */
    fun apply(c: FloatArray, a: ColorAdjustments) {
        if (!a.enabled) return
        val auto = a.auto
        val am = if (auto != null) a.autoAmount else 0f
        val exposure = a.exposure + (auto?.exposure ?: 0f) * am
        val contrast = a.contrast + (auto?.contrast ?: 0f) * am
        val saturation = a.saturation + (auto?.saturation ?: 0f) * am
        val temperature = a.temperature + (auto?.temperature ?: 0f) * am
        val tint = a.tint + (auto?.tint ?: 0f) * am
        val highlights = a.highlights + (auto?.highlights ?: 0f) * am
        val shadows = a.shadows + (auto?.shadows ?: 0f) * am

        var r = c[0]; var g = c[1]; var b = c[2]
        if (exposure != 0f) { val f = 2f.pow(exposure * 2f); r *= f; g *= f; b *= f }
        if (temperature != 0f || tint != 0f) {
            r *= 1f + 0.18f * temperature; b *= 1f - 0.18f * temperature
            g *= 1f + 0.12f * tint; r *= 1f - 0.04f * tint; b *= 1f - 0.04f * tint
        }
        if (a.brightness != 0f) { val d = a.brightness * 0.25f; r += d; g += d; b += d }
        if (contrast != 0f) {
            val k = if (contrast > 0) 1f + contrast * 1.5f else 1f + contrast * 0.9f
            r = (r - 0.5f) * k + 0.5f; g = (g - 0.5f) * k + 0.5f; b = (b - 0.5f) * k + 0.5f
        }
        if (highlights != 0f || shadows != 0f) {
            val l = luma(r, g, b).coerceIn(0f, 1f)
            val ws = (1f - l).pow(2); val wh = l.pow(2)
            val d = shadows * 0.3f * ws + highlights * 0.3f * wh
            r += d; g += d; b += d
        }
        if (a.whites != 0f || a.blacks != 0f) {
            val lo = -a.blacks * 0.15f
            val hi = 1f - a.whites * 0.15f
            val span = max(0.05f, hi - lo)
            r = (r - lo) / span; g = (g - lo) / span; b = (b - lo) / span
        }
        if (saturation != 0f || a.vibrance != 0f) {
            val l = luma(r, g, b)
            val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
            val sat = if (mx > 1e-5f) (mx - mn) / mx else 0f
            val k = 1f + saturation + a.vibrance * (1f - sat) * 1.2f
            r = l + (r - l) * k; g = l + (g - l) * k; b = l + (b - l) * k
        }
        if (a.hsl.any { it != 0f }) {
            val hsl = rgbToHsl(r.coerceIn(0f, 1f), g.coerceIn(0f, 1f), b.coerceIn(0f, 1f))
            var dh = 0f; var ds = 0f; var dl = 0f
            for (i in 0 until 8) {
                val w = hueWeight(hsl[0], HUE_CENTERS[i]) * smooth(min(1f, hsl[1] * 4f))
                if (w <= 0f) continue
                dh += a.hsl[i * 3] * 30f * w
                ds += a.hsl[i * 3 + 1] * w
                dl += a.hsl[i * 3 + 2] * 0.25f * w
            }
            hsl[0] = ((hsl[0] + dh) % 360f + 360f) % 360f
            hsl[1] = (hsl[1] * (1f + ds)).coerceIn(0f, 1f)
            hsl[2] = (hsl[2] + dl).coerceIn(0f, 1f)
            val rgb = hslToRgb(hsl[0], hsl[1], hsl[2]); r = rgb[0]; g = rgb[1]; b = rgb[2]
        }
        if (a.fade != 0f) { val f = a.fade * 0.35f; r = r * (1 - f) + f * 0.45f; g = g * (1 - f) + f * 0.45f; b = b * (1 - f) + f * 0.48f }
        c[0] = r.coerceIn(0f, 1f); c[1] = g.coerceIn(0f, 1f); c[2] = b.coerceIn(0f, 1f)
    }

    val HUE_CENTERS = floatArrayOf(0f, 30f, 60f, 120f, 180f, 230f, 275f, 315f)

    private fun hueWeight(h: Float, center: Float): Float {
        var d = abs(h - center); if (d > 180f) d = 360f - d
        return if (d >= 45f) 0f else smooth(1f - d / 45f)
    }

    fun rgbToHsl(r: Float, g: Float, b: Float): FloatArray {
        val mx = max(r, max(g, b)); val mn = min(r, min(g, b))
        val l = (mx + mn) / 2f
        if (mx - mn < 1e-6f) return floatArrayOf(0f, 0f, l)
        val d = mx - mn
        val s = if (l > 0.5f) d / (2f - mx - mn) else d / (mx + mn)
        val h = when (mx) {
            r -> ((g - b) / d + (if (g < b) 6f else 0f))
            g -> ((b - r) / d + 2f)
            else -> ((r - g) / d + 4f)
        } * 60f
        return floatArrayOf(h, s, l)
    }

    fun hslToRgb(h: Float, s: Float, l: Float): FloatArray {
        if (s <= 1e-6f) return floatArrayOf(l, l, l)
        val q = if (l < 0.5f) l * (1 + s) else l + s - l * s
        val p = 2 * l - q
        fun hue(t0: Float): Float {
            var t = t0; if (t < 0) t += 1; if (t > 1) t -= 1
            return when { t < 1f / 6 -> p + (q - p) * 6 * t; t < 0.5f -> q; t < 2f / 3 -> p + (q - p) * (2f / 3 - t) * 6; else -> p }
        }
        val hh = h / 360f
        return floatArrayOf(hue(hh + 1f / 3), hue(hh), hue(hh - 1f / 3))
    }

    /**
     * LUT 3D (tamaño [size]) con filtro + ajustes + paleta horneados. Devuelve RGB float
     * ordenado con r más rápido: index = ((b * size + g) * size + r) * 3.
     */
    fun bakeLut(
        size: Int,
        adj: ColorAdjustments?,
        filter: ((FloatArray) -> Unit)? = null,
        filterIntensity: Float = 1f,
        palette: Lut3D? = null,
        paletteAmount: Float = 1f,
    ): FloatArray {
        val out = FloatArray(size * size * size * 3)
        val c = FloatArray(3)
        val tmp = FloatArray(3)
        val step = 1f / (size - 1)
        var i = 0
        for (bi in 0 until size) for (gi in 0 until size) for (ri in 0 until size) {
            c[0] = ri * step; c[1] = gi * step; c[2] = bi * step
            if (filter != null && filterIntensity > 0f) {
                tmp[0] = c[0]; tmp[1] = c[1]; tmp[2] = c[2]
                filter(tmp)
                for (k in 0..2) c[k] = c[k] + (tmp[k] - c[k]) * filterIntensity
            }
            if (palette != null && paletteAmount > 0f) {
                val p = palette.sample(c[0], c[1], c[2])
                for (k in 0..2) c[k] = c[k] + (p[k] - c[k]) * paletteAmount
            }
            if (adj != null) apply(c, adj)
            out[i++] = c[0]; out[i++] = c[1]; out[i++] = c[2]
        }
        return out
    }

    // --------------------------------------------------------- corrección automática

    /** Estadísticas de un fotograma reducido (ARGB) y ajustes automáticos sugeridos. */
    fun autoCorrect(argb: IntArray): ColorAdjustmentsDelta {
        if (argb.isEmpty()) return ColorAdjustmentsDelta()
        val lum = FloatArray(argb.size)
        var sr = 0.0; var sg = 0.0; var sb = 0.0; var ssat = 0.0
        for ((i, p) in argb.withIndex()) {
            val r = ((p shr 16) and 0xFF) / 255f; val g = ((p shr 8) and 0xFF) / 255f; val b = (p and 0xFF) / 255f
            lum[i] = luma(r, g, b); sr += r; sg += g; sb += b
            val mx = max(r, max(g, b)); ssat += if (mx > 0) (mx - min(r, min(g, b))) / mx else 0f
        }
        val n = argb.size
        lum.sort()
        val p05 = lum[(n * 0.05).toInt()]; val p50 = lum[n / 2]; val p95 = lum[min(n - 1, (n * 0.95).toInt())]
        val mr = sr / n; val mg = sg / n; val mb = sb / n
        val exposure = ((0.45f - p50) * 1.2f).coerceIn(-0.6f, 0.6f)
        val spread = p95 - p05
        val contrast = ((0.75f - spread) * 0.8f).coerceIn(-0.3f, 0.5f)
        val satMean = (ssat / n).toFloat()
        val saturation = ((0.35f - satMean) * 0.8f).coerceIn(-0.3f, 0.4f)
        val gray = (mr + mg + mb) / 3
        val temperature = (((mb - mr) / max(gray, 0.05)) * 1.2).toFloat().coerceIn(-0.5f, 0.5f)
        val tint = (((mr + mb) / 2 - mg) / max(gray, 0.05) * 1.5).toFloat().coerceIn(-0.4f, 0.4f)
        val shadows = ((0.08f - p05) * 2f).coerceIn(-0.3f, 0.5f)
        val highlights = ((0.92f - p95) * 1.5f).coerceIn(-0.5f, 0.3f).let { if (p95 > 0.97f) -0.3f else it.coerceAtMost(0f) }
        return ColorAdjustmentsDelta(exposure, contrast, saturation, temperature, tint, highlights, shadows)
    }

    // --------------------------------------------------------- transferencia de paleta (Reinhard en Lab)

    data class LabStats(val mean: FloatArray, val std: FloatArray)

    fun labStats(argb: IntArray): LabStats {
        val sum = DoubleArray(3); val sum2 = DoubleArray(3)
        val lab = FloatArray(3)
        for (p in argb) {
            rgbToLab(((p shr 16) and 0xFF) / 255f, ((p shr 8) and 0xFF) / 255f, (p and 0xFF) / 255f, lab)
            for (k in 0..2) { sum[k] += lab[k]; sum2[k] += lab[k].toDouble() * lab[k] }
        }
        val n = max(1, argb.size)
        val mean = FloatArray(3) { (sum[it] / n).toFloat() }
        val std = FloatArray(3) { sqrt(max(1e-6, sum2[it] / n - (sum[it] / n).pow(2))).toFloat() }
        return LabStats(mean, std)
    }

    /** LUT que transfiere la paleta de [target] (referencia) a material con estadísticas [source]. */
    fun paletteTransferLut(source: LabStats, target: LabStats, size: Int = 33): Lut3D {
        val data = FloatArray(size * size * size * 3)
        val lab = FloatArray(3); val rgb = FloatArray(3)
        val step = 1f / (size - 1)
        var i = 0
        for (bi in 0 until size) for (gi in 0 until size) for (ri in 0 until size) {
            rgbToLab(ri * step, gi * step, bi * step, lab)
            for (k in 0..2) lab[k] = (lab[k] - source.mean[k]) * (target.std[k] / max(1e-3f, source.std[k])).coerceIn(0.3f, 3f) + target.mean[k]
            labToRgb(lab, rgb)
            data[i++] = rgb[0].coerceIn(0f, 1f); data[i++] = rgb[1].coerceIn(0f, 1f); data[i++] = rgb[2].coerceIn(0f, 1f)
        }
        return Lut3D(size, data)
    }

    private fun srgbToLinear(c: Float) = if (c <= 0.04045f) c / 12.92f else ((c + 0.055f) / 1.055f).pow(2.4f)
    private fun linearToSrgb(c: Float) = if (c <= 0.0031308f) c * 12.92f else 1.055f * c.coerceAtLeast(0f).pow(1f / 2.4f) - 0.055f

    fun rgbToLab(r: Float, g: Float, b: Float, out: FloatArray) {
        val lr = srgbToLinear(r); val lg = srgbToLinear(g); val lb = srgbToLinear(b)
        var x = (0.4124f * lr + 0.3576f * lg + 0.1805f * lb) / 0.95047f
        var y = 0.2126f * lr + 0.7152f * lg + 0.0722f * lb
        var z = (0.0193f * lr + 0.1192f * lg + 0.9505f * lb) / 1.08883f
        fun f(t: Float) = if (t > 0.008856f) t.pow(1f / 3f) else 7.787f * t + 16f / 116f
        x = f(x); y = f(y); z = f(z)
        out[0] = 116f * y - 16f; out[1] = 500f * (x - y); out[2] = 200f * (y - z)
    }

    fun labToRgb(lab: FloatArray, out: FloatArray) {
        val y = (lab[0] + 16f) / 116f; val x = lab[1] / 500f + y; val z = y - lab[2] / 200f
        fun fi(t: Float) = if (t.pow(3) > 0.008856f) t.pow(3) else (t - 16f / 116f) / 7.787f
        val X = fi(x) * 0.95047f; val Y = fi(y); val Z = fi(z) * 1.08883f
        val lr = 3.2406f * X - 1.5372f * Y - 0.4986f * Z
        val lg = -0.9689f * X + 1.8758f * Y + 0.0415f * Z
        val lb = 0.0557f * X - 0.2040f * Y + 1.0570f * Z
        out[0] = linearToSrgb(lr); out[1] = linearToSrgb(lg); out[2] = linearToSrgb(lb)
    }
}

/** LUT 3D en memoria con muestreo trilineal. */
class Lut3D(val size: Int, val data: FloatArray) {
    init { require(data.size == size * size * size * 3) { "Datos de LUT incompletos" } }

    fun sample(r: Float, g: Float, b: Float): FloatArray {
        val s = size - 1
        val fr = r.coerceIn(0f, 1f) * s; val fg = g.coerceIn(0f, 1f) * s; val fb = b.coerceIn(0f, 1f) * s
        val r0 = fr.toInt().coerceAtMost(s - 1); val g0 = fg.toInt().coerceAtMost(s - 1); val b0 = fb.toInt().coerceAtMost(s - 1)
        val dr = fr - r0; val dg = fg - g0; val db = fb - b0
        val out = FloatArray(3)
        for (k in 0..2) {
            fun v(ri: Int, gi: Int, bi: Int) = data[((bi * size + gi) * size + ri) * 3 + k]
            val c00 = v(r0, g0, b0) * (1 - dr) + v(r0 + 1, g0, b0) * dr
            val c10 = v(r0, g0 + 1, b0) * (1 - dr) + v(r0 + 1, g0 + 1, b0) * dr
            val c01 = v(r0, g0, b0 + 1) * (1 - dr) + v(r0 + 1, g0, b0 + 1) * dr
            val c11 = v(r0, g0 + 1, b0 + 1) * (1 - dr) + v(r0 + 1, g0 + 1, b0 + 1) * dr
            val c0 = c00 * (1 - dg) + c10 * dg
            val c1 = c01 * (1 - dg) + c11 * dg
            out[k] = c0 * (1 - db) + c1 * db
        }
        return out
    }

    /** Re-muestrea a otro tamaño (p. ej. 33 → 17 para la previsualización). */
    fun resized(n: Int): Lut3D {
        if (n == size) return this
        val d = FloatArray(n * n * n * 3)
        val step = 1f / (n - 1)
        var i = 0
        for (bi in 0 until n) for (gi in 0 until n) for (ri in 0 until n) {
            val c = sample(ri * step, gi * step, bi * step)
            d[i++] = c[0]; d[i++] = c[1]; d[i++] = c[2]
        }
        return Lut3D(n, d)
    }

    fun toCube(title: String = "ZairCut"): String = buildString {
        append("TITLE \"").append(title).append("\"\nLUT_3D_SIZE ").append(size).append('\n')
        for (i in 0 until size * size * size) append("%.6f %.6f %.6f\n".format(java.util.Locale.ROOT, data[i * 3], data[i * 3 + 1], data[i * 3 + 2]))
    }

    companion object {
        fun identity(size: Int): Lut3D = Lut3D(size, ColorMath.bakeLut(size, null))

        /** Lector de archivos .cube (Adobe/Resolve), solo LUT 3D. */
        fun parseCube(text: String): Lut3D {
            var size = 0
            var dmin = floatArrayOf(0f, 0f, 0f); var dmax = floatArrayOf(1f, 1f, 1f)
            val values = ArrayList<Float>()
            for (raw in text.lineSequence()) {
                val line = raw.substringBefore('#').trim()
                if (line.isEmpty()) continue
                val parts = line.split(Regex("\\s+"))
                when (parts[0].uppercase()) {
                    "TITLE" -> {}
                    "LUT_3D_SIZE" -> size = parts[1].toInt()
                    "LUT_1D_SIZE" -> throw IllegalArgumentException("Las LUT 1D no están admitidas; usa una LUT 3D")
                    "DOMAIN_MIN" -> dmin = floatArrayOf(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat())
                    "DOMAIN_MAX" -> dmax = floatArrayOf(parts[1].toFloat(), parts[2].toFloat(), parts[3].toFloat())
                    else -> if (parts.size >= 3 && parts[0].first().let { it.isDigit() || it == '-' || it == '.' }) {
                        values += parts[0].toFloat(); values += parts[1].toFloat(); values += parts[2].toFloat()
                    }
                }
            }
            require(size in 2..128) { "LUT_3D_SIZE inválido" }
            require(values.size == size * size * size * 3) { "La LUT tiene ${values.size / 3} entradas; se esperaban ${size * size * size}" }
            val data = FloatArray(values.size) { i -> val k = i % 3; ((values[i] - dmin[k]) / (dmax[k] - dmin[k])).coerceIn(0f, 1f) }
            return Lut3D(size, data)
        }
    }
}
