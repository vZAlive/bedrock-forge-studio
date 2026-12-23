package com.bedrockforge.engine.pack

import com.bedrockforge.engine.json.JsonHelpers
import com.bedrockforge.engine.json.StrictJson
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.model.ProjectInfo
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.UUID

data class Conflict(
    val relativePath: String,
    val resolution: String
)

data class BuildResult(
    val outputDirectory: File,
    val files: List<String>,
    val conflicts: List<Conflict>,
    val generatedManifests: List<String>
)

/**
 * Pure file-system pack composition. Never overwrites an existing destination asset
 * unless the caller explicitly passes ConflictPolicy.REPLACE.
 */
object PackBuilder {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun build(
        projectDir: File,
        project: ProjectInfo,
        outputDir: File,
        manifestFormat: ManifestFormat = ManifestFormat.STABLE_V2,
        policy: ConflictPolicy = ConflictPolicy.FAIL
    ): BuildResult {
        val assetsDir = File(projectDir, "assets")
        if (!assetsDir.isDirectory) {
            throw IllegalArgumentException("Project assets directory is missing: $assetsDir")
        }
        if (outputDir.exists()) {
            val safeOut = outputDir.canonicalFile
            val safeAssets = assetsDir.canonicalFile
            if (safeOut == safeAssets || safeOut.startsWith(safeAssets.path + File.separator)) {
                throw IllegalArgumentException("Output directory cannot be inside project assets")
            }
        }
        outputDir.mkdirs()
        val conflicts = mutableListOf<Conflict>()

        val targetName = safeFolderName(project.displayName)
        val isAddon = project.packType == PackType.ADDON
        val rpRoot = if (isAddon) File(outputDir, "${targetName}_RP") else outputDir
        val bpRoot = if (isAddon) File(outputDir, "${targetName}_BP") else null
        rpRoot.mkdirs()
        bpRoot?.mkdirs()

        copyTree(assetsDir, rpRoot, policy, conflicts)

        val rpManifest = ManifestGenerator.generate(project, manifestFormat)
        writeIfAllowed(File(rpRoot, "manifest.json"), rpManifest.toByteArray(), policy, "manifest.json", conflicts)

        val iconSource = listOf(
            File(projectDir, "pack_icon.png"),
            File(assetsDir, "pack_icon.png")
        ).firstOrNull { it.isFile }
        if (iconSource != null) {
            writeIfAllowed(File(rpRoot, "pack_icon.png"), iconSource.readBytes(), policy, "pack_icon.png", conflicts)
        }

        val generated = mutableListOf("manifest.json")
        if (bpRoot != null) {
            val behaviorProject = project.copy(
                name = "${project.displayName} (Behavior)",
                packType = PackType.BEHAVIOR,
                headerUuid = project.behaviorHeaderUuid ?: UUID.randomUUID().toString(),
                moduleUuid = project.behaviorModuleUuid ?: UUID.randomUUID().toString(),
                dependencies = project.dependencies + com.bedrockforge.engine.model.PackDependency(
                    uuid = project.headerUuid,
                    version = project.version
                )
            )
            val bpManifest = ManifestGenerator.generateBehaviorManifest(behaviorProject, manifestFormat)
            writeIfAllowed(File(bpRoot, "manifest.json"), bpManifest.toByteArray(), policy, "manifest.json", conflicts)
            val bpAssets = File(projectDir, "behavior_assets")
            if (bpAssets.isDirectory) copyTree(bpAssets, bpRoot, policy, conflicts)
            generated += "${bpRoot.name}/manifest.json"
        }

        val files = outputDir.walkTopDown().filter { it.isFile }
            .map { it.relativeTo(outputDir).path.replace('\\', '/') }.sorted().toList()
        return BuildResult(outputDir, files, conflicts, generated)
    }

