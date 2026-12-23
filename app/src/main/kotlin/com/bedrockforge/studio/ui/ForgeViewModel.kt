package com.bedrockforge.studio.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.model.ProjectInfo
import com.bedrockforge.engine.pack.ManifestFormat
import com.bedrockforge.studio.core.AppContainer
import com.bedrockforge.studio.core.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class ForgeViewModel(app: Application) : AndroidViewModel(app) {
    val container: AppContainer = (app as com.bedrockforge.studio.BedrockForgeApp).container
    val appContext: Context get() = getApplication()
    val settings = mutableStateOf(container.settings.load())
    val projects = mutableStateOf<List<ProjectInfo>>(emptyList())
    val assetCountByProject = mutableStateOf<Map<String, Int>>(emptyMap())
    val library = mutableStateOf(container.library.list())

    init { refresh() }

    fun refresh() {
        val list = container.projects.list()
        projects.value = list
        assetCountByProject.value = list.associate { it.id to container.projects.assetCount(it.id) }
        library.value = container.library.list()
        settings.value = container.settings.load()
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settings.value = container.settings.update(transform)
    }

    fun createProject(
        name: String, description: String, packType: PackType, version: MinecraftVersion
    ): ProjectInfo = container.projects.create(name, description, packType, version).also { refresh() }

    fun deleteProject(id: String) {
        container.projects.delete(id)
        refresh()
    }

    fun loadProject(id: String): ProjectInfo? = container.projects.load(id)

    fun readBytes(context: Context, uri: Uri): ByteArray =
        context.contentResolver.openInputStream(uri).use { it?.readBytes() ?: throw IllegalStateException("Cannot read file") }

    suspend fun importIntoProject(
        context: Context,
        uri: Uri,
        projectId: String,
        category: AssetCategory,
        subFolder: String = "",
        customPath: String? = null,
        policy: ConflictPolicy = ConflictPolicy.RENAME
    ) = withContext(Dispatchers.IO) {
        val name = com.bedrockforge.studio.core.DocumentPicker.fileName(context, uri)
        val bytes = readBytes(context, uri)
        val rel = customPath ?: container.projects.defaultPathFor(category, name, subFolder)
        container.projects.importBytes(projectId, rel, bytes, policy).also { refresh() }
    }

    suspend fun importIntoLibrary(
        context: Context,
        uri: Uri,
        category: AssetCategory,
        sourcePack: String? = null
    ) = withContext(Dispatchers.IO) {
        val name = com.bedrockforge.studio.core.DocumentPicker.fileName(context, uri)
        val ext = name.substringAfterLast('.').lowercase()
        require(com.bedrockforge.studio.core.AssetLibraryRepository.supportedImport(ext)) {
            "Unsupported asset format: .$ext"
        }
        val bytes = readBytes(context, uri)
        container.library.add(
            displayName = name.substringBeforeLast('.'),
            bytes = bytes,
            category = category,
            ext = ext,
            sourcePack = sourcePack
        ).also { refresh() }
    }

    fun manifestFormat(): ManifestFormat = settings.value.manifestFormat
}
