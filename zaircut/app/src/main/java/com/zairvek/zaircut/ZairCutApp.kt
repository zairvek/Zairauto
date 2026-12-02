package com.zairvek.zaircut

import android.app.Application

class ZairCutApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(val app: Application)
