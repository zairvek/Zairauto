package com.zairvek.zaircut.core.catalog

/** Parámetro ajustable de un efecto (todos normalizados 0..1 salvo indicación). */
data class ParamDef(val key: String, val nameEs: String, val nameEn: String, val default: Float, val min: Float = 0f, val max: Float = 1f)

/** Efecto de video. El motor de la app implementa cada id con un shader propio. */
data class EffectDef(
    val id: String,
    val category: String,
    val nameEs: String,
    val nameEn: String,
    val params: List<ParamDef> = emptyList(),
    /** true si el efecto anima por sí mismo (usa el tiempo). */
    val animated: Boolean = false,
    val descEs: String = "",
)

object Effects {
    private val intensity = ParamDef("intensity", "Intensidad", "Intensity", 0.5f)
    private val speed = ParamDef("speed", "Velocidad", "Speed", 0.5f)

    val all: List<EffectDef> = listOf(
        EffectDef("blur", "basic", "Desenfoque", "Blur", listOf(intensity), descEs = "Desenfoca toda la imagen"),
        EffectDef("vignette", "basic", "Viñeta", "Vignette", listOf(intensity)),
        EffectDef("grain", "basic", "Grano", "Grain", listOf(intensity), animated = true),
        EffectDef("glow", "light", "Resplandor", "Glow", listOf(intensity)),
        EffectDef("light_leak", "light", "Fuga de luz", "Light leak", listOf(intensity, speed), animated = true),
        EffectDef("flash", "dynamic", "Destello", "Flash", listOf(intensity, speed), animated = true),
        EffectDef("strobe", "dynamic", "Estroboscopio", "Strobe", listOf(intensity, speed), animated = true),
        EffectDef("shake", "dynamic", "Sacudida", "Shake", listOf(intensity, speed), animated = true),
        EffectDef("zoom_pulse", "dynamic", "Pulso de zoom", "Zoom pulse", listOf(intensity, speed), animated = true),
        EffectDef("glitch", "retro", "Interferencia", "Glitch", listOf(intensity, speed), animated = true),
        EffectDef("rgb_split", "retro", "Separación RGB", "RGB split", listOf(intensity)),
        EffectDef("vhs", "retro", "VHS", "VHS", listOf(intensity), animated = true),
        EffectDef("old_film", "retro", "Película antigua", "Old film", listOf(intensity), animated = true),
        EffectDef("scanlines", "retro", "Líneas de TV", "Scanlines", listOf(intensity)),
        EffectDef("pixelate", "style", "Pixelado", "Pixelate", listOf(intensity)),
        EffectDef("posterize", "style", "Cómic", "Comic", listOf(intensity)),
        EffectDef("sketch", "style", "Boceto", "Sketch", listOf(intensity)),
        EffectDef("duotone", "style", "Duotono", "Duotone", listOf(intensity)),
        EffectDef("invert", "style", "Negativo", "Negative", listOf(intensity)),
        EffectDef("halftone", "style", "Trama", "Halftone", listOf(intensity)),
        EffectDef("mirror", "distort", "Espejo", "Mirror", listOf(intensity)),
        EffectDef("kaleido", "distort", "Caleidoscopio", "Kaleidoscope", listOf(intensity, speed), animated = true),
        EffectDef("fisheye", "distort", "Ojo de pez", "Fisheye", listOf(intensity)),
        EffectDef("swirl", "distort", "Remolino", "Swirl", listOf(intensity)),
        EffectDef("wave", "distort", "Ondas", "Waves", listOf(intensity, speed), animated = true),
        EffectDef("snow", "particles", "Nieve", "Snow", listOf(intensity, speed), animated = true),
        EffectDef("rain", "particles", "Lluvia", "Rain", listOf(intensity, speed), animated = true),
        EffectDef("sparkles", "particles", "Destellos", "Sparkles", listOf(intensity, speed), animated = true),
        EffectDef("hearts", "particles", "Corazones", "Hearts", listOf(intensity, speed), animated = true),
        EffectDef("bokeh", "particles", "Bokeh", "Bokeh", listOf(intensity, speed), animated = true),
    )

    val categories = listOf(
        "basic" to ("Básicos" to "Basic"), "light" to ("Luz" to "Light"), "dynamic" to ("Dinámicos" to "Dynamic"),
        "retro" to ("Retro" to "Retro"), "style" to ("Estilo" to "Style"), "distort" to ("Distorsión" to "Distort"),
        "particles" to ("Partículas" to "Particles"),
    )

    /** Índice numérico estable para el shader. */
    fun index(id: String): Int = all.indexOfFirst { it.id == id }

    fun byId(id: String?): EffectDef? = if (id == null) null else all.firstOrNull { it.id == id }
}

/** Transiciones: fase de salida en el clip anterior y de entrada en el siguiente. */
data class TransitionDef(val id: String, val category: String, val nameEs: String, val nameEn: String, val defaultDurationUs: Long = 600_000)

