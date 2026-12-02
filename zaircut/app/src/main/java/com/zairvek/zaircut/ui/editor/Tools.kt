package com.zairvek.zaircut.ui.editor

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Animation
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.EmojiEmotions
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.FilterVintage
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FlipToFront
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LinearScale
import androidx.compose.material.icons.filled.Loop
import androidx.compose.material.icons.filled.Masks
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.PhotoSizeSelectLarge
import androidx.compose.material.icons.filled.PictureInPicture
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.SettingsOverscan
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.ui.graphics.vector.ImageVector
import com.zairvek.zaircut.core.model.ClipKind

/** Herramienta del editor: icono, nombre, explicación breve y a qué elementos se aplica. */
data class ToolDef(
    val id: String,
    val icon: ImageVector,
    val es: String,
    val en: String,
    val descEs: String,
    val descEn: String,
    /** null = herramienta general (sin selección). */
    val kinds: Set<ClipKind>? = null,
    /** Solo para clips de la pista principal / superposición. */
    val mainOnly: Boolean = false,
    val needsAi: Boolean = false,
)

object EditorTools {
    private val VIS = setOf(ClipKind.VIDEO, ClipKind.IMAGE)
    private val AV = setOf(ClipKind.VIDEO, ClipKind.AUDIO)
    private val GFX = setOf(ClipKind.TEXT, ClipKind.STICKER)
    private val ALL = ClipKind.entries.toSet()

    val general = listOf(
        ToolDef("add_main", Icons.Filled.VideoLibrary, "Añadir medios", "Add media", "Fotos y videos a la pista principal en el cursor", "Photos and videos into the main track at the playhead"),
        ToolDef("camera", Icons.Filled.CameraAlt, "Cámara", "Camera", "Graba o fotografía y añade al proyecto", "Record or take a photo into the project"),
        ToolDef("overlay", Icons.Filled.PictureInPicture, "Superposición", "Overlay", "Imagen en imagen: otra capa de video o foto", "Picture-in-picture: another video or photo layer"),
        ToolDef("audio", Icons.Filled.MusicNote, "Audio", "Audio", "Música, efectos de sonido, voz en off, texto a voz", "Music, sound effects, voice-over, text to speech"),
        ToolDef("text", Icons.Filled.TextFields, "Texto", "Text", "Títulos y textos con estilo y animación", "Styled, animated titles and text"),
        ToolDef("captions", Icons.Filled.ClosedCaption, "Subtítulos", "Captions", "Subtítulos automáticos o desde SRT/VTT", "Automatic captions or from SRT/VTT"),
        ToolDef("stickers", Icons.Filled.EmojiEmotions, "Stickers", "Stickers", "Emojis, formas y stickers animados", "Emojis, shapes and animated stickers"),
        ToolDef("effects_layer", Icons.Filled.AutoFixHigh, "Efectos", "Effects", "Efecto sobre un tramo de todo el video", "Effect over a span of the whole video"),
        ToolDef("filters_all", Icons.Filled.FilterVintage, "Filtros", "Filters", "Filtro para todos los clips", "Filter for every clip"),
        ToolDef("adjust_all", Icons.Filled.Tune, "Ajustar", "Adjust", "Color de todos los clips a la vez", "Color for all clips at once"),
        ToolDef("canvas", Icons.Filled.AspectRatio, "Formato y fondo", "Format & background", "Relación de aspecto y fondo (color, imagen o desenfoque)", "Aspect ratio and background (color, image or blur)"),
        ToolDef("beats", Icons.Filled.GraphicEq, "Ritmo", "Beats", "Detecta pulsos y ajusta los cortes a la música", "Detect beats and snap cuts to music"),
        ToolDef("ducking", Icons.Filled.Equalizer, "Mezcla", "Mix", "Reducción automática de música bajo la voz", "Automatic music ducking under voice"),
        ToolDef("progress", Icons.Filled.LinearScale, "Barra de progreso", "Progress bar", "Indicador de avance con puntos y nombres", "Progress indicator with named points"),
        ToolDef("cover", Icons.Filled.Image, "Portada", "Cover", "Elige la portada del proyecto y, si quieres, muéstrala al inicio del video", "Choose the project cover and, if you want, show it at the start of the video"),
        ToolDef("watermark", Icons.Filled.BrandingWatermark, "Marca propia", "Own logo", "Marca de agua o logotipo opcional", "Optional watermark or logo"),
        ToolDef("voiceover", Icons.Filled.Mic, "Voz en off", "Voice-over", "Graba tu voz sobre el video", "Record your voice over the video"),
        ToolDef("ai", Icons.Filled.AutoAwesome, "IA", "AI", "Herramientas inteligentes del proyecto", "Smart project tools", needsAi = true),
        ToolDef("intro", Icons.Filled.Wallpaper, "Apertura/cierre", "Intro/outro", "Añade una apertura o un cierre de color con título", "Add a color intro or outro with a title"),
        ToolDef("template_save", Icons.Filled.Layers, "Guardar plantilla", "Save template", "Guarda este montaje como plantilla propia", "Save this edit as your own template"),
    )

