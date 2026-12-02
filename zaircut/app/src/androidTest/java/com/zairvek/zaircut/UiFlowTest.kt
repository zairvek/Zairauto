package com.zairvek.zaircut

import android.content.ContentValues
import android.graphics.Bitmap
import android.provider.MediaStore
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.zairvek.zaircut.data.ProjectStore
import com.zairvek.zaircut.ui.MainActivity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Flujo real como en el teléfono: crear un proyecto eligiendo videos en el selector de fotos del
 * sistema, editar con la barra de herramientas, arrastrar la línea de tiempo y exportar desde el diálogo.
 * Guarda capturas de cada paso en Pictures/ZairCut/capturas.
 */
@RunWith(AndroidJUnit4::class)
class UiFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(600)

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val dev = UiDevice.getInstance(inst)

    private fun log(m: String) = android.util.Log.i("zaircut-test", m)


    /** Cierra avisos del sistema del emulador («… isn't responding») que tapan la app. */
    private fun dismissSystemDialogs() {
        repeat(3) {
            if (dev.currentPackageName != "android") return
            runCatching { dev.findObject(androidx.test.uiautomator.By.text(java.util.regex.Pattern.compile("(?i)wait|esperar")))?.click() }
            Thread.sleep(1000)
        }
    }

    private fun shot(name: String) {
        dismissSystemDialogs()
        runCatching { rule.waitForIdle() }
        Thread.sleep(1000)
        val bmp: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/ZairCut/capturas")
        }
        ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        log("captura $name")
    }

    private fun has(vararg t: String) = rule.onAllNodes(t.map { hasText(it) }.reduce { a, b -> a or b }).fetchSemanticsNodes().isNotEmpty()
    private fun waitFor(ms: Long, vararg t: String): Boolean = runCatching { rule.waitUntil(ms) { has(*t) }; true }.getOrDefault(false)
    private fun click(vararg t: String) {
        // reintento: en el emulador a veces un aviso del sistema roba el foco y falla la inyección del toque
        repeat(3) { attempt ->
            val ok = runCatching { rule.onAllNodes(t.map { hasText(it) }.reduce { a, b -> a or b }).onFirst().performClick() }.isSuccess
            if (ok) return
            log("Reintento de toque en ${t.first()} (${attempt + 1})"); dismissSystemDialogs(); Thread.sleep(800)
        }
        rule.onAllNodes(t.map { hasText(it) }.reduce { a, b -> a or b }).onFirst().performClick()
    }

    /** Número de elementos elegidos en el selector de fotos, leído del botón «Añadir (n)». */
    private fun pickerCount(): Int {
        val t = (dev.findObject(By.res(Pattern.compile(".*:id/button_add"))) ?: dev.findObject(By.text(Pattern.compile("(?i)(add|añadir).*"))))?.text ?: return 0
        return Regex("\\((\\d+)\\)").find(t)?.groupValues?.get(1)?.toIntOrNull() ?: 0
    }

    /** Copia los medios de prueba a la galería para que aparezcan en el selector de fotos. */
    private fun putInGallery(name: String, mime: String, collection: android.net.Uri, dir: String) {
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name); put(MediaStore.MediaColumns.MIME_TYPE, mime); put(MediaStore.MediaColumns.RELATIVE_PATH, dir)
        }
        val u = ctx.contentResolver.insert(collection, v) ?: return
        android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("cat /data/local/tmp/zc/$name")).use { i ->
            ctx.contentResolver.openOutputStream(u)?.use { i.copyTo(it) }
        }
    }

    @Test fun galleryImportEditSplitExport() {
        putInGallery("landscape.mp4", "video/mp4", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/Pruebas")
        putInGallery("portrait_rot.mp4", "video/mp4", MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/Pruebas")
        Thread.sleep(1500)
        val before = runBlocking { ProjectStore(ctx).refresh(); ProjectStore(ctx).projects.value.map { it.id }.toSet() }

        // 1) inicio → «Nuevo proyecto» abre el selector de fotos del sistema
        assertTrue("No aparece el inicio", waitFor(20_000, "Nuevo proyecto", "New project"))
        shot("20_inicio")
        dismissSystemDialogs()
        click("Nuevo proyecto", "New project")
        dev.wait(Until.hasObject(By.res(Pattern.compile(".*:id/icon_thumbnail"))), 15_000)
        dismissSystemDialogs()
        // elegir los dos videos de prueba (el selector los describe como «Video …»; las capturas son fotos)
        val videos = dev.findObjects(By.desc(Pattern.compile("(?i).*v[ií]deo.*")))
        log("Elementos de video en el selector: ${videos.size}; paquete: ${dev.currentPackageName}; descripciones: ${dev.findObjects(By.res(Pattern.compile(".*:id/icon_thumbnail"))).take(4).map { it.contentDescription }}")
        shot("21_selector_de_fotos")
        assertTrue("El selector de fotos no muestra los videos", videos.size >= 2)
        // tocar por coordenadas: la lista se redibuja al elegir y los objetos anteriores caducan.
        // Se comprueba en el botón «Añadir (n)» que cada toque eligió el video; si no, se repite.
        val spots = videos.take(2).map { it.visibleBounds }
        for ((i, b) in spots.withIndex()) {
            for (attempt in 1..3) {
                dismissSystemDialogs()
                dev.click(b.centerX(), b.centerY()); Thread.sleep(1200)
                val n = pickerCount()
                log("Selector: toque ${i + 1}, intento $attempt, elegidos $n")
                if (n >= i + 1) break
            }
        }
        shot("22_selector_dos_elegidos")
        assertEquals("Videos elegidos en el selector", 2, pickerCount())
        val add = dev.findObject(By.res(Pattern.compile(".*:id/button_add"))) ?: dev.findObject(By.text(Pattern.compile("(?i)(add|añadir).*")))
        assertTrue("No aparece el botón Añadir del selector", add != null)
        runCatching { add!!.click() }

        // 2) se crea el proyecto y se abre el editor
        assertTrue("No se abrió el editor tras importar", waitFor(90_000, "Exportar", "Export"))
        Thread.sleep(4000)
        shot("23_editor_tras_importar")

        // 3) «Editar» selecciona el clip del cursor y muestra sus herramientas
        dismissSystemDialogs()
        click("Editar", "Edit")
        assertTrue("No aparecen las herramientas del clip", waitFor(5_000, "Dividir", "Split"))
        shot("24_clip_seleccionado")
        click("Velocidad", "Speed")
        assertTrue("No se abrió el panel de velocidad", waitFor(5_000, "Listo", "Done"))
        shot("25_panel_velocidad")
        click("Listo", "Done")
        rule.waitForIdle(); Thread.sleep(1200) // que el panel termine de cerrarse antes de arrastrar

        // 4) dividir en el cursor (mover primero el cursor al centro del primer clip)
        val w = dev.displayWidth; val h = dev.displayHeight
        val timelineY = (h * 0.78).toInt() // centro de la pista principal
        for (attempt in 1..3) {
            // en el emulador a veces aparece encima «Pixel Launcher isn't responding» y se traga el gesto
            dismissSystemDialogs()
            dev.swipe((w * 0.6).toInt(), timelineY, (w * 0.45).toInt(), timelineY, 25)
            Thread.sleep(1500)
            val moved = !has("0:00.0")
            log("Arrastre de la línea de tiempo, intento $attempt: cursor movido=$moved")
            if (moved) break
        }
        shot("26_tras_arrastrar_linea_de_tiempo")
        assertTrue("El arrastre no movió el cursor", !has("0:00.0"))
        click("Dividir", "Split")
        Thread.sleep(1500)
        shot("27_tras_dividir")

        // 5) exportar desde el diálogo
        click("Exportar", "Export")
        assertTrue("No se abrió el diálogo de exportación", waitFor(5_000, "Tamaño estimado: ", "Estimated size: ") || waitFor(5_000, "Nombre del archivo", "File name"))
        shot("28_dialogo_exportar")
        rule.onAllNodes(hasText("Exportar") or hasText("Export")).fetchSemanticsNodes().size.let { log("Botones Exportar: $it") }
        rule.onAllNodes(hasText("Exportar") or hasText("Export")).let { nodes ->
            val n = nodes.fetchSemanticsNodes().size
            nodes[n - 1].performClick() // el botón grande del diálogo es el último
        }
        // al exportar se pide permiso de notificaciones (Android 13+): se acepta para ver el progreso fuera de la app
        dev.wait(Until.findObject(By.res(Pattern.compile(".*permission_allow_button"))), 6_000)?.let { runCatching { it.click() }; log("Permiso de notificaciones concedido") }
            ?: dev.findObject(By.text(Pattern.compile("(?i)allow|permitir")))?.let { runCatching { it.click() } }
        rule.waitForIdle()
        val done = waitFor(300_000, "Exportación completada", "Export complete")
        shot("29_exportacion_terminada")
        assertTrue("La exportación desde el diálogo no terminó", done)

        // 6) el proyecto guardado tiene los 2 videos importados divididos en 3 clips
        val store = ProjectStore(ctx)
        runBlocking { store.refresh() }
        val id = store.projects.value.map { it.id }.firstOrNull { it !in before }
        assertTrue("No se creó el proyecto", id != null)
        val p = store.open(id!!, preferAutosave = true).project
        log("Proyecto creado: ${p.mainTrack.clips.size} clips, formato ${p.canvas.aspectW}:${p.canvas.aspectH}")
        assertEquals("Clips en la pista principal tras importar 2 y dividir 1", 3, p.mainTrack.clips.size)
    }
}
