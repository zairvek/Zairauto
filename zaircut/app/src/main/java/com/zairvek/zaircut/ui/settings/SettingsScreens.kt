package com.zairvek.zaircut.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.zairvek.zaircut.BuildConfig
import com.zairvek.zaircut.ai.Provider
import com.zairvek.zaircut.ai.RemoteAi
import com.zairvek.zaircut.ai.SpeechModels
import com.zairvek.zaircut.ai.TranslatorAi
import com.zairvek.zaircut.core.export.ExportMath
import com.zairvek.zaircut.data.AppLanguage
import com.zairvek.zaircut.data.ThemeMode
import com.zairvek.zaircut.engine.ProjectFiles
import com.zairvek.zaircut.ui.LocalContainer
import com.zairvek.zaircut.ui.LocalNav
import com.zairvek.zaircut.ui.LocalSettings
import com.zairvek.zaircut.ui.Route
import com.zairvek.zaircut.ui.common.ChoiceChips
import com.zairvek.zaircut.ui.common.Hint
import com.zairvek.zaircut.ui.common.SectionTitle
import com.zairvek.zaircut.ui.common.ToggleRow
import com.zairvek.zaircut.ui.common.Tr
import com.zairvek.zaircut.ui.common.t
import com.zairvek.zaircut.ui.home.Aspects
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

@Composable
private fun NavRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) { Text(title, style = MaterialTheme.typography.bodyLarge); Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
}

@Composable
fun SettingsTab() {
    val c = LocalContainer.current
    val s = LocalSettings.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    fun upd(f: (com.zairvek.zaircut.data.AppSettings) -> com.zairvek.zaircut.data.AppSettings) = scope.launch { c.settings.update(f) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(t("Ajustes", "Settings"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(16.dp))
        SectionTitle(t("Interfaz", "Interface"))
        ChoiceChips(listOf(AppLanguage.SYSTEM to t("Idioma del sistema", "System language"), AppLanguage.ES to "Español", AppLanguage.EN to "English"), s.language, { v -> upd { it.copy(language = v) } })
        ChoiceChips(listOf(ThemeMode.DARK to t("Oscuro", "Dark"), ThemeMode.LIGHT to t("Claro", "Light"), ThemeMode.SYSTEM to t("Según el sistema", "System")), s.theme, { v -> upd { it.copy(theme = v) } })
        ToggleRow(t("Texto grande", "Large text"), s.largeText, { v -> upd { it.copy(largeText = v) } })
        ToggleRow(t("Mostrar explicaciones", "Show explanations"), s.showHints, { v -> upd { it.copy(showHints = v) } })
        SectionTitle(t("Edición", "Editing"))
        Text(t("Calidad de vista previa", "Preview quality"), Modifier.padding(horizontal = 16.dp))
        ChoiceChips(listOf(480 to t("Ligera (480p)", "Light (480p)"), 720 to "720p", 1080 to "1080p"), s.previewShortSide, { v -> upd { it.copy(previewShortSide = v) } })
        Hint(t("En proyectos pesados usa la vista previa ligera. La exportación siempre usa la resolución elegida.", "Use light preview for heavy projects. Export always uses the chosen resolution."))
        Text(t("Autoguardado", "Autosave"), Modifier.padding(horizontal = 16.dp))
        ChoiceChips(listOf(10 to "10 s", 15 to "15 s", 30 to "30 s", 60 to "1 min"), s.autosaveSeconds, { v -> upd { it.copy(autosaveSeconds = v) } })
        ToggleRow(t("Copiar los archivos importados al proyecto", "Copy imported files into the project"), s.copyImports, { v -> upd { it.copy(copyImports = v) } }, t("Ocupa más espacio, pero el proyecto no depende de que los originales sigan en su sitio.", "Uses more space, but the project doesn't depend on originals staying in place."))
        Text(t("Formato por defecto", "Default format"), Modifier.padding(horizontal = 16.dp))
        ChoiceChips(Aspects.map { it to it }, s.defaultAspect, { v -> upd { it.copy(defaultAspect = v) } })
        SectionTitle(t("Exportación por defecto", "Default export"))
        ChoiceChips(ExportMath.RESOLUTIONS.map { it to (if (it == 2160) "4K" else "${it}p") }, s.exportShortSide, { v -> upd { it.copy(exportShortSide = v) } })
        ChoiceChips(ExportMath.FPS.map { it to "$it FPS" }, s.exportFps, { v -> upd { it.copy(exportFps = v) } })
        ToggleRow("H.265 / HEVC", s.exportHevc, { v -> upd { it.copy(exportHevc = v) } }, t("Archivos más pequeños; algunos reproductores antiguos no lo admiten.", "Smaller files; some old players don't support it."))
        HorizontalDivider()
        NavRow(t("Almacenamiento y descargas", "Storage & downloads"), t("Caché, modelos, recursos y proyectos", "Cache, models, resources and projects")) { nav.go(Route.Storage) }
        NavRow(t("Servicios de IA", "AI services"), t("Servicio propio o claves personales (opcional)", "Own service or personal keys (optional)")) { nav.go(Route.Providers) }
        NavRow(t("Cuenta y nube", "Account & cloud"), t("Copia de seguridad en WebDAV y paquetes de proyecto", "WebDAV backup and project packages")) { nav.go(Route.Cloud) }
        NavRow(t("Acerca de, licencias y privacidad", "About, licenses & privacy"), "ZairCut ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})") { nav.go(Route.About) }
        DiagnosticsRow()
        Hint(t("ZairCut funciona sin cuenta, sin anuncios y sin marca de agua obligatoria. La edición y la exportación no necesitan internet.", "ZairCut works without an account, ads or mandatory watermark. Editing and export don't need internet."))
    }
}

/** Compartir o borrar el registro local de errores (para enviar un informe al desarrollador). */
@Composable
private fun DiagnosticsRow() {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var size by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(com.zairvek.zaircut.data.DiagLog.read().length) }
    NavRow(t("Informe de errores", "Error report"), t("Comparte el registro si algo falla (${size / 1024} KB, sin claves ni proyectos)", "Share the log if something fails (${size / 1024} KB, no keys or projects)")) {
        val text = "ZairCut ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})\n" + com.zairvek.zaircut.data.DiagLog.read().takeLast(90_000)
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_SUBJECT, "Informe de ZairCut").putExtra(android.content.Intent.EXTRA_TEXT, text)
        ctx.startActivity(android.content.Intent.createChooser(send, com.zairvek.zaircut.ui.common.Tr.t("Compartir informe", "Share report")))
    }
    TextButton(onClick = { com.zairvek.zaircut.data.DiagLog.clear(); size = 0 }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Borrar registro", "Clear log")) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SubScreen(title: String, content: @Composable () -> Unit) {
    val nav = LocalNav.current
    Scaffold(topBar = { TopAppBar(title = { Text(title) }, navigationIcon = { IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, null) } }) }) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) { content() }
    }
}

