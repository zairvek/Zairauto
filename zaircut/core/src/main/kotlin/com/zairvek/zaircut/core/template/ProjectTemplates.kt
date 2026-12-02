package com.zairvek.zaircut.core.template

import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AnimationRef
import com.zairvek.zaircut.core.model.AnimationSet
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.FilterRef
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.KeyframeSet
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.SourceRange
import com.zairvek.zaircut.core.model.TextContent
import com.zairvek.zaircut.core.model.TransitionSpec
import com.zairvek.zaircut.core.model.Track
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.Transform
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.VisualProps
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.core.synth.MusicGenerator
import kotlinx.serialization.Serializable
import kotlin.math.max
import kotlin.math.min

/**
 * Plantillas de proyecto (edición rápida / Instant Mode). Una plantilla define huecos con
 * duración, transiciones, filtro, textos y ambiente musical. Aplicarla con los medios del
 * usuario produce un [Project] normal, totalmente editable.
 */
@Serializable
data class SlotSpec(
    val durationUs: Long,
    val transition: String? = null,
    val zoom: Float = 0f,
    val text: String? = null,
    val textTemplate: String? = null,
)

@Serializable
data class ProjectTemplate(
    val id: String,
    val category: String,
    val nameEs: String,
    val nameEn: String,
    val aspectW: Int = 9,
    val aspectH: Int = 16,
    val slots: List<SlotSpec>,
    val filterId: String? = null,
    val musicMood: String? = null,
    val bpm: Int = 0,
    val introText: String? = null,
    val outroText: String? = null,
    val userCreated: Boolean = false,
    val descriptionEs: String = "",
)

object ProjectTemplates {
    private fun beats(bpm: Int, n: Int) = (60_000_000L * n / bpm)

    val categories = listOf(
        "reels" to ("Reels" to "Reels"), "shorts" to ("Shorts" to "Shorts"), "stories" to ("Historias" to "Stories"),
        "gaming" to ("Gaming" to "Gaming"), "travel" to ("Viajes" to "Travel"), "slides" to ("Presentaciones" to "Presentations"),
        "ads" to ("Anuncios" to "Ads"),
    )

