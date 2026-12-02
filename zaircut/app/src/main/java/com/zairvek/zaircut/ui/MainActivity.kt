package com.zairvek.zaircut.ui

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.content.IntentCompat
import com.zairvek.zaircut.ZairCutApp

class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_OPEN_PROJECT = "com.zairvek.zaircut.OPEN_PROJECT" }

    private val nav: AppNav by lazy { AppNav() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as ZairCutApp).container
        handleIntent(intent)
        setContent { AppRoot(container, nav) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** Medios compartidos desde otras apps y paquetes de proyecto (.zcpkg). */
    private fun handleIntent(i: Intent?) {
        i ?: return
        // abrir un proyecto concreto (accesos directos y pruebas de interfaz)
        i.getStringExtra(EXTRA_OPEN_PROJECT)?.let { id -> nav.home(); nav.go(Route.Editor(id)) }
        when (i.action) {
            Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { nav.incoming.value = listOf(it) }
            Intent.ACTION_SEND_MULTIPLE -> IntentCompat.getParcelableArrayListExtra(i, Intent.EXTRA_STREAM, Uri::class.java)?.let { nav.incoming.value = it }
            Intent.ACTION_VIEW -> i.data?.let { nav.incomingPackage.value = it }
        }
    }
}
