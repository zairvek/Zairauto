package com.zairvek.zaircut.core.anim

import com.zairvek.zaircut.core.model.Easing
import com.zairvek.zaircut.core.model.Keyframe
import kotlin.math.PI
import kotlin.math.pow
import kotlin.math.sin

object EasingMath {
    fun apply(e: Easing, t0: Float): Float {
        val t = t0.coerceIn(0f, 1f)
        return when (e) {
            Easing.LINEAR -> t
            Easing.EASE_IN -> t * t * t
            Easing.EASE_OUT -> 1f - (1f - t).pow(3)
            Easing.EASE_IN_OUT -> if (t < 0.5f) 4f * t * t * t else 1f - (-2f * t + 2f).pow(3) / 2f
            Easing.HOLD -> 0f
            Easing.BOUNCE -> bounceOut(t)
            Easing.ELASTIC -> if (t == 0f || t == 1f) t else (2f.pow(-10f * t) * sin((t * 10f - 0.75f) * (2f * PI.toFloat() / 3f)) + 1f)
            Easing.BACK -> {
                val c1 = 1.70158f
                val c3 = c1 + 1f
                1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
            }
        }
    }

    private fun bounceOut(t: Float): Float {
        val n1 = 7.5625f
        val d1 = 2.75f
        return when {
            t < 1f / d1 -> n1 * t * t
            t < 2f / d1 -> { val x = t - 1.5f / d1; n1 * x * x + 0.75f }
            t < 2.5f / d1 -> { val x = t - 2.25f / d1; n1 * x * x + 0.9375f }
            else -> { val x = t - 2.625f / d1; n1 * x * x + 0.984375f }
        }
    }
}

object KeyframeMath {
    /**
     * Valor de un canal en [timeUs] (tiempo local del clip). Antes del primer keyframe se
     * mantiene el primero y después del último, el último. La interpolación de cada tramo
     * usa la curva del keyframe de la izquierda.
     */
    fun evaluate(frames: List<Keyframe>, timeUs: Long, base: Float): Float {
        if (frames.isEmpty()) return base
        val k = if (isSorted(frames)) frames else frames.sortedBy { it.timeUs }
        if (timeUs <= k.first().timeUs) return k.first().value
        if (timeUs >= k.last().timeUs) return k.last().value
        // búsqueda binaria del tramo
        var lo = 0
        var hi = k.size - 1
        while (hi - lo > 1) {
            val mid = (lo + hi) ushr 1
            if (k[mid].timeUs <= timeUs) lo = mid else hi = mid
        }
        val a = k[lo]
        val b = k[hi]
        val span = (b.timeUs - a.timeUs).toFloat()
        val t = if (span <= 0f) 1f else (timeUs - a.timeUs) / span
        val e = EasingMath.apply(a.easing, t)
        return a.value + (b.value - a.value) * e
    }

    private fun isSorted(k: List<Keyframe>): Boolean {
        for (i in 1 until k.size) if (k[i].timeUs < k[i - 1].timeUs) return false
        return true
    }

    /** Añade o reemplaza el keyframe en [timeUs] (tolerancia de medio fotograma a 60 fps). */
    fun upsert(frames: List<Keyframe>, kf: Keyframe, toleranceUs: Long = 8_000): List<Keyframe> {
        val rest = frames.filter { kotlin.math.abs(it.timeUs - kf.timeUs) > toleranceUs }
        return (rest + kf).sortedBy { it.timeUs }
    }

    fun remove(frames: List<Keyframe>, timeUs: Long, toleranceUs: Long = 8_000): List<Keyframe> =
        frames.filter { kotlin.math.abs(it.timeUs - timeUs) > toleranceUs }

    fun move(frames: List<Keyframe>, fromUs: Long, toUs: Long, toleranceUs: Long = 8_000): List<Keyframe> =
        frames.map { if (kotlin.math.abs(it.timeUs - fromUs) <= toleranceUs) it.copy(timeUs = toUs) else it }.sortedBy { it.timeUs }

    /** Reescala los tiempos al cambiar la duración del clip (p. ej. por velocidad). */
    fun rescale(frames: List<Keyframe>, oldDurationUs: Long, newDurationUs: Long): List<Keyframe> {
        if (oldDurationUs <= 0 || oldDurationUs == newDurationUs) return frames
        val f = newDurationUs.toDouble() / oldDurationUs
        return frames.map { it.copy(timeUs = (it.timeUs * f).toLong()) }
    }

    /** Parte un canal en [atUs]: la parte derecha queda con tiempos relativos al nuevo inicio. */
    fun split(frames: List<Keyframe>, atUs: Long, base: Float): Pair<List<Keyframe>, List<Keyframe>> {
        if (frames.isEmpty()) return frames to frames
        val v = evaluate(frames, atUs, base)
        val left = frames.filter { it.timeUs < atUs } + Keyframe(atUs, v, frames.lastOrNull { it.timeUs < atUs }?.easing ?: frames.first().easing)
        val right = listOf(Keyframe(0, v, frames.firstOrNull { it.timeUs >= atUs }?.easing ?: frames.last().easing)) +
            frames.filter { it.timeUs > atUs }.map { it.copy(timeUs = it.timeUs - atUs) }
        return left to right
    }

    /** Recorta un canal al quitar [trimUs] del inicio del clip. */
    fun trimStart(frames: List<Keyframe>, trimUs: Long, base: Float): List<Keyframe> = split(frames, trimUs, base).second
}
