package com.zairvek.zaircut.core.model

import kotlinx.serialization.Serializable

/** Microsegundos por segundo. Todas las marcas de tiempo del modelo están en µs. */
const val US_PER_SECOND = 1_000_000L

/**
 * Proyecto de edición no destructivo. Los archivos originales nunca se modifican:
 * el proyecto guarda solo referencias ([MediaAsset]) y decisiones de edición.
 *
 * El formato está versionado con [schemaVersion]; ver [ProjectJson] para las migraciones.
 */
@Serializable
data class Project(
    val schemaVersion: Int = ProjectSchema.CURRENT,
    val id: String,
    val name: String,
    val createdAtMs: Long,
    val modifiedAtMs: Long,
    val canvas: CanvasSettings = CanvasSettings(),
    val media: List<MediaAsset> = emptyList(),
    val tracks: List<Track> = listOf(Track.newMain()),
    val markers: List<Marker> = emptyList(),
    val cover: CoverSettings = CoverSettings(),
    val progressBar: ProgressBarSettings? = null,
    val watermark: WatermarkSettings? = null,
    val export: ExportSettings = ExportSettings(),
    val ducking: DuckingSettings = DuckingSettings(),
    /** Plantilla de origen, si el proyecto se creó con una. */
    val templateId: String? = null,
    val notes: String = "",
) {
    val mainTrack: Track get() = tracks.first { it.type == TrackType.MAIN }

    fun asset(id: String?): MediaAsset? = if (id == null) null else media.firstOrNull { it.id == id }

    fun track(id: String): Track? = tracks.firstOrNull { it.id == id }

    fun findClip(clipId: String): Pair<Track, Clip>? {
        for (t in tracks) {
            val c = t.clips.firstOrNull { it.id == clipId }
            if (c != null) return t to c
        }
        return null
    }

    /** Duración total: el final del último elemento de cualquier pista. */
    val durationUs: Long
        get() = tracks.maxOfOrNull { t -> t.clips.maxOfOrNull { it.endUs } ?: 0L } ?: 0L
}

@Serializable
data class CanvasSettings(
    /** Relación de aspecto como enteros (9:16, 16:9, 1:1, 4:5, 21:9…). */
    val aspectW: Int = 9,
    val aspectH: Int = 16,
    /** Lado corto de la resolución de trabajo, en píxeles. */
    val shortSide: Int = 1080,
    val fps: Int = 30,
    val background: Background = Background(),
) {
    val aspect: Float get() = aspectW.toFloat() / aspectH.toFloat()

    /** Tamaño en píxeles (pares, como exigen los codificadores) para un lado corto dado. */
    fun sizeFor(short: Int = shortSide): Pair<Int, Int> {
        val (w, h) = if (aspectW >= aspectH) {
            val h = short
            val w = Math.round(short * aspect.toDouble()).toInt()
            w to h
        } else {
            val w = short
            val h = Math.round(short / aspect.toDouble()).toInt()
            w to h
        }
        return (w + (w and 1)) to (h + (h and 1))
    }
}

@Serializable
enum class BackgroundType { COLOR, BLUR, IMAGE }

@Serializable
data class Background(
    val type: BackgroundType = BackgroundType.COLOR,
    /** ARGB. */
    val color: Long = 0xFF000000,
    /** 0..1: intensidad del desenfoque cuando [type] es BLUR. */
    val blur: Float = 0.6f,
    val imageMediaId: String? = null,
)

@Serializable
enum class MediaKind { VIDEO, IMAGE, AUDIO }

@Serializable
enum class MediaOrigin { IMPORTED, CAMERA, VOICE_RECORDING, TTS, GENERATED_LOCAL, AI_REMOTE, DERIVED, LIBRARY }

