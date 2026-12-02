package com.zairvek.zaircut.core.vision

import com.zairvek.zaircut.core.model.Easing
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.KeyframeSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * AI Camera (local): reencuadre y acercamientos alrededor del sujeto/hablante.
 * Entrada: detecciones por muestra (rostro o sujeto) en coordenadas normalizadas del
 * fotograma. Salida: keyframes de posición y escala del clip en modo "rellenar", con
 * movimientos suaves (cámara virtual con zona muerta) o instantáneos (cortes de encuadre).
 */
object Reframe {
    data class Detection(val timeUs: Long, val cx: Float, val cy: Float, val size: Float, val score: Float = 1f, val speaking: Boolean = false)

    enum class Motion { SMOOTH, INSTANT }

    data class Options(
        val frameAspect: Float,
        val canvasAspect: Float,
        val motion: Motion = Motion.SMOOTH,
        /** Acercamiento adicional en momentos destacados (1 = ninguno). */
        val highlightZoom: Float = 1.25f,
        /** Instantes destacados (picos de audio, palabras enfatizadas). */
        val highlightsUs: List<Long> = emptyList(),
        val highlightLenUs: Long = 1_200_000,
        val deadZone: Float = 0.08f,
        val sampleEveryUs: Long = 250_000,
    )

    /** Escala (sobre FIT=1) que hace que el fotograma cubra todo el lienzo. */
    fun fillScale(frameAspect: Float, canvasAspect: Float): Float = if (frameAspect > canvasAspect) frameAspect / canvasAspect else canvasAspect / frameAspect

    /**
     * Posición (x, y del centro del clip en el lienzo, 0..1) para que el punto (fx, fy) del
     * fotograma quede lo más centrado posible sin descubrir bordes, a la escala [s] (sobre FIT).
     */
    fun positionFor(fx: Float, fy: Float, s: Float, frameAspect: Float, canvasAspect: Float): Pair<Float, Float> {
        // tamaño del fotograma en fracciones del lienzo con escala FIT=1
        val (fw, fh) = if (frameAspect > canvasAspect) 1f to canvasAspect / frameAspect else frameAspect / canvasAspect to 1f
        val w = fw * s; val h = fh * s
        var x = 0.5f + (0.5f - fx) * w
        var y = 0.5f + (0.5f - fy) * h
        // límites: el fotograma debe cubrir el lienzo
        val minX = 1f - w / 2; val maxX = w / 2
        val minY = 1f - h / 2; val maxY = h / 2
        x = if (minX <= maxX) x.coerceIn(minX, maxX) else 0.5f
        y = if (minY <= maxY) y.coerceIn(minY, maxY) else 0.5f
        return x to y
    }

    fun plan(detections: List<Detection>, durationUs: Long, opt: Options): KeyframeSet {
        val base = fillScale(opt.frameAspect, opt.canvasAspect)
        if (detections.isEmpty()) return KeyframeSet(scale = listOf(Keyframe(0, base)))
        val dets = detections.sortedBy { it.timeUs }
        // objetivo por muestra: prioriza al que habla y luego al mayor
        val byTime = dets.groupBy { it.timeUs / opt.sampleEveryUs }
        val targets = byTime.toSortedMap().map { (_, ds) ->
            val d = ds.maxByOrNull { (if (it.speaking) 2f else 0f) + it.size * it.score }!!
            d
        }
        val xs = ArrayList<Keyframe>(); val ys = ArrayList<Keyframe>(); val ss = ArrayList<Keyframe>()
        var camX = targets.first().cx; var camY = targets.first().cy
        var lastEmit = -1L
        for (d in targets) {
            val hl = opt.highlightsUs.any { d.timeUs >= it && d.timeUs < it + opt.highlightLenUs }
            val zoom = base * (if (hl) opt.highlightZoom else 1f)
            when (opt.motion) {
                Motion.SMOOTH -> {
                    if (abs(d.cx - camX) > opt.deadZone) camX += (d.cx - camX) * 0.35f
                    if (abs(d.cy - camY) > opt.deadZone) camY += (d.cy - camY) * 0.35f
                }
                Motion.INSTANT -> {
                    if (abs(d.cx - camX) > opt.deadZone * 2 || abs(d.cy - camY) > opt.deadZone * 2) { camX = d.cx; camY = d.cy }
                }
            }
            val (px, py) = positionFor(camX, camY, zoom, opt.frameAspect, opt.canvasAspect)
            val t = d.timeUs.coerceIn(0, durationUs)
            if (t == lastEmit) continue
            val easing = if (opt.motion == Motion.INSTANT) Easing.HOLD else Easing.EASE_IN_OUT
            xs += Keyframe(t, px, easing); ys += Keyframe(t, py, easing); ss += Keyframe(t, zoom, easing)
            lastEmit = t
        }
        return KeyframeSet(x = simplify(xs), y = simplify(ys), scale = simplify(ss))
    }