/** Estado que aplica el motor en un fotograma durante una transición. */
data class TransitionState(
    val dx: Float = 0f,
    val dy: Float = 0f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    /** Mezcla hacia [fadeColor] (0..1). */
    val fade: Float = 0f,
    val fadeColor: Long = 0xFF000000,
    val blur: Float = 0f,
    val pixelate: Float = 0f,
    val rgbSplit: Float = 0f,
    /** Radio del iris en fracción de la diagonal (1 = abierto). */
    val iris: Float = 1f,
    /** Barrido: fracción oculta desde la izquierda (positiva) o derecha (negativa). */
    val wipe: Float = 0f,
)

object Transitions {
    val all = listOf(
        TransitionDef("fade_black", "basic", "Fundido a negro", "Fade to black"),
        TransitionDef("fade_white", "basic", "Fundido a blanco", "Fade to white"),
        TransitionDef("dissolve", "basic", "Disolver", "Dissolve", 500_000),
        TransitionDef("blur", "basic", "Desenfoque", "Blur"),
        TransitionDef("zoom_in", "camera", "Acercar", "Zoom in"),
        TransitionDef("zoom_out", "camera", "Alejar", "Zoom out"),
        TransitionDef("spin", "camera", "Giro", "Spin"),
        TransitionDef("whip", "camera", "Barrido rápido", "Whip pan", 400_000),
        TransitionDef("shake", "camera", "Sacudida", "Shake", 400_000),
        TransitionDef("slide_left", "slide", "Deslizar a la izquierda", "Slide left"),
        TransitionDef("slide_right", "slide", "Deslizar a la derecha", "Slide right"),
        TransitionDef("slide_up", "slide", "Deslizar hacia arriba", "Slide up"),
        TransitionDef("slide_down", "slide", "Deslizar hacia abajo", "Slide down"),
        TransitionDef("wipe", "shape", "Cortinilla", "Wipe"),
        TransitionDef("iris", "shape", "Iris", "Iris"),
        TransitionDef("flash", "effect", "Destello", "Flash", 400_000),
        TransitionDef("glitch", "effect", "Interferencia", "Glitch", 400_000),
        TransitionDef("pixelate", "effect", "Pixelado", "Pixelate"),
        TransitionDef("rgb_split", "effect", "Separación RGB", "RGB split", 400_000),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id }

    private fun e(t: Float) = t * t * (3 - 2 * t)

    /**
     * Estado de la transición. [incoming] = false para el clip saliente (p de 0 a 1 al
     * acercarse al corte), true para el entrante (p de 0 a 1 al alejarse del corte).
     */
    fun state(id: String, incoming: Boolean, p0: Float): TransitionState {
        val p = p0.coerceIn(0f, 1f)
        // a = intensidad del efecto: máxima en el corte
        val a = if (incoming) 1f - p else p
        val ea = e(a)
        val sign = if (incoming) -1f else 1f
        return when (id) {
            "fade_black" -> TransitionState(fade = ea)
            "fade_white" -> TransitionState(fade = ea, fadeColor = 0xFFFFFFFF)
            "dissolve" -> TransitionState(fade = ea * 0.85f, blur = ea * 0.3f, fadeColor = 0xFF202020)
            "blur" -> TransitionState(blur = ea, fade = ea * 0.2f)
            "zoom_in" -> TransitionState(scale = 1f + ea * (if (incoming) 0.6f else 1.2f), blur = ea * 0.6f)
            "zoom_out" -> TransitionState(scale = 1f - ea * 0.45f, blur = ea * 0.5f, fade = ea * 0.3f)
            "spin" -> TransitionState(rotation = ea * 180f * sign, scale = 1f + ea * 0.4f, blur = ea * 0.5f)
            "whip" -> TransitionState(dx = ea * 0.35f * sign, blur = ea)
            "shake" -> TransitionState(dx = (kotlin.math.sin(p * 60f) * 0.04f * a), dy = (kotlin.math.cos(p * 47f) * 0.03f * a), blur = ea * 0.3f)
            "slide_left" -> TransitionState(dx = -ea * (if (incoming) -1f else 1f))
            "slide_right" -> TransitionState(dx = ea * (if (incoming) -1f else 1f))
            "slide_up" -> TransitionState(dy = -ea * (if (incoming) -1f else 1f))
            "slide_down" -> TransitionState(dy = ea * (if (incoming) -1f else 1f))
            "wipe" -> TransitionState(wipe = if (incoming) -ea else ea, fadeColor = 0xFF000000)
            "iris" -> TransitionState(iris = 1f - ea)
            "flash" -> TransitionState(fade = if (a > 0.5f) 1f else e(a * 2f), fadeColor = 0xFFFFFFFF)
            "glitch" -> TransitionState(rgbSplit = ea, dx = if ((p * 17).toInt() % 2 == 0) 0.02f * a else -0.02f * a, pixelate = ea * 0.3f)
            "pixelate" -> TransitionState(pixelate = ea)
            "rgb_split" -> TransitionState(rgbSplit = ea, blur = ea * 0.2f)
            else -> TransitionState(fade = ea)
        }
    }
}