/** Referencia a un archivo. Si [copiedPath] existe, el proyecto tiene su propia copia. */
@Serializable
data class MediaAsset(
    val id: String,
    val uri: String,
    val kind: MediaKind,
    val displayName: String,
    val durationUs: Long = 0,
    val width: Int = 0,
    val height: Int = 0,
    /** Rotación declarada en el contenedor (0, 90, 180, 270). */
    val rotationDegrees: Int = 0,
    val frameRate: Float = 0f,
    val hasAudio: Boolean = false,
    val hasVideo: Boolean = false,
    val sizeBytes: Long = -1,
    val mimeType: String = "",
    val isHdr: Boolean = false,
    val lastModifiedMs: Long = 0,
    val origin: MediaOrigin = MediaOrigin.IMPORTED,
    /** Ruta relativa dentro de la carpeta del proyecto cuando el archivo se copió/generó allí. */
    val copiedPath: String? = null,
    /** Condiciones de uso del recurso (biblioteca, IA, propio). */
    val license: String? = null,
    /** Para resultados derivados (invertido, estabilizado, IA): de qué recurso proviene. */
    val derivedFrom: String? = null,
    val derivation: String? = null,
) {
    /** Tamaño visible teniendo en cuenta la rotación del contenedor. */
    val displayWidth: Int get() = if (rotationDegrees % 180 != 0) height else width
    val displayHeight: Int get() = if (rotationDegrees % 180 != 0) width else height
}

@Serializable
enum class TrackType { MAIN, OVERLAY, AUDIO, TEXT, STICKER, EFFECT }

@Serializable
data class Track(
    val id: String,
    val type: TrackType,
    val name: String = "",
    val clips: List<Clip> = emptyList(),
    val muted: Boolean = false,
    val hidden: Boolean = false,
    val locked: Boolean = false,
    /** Volumen de toda la pista (multiplica el de cada clip). */
    val volume: Float = 1f,
    /** Papel en la mezcla, para la reducción automática de música bajo la voz. */
    val audioRole: AudioRole = AudioRole.AUTO,
) {
    val endUs: Long get() = clips.maxOfOrNull { it.endUs } ?: 0L
    val isVisual: Boolean get() = type == TrackType.MAIN || type == TrackType.OVERLAY || type == TrackType.TEXT || type == TrackType.STICKER || type == TrackType.EFFECT

    companion object {
        fun newMain(): Track = Track(Ids.new("trk"), TrackType.MAIN, "Principal")
    }
}

@Serializable
enum class AudioRole { AUTO, MUSIC, VOICE, EFFECTS }

@Serializable
enum class ClipKind { VIDEO, IMAGE, AUDIO, TEXT, STICKER, EFFECT }

/**
 * Elemento de la línea de tiempo. Se usa una sola clase con partes opcionales para que
 * las operaciones genéricas (mover, dividir, duplicar) no dependan del tipo.
 */
@Serializable
data class Clip(
    val id: String,
    val kind: ClipKind,
    /** Posición en la línea de tiempo. */
    val startUs: Long,
    /** Duración en la línea de tiempo (ya aplicada la velocidad). */
    val durationUs: Long,
    val source: SourceRange? = null,
    val speed: SpeedSettings = SpeedSettings(),
    /** Si true se usa [reversedMediaId] (versión invertida generada) en lugar del original. */
    val reversed: Boolean = false,
    val reversedMediaId: String? = null,
    val audio: AudioProps = AudioProps(),
    val visual: VisualProps = VisualProps(),
    val text: TextContent? = null,
    val sticker: StickerContent? = null,
    val effect: EffectContent? = null,
    /** Transición al comienzo de este clip (pista principal). */
    val transitionIn: TransitionSpec? = null,
    val animation: AnimationSet = AnimationSet(),
    /** Seguimiento de movimiento: el elemento sigue una trayectoria calculada. */
    val tracking: TrackingBinding? = null,
    /** Para fotogramas congelados: instante del video original. */
    val freezeAtUs: Long? = null,
    val label: String = "",
) {
    val endUs: Long get() = startUs + durationUs
    val isVisual: Boolean get() = kind != ClipKind.AUDIO
    val hasMediaAudio: Boolean get() = kind == ClipKind.VIDEO || kind == ClipKind.AUDIO

    fun contains(timeUs: Long): Boolean = timeUs >= startUs && timeUs < endUs

    /** Tiempo local del clip (0 = inicio del clip) para un tiempo de la línea de tiempo. */
    fun localUs(timelineUs: Long): Long = (timelineUs - startUs).coerceIn(0, durationUs)
}

