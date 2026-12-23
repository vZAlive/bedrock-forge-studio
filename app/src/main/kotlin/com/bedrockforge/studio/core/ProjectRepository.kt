package com.bedrockforge.studio.core

import com.bedrockforge.engine.imaging.ImageMath
import com.bedrockforge.engine.model.AssetCategory
import com.bedrockforge.engine.model.AssetEntry
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.model.ProjectInfo
import com.bedrockforge.engine.model.ValidationReport
import com.bedrockforge.engine.pack.ArchiveUtil
import com.bedrockforge.engine.pack.BuildResult
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.engine.pack.ManifestFormat
import com.bedrockforge.engine.pack.PackBuilder
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.validation.PackValidator
import com.google.gson.GsonBuilder
import java.io.File
import java.util.UUID

data class ImportOutcome(
    val relativePath: String,
    val width: Int = 0,
    val height: Int = 0,
    val renamedFrom: String? = null
)

class ProjectRepository(private val baseDir: File) {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()
    private val projectsDir = File(baseDir, "projects").apply { mkdirs() }

    fun projectDir(id: String): File = File(projectsDir, id)
    private fun metaFile(id: String): File = File(projectDir(id), "project.json")

    fun list(): List<ProjectInfo> = projectsDir.listFiles()
        ?.filter { it.isDirectory && File(it, "project.json").isFile }
        ?.mapNotNull { runCatching { gson.fromJson(File(it, "project.json").readText(), ProjectInfo::class.java) }.getOrNull() }
        ?.sortedByDescending { it.modifiedAt }
        ?: emptyList()

    fun create(
        name: String,
        description: String,
        packType: PackType,
        targetVersion: MinecraftVersion,
        generateIcon: Boolean = true
    ): ProjectInfo {
        val info = ProjectInfo(
            name = name.trim().ifBlank { "Untitled Pack" },
            description = description.trim(),
            packType = packType,
            targetVersion = targetVersion,
            behaviorHeaderUuid = if (packType == PackType.ADDON || packType == PackType.BEHAVIOR) UUID.randomUUID().toString() else null,
            behaviorModuleUuid = if (packType == PackType.ADDON || packType == PackType.BEHAVIOR) UUID.randomUUID().toString() else null
        )
        val dir = projectDir(info.id)
        File(dir, "assets").mkdirs()
        File(dir, "definitions").mkdirs()
        File(dir, "behavior_assets").mkdirs()
        File(dir, "imports").mkdirs()
        if (generateIcon) {
            val icon = PackBuilder.packIconFallbackPng()
            File(dir, "pack_icon.png").writeBytes(icon)
        }
        DefinitionStore.MANAGED.forEach { path ->
            val content = DefinitionStore.initialContent(path, info.displayName)
            File(File(dir, "definitions"), path).apply {
                parentFile?.mkdirs()
                if (!exists()) writeText(content)
            }
        }
        save(info)
        return info
    }

    fun load(id: String): ProjectInfo? {
        val f = metaFile(id)
        if (!f.isFile) return null
        return runCatching { gson.fromJson(f.readText(), ProjectInfo::class.java) }.getOrNull()
    }

    fun save(info: ProjectInfo): ProjectInfo {
        val updated = info.copy(modifiedAt = System.currentTimeMillis() / 1000)
        metaFile(updated.id).writeText(gson.toJson(updated))
        return updated
    }

    fun delete(id: String): Boolean = projectDir(id).deleteRecursively()

    fun assetCount(id: String): Int =
        File(projectDir(id), "assets").walkTopDown().filter { it.isFile }.count()

    fun listAssets(id: String): List<AssetEntry> {
        val root = File(projectDir(id), "assets")
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown().filter { it.isFile && it.name != "manifest.json" }.map { file ->
            val rel = file.relativeTo(root).path.replace('\\', '/')
            val ext = file.extension.lowercase()
            var w = 0; var h = 0
            if (ext == "png") {
                runCatching { PngCodec.decode(file.readBytes()) }.onSuccess { w = it.width; h = it.height }
            }
            AssetEntry(
                name = file.nameWithoutExtension,
                category = categorizePath(rel),
                relativePath = rel,
                sourcePath = file.absolutePath,
                format = ext,
                width = w,
                height = h
            )
        }.sortedBy { it.relativePath }.toList()
    }

    fun categorizePath(rel: String): AssetCategory = when {
        rel.contains("overworld_cubemap") || rel.startsWith("textures/environment/") -> AssetCategory.SKY
        rel.startsWith("textures/blocks/") -> AssetCategory.BLOCK
        rel.startsWith("textures/items/") -> AssetCategory.ITEM
        rel.startsWith("textures/ui/") || rel.startsWith("textures/gui/") -> AssetCategory.UI
        rel.startsWith("textures/entity/") -> AssetCategory.ENTITY
        rel.startsWith("sounds/") -> AssetCategory.SOUND
        else -> AssetCategory.OTHER
    }

