package com.zairvek.zaircut.core.anim

import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.Easing
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Modificación que aplica una animación sobre el estado base del elemento. */
data class AnimDelta(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scaleMul: Float = 1f,
    val rotationAdd: Float = 0f,
    val opacityMul: Float = 1f,
    /** Fracción de texto visible (efecto máquina de escribir). */
    val reveal: Float = 1f,
    /** Desenfoque adicional 0..1 (lo aplica el motor si lo soporta). */
    val blur: Float = 0f,
) {
    operator fun plus(o: AnimDelta) = AnimDelta(
        dx + o.dx, dy + o.dy, scaleMul * o.scaleMul, rotationAdd + o.rotationAdd,
        opacityMul * o.opacityMul, minOf(reveal, o.reveal), maxOf(blur, o.blur),
    )
}

enum class AnimCategory { IN, OUT, LOOP }

data class AnimationPreset(
    val id: String,
    val category: AnimCategory,
    val nameEs: String,
    val nameEn: String,
    /** p: progreso 0..1 de la animación (para OUT, 0 = comienzo de la salida). */
    val fn: (p: Float) -> AnimDelta,
)

/** Catálogo de animaciones de entrada, salida y continuidad (propias de ZairCut). */
object AnimationCatalog {
    private fun e(t: Float) = EasingMath.apply(Easing.EASE_OUT, t)
    private fun ei(t: Float) = EasingMath.apply(Easing.EASE_IN, t)

    val inPresets = listOf(
        AnimationPreset("in_fade", AnimCategory.IN, "Aparecer", "Fade in") { p -> AnimDelta(opacityMul = e(p)) },
        AnimationPreset("in_slide_left", AnimCategory.IN, "Deslizar desde la derecha", "Slide left") { p -> AnimDelta(dx = (1f - e(p)) * 0.6f, opacityMul = e(p)) },
        AnimationPreset("in_slide_right", AnimCategory.IN, "Deslizar desde la izquierda", "Slide right") { p -> AnimDelta(dx = -(1f - e(p)) * 0.6f, opacityMul = e(p)) },
        AnimationPreset("in_slide_up", AnimCategory.IN, "Subir", "Slide up") { p -> AnimDelta(dy = (1f - e(p)) * 0.4f, opacityMul = e(p)) },
        AnimationPreset("in_slide_down", AnimCategory.IN, "Bajar", "Slide down") { p -> AnimDelta(dy = -(1f - e(p)) * 0.4f, opacityMul = e(p)) },
        AnimationPreset("in_zoom", AnimCategory.IN, "Acercar", "Zoom in") { p -> AnimDelta(scaleMul = 0.3f + 0.7f * e(p), opacityMul = e(p)) },
        AnimationPreset("in_zoom_out", AnimCategory.IN, "Alejar", "Zoom out") { p -> AnimDelta(scaleMul = 1.8f - 0.8f * e(p), opacityMul = e(p)) },
        AnimationPreset("in_spin", AnimCategory.IN, "Girar", "Spin") { p -> AnimDelta(rotationAdd = (1f - e(p)) * -180f, scaleMul = 0.5f + 0.5f * e(p), opacityMul = e(p)) },
        AnimationPreset("in_pop", AnimCategory.IN, "Rebote", "Pop") { p -> AnimDelta(scaleMul = EasingMath.apply(Easing.BACK, p).coerceAtLeast(0.01f), opacityMul = (p * 3f).coerceAtMost(1f)) },
        AnimationPreset("in_bounce", AnimCategory.IN, "Caída con rebote", "Bounce") { p -> AnimDelta(dy = -(1f - EasingMath.apply(Easing.BOUNCE, p)) * 0.5f) },
        AnimationPreset("in_blur", AnimCategory.IN, "Enfocar", "Blur in") { p -> AnimDelta(blur = 1f - e(p), opacityMul = e(p)) },
        AnimationPreset("in_typewriter", AnimCategory.IN, "Máquina de escribir", "Typewriter") { p -> AnimDelta(reveal = p) },
    )

