package com.bedrockforge.studio.core

import android.content.Context
import java.io.File

class AppContainer(context: Context) {
    private val root = File(context.filesDir, "bfs").apply { mkdirs() }
    val settings = SettingsStore(context)
    val projects = ProjectRepository(root)
    val library = AssetLibraryRepository(root)
    val references = ReferenceRepository(root)
    val exporter = Exporter(context, projects)
    private var hapticsInstance: Haptics? = null

    fun haptics(context: Context): Haptics {
        if (hapticsInstance == null) hapticsInstance = Haptics(context) { settings.load().haptics }
        return hapticsInstance!!
    }
}