@Composable
fun StorageScreen() = SubScreen(t("Almacenamiento", "Storage")) {
    val ctx = LocalContext.current
    val c = LocalContainer.current
    val scope = rememberCoroutineScope()
    var sizes by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var msg by remember { mutableStateOf<String?>(null) }
    var translations by remember { mutableStateOf<List<String>>(emptyList()) }
    suspend fun refresh() {
        sizes = withContext(Dispatchers.IO) {
            mapOf(
                "projects" to ProjectFiles.root(ctx).walkTopDown().filter { it.isFile }.sumOf { it.length() },
                "cache" to ctx.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() },
                "models" to SpeechModels.sizeBytes(ctx),
                "library" to c.library.sizeBytes(),
            )
        }
        translations = runCatching { TranslatorAi.downloadedModels() }.getOrDefault(emptyList())
    }
    LaunchedEffect(Unit) { refresh() }
    val free = android.os.StatFs(ctx.filesDir.path).availableBytes
    Text(t("Espacio libre: ", "Free space: ") + ExportMath.humanBytes(free), Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
    Text(t("Proyectos y sus derivados: ", "Projects and derivatives: ") + ExportMath.humanBytes(sizes["projects"] ?: 0), Modifier.padding(horizontal = 16.dp))
    Text(t("Caché (miniaturas, ondas, exportación temporal): ", "Cache (thumbnails, waveforms, temp export): ") + ExportMath.humanBytes(sizes["cache"] ?: 0), Modifier.padding(horizontal = 16.dp))
    Button(onClick = { scope.launch { withContext(Dispatchers.IO) { c.thumbnails.clearDisk(); c.waveforms.clearDisk(); java.io.File(ctx.cacheDir, "export").deleteRecursively(); java.io.File(ctx.cacheDir, "engine").deleteRecursively() }; msg = Tr.t("Caché vaciada (los proyectos no se tocan)", "Cache cleared (projects untouched)"); refresh() } }, modifier = Modifier.padding(16.dp)) { Text(t("Vaciar caché", "Clear cache")) }
    Hint(t("Vaciar la caché nunca borra proyectos, grabaciones ni resultados de IA: esos viven en la carpeta de cada proyecto.", "Clearing cache never deletes projects, recordings or AI results: those live in each project's folder."))
    SectionTitle(t("Modelos descargados", "Downloaded models"))
    Text(t("Reconocimiento de voz (Vosk): ", "Speech recognition (Vosk): ") + ExportMath.humanBytes(sizes["models"] ?: 0), Modifier.padding(horizontal = 16.dp))
    SpeechModels.all.forEach { m ->
        val inst = SpeechModels.installed(ctx, m)
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${m.nameEs} (${m.sizeMb} MB)", Modifier.weight(1f))
            if (inst) TextButton(onClick = { SpeechModels.delete(ctx, m); scope.launch { refresh() } }) { Text(t("Eliminar", "Delete")) } else Text(t("No descargado", "Not downloaded"), style = MaterialTheme.typography.bodySmall)
        }
    }
    Text(t("Traducción (ML Kit): ", "Translation (ML Kit): ") + translations.joinToString().ifEmpty { "—" }, Modifier.padding(horizontal = 16.dp))
    translations.filter { it != "en" }.forEach { l -> TextButton(onClick = { scope.launch { runCatching { TranslatorAi.deleteModel(l) }; refresh() } }, modifier = Modifier.padding(horizontal = 8.dp)) { Text(t("Eliminar modelo ", "Delete model ") + l) } }
    SectionTitle(t("Recursos", "Resources"))
    Text(t("Biblioteca (música, sonidos, fuentes, LUT, IA): ", "Library (music, sounds, fonts, LUT, AI): ") + ExportMath.humanBytes(sizes["library"] ?: 0), Modifier.padding(horizontal = 16.dp))
    Hint(t("Gestiona cada recurso en la pestaña Recursos.", "Manage each resource in the Library tab."))
    msg?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary) }
}

