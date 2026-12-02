package com.zairvek.zaircut

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.core.template.TextTemplates
import com.zairvek.zaircut.data.MediaImporter
import com.zairvek.zaircut.data.ProjectStore
import com.zairvek.zaircut.ui.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Recorrido de pantallas: abre las pantallas principales con un proyecto real y guarda capturas en
 * Pictures/ZairCut/capturas para revisar el diseño (CI las publica en las evidencias). No afirma nada
 * salvo que la app no se cierre.
 */
@RunWith(AndroidJUnit4::class)
class ScreenTour {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(300)

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val dev = UiDevice.getInstance(inst)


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
        Thread.sleep(1200)
        val bmp: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/ZairCut/capturas")
        }
        ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        android.util.Log.i("zaircut-test", "captura $name")
    }

    private fun clickText(vararg t: String): Boolean {
        repeat(3) {
            dismissSystemDialogs()
            val ok = runCatching { rule.onAllNodes(t.map { hasText(it) }.reduce { a, b -> a or b }).onFirst().performClick() }.isSuccess
            if (ok) return true
            Thread.sleep(800)
        }
        android.util.Log.i("zaircut-test", "No se pudo tocar ${t.first()}")
        return false
    }

    private fun sample(): String {
        val dir = File(ctx.cacheDir, "tour").apply { mkdirs() }
        val ui = inst.uiAutomation
        fun copy(name: String): Uri {
            val out = File(dir, name)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("cat /data/local/tmp/zc/$name")).use { i -> out.outputStream().use { i.copyTo(it) } }
            return Uri.fromFile(out)
        }
        val imp = MediaImporter(ctx)
        val land = imp.import(copy("landscape.mp4"), MediaOrigin.IMPORTED, false)
        val photo = imp.import(copy("photo.jpg"), MediaOrigin.IMPORTED, false)
        val rot = imp.import(copy("portrait_rot.mp4"), MediaOrigin.IMPORTED, false)
        val music = imp.import(copy("music.m4a"), MediaOrigin.IMPORTED, false)
        val store = ProjectStore(ctx)
        var p = store.create("Recorrido de pantallas", CanvasSettings(9, 16, 720, 30))
        p = TimelineOps.insertIntoMain(p, listOf(land, photo, rot), null, 2_000_000).first
        val tt = TextTemplates.byId("title_bold")!!
        p = TimelineOps.addText(p, "Mi video", 0, 2_000_000, tt.style, 0.2f).first
        p = TimelineOps.addAudio(p, music, 0, AudioRole.MUSIC).first
        store.save(p); store.close(p.id)
        return p.id
    }

    @Test fun tour() {
        val id = sample()
        ActivityScenario.launch(MainActivity::class.java).use {
            Thread.sleep(2500); shot("01_inicio")
            if (clickText("Nuevo proyecto", "New project")) { shot("02_nuevo_proyecto"); dev.pressBack() }
            for ((i, tab) in listOf(listOf("Plantillas", "Templates"), listOf("IA", "AI"), listOf("Recursos", "Library")).withIndex()) {
                if (clickText(*tab.toTypedArray())) shot("03_inicio_pestaña_${i + 1}")
            }
            if (clickText("Inicio", "Home")) {
                runCatching { rule.onAllNodes(androidx.compose.ui.test.hasContentDescription("Ajustes") or androidx.compose.ui.test.hasContentDescription("Settings")).onFirst().performClick() }
                shot("04_ajustes")
            }
        }
        val open = Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PROJECT, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(open).use {
            Thread.sleep(6000); shot("10_editor")
            // tocar la pista principal (zona de la línea de tiempo, un poco a la derecha del cursor)
            val w = dev.displayWidth; val h = dev.displayHeight
            for (y in listOf(0.62, 0.68, 0.74, 0.80)) { dev.click((w * 0.55).toInt(), (h * y).toInt()); Thread.sleep(700) }
            shot("11_editor_toque_linea_tiempo")
            if (clickText("Editar", "Edit")) shot("12_herramientas_del_clip")
            for ((i, tool) in listOf(listOf("Color", "Color"), listOf("Animar", "Animate")).withIndex()) {
                if (clickText(*tool.toTypedArray())) { shot("13_grupo_${i + 1}_${tool[0]}"); clickText("Volver", "Back"); Thread.sleep(500) }
            }
            clickText("Listo", "Done"); Thread.sleep(500) // quitar la selección
            for ((i, grp) in listOf(listOf("Audio", "Audio"), listOf("Texto", "Text"), listOf("Filtros", "Filters")).withIndex()) {
                if (clickText(*grp.toTypedArray())) { shot("14_categoria_${i + 1}_${grp[0]}"); clickText("Volver", "Back"); Thread.sleep(500) }
            }
            if (clickText("Exportar", "Export")) shot("15_exportar")
        }
    }
}