    /** Elimina keyframes redundantes (valor casi igual a la interpolación de sus vecinos). */
    fun simplify(k: List<Keyframe>, eps: Float = 0.004f): List<Keyframe> {
        if (k.size <= 2) return k
        val out = ArrayList<Keyframe>(); out += k.first()
        for (i in 1 until k.size - 1) {
            val a = out.last(); val b = k[i]; val c = k[i + 1]
            val t = (b.timeUs - a.timeUs).toFloat() / max(1L, c.timeUs - a.timeUs)
            val interp = a.value + (c.value - a.value) * t
            if (abs(interp - b.value) > eps || b.easing != a.easing) out += b
        }
        out += k.last()
        return out
    }
}

/** Reconstrucción de zonas (AI Remover local): difusión armónica multiescala. */
object Inpaint {
    /** [mask] true = píxel a reconstruir. Modifica [argb] in situ. */
    fun fill(argb: IntArray, w: Int, h: Int, mask: BooleanArray, iterations: Int = 200) {
        if (mask.none { it }) return
        val r = FloatArray(w * h) { ((argb[it] shr 16) and 0xFF).toFloat() }
        val g = FloatArray(w * h) { ((argb[it] shr 8) and 0xFF).toFloat() }
        val b = FloatArray(w * h) { (argb[it] and 0xFF).toFloat() }
        solve(r, g, b, w, h, mask, iterations)
        for (i in 0 until w * h) if (mask[i]) argb[i] = (argb[i] and 0xFF000000.toInt()) or (r[i].toInt().coerceIn(0, 255) shl 16) or (g[i].toInt().coerceIn(0, 255) shl 8) or b[i].toInt().coerceIn(0, 255)
    }

    private fun solve(r: FloatArray, g: FloatArray, b: FloatArray, w: Int, h: Int, mask: BooleanArray, iterations: Int) {
        // inicialización desde una escala menor para converger rápido
        if (w > 32 && h > 32) {
            val w2 = w / 2; val h2 = h / 2
            val r2 = FloatArray(w2 * h2); val g2 = FloatArray(w2 * h2); val b2 = FloatArray(w2 * h2); val m2 = BooleanArray(w2 * h2)
            for (y in 0 until h2) for (x in 0 until w2) {
                val idx = y * w2 + x
                var cnt = 0; var sr = 0f; var sg = 0f; var sb = 0f; var anyMask = false
                for (dy in 0..1) for (dx in 0..1) {
                    val i = (2 * y + dy) * w + 2 * x + dx
                    if (mask[i]) anyMask = true else { sr += r[i]; sg += g[i]; sb += b[i]; cnt++ }
                }
                m2[idx] = anyMask && cnt == 0
                if (cnt > 0) { r2[idx] = sr / cnt; g2[idx] = sg / cnt; b2[idx] = sb / cnt }
            }
            solve(r2, g2, b2, w2, h2, m2, iterations)
            for (y in 0 until h) for (x in 0 until w) {
                val i = y * w + x
                if (mask[i]) { val j = min(h2 - 1, y / 2) * w2 + min(w2 - 1, x / 2); r[i] = r2[j]; g[i] = g2[j]; b[i] = b2[j] }
            }
        }
        val idx = (0 until w * h).filter { mask[it] }
        repeat(if (w > 32) iterations / 4 else iterations) {
            for (i in idx) {
                val x = i % w; val y = i / w
                var sr = 0f; var sg = 0f; var sb = 0f; var n = 0
                if (x > 0) { sr += r[i - 1]; sg += g[i - 1]; sb += b[i - 1]; n++ }
                if (x < w - 1) { sr += r[i + 1]; sg += g[i + 1]; sb += b[i + 1]; n++ }
                if (y > 0) { sr += r[i - w]; sg += g[i - w]; sb += b[i - w]; n++ }
                if (y < h - 1) { sr += r[i + w]; sg += g[i + w]; sb += b[i + w]; n++ }
                if (n > 0) { r[i] = sr / n; g[i] = sg / n; b[i] = sb / n }
            }
        }
    }