    val outPresets = listOf(
        AnimationPreset("out_fade", AnimCategory.OUT, "Desvanecer", "Fade out") { p -> AnimDelta(opacityMul = 1f - ei(p)) },
        AnimationPreset("out_slide_left", AnimCategory.OUT, "Salir a la izquierda", "Slide out left") { p -> AnimDelta(dx = -ei(p) * 0.6f, opacityMul = 1f - ei(p)) },
        AnimationPreset("out_slide_right", AnimCategory.OUT, "Salir a la derecha", "Slide out right") { p -> AnimDelta(dx = ei(p) * 0.6f, opacityMul = 1f - ei(p)) },
        AnimationPreset("out_slide_up", AnimCategory.OUT, "Salir hacia arriba", "Slide out up") { p -> AnimDelta(dy = -ei(p) * 0.4f, opacityMul = 1f - ei(p)) },
        AnimationPreset("out_slide_down", AnimCategory.OUT, "Salir hacia abajo", "Slide out down") { p -> AnimDelta(dy = ei(p) * 0.4f, opacityMul = 1f - ei(p)) },
        AnimationPreset("out_zoom", AnimCategory.OUT, "Acercar y salir", "Zoom out") { p -> AnimDelta(scaleMul = 1f + ei(p), opacityMul = 1f - ei(p)) },
        AnimationPreset("out_shrink", AnimCategory.OUT, "Encoger", "Shrink") { p -> AnimDelta(scaleMul = (1f - ei(p)).coerceAtLeast(0.01f)) },
        AnimationPreset("out_spin", AnimCategory.OUT, "Girar y salir", "Spin out") { p -> AnimDelta(rotationAdd = ei(p) * 180f, scaleMul = 1f - 0.5f * ei(p), opacityMul = 1f - ei(p)) },
        AnimationPreset("out_blur", AnimCategory.OUT, "Desenfocar", "Blur out") { p -> AnimDelta(blur = ei(p), opacityMul = 1f - ei(p)) },
    )

    val loopPresets = listOf(
        AnimationPreset("loop_pulse", AnimCategory.LOOP, "Latido", "Pulse") { p -> AnimDelta(scaleMul = 1f + 0.06f * sin(p * 2f * PI.toFloat())) },
        AnimationPreset("loop_float", AnimCategory.LOOP, "Flotar", "Float") { p -> AnimDelta(dy = 0.015f * sin(p * 2f * PI.toFloat())) },
        AnimationPreset("loop_wobble", AnimCategory.LOOP, "Balanceo", "Wobble") { p -> AnimDelta(rotationAdd = 6f * sin(p * 2f * PI.toFloat())) },
        AnimationPreset("loop_shake", AnimCategory.LOOP, "Temblor", "Shake") { p -> AnimDelta(dx = 0.006f * sin(p * 14f * PI.toFloat()), dy = 0.004f * sin(p * 10f * PI.toFloat())) },
        AnimationPreset("loop_spin", AnimCategory.LOOP, "Rotación continua", "Spin") { p -> AnimDelta(rotationAdd = 360f * p) },
        AnimationPreset("loop_blink", AnimCategory.LOOP, "Parpadeo", "Blink") { p -> AnimDelta(opacityMul = if (p % 0.5f < 0.35f) 1f else 0.25f) },
        AnimationPreset("loop_heartbeat", AnimCategory.LOOP, "Corazón", "Heartbeat") { p ->
            val x = p % 1f
            val beat = if (x < 0.15f) sin(x / 0.15f * PI.toFloat()) else if (x in 0.2f..0.35f) 0.6f * sin((x - 0.2f) / 0.15f * PI.toFloat()) else 0f
            AnimDelta(scaleMul = 1f + 0.08f * abs(beat))
        },
    )

    val all: List<AnimationPreset> = inPresets + outPresets + loopPresets
    fun byId(id: String?): AnimationPreset? = if (id == null) null else all.firstOrNull { it.id == id }

    /** Periodo de las animaciones de bucle. */
    const val LOOP_PERIOD_US = 1_200_000L

    /** Suma de las animaciones activas del clip en el tiempo local [localUs]. */
    fun deltaFor(clip: Clip, localUs: Long): AnimDelta {
        var d = AnimDelta()
        val a = clip.animation
        a.inAnim?.let { ref ->
            val dur = ref.durationUs.coerceAtMost(clip.durationUs).coerceAtLeast(1)
            if (localUs < dur) byId(ref.id)?.let { d += it.fn(localUs.toFloat() / dur) }
        }
        a.outAnim?.let { ref ->
            val dur = ref.durationUs.coerceAtMost(clip.durationUs).coerceAtLeast(1)
            val start = clip.durationUs - dur
            if (localUs >= start) byId(ref.id)?.let { d += it.fn(((localUs - start).toFloat() / dur).coerceIn(0f, 1f)) }
        }
        a.loopAnim?.let { ref ->
            val period = ref.durationUs.takeIf { it > 0 } ?: LOOP_PERIOD_US
            byId(ref.id)?.let { d += it.fn((localUs % period).toFloat() / period) }
        }
        return d
    }
}