@Composable
fun ProvidersScreen() = SubScreen(t("Servicios de IA", "AI services")) {
    val c = LocalContainer.current
    val s = LocalSettings.current
    val scope = rememberCoroutineScope()
    var proxy by remember { mutableStateOf(s.proxyUrl) }
    var refresh by remember { mutableStateOf(0) }
    val remote = remember(s.proxyUrl) { RemoteAi(c.app, c.secrets) { s.proxyUrl } }
    Hint(t("Ninguna clave viene incluida en la app. Opción recomendada para claves compartidas: tu propio servicio intermedio (plantilla en zaircut/proxy). Opción personal: pega tu clave; se guarda cifrada en el teléfono (Android Keystore) y nunca se escribe en registros.", "No keys ship with the app. Recommended for shared keys: your own intermediate service (template in zaircut/proxy). Personal option: paste your key; it's stored encrypted on the phone (Android Keystore) and never logged."))
    SectionTitle(t("Servicio intermedio propio", "Own intermediate service"))
    OutlinedTextField(proxy, { proxy = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text("URL (https://…)") }, singleLine = true)
    KeyField(Provider.PROXY, t("Token de acceso (opcional)", "Access token (optional)"), refresh) { refresh++ }
    Button(onClick = { scope.launch { c.settings.update { it.copy(proxyUrl = proxy.trim()) } } }, modifier = Modifier.padding(16.dp)) { Text(t("Guardar URL", "Save URL")) }
    for (p in listOf(Provider.GEMINI, Provider.ELEVENLABS, Provider.FAL)) {
        SectionTitle(p.label)
        KeyField(p, t("Clave personal", "Personal key"), refresh) { refresh++ }
    }
    SectionTitle(t("Contenido enviado a servicios", "Content sent to services"))
    val assets = remember(refresh) { remote.remoteAssets() }
    if (assets.isEmpty()) Hint(t("No hay contenido remoto registrado.", "No remote content recorded."))
    assets.forEach { a ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text(a.description); Text(a.provider + (if (!a.deletable) t(" · el proveedor no permite borrarlo desde aquí", " · provider doesn't allow deleting from here") else ""), style = MaterialTheme.typography.bodySmall) }
            TextButton(onClick = { scope.launch { runCatching { remote.deleteRemote(a) }; refresh++ } }) { Text(if (a.deletable) t("Borrar", "Delete") else t("Olvidar", "Forget")) }
        }
    }
}

