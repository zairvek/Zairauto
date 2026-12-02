package com.zairvek.zaircut.ui.ai

import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.PersonSearch
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.size
import android.media.MediaPlayer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.zairvek.zaircut.ai.LocalAi
import com.zairvek.zaircut.ai.Provider
import com.zairvek.zaircut.ai.RemoteAi
import com.zairvek.zaircut.ai.RemoteOp
import com.zairvek.zaircut.ai.TtsEngine
import com.zairvek.zaircut.core.autocut.AutoCut
import com.zairvek.zaircut.core.model.MediaAsset
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.speech.SpeechDiff
import com.zairvek.zaircut.core.speech.TWord
import com.zairvek.zaircut.core.synth.MusicGenerator
import com.zairvek.zaircut.core.template.ProjectTemplates
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.engine.MediaResolver
import com.zairvek.zaircut.engine.ProjectFiles
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.LocalSettings
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LiveSlider
import com.zairvek.zaircut.ui.common.Pill
import com.zairvek.zaircut.ui.common.SectionTitle
import com.zairvek.zaircut.ui.common.ToggleRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Resultados de herramientas que el editor debe insertar al volver (proyecto → archivos). */
object PendingInserts {
    data class Item(val projectId: String, val file: File, val kind: String, val label: String, val origin: MediaOrigin, val license: String,
                    val filterId: String? = null, val retouch: Boolean = false, val sticker: String? = null)
    val queue = MutableStateFlow<List<Item>>(emptyList())
    fun add(i: Item) { queue.value = queue.value + i }
    fun take(projectId: String): List<Item> { val mine = queue.value.filter { it.projectId == projectId }; queue.value = queue.value - mine.toSet(); return mine }
}

data class AiModule(val id: String, val es: String, val en: String, val local: Boolean, val remote: RemoteOp?, val detailEs: String)

val AiModules = listOf(
    AiModule("auto_cut", "AI Auto Cut / Reel Maker", "AI Auto Cut / Reel Maker", true, null, "Local: análisis de nitidez, movimiento, rostros y audio; montaje al ritmo de música propia."),
    AiModule("captions", "Subtítulos automáticos", "Auto captions", true, null, "Local: Vosk (modelo de 39-40 MB por idioma, descarga única). Palabra a palabra, hablantes y bilingüe (ML Kit)."),
    AiModule("beats", "AI Beats", "AI Beats", true, null, "Local: detección de pulsos por flujo espectral."),
    AiModule("music", "AI Music", "AI Music", true, RemoteOp.MUSIC, "Local: generador procedural (no IA). Remoto: ElevenLabs Music o servicio propio (pago)."),
    AiModule("sfx", "AI Sound Effects", "AI Sound Effects", true, RemoteOp.SOUND_EFFECT, "Local: síntesis por recetas. Remoto: ElevenLabs Sound Effects (pago)."),
    AiModule("tts", "Texto a voz", "Text to speech", true, null, "Local: motor de voz del sistema (voces instaladas)."),
    AiModule("voice_clone", "Clonar mi voz", "Clone my voice", false, RemoteOp.VOICE_CLONE, "Remoto: ElevenLabs (requiere plan con clonación). Solo tu voz o una voz autorizada."),
    AiModule("edit_speech", "Edit Speech", "Edit Speech", true, RemoteOp.TTS_CLONED, "Local con voz del sistema; remoto con voz clonada."),
    AiModule("text_to_video", "Texto a video", "Text to video", false, RemoteOp.TEXT_TO_VIDEO, "Remoto: Veo (Gemini API) o fal.ai (pago por segundo)."),
    AiModule("image_to_video", "Imagen a video", "Image to video", false, RemoteOp.IMAGE_TO_VIDEO, "Remoto: Veo o fal.ai. Modos: inspiración, mezcla, transformación, retrato."),
    AiModule("story_to_video", "Historia a video", "Story to video", true, RemoteOp.TEXT_TO_VIDEO, "Local: guion gráfico editable con escenas. Remoto: genera cada escena con texto a video."),
    AiModule("product_ad", "Video publicitario", "Product ad", true, RemoteOp.IMAGE_TO_VIDEO, "Local: plantillas de anuncio con tu imagen. Remoto opcional: animar la imagen."),
    AiModule("video_to_video", "Video a video (VideoGen)", "Video to video", false, RemoteOp.VIDEO_TO_VIDEO, "Remoto: modelo configurable en fal.ai o servicio propio."),
    AiModule("ai_show", "AI Show", "AI Show", false, RemoteOp.STYLE_SHOW, "Remoto: transforma una foto o video con un estilo."),
    AiModule("upscale", "Aumento de resolución", "Upscaling", false, RemoteOp.UPSCALE, "Remoto: modelo de escalado en fal.ai o servicio propio."),
    AiModule("cutout", "Smart Cutout / AI Portrait", "Smart Cutout", true, null, "Local: ML Kit Selfie Segmentation (incluido). Desde el editor, con un clip seleccionado."),
    AiModule("remover", "AI Remover", "AI Remover", true, RemoteOp.INPAINT_VIDEO, "Local: reconstrucción por mediana temporal y difusión. Desde el editor."),
    AiModule("enhancer", "AI Enhancer", "AI Enhancer", true, RemoteOp.UPSCALE, "Local: mejora automática e interpolación por flujo óptico. Remoto: escalado con IA."),
    AiModule("ai_camera", "AI Camera", "AI Camera", true, null, "Local: rostros con ML Kit y keyframes de reencuadre. Desde el editor."),
)