/** Tramo del archivo original usado por el clip (tiempos del archivo, sin velocidad). */
@Serializable
data class SourceRange(
    val mediaId: String,
    val inUs: Long = 0,
    val outUs: Long = 0,
) {
    val lengthUs: Long get() = (outUs - inUs).coerceAtLeast(0)
}

@Serializable
enum class SpeedMode { CONSTANT, CURVE }

@Serializable
data class CurvePoint(
    /** Progreso normalizado en el material original (0..1). */
    val x: Float,
    /** Multiplicador de velocidad (0.1..10). */
    val speed: Float,
)

@Serializable
data class SpeedSettings(
    val mode: SpeedMode = SpeedMode.CONSTANT,
    val rate: Float = 1f,
    val curve: List<CurvePoint> = emptyList(),
    val curvePresetId: String? = null,
    /** Conservar el tono al cambiar velocidad (time-stretch). */
    val preservePitch: Boolean = true,
) {
    val isIdentity: Boolean get() = mode == SpeedMode.CONSTANT && rate == 1f
}

@Serializable
data class AudioProps(
    val volume: Float = 1f,
    val muted: Boolean = false,
    val fadeInUs: Long = 0,
    val fadeOutUs: Long = 0,
    /** Desplazamiento de tono en semitonos (cambio de voz). */
    val pitchSemitones: Float = 0f,
    val voiceEffect: VoiceEffect = VoiceEffect.NONE,
    val eq: EqSettings = EqSettings(),
    val normalize: Boolean = false,
    val limiter: Boolean = false,
    /** Versión con reducción de ruido generada localmente. */
    val denoisedMediaId: String? = null,
    val denoise: Boolean = false,
    val denoiseStrength: Float = 0.7f,
    val volumeKeyframes: List<Keyframe> = emptyList(),
    val role: AudioRole = AudioRole.AUTO,
)

@Serializable
enum class VoiceEffect { NONE, CHIPMUNK, DEEP, ROBOT, ECHO, REVERB_HALL, TELEPHONE, RADIO, MONSTER, CHORUS, UNDERWATER }

@Serializable
data class EqSettings(
    val enabled: Boolean = false,
    /** Ganancias en dB para 31, 62, 125, 250, 500, 1k, 2k, 4k, 8k, 16k Hz. */
    val gainsDb: List<Float> = List(10) { 0f },
    val presetId: String? = null,
)

@Serializable
enum class BlendMode { NORMAL, MULTIPLY, SCREEN, OVERLAY, DARKEN, LIGHTEN, ADD, DIFFERENCE, SOFT_LIGHT, HARD_LIGHT, COLOR_DODGE, COLOR_BURN }

@Serializable
data class Transform(
    /** Centro del elemento en fracción del lienzo (0.5, 0.5 = centro). */
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    /** 1 = encajado en el lienzo (video/imagen) o tamaño base (texto/sticker). */
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
)

/** Recorte en fracciones del fotograma original (0..1). */
@Serializable
data class CropRect(val left: Float = 0f, val top: Float = 0f, val right: Float = 1f, val bottom: Float = 1f) {
    val isFull: Boolean get() = left <= 0f && top <= 0f && right >= 1f && bottom >= 1f
    val width: Float get() = right - left
    val height: Float get() = bottom - top
}

@Serializable
enum class FitMode { FIT, FILL }

@Serializable
data class VisualProps(
    val transform: Transform = Transform(),
    val crop: CropRect = CropRect(),
    val fit: FitMode = FitMode.FIT,
    val opacity: Float = 1f,
    val blend: BlendMode = BlendMode.NORMAL,
    val mask: MaskSettings? = null,
    val chroma: ChromaKeySettings? = null,
    val color: ColorAdjustments = ColorAdjustments(),
    val filter: FilterRef? = null,
    val effects: List<EffectInstance> = emptyList(),
    val retouch: RetouchSettings? = null,
    /** Recorte de persona/objeto: versión con alfa generada por segmentación. */
    val cutout: CutoutSettings? = null,
    val mosaic: List<RegionEffect> = emptyList(),
    val keyframes: KeyframeSet = KeyframeSet(),
    val stabilization: StabilizationRef? = null,
)

