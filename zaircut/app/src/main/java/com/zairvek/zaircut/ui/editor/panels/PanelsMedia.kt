@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.zairvek.zaircut.ui.editor.panels

import android.Manifest
import android.content.pm.PackageManager
import android.media.MediaRecorder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.util.UnstableApi
import com.zairvek.zaircut.core.catalog.Effects
import com.zairvek.zaircut.core.catalog.Stickers
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.synth.MusicGenerator
import com.zairvek.zaircut.core.synth.SfxGenerator
import com.zairvek.zaircut.core.template.TextTemplates
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LiveSlider
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.SectionTitle
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.editor.EditorViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun mediaPanel(vm: EditorViewModel, id: String): Boolean {
    when (id) {
        "add_main" -> ImportPanel(vm, "main")
        "overlay" -> { ImportPanel(vm, "overlay"); Hint(t("La superposición se coloca en el cursor a la mitad de tamaño. Muévela y escálala en la vista previa.", "The overlay is placed at the playhead at half size. Move and scale it in the preview.")) }
        "audio" -> AudioPanel(vm)
        "text" -> AddTextPanel(vm)
        "stickers" -> StickersPanel(vm)
        "effects_layer" -> {
            Hint(t("Añade un efecto que afecta a todo lo que se ve durante su tramo (pista de efectos).", "Add an effect over everything visible during its span (effects track)."))
            EffectGrid(null, vm) { e -> vm.edit(Tr.t("Efecto", "Effect")) { TimelineOps.addEffectClip(it, e, vm.position.value, 3_000_000, Effects.byId(e)?.params?.firstOrNull()?.default ?: 0.5f).first } }
        }
        "replace" -> ReplacePanel(vm)
        "voiceover" -> VoiceOverPanel(vm)
        "camera_hint" -> { val nav = LocalNav.current; Button(onClick = { vm.save(true); nav.go(Route.Camera(vm.current.id)) }, modifier = Modifier.padding(16.dp)) { Text(t("Abrir cámara", "Open camera")) }; Hint(t("Lo que grabes se añadirá al final de la pista principal.", "Recordings are added at the end of the main track.")) }
        else -> return false
    }
    return true
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ImportPanel(vm: EditorViewModel, target: String) {
    val copy = com.zairvek.zaircut.ui.LocalSettings.current.copyImports
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> if (uris.isNotEmpty()) { vm.importInto(uris, target, copy = copy); vm.panel.value = null } }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) { vm.importInto(uris, target, copy = copy); vm.panel.value = null } }
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) { Icon(Icons.Filled.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text(t("Galería", "Gallery")) }
        OutlinedButton(onClick = { files.launch(arrayOf("video/*", "image/*")) }) { Icon(Icons.Filled.Folder, null); Spacer(Modifier.width(6.dp)); Text(t("Archivos y nube", "Files & cloud")) }
    }
    Hint(t("\"Archivos y nube\" abre el selector de Android: carpetas del teléfono, tarjeta SD y servicios como Google Drive u OneDrive si están instalados. La nube WebDAV propia está en Ajustes → Nube.", "\"Files & cloud\" opens the Android picker: phone folders, SD card and services like Google Drive or OneDrive if installed. Your own WebDAV cloud is in Settings → Cloud."))
    if (copy) Hint(t("Los archivos se copiarán dentro del proyecto (Ajustes).", "Files will be copied into the project (Settings)."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AudioPanel(vm: EditorViewModel) {
    // la pestaña puede venir elegida desde el panel de IA (música, efectos o voz generados en el teléfono)
    var tab by remember { mutableStateOf(vm.audioTab.also { vm.audioTab = "library" }) }
    ChoiceChips(listOf("library" to t("Biblioteca", "Library"), "import" to t("Importar", "Import"), "music" to t("Generar música", "Generate music"), "sfx" to t("Efectos de sonido", "Sound effects"), "tts" to t("Texto a voz", "Text to speech")), tab, { tab = it })
    when (tab) {
        "library" -> {
            val items by vm.container.library.items.collectAsState()
            val audio = items.filter { it.kind == "music" || it.kind == "sfx" || it.kind == "voice" }
            if (audio.isEmpty()) Hint(t("Aún no hay audio en tu biblioteca. Genera música o efectos aquí mismo; todo lo generado en el dispositivo es libre de derechos.", "No audio in your library yet. Generate music or effects here; everything generated on-device is royalty-free."))
            audio.forEach { it2 ->
                Row(Modifier.fillMaxWidth().clickable {
                    vm.addGeneratedFile(vm.container.library.file(it2), MediaOrigin.LIBRARY, "audio", it2.title, role = if (it2.kind == "music") AudioRole.MUSIC else AudioRole.EFFECTS, license = it2.license)
                    vm.panel.value = null
                }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(it2.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${TimeFormat.short(it2.durationUs)} · ${it2.license}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(t("Añadir", "Add"), color = MaterialTheme.colorScheme.primary)
                }
            }
        }
        "import" -> {
            val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) { vm.importInto(uris, "audio", AudioRole.MUSIC); vm.panel.value = null } }
            Button(onClick = { files.launch(arrayOf("audio/*", "video/*")) }, modifier = Modifier.padding(16.dp)) { Text(t("Elegir música o sonido", "Pick music or sound")) }
            Hint(t("Usa solo audio que tengas derecho a utilizar. Si eliges un video, se usa su audio.", "Use only audio you are entitled to use. If you pick a video, its audio is used."))
        }
        "music" -> MusicGenPanel(vm)
        "sfx" -> SfxPanel(vm)
        "tts" -> TtsPanel(vm)
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun MusicGenPanel(vm: EditorViewModel) {
    val lang = LocalLang.current
    var mood by remember { mutableStateOf(MusicGenerator.Mood.HAPPY) }
    var dur by remember { mutableFloatStateOf((vm.current.durationUs / 1e6f).coerceIn(10f, 300f)) }
    var variants by remember { mutableFloatStateOf(1f) }
    var bpm by remember { mutableFloatStateOf(0f) }
    Hint(t("Generador procedural en el dispositivo (no IA, sin red): crea pistas propias por ambiente, duración y tempo. Para música con IA usa IA → AI Music con un proveedor configurado.", "On-device procedural generator (not AI, offline): creates original tracks by mood, length and tempo. For AI music use AI → AI Music with a configured provider."))
    ChoiceChips(MusicGenerator.Mood.entries.map { it to (if (lang == "en") it.en else it.es) }, mood, { mood = it })
    LiveSlider(t("Duración", "Length"), dur, 10f..300f, format = { TimeFormat.short((it * 1e6).toLong()) }, onLive = { dur = it }) { dur = it }
    LiveSlider(t("Tempo (0 = según ambiente)", "Tempo (0 = by mood)"), bpm, 0f..180f, 0f, format = { if (it < 40) "auto" else "${it.toInt()} BPM" }, onLive = { bpm = it }) { bpm = it }
    LiveSlider(t("Variantes", "Variants"), variants, 1f..6f, format = { "${it.toInt()}" }, onLive = { variants = it }) { variants = it }
    Button(onClick = {
        val m = mood; val d = dur; val n = variants.toInt(); val b = if (bpm < 40) 0 else bpm.toInt()
        vm.runTask(Tr.t("Generando música", "Generating music")) { prog ->
            for (i in 0 until n) {
                val seed = System.currentTimeMillis() % 100000 + i
                val r = MusicGenerator.generate(MusicGenerator.Request(m, d, b, seed), progress = { p -> prog((i + p) / n, "${i + 1}/$n") }, cancelled = { vm.isCancelled() })
                vm.container.library.saveAudio("music", r.title, r.pcm, "Generado en el dispositivo por ZairCut", "Propia: generada por el usuario con ZairCut; uso libre, también comercial", listOf(m.name.lowercase(), "${r.bpm}bpm"))
            }
            withContext(Dispatchers.Main) { vm.message.value = Tr.t("Música guardada en Biblioteca. Toca una pista para añadirla.", "Music saved in Library. Tap a track to add it.") }
        }
    }, modifier = Modifier.padding(16.dp)) { Text(t("Generar", "Generate")) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun SfxPanel(vm: EditorViewModel) {
    val lang = LocalLang.current
    var desc by remember { mutableStateOf("") }
    Hint(t("Describe el sonido (p. ej. \"golpe fuerte\", \"click de botón\", \"aplausos\"). Se sintetiza en el dispositivo a partir de recetas propias.", "Describe the sound (e.g. \"big hit\", \"button click\", \"applause\"). It is synthesized on-device from built-in recipes."))
    OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(t("Descripción", "Description")) }, singleLine = true)
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SfxGenerator.Kind.entries.forEach { k -> FilterChip(selected = false, onClick = { addSfx(vm, k, 1) }, label = { Text(if (lang == "en") k.en else k.es) }) }
    }
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = desc.isNotBlank(), onClick = { addSfx(vm, SfxGenerator.match(desc), 1) }) { Text(t("Generar e insertar", "Generate & insert")) }
        OutlinedButton(enabled = desc.isNotBlank(), onClick = { addSfx(vm, SfxGenerator.match(desc), (System.currentTimeMillis() % 1000)) }) { Text(t("Otra variante", "Another variant")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
private fun addSfx(vm: EditorViewModel, kind: SfxGenerator.Kind, seed: Long) = vm.runTask(Tr.t("Generando sonido", "Generating sound"), false) { _ ->
    val pcm = SfxGenerator.generate(kind, seed)
    val item = vm.container.library.saveAudio("sfx", kind.es, pcm, "Generado en el dispositivo por ZairCut", "Propia: uso libre, también comercial", listOf(kind.name.lowercase()))
    withContext(Dispatchers.Main) { vm.addGeneratedFile(vm.container.library.file(item), MediaOrigin.GENERATED_LOCAL, "audio", kind.es, role = AudioRole.EFFECTS, license = item.license) }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun TtsPanel(vm: EditorViewModel, initialText: String = "", onDone: ((File) -> Unit)? = null) {
    val ctx = LocalContext.current
    val tts = remember { com.zairvek.zaircut.ai.TtsEngine(ctx) }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }
    var text by remember { mutableStateOf(initialText) }
    var lang by remember { mutableStateOf(com.zairvek.zaircut.ui.common.Tr.lang) }
    var voices by remember { mutableStateOf<List<android.speech.tts.Voice>>(emptyList()) }
    var voice by remember { mutableStateOf<android.speech.tts.Voice?>(null) }
    var rate by remember { mutableFloatStateOf(1f) }
    var pitch by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(lang) { voices = runCatching { tts.voices(lang) }.getOrDefault(emptyList()); voice = voices.firstOrNull() }
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Texto a leer", "Text to read")) }, minLines = 3)
    ChoiceChips(listOf("es" to "Español", "en" to "English"), lang, { lang = it })
    if (voices.isEmpty()) Hint(t("No hay voces instaladas para este idioma. Instálalas en Ajustes de Android → Texto a voz.", "No voices installed for this language. Install them in Android Settings → Text-to-speech."))
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        voices.take(30).forEachIndexed { i, v -> FilterChip(selected = voice == v, onClick = { voice = v }, label = { Text("${t("Voz", "Voice")} ${i + 1}" + if (v.isNetworkConnectionRequired) " 🌐" else "") }) }
    }
    Hint(t("🌐 = la voz usa internet del motor de voz del sistema. Las demás funcionan sin conexión.", "🌐 = the voice uses the system TTS engine's internet. Others work offline."))
    LiveSlider(t("Velocidad", "Rate"), rate, 0.5f..2f, 1f, format = { "%.2fx".format(it) }, onLive = { rate = it }) { rate = it }
    LiveSlider(t("Tono", "Pitch"), pitch, 0.5f..2f, 1f, format = { "%.2f".format(it) }, onLive = { pitch = it }) { pitch = it }
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(enabled = text.isNotBlank(), onClick = { vm.runTask(Tr.t("Escucha previa", "Preview"), false) { _ -> tts.speak(text, voice, rate, pitch) } }) { Text(t("Escuchar", "Listen")) }
        Button(enabled = text.isNotBlank(), onClick = {
            vm.runTask(Tr.t("Generando voz", "Generating voice")) { _ ->
                val f = File(vm.files.derived, "tts_${System.currentTimeMillis()}.wav")
                tts.synthesize(text, voice, rate, pitch, f)
                withContext(Dispatchers.Main) {
                    if (onDone != null) onDone(f) else { vm.addGeneratedFile(f, MediaOrigin.TTS, "audio", Tr.t("Voz: ", "Voice: ") + text.take(24), role = AudioRole.VOICE, license = "Sintetizada con el motor de voz del sistema"); vm.panel.value = null }
                }
            }
        }) { Text(if (onDone != null) t("Generar", "Generate") else t("Insertar en el cursor", "Insert at playhead")) }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun AddTextPanel(vm: EditorViewModel) {
    var text by remember { mutableStateOf("") }
    val lang = LocalLang.current
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Escribe el texto", "Type the text")) })
    SectionTitle(t("Elige un estilo", "Pick a style"))
    FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextTemplates.all.filter { it.category != "caption" }.forEach { tt ->
            FilterChip(selected = false, onClick = {
                val txt = text.ifBlank { if (lang == "en") "Your text" else tt.sample }
                vm.edit(Tr.t("Añadir texto", "Add text")) { p ->
                    val (p1, id) = TimelineOps.addText(p, txt, vm.position.value, 3_000_000, tt.style, if (tt.category == "label") 0.75f else 0.5f)
                    vm.selection.value = id
                    TimelineOps.updateClip(p1, id) { it.copy(animation = tt.animation, text = it.text?.copy(templateId = tt.id, captionMode = tt.captionMode, highlightColor = tt.highlightColor)) }
                }
                vm.panel.value = null
            }, label = { Text(if (lang == "en") tt.nameEn else tt.nameEs) })
        }
    }
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun StickersPanel(vm: EditorViewModel) {
    val lang = LocalLang.current
    var cat by remember { mutableStateOf("emoji") }
    val favs by vm.container.library.favorites.collectAsState()
    val imagePick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.runTask(Tr.t("Importando", "Importing"), false) { _ ->
            val a = vm.container.importer.import(uri)
            withContext(Dispatchers.Main) { vm.edit(Tr.t("Sticker", "Sticker")) { p -> TimelineOps.addSticker(TimelineOps.addMedia(p, listOf(a)), "media:${a.id}", vm.position.value, 3_000_000, a.id).first }; vm.panel.value = null }
        }
    }
    ChoiceChips(listOf("emoji" to "Emoji", "shapes" to t("Formas", "Shapes"), "animated" to t("Animados", "Animated"), "labels" to t("Etiquetas", "Labels"), "fav" to t("Favoritos", "Favorites")), cat, { cat = it })
    val list = when (cat) { "fav" -> Stickers.all().filter { "sticker:${it.id}" in favs }; else -> Stickers.all().filter { it.category == cat } }
    FlowRow(Modifier.padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        list.forEach { s ->
            val label = if (s.id.startsWith("emoji:")) s.id.removePrefix("emoji:") else (if (lang == "en") s.nameEn else s.nameEs)
            TextButton(onClick = { vm.edit(Tr.t("Sticker", "Sticker")) { p -> val (np, sid) = TimelineOps.addSticker(p, s.id, vm.position.value); vm.selection.value = sid; np }; vm.panel.value = null }) {
                Text(label, fontSize = if (s.id.startsWith("emoji:")) 28.sp else 14.sp)
            }
        }
    }
    Row(Modifier.padding(horizontal = 12.dp)) {
        OutlinedButton(onClick = { imagePick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(t("Sticker desde imagen (PNG)", "Sticker from image (PNG)")) }
    }
    Hint(t("Mantén pulsado en Recursos → Stickers para marcar favoritos.", "Long-press in Library → Stickers to add favorites."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun ReplacePanel(vm: EditorViewModel) {
    val sel = vm.selectedClip ?: run { Hint(t("Selecciona un clip.", "Select a clip.")); return }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.runTask(Tr.t("Reemplazando", "Replacing"), false) { _ ->
            val a = vm.container.importer.import(uri)
            withContext(Dispatchers.Main) { vm.edit(Tr.t("Reemplazar", "Replace")) { TimelineOps.replaceMedia(it, sel.second.id, a) }; vm.panel.value = null }
        }
    }
    Button(onClick = { launcher.launch(arrayOf(if (sel.second.kind.name == "AUDIO") "audio/*" else "video/*", if (sel.second.kind.name == "AUDIO") "audio/*" else "image/*")) }, modifier = Modifier.padding(16.dp)) { Text(t("Elegir el nuevo archivo", "Pick the new file")) }
    Hint(t("Se conservan posición, efectos, filtros, máscaras y animaciones. Si el nuevo material es más corto, el clip se acorta.", "Position, effects, filters, masks and animations are kept. If the new media is shorter, the clip is shortened."))
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
private fun VoiceOverPanel(vm: EditorViewModel) {
    val ctx = LocalContext.current
    var recording by remember { mutableStateOf(false) }
    var level by remember { mutableFloatStateOf(0f) }
    var elapsed by remember { mutableStateOf(0L) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var file by remember { mutableStateOf<File?>(null) }
    var startAt by remember { mutableStateOf(0L) }
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it; if (!it) vm.message.value = Tr.t("Sin permiso de micrófono no se puede grabar. Puedes activarlo en Ajustes de Android.", "Without microphone permission recording is not possible. Enable it in Android Settings.") }
    LaunchedEffect(recording) {
        val t0 = System.currentTimeMillis()
        while (recording) { delay(80); elapsed = (System.currentTimeMillis() - t0) * 1000; level = ((recorder?.maxAmplitude ?: 0) / 32767f).coerceIn(0f, 1f) }
    }
    DisposableEffect(Unit) { onDispose { recorder?.let { runCatching { it.stop() }; it.release() } } }
    Hint(t("La grabación empieza en la posición del cursor y suena el video mientras grabas para que puedas sincronizar.", "Recording starts at the playhead and the video plays while you record so you can sync."))
    if (!granted) { Button(onClick = { perm.launch(Manifest.permission.RECORD_AUDIO) }, modifier = Modifier.padding(16.dp)) { Text(t("Permitir micrófono", "Allow microphone")) }; return }
    LinearProgressIndicator(progress = { level }, Modifier.fillMaxWidth().padding(16.dp).height(10.dp))
    Text(TimeFormat.short(elapsed), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.titleLarge)
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!recording) Button(onClick = {
            val f = File(vm.files.derived, "voz_${System.currentTimeMillis()}.m4a")
            val r = MediaRecorder(ctx).apply {
                setAudioSource(MediaRecorder.AudioSource.MIC); setOutputFormat(MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioSamplingRate(48000); setAudioEncodingBitRate(160_000); setOutputFile(f.absolutePath)
            }
            runCatching { r.prepare(); r.start() }.onFailure { vm.message.value = Tr.t("No se pudo iniciar el micrófono: ", "Could not start microphone: ") + it.message; r.release(); return@Button }
            recorder = r; file = f; startAt = vm.position.value; recording = true; vm.preview.play()
        }) { Icon(Icons.Filled.Mic, null); Spacer(Modifier.width(6.dp)); Text(t("Grabar", "Record")) }
        else Button(onClick = {
            vm.preview.pause()
            recorder?.let { runCatching { it.stop() }; it.release() }; recorder = null; recording = false
            file?.let { f -> if (f.length() > 0) vm.addGeneratedFile(f, MediaOrigin.VOICE_RECORDING, "audio", Tr.t("Voz en off", "Voice-over"), startAt, AudioRole.VOICE, "Grabación del usuario") }
            vm.panel.value = null
        }) { Icon(Icons.Filled.Stop, null); Spacer(Modifier.width(6.dp)); Text(t("Detener y añadir", "Stop & add")) }
    }
    Hint(t("Después puedes aplicar Cambiar voz, Reducir ruido o Ecualizador a la grabación.", "Afterwards you can apply Voice changer, Denoise or Equalizer to the recording."))
}

