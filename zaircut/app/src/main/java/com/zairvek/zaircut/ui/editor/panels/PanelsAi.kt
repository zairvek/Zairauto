@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zairvek.zaircut.ui.editor.panels

import android.graphics.RectF
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.ai.LocalAi
import com.zairvek.zaircut.ai.SpeechModels
import com.zairvek.zaircut.ai.Transcriber
import com.zairvek.zaircut.ai.TranslatorAi
import com.zairvek.zaircut.core.beat.BeatDetector
import com.zairvek.zaircut.core.autocut.AutoCut
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.BrushStroke
import com.zairvek.zaircut.core.model.CaptionMode
import com.zairvek.zaircut.core.model.Clip
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.CutoutMode
import com.zairvek.zaircut.core.model.CutoutSettings
import com.zairvek.zaircut.core.model.Ids
import com.zairvek.zaircut.core.model.Marker
import com.zairvek.zaircut.core.model.MarkerKind
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.model.RetouchSettings
import com.zairvek.zaircut.core.model.StabilizationRef
import com.zairvek.zaircut.core.model.TextContent
import com.zairvek.zaircut.core.model.TextStyle
import com.zairvek.zaircut.core.model.TrackType
import com.zairvek.zaircut.core.model.TrackingBinding
import com.zairvek.zaircut.core.model.Transform
import com.zairvek.zaircut.core.model.VisualProps
import com.zairvek.zaircut.core.model.WordTiming
import com.zairvek.zaircut.core.speech.Transcript
import com.zairvek.zaircut.core.subtitle.CaptionSegmenter
import com.zairvek.zaircut.core.subtitle.Cue
import com.zairvek.zaircut.core.subtitle.Srt
import com.zairvek.zaircut.core.subtitle.Vtt
import com.zairvek.zaircut.core.template.TextTemplates
import com.zairvek.zaircut.core.text.EmojiSuggester
import com.zairvek.zaircut.core.text.Keywords
import com.zairvek.zaircut.core.vision.Reframe
import com.zairvek.zaircut.engine.DerivedJson
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LiveSlider
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.SectionTitle
import com.zairvek.zaircut.ui.common.ToggleRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.editor.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private fun pct(v: Float) = "${(v * 100).toInt()} %"

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun aiPanel(vm: EditorViewModel, id: String): Boolean {
    val c = vm.selectedClip?.second
    when (id) {
        "captions" -> CaptionsPanel(vm, null)
        "transcribe" -> c?.let { CaptionsPanel(vm, it) }
        "highlight" -> c?.let { HighlightPanel(vm, it) }
        "emoji" -> c?.let { EmojiPanel(vm, it) }
        "translate" -> c?.let { TranslatePanel(vm, it) }
        "beats" -> BeatsPanel(vm)
        "cutout" -> c?.let { CutoutPanel(vm, it) }
        "retouch" -> c?.let { RetouchPanel(vm, it) }
        "tracking" -> c?.let { TrackingPanel(vm, it) }
        "stabilize" -> c?.let { StabilizePanel(vm, it) }
        "ai_camera" -> c?.let { AiCameraPanel(vm, it) }
        "reverse" -> c?.let { ReversePanel(vm, it) }
        "denoise" -> c?.let { DenoisePanel(vm, it) }
        "ai_remover" -> c?.let { RemoverPanel(vm, it) }
        "ai_enhancer" -> c?.let { EnhancerPanel(vm, it) }
        "ai" -> AiHubPanel(vm)
        else -> return false
    }
    if (c == null && id !in setOf("captions", "beats", "ai")) Hint(t("Selecciona primero un elemento en la línea de tiempo.", "Select an item in the timeline first."))
    return true
}

