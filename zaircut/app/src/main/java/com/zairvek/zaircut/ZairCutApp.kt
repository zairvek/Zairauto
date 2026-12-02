package com.zairvek.zaircut

import android.app.Application
import com.zairvek.zaircut.data.MediaImporter
import com.zairvek.zaircut.data.ProjectStore
import com.zairvek.zaircut.data.SecretStore
import com.zairvek.zaircut.data.SettingsRepo
import com.zairvek.zaircut.data.UserLibrary
import com.zairvek.zaircut.engine.Thumbnails
import com.zairvek.zaircut.engine.Waveforms

class ZairCutApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.zairvek.zaircut.data.DiagLog.init(this)
        container = AppContainer(this)
    }
}

/** Dependencias de la app (inyección manual, sin frameworks). */
class AppContainer(val app: Application) {
    val projects = ProjectStore(app)
    val importer = MediaImporter(app)
    val settings = SettingsRepo(app)
    val secrets = SecretStore(app)
    val thumbnails = Thumbnails(app)
    val waveforms = Waveforms(app)
    val library = UserLibrary(app)
}
