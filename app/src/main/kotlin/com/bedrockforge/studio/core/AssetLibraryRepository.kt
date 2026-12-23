package com.bedrockforge.studio.core

import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.AssetEntry
import com.bedrockforge.engine.pack.ArchiveUtil
import com.bedrockforge.engine.pack.PackImporter
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.engine.pack.PngCodec
import com.google.gson.GsonBuilder
import java.io.File
import java.util.UUID

data class LibraryIndex(val entries: List<AssetEntry> = emptyList())

class AssetLibraryRepository(private val baseDir: File) {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val assetsDir = File(baseDir, "library").apply { mkdirs() }
    private val indexFile = File(assetsDir, "index.json")
    private val importsDir = File(assetsDir, "imports").apply { mkdirs() }

    fun list(): List<AssetEntry> {
        if (!indexFile.isFile) return emptyList()
        return runCatching {
            gson.fromJson(indexFile.readText(), LibraryIndex::class.java).entries
        }.getOrDefault(emptyList()).sortedByDescending { it.addedAt }
    }

    private fun save(entries: List<AssetEntry>) {
        indexFile.writeText(gson.toJson(LibraryIndex(entries)))
    }

    fun add(
        displayName: String,
        bytes: ByteArray,
        category: AssetCategory,
        ext: String,
        subFolder: String = "",
        sourcePack: String? = null,
        license: String? = null,
        attribution: String? = null
    ): AssetEntry {
        val id = UUID.randomUUID().toString()
        val safeName = displayName.trim().replace(Regex("[^A-Za-z0-9 _.-]"), "_").ifBlank { "asset" }
        val folder = File(assetsDir, "files/$id").apply { mkdirs() }
        val file = File(folder, "$safeName.$ext")
        file.writeBytes(bytes)
        var w = 0; var h = 0
        if (ext.equals("png", ignoreCase = true)) {
            runCatching { PngCodec.decode(bytes) }.onSuccess { w = it.width; h = it.height }
        }
        val rel = if (subFolder.isNotBlank()) "$subFolder/$safeName.$ext" else "$safeName.$ext"
        val entry = AssetEntry(
            id = id,
            name = safeName,
            category = category,
            relativePath = rel,
            sourcePath = file.absolutePath,
            format = ext.lowercase(),
            width = w,
            height = h,
            sourcePack = sourcePack,
            license = license?.take(400),
            attribution = attribution
        )
        save(list() + entry)
        return entry
    }

    fun rename(id: String, newName: String): AssetEntry? {
        val entries = list().toMutableList()
        val idx = entries.indexOfFirst { it.id == id }
        if (idx < 0) return null
        val clean = newName.trim().replace(Regex("[^A-Za-z0-9 _.-]"), "_").ifBlank { return null }
        val old = entries[idx]
        val oldFile = File(old.sourcePath)
        val newFile = File(oldFile.parentFile, "$clean.${old.format}")
        if (oldFile.isFile && oldFile != newFile) oldFile.renameTo(newFile)
        val updated = old.copy(
            name = clean,
            relativePath = old.relativePath.substringBeforeLast('/').let { dir ->
                if (dir.isBlank()) "$clean.${old.format}" else "$dir/$clean.${old.format}"
            },
            sourcePath = newFile.absolutePath
        )
        entries[idx] = updated
        save(entries)
        return updated
    }

    fun delete(id: String): Boolean {
        val entries = list().toMutableList()
        val entry = entries.firstOrNull { it.id == id } ?: return false
        File(entry.sourcePath).parentFile?.deleteRecursively()
        entries.removeAll { it.id == id }
        save(entries)
        return true
    }

    fun fileFor(entry: AssetEntry): File? = File(entry.sourcePath).takeIf { it.isFile }

    fun importPackArchive(archive: File): com.bedrockforge.engine.pack.ImportedPack {
        val target = File(importsDir, "${System.currentTimeMillis()}_${archive.nameWithoutExtension}")
        return PackImporter.importArchive(archive, target)
    }

    fun rootForImportedPack(): File = File(assetsDir, "extracted").apply { mkdirs() }

    fun starterDefinitions(): List<String> = DefinitionStore.MANAGED

    companion object {
        fun categorize(relativePath: String, ext: String): AssetCategory = when {
            relativePath.contains("cubemap", ignoreCase = true) || relativePath.contains("environment/", ignoreCase = true) -> AssetCategory.SKY
            relativePath.contains("blocks/", ignoreCase = true) -> AssetCategory.BLOCK
            relativePath.contains("items/", ignoreCase = true) -> AssetCategory.ITEM
            relativePath.contains("ui/", ignoreCase = true) || relativePath.contains("gui/", ignoreCase = true) -> AssetCategory.UI
            relativePath.contains("entity/", ignoreCase = true) -> AssetCategory.ENTITY
            ext in setOf("ogg", "wav", "mp3") || relativePath.contains("sounds/", ignoreCase = true) -> AssetCategory.SOUND
            else -> AssetCategory.OTHER
        }

        fun supportedImport(ext: String): Boolean =
            ext in setOf("png", "jpg", "jpeg", "webp", "ogg", "wav", "zip", "mcpack", "mcaddon")
    }
}