    val builtIn: List<ProjectTemplate> = listOf(
        ProjectTemplate("reel_beat", "reels", "Ritmo rápido", "Fast beat", slots = List(8) { SlotSpec(beats(120, 2), if (it > 0) "flash" else null, zoom = 0.08f) }, filterId = "viv_pop", musicMood = "ENERGETIC", bpm = 120, descriptionEs = "Cortes cada dos pulsos con destellos"),
        ProjectTemplate("reel_soft", "reels", "Momentos", "Moments", slots = List(6) { SlotSpec(2_500_000, if (it > 0) "dissolve" else null, zoom = 0.06f) }, filterId = "por_glow", musicMood = "CHILL", introText = "Momentos", descriptionEs = "Fundidos suaves y tono cálido"),
        ProjectTemplate("short_hook", "shorts", "Gancho + lista", "Hook + list", slots = listOf(SlotSpec(2_000_000, text = "¿Sabías esto?", textTemplate = "title_bold")) + List(5) { SlotSpec(2_500_000, "whip", text = "${it + 1}", textTemplate = "label_box") }, musicMood = "CORPORATE", descriptionEs = "Gancho inicial y puntos numerados"),
        ProjectTemplate("short_reaction", "shorts", "Reacción", "Reaction", slots = List(5) { SlotSpec(3_000_000, if (it > 0) "zoom_in" else null) }, filterId = "nat_clear", musicMood = "HAPPY", descriptionEs = "Cortes con zoom"),
        ProjectTemplate("story_day", "stories", "Mi día", "My day", slots = List(5) { SlotSpec(3_000_000, if (it > 0) "slide_left" else null, zoom = 0.05f) }, filterId = "nat_fresh", musicMood = "HAPPY", introText = "Mi día", descriptionEs = "Historia diaria con deslizamientos"),
        ProjectTemplate("story_quote", "stories", "Frase", "Quote", slots = List(3) { SlotSpec(4_000_000, if (it > 0) "fade_white" else null, zoom = 0.04f, text = if (it == 1) "Escribe tu frase" else null, textTemplate = "quote") }, filterId = "ret_faded", musicMood = "ROMANTIC"),
        ProjectTemplate("gaming_montage", "gaming", "Jugadas", "Highlights", aspectW = 16, aspectH = 9, slots = List(8) { SlotSpec(beats(140, 4), if (it > 0) "glitch" else null) }, filterId = "viv_neon", musicMood = "GAMING", bpm = 140, introText = "MEJORES JUGADAS", descriptionEs = "Montaje con interferencias"),
        ProjectTemplate("gaming_clip", "gaming", "Clip vertical", "Vertical clip", slots = List(4) { SlotSpec(4_000_000, if (it > 0) "rgb_split" else null) }, filterId = "cin_matrix", musicMood = "GAMING"),
        ProjectTemplate("travel_journey", "travel", "Viaje", "Journey", aspectW = 16, aspectH = 9, slots = List(8) { SlotSpec(2_500_000, if (it > 0) "slide_left" else null, zoom = 0.1f) }, filterId = "cin_golden", musicMood = "TRAVEL", introText = "Mi viaje", outroText = "Hasta pronto", descriptionEs = "Panorámicas cálidas"),
        ProjectTemplate("travel_vertical", "travel", "Destino", "Destination", slots = List(6) { SlotSpec(2_000_000, if (it > 0) "whip" else null, zoom = 0.08f) }, filterId = "land_vivid_sky", musicMood = "TRAVEL", introText = "Destino"),
        ProjectTemplate("slides_classic", "slides", "Presentación", "Slideshow", aspectW = 16, aspectH = 9, slots = List(6) { SlotSpec(4_000_000, if (it > 0) "dissolve" else null, zoom = 0.06f, text = "Diapositiva ${it + 1}", textTemplate = "lower_third") }, musicMood = "CORPORATE", introText = "Título", descriptionEs = "Diapositivas con rótulos"),
        ProjectTemplate("slides_square", "slides", "Álbum", "Album", aspectW = 1, aspectH = 1, slots = List(8) { SlotSpec(3_000_000, if (it > 0) "fade_black" else null, zoom = 0.06f) }, filterId = "ret_polaroid", musicMood = "ROMANTIC"),
        ProjectTemplate("ad_product", "ads", "Producto", "Product", aspectW = 4, aspectH = 5, slots = listOf(SlotSpec(2_000_000, text = "NUEVO", textTemplate = "label_pink"), SlotSpec(2_500_000, "zoom_in", zoom = 0.12f, text = "Calidad", textTemplate = "title_bold"), SlotSpec(2_500_000, "slide_left", zoom = 0.1f, text = "Precio especial", textTemplate = "label_box"), SlotSpec(3_000_000, "flash", text = "Compra ahora", textTemplate = "cta")), filterId = "nat_clear", musicMood = "CORPORATE", descriptionEs = "Anuncio de producto en 10 s"),
        ProjectTemplate("ad_sale", "ads", "Oferta", "Sale", slots = listOf(SlotSpec(1_500_000, text = "OFERTA", textTemplate = "title_bold"), SlotSpec(2_000_000, "flash", zoom = 0.1f), SlotSpec(2_000_000, "whip", zoom = 0.1f), SlotSpec(2_500_000, "zoom_in", text = "Solo hoy", textTemplate = "cta")), filterId = "viv_pop", musicMood = "ENERGETIC", descriptionEs = "Oferta con cortes rápidos"),
    )

    fun byId(id: String, user: List<ProjectTemplate> = emptyList()) = (builtIn + user).firstOrNull { it.id == id }

