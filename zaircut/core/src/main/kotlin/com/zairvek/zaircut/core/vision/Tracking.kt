package com.zairvek.zaircut.core.vision

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Imagen en escala de grises (0..1) para análisis. */
class Gray(val w: Int, val h: Int, val px: FloatArray = FloatArray(w * h)) {
    operator fun get(x: Int, y: Int): Float = px[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]

    fun sample(x: Float, y: Float): Float {
        val x0 = kotlin.math.floor(x).toInt(); val y0 = kotlin.math.floor(y).toInt()
        val fx = x - x0; val fy = y - y0
        val a = this[x0, y0]; val b = this[x0 + 1, y0]; val c = this[x0, y0 + 1]; val d = this[x0 + 1, y0 + 1]
        return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy
    }

    fun half(): Gray {
        val nw = max(1, w / 2); val nh = max(1, h / 2)
        val o = Gray(nw, nh)
        for (y in 0 until nh) for (x in 0 until nw) o.px[y * nw + x] = (this[2 * x, 2 * y] + this[2 * x + 1, 2 * y] + this[2 * x, 2 * y + 1] + this[2 * x + 1, 2 * y + 1]) / 4f
        return o
    }

    companion object {
        fun fromArgb(argb: IntArray, w: Int, h: Int): Gray = Gray(w, h, FloatArray(w * h) { i ->
            val p = argb[i]; (0.299f * ((p shr 16) and 0xFF) + 0.587f * ((p shr 8) and 0xFF) + 0.114f * (p and 0xFF)) / 255f
        })
    }
}

/** Punto de trayectoria en coordenadas normalizadas (0..1) del fotograma del clip. */
@Serializable
data class TrackPoint(
    val timeUs: Long,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val confidence: Float = 1f,
    /** Corregido a mano por el usuario. */
    val manual: Boolean = false,
)

@Serializable
data class TrackData(
    val clipId: String,
    val points: List<TrackPoint>,
    /** Caja inicial (normalizada). */
    val boxW: Float,
    val boxH: Float,
) {
    fun sample(timeUs: Long): TrackPoint? {
        if (points.isEmpty()) return null
        if (timeUs <= points.first().timeUs) return points.first()
        if (timeUs >= points.last().timeUs) return points.last()
        var lo = 0; var hi = points.size - 1
        while (hi - lo > 1) { val m = (lo + hi) / 2; if (points[m].timeUs <= timeUs) lo = m else hi = m }
        val a = points[lo]; val b = points[hi]
        val t = if (b.timeUs == a.timeUs) 0f else (timeUs - a.timeUs).toFloat() / (b.timeUs - a.timeUs)
        return TrackPoint(timeUs, a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.scale + (b.scale - a.scale) * t, a.rotation + (b.rotation - a.rotation) * t, min(a.confidence, b.confidence))
    }

    /** Sustituye un punto por una corrección manual y reinterpola los vecinos automáticos. */
    fun correct(timeUs: Long, x: Float, y: Float, influenceUs: Long = 500_000): TrackData {
        val old = sample(timeUs) ?: return this
        val dx = x - old.x; val dy = y - old.y
        val pts = points.map { p ->
            val d = abs(p.timeUs - timeUs)
            if (p.manual && d > 0) p
            else if (d <= influenceUs) {
                val w = 1f - d.toFloat() / influenceUs
                p.copy(x = p.x + dx * w, y = p.y + dy * w, manual = d == 0L || p.manual)
            } else p
        }
        val hasExact = pts.any { it.timeUs == timeUs }
        val list = if (hasExact) pts else (pts + TrackPoint(timeUs, x, y, old.scale, old.rotation, 1f, true)).sortedBy { it.timeUs }
        return copy(points = list)
    }
}

/**
 * Seguidor de movimiento por flujo óptico Lucas-Kanade piramidal sobre puntos de esquina
 * dentro de la caja. Estima traslación, escala y rotación (similitud robusta).
 */
