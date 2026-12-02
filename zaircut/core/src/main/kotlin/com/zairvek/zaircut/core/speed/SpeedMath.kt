package com.zairvek.zaircut.core.speed

import com.zairvek.zaircut.core.model.CurvePoint
import com.zairvek.zaircut.core.model.SpeedMode
import com.zairvek.zaircut.core.model.SpeedSettings
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

/**
 * Velocidad uniforme y curvas de velocidad.
 *
 * Una curva se define por puntos (progreso del original 0..1, multiplicador) con
 * interpolación lineal. Para que la previsualización, la exportación y el modelo coincidan
 * exactamente, la curva se reproduce como una función escalonada de [steps] tramos iguales
 * del material original: es lo que recibe el motor (SpeedProvider de Media3) y lo que se usa
 * aquí para calcular duraciones y conversiones de tiempo.
 */
object SpeedMath {
    const val MIN_SPEED = 0.1f
    const val MAX_SPEED = 100f
    /** Tramo máximo del escalonado: ~1/30 s de material, con un límite de tramos. */
    private const val TARGET_STEP_US = 33_333L
    private const val MAX_STEPS = 240

    fun clampSpeed(s: Float): Float = s.coerceIn(MIN_SPEED, MAX_SPEED)

    /** Velocidad de la curva (interpolada) en el progreso [p] (0..1). */
    fun curveSpeedAt(curve: List<CurvePoint>, p: Float): Float {
        if (curve.isEmpty()) return 1f
        val pts = curve.sortedBy { it.x }
        if (p <= pts.first().x) return clampSpeed(pts.first().speed)
        if (p >= pts.last().x) return clampSpeed(pts.last().speed)
        for (i in 0 until pts.size - 1) {
            val a = pts[i]
            val b = pts[i + 1]
            if (p >= a.x && p <= b.x) {
                val t = if (b.x - a.x <= 1e-6f) 0f else (p - a.x) / (b.x - a.x)
                return clampSpeed(a.speed + (b.speed - a.speed) * t)
            }
        }
        return clampSpeed(pts.last().speed)
    }

    /** Tramos escalonados: (inicio en el original, longitud, velocidad), relativos al inicio del clip. */
    data class Step(val sourceStartUs: Long, val sourceLengthUs: Long, val speed: Float) {
        val outputLengthUs: Long get() = (sourceLengthUs / speed.toDouble()).roundToLong()
    }

    fun steps(sourceLengthUs: Long, s: SpeedSettings): List<Step> {
        if (sourceLengthUs <= 0) return emptyList()
        if (s.mode == SpeedMode.CONSTANT || s.curve.size < 2) {
            return listOf(Step(0, sourceLengthUs, clampSpeed(if (s.mode == SpeedMode.CONSTANT) s.rate else s.curve.firstOrNull()?.speed ?: 1f)))
        }
        val n = (sourceLengthUs / TARGET_STEP_US).toInt().coerceIn(1, MAX_STEPS)
        val result = ArrayList<Step>(n)
        var start = 0L
        for (i in 0 until n) {
            val end = if (i == n - 1) sourceLengthUs else (sourceLengthUs * (i + 1).toDouble() / n).roundToLong()
            val mid = (start + end) / 2.0 / sourceLengthUs
            result += Step(start, end - start, curveSpeedAt(s.curve, mid.toFloat()))
            start = end
        }
        return result
    }

    /** Duración en la línea de tiempo de [sourceLengthUs] de material con la velocidad [s]. */
    fun outputDurationUs(sourceLengthUs: Long, s: SpeedSettings): Long =
        steps(sourceLengthUs, s).sumOf { it.outputLengthUs }

    /** Tiempo de salida (local) correspondiente a un desplazamiento en el original. */
    fun sourceToOutputUs(sourceOffsetUs: Long, sourceLengthUs: Long, s: SpeedSettings): Long {
        var out = 0L
        for (st in steps(sourceLengthUs, s)) {
            val stEnd = st.sourceStartUs + st.sourceLengthUs
            if (sourceOffsetUs >= stEnd) {
                out += st.outputLengthUs
            } else {
                val within = max(0L, sourceOffsetUs - st.sourceStartUs)
                out += (within / st.speed.toDouble()).roundToLong()
                break
            }
        }
        return out
    }

