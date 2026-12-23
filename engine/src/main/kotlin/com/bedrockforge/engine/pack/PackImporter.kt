package com.bedrockforge.engine.pack

import com.bedrockforge.engine.json.JsonHelpers
import com.bedrockforge.engine.json.StrictJson
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.AssetEntry
import com.google.gson.JsonParser
import java.io.File

data class ImportedPack(
    val name: String,
    val description: String,
    val version: List<Int>,
    val minEngineVersion: List<Int>,
    val headerUuid: String?,
    val root: File,
    val assets: List<AssetEntry>,
    val licenseText: String?,
    val attribution: String?,
    val warnings: List<String>
)

object PackImporter {
    private val LICENSE_NAMES = listOf("license", "licence", "notice", "credits", "attribution", "copyright")

    fun importArchive(archive: File, workingDir: File): ImportedPack {
        require(archive.isFile) { "Archive not found" }
        val safeName = PackBuilder.safeFolderName(archive.nameWithoutExtension)
        val root = File(workingDir, safeName)
        if (root.exists()) root.deleteRecursively()
        root.mkdirs()
        val extracted = ArchiveUtil.extractAll(archive, root)
        return index(root, extracted, archive.nameWithoutExtension)
    }

    fun index(root: File, relativePaths: List<String>, fallbackName: String): ImportedPack {
        val warnings = mutableListOf<String>()
        val manifestRel = relativePaths.firstOrNull { it == "manifest.json" || it.endsWith("/manifest.json") }
        var name = fallbackName
        var description = ""
        var version = listOf(1, 0, 0)
        var minEngine = listOf(1, 21, 0)
        var uuid: String? = null
        if (manifestRel != null) {
            val text = File(root, manifestRel).readText(Charsets.UTF_8)
            if (StrictJson.check(text) == null) {
                val obj = JsonParser.parseString(text).asJsonObject
                val header = JsonHelpers.obj(obj, "header")
                name = JsonHelpers.string(header, "name") ?: name
                description = JsonHelpers.string(header, "description") ?: ""
                uuid = JsonHelpers.string(header, "uuid")
                val v = JsonHelpers.versionArray(header?.get("version"))
                if (v != null) version = v
                val me = JsonHelpers.versionArray(header?.get("min_engine_version"))
                if (me != null) minEngine = me
            } else warnings += "manifest.json contains invalid JSON"
        } else warnings += "No manifest.json found — archive may be a backup or plain texture folder"

        val licenseFile = relativePaths.firstOrNull { rel ->
            LICENSE_NAMES.any { word -> File(rel).name.lowercase().contains(word) }
        }
        val licenseText = licenseFile?.let { runCatching { File(root, it).readText(Charsets.UTF_8).take(4000) }.getOrNull() }
        val attribution = buildString {
            if (!licenseFile.isNullOrBlank()) append("Source file: $licenseFile\n")
            if (!licenseText.isNullOrBlank()) append(licenseText)
        }.trim().takeIf { it.isNotBlank() }

        val assets = relativePaths.mapNotNull { rel -> classify(rel, root, name, attribution) }
        return ImportedPack(name, description, version, minEngine, uuid, root, assets, licenseText, attribution, warnings)
    }

    private fun classify(
        rel: String, root: File, sourcePack: String, attribution: String?
    ): AssetEntry? {
        val lower = rel.lowercase()
        if (lower.endsWith(".json") || lower.endsWith(".txt") || lower.endsWith(".md") || lower.endsWith(".lang")) return null
        val ext = lower.substringAfterLast('.')
        val category = when {
            lower.startsWith("textures/environment/") || lower.contains("cubemap") -> AssetCategory.SKY
            lower.startsWith("textures/blocks/") -> AssetCategory.BLOCK
            lower.startsWith("textures/items/") -> AssetCategory.ITEM
            lower.startsWith("textures/ui/") || lower.startsWith("textures/gui/") -> AssetCategory.UI
            lower.startsWith("textures/entity/") -> AssetCategory.ENTITY
            lower.startsWith("sounds/") -> AssetCategory.SOUND
            lower.startsWith("textures/") -> AssetCategory.OTHER
            else -> return null
        }
        val file = File(root, rel)
        var width = 0; var height = 0
        if (ext == "png") {
            runCatching { PngCodec.decode(file.readBytes()) }.onSuccess {
                width = it.width; height = it.height
            }
        }
        return AssetEntry(
            name = file.nameWithoutExtension,
            category = category,
            relativePath = rel,
            sourcePath = file.absolutePath,
            format = ext,
            width = width,
            height = height,
            sourcePack = sourcePack,
            license = attribution?.take(200),
            attribution = attribution
        )
    }

    fun extractSelected(pack: ImportedPack, selected: List<String>, destination: File): List<String> {
        val copied = mutableListOf<String>()
        selected.forEach { rel ->
            val src = File(pack.root, rel)
            if (!src.isFile) return@forEach
            val dst = File(destination, rel)
            dst.parentFile?.mkdirs()
            src.copyTo(dst, overwrite = false)
            copied += rel
        }
        if (pack.attribution != null && copied.isNotEmpty()) {
            val notice = File(destination, "ATTRIBUTION.txt")
            if (!notice.exists()) notice.writeText(
                "Assets extracted from: ${pack.name}\n\n${pack.attribution}\n"
            )
        }
        return copied
    }
}