/** Stickers propios: formas vectoriales (dibujadas por el motor) y emojis del sistema. */
data class StickerDef(val id: String, val category: String, val nameEs: String, val nameEn: String, val animated: Boolean = false)

object Stickers {
    val shapes = listOf(
        StickerDef("shape:arrow", "shapes", "Flecha", "Arrow"),
        StickerDef("shape:arrow_bounce", "animated", "Flecha que rebota", "Bouncing arrow", true),
        StickerDef("shape:circle", "shapes", "Círculo", "Circle"),
        StickerDef("shape:circle_draw", "animated", "Círculo dibujado", "Drawn circle", true),
        StickerDef("shape:underline", "shapes", "Subrayado", "Underline"),
        StickerDef("shape:star", "shapes", "Estrella", "Star"),
        StickerDef("shape:heart", "shapes", "Corazón", "Heart"),
        StickerDef("shape:heart_beat", "animated", "Corazón latiendo", "Beating heart", true),
        StickerDef("shape:sparkle", "animated", "Brillo", "Sparkle", true),
        StickerDef("shape:check", "shapes", "Correcto", "Check"),
        StickerDef("shape:cross", "shapes", "Incorrecto", "Cross"),
        StickerDef("shape:bubble", "shapes", "Bocadillo", "Speech bubble"),
        StickerDef("shape:frame", "shapes", "Marco", "Frame"),
        StickerDef("shape:badge_new", "labels", "Etiqueta NUEVO", "NEW badge"),
        StickerDef("shape:badge_sale", "labels", "Etiqueta OFERTA", "SALE badge"),
        StickerDef("shape:subscribe", "animated", "Botón seguir", "Follow button", true),
        StickerDef("shape:like", "animated", "Me gusta", "Like", true),
        StickerDef("shape:location", "labels", "Ubicación", "Location pin"),
        StickerDef("shape:burst", "animated", "Estallido", "Burst", true),
        StickerDef("shape:loading", "animated", "Cargando", "Loading", true),
    )

    val emojis: List<String> = listOf(
        "😀", "😂", "🤣", "😍", "🥰", "😎", "🤔", "😮", "😱", "😭", "😡", "🥳", "🤯", "😴", "🙌", "👏", "👍", "👎", "🙏", "💪",
        "👀", "❤️", "🔥", "✨", "⭐", "💯", "✅", "❌", "⚠️", "❓", "❗", "💡", "🎉", "🎁", "🏆", "🚀", "💰", "📈", "📉", "⏰",
        "🎵", "🎮", "⚽", "🍔", "☕", "✈️", "🏖️", "🌙", "☀️", "🌈", "❄️", "🌧️", "🐶", "🐱", "📱", "📸", "🎬", "📍", "💬", "🔔",
    ).map { "emoji:$it" }.let { it }

    fun all(): List<StickerDef> = shapes + emojis.map { StickerDef(it, "emoji", it.removePrefix("emoji:"), it.removePrefix("emoji:")) }
}

/** Fuentes del sistema disponibles en Android (familias genéricas) + importadas por el usuario. */
object Fonts {
    data class FontDef(val id: String, val family: String, val bold: Boolean = false, val italic: Boolean = false, val nameEs: String)

    val builtIn = listOf(
        FontDef("sans", "sans-serif", nameEs = "Sans"),
        FontDef("sans-bold", "sans-serif", bold = true, nameEs = "Sans negrita"),
        FontDef("sans-black", "sans-serif-black", bold = true, nameEs = "Sans black"),
        FontDef("sans-light", "sans-serif-light", nameEs = "Sans fina"),
        FontDef("sans-medium", "sans-serif-medium", nameEs = "Sans media"),
        FontDef("condensed", "sans-serif-condensed", nameEs = "Condensada"),
        FontDef("condensed-bold", "sans-serif-condensed", bold = true, nameEs = "Condensada negrita"),
        FontDef("serif", "serif", nameEs = "Serif"),
        FontDef("serif-bold", "serif", bold = true, nameEs = "Serif negrita"),
        FontDef("serif-italic", "serif", italic = true, nameEs = "Serif cursiva"),
        FontDef("mono", "monospace", nameEs = "Monoespaciada"),
        FontDef("casual", "casual", nameEs = "Informal"),
        FontDef("cursive", "cursive", nameEs = "Manuscrita"),
        FontDef("smallcaps", "sans-serif-smallcaps", nameEs = "Versalitas"),
    )

    fun byId(id: String) = builtIn.firstOrNull { it.id == id }
}
