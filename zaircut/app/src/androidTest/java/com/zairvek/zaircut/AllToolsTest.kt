package com.zairvek.zaircut

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import com.zairvek.zaircut.core.edit.TimelineOps
import com.zairvek.zaircut.core.model.AudioRole
import com.zairvek.zaircut.core.model.CanvasSettings
import com.zairvek.zaircut.core.model.ClipKind
import com.zairvek.zaircut.core.model.MediaOrigin
import com.zairvek.zaircut.data.MediaImporter
import com.zairvek.zaircut.data.ProjectStore
import com.zairvek.zaircut.ui.MainActivity
import com.zairvek.zaircut.ui.editor.EditorTools
import com.zairvek.zaircut.ui.editor.EditorViewModel
import com.zairvek.zaircut.ui.editor.onTool
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern

/**
 * Abre todas las herramientas del editor con cada tipo de elemento seleccionado (video, imagen, texto, sticker,
 * audio, efecto y sin selección), igual que la barra inferior (función onTool). Comprueba que la app no se
 * cierra, que ninguna herramienta acaba en «Herramienta no disponible» y guarda una captura de cada panel en
 * Pictures/ZairCut/capturas para revisarlas.
 */
@RunWith(AndroidJUnit4::class)
class AllToolsTest {
    @get:Rule val rule = createEmptyComposeRule()
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(1200)

    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val dev = UiDevice.getInstance(inst)
    private fun log(m: String) = android.util.Log.i("zaircut-test", m)

    /** Herramientas que borran o mueven el clip seleccionado: cambiarían lo que se prueba después. */
    private val skip = setOf("delete", "split", "to_overlay")

    private fun dismissSystemDialogs() {
        repeat(3) {
            val pkg = dev.currentPackageName
            if (pkg == "android") {
                runCatching { dev.findObject(By.text(Pattern.compile("(?i)wait|esperar")))?.click() }
            } else if (pkg != null && pkg.contains("permissioncontroller")) {
                // permisos que una herramienta pida al abrirse: se deniegan, la herramienta debe seguir funcionando
                runCatching { dev.findObject(By.text(Pattern.compile("(?i)don.t allow|no permitir|deny")))?.click() }
            } else return
            Thread.sleep(800)
        }
    }

    private fun has(vararg t: String) = runCatching { rule.onAllNodes(t.map { hasText(it) }.reduce { a, b -> a or b }).fetchSemanticsNodes().isNotEmpty() }.getOrDefault(false)