    /**
     * Construye un proyecto con la plantilla y los medios. Si hay menos medios que huecos se
     * reutilizan en orden; si hay más, se añaden huecos con la duración media.
     */
    fun apply(template: ProjectTemplate, media: List<MediaAsset>, projectName: String, now: Long = System.currentTimeMillis()): Project {
        require(media.any { it.kind != MediaKind.AUDIO }) { "La plantilla necesita al menos una foto o video" }
        val visual = media.filter { it.kind != MediaKind.AUDIO }
        val slots = if (visual.size > template.slots.size) template.slots + List(visual.size - template.slots.size) { i -> template.slots[(template.slots.size - 1 + i) % template.slots.size].let { it.copy(text = null) } } else template.slots
        val clips = ArrayList<Clip>()
        val texts = ArrayList<Clip>()
        var t = 0L
        slots.forEachIndexed { i, slot ->
            val asset = visual[i % visual.size]
            val clip = when (asset.kind) {
                MediaKind.IMAGE -> Clip(Ids.new("clp"), ClipKind.IMAGE, t, slot.durationUs, SourceRange(asset.id, 0, slot.durationUs))
                else -> {
                    val len = min(slot.durationUs, max(TimelineOps.MIN_CLIP_US, asset.durationUs))
                    // tomar el tramo central del video para evitar arranques/finales flojos
                    val start = max(0L, (asset.durationUs - len) / 2)
                    val src = SourceRange(asset.id, start, start + len)
                    Clip(Ids.new("clp"), ClipKind.VIDEO, t, SpeedMath.outputDurationUs(src.lengthUs, com.zairvek.zaircut.core.model.SpeedSettings()), src)
                }
            }
            val zoomKf = if (slot.zoom > 0f) KeyframeSet(scale = listOf(Keyframe(0, 1f), Keyframe(clip.durationUs, 1f + slot.zoom))) else KeyframeSet()
            clips += clip.copy(
                transitionIn = if (i > 0 && slot.transition != null) TransitionSpec(slot.transition, 400_000) else null,
                visual = VisualProps(
                    filter = template.filterId?.let { FilterRef(it, 0.85f) },
                    keyframes = zoomKf,
                ),
            )
            slot.text?.let { txt ->
                val tt = TextTemplates.byId(slot.textTemplate) ?: TextTemplates.all.first()
                texts += Clip(Ids.new("txt"), ClipKind.TEXT, t, clip.durationUs, text = TextContent(txt, tt.style, tt.id, captionMode = tt.captionMode), animation = tt.animation, visual = VisualProps(transform = Transform(y = if (tt.category == "label") 0.75f else 0.5f)))
            }
            t += clip.durationUs
        }
        template.introText?.let { txt ->
            val tt = TextTemplates.byId("title_bold")!!
            texts += Clip(Ids.new("txt"), ClipKind.TEXT, 0, min(2_000_000L, t), text = TextContent(txt, tt.style, tt.id), animation = tt.animation, visual = VisualProps(transform = Transform(y = 0.45f)))
        }
        template.outroText?.let { txt ->
            val tt = TextTemplates.byId("title_cinema")!!
            val d = min(2_000_000L, t)
            texts += Clip(Ids.new("txt"), ClipKind.TEXT, t - d, d, text = TextContent(txt, tt.style, tt.id), animation = tt.animation)
        }
        val tracks = mutableListOf(Track(Ids.new("trk"), TrackType.MAIN, "Principal", clips))
        // textos sin solaparse: repartirlos en pistas
        var proj = Project(
            id = Ids.new("prj"), name = projectName, createdAtMs = now, modifiedAtMs = now,
            canvas = CanvasSettings(template.aspectW, template.aspectH), media = media, tracks = tracks, templateId = template.id,
        )
        for (tc in texts.sortedBy { it.startUs }) proj = TimelineOps.placeOnFreeTrack(proj, tc).first
        return proj
    }

    /** Guarda un proyecto como plantilla propia: conserva ritmo, transiciones, filtro y textos, no los medios. */
    fun fromProject(p: Project, name: String, category: String = "reels"): ProjectTemplate {
        val main = p.mainTrack.clips
        val texts = p.tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }
        val slots = main.map { c ->
            val txt = texts.firstOrNull { it.startUs >= c.startUs && it.startUs < c.endUs }
            val zoom = c.visual.keyframes.scale.let { k -> if (k.size >= 2) (k.last().value - k.first().value).coerceAtLeast(0f) else 0f }
            SlotSpec(c.durationUs, c.transitionIn?.id, zoom, txt?.text?.text, txt?.text?.templateId)
        }
        return ProjectTemplate(
            id = Ids.new("tpl"), category = category, nameEs = name, nameEn = name,
            aspectW = p.canvas.aspectW, aspectH = p.canvas.aspectH, slots = slots.ifEmpty { listOf(SlotSpec(3_000_000)) },
            filterId = main.firstNotNullOfOrNull { it.visual.filter?.id }, userCreated = true,
        )
    }

    fun moodFor(t: ProjectTemplate): MusicGenerator.Mood = t.musicMood?.let { runCatching { MusicGenerator.Mood.valueOf(it) }.getOrNull() } ?: MusicGenerator.Mood.HAPPY

    /** Animaciones de entrada por defecto para fotos en plantillas. */
    val defaultPhotoAnim = AnimationSet(inAnim = AnimationRef("in_fade", 300_000))
}
