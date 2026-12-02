package com.zairvek.zaircut

import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.zairvek.zaircut.ui.MainActivity
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Prueba de humo de la interfaz: abre la app, crea un proyecto vacío, pasa a segundo plano y vuelve. */
@RunWith(AndroidJUnit4::class)
class UiSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @get:Rule val timeout: org.junit.rules.Timeout = org.junit.rules.Timeout.seconds(180)

    private fun anyText(vararg t: String) = t.map { hasText(it) }.reduce { a, b -> a or b }

    @Test fun createEmptyProjectAndSurviveBackground() {
        rule.waitUntil(15_000) { rule.onAllNodes(anyText("New project", "Nuevo proyecto")).fetchSemanticsNodes().isNotEmpty() }
        // «Nuevo proyecto» abre la galería; el proyecto vacío está en «Más opciones»
        rule.onAllNodes(anyText("More options", "Más opciones")).onFirst().performClick()
        rule.waitUntil(5_000) { rule.onAllNodes(anyText("Empty project", "Proyecto vacío")).fetchSemanticsNodes().isNotEmpty() }
        rule.onAllNodes(anyText("Empty project", "Proyecto vacío")).onFirst().performClick()
        rule.waitUntil(15_000) { rule.onAllNodes(anyText("Export", "Exportar")).fetchSemanticsNodes().isNotEmpty() }
        // cambio de aplicación: la actividad pasa a segundo plano y vuelve
        rule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        rule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        rule.waitUntil(10_000) { rule.onAllNodes(anyText("Export", "Exportar")).fetchSemanticsNodes().isNotEmpty() }
        // abrir la búsqueda de herramientas no debe fallar
        rule.onAllNodesWithText("Add media").fetchSemanticsNodes()
    }
}
