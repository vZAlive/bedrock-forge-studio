package com.bedrockforge.engine.pack

import com.bedrockforge.engine.model.PackType
import com.bedrockforge.engine.model.ProjectInfo
import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import java.util.UUID

enum class ManifestFormat(val formatVersion: Int, val experimental: Boolean) {
    STABLE_V2(2, false),
    PREVIEW_V3(3, true)
}

object ManifestGenerator {
    private val gson = GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create()

    fun generate(
        project: ProjectInfo,
        format: ManifestFormat = ManifestFormat.STABLE_V2,
        descriptionOverride: String? = null
    ): String {
        val root = JsonObject()
        root.addProperty("format_version", format.formatVersion)

        val header = JsonObject().apply {
            addProperty("name", project.displayName)
            addProperty("description", descriptionOverride ?: project.description)
            addProperty("uuid", project.headerUuid)
            addVersion("version", project.version, format)
            addVersion("min_engine_version", project.targetVersion.array, format)
        }
        root.add("header", header)

        val modules = JsonArray()
        modules.add(JsonObject().apply {
            addProperty("description", project.description.ifBlank { project.displayName })
            addProperty("type", "resources")
            addProperty("uuid", project.moduleUuid)
            addVersion("version", project.version, format)
        })

        if (project.packType == PackType.BEHAVIOR) {
            modules.add(JsonObject().apply {
                addProperty("description", project.description.ifBlank { project.displayName })
                addProperty("type", "data")
                addProperty("uuid", project.behaviorModuleUuid ?: UUID.randomUUID().toString())
                addVersion("version", project.version, format)
            })
        }
        root.add("modules", modules)

        if (project.dependencies.isNotEmpty()) {
            val deps = JsonArray()
            project.dependencies.forEach { dep ->
                deps.add(JsonObject().apply {
                    addProperty("uuid", dep.uuid)
                    addVersion("version", dep.version, format)
                })
            }
            root.add("dependencies", deps)
        }

        return gson.toJson(root) + "\n"
    }

    fun generateBehaviorManifest(
        project: ProjectInfo,
        format: ManifestFormat = ManifestFormat.STABLE_V2
    ): String {
        val root = JsonObject()
        root.addProperty("format_version", format.formatVersion)
        val header = JsonObject().apply {
            addProperty("name", "${project.displayName} (Behavior)")
            addProperty("description", project.description)
            addProperty("uuid", project.behaviorHeaderUuid ?: UUID.randomUUID().toString())
            addVersion("version", project.version, format)
            addVersion("min_engine_version", project.targetVersion.array, format)
        }
        root.add("header", header)
        val modules = JsonArray()
        modules.add(JsonObject().apply {
            addProperty("description", "Behavior definitions for ${project.displayName}")
            addProperty("type", "data")
            addProperty("uuid", project.behaviorModuleUuid ?: UUID.randomUUID().toString())
            addVersion("version", project.version, format)
        })
        root.add("modules", modules)
        if (project.dependencies.isNotEmpty()) {
            val deps = JsonArray()
            project.dependencies.forEach { dep ->
                deps.add(JsonObject().apply {
                    addProperty("uuid", dep.uuid)
                    addVersion("version", dep.version, format)
                })
            }
            root.add("dependencies", deps)
        }
        return gson.toJson(root) + "\n"
    }

    private fun JsonObject.addVersion(key: String, parts: List<Int>, format: ManifestFormat) {
        if (format == ManifestFormat.PREVIEW_V3) {
            addProperty(key, parts.joinToString("."))
        } else {
            add(key, JsonArray().apply { parts.forEach { add(it) } })
        }
    }

    fun isValidUuid(value: String): Boolean = UUID_REGEX.matches(value)

    private val UUID_REGEX = Regex(
        "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$"
    )
}