@Composable
private fun KeyField(p: Provider, label: String, refresh: Int, onChange: () -> Unit) {
    val c = LocalContainer.current
    var value by remember(refresh) { mutableStateOf("") }
    val masked = remember(refresh) { c.secrets.masked(p.secretName) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value, { value = it }, Modifier.weight(1f), label = { Text(label + (masked?.let { " ($it)" } ?: "")) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        TextButton(onClick = { c.secrets.put(p.secretName, value.trim()); value = ""; onChange() }) { Text(t("Guardar", "Save")) }
        if (masked != null) TextButton(onClick = { c.secrets.remove(p.secretName); onChange() }) { Text(t("Quitar", "Remove")) }
    }
}

/** Copia de seguridad en una nube WebDAV configurable (Nextcloud, ownCloud, NAS…) y paquetes locales. */
@Composable
fun CloudScreen() = SubScreen(t("Cuenta y nube", "Account & cloud")) {
    val ctx = LocalContext.current
    val c = LocalContainer.current
    val s = LocalSettings.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(s.webdavUrl) }
    var user by remember { mutableStateOf(s.webdavUser) }
    var pass by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf<String?>(null) }
    var remoteFiles by remember { mutableStateOf<List<String>>(emptyList()) }
    val projects = c.projects.projects.value
    Hint(t("ZairCut no necesita cuenta. Para respaldar proyectos en la nube, indica un servidor WebDAV propio; los proyectos se suben como paquetes .zcpkg con sus medios. También puedes guardar un paquete en Google Drive u otra app desde el menú de cada proyecto.", "ZairCut needs no account. To back up projects to the cloud, set your own WebDAV server; projects upload as .zcpkg packages with their media. You can also save a package to Google Drive or another app from each project's menu."))
    OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(t("URL WebDAV (carpeta)", "WebDAV URL (folder)")) }, singleLine = true)
    OutlinedTextField(user, { user = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(t("Usuario", "User")) }, singleLine = true)
    OutlinedTextField(pass, { pass = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), label = { Text(t("Contraseña de aplicación", "App password") + (c.secrets.masked("webdav_pass")?.let { " ($it)" } ?: "")) }, singleLine = true, visualTransformation = PasswordVisualTransformation())
    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = { scope.launch { c.settings.update { it.copy(webdavUrl = url.trim().trimEnd('/'), webdavUser = user.trim()) }; if (pass.isNotBlank()) c.secrets.put("webdav_pass", pass); pass = ""; msg = Tr.t("Guardado", "Saved") } }) { Text(t("Guardar", "Save")) }
        OutlinedButton(onClick = { scope.launch { msg = Tr.t("Consultando…", "Listing…"); val r = runCatching { WebDav(url, user, c.secrets.get("webdav_pass") ?: "").list() }; r.onSuccess { remoteFiles = it; msg = Tr.t("${it.size} paquetes en la nube", "${it.size} packages in the cloud") }.onFailure { msg = it.message } } }) { Text(t("Ver copias", "List backups")) }
    }
    SectionTitle(t("Subir proyecto", "Upload project"))
    projects.forEach { pr ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(pr.name, Modifier.weight(1f))
            TextButton(onClick = { scope.launch {
                msg = Tr.t("Empaquetando y subiendo ${pr.name}…", "Packing and uploading ${pr.name}…")
                msg = runCatching { withContext(Dispatchers.IO) {
                    val f = File(ctx.cacheDir, com.zairvek.zaircut.core.pack.ProjectPackage.safeName(pr.name) + ".zcpkg")
                    val man = com.zairvek.zaircut.ui.home.BackupOps.writePackageToFile(ctx, c, pr.id, f)
                    WebDav(url, user, c.secrets.get("webdav_pass") ?: "").put(f.name, f); f.delete()
                    Tr.t("Subido", "Uploaded") + if (man.missing.isNotEmpty()) Tr.t(" (faltaban ${man.missing.size} archivos)", " (${man.missing.size} files missing)") else ""
                } }.getOrElse { it.message }
            } }) { Text(t("Subir", "Upload")) }
        }
    }
    if (remoteFiles.isNotEmpty()) SectionTitle(t("Restaurar desde la nube", "Restore from cloud"))
    remoteFiles.forEach { name ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f))
            TextButton(onClick = { scope.launch {
                msg = Tr.t("Descargando…", "Downloading…")
                runCatching { withContext(Dispatchers.IO) { val f = File(ctx.cacheDir, name); WebDav(url, user, c.secrets.get("webdav_pass") ?: "").get(name, f); com.zairvek.zaircut.ui.home.importPackage(ctx, c, Uri.fromFile(f)).also { f.delete() } } }
                    .onSuccess { nav.go(Route.Editor(it)) }.onFailure { msg = it.message }
            } }) { Text(t("Restaurar", "Restore")) }
            TextButton(onClick = { scope.launch { runCatching { WebDav(url, user, c.secrets.get("webdav_pass") ?: "").delete(name) }; remoteFiles = remoteFiles - name } }) { Text(t("Borrar", "Delete")) }
        }
    }
    msg?.let { Text(it, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.primary) }
    SectionTitle(t("Conversión de proyectos de otras apps", "Converting projects from other apps"))
    Hint(t("ZairCut no importa proyectos propietarios de otras aplicaciones (por ejemplo, borradores de CapCut o archivos .wfp/.wfpbundle de Filmora): sus formatos no son públicos y no se ha implementado ni probado esa conversión. Sí importa subtítulos SRT/VTT, LUT .cube y paquetes .zcpkg.", "ZairCut doesn't import proprietary projects from other apps (e.g. CapCut drafts or Filmora .wfp/.wfpbundle files): their formats aren't public and that conversion hasn't been implemented or tested. It does import SRT/VTT subtitles, .cube LUTs and .zcpkg packages."))
}