    /** Desplazamiento en el original correspondiente a un tiempo de salida (local). */
    fun outputToSourceUs(outputOffsetUs: Long, sourceLengthUs: Long, s: SpeedSettings): Long {
        var acc = 0L
        for (st in steps(sourceLengthUs, s)) {
            val len = st.outputLengthUs
            if (outputOffsetUs < acc + len) {
                val within = outputOffsetUs - acc
                return min(sourceLengthUs, st.sourceStartUs + (within * st.speed.toDouble()).roundToLong())
            }
            acc += len
        }
        return sourceLengthUs
    }

    /** Velocidad en un tiempo de salida local (para mostrar en la interfaz). */
    fun speedAtOutput(outputOffsetUs: Long, sourceLengthUs: Long, s: SpeedSettings): Float {
        var acc = 0L
        for (st in steps(sourceLengthUs, s)) {
            if (outputOffsetUs < acc + st.outputLengthUs) return st.speed
            acc += st.outputLengthUs
        }
        return steps(sourceLengthUs, s).lastOrNull()?.speed ?: 1f
    }

    /** Divide la configuración de velocidad en dos al partir un clip por [sourceSplitUs]. */
    fun split(s: SpeedSettings, sourceLengthUs: Long, sourceSplitUs: Long): Pair<SpeedSettings, SpeedSettings> {
        if (s.mode == SpeedMode.CONSTANT || sourceLengthUs <= 0) return s to s
        val p = (sourceSplitUs.toDouble() / sourceLengthUs).toFloat().coerceIn(0f, 1f)
        val atSplit = curveSpeedAt(s.curve, p)
        val left = (s.curve.filter { it.x < p }.map { CurvePoint(if (p > 0f) it.x / p else 0f, it.speed) } + CurvePoint(1f, atSplit))
        val right = (listOf(CurvePoint(0f, atSplit)) + s.curve.filter { it.x > p }.map { CurvePoint(if (p < 1f) (it.x - p) / (1f - p) else 1f, it.speed) })
        return s.copy(curve = left.sortedBy { it.x }, curvePresetId = null) to s.copy(curve = right.sortedBy { it.x }, curvePresetId = null)
    }
}

/** Preajustes de curva (speed ramping). Nombres propios de ZairCut. */
object SpeedPresets {
    data class Preset(val id: String, val nameEs: String, val nameEn: String, val points: List<CurvePoint>)

    val all: List<Preset> = listOf(
        Preset("montage", "Montaje", "Montage", listOf(CurvePoint(0f, 1f), CurvePoint(0.2f, 3f), CurvePoint(0.45f, 0.5f), CurvePoint(0.55f, 0.5f), CurvePoint(0.8f, 3f), CurvePoint(1f, 1f))),
        Preset("hero", "Héroe", "Hero", listOf(CurvePoint(0f, 2f), CurvePoint(0.35f, 2f), CurvePoint(0.5f, 0.3f), CurvePoint(0.65f, 2f), CurvePoint(1f, 2f))),
        Preset("bullet", "Bala", "Bullet", listOf(CurvePoint(0f, 3f), CurvePoint(0.3f, 0.25f), CurvePoint(0.7f, 0.25f), CurvePoint(1f, 3f))),
        Preset("jump_cut", "Salto", "Jump cut", listOf(CurvePoint(0f, 1f), CurvePoint(0.3f, 1f), CurvePoint(0.35f, 5f), CurvePoint(0.65f, 5f), CurvePoint(0.7f, 1f), CurvePoint(1f, 1f))),
        Preset("flash_in", "Entrada rápida", "Flash in", listOf(CurvePoint(0f, 5f), CurvePoint(0.4f, 1f), CurvePoint(1f, 1f))),
        Preset("flash_out", "Salida rápida", "Flash out", listOf(CurvePoint(0f, 1f), CurvePoint(0.6f, 1f), CurvePoint(1f, 5f))),
        Preset("smooth_slow", "Cámara lenta suave", "Smooth slow-mo", listOf(CurvePoint(0f, 1f), CurvePoint(0.3f, 0.4f), CurvePoint(0.7f, 0.4f), CurvePoint(1f, 1f))),
    )

    fun byId(id: String): Preset? = all.firstOrNull { it.id == id }
}