    fun defaultPathFor(category: AssetCategory, fileName: String, subFolder: String = ""): String {
        val clean = sanitizeFileName(fileName)
        val dir = if (subFolder.isNotBlank()) "${category.defaultDirectory}/${sanitizeFileName(subFolder)}" else category.defaultDirectory
        return "$dir/$clean"
    }

    fun sanitizeFileName(raw: String): String {
        val name = raw.substringBeforeLast('.').trim().replace(Regex("[^A-Za-z0-9 _.-]"), "_").trim('_')
        val ext = raw.substringAfterLast('.', "").lowercase().replace(Regex("[^a-z0-9]"), "")
        val safeName = name.ifBlank { "asset" }
        return if (ext.isNotEmpty()) "$safeName.$ext" else safeName
    }

    fun importBytes(
        projectId: String,
        relativePath: String,
        bytes: ByteArray,
        policy: ConflictPolicy = ConflictPolicy.RENAME
    ): ImportOutcome {
        val safe = ArchiveUtil.sanitizePath(relativePath)
            ?: throw IllegalArgumentException("Invalid asset path: $relativePath")
        val dir = projectDir(projectId)
        val target = File(File(dir, "assets"), safe)
        if (target.exists()) {
            when (policy) {
                ConflictPolicy.FAIL -> throw IllegalStateException("Asset already exists: $safe")
                ConflictPolicy.REPLACE -> {}
                ConflictPolicy.RENAME -> {
                    val ext = target.extension
                    val base = target.nameWithoutExtension
                    var i = 1
                    var candidate: File
                    do {
                        candidate = File(target.parentFile, "${base}_$i${if (ext.isNotEmpty()) ".$ext" else ""}")
                        i++
                    } while (candidate.exists())
                    target.parentFile?.mkdirs()
                    candidate.writeBytes(bytes)
                    val (w, h) = imageDimensions(candidate, bytes)
                    return ImportOutcome(
                        candidate.relativeTo(File(dir, "assets")).path.replace('\\', '/'),
                        w, h, renamedFrom = safe
                    )
                }
            }
        }
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
        val dims = imageDimensions(target, bytes)
        return ImportOutcome(safe, dims.first, dims.second)
    }

    private fun imageDimensions(file: File, bytes: ByteArray): Pair<Int, Int> {
        if (!file.extension.equals("png", ignoreCase = true)) return 0 to 0
        return runCatching {
            val img = PngCodec.decode(bytes)
            img.width to img.height
        }.getOrDefault(0 to 0)
    }

    fun deleteAsset(projectId: String, relativePath: String): Boolean {
        val safe = ArchiveUtil.sanitizePath(relativePath) ?: return false
        return File(File(projectDir(projectId), "assets"), safe).delete()
    }

    fun setIcon(projectId: String, pngBytes: ByteArray) {
        val img = PngCodec.decode(pngBytes)
        require(img.width == img.height) { "Pack icon must be square" }
        File(projectDir(projectId), "pack_icon.png").writeBytes(pngBytes)
    }

    fun readDefinition(projectId: String, relativePath: String): String =
        DefinitionStore.loadOrCreate(projectDir(projectId), relativePath, load(projectId)?.displayName ?: "Pack")

    fun saveDefinition(projectId: String, relativePath: String, content: String) =
        DefinitionStore.save(projectDir(projectId), relativePath, content)

    fun buildPack(
        projectId: String,
        format: ManifestFormat = ManifestFormat.STABLE_V2,
        policy: ConflictPolicy = ConflictPolicy.REPLACE,
        outputDir: File
    ): BuildResult {
        val dir = projectDir(projectId)
        DefinitionStore.mergeIntoAssets(dir)
        val info = load(projectId) ?: throw IllegalArgumentException("Project not found")
        return PackBuilder.build(dir, info, outputDir, format, policy)
    }

    fun validate(projectId: String): ValidationReport {
        buildPack(projectId, outputDir = File(projectDir(projectId), ".validation_stage"), policy = ConflictPolicy.REPLACE)
        return PackValidator.validate(File(projectDir(projectId), ".validation_stage"))
    }

    fun clearValidationStage(projectId: String) {
        File(projectDir(projectId), ".validation_stage").deleteRecursively()
    }

    fun packFile(projectId: String, relativePath: String): File? {
        val safe = ArchiveUtil.sanitizePath(relativePath) ?: return null
        val f = File(File(projectDir(projectId), "assets"), safe)
        return f.takeIf { it.isFile }
    }
}