class LkTracker(private val levels: Int = 3, private val win: Int = 7, private val maxPoints: Int = 60) {
    private var pts: List<FloatArray> = emptyList()
    private var prevPyr: List<Gray> = emptyList()
    var cx = 0f; private set
    var cy = 0f; private set
    var scale = 1f; private set
    var rotation = 0f; private set
    var confidence = 1f; private set
    private var boxW = 0f
    private var boxH = 0f

    private fun pyramid(g: Gray): List<Gray> { val l = ArrayList<Gray>(); var c = g; repeat(levels) { l += c; c = c.half() }; return l }

    /** Inicia con una caja en píxeles del fotograma [g]. */
    fun start(g: Gray, x: Float, y: Float, w: Float, h: Float) {
        prevPyr = pyramid(g)
        cx = x + w / 2; cy = y + h / 2; boxW = w; boxH = h; scale = 1f; rotation = 0f; confidence = 1f
        pts = goodFeatures(g, x, y, w, h)
    }

    fun goodFeatures(g: Gray, x: Float, y: Float, w: Float, h: Float): List<FloatArray> {
        val cands = ArrayList<Triple<Int, Int, Float>>()
        val step = max(2, (min(w, h) / 12).toInt())
        var yy = y.toInt() + 2
        while (yy < (y + h).toInt() - 2) {
            var xx = x.toInt() + 2
            while (xx < (x + w).toInt() - 2) {
                var sxx = 0f; var syy = 0f; var sxy = 0f
                for (dy in -2..2) for (dx in -2..2) {
                    val ix = (g[xx + dx + 1, yy + dy] - g[xx + dx - 1, yy + dy]) / 2
                    val iy = (g[xx + dx, yy + dy + 1] - g[xx + dx, yy + dy - 1]) / 2
                    sxx += ix * ix; syy += iy * iy; sxy += ix * iy
                }
                val tr = sxx + syy; val det = sxx * syy - sxy * sxy
                val minEig = tr / 2 - sqrt(max(0f, tr * tr / 4 - det))
                if (minEig > 1e-4f) cands += Triple(xx, yy, minEig)
                xx += step
            }
            yy += step
        }
        val chosen = cands.sortedByDescending { it.third }.take(maxPoints).map { floatArrayOf(it.first.toFloat(), it.second.toFloat()) }
        return chosen.ifEmpty { listOf(floatArrayOf(x + w / 2, y + h / 2)) }
    }

    /** Sigue a [g]; devuelve false si se perdió el objetivo. */
    fun update(g: Gray): Boolean {
        val pyr = pyramid(g)
        val tracked = ArrayList<Pair<FloatArray, FloatArray>>()
        for (p in pts) {
            val r = trackPoint(prevPyr, pyr, p[0], p[1]) ?: continue
            tracked += p to r
        }
        if (tracked.size < 3) { confidence = 0f; prevPyr = pyr; return false }
        // similitud robusta: RANSAC sobre pares
        val model = Similarity.ransac(tracked.map { it.first }, tracked.map { it.second }) ?: run { confidence = 0.2f; prevPyr = pyr; return false }
        val (inliers, sim) = model
        val ncx = sim.applyX(cx, cy); val ncy = sim.applyY(cx, cy)
        cx = ncx; cy = ncy
        scale *= sim.scale; rotation += Math.toDegrees(sim.angle.toDouble()).toFloat()
        confidence = inliers.size.toFloat() / tracked.size
        pts = inliers.map { tracked[it].second }
        if (pts.size < maxPoints / 3) {
            val w = boxW * scale; val h = boxH * scale
            pts = (pts + goodFeatures(g, cx - w / 2, cy - h / 2, w, h)).take(maxPoints)
        }
        prevPyr = pyr
        return confidence > 0.3f
    }