@Serializable
enum class MaskShape { RECTANGLE, ELLIPSE, LINEAR, MIRROR, HEART, STAR, BRUSH }

@Serializable
data class MaskSettings(
    val shape: MaskShape = MaskShape.ELLIPSE,
    /** Centro en fracciones del fotograma del clip. */
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.6f,
    val height: Float = 0.6f,
    val rotation: Float = 0f,
    /** Suavizado del borde (0..1). */
    val feather: Float = 0.05f,
    val invert: Boolean = false,
    /** Redondeo de esquinas para RECTANGLE (0..1). */
    val roundness: Float = 0f,
    /** Trazos de máscara a mano alzada (BRUSH), coordenadas 0..1. */
    val strokes: List<BrushStroke> = emptyList(),
)

@Serializable
data class BrushStroke(val points: List<Float>, val radius: Float, val erase: Boolean = false)

@Serializable
data class ChromaKeySettings(
    /** Color clave RGB (sin alfa). */
    val keyColor: Long = 0x00FF00,
    /** Tolerancia (0..1). */
    val strength: Float = 0.35f,
    /** Suavizado del borde (0..1). */
    val softness: Float = 0.1f,
    /** Eliminación del reflejo verde (0..1). */
    val spill: Float = 0.5f,
)

/** Ajustes de color. Todos en rango -1..1 salvo que se indique. 0 = sin cambio. */
@Serializable
data class ColorAdjustments(
    val enabled: Boolean = true,
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val vibrance: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val sharpen: Float = 0f,
    val vignette: Float = 0f,
    val grain: Float = 0f,
    val fade: Float = 0f,
    /** HSL por gama: 8 tonos (rojo, naranja, amarillo, verde, cian, azul, morado, magenta), cada uno (tono, sat, luz). */
    val hsl: List<Float> = List(24) { 0f },
    /** Corrección automática calculada; [autoAmount] gradúa su intensidad (0..1). */
    val auto: ColorAdjustmentsDelta? = null,
    val autoAmount: Float = 0f,
    /** Transferencia de paleta: LUT generada a partir de una imagen de referencia. */
    val paletteLutPath: String? = null,
    val paletteAmount: Float = 1f,
    val presetId: String? = null,
) {
    val isIdentity: Boolean
        get() = !enabled || (exposure == 0f && brightness == 0f && contrast == 0f && saturation == 0f &&
            vibrance == 0f && temperature == 0f && tint == 0f && highlights == 0f && shadows == 0f &&
            whites == 0f && blacks == 0f && sharpen == 0f && vignette == 0f && grain == 0f && fade == 0f &&
            hsl.all { it == 0f } && (auto == null || autoAmount == 0f) && (paletteLutPath == null || paletteAmount == 0f))
}

@Serializable
data class ColorAdjustmentsDelta(
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
)

@Serializable
data class FilterRef(val id: String, val intensity: Float = 1f, val lutPath: String? = null)

@Serializable
data class EffectInstance(
    val id: String,
    val effectId: String,
    val intensity: Float = 0.5f,
    val params: Map<String, Float> = emptyMap(),
    val enabled: Boolean = true,
)

@Serializable
data class RetouchSettings(
    val enabled: Boolean = true,
    val smoothSkin: Float = 0f,
    val whitenTeeth: Float = 0f,
    val brightenEyes: Float = 0f,
    val enlargeEyes: Float = 0f,
    val slimFace: Float = 0f,
    val slimNose: Float = 0f,
    val mouthSize: Float = 0f,
    val eyebrowLift: Float = 0f,
    /** Datos de rostro calculados (ruta a JSON en la carpeta del proyecto). */
    val faceTrackPath: String? = null,
)

@Serializable
enum class CutoutMode { PERSON, SUBJECT, CHROMA, CUSTOM_BRUSH }

@Serializable
data class CutoutSettings(
    val mode: CutoutMode = CutoutMode.PERSON,
    /** Video/imagen derivada con canal alfa (o máscara) generada por segmentación. */
    val maskMediaId: String? = null,
    val replaceBackgroundColor: Long? = null,
    val replaceBackgroundMediaId: String? = null,
    val strokeWidth: Float = 0f,
    val strokeColor: Long = 0xFFFFFFFF,
)

