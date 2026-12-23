package com.bedrockforge.studio

import android.app.Application
import com.bedrockforge.studio.core.AppContainer

class BedrockForgeApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