    /** Flujo de varios puntos entre dos fotogramas compartiendo las pirámides. */
    fun flow(a: Gray, b: Gray, pts: List<FloatArray>): List<Pair<FloatArray, FloatArray>> {
        val pa = pyramid(a); val pb = pyramid(b)
        return pts.mapNotNull { p -> trackPoint(pa, pb, p[0], p[1])?.let { p to it } }
    }

    private fun trackPoint(a: List<Gray>, b: List<Gray>, x: Float, y: Float): FloatArray? {
        var gx = 0f; var gy = 0f
        for (lvl in levels - 1 downTo 0) {
            val ia = a[lvl]; val ib = b[lvl]
            val s = (1 shl lvl).toFloat()
            val px = x / s; val py = y / s
            var vx = 0f; var vy = 0f
            // matriz de estructura
            var gxx = 0f; var gyy = 0f; var gxy = 0f
            val ixs = FloatArray((2 * win + 1) * (2 * win + 1)); val iys = FloatArray(ixs.size); val ias = FloatArray(ixs.size)
            var k = 0
            for (dy in -win..win) for (dx in -win..win) {
                val xx = px + dx; val yy = py + dy
                val ix = (ia.sample(xx + 1, yy) - ia.sample(xx - 1, yy)) / 2
                val iy = (ia.sample(xx, yy + 1) - ia.sample(xx, yy - 1)) / 2
                ixs[k] = ix; iys[k] = iy; ias[k] = ia.sample(xx, yy); k++
                gxx += ix * ix; gyy += iy * iy; gxy += ix * iy
            }
            val det = gxx * gyy - gxy * gxy
            if (abs(det) < 1e-7f) return null
            for (it in 0 until 10) {
                var bx = 0f; var by = 0f
                k = 0
                for (dy in -win..win) for (dx in -win..win) {
                    val diff = ias[k] - ib.sample(px + dx + gx + vx, py + dy + gy + vy)
                    bx += diff * ixs[k]; by += diff * iys[k]; k++
                }
                val dvx = (gyy * bx - gxy * by) / det
                val dvy = (gxx * by - gxy * bx) / det
                vx += dvx; vy += dvy
                if (dvx * dvx + dvy * dvy < 0.0009f) break
            }
            if (lvl > 0) { gx = 2 * (gx + vx); gy = 2 * (gy + vy) } else { gx += vx; gy += vy }
        }
        val nx = x + gx; val ny = y + gy
        if (!nx.isFinite() || !ny.isFinite()) return null
        return floatArrayOf(nx, ny)
    }
}

/** Transformación de similitud 2D (escala, rotación, traslación). */
data class Similarity(val scale: Float, val angle: Float, val tx: Float, val ty: Float) {
    fun applyX(x: Float, y: Float) = scale * (cos(angle) * x - sin(angle) * y) + tx
    fun applyY(x: Float, y: Float) = scale * (sin(angle) * x + cos(angle) * y) + ty

    companion object {
        fun fit(a: List<FloatArray>, b: List<FloatArray>): Similarity? {
            if (a.size < 2) return if (a.size == 1) Similarity(1f, 0f, b[0][0] - a[0][0], b[0][1] - a[0][1]) else null
            val ax = a.map { it[0] }.average().toFloat(); val ay = a.map { it[1] }.average().toFloat()
            val bx = b.map { it[0] }.average().toFloat(); val by = b.map { it[1] }.average().toFloat()
            var sxx = 0f; var sxy = 0f; var norm = 0f
            for (i in a.indices) {
                val x1 = a[i][0] - ax; val y1 = a[i][1] - ay; val x2 = b[i][0] - bx; val y2 = b[i][1] - by
                sxx += x1 * x2 + y1 * y2; sxy += x1 * y2 - y1 * x2; norm += x1 * x1 + y1 * y1
            }
            if (norm < 1e-6f) return Similarity(1f, 0f, bx - ax, by - ay)
            val sc = sqrt(sxx * sxx + sxy * sxy) / norm
            val ang = atan2(sxy, sxx)
            val s = Similarity(sc, ang, 0f, 0f)
            return Similarity(sc, ang, bx - s.applyX(ax, ay), by - s.applyY(ax, ay))
        }

        fun ransac(a: List<FloatArray>, b: List<FloatArray>, iters: Int = 60, thr: Float = 2.5f, seed: Int = 7): Pair<List<Int>, Similarity>? {
            if (a.size < 2) return fit(a, b)?.let { a.indices.toList() to it }
            val rnd = Random(seed)
            var best: List<Int> = emptyList()
            repeat(iters) {
                val i = rnd.nextInt(a.size); var j = rnd.nextInt(a.size); if (j == i) j = (i + 1) % a.size
                val m = fit(listOf(a[i], a[j]), listOf(b[i], b[j])) ?: return@repeat
                if (m.scale !in 0.5f..2f) return@repeat
                val inl = a.indices.filter { k -> val dx = m.applyX(a[k][0], a[k][1]) - b[k][0]; val dy = m.applyY(a[k][0], a[k][1]) - b[k][1]; dx * dx + dy * dy < thr * thr }
                if (inl.size > best.size) best = inl
            }
            if (best.size < 2) return null
            return fit(best.map { a[it] }, best.map { b[it] })?.let { best to it }
        }
    }
}