    private fun shot(name: String) {
        val bmp: Bitmap = inst.uiAutomation.takeScreenshot() ?: return
        val v = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.png"); put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/ZairCut/capturas")
        }
        ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v)?.let { u -> ctx.contentResolver.openOutputStream(u)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) } }
    }

    /** Proyecto con un elemento de cada tipo. Devuelve su id y el clip de cada tipo. */
    private fun sample(): Pair<String, Map<String, Pair<ClipKind, String>>> {
        val dir = File(ctx.cacheDir, "herramientas").apply { mkdirs() }
        fun copy(name: String): Uri {
            val out = File(dir, name)
            android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand("cat /data/local/tmp/zc/$name")).use { i -> out.outputStream().use { i.copyTo(it) } }
            return Uri.fromFile(out)
        }
        val imp = MediaImporter(ctx)
        val land = imp.import(copy("landscape.mp4"), MediaOrigin.IMPORTED, false)
        val photo = imp.import(copy("photo.jpg"), MediaOrigin.IMPORTED, false)
        val music = imp.import(copy("music.m4a"), MediaOrigin.IMPORTED, false)
        val store = ProjectStore(ctx)
        var p = store.create("Todas las herramientas", CanvasSettings(9, 16, 720, 30))
        val (p1, mainIds) = TimelineOps.insertIntoMain(p, listOf(land, photo), null, 2_000_000); p = p1
        val (p2, txt) = TimelineOps.addText(p, "Hola", 0, 2_000_000); p = p2
        val (p3, emo) = TimelineOps.addSticker(p, "emoji:😂", 0, 2_000_000); p = p3
        val (p4, shp) = TimelineOps.addSticker(p, "shape:star", 0, 2_000_000); p = p4
        val (p5, aud) = TimelineOps.addAudio(p, music, 0, AudioRole.MUSIC); p = p5
        val (p6, efx) = TimelineOps.addEffectClip(p, "light_leak", 0, 2_000_000, 0.8f); p = p6
        val (p7, ovl) = TimelineOps.addOverlay(p, photo, 0, 2_000_000); p = p7
        store.save(p); store.close(p.id)
        return p.id to linkedMapOf(
            "video" to (ClipKind.VIDEO to mainIds[0]), "imagen" to (ClipKind.IMAGE to mainIds[1]), "superposicion" to (ClipKind.IMAGE to ovl),
            "texto" to (ClipKind.TEXT to txt), "emoji" to (ClipKind.STICKER to emo), "forma" to (ClipKind.STICKER to shp),
            "audio" to (ClipKind.AUDIO to aud), "efecto" to (ClipKind.EFFECT to efx),
        )
    }

    @Test fun everyToolOpens() {
        val (id, clips) = sample()
        val open = Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PROJECT, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ActivityScenario.launch<MainActivity>(open).use { sc ->
            Thread.sleep(6000)
            dismissSystemDialogs()
            lateinit var vm: EditorViewModel
            // el editor usa viewModel(key = "editor_<id>") con la actividad como dueña: es la misma instancia
            sc.onActivity { vm = ViewModelProvider(it)["editor_$id", EditorViewModel::class.java] }
            var loaded = false
            repeat(20) { if (!loaded) { inst.runOnMainSync { loaded = vm.project.value?.id == id }; if (!loaded) Thread.sleep(500) } }
            assertTrue("El editor no cargó el proyecto de prueba", loaded)

            val problems = ArrayList<String>()
            var n = 0
            fun runTools(name: String, clipId: String?, tools: List<String>) {
                for (t in tools) {
                    if (t in skip) continue
                    inst.runOnMainSync { vm.panel.value = null; vm.message.value = null; vm.selection.value = clipId }
                    runCatching { rule.waitForIdle() }
                    inst.runOnMainSync { onTool(vm, t) }
                    Thread.sleep(900)
                    dismissSystemDialogs()
                    runCatching { rule.waitForIdle() }
                    var panel: String? = null; var msg: String? = null
                    inst.runOnMainSync { panel = vm.panel.value; msg = vm.message.value }
                    // un aviso del sistema («Pixel Launcher isn't responding») puede tapar la app un momento:
                    // se cierra y se vuelve a mirar antes de darlo por fallo
                    var front = dev.currentPackageName
                    repeat(4) { if (front == "android" || front == "com.android.systemui") { dismissSystemDialogs(); Thread.sleep(700); front = dev.currentPackageName } }
                    val inApp = front == ctx.packageName || front == "android" || front == "com.android.systemui"
                    val notAvailable = has("Herramienta no disponible", "Tool not available")
                    shot("h_%03d_%s_%s".format(++n, name, t))
                    log("herramienta $name/$t: panel=$panel mensaje=$msg enApp=$inApp")
                    if (notAvailable) problems += "$name/$t: panel vacío («no disponible»)"
                    if (!inApp) problems += "$name/$t: la app dejó de estar en primer plano (${dev.currentPackageName})"
                    // si la herramienta abrió otra pantalla (cámara, IA en la nube…), se vuelve al editor
                    if (!has("Exportar", "Export")) { dev.pressBack(); Thread.sleep(1000); dismissSystemDialogs() }
                }
                inst.runOnMainSync { vm.panel.value = null }
            }
            runTools("general", null, EditorTools.general.map { it.id })
            for ((name, kc) in clips) {
                val (kind, cid) = kc
                var isMain = false
                inst.runOnMainSync { isMain = vm.project.value?.findClip(cid)?.first?.type == com.zairvek.zaircut.core.model.TrackType.MAIN }
                runTools(name, cid, EditorTools.forKind(kind, isMain).map { it.id })
            }
            log("herramientas probadas: $n; problemas: $problems")
            assertTrue("Herramientas con problemas: $problems", problems.isEmpty())
        }
    }
}
