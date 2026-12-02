package com.zairvek.zaircut.ui.home

import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.filled.Tune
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
        val id = createProjectWithMedia(container, uris, Tr.t("Proyecto compartido", "Shared project"), null) { snack.showSnackbar(it) }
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
                    Triple(Icons.Filled.AutoAwesome, t("IA", "AI"), 3),
                    Triple(Icons.AutoMirrored.Filled.LibraryBooks, t("Recursos", "Library"), 2),
                )
                items.forEach { (icon, label, i) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icon, null) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f), selectedIconColor = MaterialTheme.colorScheme.primary, selectedTextColor = MaterialTheme.colorScheme.primary))
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            androidx.activity.compose.BackHandler(enabled = tab != 0) { tab = 0 }
            when (tab) {
                0 -> ProjectsTab(snack, onSettings = { tab = 4 }, onTemplates = { tab = 1 })
                1 -> TemplatesTab()
                2 -> LibraryTab()
                3 -> AiHubTab()
                else -> SettingsTab()
            }
        }
    }
}

/**
 * Crea un proyecto con los medios elegidos. Si [aspect] es null, el formato sale del primer video o
 * foto (vertical → 9:16, horizontal → 16:9, cuadrado → 1:1). [progress] recibe (hechos, total).
 */
suspend fun createProjectWithMedia(container: com.zairvek.zaircut.AppContainer, uris: List<Uri>, name: String, aspect: String?, progress: (Int, Int) -> Unit = { _, _ -> }, onError: suspend (String) -> Unit): String? {
    val errors = ArrayList<String>()
    val assets = withContext(Dispatchers.IO) {
        uris.mapIndexedNotNull { i, u ->
            progress(i, uris.size)
            runCatching { container.importer.import(u) }
                .onFailure { errors += (it.message ?: "?"); com.zairvek.zaircut.data.DiagLog.error("IMPORTAR", "No se pudo importar $u", it) }
                .getOrNull()
        }.also { progress(uris.size, uris.size) }
    }
    if (assets.isEmpty()) { onError(Tr.t("No se pudo importar ningún archivo: ", "No file could be imported: ") + errors.take(2).joinToString("; ")); return null }
    val visual = assets.firstOrNull { it.kind != MediaKind.AUDIO }
    val chosen = aspect ?: when {
        visual == null -> "9:16"
        visual.displayWidth > visual.displayHeight * 1.05f -> "16:9"
        visual.displayHeight > visual.displayWidth * 1.05f -> "9:16"
        else -> "1:1"
    }
    val (aw, ah) = parseAspect(chosen)
    val id = withContext(Dispatchers.IO) {
        var p = container.projects.create(name, CanvasSettings(aw, ah))
        p = TimelineOps.insertIntoMain(p, assets.filter { it.kind != MediaKind.AUDIO }).first
        for (a in assets.filter { it.kind == MediaKind.AUDIO }) p = TimelineOps.addAudio(p, a, 0).first
        container.projects.save(p)
        p.id
    }
    if (errors.isNotEmpty()) onError(Tr.t("Algunos archivos no se pudieron importar: ", "Some files could not be imported: ") + errors.take(3).joinToString("; "))
    return id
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
private fun ProjectsTab(snack: SnackbarHostState, onSettings: () -> Unit, onTemplates: () -> Unit) {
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

    // importación en curso: (hechos, total)
    var importing by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var autoAspect by remember { mutableStateOf(true) }
    fun create(uris: List<Uri>) = scope.launch {
        importing = 0 to uris.size
        val name = pendingName.ifBlank { Tr.t("Proyecto ", "Project ") + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date()) }
        val id = createProjectWithMedia(container, uris, name, if (autoAspect) null else aspect, progress = { d, n -> importing = d to n }) { snack.showSnackbar(it) }
        importing = null
        if (id != null) { container.projects.refresh(sort); nav.go(Route.Editor(id)) }
    }
    val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(50)) { uris -> if (uris.isNotEmpty()) create(uris) }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris -> if (uris.isNotEmpty()) create(uris) }
    /** Crear: abre directamente la galería; el formato se elige solo a partir del primer video o foto. */
    fun quickCreate() { pendingName = ""; autoAspect = true; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }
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

    Box(Modifier.fillMaxSize()) {
    LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("ZairCut", style = MaterialTheme.typography.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold,
                        brush = androidx.compose.ui.graphics.Brush.linearGradient(listOf(com.zairvek.zaircut.ui.theme.Accent, com.zairvek.zaircut.ui.theme.Accent2))), modifier = Modifier.weight(1f))
                    IconButton(onClick = onSettings) { Icon(Icons.Filled.Settings, t("Ajustes", "Settings")) }
                }
                Spacer(Modifier.height(12.dp))
                // tarjeta principal: crear proyecto desde la galería
                Box(Modifier.fillMaxWidth().height(128.dp).clip(RoundedCornerShape(24.dp))
                    .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(com.zairvek.zaircut.ui.theme.Accent, com.zairvek.zaircut.ui.theme.AccentDeep)))
                    .clickable { quickCreate() }.padding(20.dp)) {
                    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(56.dp).clip(androidx.compose.foundation.shape.CircleShape).background(Color.White), contentAlignment = Alignment.Center) {
                            Icon(Icons.Filled.Add, null, tint = com.zairvek.zaircut.ui.theme.AccentDeep, modifier = Modifier.size(34.dp))
                        }
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(t("Nuevo proyecto", "New project"), style = MaterialTheme.typography.titleLarge, color = Color.White, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            Text(t("Elige videos y fotos de tu galería", "Pick videos and photos from your gallery"), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickAction(Icons.Filled.CameraAlt, t("Cámara", "Camera"), Modifier.weight(1f)) { nav.go(Route.Camera(null)) }
                    QuickAction(Icons.Filled.AutoAwesome, "Auto Cut", Modifier.weight(1f)) { nav.go(Route.AutoCut) }
                    QuickAction(Icons.Filled.ViewQuilt, t("Plantillas", "Templates"), Modifier.weight(1f)) { onTemplates() }
                    QuickAction(Icons.Filled.Tune, t("Más opciones", "More options"), Modifier.weight(1f)) {
                        newName = Tr.t("Proyecto ", "Project ") + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date()); showNew = true
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 22.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(t("Tus proyectos", "Your projects"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    var sortMenu by remember { mutableStateOf(false) }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.Filled.Sort, t("Ordenar", "Sort")) }
                        DropdownMenu(sortMenu, { sortMenu = false }) {
                            ProjectSort.entries.forEach { srt -> DropdownMenuItem(text = { Text(when (srt) { ProjectSort.MODIFIED -> t("Última modificación", "Last modified"); ProjectSort.NAME -> t("Nombre", "Name"); ProjectSort.CREATED -> t("Fecha de creación", "Created"); else -> t("Duración", "Duration") }) }, onClick = { sort = srt; sortMenu = false }) }
                            DropdownMenuItem(text = { Text(t("Abrir paquete .zcpkg", "Open .zcpkg package")) }, leadingIcon = { Icon(Icons.Filled.Restore, null) }, onClick = { sortMenu = false; pickPackage.launch(arrayOf("application/zip", "application/octet-stream")) })
                        }
                    }
                }
                if (list.isEmpty()) Text(t("Aquí aparecerán tus proyectos. Toca «Nuevo proyecto» para empezar.", "Your projects will appear here. Tap “New project” to start."),
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp))
            }
        }
        items(recents + drafts, key = { it.id }) { s ->
            ProjectCard(s, onOpen = { if (s.hasRecovery && container.projects.hasNewerAutosave(s.id)) recovering = s else nav.go(Route.Editor(s.id)) },
                onRename = { renaming = s }, onDuplicate = { scope.launch { withContext(Dispatchers.IO) { container.projects.duplicate(s.id, s.name + Tr.t(" (copia)", " (copy)")) }; container.projects.refresh(sort) } },
                onDelete = { deleting = s }, onPackage = { exportingPkg = s; savePackage.launch(ProjectPackage.safeName(s.name) + "." + ProjectPackage.EXTENSION) })
        }
    }
    importing?.let { (d, n) ->
        Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(enabled = true) {}, contentAlignment = Alignment.Center) {
            Card(shape = RoundedCornerShape(20.dp)) {
                Column(Modifier.padding(24.dp).width(240.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(14.dp))
                    Text(t("Preparando tu proyecto", "Preparing your project"), style = MaterialTheme.typography.titleMedium)
                    Text(t("Leyendo $d de $n archivos", "Reading $d of $n files"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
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
                TextButton(onClick = { showNew = false; pendingName = newName; autoAspect = false; pickMedia.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) }) { Text(t("Elegir de la galería", "Pick from gallery")) }
                TextButton(onClick = { showNew = false; pendingName = newName; autoAspect = false; pickFiles.launch(arrayOf("video/*", "image/*", "audio/*")) }) { Text(t("Archivos, carpetas o nube", "Files, folders or cloud")) }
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
private fun QuickAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(onClick = onClick).padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(26.dp))
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ProjectCard(s: ProjectSummary, onOpen: () -> Unit, onRename: () -> Unit, onDuplicate: () -> Unit, onDelete: () -> Unit, onPackage: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val thumb = remember(s.thumb?.lastModified()) { s.thumb?.let { runCatching { BitmapFactory.decodeFile(it.path)?.asImageBitmap() }.getOrNull() } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.8f).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentAlignment = Alignment.Center) {
            if (thumb != null) Image(thumb, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Icon(Icons.Filled.Movie, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(TimeFormat.short(s.durationUs), Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(Color(0xAA000000)).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall)
            if (s.hasRecovery) Text(t("Recuperable", "Recoverable"), Modifier.align(Alignment.TopStart).padding(8.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 6.dp, vertical = 2.dp),
                color = Color.White, style = MaterialTheme.typography.labelSmall)
            Box(Modifier.align(Alignment.TopEnd)) {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, t("Opciones", "Options"), tint = Color.White, modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(Color(0x66000000)).padding(4.dp)) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem(text = { Text(t("Renombrar", "Rename")) }, leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) }, onClick = { menu = false; onRename() })
                    DropdownMenuItem(text = { Text(t("Duplicar", "Duplicate")) }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) }, onClick = { menu = false; onDuplicate() })
                    DropdownMenuItem(text = { Text(t("Guardar paquete con medios", "Save package with media")) }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menu = false; onPackage() })
                    DropdownMenuItem(text = { Text(t("Eliminar", "Delete")) }, leadingIcon = { Icon(Icons.Filled.Delete, null) }, onClick = { menu = false; onDelete() })
                }
            }
        }
        Text(s.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp, start = 4.dp, end = 4.dp))
        Text("${s.aspect} · " + DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(s.modifiedAtMs)), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 4.dp))
    }
}
