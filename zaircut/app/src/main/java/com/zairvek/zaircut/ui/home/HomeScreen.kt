package com.zairvek.zaircut.ui.home

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ViewQuilt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.MediaKind
import com.zairvek.zaircut.core.pack.ProjectPackage
import com.zairvek.zaircut.core.time.TimeFormat
import com.zairvek.zaircut.data.ProjectSort
import com.zairvek.zaircut.data.ProjectSummary
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.LocalSettings
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.ai.AiHubTab
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.ConfirmDialog
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.Pill
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.library.LibraryTab
import com.zairvek.zaircut.ui.settings.SettingsTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

val Aspects = listOf("9:16", "16:9", "1:1", "4:5", "4:3", "3:4", "21:9")

fun parseAspect(s: String): Pair<Int, Int> = s.split(":").let { (it[0].toIntOrNull() ?: 9) to (it.getOrNull(1)?.toIntOrNull() ?: 16) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(initialTab: Int) {
    var tab by rememberSaveable { mutableStateOf(initialTab) }
    val nav = LocalNav.current
    val container = LocalContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    val incoming by nav.incoming.collectAsState()
    val incomingPkg by nav.incomingPackage.collectAsState()

    // medios compartidos desde otra app: crear proyecto con ellos
    LaunchedEffect(incoming) {
        val uris = incoming ?: return@LaunchedEffect
        nav.incoming.value = null
        val id = createProjectWithMedia(container, uris, Tr.t("Proyecto compartido", "Shared project"), "9:16") { snack.showSnackbar(it) }
        if (id != null) nav.go(Route.Editor(id))
    }
    LaunchedEffect(incomingPkg) {
        val uri = incomingPkg ?: return@LaunchedEffect
        nav.incomingPackage.value = null
        val r = runCatching { importPackage(context, container, uri) }
        r.onSuccess { nav.go(Route.Editor(it)) }.onFailure { snack.showSnackbar(Tr.t("No se pudo importar el paquete: ", "Could not import package: ") + it.message) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = {
            NavigationBar {
                val items = listOf(
                    Triple(Icons.Filled.Home, t("Inicio", "Home"), 0),
                    Triple(Icons.Filled.ViewQuilt, t("Plantillas", "Templates"), 1),
                    Triple(Icons.AutoMirrored.Filled.LibraryBooks, t("Recursos", "Library"), 2),
                    Triple(Icons.Filled.AutoAwesome, t("IA", "AI"), 3),
                    Triple(Icons.Filled.Settings, t("Ajustes", "Settings"), 4),
                )
                items.forEach { (icon, label, i) -> NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icon, null) }, label = { Text(label) }) }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (tab) {
                0 -> ProjectsTab(snack)
                1 -> TemplatesTab()
                2 -> LibraryTab()
                3 -> AiHubTab()
                else -> SettingsTab()
            }
        }
    }
}

suspend fun createProjectWithMedia(container: com.zairvek.zaircut.AppContainer, uris: List<Uri>, name: String, aspect: String, onError: suspend (String) -> Unit): String? {
    val (aw, ah) = parseAspect(aspect)
    val p0 = container.projects.create(name, CanvasSettings(aw, ah))
    val errors = ArrayList<String>()
    val assets = withContext(Dispatchers.IO) {
        uris.mapNotNull { u -> runCatching { container.importer.import(u) }.onFailure { errors += (it.message ?: "?") }.getOrNull() }
    }
    var p = p0
    if (assets.isNotEmpty()) {
        p = TimelineOps.insertIntoMain(p, assets.filter { it.kind != MediaKind.AUDIO }).first
        for (a in assets.filter { it.kind == MediaKind.AUDIO }) p = TimelineOps.addAudio(p, a, 0).first
        // ajustar el formato al primer video si el usuario no eligió uno distinto
        container.projects.save(p)
    }
    if (errors.isNotEmpty()) onError(Tr.t("Algunos archivos no se pudieron importar: ", "Some files could not be imported: ") + errors.take(3).joinToString("; "))
    return p.id
}