class WebDav(base: String, private val user: String, private val pass: String) {
    private val root = base.trimEnd('/')
    private val http = OkHttpClient()
    private fun req(path: String) = Request.Builder().url("$root/$path").header("Authorization", Credentials.basic(user, pass))
    suspend fun list(): List<String> = withContext(Dispatchers.IO) {
        val body = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:displayname/></d:prop></d:propfind>"""
        http.newCall(req("").method("PROPFIND", body.toRequestBody(okhttp3.MediaType.Companion.run { "application/xml".toMediaType() })).header("Depth", "1").build()).execute().use { r ->
            if (!r.isSuccessful) error("WebDAV respondió ${r.code}")
            Regex("<(?:d:|D:)?href>([^<]+)</(?:d:|D:)?href>").findAll(r.body!!.string()).map { Uri.decode(it.groupValues[1]).substringAfterLast('/') }.filter { it.endsWith(".zcpkg") }.toList()
        }
    }
    suspend fun put(name: String, f: File) = withContext(Dispatchers.IO) { http.newCall(req(Uri.encode(name)).put(f.asRequestBody(okhttp3.MediaType.Companion.run { "application/zip".toMediaType() })).build()).execute().use { if (!it.isSuccessful) error("WebDAV respondió ${it.code}") } }
    suspend fun get(name: String, out: File) = withContext(Dispatchers.IO) { http.newCall(req(Uri.encode(name)).build()).execute().use { r -> if (!r.isSuccessful) error("WebDAV respondió ${r.code}"); r.body!!.byteStream().use { i -> out.outputStream().use { i.copyTo(it) } } } }
    suspend fun delete(name: String) = withContext(Dispatchers.IO) { http.newCall(req(Uri.encode(name)).delete().build()).execute().use { } }
}

@Composable
fun AboutScreen() = SubScreen(t("Acerca de", "About")) {
    val ctx = LocalContext.current
    Text("ZairCut ${BuildConfig.VERSION_NAME} (${BuildConfig.GIT_SHA})", Modifier.padding(16.dp), style = MaterialTheme.typography.titleMedium)
    Hint(t("Editor de video propio. Identidad, interfaz, filtros, efectos, transiciones, stickers, plantillas y sonidos generados son originales de este proyecto.", "Original video editor. Identity, interface, filters, effects, transitions, stickers, templates and generated sounds are original to this project."))
    SectionTitle(t("Componentes de terceros", "Third-party components"))
    listOf(
        "AndroidX Media3 (Transformer, Effect, ExoPlayer) — Apache 2.0", "Jetpack Compose, CameraX, DataStore, WorkManager — Apache 2.0",
        "Google ML Kit (rostros, segmentación, traducción, idioma) — Términos de ML Kit (modelos en el dispositivo)", "Vosk Android — Apache 2.0; modelos Vosk — Apache 2.0",
        "JNA — Apache 2.0 / LGPL 2.1", "OkHttp — Apache 2.0", "kotlinx.coroutines, kotlinx.serialization — Apache 2.0",
    ).forEach { Text("• $it", Modifier.padding(horizontal = 16.dp, vertical = 2.dp)) }
    SectionTitle(t("Privacidad", "Privacy"))
    Hint(t("No hay analítica ni anuncios. Nada sale del teléfono salvo que tú uses una función de nube, descargues un modelo o una copia WebDAV. Los permisos de cámara, micrófono y archivos se piden solo al usarlos.", "No analytics or ads. Nothing leaves the phone unless you use a cloud feature, download a model or a WebDAV backup. Camera, microphone and file permissions are requested only when used."))
    OutlinedButton(onClick = { ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))) }, modifier = Modifier.padding(16.dp)) { Text(t("Permisos de la app", "App permissions")) }
}
