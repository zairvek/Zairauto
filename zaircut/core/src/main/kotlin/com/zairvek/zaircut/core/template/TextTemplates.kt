package com.zairvek.zaircut.core.template

import com.zairvek.zaircut.core.model.AnimationRef
import com.zairvek.zaircut.core.model.AnimationSet
import com.zairvek.zaircut.core.model.CaptionMode
import com.zairvek.zaircut.core.model.TextStyle

/** Estilos de texto y subtítulo prediseñados (propios). */
object TextTemplates {
    data class TextTemplate(
        val id: String,
        val category: String,
        val nameEs: String,
        val nameEn: String,
        val style: TextStyle,
        val animation: AnimationSet = AnimationSet(),
        val captionMode: CaptionMode = CaptionMode.STATIC,
        val highlightColor: Long = 0xFFFFD400,
        val sample: String = "Tu texto",
    )

    val all = listOf(
        TextTemplate("title_bold", "title", "Título grueso", "Bold title", TextStyle(fontId = "sans-black", size = 0.085f, strokeWidth = 0.08f, strokeColor = 0xFF000000), AnimationSet(AnimationRef("in_pop", 400_000), AnimationRef("out_fade", 300_000))),
        TextTemplate("title_neon", "title", "Neón", "Neon", TextStyle(fontId = "sans-bold", size = 0.075f, color = 0xFFFFFFFF, shadowColor = 0xFF00E5FF, shadowRadius = 0.6f), AnimationSet(AnimationRef("in_fade", 500_000), loopAnim = AnimationRef("loop_blink", 1_500_000))),
        TextTemplate("title_cinema", "title", "Cine", "Cinema", TextStyle(fontId = "serif", size = 0.06f, letterSpacing = 0.25f, allCaps = true), AnimationSet(AnimationRef("in_blur", 800_000), AnimationRef("out_fade", 600_000))),
        TextTemplate("title_typewriter", "title", "Máquina de escribir", "Typewriter", TextStyle(fontId = "mono", size = 0.05f, backgroundColor = 0xCC000000), AnimationSet(AnimationRef("in_typewriter", 1_200_000))),
        TextTemplate("label_box", "label", "Etiqueta", "Label", TextStyle(fontId = "sans-bold", size = 0.045f, color = 0xFF111111, backgroundColor = 0xFFFFD400, backgroundRadius = 0.35f), AnimationSet(AnimationRef("in_slide_right", 350_000), AnimationRef("out_slide_left", 300_000))),
        TextTemplate("label_pink", "label", "Etiqueta rosa", "Pink label", TextStyle(fontId = "sans-bold", size = 0.045f, color = 0xFFFFFFFF, backgroundColor = 0xFFFF3D6E, backgroundRadius = 0.5f), AnimationSet(AnimationRef("in_pop", 350_000))),
        TextTemplate("quote", "label", "Cita", "Quote", TextStyle(fontId = "serif-italic", size = 0.05f, color = 0xFFFFFFFF, shadowRadius = 0.3f), AnimationSet(AnimationRef("in_fade", 600_000), AnimationRef("out_fade", 600_000))),
        TextTemplate("cta", "label", "Llamada a la acción", "Call to action", TextStyle(fontId = "sans-black", size = 0.055f, color = 0xFFFFFFFF, backgroundColor = 0xFF2962FF, backgroundRadius = 0.6f, allCaps = true), AnimationSet(AnimationRef("in_bounce", 600_000), loopAnim = AnimationRef("loop_pulse", 1_000_000))),
        TextTemplate("lower_third", "label", "Rótulo inferior", "Lower third", TextStyle(fontId = "sans-medium", size = 0.04f, color = 0xFFFFFFFF, backgroundColor = 0xB3000000, backgroundRadius = 0.1f, align = com.zairvek.zaircut.core.model.TextAlign.LEFT), AnimationSet(AnimationRef("in_slide_right", 400_000), AnimationRef("out_slide_left", 400_000))),
        // Subtítulos
        TextTemplate("cap_clean", "caption", "Subtítulo limpio", "Clean caption", TextStyle(fontId = "sans-bold", size = 0.045f, strokeWidth = 0.06f), sample = "Subtítulo de ejemplo"),
        TextTemplate("cap_box", "caption", "Subtítulo con caja", "Boxed caption", TextStyle(fontId = "sans-medium", size = 0.042f, backgroundColor = 0x99000000), sample = "Subtítulo de ejemplo"),
        TextTemplate("cap_highlight", "caption", "Palabra resaltada", "Word highlight", TextStyle(fontId = "sans-black", size = 0.05f, strokeWidth = 0.08f, allCaps = true), captionMode = CaptionMode.WORD_HIGHLIGHT, sample = "Así se ve"),
        TextTemplate("cap_karaoke", "caption", "Karaoke", "Karaoke", TextStyle(fontId = "sans-black", size = 0.05f, strokeWidth = 0.06f), captionMode = CaptionMode.KARAOKE, highlightColor = 0xFF00E676, sample = "Canta conmigo"),
        TextTemplate("cap_word", "caption", "Palabra a palabra", "Word by word", TextStyle(fontId = "sans-black", size = 0.07f, strokeWidth = 0.08f, allCaps = true), captionMode = CaptionMode.WORD_BY_WORD, sample = "Una palabra"),
        TextTemplate("cap_pop", "caption", "Palabras que saltan", "Pop words", TextStyle(fontId = "sans-black", size = 0.055f, strokeWidth = 0.08f), captionMode = CaptionMode.POP, highlightColor = 0xFFFF3D6E, sample = "Mira esto"),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id }
}
