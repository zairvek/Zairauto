package com.zairvek.zaircut.ui.editor.panels

import androidx.compose.runtime.produceState
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.core.anim.AnimationCatalog
import com.zairvek.zaircut.core.anim.AnimCategory
import com.zairvek.zaircut.core.anim.KeyframeMath
import com.zairvek.zaircut.core.catalog.Effects
import com.zairvek.zaircut.core.catalog.Filters
import com.zairvek.zaircut.core.catalog.Fonts
import com.zairvek.zaircut.core.catalog.Transitions
import com.zairvek.zaircut.core.audio.Equalizer
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.AnimationRef
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.BackgroundType
import com.zairvek.zaircut.core.model.BlendMode
import com.zairvek.zaircut.core.model.ChromaKeySettings
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.ColorAdjustments
import com.zairvek.zaircut.core.model.CropRect
import com.zairvek.zaircut.core.model.CurvePoint
import com.zairvek.zaircut.core.model.Easing
import com.zairvek.zaircut.core.model.EffectInstance
import com.zairvek.zaircut.core.model.FilterRef
import com.zairvek.zaircut.core.model.FitMode
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.Keyframe
import com.zairvek.zaircut.core.model.MaskSettings
import com.zairvek.zaircut.core.model.MaskShape
import com.zairvek.zaircut.core.model.ProgressBarSettings
import com.zairvek.zaircut.core.model.ProgressBarStyle
import com.zairvek.zaircut.core.model.ProgressPoint
import com.zairvek.zaircut.core.model.RegionEffect
import com.zairvek.zaircut.core.model.RegionEffectType
import com.zairvek.zaircut.core.model.SpeedMode
import com.zairvek.zaircut.core.model.SpeedSettings
import com.zairvek.zaircut.core.model.TextAlign as ZAlign
import com.zairvek.zaircut.core.model.TransitionSpec
import com.zairvek.zaircut.core.model.VoiceEffect
import com.zairvek.zaircut.core.model.WatermarkPosition
import com.zairvek.zaircut.core.model.WatermarkSettings
import com.zairvek.zaircut.core.speed.SpeedMath
import com.zairvek.zaircut.core.speed.SpeedPresets
import com.zairvek.zaircut.core.template.ProjectTemplates
import com.zairvek.zaircut.core.template.TextTemplates
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.engine.MediaResolver
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.ColorRow
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LiveSlider
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.SectionTitle
import com.zairvek.zaircut.ui.common.ToggleRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.editor.EditorViewModel
import com.zairvek.zaircut.ui.home.Aspects
import com.zairvek.zaircut.ui.home.parseAspect
import kotlin.math.abs

private fun pct(v: Float) = "${(v * 100).toInt()} %"
private fun signed(v: Float) = (if (v > 0) "+" else "") + (v * 100).toInt()

