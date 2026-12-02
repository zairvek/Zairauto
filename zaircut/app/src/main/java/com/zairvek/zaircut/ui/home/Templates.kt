package com.zairvek.zaircut.ui.home

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.AppContainer
import com.zairvek.zaircut.core.model.Project
import com.zairvek.zaircut.core.pack.ProjectPackage
import com.zairvek.zaircut.core.template.ProjectTemplates
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.engine.MediaResolver
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.LocalLang
import com.zairvek.zaircut.ui.common.Pill
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** Copia de seguridad: paquete .zcpkg con el proyecto y sus medios. */
object BackupOps {
    fun writePackage(context: Context, c: AppContainer, projectId: String, uri: Uri, includeMedia: Boolean): ProjectPackage.Manifest {
        val f = c.projects.files(projectId)
        val p = c.projects.open(projectId).project.also { c.projects.close(projectId) }
        val resolver = MediaResolver(context, f)
        val extras = f.derived.listFiles { x -> x.extension in setOf("json", "cube", "zcms") }?.associate { it.name to { it.inputStream() as java.io.InputStream? } } ?: emptyMap()
        return context.contentResolver.openOutputStream(uri)?.use { out ->
            ProjectPackage.write(out, p, com.zairvek.zaircut.BuildConfig.VERSION_NAME, includeMedia, { a -> runCatching { context.contentResolver.openInputStream(resolver.uriFor(a)) }.getOrNull() }, extras)
        } ?: error("No se pudo escribir")
    }

    fun writePackageToFile(context: Context, c: AppContainer, projectId: String, file: File): ProjectPackage.Manifest {
        val f = c.projects.files(projectId)
        val p = c.projects.open(projectId).project.also { c.projects.close(projectId) }
        val resolver = MediaResolver(context, f)
        return file.outputStream().use { out -> ProjectPackage.write(out, p, com.zairvek.zaircut.BuildConfig.VERSION_NAME, true, { a -> runCatching { context.contentResolver.openInputStream(resolver.uriFor(a)) }.getOrNull() }) }
    }
}

@Composable
fun TemplatesTab() {
    val nav = LocalNav.current
    val container = LocalContainer.current
    val lang = LocalLang.current
    var cat by rememberSaveable { mutableStateOf("all") }
    val user = remember { container.library.templates() }
    val all = ProjectTemplates.builtIn + user
    LazyVerticalGrid(GridCells.Adaptive(170.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text(t("Plantillas", "Templates"), style = MaterialTheme.typography.titleLarge)
                Hint(t("Elige una plantilla, selecciona tus fotos y videos y ZairCut monta un proyecto editable (Instant Mode).", "Pick a template, select your photos and videos and ZairCut builds an editable project (Instant Mode)."))
                ChoiceChips(listOf("all" to t("Todas", "All")) + ProjectTemplates.categories.map { (id, n) -> id to (if (lang == "en") n.second else n.first) } + listOf("mine" to t("Mis plantillas", "My templates")), cat, { cat = it })
                Button(onClick = { nav.go(Route.AutoCut) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(t("Crear automáticamente con AI Auto Cut", "Create automatically with AI Auto Cut")) }
            }
        }
        val list = when (cat) { "all" -> all; "mine" -> user; else -> all.filter { it.category == cat } }
        if (cat == "mine" && user.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) { Hint(t("Guarda un proyecto como plantilla desde el editor (Guardar plantilla).", "Save a project as a template from the editor (Save template).")) }
        items(list, key = { it.id }) { tp ->
            Card(Modifier.fillMaxWidth().clickable { nav.go(Route.TemplateApply(tp.id)) }, shape = RoundedCornerShape(16.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text(if (lang == "en") tp.nameEn else tp.nameEs, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { Pill("${tp.aspectW}:${tp.aspectH}"); Pill("${tp.slots.size} " + t("tomas", "shots")) }
                    Spacer(Modifier.height(6.dp))
                    Text(TimeFormat.short(tp.slots.sumOf { it.durationUs }) + (tp.descriptionEs.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (tp.userCreated) TextButton(onClick = { container.library.deleteTemplate(tp.id) }) { Text(t("Eliminar", "Delete")) }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplateApplyScreen(templateId: String) {
    val nav = LocalNav.current
    val container = LocalContainer.current
    val lang = LocalLang.current
    val scope = rememberCoroutineScope()
    val tp = ProjectTemplates.byId(templateId, container.library.templates())
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isEmpty() || tp == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    val assets = uris.map { container.importer.import(it) }
                    var p: Project = ProjectTemplates.apply(tp, assets, (if (lang == "en") tp.nameEn else tp.nameEs))
                    // música propia generada según el ambiente de la plantilla
                    val dur = p.durationUs / 1e6f
                    val gen = com.zairvek.zaircut.core.synth.MusicGenerator.generate(com.zairvek.zaircut.core.synth.MusicGenerator.Request(ProjectTemplates.moodFor(tp), dur + 1f, tp.bpm, System.currentTimeMillis() % 1000))
                    val item = container.library.saveAudio("music", gen.title, gen.pcm, "Generado en el dispositivo por ZairCut", "Propia: uso libre, también comercial")
                    val ma = container.importer.importFile(container.library.file(item), com.zairvek.zaircut.core.model.MediaOrigin.LIBRARY).copy(license = item.license)
                    p = com.zairvek.zaircut.core.edit.TimelineOps.addAudio(p, ma, 0).first
                    p = com.zairvek.zaircut.core.edit.TimelineOps.updateClip(p, p.tracks.last { it.type.name == "AUDIO" }.clips.first().id) { it.copy(audio = it.audio.copy(fadeOutUs = 1_000_000)) }
                    container.projects.save(p)
                    p.id
                }
            }
            busy = false
            r.onSuccess { nav.replace(Route.Editor(it)) }.onFailure { error = it.message }
        }
    }
    Scaffold(topBar = { TopAppBar(title = { Text(tp?.let { if (lang == "en") it.nameEn else it.nameEs } ?: "") }, navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp)) {
            if (tp == null) { Text(t("Plantilla no encontrada", "Template not found")); return@Column }
            Text(t("Formato ", "Format ") + "${tp.aspectW}:${tp.aspectH} · ${tp.slots.size} " + t("tomas", "shots") + " · " + TimeFormat.short(tp.slots.sumOf { it.durationUs }))
            Spacer(Modifier.height(8.dp))
            tp.slots.forEachIndexed { i, s -> Text("${i + 1}. ${TimeFormat.short(s.durationUs)}" + (s.transition?.let { " · $it" } ?: "") + (s.text?.let { " · \"$it\"" } ?: ""), style = MaterialTheme.typography.bodySmall) }
            Hint(t("Elige al menos ${tp.slots.size} medios para llenar todas las tomas (si eliges menos, se repiten). Se genera una música propia en el dispositivo; puedes cambiarla después.", "Pick at least ${tp.slots.size} items to fill all shots (fewer will repeat). An original track is generated on-device; you can change it later."))
            Spacer(Modifier.height(12.dp))
            if (busy) CircularProgressIndicator() else Button(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }, modifier = Modifier.fillMaxWidth().height(56.dp)) { Text(t("Elegir medios y crear", "Pick media and create")) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
    }
}
