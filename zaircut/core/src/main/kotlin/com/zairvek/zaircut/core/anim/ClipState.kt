package com.zairvek.zaircut.core.anim

import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.KeyframeSet

/** Estado visual evaluado de un elemento en un instante (base + keyframes + animaciones + seguimiento). */
data class VisualState(
    val x: Float,
    val y: Float,
    val scale: Float,
    val rotation: Float,
    val opacity: Float,
    val reveal: Float = 1f,
    val blur: Float = 0f,
    val extras: Map<String, Float> = emptyMap(),
)

/** Trayectoria de seguimiento resuelta: posición (y opcionalmente escala/rotación) del objetivo. */
fun interface TrackSampler {
    /** Devuelve (x, y, escala relativa, rotación) en el tiempo de la línea de tiempo, o null si no hay dato. */
    fun sample(timelineUs: Long): FloatArray?
}

object ClipStateEvaluator {
    fun evaluate(clip: Clip, localUs: Long, tracker: TrackSampler? = null, includeAnimations: Boolean = true): VisualState {
        val v = clip.visual
        val t = v.transform
        val k: KeyframeSet = v.keyframes
        var x = KeyframeMath.evaluate(k.x, localUs, t.x)
        var y = KeyframeMath.evaluate(k.y, localUs, t.y)
        var scale = KeyframeMath.evaluate(k.scale, localUs, t.scale)
        var rotation = KeyframeMath.evaluate(k.rotation, localUs, t.rotation)
        var opacity = KeyframeMath.evaluate(k.opacity, localUs, v.opacity)

        val binding = clip.tracking
        if (binding != null && tracker != null) {
            tracker.sample(clip.startUs + localUs)?.let { s ->
                x = s[0] + binding.offsetX
                y = s[1] + binding.offsetY
                if (binding.followScale && s.size > 2) scale *= s[2]
                if (binding.followRotation && s.size > 3) rotation += s[3]
            }
        }

        var reveal = 1f
        var blur = 0f
        if (includeAnimations) {
            val d = AnimationCatalog.deltaFor(clip, localUs)
            x += d.dx; y += d.dy; scale *= d.scaleMul; rotation += d.rotationAdd; opacity *= d.opacityMul
            reveal = d.reveal; blur = d.blur
        }
        val extras = if (k.extra.isEmpty()) emptyMap() else k.extra.mapValues { (_, frames) -> KeyframeMath.evaluate(frames, localUs, 0f) }
        return VisualState(x, y, scale, rotation, opacity.coerceIn(0f, 1f), reveal, blur, extras)
    }
}