    /** Mezcla temporal: para píxeles enmascarados usa la mediana de fotogramas vecinos sin máscara. */
    fun temporalMedian(frames: List<IntArray>, masks: List<BooleanArray>, target: Int, radius: Int = 4): IntArray {
        val out = frames[target].copyOf()
        val m = masks[target]
        for (i in out.indices) {
            if (!m[i]) continue
            val vals = ArrayList<Int>()
            for (k in max(0, target - radius)..min(frames.size - 1, target + radius)) if (k != target && !masks[k][i]) vals += frames[k][i]
            if (vals.size >= 2) {
                val rs = vals.map { (it shr 16) and 0xFF }.sorted(); val gs = vals.map { (it shr 8) and 0xFF }.sorted(); val bs = vals.map { it and 0xFF }.sorted()
                out[i] = (0xFF shl 24) or (rs[rs.size / 2] shl 16) or (gs[gs.size / 2] shl 8) or bs[bs.size / 2]
                m[i] = false
            }
        }
        return out
    }
}

/** Interpolación de fotogramas por flujo óptico de bloques (AI Enhancer, local). */
object FrameInterpolator {
    /** Campo de movimiento por bloques de [block] px entre a y b (búsqueda en ±[range]). */
    fun blockFlow(a: Gray, b: Gray, block: Int = 8, range: Int = 6): Array<FloatArray> {
        val bw = (a.w + block - 1) / block; val bh = (a.h + block - 1) / block
        val flow = Array(bw * bh) { FloatArray(2) }
        for (by in 0 until bh) for (bx in 0 until bw) {
            val x0 = bx * block; val y0 = by * block
            var best = Float.MAX_VALUE; var bdx = 0; var bdy = 0
            for (dy in -range..range) for (dx in -range..range) {
                var sad = 0f
                var yy = 0
                while (yy < block) { var xx = 0; while (xx < block) { sad += abs(a[x0 + xx, y0 + yy] - b[x0 + xx + dx, y0 + yy + dy]); xx += 2 }; yy += 2 }
                sad += 0.002f * (abs(dx) + abs(dy))
                if (sad < best) { best = sad; bdx = dx; bdy = dy }
            }
            flow[by * bw + bx][0] = bdx.toFloat(); flow[by * bw + bx][1] = bdy.toFloat()
        }
        return flow
    }

    /**
     * Fotograma intermedio en t (0..1) entre [a] y [b] (ARGB de tamaño w×h). El flujo se
     * calcula a escala reducida ([flowScale]) y se interpola bilinealmente.
     */
    fun interpolate(a: IntArray, b: IntArray, w: Int, h: Int, t: Float, flow: Array<FloatArray>, flowW: Int, flowH: Int, flowScale: Float, block: Int = 8): IntArray {
        val out = IntArray(w * h)
        val bw = (flowW + block - 1) / block; val bh = (flowH + block - 1) / block
        fun fv(x: Float, y: Float, c: Int): Float {
            val gx = (x / flowScale / block - 0.5f).coerceIn(0f, (bw - 1).toFloat()); val gy = (y / flowScale / block - 0.5f).coerceIn(0f, (bh - 1).toFloat())
            val x0 = gx.toInt(); val y0 = gy.toInt(); val x1 = min(bw - 1, x0 + 1); val y1 = min(bh - 1, y0 + 1)
            val fx = gx - x0; val fy = gy - y0
            val v = (flow[y0 * bw + x0][c] * (1 - fx) + flow[y0 * bw + x1][c] * fx) * (1 - fy) + (flow[y1 * bw + x0][c] * (1 - fx) + flow[y1 * bw + x1][c] * fx) * fy
            return v * flowScale
        }
        fun px(img: IntArray, x: Float, y: Float): Int = img[(y.toInt().coerceIn(0, h - 1)) * w + x.toInt().coerceIn(0, w - 1)]
        for (y in 0 until h) for (x in 0 until w) {
            val vx = fv(x.toFloat(), y.toFloat(), 0); val vy = fv(x.toFloat(), y.toFloat(), 1)
            val pa = px(a, x - vx * t, y - vy * t)
            val pb = px(b, x + vx * (1 - t), y + vy * (1 - t))
            fun ch(p: Int, s: Int) = (p shr s) and 0xFF
            val r = (ch(pa, 16) * (1 - t) + ch(pb, 16) * t).toInt(); val g = (ch(pa, 8) * (1 - t) + ch(pb, 8) * t).toInt(); val bl = (ch(pa, 0) * (1 - t) + ch(pb, 0) * t).toInt()
            out[y * w + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }
        return out
    }
}