    fun packIconFallbackPng(): ByteArray {
        val size = 64
        val pixels = IntArray(size * size)
        for (y in 0 until size) {
            for (x in 0 until size) {
                val border = x < 4 || y < 4 || x >= size - 4 || y >= size - 4
                val t = (x + y).toFloat() / (size * 2)
                val r = (18 + (150 * t).toInt()).coerceIn(0, 255)
                val g = (24 + (90 * (1 - t)).toInt()).coerceIn(0, 255)
                val b = (45 + (180 * t).toInt()).coerceIn(0, 255)
                pixels[y * size + x] = if (border) (0xFF shl 24) or (0x22 shl 16) or (0xD3 shl 8) or 0xFF
                else (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return PngCodec.encode(pixels, size, size)
    }

    private fun writeIfAllowed(
        target: File,
        bytes: ByteArray,
        policy: ConflictPolicy,
        relativePath: String,
        conflicts: MutableList<Conflict>
    ) {
        if (target.exists()) {
            when (policy) {
                ConflictPolicy.FAIL -> throw IllegalStateException("Refusing to overwrite existing asset: $relativePath")
                ConflictPolicy.REPLACE -> conflicts += Conflict(relativePath, "replaced (explicit policy)")
                ConflictPolicy.RENAME -> {
                    val renamed = uniqueSibling(target)
                    conflicts += Conflict(relativePath, "renamed to ${renamed.name}")
                    renamed.parentFile?.mkdirs()
                    renamed.writeBytes(bytes)
                    return
                }
            }
        }
        target.parentFile?.mkdirs()
        target.writeBytes(bytes)
    }

    private fun copyTree(
        source: File,
        destination: File,
        policy: ConflictPolicy,
        conflicts: MutableList<Conflict>
    ) {
        source.walkTopDown().forEach { file ->
            if (file.isDirectory || file.name == "manifest.json" || file.name == "pack_icon.png") return@forEach
            val rel = file.relativeTo(source).path.replace('\\', '/')
            val safe = ArchiveUtil.sanitizePath(rel) ?: return@forEach
            writeIfAllowed(File(destination, safe), file.readBytes(), policy, safe, conflicts)
        }
    }

    private fun uniqueSibling(file: File): File {
        val name = file.nameWithoutExtension
        val ext = file.extension
        var i = 1
        while (true) {
            val candidate = File(file.parentFile, "${name}_$i${if (ext.isNotEmpty()) ".$ext" else ""}")
            if (!candidate.exists()) return candidate
            i++
        }
    }

    fun safeFolderName(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9 _-]"), "_").trim('_')
        return cleaned.ifBlank { "BedrockForgePack" }.take(60)
    }
}

/**
 * Registry of Bedrock JSON definitions that map texture paths to in-game names.
 * Stored in project/definitions/<relativePath> and merged at build time.
 */
object DefinitionStore {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    val MANAGED = listOf(
        "textures/item_texture.json",
        "textures/terrain_texture.json",
        "blocks.json",
        "sounds/sound_definitions.json",
        "textures/flipbook_textures.json"
    )

    fun initialContent(relativePath: String, packName: String): String = when (relativePath) {
        "textures/item_texture.json" -> {
            val root = JsonObject().apply {
                addProperty("resource_pack_name", packName)
                addProperty("texture_name", "atlas.items")
                add("texture_data", JsonObject())
            }
            gson.toJson(root) + "\n"
        }
        "textures/terrain_texture.json" -> {
            val root = JsonObject().apply {
                addProperty("resource_pack_name", packName)
                addProperty("texture_name", "atlas.terrain")
                add("texture_data", JsonObject())
            }
            gson.toJson(root) + "\n"
        }
        "blocks.json" -> {
            val root = JsonObject().apply { addProperty("format_version", "1.21.0") }
            gson.toJson(root) + "\n"
        }
        "sounds/sound_definitions.json" -> {
            val root = JsonObject().apply {
                addProperty("format_version", "1.14.0")
                add(" sound_definitions".trim(), JsonObject())
            }
            gson.toJson(root) + "\n"
        }
        "textures/flipbook_textures.json" -> "[]\n"
        else -> "{}\n"
    }

    fun loadOrCreate(projectDir: File, relativePath: String, packName: String): String {
        val file = File(File(projectDir, "definitions"), relativePath)
        return if (file.isFile) file.readText() else initialContent(relativePath, packName)
    }

    fun save(projectDir: File, relativePath: String, content: String) {
        if (StrictJson.check(content) != null) {
            throw IllegalArgumentException("Refusing to save invalid JSON in $relativePath")
        }
        val file = File(File(projectDir, "definitions"), relativePath)
        file.parentFile?.mkdirs()
        file.writeText(content)
    }

    fun mergeIntoAssets(projectDir: File) {
        val defs = File(projectDir, "definitions")
        if (!defs.isDirectory) return
        defs.walkTopDown().filter { it.isFile }.forEach { file ->
            val rel = file.relativeTo(defs).path.replace('\\', '/')
            val safe = ArchiveUtil.sanitizePath(rel) ?: return@forEach
            val target = File(File(projectDir, "assets"), safe)
            target.parentFile?.mkdirs()
            target.writeBytes(file.readBytes())
        }
    }

    fun registerItemTexture(json: String, shortName: String, texturePathNoExt: String): String {
        return registerAtlasEntry(json, "texture_data", shortName, texturePathNoExt)
    }

    fun registerTerrainTexture(json: String, shortName: String, texturePathNoExt: String): String {
        return registerAtlasEntry(json, "texture_data", shortName, texturePathNoExt)
    }

    fun registerBlockMapping(
        json: String,
        blockKey: String,
        textureSetName: String,
        sound: String? = null
    ): String {
        val root = JsonParser.parseString(json).asJsonObject
        val entry = JsonObject().apply {
            addProperty("textures", textureSetName)
            if (sound != null) addProperty("sound", sound)
        }
        root.add(blockKey, entry)
        return gson.toJson(root) + "\n"
    }

    fun registerSound(json: String, soundName: String, soundFilePathNoExt: String): String {
        val root = JsonParser.parseString(json).asJsonObject
        val defs = root.getAsJsonObject("sound_definitions") ?: JsonObject().also {
            root.add("sound_definitions", it)
        }
        val entry = JsonObject().apply {
            addProperty("category", "block")
            add("sounds", JsonArray().apply { add(soundFilePathNoExt) })
        }
        defs.add(soundName, entry)
        return gson.toJson(root) + "\n"
    }

    private fun registerAtlasEntry(json: String, section: String, key: String, textureRef: String): String {
        val root = JsonParser.parseString(json).asJsonObject
        val table = root.getAsJsonObject(section) ?: JsonObject().also { root.add(section, it) }
        val entry = JsonObject().apply { addProperty("textures", textureRef) }
        table.add(key, entry)
        return gson.toJson(root) + "\n"
    }

    fun listAtlasReferences(json: String): List<String> {
        val root = JsonParser.parseString(json).asJsonObject
        val table = JsonHelpers.obj(root, "texture_data") ?: return emptyList()
        val refs = mutableListOf<String>()
        table.entrySet().forEach { (_, value) ->
            val tex = value.asJsonObject?.get("textures") ?: return@forEach
            if (tex.isJsonPrimitive && tex.asJsonPrimitive.isString) {
                refs += tex.asString
            } else if (tex.isJsonArray) {
                tex.asJsonArray.forEach { frame ->
                    if (frame.isJsonPrimitive && frame.asJsonPrimitive.isString) refs += frame.asString
                    else if (frame.isJsonObject) {
                        JsonHelpers.string(frame.asJsonObject, "path")?.let { refs += it }
                    }
                }
            } else if (tex.isJsonObject) {
                JsonHelpers.string(tex.asJsonObject, "path")?.let { refs += it }
            }
        }
        return refs
    }
}