@Serializable
enum class RegionEffectType { MOSAIC, BLUR }

@Serializable
data class RegionEffect(
    val type: RegionEffectType = RegionEffectType.MOSAIC,
    val centerX: Float = 0.5f,
    val centerY: Float = 0.5f,
    val width: Float = 0.3f,
    val height: Float = 0.3f,
    val ellipse: Boolean = false,
    val strength: Float = 0.5f,
    val tracking: TrackingBinding? = null,
)

@Serializable
data class StabilizationRef(val dataPath: String, val strength: Float = 0.8f, val cropMargin: Float = 0.08f)

@Serializable
data class TrackingBinding(
    /** Ruta (relativa al proyecto) al JSON de trayectoria. */
    val dataPath: String,
    /** Clip de video seguido. */
    val targetClipId: String,
    val followScale: Boolean = false,
    val followRotation: Boolean = false,
    /** Desplazamiento respecto al objetivo (fracciones del lienzo). */
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

@Serializable
enum class Easing { LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, HOLD, BOUNCE, ELASTIC, BACK }

@Serializable
data class Keyframe(
    /** Tiempo local del clip. */
    val timeUs: Long,
    val value: Float,
    val easing: Easing = Easing.EASE_IN_OUT,
)

/** Canales animables. Un canal vacío usa el valor base del elemento. */
@Serializable
data class KeyframeSet(
    val x: List<Keyframe> = emptyList(),
    val y: List<Keyframe> = emptyList(),
    val scale: List<Keyframe> = emptyList(),
    val rotation: List<Keyframe> = emptyList(),
    val opacity: List<Keyframe> = emptyList(),
    /** Parámetros extra: "color.saturation", "effect.<id>.intensity", "mask.width", etc. */
    val extra: Map<String, List<Keyframe>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = x.isEmpty() && y.isEmpty() && scale.isEmpty() && rotation.isEmpty() && opacity.isEmpty() && extra.values.all { it.isEmpty() }

    fun allTimes(): List<Long> =
        (x + y + scale + rotation + opacity + extra.values.flatten()).map { it.timeUs }.distinct().sorted()
}

@Serializable
data class AnimationRef(val id: String, val durationUs: Long = 500_000)

@Serializable
data class AnimationSet(
    val inAnim: AnimationRef? = null,
    val outAnim: AnimationRef? = null,
    /** Animación continua (bucle) durante todo el clip. */
    val loopAnim: AnimationRef? = null,
)

@Serializable
data class TransitionSpec(val id: String, val durationUs: Long = 500_000)

@Serializable
enum class TextAlign { LEFT, CENTER, RIGHT }

@Serializable
data class TextStyle(
    val fontId: String = "sans-bold",
    /** Tamaño en fracción de la altura del lienzo. */
    val size: Float = 0.06f,
    val color: Long = 0xFFFFFFFF,
    val strokeColor: Long = 0xFF000000,
    val strokeWidth: Float = 0f,
    val backgroundColor: Long = 0x00000000,
    val backgroundPadding: Float = 0.25f,
    val backgroundRadius: Float = 0.2f,
    val shadowColor: Long = 0x99000000,
    val shadowRadius: Float = 0f,
    val shadowDx: Float = 0f,
    val shadowDy: Float = 0f,
    val letterSpacing: Float = 0f,
    val lineSpacing: Float = 1.1f,
    val align: TextAlign = TextAlign.CENTER,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    /** Ancho máximo del bloque en fracción del lienzo. */
    val maxWidth: Float = 0.85f,
    val allCaps: Boolean = false,
)

@Serializable
enum class CaptionMode { STATIC, WORD_HIGHLIGHT, WORD_BY_WORD, KARAOKE, POP }

@Serializable
data class WordTiming(
    val text: String,
    /** Tiempos locales del clip de texto. */
    val startUs: Long,
    val endUs: Long,
    val highlight: Boolean = false,
    val confidence: Float = 1f,
)

@Serializable
data class TextContent(
    val text: String,
    val style: TextStyle = TextStyle(),
    val templateId: String? = null,
    /** Subtítulo generado o importado: agrupa los clips de una misma transcripción. */
    val captionTrackId: String? = null,
    val captionMode: CaptionMode = CaptionMode.STATIC,
    val words: List<WordTiming> = emptyList(),
    val highlightColor: Long = 0xFFFFD400,
    val speakerId: String? = null,
    /** Segunda línea para subtítulos bilingües. */
    val secondaryText: String? = null,
    val secondaryStyle: TextStyle? = null,
    /** Vinculado a un tramo del habla original (para Edit Speech). */
    val speechSourceClipId: String? = null,
)

@Serializable
data class StickerContent(
    /** Id del catálogo ("emoji:😀", "shape:star", "builtin:arrow"…) o mediaId de una imagen. */
    val assetId: String,
    val mediaId: String? = null,
    /** Tamaño base en fracción del ancho del lienzo. */
    val size: Float = 0.25f,
    val tint: Long? = null,
)

@Serializable
data class EffectContent(
    val effectId: String,
    val intensity: Float = 0.5f,
    val params: Map<String, Float> = emptyMap(),
)

@Serializable
enum class MarkerKind { USER, BEAT, CHAPTER, SPEAKER_CHANGE }

@Serializable
data class Marker(
    val id: String,
    val timeUs: Long,
    val kind: MarkerKind = MarkerKind.USER,
    val label: String = "",
    val color: Long = 0xFFFFC107,
)

@Serializable
data class CoverSettings(
    /** Fotograma del proyecto usado como portada. */
    val timeUs: Long = 0,
    /** Imagen personalizada (mediaId). */
    val imageMediaId: String? = null,
    val title: String? = null,
    /** Insertar la portada como primer fotograma del video exportado. */
    val embedAsFirstFrame: Boolean = false,
)

@Serializable
enum class ProgressBarStyle { BAR, SEGMENTED, DOTS, LINE_WITH_LABELS }

@Serializable
data class ProgressPoint(val timeUs: Long, val label: String)

@Serializable
data class ProgressBarSettings(
    val enabled: Boolean = true,
    val style: ProgressBarStyle = ProgressBarStyle.SEGMENTED,
    /** Posición vertical (0 = arriba, 1 = abajo). */
    val y: Float = 0.96f,
    /** Grosor en fracción de la altura del lienzo. */
    val thickness: Float = 0.012f,
    val marginX: Float = 0.04f,
    val trackColor: Long = 0x66FFFFFF,
    val fillColor: Long = 0xFFFF3D6E,
    val labelColor: Long = 0xFFFFFFFF,
    val labelSize: Float = 0.022f,
    val points: List<ProgressPoint> = emptyList(),
    val showLabels: Boolean = true,
    val rounded: Boolean = true,
)

@Serializable
enum class WatermarkPosition { TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }

@Serializable
data class WatermarkSettings(
    val enabled: Boolean = false,
    val text: String? = null,
    val imageMediaId: String? = null,
    val position: WatermarkPosition = WatermarkPosition.BOTTOM_RIGHT,
    val opacity: Float = 0.7f,
    val size: Float = 0.12f,
)

@Serializable
enum class VideoCodec { H264, H265 }

@Serializable
enum class HdrHandling { KEEP_IF_POSSIBLE, TONE_MAP_TO_SDR }

@Serializable
data class ExportSettings(
    val shortSide: Int = 1080,
    val fps: Int = 30,
    val codec: VideoCodec = VideoCodec.H264,
    /** Bitrate de video en bps; 0 = automático según resolución y FPS. */
    val videoBitrate: Int = 0,
    val audioBitrate: Int = 192_000,
    val hdr: HdrHandling = HdrHandling.TONE_MAP_TO_SDR,
    /** Modo estable: sin aceleración experimental, un solo codificador por vez, más tolerante. */
    val stableMode: Boolean = false,
    val includeWatermark: Boolean = false,
)

@Serializable
data class DuckingSettings(
    val enabled: Boolean = false,
    /** Atenuación de la música mientras hay voz (dB negativos). */
    val amountDb: Float = -12f,
    val attackUs: Long = 150_000,
    val releaseUs: Long = 400_000,
)