/** Paneles de edición básica. Devuelve true si [id] es suyo. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun basicPanel(vm: EditorViewModel, id: String): Boolean {
    val p = vm.project.value ?: return true
    val sel = vm.selectedClip
    val c = sel?.second
    val lang = LocalLang.current
    when (id) {
        "speed" -> c?.let { SpeedPanel(vm, it) }
        "volume" -> c?.let { VolumePanel(vm, it) }
        "transform" -> c?.let { TransformPanel(vm, it) }
        "animation" -> c?.let { AnimationPanel(vm, it) }
        "keyframes" -> c?.let { KeyframesPanel(vm, it) }
        "crop" -> c?.let { CropPanel(vm, it) }
        "opacity" -> c?.let { c0 ->
            LiveSlider(t("Opacidad", "Opacity"), c0.visual.opacity, 0f..1f, 1f, format = ::pct, onLive = { v -> vm.liveClip(c0.id) { it.copy(visual = it.visual.copy(opacity = v)) } }) { vm.commit(Tr.t("Opacidad", "Opacity")) }
            // la mezcla solo existe para lo que se dibuja como gráfico: textos, stickers e imágenes superpuestas
            val canBlend = c0.kind == ClipKind.TEXT || c0.kind == ClipKind.STICKER || (c0.kind == ClipKind.IMAGE && sel?.first?.type != TrackType.MAIN)
            if (canBlend) {
                SectionTitle(t("Modo de mezcla", "Blend mode"))
                ChoiceChips(BlendMode.entries.map { it to blendName(it, lang) }, c0.visual.blend, { b -> vm.updateClip(Tr.t("Mezcla", "Blend"), c0.id) { it.copy(visual = it.visual.copy(blend = b)) } })
                if (c0.kind == ClipKind.IMAGE) Hint(t("Con una mezcla distinta de Normal, la imagen se dibuja como gráfico: no se le aplican recorte, filtros, efectos ni máscara.", "With a blend other than Normal the image is drawn as a graphic: crop, filters, effects and mask don't apply."))
            } else Hint(t("Los modos de mezcla están disponibles para textos, stickers e imágenes superpuestas. Los videos usan la opacidad.", "Blend modes are available for text, stickers and overlaid images. Videos use opacity."))
        }
        "mask" -> c?.let { MaskPanel(vm, it) }
        "chroma" -> c?.let { ChromaPanel(vm, it) }
        "color" -> c?.let { ColorPanel(vm, listOf(it.id), it.visual.color) }
        "adjust_all" -> ColorPanel(vm, p.tracks.flatMap { t -> t.clips.filter { it.kind == ClipKind.VIDEO || it.kind == ClipKind.IMAGE }.map { it.id } }, p.mainTrack.clips.firstOrNull()?.visual?.color ?: ColorAdjustments())
        "filter" -> c?.let { FilterPanel(vm, listOf(it.id), it.visual.filter) }
        "filters_all" -> FilterPanel(vm, p.tracks.flatMap { t -> t.clips.filter { it.kind == ClipKind.VIDEO || it.kind == ClipKind.IMAGE }.map { it.id } }, p.mainTrack.clips.firstOrNull()?.visual?.filter)
        "effects" -> c?.let { EffectsPanel(vm, it) }
        "mosaic" -> c?.let { MosaicPanel(vm, it) }
        "transition" -> c?.let { TransitionPanel(vm, it) }
        "effect_edit" -> c?.let { c0 ->
            val e = c0.effect ?: return true
            EffectGrid(e.effectId, vm) { fx -> vm.updateClip(Tr.t("Efecto", "Effect"), c0.id) { it.copy(effect = it.effect?.copy(effectId = fx)) } }
            LiveSlider(t("Intensidad", "Intensity"), e.intensity, 0f..1f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c0.id) { it.copy(effect = it.effect?.copy(intensity = v)) } }) { vm.commit(Tr.t("Intensidad", "Intensity")) }
            LiveSlider(t("Velocidad", "Speed"), e.params["speed"] ?: 0.5f, 0f..1f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c0.id) { it.copy(effect = it.effect?.copy(params = it.effect!!.params + ("speed" to v))) } }) { vm.commit(Tr.t("Velocidad", "Speed")) }
        }
        "sticker_color" -> c?.let { c0 ->
            val id0 = c0.sticker?.assetId ?: ""
            if (id0.startsWith("emoji:") || id0.startsWith("media:") || c0.sticker?.mediaId != null) Hint(t("Los emojis y las imágenes conservan sus propios colores.", "Emoji and images keep their own colors."))
            else ColorRow(t("Color", "Color"), c0.sticker?.tint ?: 0xFFFF3D6E, { col -> vm.updateClip(Tr.t("Color", "Color"), c0.id) { it.copy(sticker = it.sticker?.copy(tint = col)) } }, allowTransparent = false)
            LiveSlider(t("Tamaño", "Size"), c0.sticker?.size ?: 0.25f, 0.05f..1f, 0.25f, format = ::pct, onLive = { v -> vm.liveClip(c0.id) { it.copy(sticker = it.sticker?.copy(size = v)) } }) { vm.commit(Tr.t("Tamaño", "Size")) } }
        "edit_text" -> c?.let { TextEditPanel(vm, it) }
        "text_style" -> c?.let { TextStylePanel(vm, it) }
        "canvas" -> CanvasPanel(vm)
        "progress" -> ProgressPanel(vm)
        "cover" -> CoverPanel(vm)
        "watermark" -> WatermarkPanel(vm)
        "intro" -> IntroPanel(vm)
        "template_save" -> TemplateSavePanel(vm)
        "ducking" -> DuckingPanel(vm)
        "eq" -> c?.let { EqPanel(vm, it) }
        "voice_fx" -> c?.let { VoiceFxPanel(vm, it) }
        "loop_role" -> c?.let { c0 -> ChoiceChips(listOf(AudioRole.MUSIC to t("Música", "Music"), AudioRole.VOICE to t("Voz", "Voice"), AudioRole.EFFECTS to t("Efectos", "Effects"), AudioRole.AUTO to t("Automático", "Auto")), c0.audio.role, { r -> vm.updateClip(Tr.t("Papel", "Role"), c0.id) { it.copy(audio = it.audio.copy(role = r)) } })
            Hint(t("La música se atenúa mientras suena un clip marcado como voz (activa \"Mezcla\").", "Music is lowered while a clip marked as voice plays (enable \"Mix\").")) }
        "timeline_info" -> c?.let { DurationPanel(vm, it) }
        "repeat" -> c?.let { c0 ->
            var n by remember { mutableStateOf(2f) }
            LiveSlider(t("Repeticiones", "Repetitions"), n, 1f..10f, format = { "${it.toInt()}" }, onLive = { n = it }) { n = it }
            Button(onClick = { vm.edit(Tr.t("Repetir", "Repeat")) { pr -> TimelineOps.repeat(pr, c0.id, n.toInt()) }; vm.panel.value = null }, modifier = Modifier.padding(16.dp)) { Text(t("Repetir ${n.toInt()} veces", "Repeat ${n.toInt()} times")) }
        }
        "delete_range" -> c?.let { DeleteRangePanel(vm, it) }
        else -> return false
    }
    if (c == null && id in setOf("speed", "volume", "transform", "animation", "keyframes", "crop", "opacity", "mask", "chroma", "color", "filter", "effects", "mosaic", "transition", "effect_edit", "sticker_color", "edit_text", "text_style", "eq", "voice_fx", "loop_role", "timeline_info", "repeat", "delete_range"))
        Hint(t("Selecciona primero un elemento en la línea de tiempo.", "Select an item in the timeline first."))
    return true
}

fun blendName(b: BlendMode, lang: String): String = if (lang == "en") b.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() } else when (b) {
    BlendMode.NORMAL -> "Normal"; BlendMode.MULTIPLY -> "Multiplicar"; BlendMode.SCREEN -> "Trama"; BlendMode.OVERLAY -> "Superponer"
    BlendMode.DARKEN -> "Oscurecer"; BlendMode.LIGHTEN -> "Aclarar"; BlendMode.ADD -> "Sumar"; BlendMode.DIFFERENCE -> "Diferencia"
    BlendMode.SOFT_LIGHT -> "Luz suave"; BlendMode.HARD_LIGHT -> "Luz fuerte"; BlendMode.COLOR_DODGE -> "Sobreexponer"; BlendMode.COLOR_BURN -> "Subexponer"
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SpeedPanel(vm: EditorViewModel, c: Clip) {
    if (c.kind != ClipKind.VIDEO && c.kind != ClipKind.AUDIO) { Hint(t("Solo videos y audios admiten velocidad.", "Only video and audio support speed.")); return }
    val s = c.speed
    val src = c.source?.lengthUs ?: 0
    ChoiceChips(listOf(SpeedMode.CONSTANT to t("Uniforme", "Constant"), SpeedMode.CURVE to t("Curva", "Curve")), s.mode, { m ->
        vm.edit(Tr.t("Velocidad", "Speed")) { pr -> TimelineOps.setSpeed(pr, c.id, if (m == SpeedMode.CURVE) s.copy(mode = m, curve = s.curve.ifEmpty { SpeedPresets.all.first().points }) else s.copy(mode = m)) }
    })
    Text(t("Duración: ", "Duration: ") + TimeFormat.short(c.durationUs) + t("  (original ", "  (source ") + TimeFormat.short(src) + ")", Modifier.padding(16.dp, 8.dp), style = MaterialTheme.typography.bodyMedium)
    if (s.mode == SpeedMode.CONSTANT) {
        // escala logarítmica: 0.1x .. 100x
        val lv = kotlin.math.log10(s.rate.coerceIn(0.1f, 100f))
        LiveSlider(t("Velocidad", "Speed"), lv, -1f..2f, 0f, format = { "%.2fx".format(Math.pow(10.0, it.toDouble())) },
            hint = t("Menos de 1x es cámara lenta; más de 1x, cámara rápida.", "Below 1x is slow motion; above 1x, fast motion."),
            onLive = {}) { v -> vm.edit(Tr.t("Velocidad", "Speed")) { pr -> TimelineOps.setSpeed(pr, c.id, s.copy(rate = Math.pow(10.0, v.toDouble()).toFloat())) } }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.25f, 0.5f, 1f, 1.5f, 2f, 4f).forEach { r -> FilterChip(selected = s.rate == r, onClick = { vm.edit(Tr.t("Velocidad", "Speed")) { pr -> TimelineOps.setSpeed(pr, c.id, s.copy(rate = r)) } }, label = { Text("${r}x") }) }
        }
    } else {
        SectionTitle(t("Preajustes", "Presets"))
        ChoiceChips(SpeedPresets.all.map { it.id to (if (LocalLang.current == "en") it.nameEn else it.nameEs) }, s.curvePresetId, { pid ->
            val preset = SpeedPresets.byId(pid)!!
            vm.edit(Tr.t("Curva de velocidad", "Speed curve")) { pr -> TimelineOps.setSpeed(pr, c.id, s.copy(mode = SpeedMode.CURVE, curve = preset.points, curvePresetId = pid)) }
        })
        SectionTitle(t("Puntos de la curva (arrastra para editar, toca para añadir)", "Curve points (drag to edit, tap to add)"))
        SpeedCurveEditor(s.curve, onChange = { pts -> vm.liveClip(c.id) { it }; vm.edit(Tr.t("Curva", "Curve")) { pr -> TimelineOps.setSpeed(pr, c.id, s.copy(curve = pts, curvePresetId = null)) } })
    }
    ToggleRow(t("Conservar el tono", "Preserve pitch"), s.preservePitch, { v -> vm.edit(Tr.t("Tono", "Pitch")) { pr -> TimelineOps.setSpeed(pr, c.id, s.copy(preservePitch = v)) } },
        t("Al estirar o acelerar, la voz mantiene su tono (procesamiento local).", "When stretching or speeding up, voices keep their pitch (local processing)."))
}

@Composable
private fun SpeedCurveEditor(points: List<CurvePoint>, onChange: (List<CurvePoint>) -> Unit) {
    var pts by remember(points) { mutableStateOf(points.sortedBy { it.x }) }
    var dragging by remember { mutableStateOf(-1) }
    val accent = MaterialTheme.colorScheme.primary
    fun yOf(speed: Float, h: Float) = h - (kotlin.math.log10(speed.coerceIn(0.1f, 10f)) + 1f) / 2f * h
    fun speedOf(y: Float, h: Float) = Math.pow(10.0, ((h - y) / h * 2f - 1f).toDouble()).toFloat().coerceIn(0.1f, 10f)
    Canvas(Modifier.fillMaxWidth().height(160.dp).padding(horizontal = 16.dp).background(Color(0xFF1A1D24), RoundedCornerShape(8.dp))
        .pointerInput(Unit) {
            detectTapGestures(onTap = { o ->
                val np = CurvePoint((o.x / size.width).coerceIn(0f, 1f), speedOf(o.y, size.height.toFloat()))
                pts = (pts + np).sortedBy { it.x }; onChange(pts)
            }, onLongPress = { o ->
                val i = pts.indexOfFirst { abs(it.x * size.width - o.x) < 40 }
                if (i > 0 && i < pts.lastIndex) { pts = pts.filterIndexed { k, _ -> k != i }; onChange(pts) }
            })
        }
        .pointerInput(Unit) {
            detectDragGestures(onDragStart = { o -> dragging = pts.indexOfFirst { abs(it.x * size.width - o.x) < 48 && abs(yOf(it.speed, size.height.toFloat()) - o.y) < 60 } },
                onDragEnd = { if (dragging >= 0) onChange(pts); dragging = -1 }) { ch, _ ->
                val i = dragging
                if (i >= 0) {
                    val x = if (i == 0) 0f else if (i == pts.lastIndex) 1f else (ch.position.x / size.width).coerceIn(pts[i - 1].x + 0.01f, pts[i + 1].x - 0.01f)
                    pts = pts.toMutableList().also { it[i] = CurvePoint(x, speedOf(ch.position.y, size.height.toFloat())) }
                }
            }
        }) {
        val w = size.width; val h = size.height
        drawLine(Color(0x55FFFFFF), Offset(0f, yOf(1f, h)), Offset(w, yOf(1f, h)), 1.5f)
        val path = Path()
        pts.forEachIndexed { i, cp -> val x = cp.x * w; val y = yOf(cp.speed, h); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        drawPath(path, accent, style = Stroke(3.dp.toPx()))
        pts.forEach { cp -> drawCircle(Color.White, 8.dp.toPx(), Offset(cp.x * w, yOf(cp.speed, h))) }
    }
    Hint(t("Línea central = 1x. Arriba más rápido (hasta 10x), abajo más lento (hasta 0,1x). Mantén pulsado un punto para borrarlo.", "Middle line = 1x. Up is faster (to 10x), down slower (to 0.1x). Long-press a point to delete it."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VolumePanel(vm: EditorViewModel, c: Clip) {
    val a = c.audio
    ToggleRow(t("Silenciar", "Mute"), a.muted, { v -> vm.updateClip(Tr.t("Silenciar", "Mute"), c.id) { it.copy(audio = it.audio.copy(muted = v)) } })
    LiveSlider(t("Volumen", "Volume"), a.volume, 0f..2f, 1f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(audio = it.audio.copy(volume = v)) } }) { vm.commit(Tr.t("Volumen", "Volume")) }
    LiveSlider(t("Entrada gradual", "Fade in"), a.fadeInUs / 1e6f, 0f..(c.durationUs / 2e6f).coerceAtLeast(0.1f), 0f, format = { "%.1f s".format(it) }, onLive = { v -> vm.liveClip(c.id) { it.copy(audio = it.audio.copy(fadeInUs = (v * 1e6).toLong())) } }) { vm.commit(Tr.t("Fundido", "Fade")) }
    LiveSlider(t("Salida gradual", "Fade out"), a.fadeOutUs / 1e6f, 0f..(c.durationUs / 2e6f).coerceAtLeast(0.1f), 0f, format = { "%.1f s".format(it) }, onLive = { v -> vm.liveClip(c.id) { it.copy(audio = it.audio.copy(fadeOutUs = (v * 1e6).toLong())) } }) { vm.commit(Tr.t("Fundido", "Fade")) }
    Hint(t("Para curvas de volumen usa Keyframes → Volumen.", "For volume curves use Keyframes → Volume."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TransformPanel(vm: EditorViewModel, c: Clip) {
    val tf = c.visual.transform
    Hint(t("También puedes arrastrar, pellizcar y girar con dos dedos sobre la vista previa.", "You can also drag, pinch and rotate with two fingers on the preview."))
    LiveSlider(t("Posición horizontal", "Horizontal position"), tf.x, -0.5f..1.5f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(x = v))) } }) { vm.commit(Tr.t("Posición", "Position")) }
    LiveSlider(t("Posición vertical", "Vertical position"), tf.y, -0.5f..1.5f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(y = v))) } }) { vm.commit(Tr.t("Posición", "Position")) }
    LiveSlider(t("Escala", "Scale"), tf.scale, 0.05f..4f, 1f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(scale = v))) } }) { vm.commit(Tr.t("Escala", "Scale")) }
    LiveSlider(t("Rotación", "Rotation"), tf.rotation, -180f..180f, 0f, format = { "${it.toInt()}°" }, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(rotation = v))) } }) { vm.commit(Tr.t("Rotación", "Rotation")) }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { vm.updateClip(Tr.t("Voltear", "Flip"), c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(flipH = !it.visual.transform.flipH))) } }) { Text(t("Voltear ↔", "Flip ↔")) }
        OutlinedButton(onClick = { vm.updateClip(Tr.t("Voltear", "Flip"), c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(flipV = !it.visual.transform.flipV))) } }) { Text(t("Voltear ↕", "Flip ↕")) }
        OutlinedButton(onClick = { vm.updateClip(Tr.t("Girar 90°", "Rotate 90°"), c.id) { it.copy(visual = it.visual.copy(transform = it.visual.transform.copy(rotation = (it.visual.transform.rotation + 90f) % 360f))) } }) { Text("90°") }
    }
    if (c.kind == ClipKind.VIDEO || c.kind == ClipKind.IMAGE) {
        SectionTitle(t("Encaje en el lienzo", "Fit to canvas"))
        ChoiceChips(listOf(FitMode.FIT to t("Encajar", "Fit"), FitMode.FILL to t("Rellenar", "Fill")), c.visual.fit, { f -> vm.updateClip(Tr.t("Encaje", "Fit"), c.id) { it.copy(visual = it.visual.copy(fit = f)) } })
    }
    TextButton(onClick = { vm.updateClip(Tr.t("Restablecer", "Reset"), c.id) { it.copy(visual = it.visual.copy(transform = com.zairvek.zaircut.core.model.Transform(scale = if (vm.selectedClip?.first?.type?.name == "OVERLAY") 0.5f else 1f))) } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Restablecer transformación", "Reset transform")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AnimationPanel(vm: EditorViewModel, c: Clip) {
    val lang = LocalLang.current
    var cat by remember { mutableStateOf(AnimCategory.IN) }
    ChoiceChips(listOf(AnimCategory.IN to t("Entrada", "In"), AnimCategory.OUT to t("Salida", "Out"), AnimCategory.LOOP to t("Continua", "Loop")), cat, { cat = it })
    val all = when (cat) { AnimCategory.IN -> AnimationCatalog.inPresets; AnimCategory.OUT -> AnimationCatalog.outPresets; AnimCategory.LOOP -> AnimationCatalog.loopPresets }
    // solo las animaciones que el motor dibuja para este tipo: escribir letra a letra es de textos y el
    // desenfoque solo se aplica a videos e imágenes (en textos y stickers se quedaba en un simple fundido)
    val graphic = c.kind == ClipKind.TEXT || c.kind == ClipKind.STICKER
    val list = all.filter { a -> (!a.id.contains("typewriter") || c.kind == ClipKind.TEXT) && (!a.id.contains("blur") || !graphic) }
    val current = when (cat) { AnimCategory.IN -> c.animation.inAnim; AnimCategory.OUT -> c.animation.outAnim; AnimCategory.LOOP -> c.animation.loopAnim }
    val frame = (if (c.kind == ClipKind.VIDEO || c.kind == ClipKind.IMAGE) rememberPlayheadFrame(vm, c) else null).let { f -> remember(f?.first) { f?.second?.asImageBitmap() } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnimationTile(t("Ninguna", "None"), null, frame, current == null) { setAnim(vm, c, cat, null) }
        list.forEach { a -> AnimationTile(if (lang == "en") a.nameEn else a.nameEs, a, frame, current?.id == a.id) { setAnim(vm, c, cat, AnimationRef(a.id, current?.durationUs ?: if (cat == AnimCategory.LOOP) 1_200_000 else 500_000)) } }
    }
    current?.let { ref ->
        LiveSlider(t("Duración", "Duration"), ref.durationUs / 1e6f, 0.1f..(c.durationUs / 1e6f).coerceAtLeast(0.2f), format = { "%.1f s".format(it) }, onLive = {}) { v -> setAnim(vm, c, cat, ref.copy(durationUs = (v * 1e6).toLong())) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun setAnim(vm: EditorViewModel, c: Clip, cat: AnimCategory, ref: AnimationRef?) = vm.updateClip(Tr.t("Animación", "Animation"), c.id) {
    it.copy(animation = when (cat) { AnimCategory.IN -> it.animation.copy(inAnim = ref); AnimCategory.OUT -> it.animation.copy(outAnim = ref); AnimCategory.LOOP -> it.animation.copy(loopAnim = ref) })
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun KeyframesPanel(vm: EditorViewModel, c: Clip) {
    val local = (vm.position.value - c.startUs).coerceIn(0, c.durationUs)
    val k = c.visual.keyframes
    Hint(t("Los keyframes guardan un valor en un instante; entre ellos el valor cambia con la curva elegida. Con el modo keyframe activo, mover o escalar en la vista previa crea keyframes.", "Keyframes store a value at a moment; between them it changes with the chosen curve. With keyframe mode on, moving or scaling in the preview creates keyframes."))
    ToggleRow(t("Modo keyframe", "Keyframe mode"), vm.keyframeMode.value, { vm.keyframeMode.value = it })
    Text(t("Cursor en ", "Playhead at ") + TimeFormat.short(local) + t(" del clip", " in the clip"), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodyMedium)
    // solo los canales que el motor usa para este tipo de elemento
    val visual = c.kind != ClipKind.AUDIO
    val hasColor = c.kind == ClipKind.VIDEO || c.kind == ClipKind.IMAGE
    val hasSound = c.kind == ClipKind.VIDEO || c.kind == ClipKind.AUDIO
    val channels = (if (visual) listOf("x" to t("Posición X", "Position X"), "y" to t("Posición Y", "Position Y"), "scale" to t("Escala", "Scale"), "rotation" to t("Rotación", "Rotation"), "opacity" to t("Opacidad", "Opacity")) else emptyList()) +
        (if (hasColor) listOf("color.amount" to t("Intensidad de color/filtro", "Color/filter amount")) else emptyList()) +
        (if (hasSound) listOf("volume" to t("Volumen", "Volume")) else emptyList()) +
        c.visual.effects.map { "effect.${it.id}.intensity" to (t("Efecto ", "Effect ") + (Effects.byId(it.effectId)?.let { d -> if (LocalLang.current == "en") d.nameEn else d.nameEs } ?: it.effectId)) } +
        (if (c.visual.mask != null) listOf("mask.width" to t("Ancho de máscara", "Mask width"), "mask.x" to t("Máscara X", "Mask X"), "mask.feather" to t("Suavizado de máscara", "Mask feather")) else emptyList())
    channels.forEach { (ch, name) ->
        val frames = when (ch) { "x" -> k.x; "y" -> k.y; "scale" -> k.scale; "rotation" -> k.rotation; "opacity" -> k.opacity; "volume" -> c.audio.volumeKeyframes; else -> k.extra[ch] ?: emptyList() }
        val base = when (ch) { "x" -> c.visual.transform.x; "y" -> c.visual.transform.y; "scale" -> c.visual.transform.scale; "rotation" -> c.visual.transform.rotation; "opacity" -> c.visual.opacity; "volume" -> c.audio.volume; "color.amount" -> 1f; else -> 0.5f }
        val cur = KeyframeMath.evaluate(frames, local, base)
        val range = when (ch) { "rotation" -> -360f..360f; "scale" -> 0.05f..4f; "x", "y" -> -0.5f..1.5f; "volume" -> 0f..2f; else -> 0f..1f }
        val at = frames.firstOrNull { abs(it.timeUs - local) < 40_000 }
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            LiveSlider("$name  ◆${frames.size}", cur, range, format = { if (ch == "rotation") "${it.toInt()}°" else "%.2f".format(it) }, onLive = { v -> vm.liveClip(c.id) { setChannel(it, ch, KeyframeMath.upsert(getChannel(it, ch), Keyframe(local, v, at?.easing ?: Easing.EASE_IN_OUT))) } }) { vm.commit(Tr.t("Keyframe", "Keyframe")) }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (at != null) {
                    Easing.entries.forEach { e -> FilterChip(selected = at.easing == e, onClick = { vm.updateClip(Tr.t("Curva", "Easing"), c.id) { setChannel(it, ch, getChannel(it, ch).map { kf -> if (abs(kf.timeUs - local) < 40_000) kf.copy(easing = e) else kf }) } }, label = { Text(easingName(e)) }) }
                    TextButton(onClick = { vm.updateClip(Tr.t("Quitar keyframe", "Remove keyframe"), c.id) { setChannel(it, ch, KeyframeMath.remove(getChannel(it, ch), local, 40_000)) } }) { Text(t("Quitar", "Remove")) }
                }
                if (frames.isNotEmpty()) {
                    TextButton(onClick = { frames.lastOrNull { it.timeUs < local - 40_000 }?.let { vm.seek(c.startUs + it.timeUs) } }) { Text("◀◆") }
                    TextButton(onClick = { frames.firstOrNull { it.timeUs > local + 40_000 }?.let { vm.seek(c.startUs + it.timeUs) } }) { Text("◆▶") }
                    TextButton(onClick = { vm.updateClip(Tr.t("Borrar keyframes", "Clear keyframes"), c.id) { setChannel(it, ch, emptyList()) } }) { Text(t("Borrar todos", "Clear all")) }
                }
            }
        }
    }
}

private fun easingName(e: Easing) = when (e) { Easing.LINEAR -> "Lineal"; Easing.EASE_IN -> "Entrada suave"; Easing.EASE_OUT -> "Salida suave"; Easing.EASE_IN_OUT -> "Suave"; Easing.HOLD -> "Mantener"; Easing.BOUNCE -> "Rebote"; Easing.ELASTIC -> "Elástica"; Easing.BACK -> "Retroceso" }

fun getChannel(c: Clip, ch: String): List<Keyframe> = when (ch) {
    "x" -> c.visual.keyframes.x; "y" -> c.visual.keyframes.y; "scale" -> c.visual.keyframes.scale; "rotation" -> c.visual.keyframes.rotation
    "opacity" -> c.visual.keyframes.opacity; "volume" -> c.audio.volumeKeyframes; else -> c.visual.keyframes.extra[ch] ?: emptyList()
}

fun setChannel(c: Clip, ch: String, f: List<Keyframe>): Clip {
    val k = c.visual.keyframes
    return when (ch) {
        "x" -> c.copy(visual = c.visual.copy(keyframes = k.copy(x = f)))
        "y" -> c.copy(visual = c.visual.copy(keyframes = k.copy(y = f)))
        "scale" -> c.copy(visual = c.visual.copy(keyframes = k.copy(scale = f)))
        "rotation" -> c.copy(visual = c.visual.copy(keyframes = k.copy(rotation = f)))
        "opacity" -> c.copy(visual = c.visual.copy(keyframes = k.copy(opacity = f)))
        "volume" -> c.copy(audio = c.audio.copy(volumeKeyframes = f))
        else -> c.copy(visual = c.visual.copy(keyframes = k.copy(extra = if (f.isEmpty()) k.extra - ch else k.extra + (ch to f))))
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CropPanel(vm: EditorViewModel, c: Clip) {
    val cr = c.visual.crop
    val asset0 = vm.current.asset(c.source?.mediaId)
    val fa0 = asset0?.let { it.displayWidth.toFloat() / it.displayHeight.coerceAtLeast(1) } ?: 1f
    val opts = listOf("orig" to t("Original", "Original"), "9:16" to "9:16", "16:9" to "16:9", "1:1" to "1:1", "4:5" to "4:5", "4:3" to "4:3")
    // proporción del recorte actual, para marcar la opción que coincide (los deslizadores dan recortes libres)
    val full = cr.left <= 0.001f && cr.top <= 0.001f && cr.right >= 0.999f && cr.bottom >= 0.999f
    val curAspect = (cr.right - cr.left) * fa0 / (cr.bottom - cr.top).coerceAtLeast(0.001f)
    val selected = if (full) "orig" else opts.drop(1).firstOrNull { (a, _) -> val (aw, ah) = parseAspect(a); abs(aw.toFloat() / ah - curAspect) < 0.01f }?.first
    ChoiceChips(opts, selected, { a ->
        val crop = if (a == "orig") CropRect(0f, 0f, 1f, 1f) else {
            val (aw, ah) = parseAspect(a)
            val target = aw.toFloat() / ah
            if (fa0 > target) { val w = target / fa0; CropRect((1 - w) / 2, 0f, (1 + w) / 2, 1f) } else { val h = fa0 / target; CropRect(0f, (1 - h) / 2, 1f, (1 + h) / 2) }
        }
        vm.updateClip(Tr.t("Recortar", "Crop"), c.id) { it.copy(visual = it.visual.copy(crop = crop)) }
    })
    Hint(t("Los deslizadores recortan cada borde por separado (recorte libre).", "The sliders crop each edge separately (free crop)."))
    listOf(Triple(t("Izquierda", "Left"), cr.left, 0), Triple(t("Arriba", "Top"), cr.top, 1), Triple(t("Derecha", "Right"), 1f - cr.right, 2), Triple(t("Abajo", "Bottom"), 1f - cr.bottom, 3)).forEach { (name, v, i) ->
        LiveSlider(name, v, 0f..0.45f, 0f, format = ::pct, onLive = { nv -> vm.liveClip(c.id) { cl -> val r = cl.visual.crop; cl.copy(visual = cl.visual.copy(crop = when (i) { 0 -> r.copy(left = nv); 1 -> r.copy(top = nv); 2 -> r.copy(right = 1f - nv); else -> r.copy(bottom = 1f - nv) })) } }) { vm.commit(Tr.t("Recortar", "Crop")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MaskPanel(vm: EditorViewModel, c: Clip) {
    val m = c.visual.mask
    val shapes = listOf(null to t("Ninguna", "None"), MaskShape.RECTANGLE to t("Rectángulo", "Rectangle"), MaskShape.ELLIPSE to t("Círculo", "Circle"), MaskShape.LINEAR to t("Lineal", "Linear"),
        MaskShape.MIRROR to t("Espejo", "Mirror"), MaskShape.HEART to t("Corazón", "Heart"), MaskShape.STAR to t("Estrella", "Star"), MaskShape.BRUSH to t("Pincel", "Brush"))
    ChoiceChips(shapes, m?.shape, { s -> vm.updateClip(Tr.t("Máscara", "Mask"), c.id) { it.copy(visual = it.visual.copy(mask = s?.let { sh -> (it.visual.mask ?: MaskSettings()).copy(shape = sh) })) } })
    if (m == null) return
    fun upd(label: String = "", f: (MaskSettings) -> MaskSettings) = vm.liveClip(c.id) { it.copy(visual = it.visual.copy(mask = it.visual.mask?.let(f))) }
    if (m.shape == MaskShape.BRUSH) {
        BrushMaskEditor(vm, c, m, onStrokes = { s -> vm.updateClip(Tr.t("Pincel", "Brush"), c.id) { it.copy(visual = it.visual.copy(mask = it.visual.mask?.copy(strokes = s))) } })
    } else {
        LiveSlider(t("Centro X", "Center X"), m.centerX, 0f..1f, 0.5f, format = ::pct, onLive = { v -> upd { it.copy(centerX = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
        LiveSlider(t("Centro Y", "Center Y"), m.centerY, 0f..1f, 0.5f, format = ::pct, onLive = { v -> upd { it.copy(centerY = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
        // cada forma usa solo algunas medidas (ver maskAlpha en Shaders.kt)
        when (m.shape) {
            MaskShape.RECTANGLE, MaskShape.ELLIPSE -> {
                LiveSlider(t("Ancho", "Width"), m.width, 0.02f..2f, 0.6f, format = ::pct, onLive = { v -> upd { it.copy(width = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
                LiveSlider(t("Alto", "Height"), m.height, 0.02f..2f, 0.6f, format = ::pct, onLive = { v -> upd { it.copy(height = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
            }
            MaskShape.MIRROR -> LiveSlider(t("Grosor de la franja", "Band thickness"), m.height, 0.02f..2f, 0.6f, format = ::pct, onLive = { v -> upd { it.copy(height = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
            MaskShape.HEART, MaskShape.STAR -> LiveSlider(t("Tamaño", "Size"), m.height, 0.02f..2f, 0.6f, format = ::pct, onLive = { v -> upd { it.copy(height = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
            else -> {} // lineal: solo posición y giro
        }
        LiveSlider(t("Rotación", "Rotation"), m.rotation, -180f..180f, 0f, format = { "${it.toInt()}°" }, onLive = { v -> upd { it.copy(rotation = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
        if (m.shape == MaskShape.RECTANGLE) LiveSlider(t("Esquinas redondeadas", "Rounded corners"), m.roundness, 0f..1f, 0f, format = ::pct, onLive = { v -> upd { it.copy(roundness = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
    }
    if (m.shape != MaskShape.BRUSH) LiveSlider(t("Suavizado del borde", "Edge feather"), m.feather, 0f..1f, 0.05f, format = ::pct, onLive = { v -> upd { it.copy(feather = v) } }) { vm.commit(Tr.t("Máscara", "Mask")) }
    ToggleRow(t("Invertir", "Invert"), m.invert, { v -> vm.updateClip(Tr.t("Máscara", "Mask"), c.id) { it.copy(visual = it.visual.copy(mask = it.visual.mask?.copy(invert = v))) } })
}

/** Lienzo para dibujar la máscara a mano sobre el fotograma del clip en el cursor. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BrushMaskEditor(vm: EditorViewModel, c: Clip, m: MaskSettings, onStrokes: (List<com.zairvek.zaircut.core.model.BrushStroke>) -> Unit) {
    var radius by remember { mutableStateOf(0.05f) }
    var erase by remember { mutableStateOf(false) }
    var current by remember { mutableStateOf<List<Float>>(emptyList()) }
    var frame by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    LaunchedEffect(c.id) {
        val a = vm.current.asset(c.source?.mediaId) ?: return@LaunchedEffect
        val local = (vm.position.value - c.startUs).coerceIn(0, c.durationUs)
        frame = withContext(Dispatchers.IO) { framePreview(vm, a, (c.source?.inUs ?: 0) + local, 640) }?.asImageBitmap()
    }
    ChoiceChips(listOf(false to t("Pintar", "Paint"), true to t("Borrar", "Erase")), erase, { erase = it })
    LiveSlider(t("Tamaño del pincel", "Brush size"), radius, 0.01f..0.2f, 0.05f, format = ::pct, onLive = { radius = it }) { radius = it }
    val fr = frame
    val aspect = fr?.let { it.width.toFloat() / it.height } ?: (16f / 9f)
    Canvas(Modifier.padding(horizontal = 16.dp).fillMaxWidth().heightIn(max = 300.dp).aspectRatio(aspect, matchHeightConstraintsFirst = aspect < 1f).background(Color(0xFF30333C), RoundedCornerShape(8.dp))
        .pointerInput(erase, radius) {
            detectDragGestures(onDragStart = { o -> current = listOf(o.x / size.width, o.y / size.height) }, onDragEnd = {
                if (current.size >= 2) onStrokes(m.strokes + com.zairvek.zaircut.core.model.BrushStroke(current, radius, erase)); current = emptyList()
            }) { ch, _ -> current = current + listOf((ch.position.x / size.width).coerceIn(0f, 1f), (ch.position.y / size.height).coerceIn(0f, 1f)) }
        }) {
        fr?.let { drawImage(it, dstSize = androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) }
        val all = m.strokes + if (current.isNotEmpty()) listOf(com.zairvek.zaircut.core.model.BrushStroke(current, radius, erase)) else emptyList()
        for (s in all) {
            val path = Path()
            var i = 0
            while (i + 1 < s.points.size) { val x = s.points[i] * size.width; val y = s.points[i + 1] * size.height; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y); i += 2 }
            drawPath(path, if (s.erase) Color(0xFF30333C).copy(alpha = 0.75f) else Color(0xFFFF3D6E).copy(alpha = 0.55f), style = Stroke(s.radius * 2 * size.width, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
    }
    Row(Modifier.padding(horizontal = 8.dp)) { TextButton(onClick = { onStrokes(m.strokes.dropLast(1)) }) { Text(t("Deshacer trazo", "Undo stroke")) }; TextButton(onClick = { onStrokes(emptyList()) }) { Text(t("Borrar todo", "Clear")) } }
    Hint(t("Lo pintado en rosa queda visible; el resto del clip se oculta.", "The area painted pink stays visible; the rest of the clip is hidden."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ChromaPanel(vm: EditorViewModel, c: Clip) {
    val ch = c.visual.chroma
    ToggleRow(t("Activar chroma", "Enable chroma key"), ch != null, { on -> vm.updateClip(Tr.t("Chroma", "Chroma"), c.id) { it.copy(visual = it.visual.copy(chroma = if (on) ChromaKeySettings() else null)) } })
    if (ch == null) return
    SectionTitle(t("Color a quitar", "Key color"))
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(0x00FF00L to t("Verde", "Green"), 0x0000FFL to t("Azul", "Blue"), 0x00B140L to t("Verde croma", "Chroma green"), 0xFFFFFFL to t("Blanco", "White"), 0x000000L to t("Negro", "Black")).forEach { (col, name) ->
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { vm.updateClip(Tr.t("Chroma", "Chroma"), c.id) { it.copy(visual = it.visual.copy(chroma = it.visual.chroma?.copy(keyColor = col))) } }) {
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(50)).background(Color((0xFF000000 or col).toInt())).border(if (ch.keyColor == col) 3.dp else 1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(50)))
                Text(name, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
    Hint(t("Para elegir otro color, usa el cuentagotas: toca \"Tomar del cursor\" con el fondo visible en la vista previa.", "To pick another color use the eyedropper: tap \"Sample at playhead\" with the background visible."))
    TextButton(onClick = { sampleKeyColor(vm, c) }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Tomar del cursor (esquina superior izquierda)", "Sample at playhead (top-left corner)")) }
    LiveSlider(t("Intensidad", "Strength"), ch.strength, 0f..1f, 0.35f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(chroma = it.visual.chroma?.copy(strength = v))) } }) { vm.commit(Tr.t("Chroma", "Chroma")) }
    LiveSlider(t("Suavizado", "Softness"), ch.softness, 0f..1f, 0.1f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(chroma = it.visual.chroma?.copy(softness = v))) } }) { vm.commit(Tr.t("Chroma", "Chroma")) }
    LiveSlider(t("Quitar reflejo de color", "Spill removal"), ch.spill, 0f..1f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(chroma = it.visual.chroma?.copy(spill = v))) } }) { vm.commit(Tr.t("Chroma", "Chroma")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun sampleKeyColor(vm: EditorViewModel, c: Clip) {
    vm.runTask(Tr.t("Tomando color", "Sampling color"), cancellable = false) { _ ->
        val p = vm.current
        val a = p.asset(c.source?.mediaId) ?: return@runTask
        val bmp = if (a.kind.name == "IMAGE") vm.resolver.bitmap(a, 256) else {
            val r = android.media.MediaMetadataRetriever()
            try { r.setDataSource(vm.getApplication(), vm.resolver.uriFor(a)); r.getScaledFrameAtTime((c.source?.inUs ?: 0) + (vm.position.value - c.startUs).coerceAtLeast(0), android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 256, 256) } finally { r.release() }
        } ?: return@runTask
        // media de la esquina superior izquierda (suele ser fondo)
        var r = 0L; var g = 0L; var b = 0L; var n = 0
        for (y in 2 until bmp.height / 6) for (x in 2 until bmp.width / 6) { val px = bmp.getPixel(x, y); r += (px shr 16) and 0xFF; g += (px shr 8) and 0xFF; b += px and 0xFF; n++ }
        if (n == 0) return@runTask
        val col = ((r / n) shl 16) or ((g / n) shl 8) or (b / n)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { vm.updateClip(Tr.t("Chroma", "Chroma"), c.id) { it.copy(visual = it.visual.copy(chroma = (it.visual.chroma ?: ChromaKeySettings()).copy(keyColor = col))) } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun ColorPanel(vm: EditorViewModel, ids: List<String>, current: ColorAdjustments) {
    if (ids.isEmpty()) { Hint(t("No hay clips visuales.", "No visual clips.")); return }
    val multi = ids.size > 1
    fun live(f: (ColorAdjustments) -> ColorAdjustments) = vm.live { p -> ids.fold(p) { acc, id -> acc.findClip(id)?.let { (_, cl) -> TimelineOps.replaceClip(acc, cl.copy(visual = cl.visual.copy(color = f(cl.visual.color)))) } ?: acc } }
    val label = Tr.t("Ajustes de color", "Color adjustments")
    if (multi) Hint(t("Se aplica a ${ids.size} clips.", "Applies to ${ids.size} clips."))
    ToggleRow(t("Ajustes activos", "Adjustments on"), current.enabled, { v -> live { it.copy(enabled = v) }; vm.commit(label) }, t("Desactívalos para comparar antes y después.", "Turn off to compare before and after."))
    SectionTitle(t("Automático", "Auto"))
    Row(Modifier.padding(horizontal = 12.dp)) {
        OutlinedButton(onClick = { autoColor(vm, ids) }) { Text(t("Corrección automática", "Auto correct")) }
    }
    if (current.auto != null) LiveSlider(t("Intensidad automática", "Auto amount"), current.autoAmount, 0f..1f, 1f, format = ::pct, onLive = { v -> live { it.copy(autoAmount = v) } }) { vm.commit(label) }
    SectionTitle(t("Luz", "Light"))
    data class S(val name: String, val get: (ColorAdjustments) -> Float, val set: (ColorAdjustments, Float) -> ColorAdjustments)
    val sliders = listOf(
        S(t("Exposición", "Exposure"), { it.exposure }, { a, v -> a.copy(exposure = v) }), S(t("Brillo", "Brightness"), { it.brightness }, { a, v -> a.copy(brightness = v) }),
        S(t("Contraste", "Contrast"), { it.contrast }, { a, v -> a.copy(contrast = v) }), S(t("Luces", "Highlights"), { it.highlights }, { a, v -> a.copy(highlights = v) }),
        S(t("Sombras", "Shadows"), { it.shadows }, { a, v -> a.copy(shadows = v) }), S(t("Blancos", "Whites"), { it.whites }, { a, v -> a.copy(whites = v) }), S(t("Negros", "Blacks"), { it.blacks }, { a, v -> a.copy(blacks = v) }),
    )
    sliders.forEach { s -> LiveSlider(s.name, s.get(current), -1f..1f, 0f, format = ::signed, onLive = { v -> live { s.set(it, v) } }) { vm.commit(label) } }
    SectionTitle(t("Color", "Color"))
    listOf(
        S(t("Saturación", "Saturation"), { it.saturation }, { a, v -> a.copy(saturation = v) }), S(t("Intensidad de color", "Vibrance"), { it.vibrance }, { a, v -> a.copy(vibrance = v) }),
        S(t("Temperatura", "Temperature"), { it.temperature }, { a, v -> a.copy(temperature = v) }), S(t("Matiz", "Tint"), { it.tint }, { a, v -> a.copy(tint = v) }),
    ).forEach { s -> LiveSlider(s.name, s.get(current), -1f..1f, 0f, format = ::signed, onLive = { v -> live { s.set(it, v) } }) { vm.commit(label) } }
    SectionTitle(t("Detalle", "Detail"))
    LiveSlider(t("Nitidez", "Sharpen"), current.sharpen, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(sharpen = v) } }) { vm.commit(label) }
    LiveSlider(t("Viñeta", "Vignette"), current.vignette, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(vignette = v) } }) { vm.commit(label) }
    LiveSlider(t("Grano", "Grain"), current.grain, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(grain = v) } }) { vm.commit(label) }
    LiveSlider(t("Desvanecido", "Fade"), current.fade, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(fade = v) } }) { vm.commit(label) }
    SectionTitle("HSL")
    var hue by remember { mutableStateOf(0) }
    val hueNames = listOf(t("Rojos", "Reds"), t("Naranjas", "Oranges"), t("Amarillos", "Yellows"), t("Verdes", "Greens"), t("Cianes", "Cyans"), t("Azules", "Blues"), t("Morados", "Purples"), t("Magentas", "Magentas"))
    ChoiceChips(hueNames.mapIndexed { i, n -> i to n }, hue, { hue = it })
    listOf(t("Tono", "Hue") to 0, t("Saturación", "Saturation") to 1, t("Luminosidad", "Luminance") to 2).forEach { (n, k) ->
        LiveSlider(n, current.hsl[hue * 3 + k], -1f..1f, 0f, format = ::signed, onLive = { v -> live { a -> a.copy(hsl = a.hsl.toMutableList().also { it[hue * 3 + k] = v }) } }) { vm.commit(label) }
    }
    SectionTitle(t("Preajustes", "Presets"))
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { ColorPresets.save(vm.getApplication(), current) ; vm.message.value = Tr.t("Preajuste guardado", "Preset saved") }) { Text(t("Guardar preajuste", "Save preset")) }
        OutlinedButton(onClick = { ColorPresets.load(vm.getApplication())?.let { pre -> live { pre }; vm.commit(label) } }) { Text(t("Aplicar guardado", "Apply saved")) }
        OutlinedButton(onClick = { live { ColorAdjustments() }; vm.commit(label) }) { Text(t("Restablecer", "Reset")) }
    }
    SectionTitle(t("Transferir paleta", "Transfer palette"))
    PaletteTransferRow(vm, ids)
}

/** Preajuste de color guardado por el usuario (uno, en preferencias). */
object ColorPresets {
    fun save(ctx: android.content.Context, a: ColorAdjustments) = ctx.getSharedPreferences("color_presets", 0).edit().putString("last", com.zairvek.zaircut.core.model.ProjectJson.json.encodeToString(ColorAdjustments.serializer(), a)).apply()
    fun load(ctx: android.content.Context): ColorAdjustments? = ctx.getSharedPreferences("color_presets", 0).getString("last", null)?.let { runCatching { com.zairvek.zaircut.core.model.ProjectJson.json.decodeFromString(ColorAdjustments.serializer(), it) }.getOrNull() }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun autoColor(vm: EditorViewModel, ids: List<String>) = vm.runTask(Tr.t("Analizando color", "Analyzing color")) { prog ->
    val p = vm.current
    val results = HashMap<String, com.zairvek.zaircut.core.model.ColorAdjustmentsDelta>()
    ids.forEachIndexed { i, id ->
        val c = p.findClip(id)?.second ?: return@forEachIndexed
        val a = p.asset(c.source?.mediaId) ?: return@forEachIndexed
        val bmp = framePreview(vm, a, (c.source?.inUs ?: 0) + (c.source?.lengthUs ?: 0) / 2) ?: return@forEachIndexed
        val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
        results[id] = com.zairvek.zaircut.core.color.ColorMath.autoCorrect(px)
        prog((i + 1f) / ids.size, "")
    }
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
        vm.edit(Tr.t("Color automático", "Auto color")) { pr -> results.entries.fold(pr) { acc, (id, d) -> TimelineOps.updateClip(acc, id) { it.copy(visual = it.visual.copy(color = it.visual.color.copy(auto = d, autoAmount = 1f))) } } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
fun framePreview(vm: EditorViewModel, a: com.zairvek.zaircut.core.model.MediaAsset, sourceUs: Long, size: Int = 160): android.graphics.Bitmap? =
    if (a.kind.name == "IMAGE") vm.resolver.bitmap(a, size) else {
        val r = android.media.MediaMetadataRetriever()
        try { r.setDataSource(vm.getApplication(), vm.resolver.uriFor(a)); r.getScaledFrameAtTime(sourceUs, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size, size) } catch (e: Exception) { null } finally { r.release() }
    }

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun PaletteTransferRow(vm: EditorViewModel, ids: List<String>) {
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.runTask(Tr.t("Transfiriendo paleta", "Transferring palette")) { _ ->
            val ref = com.zairvek.zaircut.engine.MediaResolverLite.decode(vm.getApplication(), uri, 200) ?: return@runTask
            val rp = IntArray(ref.width * ref.height); ref.getPixels(rp, 0, ref.width, 0, 0, ref.width, ref.height)
            val target = com.zairvek.zaircut.core.color.ColorMath.labStats(rp)
            val p = vm.current
            val updates = HashMap<String, String>()
            for (id in ids) {
                val c = p.findClip(id)?.second ?: continue
                val a = p.asset(c.source?.mediaId) ?: continue
                val bmp = framePreview(vm, a, (c.source?.inUs ?: 0) + (c.source?.lengthUs ?: 0) / 2, 200) ?: continue
                val px = IntArray(bmp.width * bmp.height); bmp.getPixels(px, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                val lut = com.zairvek.zaircut.core.color.ColorMath.paletteTransferLut(com.zairvek.zaircut.core.color.ColorMath.labStats(px), target, 33)
                val f = java.io.File(vm.files.derived, "palette_${id}_${System.currentTimeMillis()}.cube")
                f.writeText(lut.toCube("Paleta"))
                updates[id] = vm.files.rel(f)
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                vm.edit(Tr.t("Transferir paleta", "Transfer palette")) { pr -> updates.entries.fold(pr) { acc, (id, path) -> TimelineOps.updateClip(acc, id) { it.copy(visual = it.visual.copy(color = it.visual.color.copy(paletteLutPath = path, paletteAmount = 0.8f))) } } }
            }
        }
    }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(t("Elegir imagen de referencia", "Pick reference image")) }
        OutlinedButton(onClick = { vm.edit(Tr.t("Quitar paleta", "Remove palette")) { pr -> ids.fold(pr) { acc, id -> TimelineOps.updateClip(acc, id) { it.copy(visual = it.visual.copy(color = it.visual.color.copy(paletteLutPath = null))) } } } }) { Text(t("Quitar", "Remove")) }
    }
    Hint(t("Copia los tonos y el contraste de una foto (transferencia estadística en espacio Lab, local).", "Copies tones and contrast from a photo (statistical Lab transfer, local)."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun FilterPanel(vm: EditorViewModel, ids: List<String>, current: FilterRef?) {
    val lang = LocalLang.current
    var cat by remember { mutableStateOf("natural") }
    val favorites = vm.container.library.favorites.value
    val luts = vm.container.library.luts()
    val label = Tr.t("Filtro", "Filter")
    fun apply(f: FilterRef?) = vm.edit(label) { pr -> ids.fold(pr) { acc, id -> TimelineOps.updateClip(acc, id) { it.copy(visual = it.visual.copy(filter = f)) } } }
    ChoiceChips(Filters.categories.map { (id, n) -> id to (if (lang == "en") n.second else n.first) } + listOf("fav" to t("Favoritos", "Favorites"), "lut" to "LUT"), cat, { cat = it })
    val base = rememberPlayheadFrame(vm, ids.singleOrNull()?.let { vm.current.findClip(it)?.second })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterTile(t("Ninguno", "None"), current == null, null, base) { apply(null) }
        val list = when (cat) { "fav" -> Filters.all.filter { "filter:${it.id}" in favorites }; "lut" -> emptyList(); else -> Filters.all.filter { it.category == cat } }
        list.forEach { f -> FilterTile(if (lang == "en") f.nameEn else f.nameEs, current?.id == f.id, f.fn, base, onLong = { vm.container.library.toggleFavorite("filter:${f.id}") }) { apply(FilterRef(f.id, current?.intensity ?: 1f)) } }
        if (cat == "lut") luts.forEach { l -> FilterTile(l.title, current?.lutPath == vm.container.library.file(l).absolutePath, null) { apply(FilterRef("lut:${l.id}", current?.intensity ?: 1f, vm.container.library.file(l).absolutePath)) } }
    }
    if (cat == "lut" && luts.isEmpty()) Hint(t("Importa archivos .cube en Recursos → LUT.", "Import .cube files in Library → LUT."))
    if (cat != "lut") Hint(t("Mantén pulsado un filtro para añadirlo a favoritos.", "Long-press a filter to add it to favorites."))
    current?.let { f -> LiveSlider(t("Intensidad", "Intensity"), f.intensity, 0f..1f, 1f, format = ::pct, onLive = { v -> vm.live { pr -> ids.fold(pr) { acc, id -> TimelineOps.updateClip(acc, id) { it.copy(visual = it.visual.copy(filter = it.visual.filter?.copy(intensity = v))) } } } }) { vm.commit(label) } }
}

/**
 * Fotograma del cursor (cuadrado de 128 px) con el que se dibujan las miniaturas de filtros y efectos.
 * Usa el clip indicado si es video o imagen; si no, el clip principal que está bajo el cursor.
 */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun rememberPlayheadFrame(vm: EditorViewModel, clip: Clip?): Pair<String, android.graphics.Bitmap>? {
    val pos = vm.position.value
    val p = vm.current
    val c = clip?.takeIf { (it.kind == ClipKind.VIDEO || it.kind == ClipKind.IMAGE) && it.source != null }
        ?: p.mainTrack.clips.firstOrNull { it.contains(pos) && it.source != null } ?: p.mainTrack.clips.firstOrNull { it.source != null }
    val local = c?.let { (pos - it.startUs).coerceIn(0, it.durationUs) } ?: 0L
    val srcUs = c?.let { (it.source?.inUs ?: 0) + local } ?: 0L
    // la clave cambia por clip y por décima de segundo: no se recalcula en cada fotograma de reproducción
    val key = c?.let { "${it.id}@${srcUs / 100_000}" }
    val st = produceState<Pair<String, android.graphics.Bitmap>?>(null, key) {
        val cc = c ?: return@produceState
        val a = p.asset(cc.source?.mediaId) ?: return@produceState
        value = withContext(Dispatchers.IO) {
            framePreview(vm, a, srcUs, 256)?.let { b ->
                val side = minOf(b.width, b.height)
                val sq = android.graphics.Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
                key!! to android.graphics.Bitmap.createScaledBitmap(sq, 128, 128, true)
            }
        }
    }
    return st.value
}

private val filterThumbCache = android.util.LruCache<String, androidx.compose.ui.graphics.ImageBitmap>(160)

/** Aplica la función de color de un filtro a cada píxel de una miniatura. */
private fun filtered(base: android.graphics.Bitmap, fn: (FloatArray) -> Unit): android.graphics.Bitmap {
    val w = base.width; val h = base.height
    val px = IntArray(w * h); base.getPixels(px, 0, w, 0, 0, w, h)
    val c = FloatArray(3)
    for (i in px.indices) {
        val v = px[i]
        c[0] = ((v shr 16) and 0xFF) / 255f; c[1] = ((v shr 8) and 0xFF) / 255f; c[2] = (v and 0xFF) / 255f
        fn(c)
        px[i] = (0xFF shl 24) or ((c[0].coerceIn(0f, 1f) * 255).toInt() shl 16) or ((c[1].coerceIn(0f, 1f) * 255).toInt() shl 8) or (c[2].coerceIn(0f, 1f) * 255).toInt()
    }
    return android.graphics.Bitmap.createBitmap(px, w, h, android.graphics.Bitmap.Config.ARGB_8888)
}

@Composable
private fun FilterTile(name: String, selected: Boolean, fn: ((FloatArray) -> Unit)?, base: Pair<String, android.graphics.Bitmap>? = null, onLong: () -> Unit = {}, onClick: () -> Unit) {
    // miniatura: el fotograma del cursor pasado por el filtro; sin fotograma, colores de prueba
    val img by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, base?.first, fn) {
        val (bk, b) = base ?: return@produceState
        val k = "$bk|$name"
        value = filterThumbCache.get(k) ?: withContext(Dispatchers.Default) {
            // 72 px bastan para un botón de 64 dp y se calculan mucho antes que el fotograma completo
            val small = android.graphics.Bitmap.createScaledBitmap(b, 72, 72, true)
            (if (fn != null) filtered(small, fn) else small).asImageBitmap()
        }.also { filterThumbCache.put(k, it) }
    }
    val swatch = remember(fn) {
        listOf(floatArrayOf(0.85f, 0.65f, 0.5f), floatArrayOf(0.3f, 0.55f, 0.85f), floatArrayOf(0.35f, 0.7f, 0.35f), floatArrayOf(0.2f, 0.2f, 0.25f)).map { c -> val x = c.copyOf(); fn?.invoke(x); Color(x[0].coerceIn(0f, 1f), x[1].coerceIn(0f, 1f), x[2].coerceIn(0f, 1f)) }
    }
    Column(Modifier.width(76.dp).pointerInput(Unit) { detectTapGestures(onTap = { onClick() }, onLongPress = { onLong() }) }, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))) {
            val im = img
            if (im != null) androidx.compose.foundation.Image(im, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Row(Modifier.fillMaxSize()) { swatch.forEach { col -> Box(Modifier.weight(1f).height(64.dp).background(col)) } }
        }
        Text(name, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center)
    }
}