suspend fun importPackage(context: android.content.Context, container: com.zairvek.zaircut.AppContainer, uri: Uri): String = withContext(Dispatchers.IO) {
    val newId = com.zairvek.zaircut.core.model.Ids.new("prj")
    val dir = container.projects.files(newId).dir
    val imp = context.contentResolver.openInputStream(uri)?.use { ProjectPackage.read(it, dir, newId) } ?: throw IllegalStateException("No se pudo abrir")
    // rutas de recursos copiados relativas a la carpeta del proyecto
    val fixed = imp.project.copy(name = imp.project.name + Tr.t(" (importado)", " (imported)"), modifiedAtMs = System.currentTimeMillis())
    container.projects.save(fixed)
    newId
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProjectsTab(snack: SnackbarHostState) {
    val container = LocalContainer.current
    val nav = LocalNav.current
    val settings = LocalSettings.current
    val scope = rememberCoroutineScope()
    val list by container.projects.projects.collectAsState()
    var sort by rememberSaveable { mutableStateOf(ProjectSort.MODIFIED) }
    var showNew by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var aspect by remember { mutableStateOf(settings.defaultAspect) }
    var renaming by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleting by remember { mutableStateOf<ProjectSummary?>(null) }
    var recovering by remember { mutableStateOf<ProjectSummary?>(null) }
    var pendingName by remember { mutableStateOf("") }
    val context = LocalContext.current

    LaunchedEffect(sort) { container.projects.refresh(sort) }

    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val id = createProjectWithMedia(container, uris, pendingName, aspect) { snack.showSnackbar(it) }
            if (id != null) nav.go(Route.Editor(id))
        }
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val id = createProjectWithMedia(container, uris, pendingName, aspect) { snack.showSnackbar(it) }
            if (id != null) nav.go(Route.Editor(id))
        }
    }
    val pickPackage = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            runCatching { importPackage(context, container, uri) }.onSuccess { container.projects.refresh(sort); nav.go(Route.Editor(it)) }
                .onFailure { snack.showSnackbar(Tr.t("No se pudo importar: ", "Import failed: ") + it.message) }
        }
    }
    var exportingPkg by remember { mutableStateOf<ProjectSummary?>(null) }
    val savePackage = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val s = exportingPkg ?: return@rememberLauncherForActivityResult
        if (uri != null) scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { BackupOps.writePackage(context, container, s.id, uri, includeMedia = true) } }
            snack.showSnackbar(r.fold({ m -> Tr.t("Paquete guardado", "Package saved") + if (m.missing.isNotEmpty()) Tr.t(" (faltan ${m.missing.size} archivos)", " (${m.missing.size} files missing)") else "" }, { Tr.t("Error: ", "Error: ") + it.message }))
        }
    }

    val drafts = list.filter { it.isDraft }
    val recents = list.filter { !it.isDraft }

    LazyVerticalGrid(GridCells.Adaptive(300.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Text("ZairCut", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
                Button(onClick = { newName = Tr.t("Proyecto ", "Project ") + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date()); showNew = true }, modifier = Modifier.fillMaxWidth().height(64.dp), shape = RoundedCornerShape(16.dp)) {
                    Icon(Icons.Filled.Add, null); Spacer(Modifier.width(8.dp)); Text(t("Nuevo proyecto", "New project"), style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { nav.go(Route.Camera(null)) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.CameraAlt, null); Spacer(Modifier.width(6.dp)); Text(t("Cámara", "Camera")) }
                    OutlinedButton(onClick = { nav.go(Route.AutoCut) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.AutoAwesome, null); Spacer(Modifier.width(6.dp)); Text(t("Auto Cut", "Auto Cut")) }
                    OutlinedButton(onClick = { pickPackage.launch(arrayOf("application/zip", "application/octet-stream")) }, modifier = Modifier.weight(1f)) { Icon(Icons.Filled.Restore, null); Spacer(Modifier.width(6.dp)); Text(t("Abrir paquete", "Open package"), maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Proyectos recientes", "Recent projects"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    var sortMenu by remember { mutableStateOf(false) }
                    Box {
                        TextButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.Sort, null); Spacer(Modifier.width(4.dp)); Text(when (sort) { ProjectSort.MODIFIED -> t("Modificados", "Modified"); ProjectSort.NAME -> t("Nombre", "Name"); ProjectSort.CREATED -> t("Creados", "Created"); ProjectSort.DURATION -> t("Duración", "Duration") }) }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            ProjectSort.entries.forEach { s -> DropdownMenuItem(text = { Text(when (s) { ProjectSort.MODIFIED -> t("Última modificación", "Last modified"); ProjectSort.NAME -> t("Nombre", "Name"); ProjectSort.CREATED -> t("Fecha de creación", "Created"); ProjectSort.DURATION -> t("Duración", "Duration") }) }, onClick = { sort = s; sortMenu = false }) }
                        }
                    }
                }
                if (list.isEmpty()) Hint(t("Aún no hay proyectos. Crea uno nuevo, usa una plantilla o graba con la cámara.", "No projects yet. Create one, use a template or record with the camera."))
            }
        }
        items(recents, key = { it.id }) { s ->
            ProjectCard(s, onOpen = { if (s.hasRecovery && container.projects.hasNewerAutosave(s.id)) recovering = s else nav.go(Route.Editor(s.id)) },
                onRename = { renaming = s }, onDuplicate = { scope.launch { withContext(Dispatchers.IO) { container.projects.duplicate(s.id, s.name + Tr.t(" (copia)", " (copy)")) }; container.projects.refresh(sort) } },
                onDelete = { deleting = s }, onPackage = { exportingPkg = s; savePackage.launch(ProjectPackage.safeName(s.name) + "." + ProjectPackage.EXTENSION) })
        }
        if (drafts.isNotEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text(t("Borradores (sin contenido)", "Drafts (empty)"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
            items(drafts, key = { it.id }) { s -> ProjectCard(s, { nav.go(Route.Editor(s.id)) }, { renaming = s }, {}, { deleting = s }, {}) }
        }
    }

    if (showNew) AlertDialog(
        onDismissRequest = { showNew = false },
        title = { Text(t("Nuevo proyecto", "New project")) },
        text = {
            Column {
                OutlinedTextField(newName, { newName = it }, label = { Text(t("Nombre", "Name")) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(12.dp))
                Text(t("Formato", "Aspect ratio"), style = MaterialTheme.typography.labelLarge)
                ChoiceChips(Aspects.map { it to it }, aspect, { aspect = it })
                Hint(t("9:16 para Reels, Shorts e historias; 16:9 para YouTube; 1:1 y 4:5 para publicaciones.", "9:16 for Reels, Shorts and stories; 16:9 for YouTube; 1:1 and 4:5 for posts."))
            }
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                TextButton(onClick = { showNew = false; pendingName = newName; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) { Text(t("Elegir de la galería", "Pick from gallery")) }
                TextButton(onClick = { showNew = false; pendingName = newName; pickFiles.launch(arrayOf("video/*", "image/*", "audio/*")) }) { Text(t("Archivos, carpetas o nube", "Files, folders or cloud")) }
                TextButton(onClick = {
                    showNew = false
                    scope.launch { val (w, h) = parseAspect(aspect); val p = container.projects.create(newName, CanvasSettings(w, h)); nav.go(Route.Editor(p.id)) }
                }) { Text(t("Proyecto vacío", "Empty project")) }
            }
        },
        dismissButton = { TextButton(onClick = { showNew = false }) { Text(t("Cancelar", "Cancel")) } },
    )

    renaming?.let { s ->
        var name by remember(s.id) { mutableStateOf(s.name) }
        AlertDialog(onDismissRequest = { renaming = null }, title = { Text(t("Renombrar", "Rename")) },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = { TextButton(onClick = { scope.launch { withContext(Dispatchers.IO) { container.projects.rename(s.id, name) }; container.projects.refresh(sort) }; renaming = null }) { Text(t("Guardar", "Save")) } },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text(t("Cancelar", "Cancel")) } })
    }
    deleting?.let { s ->
        ConfirmDialog(t("Eliminar proyecto", "Delete project"), t("Se eliminará \"${s.name}\" y sus archivos generados. Tus videos y fotos originales no se borran.", "\"${s.name}\" and its generated files will be deleted. Your original videos and photos are kept."),
            t("Eliminar", "Delete"), { scope.launch { withContext(Dispatchers.IO) { container.projects.delete(s.id) }; container.projects.refresh(sort) } }, { deleting = null })
    }
    recovering?.let { s ->
        AlertDialog(onDismissRequest = { recovering = null }, title = { Text(t("Recuperar cambios", "Recover changes")) },
            text = { Text(t("Este proyecto se cerró sin guardar. Hay un autoguardado más reciente. ¿Quieres recuperarlo?", "This project was closed without saving. A newer autosave exists. Recover it?")) },
            confirmButton = { TextButton(onClick = { recovering = null; nav.go(Route.Editor(s.id, preferAutosave = true)) }) { Text(t("Recuperar", "Recover")) } },
            dismissButton = { TextButton(onClick = { recovering = null; nav.go(Route.Editor(s.id, preferAutosave = false)) }) { Text(t("Abrir último guardado", "Open last save")) } })
    }
}

@Composable
fun ProjectCard(s: ProjectSummary, onOpen: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit, onPackage: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val thumb = remember(s.thumb?.lastModified()) { s.thumb?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() } }
    Card(Modifier.fillMaxWidth().clickable(onClick = onOpen), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Filled.Movie, null)
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(s.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(s.modifiedAtMs)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Pill(TimeFormat.short(s.durationUs)); Pill(s.aspect)
                    if (s.hasRecovery) Pill(t("Recuperable", "Recoverable"), MaterialTheme.colorScheme.primary.copy(alpha = 0.3f))
                }
            }
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, t("Opciones", "Options")) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(t("Renombrar", "Rename")) }, leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(t("Duplicar", "Duplicate")) }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text(t("Guardar paquete con medios", "Save package with media")) }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menu = false; onPackage() })
                    DropdownMenuItem(text = { Text(t("Eliminar", "Delete")) }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; onDelete() })
                }
            }
        }
    }
}