    val clip = listOf(
        ToolDef("split", Icons.AutoMirrored.Filled.CallSplit, "Dividir", "Split", "Corta el clip en el cursor", "Cut the clip at the playhead", ALL),
        ToolDef("delete", Icons.Filled.Delete, "Eliminar", "Delete", "Quita el elemento", "Remove the item", ALL),
        ToolDef("duplicate", Icons.Filled.ContentCopy, "Duplicar", "Duplicate", "Copia justo después", "Copy right after", ALL),
        ToolDef("delete_range", Icons.Filled.ContentCut, "Quitar tramo", "Remove part", "Elimina un fragmento intermedio", "Remove a middle part", setOf(ClipKind.VIDEO, ClipKind.AUDIO)),
        ToolDef("edit_text", Icons.Filled.TextFields, "Editar texto", "Edit text", "Cambia el texto", "Change the text", setOf(ClipKind.TEXT)),
        ToolDef("text_style", Icons.Filled.Palette, "Estilo", "Style", "Fuente, color, borde, fondo, sombra", "Font, color, outline, background, shadow", setOf(ClipKind.TEXT)),
        ToolDef("speed", Icons.Filled.Speed, "Velocidad", "Speed", "Uniforme o curva (speed ramping)", "Constant or curve (speed ramping)", AV),
        ToolDef("volume", Icons.AutoMirrored.Filled.VolumeUp, "Volumen", "Volume", "Volumen, silencio y fundidos", "Volume, mute and fades", AV),
        ToolDef("transform", Icons.Filled.Transform, "Transformar", "Transform", "Posición, escala, rotación, voltear", "Position, scale, rotation, flip", VIS + GFX),
        ToolDef("animation", Icons.Filled.Animation, "Animación", "Animation", "Entrada, salida y continuidad", "In, out and loop", VIS + GFX),
        ToolDef("keyframes", Icons.Filled.Diamond, "Keyframes", "Keyframes", "Anima posición, escala, rotación, opacidad y más", "Animate position, scale, rotation, opacity and more", VIS + GFX + setOf(ClipKind.AUDIO)),
        ToolDef("crop", Icons.Filled.Crop, "Recortar", "Crop", "Encuadre del fotograma", "Frame cropping", VIS),
        ToolDef("opacity", Icons.Filled.Opacity, "Opacidad y mezcla", "Opacity & blend", "Transparencia y modo de mezcla", "Transparency and blend mode", VIS + GFX),
        ToolDef("mask", Icons.Filled.Masks, "Máscara", "Mask", "Formas o pincel, con suavizado e inversión", "Shapes or brush, with feather and invert", VIS),
        ToolDef("chroma", Icons.Filled.WaterDrop, "Chroma", "Chroma key", "Quita un color de fondo (pantalla verde)", "Remove a background color (green screen)", VIS),
        ToolDef("cutout", Icons.Filled.PersonSearch, "Recorte inteligente", "Smart cutout", "Separa a la persona del fondo (IA local)", "Separate the person from the background (local AI)", VIS, needsAi = true),
        ToolDef("color", Icons.Filled.Tune, "Ajustar", "Adjust", "Brillo, contraste, HSL, temperatura, automático", "Brightness, contrast, HSL, temperature, auto", VIS),
        ToolDef("filter", Icons.Filled.FilterVintage, "Filtro", "Filter", "Estilos de color por categorías", "Color styles by category", VIS),
        ToolDef("effects", Icons.Filled.AutoFixHigh, "Efectos", "Effects", "Efectos visuales del clip", "Clip visual effects", VIS),
        ToolDef("retouch", Icons.Filled.Face, "Retoque", "Retouch", "Piel, dientes, ojos y rostro", "Skin, teeth, eyes and face", VIS, needsAi = true),
        ToolDef("mosaic", Icons.Filled.BlurOn, "Mosaico", "Mosaic", "Pixela o desenfoca una zona", "Pixelate or blur an area", VIS),
        ToolDef("tracking", Icons.Filled.MyLocation, "Seguimiento", "Tracking", "Hace que un texto, sticker o mosaico siga un objeto", "Make text, a sticker or a mosaic follow an object", GFX + setOf(ClipKind.VIDEO), needsAi = true),
        ToolDef("stabilize", Icons.Filled.SettingsOverscan, "Estabilizar", "Stabilize", "Reduce la vibración de cámara", "Reduce camera shake", setOf(ClipKind.VIDEO), needsAi = true),
        ToolDef("ai_camera", Icons.Filled.Videocam, "AI Camera", "AI Camera", "Reencuadre y zoom siguiendo al sujeto", "Reframe and zoom following the subject", setOf(ClipKind.VIDEO), needsAi = true),
        ToolDef("reverse", Icons.Filled.SwapHoriz, "Invertir", "Reverse", "Reproduce el clip al revés", "Play the clip backwards", AV),
        ToolDef("freeze", Icons.Filled.PhotoSizeSelectLarge, "Congelar", "Freeze", "Congela el fotograma del cursor", "Freeze the frame at the playhead", setOf(ClipKind.VIDEO)),
        ToolDef("repeat", Icons.Filled.Repeat, "Repetir", "Repeat", "Repite el clip varias veces", "Repeat the clip several times", ALL),
        ToolDef("replace", Icons.Filled.FindReplace, "Reemplazar", "Replace", "Cambia el material conservando efectos", "Change the media keeping effects", setOf(ClipKind.VIDEO, ClipKind.IMAGE, ClipKind.AUDIO)),
        ToolDef("extract_audio", Icons.Filled.AudioFile, "Extraer audio", "Extract audio", "Separa el audio a su propia pista", "Move the audio to its own track", setOf(ClipKind.VIDEO)),
        ToolDef("denoise", Icons.Filled.GraphicEq, "Reducir ruido", "Denoise", "Reduce ruido de fondo (local)", "Reduce background noise (local)", AV),
        ToolDef("voice_fx", Icons.Filled.RecordVoiceOver, "Cambiar voz", "Voice changer", "Tono y efectos de voz", "Pitch and voice effects", AV),
        ToolDef("eq", Icons.Filled.Equalizer, "Ecualizador", "Equalizer", "Ecualizador, normalización y limitador", "EQ, normalization and limiter", AV),
        ToolDef("transcribe", Icons.Filled.ClosedCaption, "Transcribir", "Transcribe", "Crea subtítulos del habla de este clip", "Create captions from this clip's speech", AV, needsAi = true),
        ToolDef("to_overlay", Icons.Filled.SwapVert, "Cambiar de pista", "Switch track", "Mueve entre la pista principal y la superposición", "Move between main track and overlay", VIS),
        ToolDef("transition", Icons.Filled.FlipToFront, "Transición", "Transition", "Transición de entrada de este clip", "This clip's incoming transition", VIS, mainOnly = true),
        ToolDef("highlight", Icons.Filled.AutoAwesome, "AI Highlight", "AI Highlight", "Destaca palabras importantes", "Highlight key words", setOf(ClipKind.TEXT), needsAi = true),
        ToolDef("emoji", Icons.Filled.EmojiEmotions, "AI Emoji", "AI Emoji", "Propone emojis según el texto", "Suggest emojis from the text", setOf(ClipKind.TEXT), needsAi = true),
        ToolDef("translate", Icons.Filled.ClosedCaption, "Bilingüe", "Bilingual", "Añade una segunda línea traducida", "Add a translated second line", setOf(ClipKind.TEXT), needsAi = true),
        ToolDef("effect_edit", Icons.Filled.AutoFixHigh, "Efecto", "Effect", "Tipo e intensidad", "Type and intensity", setOf(ClipKind.EFFECT)),
        ToolDef("sticker_color", Icons.Filled.Palette, "Color", "Color", "Color de la forma", "Shape color", setOf(ClipKind.STICKER)),
        ToolDef("ai_remover", Icons.Filled.AutoFixHigh, "AI Remover", "AI Remover", "Borra un objeto con un pincel", "Erase an object with a brush", VIS, needsAi = true),
        ToolDef("ai_enhancer", Icons.Filled.AutoAwesome, "AI Enhancer", "AI Enhancer", "Mejora, nitidez e interpolación", "Enhance, sharpen and interpolate", setOf(ClipKind.VIDEO), needsAi = true),
        ToolDef("loop_role", Icons.Filled.Loop, "Papel en la mezcla", "Mix role", "Música, voz o efectos (para la reducción automática)", "Music, voice or effects (for ducking)", setOf(ClipKind.AUDIO)),
        ToolDef("timeline_info", Icons.Filled.Timeline, "Duración", "Duration", "Duración exacta del elemento", "Exact item duration", ALL),
    )

    fun forKind(kind: ClipKind?, isMain: Boolean): List<ToolDef> =
        if (kind == null) general else clip.filter { (it.kinds?.contains(kind) == true) && (!it.mainOnly || isMain) }

    fun search(q: String, lang: String): List<ToolDef> {
        val n = q.trim().lowercase()
        if (n.isEmpty()) return emptyList()
        return (general + clip).distinctBy { it.id }.filter { listOf(it.es, it.en, it.descEs, it.descEn).any { s -> s.lowercase().contains(n) } }
    }
}