/** Panel común para descargar un modelo de voz cuando falta. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ModelGate(vm: EditorViewModel, lang: String, speakers: Boolean): Boolean {
    val ctx = vm.getApplication<android.app.Application>()
    var refresh by remember { mutableStateOf(0) }
    val needed = listOfNotNull(SpeechModels.forLang(lang), if (speakers) SpeechModels.all.first { it.speaker } else null).filter { !SpeechModels.installed(ctx, it) }
    if (refresh >= 0 && needed.isEmpty()) return true
    Hint(t("La transcripción funciona sin conexión, pero necesita descargar una vez estos modelos (Vosk, licencia Apache 2.0) desde alphacephei.com:", "Transcription works offline, but it needs a one-time download of these models (Vosk, Apache 2.0) from alphacephei.com:"))
    needed.forEach { m -> Text("• ${m.nameEs} — ${m.sizeMb} MB", Modifier.padding(horizontal = 16.dp)) }
    Button(onClick = {
        vm.runTask(Tr.t("Descargando modelos", "Downloading models")) { prog ->
            needed.forEachIndexed { i, m -> SpeechModels.download(ctx, m) { p, d -> prog((i + p) / needed.size, d) } }
            withContext(Dispatchers.Main) { refresh++ }
        }
    }, modifier = Modifier.padding(16.dp)) { Text(t("Descargar (requiere internet)", "Download (requires internet)")) }
    return false
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CaptionsPanel(vm: EditorViewModel, only: Clip?) {
    val lang = LocalLang.current
    var speechLang by remember { mutableStateOf(Tr.lang) }
    var speakers by remember { mutableStateOf(false) }
    var template by remember { mutableStateOf("cap_highlight") }
    var maxChars by remember { mutableFloatStateOf(28f) }
    var bilingual by remember { mutableStateOf<String?>(null) }
    var highlight by remember { mutableStateOf(true) }
    var emoji by remember { mutableStateOf(false) }
    SectionTitle(t("Subtítulos automáticos (local)", "Automatic captions (local)"))
    ChoiceChips(listOf("es" to "Español", "en" to "English"), speechLang, { speechLang = it })
    ToggleRow(t("Detectar hablantes", "Detect speakers"), speakers, { speakers = it }, t("Separa voces y permite estilo y posición por persona.", "Separates voices and allows per-person style and position."))
    ToggleRow(t("AI Highlight: destacar palabras clave", "AI Highlight: emphasize key words"), highlight, { highlight = it })
    ToggleRow(t("AI Emoji: proponer emojis", "AI Emoji: suggest emojis"), emoji, { emoji = it })
    ChoiceChips(TextTemplates.all.filter { it.category == "caption" }.map { it.id to (if (lang == "en") it.nameEn else it.nameEs) }, template, { template = it })
    LiveSlider(t("Caracteres por línea", "Characters per line"), maxChars, 12f..48f, 28f, format = { "${it.toInt()}" }, onLive = { maxChars = it }) { maxChars = it }
    ChoiceChips(listOf<Pair<String?, String>>(null to t("Sin segunda lengua", "No second language")) + TranslatorAi.supported.filter { it.first != speechLang }.map { it.first to it.second }, bilingual, { bilingual = it })
    if (!ModelGate(vm, speechLang, speakers)) return
    Button(onClick = {
        val sl = speechLang; val spk = speakers; val tpl = TextTemplates.byId(template)!!; val mc = maxChars.toInt(); val bi = bilingual; val hl = highlight; val em = emoji
        vm.runTask(Tr.t("Transcribiendo", "Transcribing")) { prog ->
            val p = vm.current
            val sources = only?.let { listOf(it) } ?: p.tracks.filter { it.type == TrackType.MAIN || it.type == TrackType.AUDIO || it.type == TrackType.OVERLAY }.flatMap { tr -> tr.clips.filter { c -> c.hasMediaAudio && !c.audio.muted && !tr.muted && (c.kind == ClipKind.AUDIO || p.asset(c.source?.mediaId)?.hasAudio == true) } }
            if (sources.isEmpty()) error(Tr.t("No hay audio para transcribir", "No audio to transcribe"))
            val all = ArrayList<com.zairvek.zaircut.core.speech.TWord>()
            sources.forEachIndexed { i, c ->
                val tr = Transcriber(vm.getApplication(), vm.resolver).transcribe(p, c, sl, spk) { pp, d -> prog((i + pp) / sources.size * 0.85f, d) }
                all += tr.words
                // se guarda la transcripción (para Edit Speech)
                File(vm.files.derived, "transcript_${c.id}.json").writeText(com.zairvek.zaircut.core.model.ProjectJson.json.encodeToString(Transcript.serializer(), tr))
            }
            all.sortBy { it.startUs }
            if (all.isEmpty()) error(Tr.t("No se reconoció habla", "No speech recognized"))
            val words = all.map { WordTiming(it.text, it.startUs, it.endUs, confidence = it.confidence) }
            var cues = CaptionSegmenter.segment(words, CaptionSegmenter.Options(maxChars = mc), all.map { it.speaker })
            if (bi != null) {
                prog(0.9f, Tr.t("Traduciendo", "Translating"))
                val tr = TranslatorAi.translate(cues.map { it.text }, sl, bi, false) { _, _ -> }
                cues = cues.mapIndexed { i, cu -> cu.copy(secondary = tr[i]) }
            }
            val emojis = if (em) EmojiSuggester.suggest(all.map { it.text }).associateBy { it.wordIndex } else emptyMap()
            withContext(Dispatchers.Main) { insertCaptions(vm, cues, tpl, hl, all.map { it.text }, emojis) }
        }
    }, modifier = Modifier.padding(16.dp)) { Text(if (only != null) t("Transcribir este clip", "Transcribe this clip") else t("Generar subtítulos del proyecto", "Generate project captions")) }
    SectionTitle(t("Archivos de subtítulos", "Subtitle files"))
    SubtitleFilesRow(vm, template)
    Hint(t("Corregir un subtítulo cambia solo el texto. Para regenerar la voz, usa IA → Edit Speech.", "Fixing a caption changes only the text. To regenerate the voice, use AI → Edit Speech."))
}

/** Inserta los subtítulos como clips de texto agrupados (un grupo por transcripción). */
@androidx.annotation.OptIn(UnstableApi::class)
fun insertCaptions(vm: EditorViewModel, cues: List<Cue>, tpl: TextTemplates.TextTemplate, highlight: Boolean, allWords: List<String>, emojis: Map<Int, EmojiSuggester.Suggestion>) {
    val group = Ids.new("cap")
    val speakers = cues.mapNotNull { it.speaker }.distinct()
    vm.edit(Tr.t("Subtítulos", "Captions")) { p0 ->
        var p = p0
        var wordCursor = 0
        val hlSet = if (highlight) Keywords.pick(allWords) else emptySet()
        for (cu in cues) {
            val n = cu.words.size
            val words = cu.words.mapIndexed { i, w -> w.copy(highlight = (wordCursor + i) in hlSet) }
            // posición por hablante: alterna abajo y arriba
            val y = if (speakers.size > 1 && cu.speaker != null) (if (speakers.indexOf(cu.speaker) % 2 == 0) 0.8f else 0.68f) else 0.8f
            val style = if (speakers.size > 1 && cu.speaker != null && speakers.indexOf(cu.speaker) % 2 == 1) tpl.style.copy(color = 0xFFFFE082) else tpl.style
            val clip = Clip(Ids.new("txt"), ClipKind.TEXT, cu.startUs, (cu.endUs - cu.startUs).coerceAtLeast(300_000),
                text = TextContent(cu.text, style, tpl.id, group, tpl.captionMode, words, tpl.highlightColor, cu.speaker, cu.secondary),
                visual = VisualProps(transform = Transform(y = y)), animation = tpl.animation)
            p = TimelineOps.placeOnFreeTrack(p, clip).first
            for (i in 0 until n) emojis[wordCursor + i]?.let { s ->
                val w = cu.words[i]
                p = TimelineOps.placeOnFreeTrack(p, Clip(Ids.new("stk"), ClipKind.STICKER, cu.startUs + w.startUs, 1_200_000, sticker = com.zairvek.zaircut.core.model.StickerContent("emoji:${s.emoji}", size = 0.14f), visual = VisualProps(transform = Transform(x = 0.78f, y = y - 0.1f)), animation = com.zairvek.zaircut.core.model.AnimationSet(com.zairvek.zaircut.core.model.AnimationRef("in_pop", 300_000), com.zairvek.zaircut.core.model.AnimationRef("out_fade", 200_000)))).first
            }
            wordCursor += n
        }
        p
    }
    vm.message.value = Tr.t("Subtítulos añadidos: ${cues.size}", "Captions added: ${cues.size}")
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun SubtitleFilesRow(vm: EditorViewModel, template: String) {
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.runTask(Tr.t("Importando subtítulos", "Importing subtitles"), false) { _ ->
            val text = vm.getApplication<android.app.Application>().contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() } ?: error("No se pudo leer")
            val cues = if (text.trimStart().startsWith("WEBVTT")) Vtt.parse(text) else Srt.parse(text)
            withContext(Dispatchers.Main) { insertCaptions(vm, cues.map { it.copy(words = TimelineOps.distributeWords(it.text, it.endUs - it.startUs)) }, TextTemplates.byId(template)!!.copy(captionMode = CaptionMode.STATIC), false, emptyList(), emptyMap()) }
        }
    }
    var exportFmt by remember { mutableStateOf("srt") }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null) {
            val cues = currentCues(vm.current)
            val txt = if (exportFmt == "vtt") Vtt.write(cues) else Srt.write(cues)
            vm.getApplication<android.app.Application>().contentResolver.openOutputStream(uri)?.use { it.write(txt.toByteArray()) }
            vm.message.value = Tr.t("Subtítulos guardados (${cues.size})", "Subtitles saved (${cues.size})")
        }
    }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { open.launch(arrayOf("application/x-subrip", "text/vtt", "text/plain", "*/*")) }) { Text(t("Importar SRT/VTT", "Import SRT/VTT")) }
        OutlinedButton(onClick = { exportFmt = "srt"; save.launch(vm.current.name + ".srt") }) { Text(t("Exportar SRT", "Export SRT")) }
        OutlinedButton(onClick = { exportFmt = "vtt"; save.launch(vm.current.name + ".vtt") }) { Text(t("Exportar VTT", "Export VTT")) }
    }
}