/** Botón de efecto con miniatura: el fotograma del cursor dibujado con el efecto (mismo shader que el video). */
@Composable
private fun EffectTile(e: com.zairvek.zaircut.core.catalog.EffectDef, base: Pair<String, android.graphics.Bitmap>?, selected: Boolean, onClick: () -> Unit) {
    val lang = LocalLang.current
    val img by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, base?.first, e.id) {
        val (k, b) = base ?: return@produceState
        value = com.zairvek.zaircut.engine.gl.EffectThumbnails.render(b, k, e.id)?.asImageBitmap()
    }
    Column(Modifier.width(76.dp).clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(if (selected) 3.dp else 0.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) {
            val im = img
            if (im != null) androidx.compose.foundation.Image(im, null, Modifier.fillMaxSize(), contentScale = androidx.compose.ui.layout.ContentScale.Crop)
            else Icon(Icons.Filled.AutoFixHigh, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            if (e.animated) Text("✦", Modifier.align(Alignment.TopEnd).padding(4.dp), color = Color.White, style = MaterialTheme.typography.labelSmall)
        }
        Text(if (lang == "en") e.nameEn else e.nameEs, style = MaterialTheme.typography.labelSmall, maxLines = 2, textAlign = TextAlign.Center)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun EffectGrid(selected: String?, vm: EditorViewModel, clip: Clip? = null, onPick: (String) -> Unit) {
    val lang = LocalLang.current
    var cat by remember { mutableStateOf("basic") }
    val base = rememberPlayheadFrame(vm, clip)
    ChoiceChips(Effects.categories.map { (id, n) -> id to (if (lang == "en") n.second else n.first) }, cat, { cat = it })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Effects.all.filter { it.category == cat }.forEach { e -> EffectTile(e, base, selected == e.id) { onPick(e.id) } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EffectsPanel(vm: EditorViewModel, c: Clip) {
    val lang = LocalLang.current
    Hint(t("Hasta 4 efectos por clip. ✦ = efecto animado.", "Up to 4 effects per clip. ✦ = animated effect."))
    EffectGrid(null, vm, c) { id ->
        if (c.visual.effects.size >= 4) { vm.message.value = Tr.t("Máximo 4 efectos por clip", "Maximum 4 effects per clip"); return@EffectGrid }
        vm.updateClip(Tr.t("Efecto", "Effect"), c.id) { it.copy(visual = it.visual.copy(effects = it.visual.effects + EffectInstance(Ids.new("fx"), id, Effects.byId(id)?.params?.firstOrNull()?.default ?: 0.5f))) }
    }
    c.visual.effects.forEach { e ->
        val def = Effects.byId(e.effectId)
        SectionTitle((def?.let { if (lang == "en") it.nameEn else it.nameEs } ?: e.effectId))
        ToggleRow(t("Activo", "Enabled"), e.enabled, { v -> vm.updateClip(Tr.t("Efecto", "Effect"), c.id) { it.copy(visual = it.visual.copy(effects = it.visual.effects.map { x -> if (x.id == e.id) x.copy(enabled = v) else x })) } })
        LiveSlider(t("Intensidad", "Intensity"), e.intensity, 0f..1f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(effects = it.visual.effects.map { x -> if (x.id == e.id) x.copy(intensity = v) else x })) } }) { vm.commit(Tr.t("Efecto", "Effect")) }
        if (def?.animated == true) LiveSlider(t("Velocidad", "Speed"), e.params["speed"] ?: 0.5f, 0f..1f, 0.5f, format = ::pct, onLive = { v -> vm.liveClip(c.id) { it.copy(visual = it.visual.copy(effects = it.visual.effects.map { x -> if (x.id == e.id) x.copy(params = x.params + ("speed" to v)) else x })) } }) { vm.commit(Tr.t("Efecto", "Effect")) }
        TextButton(onClick = { vm.updateClip(Tr.t("Quitar efecto", "Remove effect"), c.id) { it.copy(visual = it.visual.copy(effects = it.visual.effects.filter { x -> x.id != e.id })) } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Quitar", "Remove")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun MosaicPanel(vm: EditorViewModel, c: Clip) {
    Hint(t("Pixela o desenfoca una zona del clip (hasta 2). Para que siga a un objeto, usa Seguimiento.", "Pixelate or blur an area of the clip (up to 2). To follow an object, use Tracking."))
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = c.visual.mosaic.size < 2, onClick = { vm.updateClip(Tr.t("Mosaico", "Mosaic"), c.id) { it.copy(visual = it.visual.copy(mosaic = it.visual.mosaic + RegionEffect())) } }) { Text(t("Añadir mosaico", "Add mosaic")) }
        OutlinedButton(enabled = c.visual.mosaic.size < 2, onClick = { vm.updateClip(Tr.t("Desenfoque", "Blur"), c.id) { it.copy(visual = it.visual.copy(mosaic = it.visual.mosaic + RegionEffect(RegionEffectType.BLUR))) } }) { Text(t("Añadir desenfoque", "Add blur")) }
    }
    c.visual.mosaic.forEachIndexed { i, r ->
        fun upd(f: (RegionEffect) -> RegionEffect) = vm.liveClip(c.id) { it.copy(visual = it.visual.copy(mosaic = it.visual.mosaic.mapIndexed { k, x -> if (k == i) f(x) else x })) }
        SectionTitle("${i + 1}. " + if (r.type == RegionEffectType.MOSAIC) t("Mosaico", "Mosaic") else t("Desenfoque", "Blur"))
        LiveSlider("X", r.centerX, 0f..1f, format = ::pct, onLive = { v -> upd { it.copy(centerX = v) } }) { vm.commit(Tr.t("Zona", "Area")) }
        LiveSlider("Y", r.centerY, 0f..1f, format = ::pct, onLive = { v -> upd { it.copy(centerY = v) } }) { vm.commit(Tr.t("Zona", "Area")) }
        LiveSlider(t("Ancho", "Width"), r.width, 0.02f..1f, format = ::pct, onLive = { v -> upd { it.copy(width = v) } }) { vm.commit(Tr.t("Zona", "Area")) }
        LiveSlider(t("Alto", "Height"), r.height, 0.02f..1f, format = ::pct, onLive = { v -> upd { it.copy(height = v) } }) { vm.commit(Tr.t("Zona", "Area")) }
        LiveSlider(t("Intensidad", "Strength"), r.strength, 0f..1f, format = ::pct, onLive = { v -> upd { it.copy(strength = v) } }) { vm.commit(Tr.t("Zona", "Area")) }
        ToggleRow(t("Forma ovalada", "Oval shape"), r.ellipse, { v -> upd { it.copy(ellipse = v) }; vm.commit(Tr.t("Zona", "Area")) })
        TextButton(onClick = { vm.updateClip(Tr.t("Quitar zona", "Remove area"), c.id) { it.copy(visual = it.visual.copy(mosaic = it.visual.mosaic.filterIndexed { k, _ -> k != i })) } }) { Text(t("Quitar", "Remove")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TransitionPanel(vm: EditorViewModel, c: Clip) {
    val lang = LocalLang.current
    val idx = vm.current.mainTrack.clips.indexOfFirst { it.id == c.id }
    if (idx <= 0) { Hint(t("Selecciona un clip de la pista principal que no sea el primero (o toca el cuadro entre dos clips).", "Select a main-track clip other than the first (or tap the square between two clips).")); return }
    val cur = c.transitionIn
    // vista previa animada: sale el clip anterior y entra este, con sus fotogramas
    val prev = vm.current.mainTrack.clips[idx - 1]
    val fa = rememberPlayheadFrame(vm, prev).let { f -> remember(f?.first) { f?.second?.asImageBitmap() } }
    val fb = rememberPlayheadFrame(vm, c).let { f -> remember(f?.first) { f?.second?.asImageBitmap() } }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TransitionTile(t("Ninguna", "None"), null, fa, fb, cur == null) { vm.edit(Tr.t("Transición", "Transition")) { TimelineOps.setTransition(it, c.id, null) } }
        Transitions.all.forEach { tr -> TransitionTile(if (lang == "en") tr.nameEn else tr.nameEs, tr, fa, fb, cur?.id == tr.id) { vm.edit(Tr.t("Transición", "Transition")) { TimelineOps.setTransition(it, c.id, TransitionSpec(tr.id, cur?.durationUs ?: tr.defaultDurationUs)) } } }
    }
    cur?.let { tr -> LiveSlider(t("Duración", "Duration"), tr.durationUs / 1e6f, 0.1f..2f, format = { "%.1f s".format(it) }, onLive = {}) { v -> vm.edit(Tr.t("Transición", "Transition")) { TimelineOps.setTransition(it, c.id, tr.copy(durationUs = (v * 1e6).toLong())) } } }
    TextButton(onClick = { cur?.let { tr -> vm.edit(Tr.t("Transición a todos", "Transition to all")) { p -> p.mainTrack.clips.drop(1).fold(p) { acc, cl -> runCatching { TimelineOps.setTransition(acc, cl.id, tr) }.getOrDefault(acc) } } } }, enabled = cur != null, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Aplicar a todos los cortes", "Apply to all cuts")) }
    Hint(t("La transición ocupa la mitad final del clip anterior y la mitad inicial de este; no cambia la duración del proyecto.", "The transition uses the last half of the previous clip and the first half of this one; project length doesn't change."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TextEditPanel(vm: EditorViewModel, c: Clip) {
    val tc = c.text ?: return
    var text by remember(c.id) { mutableStateOf(tc.text) }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Texto", "Text")) }, minLines = 2)
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            vm.updateClip(Tr.t("Editar texto", "Edit text"), c.id) { cl ->
                val t0 = cl.text!!
                // si tenía palabras con tiempos y cambia el número de palabras, se reparten de nuevo
                val words = if (t0.words.isEmpty()) emptyList() else {
                    val nw = text.split(Regex("\\s+")).filter { it.isNotBlank() }
                    if (nw.size == t0.words.size) t0.words.mapIndexed { i, w -> w.copy(text = nw[i]) } else TimelineOps.distributeWords(text, cl.durationUs)
                }
                cl.copy(text = t0.copy(text = text, words = words))
            }
        }) { Text(t("Aplicar", "Apply")) }
    }
    Hint(t("Corregir el texto solo cambia el subtítulo. Para cambiar también la voz usa IA → Edit Speech.", "Fixing the text only changes the caption. To change the voice too use AI → Edit Speech."))
    SectionTitle(t("Plantillas de texto", "Text templates"))
    val lang = LocalLang.current
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextTemplates.all.forEach { tt -> FilterChip(selected = tc.templateId == tt.id, onClick = { vm.updateClip(Tr.t("Plantilla", "Template"), c.id) { it.copy(text = it.text?.copy(style = tt.style, templateId = tt.id, captionMode = tt.captionMode, highlightColor = tt.highlightColor), animation = tt.animation) } }, label = { Text(if (lang == "en") tt.nameEn else tt.nameEs) }) }
    }
    SectionTitle(t("Estilo dinámico", "Dynamic style"))
    ChoiceChips(com.zairvek.zaircut.core.model.CaptionMode.entries.map { it to when (it) { com.zairvek.zaircut.core.model.CaptionMode.STATIC -> t("Estático", "Static"); com.zairvek.zaircut.core.model.CaptionMode.WORD_HIGHLIGHT -> t("Palabra resaltada", "Word highlight"); com.zairvek.zaircut.core.model.CaptionMode.WORD_BY_WORD -> t("Palabra a palabra", "Word by word"); com.zairvek.zaircut.core.model.CaptionMode.KARAOKE -> "Karaoke"; com.zairvek.zaircut.core.model.CaptionMode.POP -> t("Salto", "Pop") } }, tc.captionMode, { m ->
        vm.updateClip(Tr.t("Estilo", "Style"), c.id) { cl -> val t0 = cl.text!!; cl.copy(text = t0.copy(captionMode = m, words = if (m != com.zairvek.zaircut.core.model.CaptionMode.STATIC && t0.words.isEmpty()) TimelineOps.distributeWords(t0.text, cl.durationUs) else t0.words)) }
    })
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TextStylePanel(vm: EditorViewModel, c: Clip) {
    val st = c.text?.style ?: return
    fun live(f: (com.zairvek.zaircut.core.model.TextStyle) -> com.zairvek.zaircut.core.model.TextStyle) = vm.liveClip(c.id) { it.copy(text = it.text?.copy(style = f(it.text!!.style))) }
    fun set(f: (com.zairvek.zaircut.core.model.TextStyle) -> com.zairvek.zaircut.core.model.TextStyle) = vm.updateClip(Tr.t("Estilo", "Style"), c.id) { it.copy(text = it.text?.copy(style = f(it.text!!.style))) }
    val label = Tr.t("Estilo", "Style")
    SectionTitle(t("Tipografía", "Font"))
    val userFonts = vm.container.library.fonts()
    ChoiceChips(Fonts.builtIn.map { it.id to it.nameEs } + userFonts.map { it.id to it.title }, st.fontId, { f -> set { it.copy(fontId = f) } })
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(st.bold, { set { it.copy(bold = !it.bold) } }, { Text(t("Negrita", "Bold")) })
        FilterChip(st.italic, { set { it.copy(italic = !it.italic) } }, { Text(t("Cursiva", "Italic")) })
        FilterChip(st.underline, { set { it.copy(underline = !it.underline) } }, { Text(t("Subrayado", "Underline")) })
        FilterChip(st.allCaps, { set { it.copy(allCaps = !it.allCaps) } }, { Text(t("Mayúsculas", "All caps")) })
    }
    LiveSlider(t("Tamaño", "Size"), st.size, 0.015f..0.25f, 0.06f, format = { "%.1f %%".format(it * 100) }, onLive = { v -> live { it.copy(size = v) } }) { vm.commit(label) }
    ColorRow(t("Color", "Color"), st.color, { v -> set { it.copy(color = v) } }, allowTransparent = false)
    SectionTitle(t("Borde", "Outline"))
    LiveSlider(t("Grosor del borde", "Outline width"), st.strokeWidth, 0f..0.3f, 0f, format = ::pct, onLive = { v -> live { it.copy(strokeWidth = v) } }) { vm.commit(label) }
    ColorRow(t("Color del borde", "Outline color"), st.strokeColor, { v -> set { it.copy(strokeColor = v) } }, allowTransparent = false)
    SectionTitle(t("Fondo", "Background"))
    ColorRow(t("Color de fondo", "Background color"), st.backgroundColor, { v -> set { it.copy(backgroundColor = v) } })
    LiveSlider(t("Margen del fondo", "Background padding"), st.backgroundPadding, 0f..1f, 0.25f, format = ::pct, onLive = { v -> live { it.copy(backgroundPadding = v) } }) { vm.commit(label) }
    LiveSlider(t("Redondeo", "Corner radius"), st.backgroundRadius, 0f..1f, 0.2f, format = ::pct, onLive = { v -> live { it.copy(backgroundRadius = v) } }) { vm.commit(label) }
    SectionTitle(t("Sombra", "Shadow"))
    LiveSlider(t("Difuminado de sombra", "Shadow blur"), st.shadowRadius, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(shadowRadius = v) } }) { vm.commit(label) }
    LiveSlider(t("Desplazamiento", "Offset"), st.shadowDy, -0.3f..0.3f, 0f, format = ::pct, onLive = { v -> live { it.copy(shadowDx = v, shadowDy = v) } }) { vm.commit(label) }
    ColorRow(t("Color de sombra", "Shadow color"), st.shadowColor, { v -> set { it.copy(shadowColor = v) } })
    SectionTitle(t("Espaciado y alineación", "Spacing & alignment"))
    LiveSlider(t("Espacio entre letras", "Letter spacing"), st.letterSpacing, -0.1f..0.6f, 0f, format = { "%.2f".format(it) }, onLive = { v -> live { it.copy(letterSpacing = v) } }) { vm.commit(label) }
    LiveSlider(t("Interlineado", "Line spacing"), st.lineSpacing, 0.7f..2.5f, 1.1f, format = { "%.2f".format(it) }, onLive = { v -> live { it.copy(lineSpacing = v) } }) { vm.commit(label) }
    LiveSlider(t("Ancho máximo", "Max width"), st.maxWidth, 0.2f..1f, 0.85f, format = ::pct, onLive = { v -> live { it.copy(maxWidth = v) } }) { vm.commit(label) }
    ChoiceChips(listOf(ZAlign.LEFT to t("Izquierda", "Left"), ZAlign.CENTER to t("Centro", "Center"), ZAlign.RIGHT to t("Derecha", "Right")), st.align, { a -> set { it.copy(align = a) } })
    c.text?.let { tc -> if (tc.captionMode != com.zairvek.zaircut.core.model.CaptionMode.STATIC || tc.words.any { it.highlight }) ColorRow(t("Color de resaltado", "Highlight color"), tc.highlightColor, { v -> vm.updateClip(Tr.t("Resaltado", "Highlight"), c.id) { it.copy(text = it.text?.copy(highlightColor = v)) } }, allowTransparent = false) }
    TextButton(onClick = { val s = st; vm.edit(Tr.t("Estilo a todos", "Style to all")) { p -> p.tracks.flatMap { it.clips }.filter { it.kind == ClipKind.TEXT && it.text?.captionTrackId == c.text?.captionTrackId }.fold(p) { acc, cl -> TimelineOps.updateClip(acc, cl.id) { x -> x.copy(text = x.text?.copy(style = s)) } } } }, modifier = Modifier.padding(horizontal = 8.dp)) {
        Text(if (c.text?.captionTrackId != null) t("Aplicar a todos los subtítulos", "Apply to all captions") else t("Aplicar a textos sin grupo", "Apply to ungrouped texts"))
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CanvasPanel(vm: EditorViewModel) {
    val p = vm.current
    val cv = p.canvas
    SectionTitle(t("Formato", "Aspect ratio"))
    ChoiceChips(Aspects.map { it to it }, "${cv.aspectW}:${cv.aspectH}", { a -> val (w, h) = parseAspect(a); vm.edit(Tr.t("Formato", "Aspect")) { it.copy(canvas = it.canvas.copy(aspectW = w, aspectH = h)) } })
    var cw by remember { mutableStateOf(cv.aspectW.toString()) }; var ch by remember { mutableStateOf(cv.aspectH.toString()) }
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(cw, { cw = it.filter(Char::isDigit).take(3) }, Modifier.width(80.dp), label = { Text(t("Ancho", "W")) }, singleLine = true)
        Text(":")
        OutlinedTextField(ch, { ch = it.filter(Char::isDigit).take(3) }, Modifier.width(80.dp), label = { Text(t("Alto", "H")) }, singleLine = true)
        TextButton(onClick = { val w = cw.toIntOrNull() ?: 0; val h = ch.toIntOrNull() ?: 0; if (w in 1..100 && h in 1..100) vm.edit(Tr.t("Formato", "Aspect")) { it.copy(canvas = it.canvas.copy(aspectW = w, aspectH = h)) } }) { Text(t("Usar", "Use")) }
    }
    SectionTitle(t("Fondo", "Background"))
    ChoiceChips(listOf(BackgroundType.COLOR to t("Color", "Color"), BackgroundType.BLUR to t("Desenfocado", "Blurred"), BackgroundType.IMAGE to t("Imagen", "Image")), cv.background.type, { ty -> vm.edit(Tr.t("Fondo", "Background")) { it.copy(canvas = it.canvas.copy(background = it.canvas.background.copy(type = ty))) } })
    when (cv.background.type) {
        BackgroundType.COLOR -> ColorRow(t("Color", "Color"), cv.background.color, { col -> vm.edit(Tr.t("Fondo", "Background")) { it.copy(canvas = it.canvas.copy(background = it.canvas.background.copy(color = col or 0xFF000000))) } }, allowTransparent = false)
        BackgroundType.BLUR -> LiveSlider(t("Desenfoque", "Blur"), cv.background.blur, 0f..1f, 0.6f, format = ::pct, onLive = { v -> vm.live { it.copy(canvas = it.canvas.copy(background = it.canvas.background.copy(blur = v))) } }) { vm.commit(Tr.t("Fondo", "Background")) }
        BackgroundType.IMAGE -> {
            val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
                if (uri != null) vm.runTask(Tr.t("Importando", "Importing"), false) { _ ->
                    val a = vm.container.importer.import(uri)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { vm.edit(Tr.t("Fondo", "Background")) { pr -> TimelineOps.addMedia(pr, listOf(a)).copy(canvas = pr.canvas.copy(background = pr.canvas.background.copy(imageMediaId = a.id))) } }
                }
            }
            OutlinedButton(onClick = { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Elegir imagen", "Pick image")) }
        }
    }
    Hint(t("El fondo se ve donde la pista principal no cubre el lienzo (por ejemplo, un video horizontal en formato 9:16).", "The background shows where the main track doesn't cover the canvas (e.g., a landscape video in 9:16)."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ProgressPanel(vm: EditorViewModel) {
    val p = vm.current
    val pb = p.progressBar
    ToggleRow(t("Mostrar barra de progreso", "Show progress bar"), pb?.enabled == true, { on -> vm.edit(Tr.t("Barra de progreso", "Progress bar")) { it.copy(progressBar = if (on) (it.progressBar ?: ProgressBarSettings(points = it.mainTrack.clips.mapIndexed { i, c -> ProgressPoint(c.startUs, "${i + 1}") })).copy(enabled = true) else it.progressBar?.copy(enabled = false)) } })
    if (pb == null || !pb.enabled) return
    fun live(f: (ProgressBarSettings) -> ProgressBarSettings) = vm.live { it.copy(progressBar = it.progressBar?.let(f)) }
    val label = Tr.t("Barra de progreso", "Progress bar")
    ChoiceChips(listOf(ProgressBarStyle.BAR to t("Barra", "Bar"), ProgressBarStyle.SEGMENTED to t("Por tramos", "Segmented"), ProgressBarStyle.DOTS to t("Puntos", "Dots"), ProgressBarStyle.LINE_WITH_LABELS to t("Línea con nombres", "Line with labels")), pb.style, { s -> vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(style = s)) } })
    LiveSlider(t("Posición vertical", "Vertical position"), pb.y, 0f..1f, 0.96f, format = ::pct, onLive = { v -> live { it.copy(y = v) } }) { vm.commit(label) }
    LiveSlider(t("Grosor", "Thickness"), pb.thickness, 0.003f..0.05f, 0.012f, format = { "%.1f %%".format(it * 100) }, onLive = { v -> live { it.copy(thickness = v) } }) { vm.commit(label) }
    LiveSlider(t("Margen lateral", "Side margin"), pb.marginX, 0f..0.2f, 0.04f, format = ::pct, onLive = { v -> live { it.copy(marginX = v) } }) { vm.commit(label) }
    LiveSlider(t("Tamaño de los nombres", "Label size"), pb.labelSize, 0.01f..0.05f, 0.022f, format = { "%.1f %%".format(it * 100) }, onLive = { v -> live { it.copy(labelSize = v) } }) { vm.commit(label) }
    ColorRow(t("Color de relleno", "Fill color"), pb.fillColor, { v -> vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(fillColor = v)) } }, allowTransparent = false)
    ColorRow(t("Color de fondo", "Track color"), pb.trackColor, { v -> vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(trackColor = v)) } })
    ColorRow(t("Color de los nombres", "Label color"), pb.labelColor, { v -> vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(labelColor = v)) } }, allowTransparent = false)
    ToggleRow(t("Mostrar nombres", "Show labels"), pb.showLabels, { v -> vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(showLabels = v)) } })
    ToggleRow(t("Extremos redondeados", "Rounded ends"), pb.rounded, { v -> vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(rounded = v)) } })
    SectionTitle(t("Puntos", "Points"))
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { val at = vm.position.value; vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(points = (it.progressBar!!.points + ProgressPoint(at, Tr.t("Parte", "Part"))).sortedBy { pt -> pt.timeUs })) } }) { Text(t("Añadir en el cursor", "Add at playhead")) }
        OutlinedButton(onClick = { vm.edit(label) { it.copy(progressBar = it.progressBar?.copy(points = it.mainTrack.clips.mapIndexed { i, c -> ProgressPoint(c.startUs, "${i + 1}") })) } }) { Text(t("Uno por clip", "One per clip")) }
    }
    pb.points.forEachIndexed { i, pt ->
        var name by remember(pt) { mutableStateOf(pt.label) }
        Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(TimeFormat.short(pt.timeUs), Modifier.width(70.dp))
            OutlinedTextField(name, { name = it }, Modifier.weight(1f), singleLine = true)
            TextButton(onClick = { vm.edit(label) { pr -> pr.copy(progressBar = pr.progressBar?.copy(points = pr.progressBar!!.points.mapIndexed { k, x -> if (k == i) x.copy(label = name) else x })) } }) { Text("OK") }
            TextButton(onClick = { vm.edit(label) { pr -> pr.copy(progressBar = pr.progressBar?.copy(points = pr.progressBar!!.points.filterIndexed { k, _ -> k != i })) } }) { Text("✕") }
        }
    }
}

