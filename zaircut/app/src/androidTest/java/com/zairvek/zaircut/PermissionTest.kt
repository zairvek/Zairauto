package com.zairvek.zaircut

import android.Manifest
import android.content.pm.PackageManager
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.zairvek.zaircut.ui.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.regex.Pattern

/**
 * Permisos denegados: la app pide cámara y micrófono solo al abrir la cámara; si se niegan, muestra
 * un aviso y se puede seguir editando. Se ejecuta aparte (tools/permission_test.sh) con la app
 * instalada sin permisos, porque el instalador de las pruebas normales los concede.
 */
@RunWith(AndroidJUnit4::class)
class PermissionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(180)

    private fun exact(vararg t: String) = t.map { hasText(it) }.reduce { a, b -> a or b }
    private fun contains(vararg t: String) = t.map { hasText(it, substring = true) }.reduce { a, b -> a or b }

    /** Cierra avisos del sistema (p. ej. "no responde" en un emulador cargado) que tapan la app. */
    private fun dismissSystemDialogs(dev: UiDevice) {
        repeat(3) {
            if (dev.currentPackageName != "android") return
            val texts = dev.findObjects(By.pkg("android")).mapNotNull { o -> runCatching { o.text }.getOrNull() }.filter { it.isNotBlank() }
            android.util.Log.i("zaircut-test", "Aviso del sistema en pantalla: $texts")
            runCatching { dev.findObject(By.text(Pattern.compile("(?i)wait|esperar|ok|aceptar|close app|cerrar")))?.click() }
            Thread.sleep(1500)
        }
    }

    @Test fun cameraDeniedShowsNoticeAndAppKeepsWorking() {
        assumeTrue("Solo con permisos revocados (tools/permission_test.sh)", InstrumentationRegistry.getArguments().getString("expectDenied") == "1")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        assertEquals("La cámara no debe estar concedida antes de pedirla", PackageManager.PERMISSION_DENIED, ctx.checkSelfPermission(Manifest.permission.CAMERA))
        rule.waitUntil(15_000) { rule.onAllNodes(exact("Cámara", "Camera")).fetchSemanticsNodes().isNotEmpty() }
        // Se pulsa con UiAutomator (como un dedo real): en este emulador el clic semántico de Compose no navegó.
        // El botón desaparece al cambiar de pantalla, por eso se ignora StaleObjectException tras pulsar.
        val dev = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val denyRes = Pattern.compile("com\\.(google\\.)?android\\.permissioncontroller:id/permission_deny.*")
        dismissSystemDialogs(dev)
        runCatching { dev.wait(Until.findObject(By.text(Pattern.compile("C[áa]mara|Camera"))), 5_000)?.click() }
        if (!dev.wait(Until.hasObject(By.res(denyRes)), 8_000)) {
            android.util.Log.i("zaircut-test", "Sin diálogo tras pulsar Cámara; primer plano: ${dev.currentPackageName}")
            dismissSystemDialogs(dev)
            runCatching { dev.wait(Until.findObject(By.text(Pattern.compile("C[áa]mara|Camera"))), 5_000)?.click() }
        }
        var dialogs = 0
        repeat(2) {
            dev.wait(Until.findObject(By.res(denyRes)), 8_000)?.let { runCatching { it.click() }; dialogs++; Thread.sleep(800) }
        }
        assertTrue("No apareció el diálogo de permisos del sistema", dialogs >= 1)
        assertEquals(PackageManager.PERMISSION_DENIED, ctx.checkSelfPermission(Manifest.permission.CAMERA))
        rule.waitUntil(10_000) { rule.onAllNodes(contains("permiso de cámara", "camera permission")).fetchSemanticsNodes().isNotEmpty() }
        // volver al inicio y crear un proyecto vacío: la edición no depende de la cámara
        dev.pressBack()
        rule.waitUntil(10_000) { rule.onAllNodes(exact("Nuevo proyecto", "New project")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(exact("Nuevo proyecto", "New project")).onFirst().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(exact("Proyecto vacío", "Empty project")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(exact("Proyecto vacío", "Empty project")).onFirst().performClick()
        rule.waitUntil(15_000) { rule.onAllNodes(exact("Exportar", "Export")).fetchSemanticsNodes().isNotEmpty() }
    }
}