fun currentCues(p: Project): List<Cue> = p.tracks.filter { it.type == TrackType.TEXT }.flatMap { it.clips }.filter { it.text?.captionTrackId != null }
    .sortedBy { it.startUs }.mapNotNull { c -> c.text?.let { Cue(c.startUs, c.endUs, it.text, speaker = it.speakerId, secondary = it.secondaryText) } }

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun HighlightPanel(vm: EditorViewModel, c: Clip) {
    val tc = c.text ?: return
    var ratio by remember { mutableFloatStateOf(0.15f) }
    Hint(t("Marca palabras importantes con color y negrita (análisis local del texto). Distinto del montaje de mejores escenas.", "Marks key words with color and bold (local text analysis). Different from best-scene montage."))
    LiveSlider(t("Proporción de palabras", "Share of words"), ratio, 0.05f..0.4f, 0.15f, format = ::pct, onLive = { ratio = it }) { ratio = it }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { applyHighlight(vm, listOf(c.id), ratio) }) { Text(t("Este texto", "This text")) }
        if (tc.captionTrackId != null) OutlinedButton(onClick = { applyHighlight(vm, vm.current.tracks.flatMap { it.clips }.filter { it.text?.captionTrackId == tc.captionTrackId }.map { it.id }, ratio) }) { Text(t("Todos los subtítulos", "All captions")) }
        TextButton(onClick = { vm.updateClip(Tr.t("Quitar resaltado", "Remove highlight"), c.id) { it.copy(text = it.text?.copy(words = it.text!!.words.map { w -> w.copy(highlight = false) })) } }) { Text(t("Quitar", "Remove")) }
    }
    Text(t("Toca una palabra para marcarla o desmarcarla:", "Tap a word to toggle it:"), Modifier.padding(16.dp, 8.dp))
    val words = tc.words.ifEmpty { TimelineOps.distributeWords(tc.text, c.durationUs) }
    FlowRow(Modifier.padding(horizontal = 12.dp)) {
        words.forEachIndexed { i, w ->
            TextButton(onClick = { vm.updateClip(Tr.t("Resaltado", "Highlight"), c.id) { cl -> val ws = cl.text!!.words.ifEmpty { words }; cl.copy(text = cl.text!!.copy(words = ws.mapIndexed { k, x -> if (k == i) x.copy(highlight = !x.highlight) else x })) } }) {
                Text(w.text, color = if (w.highlight) Color(tc.highlightColor.toInt()) else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun applyHighlight(vm: EditorViewModel, ids: List<String>, ratio: Float) = vm.edit(Tr.t("AI Highlight", "AI Highlight")) { p ->
    ids.fold(p) { acc, id -> TimelineOps.updateClip(acc, id) { cl ->
        val t0 = cl.text!!
        val ws = t0.words.ifEmpty { TimelineOps.distributeWords(t0.text, cl.durationUs) }
        val pick = Keywords.pick(ws.map { it.text }, ratio, 1)
        cl.copy(text = t0.copy(words = ws.mapIndexed { i, w -> w.copy(highlight = i in pick) }))
    } }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EmojiPanel(vm: EditorViewModel, c: Clip) {
    val tc = c.text ?: return
    val words = tc.words.ifEmpty { TimelineOps.distributeWords(tc.text, c.durationUs) }
    val sugg = remember(tc) { EmojiSuggester.suggest(words.map { it.text }, 2, 3) }
    var size by remember { mutableFloatStateOf(0.14f) }
    var dur by remember { mutableFloatStateOf(1.2f) }
    Hint(t("Propuestas a partir de las palabras del texto (diccionario local ES/EN). Ajusta tamaño, posición y duración después de insertarlas.", "Suggestions from the text's words (local ES/EN dictionary). Adjust size, position and duration after inserting."))
    if (sugg.isEmpty()) Text(t("No hay propuestas para este texto.", "No suggestions for this text."), Modifier.padding(16.dp))
    sugg.forEach { s -> Text("${s.emoji}  ← \"${words[s.wordIndex].text}\"", Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
    LiveSlider(t("Tamaño", "Size"), size, 0.05f..0.4f, 0.14f, format = ::pct, onLive = { size = it }) { size = it }
    LiveSlider(t("Duración", "Duration"), dur, 0.3f..4f, 1.2f, format = { "%.1f s".format(it) }, onLive = { dur = it }) { dur = it }
    Button(enabled = sugg.isNotEmpty(), onClick = {
        vm.edit(Tr.t("AI Emoji", "AI Emoji")) { p0 ->
            sugg.fold(p0) { p, s -> TimelineOps.placeOnFreeTrack(p, Clip(Ids.new("stk"), ClipKind.STICKER, c.startUs + words[s.wordIndex].startUs, (dur * 1e6).toLong(), sticker = com.zairvek.zaircut.core.model.StickerContent("emoji:${s.emoji}", size = size),
                visual = VisualProps(transform = Transform(x = (c.visual.transform.x + 0.3f).coerceAtMost(0.9f), y = (c.visual.transform.y - 0.1f).coerceAtLeast(0.1f))), animation = com.zairvek.zaircut.core.model.AnimationSet(com.zairvek.zaircut.core.model.AnimationRef("in_pop", 300_000)))).first }
        }
        vm.panel.value = null
    }, modifier = Modifier.padding(16.dp)) { Text(t("Insertar emojis", "Insert emojis")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TranslatePanel(vm: EditorViewModel, c: Clip) {
    val tc = c.text ?: return
    var from by remember { mutableStateOf(Tr.lang) }
    var to by remember { mutableStateOf(if (Tr.lang == "es") "en" else "es") }
    Hint(t("Traducción en el dispositivo con ML Kit. La primera vez descarga el modelo del idioma (~30 MB).", "On-device translation with ML Kit. The first time downloads the language model (~30 MB)."))
    ChoiceChips(TranslatorAi.supported, from, { from = it })
    ChoiceChips(TranslatorAi.supported, to, { to = it })
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { translateClips(vm, listOf(c), from, to) }) { Text(t("Este texto", "This text")) }
        if (tc.captionTrackId != null) OutlinedButton(onClick = { translateClips(vm, vm.current.tracks.flatMap { it.clips }.filter { it.text?.captionTrackId == tc.captionTrackId }, from, to) }) { Text(t("Todos los subtítulos", "All captions")) }
        TextButton(onClick = { vm.updateClip(Tr.t("Quitar traducción", "Remove translation"), c.id) { it.copy(text = it.text?.copy(secondaryText = null)) } }) { Text(t("Quitar", "Remove")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun translateClips(vm: EditorViewModel, clips: List<Clip>, from: String, to: String) = vm.runTask(Tr.t("Traduciendo", "Translating")) { prog ->
    val res = TranslatorAi.translate(clips.map { it.text?.text ?: "" }, from, to, false, prog)
    withContext(Dispatchers.Main) { vm.edit(Tr.t("Bilingüe", "Bilingual")) { p -> clips.foldIndexed(p) { i, acc, c -> TimelineOps.updateClip(acc, c.id) { it.copy(text = it.text?.copy(secondaryText = res[i])) } } } }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BeatsPanel(vm: EditorViewModel) {
    val p = vm.current
    val audios = p.tracks.filter { it.type == TrackType.AUDIO }.flatMap { it.clips }
    var mode by remember { mutableStateOf(BeatDetector.Mode.BEAT) }
    var src by remember { mutableStateOf(audios.firstOrNull()?.id) }
    var every by remember { mutableFloatStateOf(1f) }
    Hint(t("Detecta pulsos o picos de la música (análisis local) y crea marcadores corregibles. Luego puedes ajustar los cortes al ritmo.", "Detects music beats or peaks (local analysis) and creates editable markers. Then you can snap cuts to the rhythm."))
    if (audios.isEmpty()) { Hint(t("Añade antes una pista de música.", "Add a music track first.")); return }
    ChoiceChips(audios.map { it.id to (it.label.ifEmpty { p.asset(it.source?.mediaId)?.displayName ?: "Audio" }) }, src, { src = it })
    ChoiceChips(listOf(BeatDetector.Mode.BEAT to t("Pulso", "Beat"), BeatDetector.Mode.DOWNBEAT to t("Compás", "Bar"), BeatDetector.Mode.DRUM to t("Batería", "Drum"), BeatDetector.Mode.MELODY to t("Melodía", "Melody"), BeatDetector.Mode.PEAK to t("Picos", "Peaks")), mode, { mode = it })
    LiveSlider(t("Usar uno de cada", "Use one every"), every, 1f..8f, 1f, format = { "${it.toInt()}" }, onLive = { every = it }) { every = it }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = src != null, onClick = {
            val clip = audios.first { it.id == src }; val m = mode; val n = every.toInt()
            vm.runTask(Tr.t("Detectando ritmo", "Detecting beats")) { prog ->
                val a = p.asset(clip.source?.mediaId) ?: error("Sin audio")
                val r = LocalAi(vm.getApplication(), vm.resolver).beats(a, m, prog)
                val times = r.markers(m).filterIndexed { i, _ -> i % n == 0 }.filter { it >= clip.source!!.inUs && it < clip.source!!.outUs }.map { clip.startUs + com.zairvek.zaircut.core.speed.SpeedMath.sourceToOutputUs(it - clip.source!!.inUs, clip.source!!.lengthUs, clip.speed) }
                withContext(Dispatchers.Main) {
                    vm.edit(Tr.t("Marcadores de ritmo", "Beat markers")) { pr -> pr.copy(markers = pr.markers.filter { it.kind != MarkerKind.BEAT } + times.map { Marker(Ids.new("mrk"), it, MarkerKind.BEAT) }) }
                    vm.message.value = Tr.t("${times.size} marcadores · ${r.bpm.toInt()} BPM", "${times.size} markers · ${r.bpm.toInt()} BPM")
                }
            }
        }) { Text(t("Detectar", "Detect")) }
        OutlinedButton(onClick = { val at = vm.position.value; vm.edit(Tr.t("Marcador", "Marker")) { it.copy(markers = it.markers + Marker(Ids.new("mrk"), at, MarkerKind.BEAT)) } }) { Text(t("Añadir en el cursor", "Add at playhead")) }
        OutlinedButton(onClick = { val at = vm.position.value; vm.edit(Tr.t("Quitar marcador", "Remove marker")) { pr -> val near = pr.markers.minByOrNull { kotlin.math.abs(it.timeUs - at) }; pr.copy(markers = pr.markers.filter { it != near }) } }) { Text(t("Quitar el más cercano", "Remove nearest")) }
    }
    val beats = p.markers.filter { it.kind == MarkerKind.BEAT }
    Text(t("Marcadores: ", "Markers: ") + beats.size, Modifier.padding(16.dp, 8.dp))
    Button(enabled = beats.isNotEmpty(), onClick = { vm.edit(Tr.t("Cortes al ritmo", "Cuts to beat")) { pr -> AutoCut.snapCutsToBeats(pr, beats.map { it.timeUs }) } }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Ajustar cortes al ritmo (AI Beats)", "Snap cuts to the beat (AI Beats)")) }
    TextButton(onClick = { vm.edit(Tr.t("Quitar marcadores", "Clear markers")) { it.copy(markers = it.markers.filter { m -> m.kind != MarkerKind.BEAT }) } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Borrar todos los marcadores", "Clear all markers")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun CutoutPanel(vm: EditorViewModel, c: Clip) {
    val cut = c.visual.cutout
    Hint(t("Separa a la persona del fondo con ML Kit Selfie Segmentation (modelo incluido en la app, sin internet). El resultado se calcula una vez y se mantiene durante el clip.", "Separates the person from the background with ML Kit Selfie Segmentation (model bundled, offline). The result is computed once and kept along the clip."))
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            vm.runTask(Tr.t("Recortando persona", "Cutting out person")) { prog ->
                val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
                val f = File(vm.files.derived, "mask_${c.id}_${System.currentTimeMillis()}.zcms")
                LocalAi(vm.getApplication(), vm.resolver).segmentPerson(a, c, f, progress = prog)
                withContext(Dispatchers.Main) { vm.updateClip(Tr.t("Recorte inteligente", "Smart cutout"), c.id) { it.copy(visual = it.visual.copy(cutout = CutoutSettings(CutoutMode.PERSON, vm.files.rel(f)))) } }
            }
        }) { Text(t("Recortar persona", "Cut out person")) }
        if (cut != null) OutlinedButton(onClick = { vm.updateClip(Tr.t("Quitar recorte", "Remove cutout"), c.id) { it.copy(visual = it.visual.copy(cutout = null)) } }) { Text(t("Quitar", "Remove")) }
    }
    if (cut != null) {
        Hint(t("Para reemplazar el fondo: deja este clip en una superposición y pon el nuevo fondo (imagen, video o color) en la pista principal. Para chroma usa la herramienta Chroma.", "To replace the background: keep this clip on an overlay and put the new background (image, video or color) in the main track. For chroma use the Chroma tool."))
        val nav = LocalNav.current
        if (vm.selectedClip?.first?.type == TrackType.MAIN) TextButton(onClick = { com.zairvek.zaircut.ui.editor.onTool(vm, "to_overlay") }) { Text(t("Mover a superposición", "Move to overlay")) }
        nav.hashCode()
    }
}

/**
 * Detecta el rostro del clip con ML Kit (en el teléfono) y deja el retoque listo. Lo usan el panel de Retoque
 * y la cámara cuando se graba con «belleza» (antes el retoque de la cámara no hacía nada sin este paso).
 */
@androidx.annotation.OptIn(UnstableApi::class)
fun detectFacesFor(vm: EditorViewModel, clipId: String) {
    vm.runTask(Tr.t("Analizando rostro", "Analyzing face")) { prog ->
        val c = vm.current.findClip(clipId)?.second ?: error("Clip no encontrado")
        val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
        val f = File(vm.files.derived, "faces_${c.id}.json")
        val track = LocalAi(vm.getApplication(), vm.resolver).faces(a, c, f, 10f, prog)
        if (track.frames.isEmpty()) error(Tr.t("No se detectó ningún rostro", "No face detected"))
        withContext(Dispatchers.Main) { vm.updateClip(Tr.t("Retoque", "Retouch"), c.id) { it.copy(visual = it.visual.copy(retouch = (it.visual.retouch ?: RetouchSettings(smoothSkin = 0.4f)).copy(faceTrackPath = vm.files.rel(f)))) } }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun RetouchPanel(vm: EditorViewModel, c: Clip) {
    val r = c.visual.retouch
    Hint(t("Detecta el rostro con ML Kit (local) y aplica retoques graduables. Cada ajuste se puede desactivar.", "Detects the face with ML Kit (local) and applies adjustable retouching. Each control can be turned off."))
    if (r?.faceTrackPath == null) {
        Button(onClick = { detectFacesFor(vm, c.id) }, modifier = Modifier.padding(16.dp)) { Text(t("Detectar rostro", "Detect face")) }
        return
    }
    ToggleRow(t("Retoque activo", "Retouch on"), r.enabled, { v -> vm.updateClip(Tr.t("Retoque", "Retouch"), c.id) { it.copy(visual = it.visual.copy(retouch = it.visual.retouch?.copy(enabled = v))) } })
    fun live(f: (RetouchSettings) -> RetouchSettings) = vm.liveClip(c.id) { it.copy(visual = it.visual.copy(retouch = it.visual.retouch?.let(f))) }
    val l = Tr.t("Retoque", "Retouch")
    LiveSlider(t("Suavizar piel", "Smooth skin"), r.smoothSkin, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(smoothSkin = v) } }) { vm.commit(l) }
    LiveSlider(t("Blanquear dientes", "Whiten teeth"), r.whitenTeeth, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(whitenTeeth = v) } }) { vm.commit(l) }
    LiveSlider(t("Iluminar ojos", "Brighten eyes"), r.brightenEyes, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(brightenEyes = v) } }) { vm.commit(l) }
    LiveSlider(t("Agrandar ojos", "Enlarge eyes"), r.enlargeEyes, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(enlargeEyes = v) } }) { vm.commit(l) }
    LiveSlider(t("Afinar rostro", "Slim face"), r.slimFace, 0f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(slimFace = v) } }) { vm.commit(l) }
    LiveSlider(t("Afinar nariz", "Slim nose"), r.slimNose, -1f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(slimNose = v) } }) { vm.commit(l) }
    LiveSlider(t("Tamaño de boca", "Mouth size"), r.mouthSize, -1f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(mouthSize = v) } }) { vm.commit(l) }
    LiveSlider(t("Elevar cejas", "Lift eyebrows"), r.eyebrowLift, -1f..1f, 0f, format = ::pct, onLive = { v -> live { it.copy(eyebrowLift = v) } }) { vm.commit(l) }
    Hint(t("Los controles de rostro usan puntos de ojos y boca detectados; las posiciones de nariz y cejas se estiman a partir de ellos.", "Face controls use detected eye and mouth points; nose and brow positions are estimated from them."))
}

