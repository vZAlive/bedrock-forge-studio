package com.bedrockforge.studio.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf

sealed class Screen(val route: String) {
    data object Dashboard : Screen("dashboard")
    data object Projects : Screen("projects")
    data class ProjectDetail(val projectId: String) : Screen("project/$projectId")
    data object AssetLibrary : Screen("library")
    data class SkyStudio(val projectId: String) : Screen("sky/$projectId")
    data class ItemStudio(val projectId: String) : Screen("items/$projectId")
    data class BlockStudio(val projectId: String) : Screen("blocks/$projectId")
    data class TextureEditor(val projectId: String, val relativePath: String?) : Screen("editor/$projectId")
    data class UiStudio(val projectId: String) : Screen("ui/$projectId")
    data class SoundStudio(val projectId: String) : Screen("sound/$projectId")
    data object ReferenceStudio : Screen("reference")
    data class Validation(val projectId: String) : Screen("validation/$projectId")
    data object Settings : Screen("settings")
    data object Shot : Screen("shot")
}

class AppNavigator {
    val stack = mutableStateListOf<Screen>(Screen.Dashboard)
    val current: Screen get() = stack.last()
    val toast = mutableStateOf<String?>(null)

    fun push(screen: Screen) {
        if (screen != current) stack.add(screen)
    }

    fun pop(): Boolean {
        if (stack.size > 1) { stack.removeAt(stack.lastIndex); return true }
        return false
    }

    fun goRoot(screen: Screen) {
        stack.clear()
        stack.add(screen)
    }

    fun notify(message: String) {
        toast.value = message
    }

    fun clearToast() { toast.value = null }
}
