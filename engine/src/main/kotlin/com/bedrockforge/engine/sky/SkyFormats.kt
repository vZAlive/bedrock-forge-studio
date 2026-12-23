package com.bedrockforge.engine.sky

import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.version.VersionCompatibility

enum class SkyFormat(val id: String, val label: String, val minVersion: MinecraftVersion) {
    OVERWORLD_CUBEMAP("overworld_cubemap", "Overworld Cubemap (6 faces)", MinecraftVersion(1, 16, 0)),
    ENVIRONMENT_ONLY("environment_only", "Sun / Moon / Stars / Clouds only", MinecraftVersion(1, 16, 0));

    val directory: String get() = "textures/environment/overworld_cubemap"

    val faceNames: List<String> get() = listOf(
        "cubemap_0.png", "cubemap_1.png", "cubemap_2.png",
        "cubemap_3.png", "cubemap_4.png", "cubemap_5.png"
    )

    val faceDescriptions: List<String> get() = listOf(
        "South (+Z)", "East (+X)", "North (-Z)", "West (-X)", "Up (Zenith)", "Down (Nadir)"
    )

    companion object {
        fun detect(paths: List<String>): SkyFormat {
            if (paths.any { it.contains("overworld_cubemap", ignoreCase = true) || it.contains("cubemap_", ignoreCase = true) }) {
                return OVERWORLD_CUBEMAP
            }
            return ENVIRONMENT_ONLY
        }

        fun structureFor(format: SkyFormat, targetVersion: MinecraftVersion): SkyStructure {
            val check = VersionCompatibility.check("overworld_cubemap", targetVersion)
            return SkyStructure(
                format = format,
                requiredFiles = if (format == OVERWORLD_CUBEMAP) format.faceNames.map { "${format.directory}/$it" } else emptyList(),
                optionalFiles = listOf(
                    "textures/environment/sun.png",
                    "textures/environment/sun_vv.png",
                    "textures/environment/moon.png",
                    "textures/environment/stars.png",
                    "textures/environment/clouds.png"
                ),
                supported = check.supported,
                compatibilityNotes = buildList {
                    addAll(check.issues)
                    if (check.note.isNotBlank()) add(check.note)
                    if (format == OVERWORLD_CUBEMAP) {
                        add("Face order: 0=South, 1=East, 2=North, 3=West, 4=Up, 5=Down.")
                        add("All faces must be square and equal resolution (128x128, 256x256 or 512x512 recommended).")
                    }
                }
            )
        }
    }

    data class SkyStructure(
        val format: SkyFormat,
        val requiredFiles: List<String>,
        val optionalFiles: List<String>,
        val supported: Boolean,
        val compatibilityNotes: List<String>
    )
}