/**
 * Estabilización: acumula movimiento de cámara (similitud entre fotogramas), lo suaviza
 * con un filtro gaussiano y devuelve la corrección por fotograma (desplazamiento, rotación,
 * escala) que el motor aplica como transformación con un recorte de margen.
 */
object Stabilizer {
    @Serializable
    data class Correction(val timeUs: Long, val dx: Float, val dy: Float, val angle: Float)

    @Serializable
    data class Data(val clipId: String, val width: Int, val height: Int, val corrections: List<Correction>) {
        fun at(timeUs: Long): Correction? {
            if (corrections.isEmpty()) return null
            val i = corrections.binarySearchBy(timeUs) { it.timeUs }.let { if (it >= 0) it else max(0, -it - 2) }
            return corrections[min(i, corrections.size - 1)]
        }
    }

    /** [motions] = transformaciones entre fotogramas consecutivos (dx, dy en px, ángulo rad). */
    fun smooth(times: List<Long>, motions: List<Similarity>, strength: Float = 0.8f, fps: Float = 30f): List<Correction> {
        val n = motions.size
        val tx = FloatArray(n + 1); val ty = FloatArray(n + 1); val ta = FloatArray(n + 1)
        for (i in 0 until n) { tx[i + 1] = tx[i] + motions[i].tx; ty[i + 1] = ty[i] + motions[i].ty; ta[i + 1] = ta[i] + motions[i].angle }
        val sigma = max(1f, strength * fps * 1.2f)
        val radius = (sigma * 2.5f).toInt()
        val kernel = FloatArray(2 * radius + 1) { val d = it - radius; exp(-(d * d) / (2 * sigma * sigma)) }
        fun sm(a: FloatArray) = FloatArray(a.size) { i ->
            var s = 0f; var w = 0f
            for (k in -radius..radius) { val j = (i + k).coerceIn(0, a.size - 1); s += a[j] * kernel[k + radius]; w += kernel[k + radius] }
            s / w
        }
        val sx = sm(tx); val sy = sm(ty); val sa = sm(ta)
        return (0..n).map { i -> Correction(times.getOrElse(i) { times.lastOrNull() ?: 0 }, sx[i] - tx[i], sy[i] - ty[i], sa[i] - ta[i]) }
    }

    /** Escala de recorte necesaria para ocultar los bordes con las correcciones dadas. */
    fun requiredZoom(c: List<Correction>, w: Int, h: Int): Float {
        if (c.isEmpty()) return 1f
        val mx = c.maxOf { abs(it.dx) } / w * 2
        val my = c.maxOf { abs(it.dy) } / h * 2
        val ma = c.maxOf { abs(it.angle) }
        return (1f + max(mx, my) + ma * 0.6f).coerceIn(1f, 1.35f)
    }
}