@Composable
fun AiHubTab() {
    val nav = LocalNav.current
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val remote = remember(settings.proxyUrl) { RemoteAi(container.app, container.secrets) { settings.proxyUrl } }
    androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Adaptive(160.dp), Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
            Column {
                Text(t("Herramientas de IA", "AI tools"), style = MaterialTheme.typography.headlineSmall, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                Text(t("«En el teléfono» no envía nada. «Nube» necesita un proveedor en Ajustes y siempre te pide confirmación antes de enviar o gastar créditos.",
                    "“On device” sends nothing. “Cloud” needs a provider in Settings and always asks before uploading or spending credits."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        items(AiModules.size, key = { AiModules[it].id }) { idx ->
            val m = AiModules[idx]
            val cloudOk = m.remote?.let { remote.available(it).isNotEmpty() } ?: false
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable { when (m.id) { "auto_cut" -> nav.go(Route.AutoCut); else -> nav.go(Route.AiTool(m.id, null)) } }.padding(14.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(com.zairvek.zaircut.ui.theme.Accent, com.zairvek.zaircut.ui.theme.AccentDeep))),
                    contentAlignment = androidx.compose.ui.Alignment.Center) {
                    Icon(aiIcon(m.id), null, tint = androidx.compose.ui.graphics.Color.White, modifier = Modifier.size(24.dp))
                }
                Text(if (Tr.lang == "en") m.en else m.es, style = MaterialTheme.typography.titleSmall, maxLines = 2, modifier = Modifier.padding(top = 10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    if (m.local) Pill(t("En el teléfono", "On device"))
                    if (m.remote != null) Pill(if (cloudOk) t("Nube lista", "Cloud ready") else t("Nube", "Cloud"), if (cloudOk) MaterialTheme.colorScheme.primary.copy(alpha = 0.3f) else MaterialTheme.colorScheme.surfaceVariant)
                }
                Text(m.detailEs, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

private fun aiIcon(id: String): androidx.compose.ui.graphics.vector.ImageVector = when (id) {
    "captions", "transcribe" -> Icons.Filled.ClosedCaption
    "beats" -> Icons.Filled.GraphicEq
    "music", "sfx" -> Icons.Filled.MusicNote
    "tts", "voice_clone", "edit_speech" -> Icons.Filled.RecordVoiceOver
    "remover" -> Icons.Filled.AutoFixHigh
    "cutout", "portrait" -> Icons.Filled.PersonSearch
    "text_to_video", "image_to_video", "story_to_video", "video_to_video", "product_ad", "show" -> Icons.Filled.Movie
    else -> Icons.Filled.AutoAwesome
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiToolScreen(toolId: String, projectId: String?) {
    val nav = LocalNav.current
    val m = AiModules.firstOrNull { it.id == toolId }
    Scaffold(topBar = { TopAppBar(title = { Text(m?.let { if (Tr.lang == "en") it.en else it.es } ?: toolId) }, navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            m?.let { Hint(it.detailEs) }
            when (toolId) {
                "voice_clone" -> VoiceCloneTool()
                "edit_speech" -> EditSpeechTool(projectId)
                "tts" -> TtsTool(projectId)
                "story_to_video" -> StoryTool(projectId)
                "product_ad" -> ProductAdTool()
                "captions", "beats", "cutout", "remover", "enhancer", "ai_camera" -> {
                    Hint(t("Esta herramienta se usa dentro del editor: abre un proyecto, selecciona un clip y búscala en la barra de herramientas (o con la lupa).", "This tool is used inside the editor: open a project, select a clip and find it in the toolbar (or with the search icon)."))
                    Button(onClick = { nav.home(0) }, modifier = Modifier.padding(16.dp)) { Text(t("Ir a mis proyectos", "Go to my projects")) }
                }
                else -> m?.remote?.let { RemoteTool(it, toolId, projectId) }
            }
        }
    }
}

/** Herramienta remota genérica con consentimiento explícito, progreso, cancelación y resultado. */
@Composable
private fun RemoteTool(op: RemoteOp, toolId: String, projectId: String?) {
    val ctx = LocalContext.current
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val nav = LocalNav.current
    val remote = remember { RemoteAi(container.app, container.secrets) { settings.proxyUrl } }
    val providers = remote.available(op)
    var provider by remember { mutableStateOf(providers.firstOrNull()) }
    var prompt by remember { mutableStateOf("") }
    var input by remember { mutableStateOf<Uri?>(null) }
    var aspect by remember { mutableStateOf("9:16") }
    var duration by remember { mutableFloatStateOf(if (op == RemoteOp.MUSIC) 30f else if (op == RemoteOp.SOUND_EFFECT) 3f else 5f) }
    var mode by remember { mutableStateOf("inspiration") }
    var model by remember { mutableStateOf(ctx.getSharedPreferences("ai_models", 0).getString(op.name, defaultModel(op, provider)) ?: "") }
    var consent by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Pair<Float, String>?>(null) }
    var result by remember { mutableStateOf<File?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val scope = rememberCoroutineScope()
    val needsImage = op == RemoteOp.IMAGE_TO_VIDEO || op == RemoteOp.STYLE_SHOW
    val needsVideo = op == RemoteOp.VIDEO_TO_VIDEO || op == RemoteOp.UPSCALE || op == RemoteOp.INPAINT_VIDEO
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { input = it }

    if (providers.isEmpty()) {
        Text(t("No hay ningún proveedor configurado para esta función.", "No provider is configured for this feature."), Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        Hint(t("Proveedores posibles: ", "Possible providers: ") + op.providers.joinToString { it.label } + ". " + op.costEs)
        Button(onClick = { nav.go(Route.Providers) }, modifier = Modifier.padding(16.dp)) { Text(t("Configurar servicios de IA", "Set up AI services")) }
        return
    }
    ChoiceChips(providers.map { it to it.label }, provider, { provider = it; model = defaultModel(op, it) })
    if (provider == Provider.FAL || provider == Provider.GEMINI) {
        OutlinedTextField(model, { model = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Modelo", "Model")) }, singleLine = true)
        Hint(t("Los modelos cambian con frecuencia: escribe el identificador vigente del proveedor. Se recuerda para la próxima vez.", "Models change often: enter the provider's current identifier. It's remembered next time."))
    }
    if (op != RemoteOp.UPSCALE) OutlinedTextField(prompt, { prompt = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Descripción (prompt)", "Description (prompt)")) }, minLines = 3)
    if (op == RemoteOp.IMAGE_TO_VIDEO) ChoiceChips(listOf("inspiration" to t("Inspiración", "Inspiration"), "blend" to t("Mezcla", "Blend"), "transform" to t("Transformación", "Transformation"), "portrait" to t("Retrato", "Portrait")), mode, { mode = it })
    if (needsImage || needsVideo) {
        OutlinedButton(onClick = { pickImage.launch(PickVisualMediaRequest(if (needsVideo) ActivityResultContracts.PickVisualMedia.VideoOnly else ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(if (input == null) t("Elegir archivo", "Pick file") else t("Archivo elegido ✓", "File chosen ✓")) }
    }
    if (op == RemoteOp.TEXT_TO_VIDEO || op == RemoteOp.IMAGE_TO_VIDEO) ChoiceChips(listOf("9:16" to "9:16", "16:9" to "16:9", "1:1" to "1:1"), aspect, { aspect = it })
    if (op == RemoteOp.TEXT_TO_VIDEO || op == RemoteOp.IMAGE_TO_VIDEO || op == RemoteOp.MUSIC || op == RemoteOp.SOUND_EFFECT)
        LiveSlider(t("Duración", "Duration"), duration, if (op == RemoteOp.MUSIC) 10f..300f else 1f..10f, format = { "%.0f s".format(it) }, onLive = { duration = it }) { duration = it }

    val files = input?.let { listOf(it) } ?: emptyList()
    SectionTitle(t("Antes de enviar", "Before sending"))
    Text(t("Proveedor: ", "Provider: ") + (provider?.label ?: "") + (provider?.host?.takeIf { it.isNotBlank() }?.let { " ($it)" } ?: " (${settings.proxyUrl})"), Modifier.padding(horizontal = 16.dp))
    Text(t("Se enviará: ", "Will be sent: ") + (listOf(t("el texto del prompt", "the prompt text")) + files.map { t("1 archivo elegido", "1 chosen file") }).joinToString(", "), Modifier.padding(horizontal = 16.dp))
    Text(t("Costo: ", "Cost: ") + op.costEs, Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
    Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(consent, { consent = it }); Text(t("Entiendo y autorizo el envío y el posible cobro", "I understand and authorize the upload and possible charge")) }

    val ready = consent && provider != null && (prompt.isNotBlank() || op == RemoteOp.UPSCALE) && (!(needsImage || needsVideo) || input != null)
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(enabled = ready && progress == null, onClick = {
            error = null; result = null
            ctx.getSharedPreferences("ai_models", 0).edit().putString(op.name, model).apply()
            job = scope.launch {
                try {
                    progress = 0f to t0("Enviando")
                    val tmpInputs = files.map { u -> val f = File(ctx.cacheDir, "ai_in_${System.currentTimeMillis()}." + (if (needsVideo) "mp4" else "jpg")); ctx.contentResolver.openInputStream(u)?.use { i -> f.outputStream().use { i.copyTo(it) } }; f }
                    val ext = if (op == RemoteOp.MUSIC || op == RemoteOp.SOUND_EFFECT || op == RemoteOp.TTS_CLONED) "mp3" else if (op == RemoteOp.STYLE_SHOW && !needsVideo) "png" else "mp4"
                    val out = File(container.library.root, "ai/${op.name.lowercase()}_${System.currentTimeMillis()}.$ext").apply { parentFile?.mkdirs() }
                    val params = JSONObject().put("prompt", modePrompt(prompt, mode)).put("aspect", aspect).put("duration", duration.toInt()).put("seconds", duration.toDouble()).put("lengthMs", (duration * 1000).toInt()).put("model", model).put("mode", mode)
                    remote.run(op, provider!!, params, tmpInputs, out) { p, d -> progress = p to d }
                    tmpInputs.forEach { it.delete() }
                    result = out
                    container.library.add(com.zairvek.zaircut.data.LibraryItem("lib_" + System.currentTimeMillis(), if (ext == "mp3") (if (op == RemoteOp.MUSIC) "music" else "sfx") else "ai", prompt.take(40).ifBlank { op.es }, container.library.root.toPath().relativize(out.toPath()).toString(),
                        "Generado por IA remota (${provider!!.label}); revisa los términos del proveedor", "IA remota: ${provider!!.label}", System.currentTimeMillis()))
                } catch (e: CancellationException) { error = t0("Cancelado") } catch (e: Exception) { error = e.message } finally { progress = null }
            }
        }) { Text(t("Generar", "Generate")) }
        if (progress != null) OutlinedButton(onClick = { job?.cancel() }) { Text(t("Cancelar", "Cancel")) }
    }
    progress?.let { (p, d) -> if (p >= 0) LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().padding(16.dp)) else LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)); Text(d, Modifier.padding(horizontal = 16.dp)) }
    error?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error) }
    result?.let { f -> ResultView(f, projectId, op.es, if (f.extension == "mp3") "audio" else "overlay") }
}

private fun t0(es: String) = es
private fun modePrompt(p: String, mode: String) = when (mode) { "blend" -> "Blend the subjects naturally. $p"; "transform" -> "Transform from the first frame to the described scene. $p"; "portrait" -> "Animate the portrait with subtle natural motion. $p"; else -> p }

fun defaultModel(op: RemoteOp, p: Provider?): String = when (p) {
    Provider.GEMINI -> "veo-3.0-generate-001"
    Provider.FAL -> when (op) { RemoteOp.TEXT_TO_VIDEO -> "fal-ai/wan/v2.2-5b/text-to-video"; RemoteOp.IMAGE_TO_VIDEO -> "fal-ai/wan/v2.2-5b/image-to-video"; RemoteOp.VIDEO_TO_VIDEO -> "fal-ai/wan-vace"; RemoteOp.STYLE_SHOW -> "fal-ai/flux/dev/image-to-image"; RemoteOp.UPSCALE -> "fal-ai/video-upscaler"; RemoteOp.INPAINT_VIDEO -> "fal-ai/wan-vace"; else -> "" }
    else -> ""
}

/** Vista del resultado: reproducir, insertar en el proyecto (al volver al editor) o regenerar. */
@Composable
fun ResultView(f: File, projectId: String?, label: String, kind: String) {
    val nav = LocalNav.current
    SectionTitle(t("Resultado", "Result"))
    if (f.extension in setOf("mp4", "mov", "webm")) {
        AndroidView({ c -> VideoView(c).apply { setVideoURI(Uri.fromFile(f)); setOnPreparedListener { it.isLooping = true; start() } } }, Modifier.fillMaxWidth().aspectRatio(16f / 9f).padding(16.dp))
    } else if (f.extension in setOf("mp3", "wav", "m4a")) {
        val player = remember { MediaPlayer() }
        DisposableEffect(f) { onDispose { player.release() } }
        OutlinedButton(onClick = { runCatching { player.reset(); player.setDataSource(f.path); player.prepare(); player.start() } }, modifier = Modifier.padding(16.dp)) { Text(t("Escuchar", "Listen")) }
    }
    Text(t("Guardado en Recursos. El original no se modifica.", "Saved to Library. The original is not modified."), Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall)
    if (projectId != null) Button(onClick = { PendingInserts.add(PendingInserts.Item(projectId, f, kind, label, MediaOrigin.AI_REMOTE, "Generado por IA remota")); nav.back() }, modifier = Modifier.padding(16.dp)) { Text(t("Insertar en el proyecto", "Insert into project")) }
}

@Composable
private fun VoiceCloneTool() {
    val ctx = LocalContext.current
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val remote = remember { RemoteAi(container.app, container.secrets) { settings.proxyUrl } }
    var authorized by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf(Tr.t("Mi voz", "My voice")) }
    val samples = remember { mutableStateListOf<File>() }
    var recording by remember { mutableStateOf<android.media.MediaRecorder?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var voices by remember { mutableStateOf(remote.remoteAssets().filter { it.kind == "voice" }) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    val texts = listOf("Hola, esta es mi voz. La grabo para crear una voz personal en ZairCut.", "Hoy hace un buen día para editar videos desde el teléfono, sin prisas y con buena luz.", "Uno, dos, tres. Probando el micrófono con frases claras y naturales.")
    if (remote.available(RemoteOp.VOICE_CLONE).isEmpty()) { Hint(t("Configura ElevenLabs o tu servicio propio en Ajustes → Servicios de IA.", "Set up ElevenLabs or your own service in Settings → AI services.")); return }
    Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { Checkbox(authorized, { authorized = it }); Text(t("Confirmo que la voz es mía o que tengo autorización expresa de su titular.", "I confirm the voice is mine or I have express permission from its owner.")) }
    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Nombre del perfil", "Profile name")) })
    texts.forEachIndexed { i, tx ->
        Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text("${i + 1}. $tx")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (recording == null) TextButton(enabled = authorized, onClick = {
                        perm.launch(android.Manifest.permission.RECORD_AUDIO)
                        val f = File(ctx.filesDir, "voice_samples/sample_$i.m4a").apply { parentFile?.mkdirs() }
                        val r = android.media.MediaRecorder(ctx).apply { setAudioSource(android.media.MediaRecorder.AudioSource.MIC); setOutputFormat(android.media.MediaRecorder.OutputFormat.MPEG_4); setAudioEncoder(android.media.MediaRecorder.AudioEncoder.AAC); setAudioSamplingRate(44100); setAudioEncodingBitRate(128000); setOutputFile(f.path) }
                        runCatching { r.prepare(); r.start(); recording = r; samples.removeAll { it.name == f.name }; samples += f }.onFailure { status = it.message; r.release() }
                    }) { Text(if (samples.any { it.name == "sample_$i.m4a" }) t("Volver a grabar", "Re-record") else t("Grabar", "Record")) }
                    else TextButton(onClick = { recording?.let { runCatching { it.stop() }; it.release() }; recording = null }) { Text(t("Detener", "Stop")) }
                }
            }
        }
    }
    Hint(t("Se enviarán ${samples.size} grabaciones a ElevenLabs (o a tu servicio) para crear el perfil. Puedes borrarlo cuando quieras.", "${samples.size} recordings will be sent to ElevenLabs (or your service) to create the profile. You can delete it anytime."))
    Button(enabled = authorized && samples.size >= 2 && recording == null, onClick = {
        scope.launch {
            status = Tr.t("Enviando muestras…", "Uploading samples…")
            status = runCatching { remote.elevenCloneVoice(name, samples.toList(), "Creada con ZairCut por su titular"); voices = remote.remoteAssets().filter { it.kind == "voice" }; Tr.t("Perfil creado", "Profile created") }.getOrElse { it.message }
            samples.forEach { it.delete() }; samples.clear()
        }
    }, modifier = Modifier.padding(16.dp)) { Text(t("Crear voz", "Create voice")) }
    status?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
    SectionTitle(t("Mis voces", "My voices"))
    voices.forEach { v ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(v.description, Modifier.weight(1f))
            TextButton(onClick = { scope.launch { status = runCatching { remote.deleteRemote(v); voices = remote.remoteAssets().filter { it.kind == "voice" }; Tr.t("Voz eliminada del proveedor", "Voice deleted from provider") }.getOrElse { it.message } } }) { Text(t("Eliminar", "Delete")) }
        }
    }
}

@Composable
private fun TtsTool(projectId: String?) {
    val ctx = LocalContext.current
    val container = LocalContainer.current
    val tts = remember { TtsEngine(ctx) }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }
    var text by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Texto", "Text")) }, minLines = 3)
    Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { scope.launch { tts.speak(text, tts.voices(Tr.lang).firstOrNull(), 1f, 1f) } }) { Text(t("Escuchar", "Listen")) }
        Button(enabled = text.isNotBlank(), onClick = { scope.launch {
            val f = File(container.library.root, "voice/tts_${System.currentTimeMillis()}.wav").apply { parentFile?.mkdirs() }
            tts.synthesize(text, tts.voices(Tr.lang).firstOrNull(), 1f, 1f, f)
            container.library.add(com.zairvek.zaircut.data.LibraryItem("lib_" + System.currentTimeMillis(), "voice", text.take(40), "voice/${f.name}", "Sintetizada con el motor de voz del sistema", "Generado en el dispositivo", System.currentTimeMillis()))
            result = f
        } }) { Text(t("Generar", "Generate")) }
    }
    Hint(t("Para elegir voz, velocidad y tono usa Audio → Texto a voz dentro del editor.", "To choose voice, speed and pitch use Audio → Text to speech inside the editor."))
    result?.let { ResultView(it, projectId, Tr.t("Voz", "Voice"), "audio") }
}

/** Edit Speech: corrige la transcripción y regenera solo los tramos cambiados. */
@Composable
private fun EditSpeechTool(projectId: String?) {
    val ctx = LocalContext.current
    val container = LocalContainer.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    if (projectId == null) { Hint(t("Abre Edit Speech desde un proyecto (Editor → IA).", "Open Edit Speech from a project (Editor → AI).")); return }
    val files = remember { ProjectFiles(ctx, projectId) }
    val transcripts = remember { files.derived.listFiles { f -> f.name.startsWith("transcript_") }?.toList() ?: emptyList() }
    if (transcripts.isEmpty()) { Hint(t("Primero genera subtítulos automáticos del clip (Editor → Subtítulos o Transcribir). Se usará esa transcripción.", "First generate automatic captions for the clip (Editor → Captions or Transcribe). That transcript will be used.")); return }
    var sel by remember { mutableStateOf(transcripts.first()) }
    val tr = remember(sel) { com.zairvek.zaircut.core.model.ProjectJson.json.decodeFromString(com.zairvek.zaircut.core.speech.Transcript.serializer(), sel.readText()) }
    var text by remember(sel) { mutableStateOf(tr.text) }
    var status by remember { mutableStateOf<String?>(null) }
    ChoiceChips(transcripts.map { it to it.nameWithoutExtension.removePrefix("transcript_") }, sel, { sel = it })
    OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Texto hablado (corrígelo)", "Spoken text (fix it)")) }, minLines = 4)
    val changes = remember(text) { SpeechDiff.diff(tr.words, text) }
    Text(t("Tramos que se regenerarán: ", "Parts to regenerate: ") + changes.size, Modifier.padding(horizontal = 16.dp))
    changes.forEach { ch -> Text("• ${TimeFormat.short(ch.startUs)}–${TimeFormat.short(ch.endUs)}: \"${ch.newText}\"", Modifier.padding(horizontal = 16.dp), style = MaterialTheme.typography.bodySmall) }
    Hint(t("Se sintetiza cada tramo con la voz del sistema (local), se coloca en su lugar, se silencia el original en ese tramo y se ajusta la velocidad si no cabe. Para usar tu voz clonada, configura el proveedor y elige \"Voz clonada\" en Texto a voz.", "Each part is synthesized with the system voice (local), placed in position, the original is muted there and speed is adjusted if it doesn't fit. To use your cloned voice, set up the provider and pick \"Cloned voice\" in Text to speech."))
    Button(enabled = changes.isNotEmpty(), onClick = {
        scope.launch {
            status = Tr.t("Generando voz…", "Generating voice…")
            val tts = TtsEngine(ctx)
            try {
                for (ch in changes.filter { it.newText.isNotBlank() }) {
                    val f = File(files.derived, "speech_${System.currentTimeMillis()}.wav")
                    tts.synthesize(ch.newText, tts.voices(tr.language).firstOrNull(), 1f, 1f, f)
                    PendingInserts.add(PendingInserts.Item(projectId, f, "speech:${ch.startUs}:${ch.endUs}", ch.newText, MediaOrigin.TTS, "Voz regenerada (Edit Speech)"))
                }
                // la transcripción corregida queda guardada para próximas ediciones
                sel.writeText(com.zairvek.zaircut.core.model.ProjectJson.json.encodeToString(com.zairvek.zaircut.core.speech.Transcript.serializer(), tr.copy(words = text.split(Regex("\\s+")).filter { it.isNotBlank() }.let { ws -> ws.mapIndexed { i, w -> tr.words.getOrNull(i)?.copy(text = w) ?: TWord(w, tr.words.last().endUs, tr.words.last().endUs + 300_000) } })))
                status = Tr.t("Listo: vuelve al editor para revisar la sincronización.", "Done: go back to the editor to check sync.")
                nav.back()
            } catch (e: Exception) { status = e.message } finally { tts.shutdown() }
        }
    }, modifier = Modifier.padding(16.dp)) { Text(t("Regenerar voz", "Regenerate voice")) }
    status?.let { Text(it, Modifier.padding(horizontal = 16.dp)) }
}

/** Historia a video: divide el argumento en escenas revisables y crea un proyecto editable. */
@Composable
private fun StoryTool(projectId: String?) {
    val container = LocalContainer.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var story by remember { mutableStateOf("") }
    val scenes = remember { mutableStateListOf<String>() }
    var status by remember { mutableStateOf<String?>(null) }
    OutlinedTextField(story, { story = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Argumento", "Story")) }, minLines = 5)
    OutlinedButton(onClick = { scenes.clear(); scenes += story.split(Regex("(?<=[.!?])\\s+|\\n+")).map { it.trim() }.filter { it.length > 3 }.take(12) }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Dividir en escenas", "Split into scenes")) }
    scenes.forEachIndexed { i, s ->
        var tx by remember(i, s) { mutableStateOf(s) }
        OutlinedTextField(tx, { tx = it; scenes[i] = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), label = { Text(t("Escena ", "Scene ") + (i + 1)) })
    }
    if (scenes.isNotEmpty()) {
        Hint(t("Sin proveedor remoto se crea un guion gráfico editable: una tarjeta por escena con su texto y voz del sistema, lista para reemplazar por tus videos o por clips generados con Texto a video.", "Without a remote provider an editable storyboard is created: one card per scene with its text and system voice, ready to replace with your videos or clips generated with Text to video."))
        Button(onClick = {
            scope.launch {
                status = Tr.t("Creando proyecto…", "Creating project…")
                val p = withContext(Dispatchers.IO) { StoryBuilder.build(container, scenes.toList()) }
                nav.replace(Route.Editor(p))
            }
        }, modifier = Modifier.padding(16.dp)) { Text(t("Crear guion gráfico", "Create storyboard")) }
    }
    status?.let { Text(it, Modifier.padding(16.dp)) }
}

object StoryBuilder {
    suspend fun build(c: com.zairvek.zaircut.AppContainer, scenes: List<String>): String {
        var p = c.projects.create(Tr.t("Historia", "Story"), com.zairvek.zaircut.core.model.CanvasSettings(9, 16))
        val colors = listOf(0xFF1E2A44, 0xFF3A1E44, 0xFF1E4438, 0xFF44301E, 0xFF2B2B2B)
        val tts = TtsEngine(c.app)
        try {
            scenes.forEachIndexed { i, s ->
                val asset = MediaAsset(com.zairvek.zaircut.core.model.Ids.new("med"), MediaResolver.colorUri(colors[i % colors.size]), MediaKind.IMAGE, "Escena ${i + 1}", 0, 64, 64, mimeType = "image/png", origin = MediaOrigin.GENERATED_LOCAL)
                val dur = (1_500_000L + s.length * 70_000L).coerceAtMost(8_000_000)
                val (p1, ids) = com.zairvek.zaircut.core.edit.TimelineOps.insertIntoMain(p, listOf(asset), null, dur)
                val clip = p1.findClip(ids.first())!!.second
                p = com.zairvek.zaircut.core.edit.TimelineOps.updateClip(p1, clip.id) { it.copy(label = "Escena ${i + 1}", transitionIn = if (i > 0) com.zairvek.zaircut.core.model.TransitionSpec("dissolve", 400_000) else null) }
                p = com.zairvek.zaircut.core.edit.TimelineOps.addText(p, s, clip.startUs, clip.durationUs, com.zairvek.zaircut.core.template.TextTemplates.byId("quote")!!.style, 0.5f).first
                runCatching {
                    val f = File(c.projects.files(p.id).derived, "story_$i.wav")
                    tts.synthesize(s, tts.voices(Tr.lang).firstOrNull(), 1f, 1f, f)
                    val a = c.importer.importFile(f, MediaOrigin.TTS, c.projects.files(p.id))
                    p = com.zairvek.zaircut.core.edit.TimelineOps.addAudio(p, a, clip.startUs, com.zairvek.zaircut.core.model.AudioRole.VOICE).first
                }
            }
        } finally { tts.shutdown() }
        c.projects.save(p)
        return p.id
    }
}

/** Video publicitario: plantillas de anuncio con la imagen del producto (local). */
@Composable
private fun ProductAdTool() {
    val container = LocalContainer.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var tpl by remember { mutableStateOf("ad_product") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(5)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val id = withContext(Dispatchers.IO) {
                val assets = uris.map { container.importer.import(it) }
                val t = ProjectTemplates.byId(tpl)!!
                val p = ProjectTemplates.apply(t, assets, Tr.t("Anuncio", "Ad"))
                container.projects.save(p); p.id
            }
            nav.replace(Route.Editor(id))
        }
    }
    ChoiceChips(ProjectTemplates.builtIn.filter { it.category == "ads" }.map { it.id to it.nameEs }, tpl, { tpl = it })
    Hint(t("Elige 1 a 5 imágenes del producto. Se crea un proyecto editable con textos de marketing que puedes cambiar. Para animar la foto con IA, usa después Imagen a video.", "Pick 1 to 5 product images. An editable project with marketing texts is created. To animate the photo with AI, use Image to video afterwards."))
    Button(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.padding(16.dp)) { Text(t("Elegir imágenes y crear", "Pick images and create")) }
}

/** AI Auto Cut / Reel Maker con storyboard revisable. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoCutScreen() {
    val nav = LocalNav.current
    val container = LocalContainer.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val assets = remember { mutableStateListOf<MediaAsset>() }
    var aspect by remember { mutableStateOf("9:16") }
    var mood by remember { mutableStateOf(AutoCut.Mood.VLOG) }
    var focus by remember { mutableStateOf(AutoCut.Focus.BALANCED) }
    var target by remember { mutableFloatStateOf(30f) }
    var music by remember { mutableStateOf(true) }
    var transitions by remember { mutableStateOf(true) }
    var narration by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf<String?>(null) }
    var board by remember { mutableStateOf<AutoCut.Storyboard?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        scope.launch { withContext(Dispatchers.IO) { uris.mapNotNull { runCatching { container.importer.import(it) }.getOrNull() } }.let { assets += it } }
    }
    Scaffold(topBar = { TopAppBar(title = { Text("AI Auto Cut") }, navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { pad ->
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState())) {
            Hint(t("Analiza tus clips en el teléfono (nitidez, movimiento, rostros, audio y cambios de plano), elige los mejores momentos y los monta al ritmo de una música propia. Revisas el storyboard antes de crear el proyecto.", "Analyzes your clips on the phone (sharpness, motion, faces, audio and shot changes), picks the best moments and cuts them to the beat of an original track. You review the storyboard before creating the project."))
            Button(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, modifier = Modifier.padding(16.dp)) { Text(t("Elegir clips (${assets.size})", "Pick clips (${assets.size})")) }
            SectionTitle(t("Formato", "Format")); ChoiceChips(listOf("9:16", "16:9", "1:1", "4:5").map { it to it }, aspect, { aspect = it })
            SectionTitle(t("Ambiente", "Mood")); ChoiceChips(AutoCut.Mood.entries.map { it to it.name.lowercase().replaceFirstChar { c -> c.uppercase() } }, mood, { mood = it })
            SectionTitle(t("Foco", "Focus")); ChoiceChips(listOf(AutoCut.Focus.BALANCED to t("Equilibrado", "Balanced"), AutoCut.Focus.PEOPLE to t("Personas", "People"), AutoCut.Focus.ACTION to t("Acción", "Action"), AutoCut.Focus.SCENERY to t("Paisaje", "Scenery"), AutoCut.Focus.SPEECH to t("Habla", "Speech")), focus, { focus = it })
            LiveSlider(t("Duración objetivo", "Target length"), target, 8f..120f, 30f, format = { "%.0f s".format(it) }, onLive = { target = it }) { target = it }
            ToggleRow(t("Música (generada en el dispositivo)", "Music (generated on-device)"), music, { music = it })
            ToggleRow(t("Transiciones", "Transitions"), transitions, { transitions = it })
            OutlinedTextField(narration, { narration = it }, Modifier.fillMaxWidth().padding(16.dp), label = { Text(t("Narración (opcional, voz del sistema)", "Narration (optional, system voice)")) })
            Hint(t("Los subtítulos se pueden generar después en el editor (Subtítulos).", "Captions can be generated afterwards in the editor (Captions)."))
            Button(enabled = assets.isNotEmpty() && progress == null, onClick = {
                job = scope.launch {
                    try {
                        val musicGen = if (music) withContext(Dispatchers.Default) { progress = Tr.t("Generando música", "Generating music"); MusicGenerator.generate(MusicGenerator.Request(MusicGenerator.Mood.valueOf(mood.musicMood), target + 2f, seed = System.currentTimeMillis() % 1000)) } else null
                        val ai = LocalAi(ctx, MediaResolver(ctx, ProjectFiles(ctx, "autocut_tmp")))
                        val analyses = assets.mapIndexed { i, a -> progress = Tr.t("Analizando ${i + 1}/${assets.size}", "Analyzing ${i + 1}/${assets.size}"); withContext(Dispatchers.Default) { ai.analyzeForAutoCut(a) { _, _ -> } } }
                        val (w, h) = com.zairvek.zaircut.ui.home.parseAspect(aspect)
                        board = AutoCut.plan(analyses, AutoCut.Options((target * 1e6).toLong(), w, h, mood, focus, musicGen?.beatTimesUs ?: emptyList(), transitions))
                        boardMusic = musicGen
                    } catch (e: CancellationException) { } catch (e: Exception) { progress = e.message; return@launch }
                    progress = null
                }
            }, modifier = Modifier.padding(16.dp)) { Text(t("Analizar y proponer", "Analyze and propose")) }
            progress?.let { Text(it, Modifier.padding(horizontal = 16.dp)); LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)); OutlinedButton(onClick = { job?.cancel(); progress = null }, modifier = Modifier.padding(horizontal = 16.dp)) { Text(t("Cancelar", "Cancel")) } }
            board?.let { b ->
                SectionTitle(t("Storyboard (${b.shots.size} tomas, ${TimeFormat.short(b.durationUs)})", "Storyboard (${b.shots.size} shots, ${TimeFormat.short(b.durationUs)})"))
                b.shots.forEachIndexed { i, s ->
                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${i + 1}. ${s.asset.displayName}", maxLines = 1)
                            Text("${TimeFormat.short(s.sourceInUs)}–${TimeFormat.short(s.sourceOutUs)} · ${s.reason}" + (s.transition?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton(onClick = { board = b.copy(shots = b.shots.filterIndexed { k, _ -> k != i }) }) { Text(t("Quitar", "Remove")) }
                        if (i > 0) TextButton(onClick = { board = b.copy(shots = b.shots.toMutableList().also { l -> val x = l.removeAt(i); l.add(i - 1, x) }) }) { Text("↑") }
                    }
                }
                Button(onClick = {
                    scope.launch {
                        progress = Tr.t("Creando proyecto", "Creating project")
                        val id = withContext(Dispatchers.IO) {
                            val musicAsset = boardMusic?.let { mg ->
                                val item = container.library.saveAudio("music", mg.title, mg.pcm, "Generado en el dispositivo por ZairCut", "Propia: uso libre, también comercial")
                                container.importer.importFile(container.library.file(item), MediaOrigin.LIBRARY).copy(license = item.license)
                            }
                            var p = AutoCut.toProject(b, "Auto Cut", musicAsset)
                            if (narration.isNotBlank()) runCatching {
                                val tts = TtsEngine(ctx)
                                val f = File(container.projects.files(p.id).derived, "narration.wav")
                                tts.synthesize(narration, tts.voices(Tr.lang).firstOrNull(), 1f, 1f, f); tts.shutdown()
                                p = com.zairvek.zaircut.core.edit.TimelineOps.addAudio(p, container.importer.importFile(f, MediaOrigin.TTS, container.projects.files(p.id)), 500_000, com.zairvek.zaircut.core.model.AudioRole.VOICE).first
                                p = p.copy(ducking = p.ducking.copy(enabled = true))
                            }
                            container.projects.save(p); p.id
                        }
                        progress = null
                        nav.replace(Route.Editor(id))
                    }
                }, modifier = Modifier.fillMaxWidth().padding(16.dp).height(56.dp)) { Text(t("Crear proyecto editable", "Create editable project")) }
            }
            Spacer(Modifier.height(40.dp))
        }
    }
}

private var boardMusic: MusicGenerator.Result? = null