/** Selector de una caja sobre un fotograma del clip (para seguimiento). */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BoxPicker(vm: EditorViewModel, c: Clip, onBox: (RectF) -> Unit) {
    var img by remember { mutableStateOf<ImageBitmap?>(null) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    LaunchedEffect(c.id) {
        val a = vm.current.asset(c.source?.mediaId) ?: return@LaunchedEffect
        val local = (vm.position.value - c.startUs).coerceIn(0, c.durationUs)
        val b = withContext(Dispatchers.IO) { framePreview(vm, a, (c.source?.inUs ?: 0) + local, 640) }
        if (b != null) { img = b.asImageBitmap(); aspect = b.width.toFloat() / b.height }
    }
    var start by remember { mutableStateOf<Offset?>(null) }
    var end by remember { mutableStateOf<Offset?>(null) }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).aspectRatio(aspect)) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        Canvas(Modifier.fillMaxSize().pointerInput(Unit) {
            detectDragGestures(onDragStart = { start = it; end = it }, onDragEnd = {
                val s = start; val e = end
                if (s != null && e != null) onBox(RectF(minOf(s.x, e.x) / size.width, minOf(s.y, e.y) / size.height, maxOf(s.x, e.x) / size.width, maxOf(s.y, e.y) / size.height))
            }) { ch, _ -> end = ch.position }
        }) {
            val s = start; val e = end
            if (s != null && e != null) drawRect(Color(0xFFFFD400), Offset(minOf(s.x, e.x), minOf(s.y, e.y)), Size(kotlin.math.abs(e.x - s.x), kotlin.math.abs(e.y - s.y)), style = Stroke(3.dp.toPx()))
        }
    }
    Hint(t("Dibuja un rectángulo alrededor del objeto en el fotograma del cursor.", "Draw a rectangle around the object on the frame at the playhead."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun TrackingPanel(vm: EditorViewModel, c: Clip) {
    val p = vm.current
    if (c.kind == ClipKind.TEXT || c.kind == ClipKind.STICKER) {
        val targets = p.tracks.filter { it.type == TrackType.MAIN || it.type == TrackType.OVERLAY }.flatMap { it.clips }.filter { it.kind == ClipKind.VIDEO && it.startUs < c.endUs && it.endUs > c.startUs }
        if (targets.isEmpty()) { Hint(t("No hay un video debajo de este elemento para seguir.", "There's no video under this item to follow.")); return }
        var target by remember { mutableStateOf(targets.first().id) }
        val tc = targets.first { it.id == target }
        ChoiceChips(targets.map { it.id to (p.asset(it.source?.mediaId)?.displayName ?: "Video") }, target, { target = it })
        var box by remember { mutableStateOf<RectF?>(null) }
        BoxPicker(vm, tc) { box = it }
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = box != null, onClick = {
                val b = box!!
                vm.runTask(Tr.t("Siguiendo objeto", "Tracking object")) { prog ->
                    val a = p.asset(tc.source?.mediaId) ?: error("Sin recurso")
                    val startLocal = (vm.position.value - tc.startUs).coerceIn(0, tc.durationUs - 1)
                    val data = LocalAi(vm.getApplication(), vm.resolver).track(a, tc, b, startLocal, prog)
                    val f = File(vm.files.derived, "track_${tc.id}_${System.currentTimeMillis()}.json")
                    DerivedJson.writeTrack(f, data)
                    withContext(Dispatchers.Main) {
                        vm.updateClip(Tr.t("Seguimiento", "Tracking"), c.id) { cl ->
                            // desplazamiento para que el elemento conserve su posición relativa al objetivo
                            val st0 = com.zairvek.zaircut.engine.CompositionFactory(vm.getApplication(), vm.resolver).frameToCanvas(tc, startLocal, b.centerX(), b.centerY(), a, 1080, (1080 / p.canvas.aspect).toInt())
                            cl.copy(tracking = TrackingBinding(vm.files.rel(f), tc.id, offsetX = cl.visual.transform.x - st0[0], offsetY = cl.visual.transform.y - st0[1]))
                        }
                        vm.message.value = Tr.t("Seguimiento listo: revisa la trayectoria reproduciendo.", "Tracking ready: review it by playing.")
                    }
                }
            }) { Text(t("Iniciar seguimiento", "Start tracking")) }
            if (c.tracking != null) OutlinedButton(onClick = { vm.updateClip(Tr.t("Quitar seguimiento", "Remove tracking"), c.id) { it.copy(tracking = null) } }) { Text(t("Quitar", "Remove")) }
        }
        c.tracking?.let { tb ->
            SectionTitle(t("Revisar y corregir", "Review and correct"))
            Hint(t("Mueve el cursor a un instante donde el elemento se desvía, marca en el fotograma dónde está el objeto y pulsa \"Corregir aquí\". La trayectoria se ajusta alrededor de ese instante.", "Move the playhead to where the item drifts, mark where the object is on the frame and press \"Correct here\". The path is adjusted around that moment."))
            val tgtClip = p.findClip(tb.targetClipId)?.second
            var fix by remember { mutableStateOf<RectF?>(null) }
            if (tgtClip != null) BoxPicker(vm, tgtClip) { fix = it }
            TextButton(enabled = fix != null && tgtClip != null, onClick = {
                val b = fix!!
                vm.runTask(Tr.t("Corrigiendo", "Correcting"), false) { _ ->
                    val f = vm.files.resolve(tb.dataPath)
                    val data = DerivedJson.readTrack(f) ?: error("Sin datos")
                    val tgt = p.findClip(tb.targetClipId)?.second ?: error("Objetivo no encontrado")
                    val local = (vm.position.value - tgt.startUs).coerceIn(0, tgt.durationUs - 1)
                    // el recuadro marcado está en las mismas coordenadas del fotograma que la trayectoria
                    DerivedJson.writeTrack(f, data.correct(local, b.centerX(), b.centerY()))
                    withContext(Dispatchers.Main) { vm.refreshPreview(); vm.message.value = Tr.t("Trayectoria corregida", "Path corrected") }
                }
            }) { Text(t("Corregir aquí", "Correct here")) }
            ToggleRow(t("Seguir también escala", "Follow scale too"), tb.followScale, { v -> vm.updateClip(Tr.t("Seguimiento", "Tracking"), c.id) { it.copy(tracking = it.tracking?.copy(followScale = v)) } })
            ToggleRow(t("Seguir también rotación", "Follow rotation too"), tb.followRotation, { v -> vm.updateClip(Tr.t("Seguimiento", "Tracking"), c.id) { it.copy(tracking = it.tracking?.copy(followRotation = v)) } })
        }
    } else if (c.kind == ClipKind.VIDEO) {
        Hint(t("Selecciona el texto o sticker que debe seguir al objeto y abre Seguimiento desde ese elemento. Para que un mosaico siga un objeto, crea primero el mosaico y luego vuelve aquí.", "Select the text or sticker that should follow the object and open Tracking from it. To make a mosaic follow an object, create the mosaic first and come back here."))
        if (c.visual.mosaic.isNotEmpty()) {
            var box by remember { mutableStateOf<RectF?>(null) }
            BoxPicker(vm, c) { box = it }
            Button(enabled = box != null, onClick = {
                val b = box!!
                vm.runTask(Tr.t("Siguiendo zona", "Tracking area")) { prog ->
                    val a = p.asset(c.source?.mediaId) ?: error("Sin recurso")
                    val data = LocalAi(vm.getApplication(), vm.resolver).track(a, c, b, (vm.position.value - c.startUs).coerceIn(0, c.durationUs - 1), prog)
                    val f = File(vm.files.derived, "track_mosaic_${c.id}.json"); DerivedJson.writeTrack(f, data)
                    withContext(Dispatchers.Main) { vm.updateClip(Tr.t("Mosaico con seguimiento", "Tracked mosaic"), c.id) { it.copy(visual = it.visual.copy(mosaic = it.visual.mosaic.mapIndexed { i, r -> if (i == 0) r.copy(tracking = TrackingBinding(vm.files.rel(f), c.id), width = b.width(), height = b.height()) else r })) } }
                }
            }, modifier = Modifier.padding(16.dp)) { Text(t("Seguir con el mosaico", "Track with the mosaic")) }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StabilizePanel(vm: EditorViewModel, c: Clip) {
    var strength by remember { mutableFloatStateOf(c.visual.stabilization?.strength ?: 0.8f) }
    Hint(t("Analiza el movimiento de cámara con flujo óptico (local) y lo suaviza. Se recorta un poco el borde para ocultar los movimientos.", "Analyzes camera motion with optical flow (local) and smooths it. The edge is slightly cropped to hide motion."))
    LiveSlider(t("Intensidad", "Strength"), strength, 0.1f..1f, 0.8f, format = ::pct, onLive = { strength = it }) { v -> strength = v; if (c.visual.stabilization != null) vm.updateClip(Tr.t("Estabilizar", "Stabilize"), c.id) { it.copy(visual = it.visual.copy(stabilization = it.visual.stabilization?.copy(strength = v))) } }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val s = strength
            vm.runTask(Tr.t("Estabilizando", "Stabilizing")) { prog ->
                val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
                val data = LocalAi(vm.getApplication(), vm.resolver).stabilize(a, c, s, prog)
                val f = File(vm.files.derived, "stab_${c.id}.json"); DerivedJson.writeStab(f, data)
                withContext(Dispatchers.Main) { vm.updateClip(Tr.t("Estabilizar", "Stabilize"), c.id) { it.copy(visual = it.visual.copy(stabilization = StabilizationRef(vm.files.rel(f), s))) } }
            }
        }) { Text(if (c.visual.stabilization == null) t("Estabilizar", "Stabilize") else t("Volver a analizar", "Re-analyze")) }
        if (c.visual.stabilization != null) OutlinedButton(onClick = { vm.updateClip(Tr.t("Quitar estabilización", "Remove stabilization"), c.id) { it.copy(visual = it.visual.copy(stabilization = null)) } }) { Text(t("Quitar", "Remove")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AiCameraPanel(vm: EditorViewModel, c: Clip) {
    var motion by remember { mutableStateOf(Reframe.Motion.SMOOTH) }
    var zoom by remember { mutableFloatStateOf(1.25f) }
    var useBeats by remember { mutableStateOf(true) }
    Hint(t("Sigue el rostro principal y reencuadra el clip al formato del proyecto, con acercamientos en momentos destacados. Genera keyframes editables (local, ML Kit).", "Follows the main face and reframes the clip to the project format, zooming in on highlights. Creates editable keyframes (local, ML Kit)."))
    ChoiceChips(listOf(Reframe.Motion.SMOOTH to t("Movimiento suave", "Smooth motion"), Reframe.Motion.INSTANT to t("Cambios instantáneos", "Instant cuts")), motion, { motion = it })
    LiveSlider(t("Acercamiento en momentos destacados", "Zoom on highlights"), zoom, 1f..2f, 1.25f, format = { "%.2fx".format(it) }, onLive = { zoom = it }) { zoom = it }
    ToggleRow(t("Usar marcadores de ritmo como momentos destacados", "Use beat markers as highlights"), useBeats, { useBeats = it })
    Button(onClick = {
        val m = motion; val z = zoom; val ub = useBeats
        vm.runTask("AI Camera") { prog ->
            val p = vm.current
            val a = p.asset(c.source?.mediaId) ?: error("Sin recurso")
            val hl = if (ub) p.markers.filter { it.timeUs in c.startUs until c.endUs }.map { it.timeUs - c.startUs } else emptyList()
            val f = File(vm.files.derived, "faces_${c.id}.json")
            val k = LocalAi(vm.getApplication(), vm.resolver).aiCamera(a, c, p.canvas.aspect, m, z, f, hl, prog)
            withContext(Dispatchers.Main) { vm.updateClip("AI Camera", c.id) { it.copy(visual = it.visual.copy(fit = com.zairvek.zaircut.core.model.FitMode.FIT, keyframes = it.visual.keyframes.copy(x = k.x, y = k.y, scale = k.scale))) } }
        }
    }, modifier = Modifier.padding(16.dp)) { Text(t("Aplicar AI Camera", "Apply AI Camera")) }
    Hint(t("Para quitarlo, borra los keyframes de posición y escala en Keyframes.", "To remove it, clear position and scale keyframes in Keyframes."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ReversePanel(vm: EditorViewModel, c: Clip) {
    Hint(t("Genera una copia invertida del archivo (video y audio) y la usa en el clip. El original no se modifica.", "Creates a reversed copy of the file (video and audio) and uses it in the clip. The original is untouched."))
    if (c.reversedMediaId != null) {
        ToggleRow(t("Reproducir al revés", "Play backwards"), c.reversed, { v -> vm.edit(Tr.t("Invertir", "Reverse")) { TimelineOps.setReversed(it, c.id, v, null) } })
        return
    }
    Button(onClick = {
        vm.runTask(Tr.t("Invirtiendo", "Reversing")) { prog ->
            val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
            val ext = if (a.kind == MediaKind.AUDIO) "wav" else "mp4"
            val f = File(vm.files.derived, "reverse_${a.id}.$ext")
            if (!f.exists()) LocalAi(vm.getApplication(), vm.resolver).reverse(a, f, prog)
            val ra = vm.container.importer.importFile(f, MediaOrigin.DERIVED, vm.files).copy(derivedFrom = a.id, derivation = "reverse", durationUs = a.durationUs)
            withContext(Dispatchers.Main) { vm.edit(Tr.t("Invertir", "Reverse")) { TimelineOps.setReversed(it, c.id, true, ra) } }
        }
    }, modifier = Modifier.padding(16.dp)) { Text(t("Invertir clip", "Reverse clip")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun DenoisePanel(vm: EditorViewModel, c: Clip) {
    var strength by remember { mutableFloatStateOf(c.audio.denoiseStrength) }
    Hint(t("Reduce ruido de fondo constante (ventilador, zumbido, viento suave) por puerta espectral en el dispositivo. Se genera una versión limpia del audio; el original se conserva.", "Reduces steady background noise (fan, hum, light wind) with on-device spectral gating. A clean copy is generated; the original is kept."))
    LiveSlider(t("Intensidad", "Strength"), strength, 0.1f..1f, 0.7f, format = ::pct, onLive = { strength = it }) { strength = it }
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            val s = strength
            vm.runTask(Tr.t("Reduciendo ruido", "Reducing noise")) { prog ->
                val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
                val f = File(vm.files.derived, "denoise_${a.id}_${(s * 100).toInt()}.wav")
                if (!f.exists()) LocalAi(vm.getApplication(), vm.resolver).denoise(a, f, s, prog)
                val da = vm.container.importer.importFile(f, MediaOrigin.DERIVED, vm.files).copy(derivedFrom = a.id, derivation = "denoise")
                withContext(Dispatchers.Main) { vm.edit(Tr.t("Reducir ruido", "Denoise")) { p -> TimelineOps.updateClip(TimelineOps.addMedia(p, listOf(da)), c.id) { it.copy(audio = it.audio.copy(denoise = true, denoisedMediaId = da.id, denoiseStrength = s)) } } }
            }
        }) { Text(t("Aplicar", "Apply")) }
        if (c.audio.denoisedMediaId != null) OutlinedButton(onClick = { vm.updateClip(Tr.t("Comparar", "Compare"), c.id) { it.copy(audio = it.audio.copy(denoise = !it.audio.denoise)) } }) { Text(if (c.audio.denoise) t("Escuchar original", "Hear original") else t("Escuchar limpio", "Hear clean")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun RemoverPanel(vm: EditorViewModel, c: Clip) {
    var strokes by remember { mutableStateOf<List<BrushStroke>>(emptyList()) }
    var follow by remember { mutableStateOf(false) }
    Hint(t("Pinta sobre el objeto a borrar. Se reconstruye en el dispositivo (mediana temporal + difusión). Funciona mejor con objetos pequeños y cámara quieta; la versión en la nube requiere un proveedor.", "Paint over the object to erase. It's rebuilt on-device (temporal median + diffusion). Works best for small objects and a still camera; the cloud version needs a provider."))
    BrushOverFrame(vm, c, strokes) { strokes = it }
    ToggleRow(t("El objeto se mueve (seguirlo)", "Object moves (follow it)"), follow, { follow = it })
    Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = strokes.isNotEmpty(), onClick = {
            val s = strokes; val fl = follow
            vm.runTask("AI Remover") { prog ->
                val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
                val ext = if (a.kind == MediaKind.IMAGE) "png" else "mp4"
                val f = File(vm.files.derived, "remove_${c.id}_${System.currentTimeMillis()}.$ext")
                LocalAi(vm.getApplication(), vm.resolver).remove(a, c, s, f, fl, prog)
                val ra = vm.container.importer.importFile(f, MediaOrigin.DERIVED, vm.files).copy(derivedFrom = a.id, derivation = "remove")
                withContext(Dispatchers.Main) {
                    vm.edit("AI Remover") { p ->
                        val p1 = TimelineOps.addMedia(p, listOf(ra))
                        TimelineOps.updateClip(p1, c.id) { cl -> if (a.kind == MediaKind.IMAGE) cl.copy(source = cl.source?.copy(mediaId = ra.id)) else cl.copy(source = com.zairvek.zaircut.core.model.SourceRange(ra.id, 0, ra.durationUs.coerceAtLeast(100_000)), speed = cl.speed) }
                    }
                    vm.message.value = Tr.t("Listo. Para comparar con el original usa Deshacer/Rehacer.", "Done. To compare with the original use Undo/Redo.")
                }
            }
        }) { Text(t("Borrar objeto", "Erase object")) }
        TextButton(onClick = { strokes = emptyList() }) { Text(t("Limpiar trazos", "Clear strokes")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun BrushOverFrame(vm: EditorViewModel, c: Clip, strokes: List<BrushStroke>, onChange: (List<BrushStroke>) -> Unit) {
    var img by remember { mutableStateOf<ImageBitmap?>(null) }
    var aspect by remember { mutableFloatStateOf(16f / 9f) }
    var radius by remember { mutableFloatStateOf(0.04f) }
    var current by remember { mutableStateOf<List<Float>>(emptyList()) }
    LaunchedEffect(c.id) {
        val a = vm.current.asset(c.source?.mediaId) ?: return@LaunchedEffect
        val b = withContext(Dispatchers.IO) { framePreview(vm, a, (c.source?.inUs ?: 0) + (vm.position.value - c.startUs).coerceIn(0, c.durationUs), 720) }
        if (b != null) { img = b.asImageBitmap(); aspect = b.width.toFloat() / b.height }
    }
    LiveSlider(t("Tamaño del pincel", "Brush size"), radius, 0.01f..0.15f, 0.04f, format = ::pct, onLive = { radius = it }) { radius = it }
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp).aspectRatio(aspect)) {
        img?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds) }
        Canvas(Modifier.fillMaxSize().pointerInput(radius) {
            detectDragGestures(onDragStart = { o -> current = listOf(o.x / size.width, o.y / size.height) }, onDragEnd = { if (current.size >= 2) onChange(strokes + BrushStroke(current, radius)); current = emptyList() }) { ch, _ -> current = current + listOf(ch.position.x / size.width, ch.position.y / size.height) }
        }) {
            for (s in strokes + if (current.isNotEmpty()) listOf(BrushStroke(current, radius)) else emptyList()) {
                val path = Path(); var i = 0
                while (i + 1 < s.points.size) { val x = s.points[i] * size.width; val y = s.points[i + 1] * size.height; if (i == 0) path.moveTo(x, y) else path.lineTo(x, y); i += 2 }
                drawPath(path, Color(0x88FF3D6E), style = Stroke(s.radius * 2 * size.width, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun EnhancerPanel(vm: EditorViewModel, c: Clip) {
    SectionTitle(t("Mejora visual automática (local)", "Automatic enhancement (local)"))
    Hint(t("Ajusta exposición, contraste, saturación y nitidez a partir del análisis del fotograma. No destructivo.", "Adjusts exposure, contrast, saturation and sharpness from frame analysis. Non-destructive."))
    Button(onClick = {
        vm.runTask(Tr.t("Analizando", "Analyzing")) { _ ->
            val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
            val b = framePreview(vm, a, (c.source?.inUs ?: 0) + (c.source?.lengthUs ?: 0) / 2, 200) ?: error("Sin fotograma")
            val px = IntArray(b.width * b.height); b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
            val d = com.zairvek.zaircut.core.color.ColorMath.autoCorrect(px)
            withContext(Dispatchers.Main) { vm.updateClip("AI Enhancer", c.id) { it.copy(visual = it.visual.copy(color = it.visual.color.copy(auto = d, autoAmount = 1f, sharpen = maxOf(it.visual.color.sharpen, 0.35f), vibrance = maxOf(it.visual.color.vibrance, 0.15f)))) } }
        }
    }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Mejorar", "Enhance")) }
    SectionTitle(t("Interpolación de movimiento (local)", "Motion interpolation (local)"))
    Hint(t("Duplica los fotogramas por segundo del tramo (p. ej. 30 → 60) generando fotogramas intermedios por flujo óptico de bloques. Lento en clips largos; se limita a 1280 px.", "Doubles the frame rate of the span (e.g. 30 → 60) by generating in-between frames with block optical flow. Slow on long clips; limited to 1280 px."))
    Button(onClick = {
        vm.runTask(Tr.t("Interpolando", "Interpolating")) { prog ->
            val a = vm.current.asset(c.source?.mediaId) ?: error("Sin recurso")
            val f = File(vm.files.derived, "interp_${c.id}_${System.currentTimeMillis()}.mp4")
            LocalAi(vm.getApplication(), vm.resolver).interpolate(a, c, f, progress = prog)
            val ra = vm.container.importer.importFile(f, MediaOrigin.DERIVED, vm.files).copy(derivedFrom = a.id, derivation = "interpolate")
            withContext(Dispatchers.Main) { vm.edit(Tr.t("Interpolación", "Interpolation")) { p -> TimelineOps.updateClip(TimelineOps.addMedia(p, listOf(ra)), c.id) { it.copy(source = com.zairvek.zaircut.core.model.SourceRange(ra.id, 0, ra.durationUs)) } } }
        }
    }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Interpolar a doble FPS", "Interpolate to double FPS")) }
    SectionTitle(t("Aumento de resolución con IA (nube)", "AI upscaling (cloud)"))
    Hint(t("Requiere un proveedor configurado (fal.ai o servicio propio). Se mostrará el costo antes de enviar el clip.", "Requires a configured provider (fal.ai or own service). The cost is shown before sending the clip."))
    val nav = LocalNav.current
    OutlinedButton(onClick = { vm.save(true); nav.go(Route.AiTool("upscale", vm.current.id)) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Abrir", "Open")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AiHubPanel(vm: EditorViewModel) {
    val nav = LocalNav.current
    val items = listOf(
        "captions" to t("Subtítulos automáticos", "Auto captions"), "beats" to t("Detectar ritmo", "Beat detection"), "music" to t("Generar música", "Generate music"), "sfx" to t("Efectos de sonido", "Sound effects"),
        "tts" to t("Texto a voz", "Text to speech"), "voice_clone" to t("Clonar mi voz", "Clone my voice"), "edit_speech" to "Edit Speech",
        "text_to_video" to t("Texto a video", "Text to video"), "image_to_video" to t("Imagen a video", "Image to video"), "story_to_video" to t("Historia a video", "Story to video"),
        "product_ad" to t("Video publicitario", "Product ad"), "video_to_video" to t("Video a video", "Video to video"), "ai_show" to "AI Show", "upscale" to t("Aumentar resolución", "Upscale"),
    )
    Hint(t("Las herramientas de clip (Recorte inteligente, Retoque, AI Camera, AI Remover…) aparecen al seleccionar un clip.", "Clip tools (Smart cutout, Retouch, AI Camera, AI Remover…) appear when a clip is selected."))
    FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEach { (id, name) ->
            OutlinedButton(onClick = {
                when (id) {
                    "captions", "beats" -> vm.panel.value = id
                    // música, efectos y voz se generan en el teléfono desde el panel de audio
                    "music", "sfx", "tts" -> { vm.audioTab = id; vm.panel.value = "audio" }
                    else -> { vm.save(true); nav.go(Route.AiTool(id, vm.current.id)) }
                }
            }) { Text(name) }
        }
    }
}