private const val COVER_LABEL = "Portada"

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CoverPanel(vm: EditorViewModel) {
    val p = vm.current
    Text(t("Portada actual: ", "Current cover: ") + (if (p.cover.imageMediaId != null) t("imagen", "image") else TimeFormat.short(p.cover.timeUs)), Modifier.padding(16.dp))
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { val at = vm.position.value; vm.edit(Tr.t("Portada", "Cover")) { it.copy(cover = it.cover.copy(timeUs = at, imageMediaId = null)) }; vm.save(true) }) { Text(t("Usar el fotograma del cursor", "Use frame at playhead")) }
    }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.runTask(Tr.t("Importando", "Importing"), false) { _ ->
            val a = vm.container.importer.import(uri)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { vm.edit(Tr.t("Portada", "Cover")) { pr -> TimelineOps.addMedia(pr, listOf(a)).copy(cover = pr.cover.copy(imageMediaId = a.id)) }; vm.save(true) }
        }
    }
    OutlinedButton(onClick = { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.padding(16.dp)) { Text(t("Elegir una imagen", "Pick an image")) }
    ToggleRow(t("Mostrar la portada al inicio del video", "Show cover at the start of the video"), p.cover.embedAsFirstFrame, { v ->
        vm.edit(Tr.t("Portada", "Cover")) { pr ->
            var np = pr.copy(cover = pr.cover.copy(embedAsFirstFrame = v))
            // el clip de portada se marca con la etiqueta «Portada» para poder quitarlo al desactivar la opción
            np.mainTrack.clips.firstOrNull { it.label == COVER_LABEL }?.let { old -> np = TimelineOps.delete(np, old.id) }
            if (v) {
                // inserta 0,5 s de portada al comienzo: la imagen elegida o el fotograma del instante elegido
                val main0 = pr.mainTrack.clips.firstOrNull { it.label != COVER_LABEL && it.startUs <= pr.cover.timeUs && it.endUs > pr.cover.timeUs }
                val src = pr.cover.imageMediaId?.let { pr.asset(it) } ?: main0?.takeIf { it.kind == ClipKind.IMAGE }?.let { pr.asset(it.source?.mediaId) }
                if (src != null) {
                    val (ip, ids) = TimelineOps.insertIntoMain(np, listOf(src), 0, 500_000)
                    np = ids.firstOrNull()?.let { id -> TimelineOps.updateClip(ip, id) { it.copy(label = COVER_LABEL) } } ?: ip
                } else if (main0 != null && main0.kind == ClipKind.VIDEO) {
                    val target = np.mainTrack.clips.firstOrNull { it.startUs <= pr.cover.timeUs && it.endUs > pr.cover.timeUs && it.kind == ClipKind.VIDEO }
                    if (target != null) {
                        val (fp, frzId) = TimelineOps.freezeFrame(np, target.id, pr.cover.timeUs, 500_000)
                        val idx = fp.mainTrack.clips.indexOfFirst { it.id == frzId }
                        np = TimelineOps.updateClip(TimelineOps.reorderMain(fp, idx, 0), frzId) { it.copy(label = COVER_LABEL) }
                    }
                }
            }
            np
        }
    }, t("La portada también se usa como miniatura del proyecto.", "The cover is also used as the project thumbnail."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun WatermarkPanel(vm: EditorViewModel) {
    val p = vm.current
    val wm = p.watermark ?: WatermarkSettings()
    Hint(t("ZairCut no añade ninguna marca de agua obligatoria. Aquí puedes poner la tuya.", "ZairCut never adds a mandatory watermark. You can add your own here."))
    ToggleRow(t("Usar marca propia", "Use own watermark"), wm.enabled, { v -> vm.edit(Tr.t("Marca", "Watermark")) { it.copy(watermark = (it.watermark ?: WatermarkSettings()).copy(enabled = v), export = it.export.copy(includeWatermark = v)) } })
    var text by remember { mutableStateOf(wm.text ?: "") }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Texto (opcional)", "Text (optional)")) }, singleLine = true)
    TextButton(onClick = { vm.edit(Tr.t("Marca", "Watermark")) { it.copy(watermark = (it.watermark ?: WatermarkSettings()).copy(text = text.ifBlank { null })) } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Aplicar texto", "Apply text")) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.runTask(Tr.t("Importando", "Importing"), false) { _ ->
            val a = vm.container.importer.import(uri)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { vm.edit(Tr.t("Marca", "Watermark")) { pr -> TimelineOps.addMedia(pr, listOf(a)).copy(watermark = (pr.watermark ?: WatermarkSettings()).copy(imageMediaId = a.id, enabled = true), export = pr.export.copy(includeWatermark = true)) } }
        }
    }
    OutlinedButton(onClick = { pick.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Usar un logotipo (PNG)", "Use a logo (PNG)")) }
    ChoiceChips(WatermarkPosition.entries.map { it to when (it) { WatermarkPosition.TOP_LEFT -> t("Arriba izq.", "Top left"); WatermarkPosition.TOP_RIGHT -> t("Arriba der.", "Top right"); WatermarkPosition.BOTTOM_LEFT -> t("Abajo izq.", "Bottom left"); WatermarkPosition.BOTTOM_RIGHT -> t("Abajo der.", "Bottom right") } }, wm.position, { v -> vm.edit(Tr.t("Marca", "Watermark")) { it.copy(watermark = (it.watermark ?: WatermarkSettings()).copy(position = v)) } })
    LiveSlider(t("Opacidad", "Opacity"), wm.opacity, 0.1f..1f, 0.7f, format = ::pct, onLive = { v -> vm.live { it.copy(watermark = (it.watermark ?: wm).copy(opacity = v)) } }) { vm.commit(Tr.t("Marca", "Watermark")) }
    LiveSlider(t("Tamaño", "Size"), wm.size, 0.04f..0.4f, 0.12f, format = ::pct, onLive = { v -> vm.live { it.copy(watermark = (it.watermark ?: wm).copy(size = v)) } }) { vm.commit(Tr.t("Marca", "Watermark")) }
    ToggleRow(t("Incluir al exportar", "Include when exporting"), p.export.includeWatermark, { v -> vm.edit(Tr.t("Marca", "Watermark")) { it.copy(export = it.export.copy(includeWatermark = v)) } })
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun IntroPanel(vm: EditorViewModel) {
    var title by remember { mutableStateOf(vm.current.name) }
    var color by remember { mutableStateOf(0xFF111318) }
    var tpl by remember { mutableStateOf("title_bold") }
    val lang = LocalLang.current
    OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Título", "Title")) })
    ColorRow(t("Color de fondo", "Background color"), color, { color = it }, allowTransparent = false)
    ChoiceChips(TextTemplates.all.filter { it.category == "title" }.map { it.id to (if (lang == "en") it.nameEn else it.nameEs) }, tpl, { tpl = it })
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { addIntro(vm, title, color, tpl, atStart = true) }) { Text(t("Añadir apertura", "Add intro")) }
        Button(onClick = { addIntro(vm, title, color, tpl, atStart = false) }) { Text(t("Añadir cierre", "Add outro")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun addIntro(vm: EditorViewModel, title: String, color: Long, tplId: String, atStart: Boolean) {
    val tt = TextTemplates.byId(tplId) ?: TextTemplates.all.first()
    val asset = com.zairvek.zaircut.core.model.MediaAsset(Ids.new("med"), MediaResolver.colorUri(color), com.zairvek.zaircut.core.model.MediaKind.IMAGE, "Color", 0, 64, 64, mimeType = "image/png", origin = com.zairvek.zaircut.core.model.MediaOrigin.GENERATED_LOCAL, license = "Generado por ZairCut")
    vm.edit(if (atStart) Tr.t("Apertura", "Intro") else Tr.t("Cierre", "Outro")) { p ->
        val (p1, ids) = TimelineOps.insertIntoMain(p, listOf(asset), if (atStart) 0 else p.mainTrack.clips.size, 2_500_000)
        val clip = p1.findClip(ids.first())!!.second
        val p2 = TimelineOps.updateClip(p1, clip.id) { it.copy(label = if (atStart) "Apertura" else "Cierre", visual = it.visual.copy(fit = FitMode.FILL)) }
        val (p3, tid) = TimelineOps.addText(p2, title, clip.startUs, clip.durationUs, tt.style, 0.5f)
        TimelineOps.updateClip(p3, tid) { it.copy(animation = tt.animation, text = it.text?.copy(templateId = tt.id)) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TemplateSavePanel(vm: EditorViewModel) {
    var name by remember { mutableStateOf(vm.current.name) }
    var cat by remember { mutableStateOf("reels") }
    val lang = LocalLang.current
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Nombre de la plantilla", "Template name")) })
    ChoiceChips(ProjectTemplates.categories.map { (id, n) -> id to (if (lang == "en") n.second else n.first) }, cat, { cat = it })
    Button(onClick = { vm.container.library.saveTemplate(ProjectTemplates.fromProject(vm.current, name, cat)); vm.message.value = Tr.t("Plantilla guardada en Plantillas → Mis plantillas", "Template saved in Templates → My templates"); vm.panel.value = null }, modifier = Modifier.padding(16.dp)) { Text(t("Guardar plantilla", "Save template")) }
    Hint(t("Se guardan el ritmo de cortes, transiciones, filtro, textos y formato; no tus videos.", "Cut rhythm, transitions, filter, texts and format are saved; not your videos."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DuckingPanel(vm: EditorViewModel) {
    val d = vm.current.ducking
    ToggleRow(t("Bajar la música cuando hay voz", "Lower music under voice"), d.enabled, { v -> vm.edit(Tr.t("Mezcla", "Mix")) { it.copy(ducking = it.ducking.copy(enabled = v)) } },
        t("Detecta la voz (clips marcados como voz, audio de los videos y voz en off) y atenúa la música. Local.", "Detects voice (clips marked as voice, video audio and voice-over) and lowers music. Local."))
    LiveSlider(t("Atenuación", "Reduction"), -d.amountDb, 3f..30f, 12f, format = { "-${it.toInt()} dB" }, onLive = {}) { v -> vm.edit(Tr.t("Mezcla", "Mix")) { it.copy(ducking = it.ducking.copy(amountDb = -v)) } }
    LiveSlider(t("Ataque", "Attack"), d.attackUs / 1000f, 20f..1000f, 150f, format = { "${it.toInt()} ms" }, onLive = {}) { v -> vm.edit(Tr.t("Mezcla", "Mix")) { it.copy(ducking = it.ducking.copy(attackUs = (v * 1000).toLong())) } }
    LiveSlider(t("Recuperación", "Release"), d.releaseUs / 1000f, 50f..2000f, 400f, format = { "${it.toInt()} ms" }, onLive = {}) { v -> vm.edit(Tr.t("Mezcla", "Mix")) { it.copy(ducking = it.ducking.copy(releaseUs = (v * 1000).toLong())) } }
    SectionTitle(t("Volumen por pista", "Track volume"))
    vm.current.tracks.filter { it.type.name == "AUDIO" || it.type.name == "MAIN" || it.type.name == "OVERLAY" }.forEach { tr ->
        LiveSlider(tr.name, tr.volume, 0f..2f, 1f, format = ::pct, onLive = { v -> vm.live { TimelineOps.setTrackFlags(it, tr.id, volume = v) } }) { vm.commit(Tr.t("Volumen de pista", "Track volume")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EqPanel(vm: EditorViewModel, c: Clip) {
    val eq = c.audio.eq
    ToggleRow(t("Ecualizador", "Equalizer"), eq.enabled, { v -> vm.updateClip("EQ", c.id) { it.copy(audio = it.audio.copy(eq = it.audio.eq.copy(enabled = v))) } })
    ChoiceChips(Equalizer.PRESETS.keys.map { it to presetName(it) }, eq.presetId, { pid -> vm.updateClip("EQ", c.id) { it.copy(audio = it.audio.copy(eq = it.audio.eq.copy(enabled = true, presetId = pid, gainsDb = Equalizer.PRESETS[pid]!!))) } })
    Equalizer.FREQS.forEachIndexed { i, f ->
        LiveSlider(if (f >= 1000) "${(f / 1000).toInt()} kHz" else "${f.toInt()} Hz", eq.gainsDb[i], -12f..12f, 0f, format = { "%+.0f dB".format(it) }, onLive = { v -> vm.liveClip(c.id) { it.copy(audio = it.audio.copy(eq = it.audio.eq.copy(enabled = true, presetId = null, gainsDb = it.audio.eq.gainsDb.toMutableList().also { g -> g[i] = v }))) } }) { vm.commit("EQ") }
    }
    ToggleRow(t("Normalizar volumen (−14 LUFS)", "Normalize loudness (−14 LUFS)"), c.audio.normalize, { v ->
        vm.updateClip(Tr.t("Normalizar", "Normalize"), c.id) { it.copy(audio = it.audio.copy(normalize = v)) }
        // se mide ya la sonoridad (en el teléfono) para que la vista previa suene igual que la exportación
        if (v) vm.runTask(Tr.t("Midiendo volumen", "Measuring loudness"), false) { _ ->
            com.zairvek.zaircut.engine.LoudnessCache.computeMissing(vm.getApplication(), vm.current, vm.resolver)
            withContext(Dispatchers.Main) { vm.refreshPreview() }
        }
    }, t("Iguala la sonoridad percibida de este clip.", "Evens out this clip's perceived loudness."))
    ToggleRow(t("Limitador", "Limiter"), c.audio.limiter, { v -> vm.updateClip(Tr.t("Limitador", "Limiter"), c.id) { it.copy(audio = it.audio.copy(limiter = v)) } }, t("Evita picos que saturen (techo −1 dB).", "Prevents clipping peaks (−1 dB ceiling)."))
}

private fun presetName(id: String) = when (id) { "flat" -> "Plano"; "voice" -> "Voz"; "bass" -> "Graves"; "treble" -> "Agudos"; "podcast" -> "Podcast"; "warm" -> "Cálido"; "bright" -> "Brillante"; else -> id }

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VoiceFxPanel(vm: EditorViewModel, c: Clip) {
    val a = c.audio
    val presets = listOf(
        VoiceEffect.NONE to (t("Original", "Original") to 0f), VoiceEffect.CHIPMUNK to (t("Ardilla", "Chipmunk") to 7f), VoiceEffect.DEEP to (t("Grave", "Deep") to -5f),
        VoiceEffect.MONSTER to (t("Monstruo", "Monster") to -9f), VoiceEffect.ROBOT to (t("Robot", "Robot") to 0f), VoiceEffect.ECHO to (t("Eco", "Echo") to 0f),
        VoiceEffect.REVERB_HALL to (t("Sala", "Hall") to 0f), VoiceEffect.TELEPHONE to (t("Teléfono", "Telephone") to 0f), VoiceEffect.RADIO to (t("Radio", "Radio") to 0f),
        VoiceEffect.UNDERWATER to (t("Bajo el agua", "Underwater") to -1f), VoiceEffect.CHORUS to (t("Coro", "Chorus") to 0f),
    )
    ChoiceChips(presets.map { it.first to it.second.first }, a.voiceEffect, { v -> val pitch = presets.first { it.first == v }.second.second; vm.updateClip(Tr.t("Cambiar voz", "Voice changer"), c.id) { it.copy(audio = it.audio.copy(voiceEffect = v, pitchSemitones = pitch)) } })
    LiveSlider(t("Tono", "Pitch"), a.pitchSemitones, -12f..12f, 0f, format = { "%+.1f st".format(it) }, onLive = {}) { v -> vm.updateClip(Tr.t("Tono", "Pitch"), c.id) { it.copy(audio = it.audio.copy(pitchSemitones = v)) } }
    Hint(t("Procesamiento local en tiempo real; se aplica igual al exportar. Para grabaciones nuevas, graba la voz en off y aplica el efecto a ese clip.", "Real-time local processing; applied the same on export. For new recordings, record a voice-over and apply the effect to that clip."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DurationPanel(vm: EditorViewModel, c: Clip) {
    Text(t("Inicio: ", "Start: ") + TimeFormat.short(c.startUs) + "   " + t("Duración: ", "Duration: ") + TimeFormat.short(c.durationUs), Modifier.padding(16.dp))
    var secs by remember(c.id) { mutableStateOf("%.2f".format(java.util.Locale.ROOT, c.durationUs / 1e6)) }
    Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(secs, { secs = it }, Modifier.width(140.dp), label = { Text(t("Segundos", "Seconds")) }, singleLine = true)
        Spacer(Modifier.width(8.dp))
        Button(onClick = { secs.replace(',', '.').toDoubleOrNull()?.let { s -> vm.edit(Tr.t("Duración", "Duration")) { TimelineOps.setDuration(it, c.id, (s * 1e6).toLong()) } } }) { Text(t("Aplicar", "Apply")) }
    }
    if (c.kind == ClipKind.IMAGE || c.kind == ClipKind.TEXT || c.kind == ClipKind.STICKER) {
        TextButton(onClick = { secs.replace(',', '.').toDoubleOrNull()?.let { s ->
            val ids = vm.current.tracks.flatMap { it.clips }.filter { it.kind == c.kind }.map { it.id }
            vm.edit(Tr.t("Duración en lote", "Batch duration")) { TimelineOps.setDurationBatch(it, ids, (s * 1e6).toLong()) } } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Aplicar a todos los elementos de este tipo", "Apply to every item of this type")) }
    }
    Hint(t("En videos y audios, alargar está limitado por el material original; para estirar usa Velocidad.", "For video and audio, lengthening is limited by the source; to stretch use Speed."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DeleteRangePanel(vm: EditorViewModel, c: Clip) {
    var a by remember(c.id) { mutableStateOf(0.25f) }
    var b by remember(c.id) { mutableStateOf(0.5f) }
    Hint(t("Marca el tramo a eliminar dentro del clip. El resto se une sin hueco.", "Mark the part to remove inside the clip. The rest joins without a gap."))
    LiveSlider(t("Desde", "From"), a, 0f..1f, format = { TimeFormat.short((it * c.durationUs).toLong()) }, onLive = { a = it; vm.seek(c.startUs + (it * c.durationUs).toLong(), true) }) { a = it }
    LiveSlider(t("Hasta", "To"), b, 0f..1f, format = { TimeFormat.short((it * c.durationUs).toLong()) }, onLive = { b = it; vm.seek(c.startUs + (it * c.durationUs).toLong(), true) }) { b = it }
    Button(onClick = { val s = minOf(a, b); val e = maxOf(a, b); vm.edit(Tr.t("Quitar tramo", "Remove part")) { TimelineOps.deleteRange(it, c.id, c.startUs + (s * c.durationUs).toLong(), c.startUs + (e * c.durationUs).toLong()) }; vm.panel.value = null }, modifier = Modifier.padding(16.dp)) { Text(t("Eliminar tramo", "Remove part")) }
}

