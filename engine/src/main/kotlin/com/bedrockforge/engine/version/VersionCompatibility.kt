package com.bedrockforge.engine.version

import com.bedrockforge.engine.model.MinecraftVersion

data class FeatureSpec(
    val id: String,
    val label: String,
    val minVersion: MinecraftVersion,
    val maxVersion: MinecraftVersion? = null,
    val requiredFiles: List<String> = emptyList(),
    val supportedFormats: List<String> = emptyList(),
    val experimental: Boolean = false,
    val limitations: String = ""
)

object VersionCompatibility {
    val FEATURES = listOf(
        FeatureSpec(
            id = "manifest_v2",
            label = "Manifest format 2",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("manifest.json"),
            supportedFormats = listOf("JSON with [major,minor,patch] version arrays"),
            limitations = "Stable and recommended for maximum device compatibility."
        ),
        FeatureSpec(
            id = "manifest_v3",
            label = "Manifest format 3",
            minVersion = MinecraftVersion(1, 21, 50),
            requiredFiles = listOf("manifest.json"),
            supportedFormats = listOf("JSON with SemVer version strings"),
            experimental = true,
            limitations = "Listed as preview in current Creator documentation; older clients reject SemVer strings."
        ),
        FeatureSpec(
            id = "overworld_cubemap",
            label = "Overworld custom sky cubemap",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf(
                "textures/environment/overworld_cubemap/cubemap_0.png",
                "textures/environment/overworld_cubemap/cubemap_5.png"
            ),
            supportedFormats = listOf("6 square PNG faces cubemap_0..5.png (0 S, 1 E, 2 N, 3 W, 4 Up, 5 Down)"),
            limitations = "Bedrock renders one static sky for day and night; all 6 faces are required for a seamless cube."
        ),
        FeatureSpec(
            id = "environment_textures",
            label = "Sun, moon, stars and clouds",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("textures/environment/sun.png"),
            supportedFormats = listOf("PNG with transparency (sun.png, moon.png, stars.png, clouds.png)")
        ),
        FeatureSpec(
            id = "item_texture_atlas",
            label = "Item texture atlas",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("textures/item_texture.json"),
            supportedFormats = listOf("JSON texture_data mapping to textures/items/*.png or frame arrays")
        ),
        FeatureSpec(
            id = "terrain_texture_atlas",
            label = "Terrain texture atlas",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("textures/terrain_texture.json"),
            supportedFormats = listOf("JSON texture_data mapping to textures/blocks/*.png")
        ),
        FeatureSpec(
            id = "blocks_json",
            label = "Block face mapping (blocks.json)",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("blocks.json"),
            supportedFormats = listOf("JSON with format_version and namespace:block entries")
        ),
        FeatureSpec(
            id = "custom_items_attachables",
            label = "Custom items and attachables (behavior pack required)",
            minVersion = MinecraftVersion(1, 20, 0),
            requiredFiles = listOf("items/<name>.json", "attachables/<name>.json"),
            experimental = true,
            limitations = "A resource-pack texture alone cannot create a functional custom item. A behavior pack with item/attachable definitions is required."
        ),
        FeatureSpec(
            id = "sound_definitions",
            label = "Custom sound definitions",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("sounds/sound_definitions.json"),
            supportedFormats = listOf("OGG Vorbis or WAV referenced from sounds/")
        ),
        FeatureSpec(
            id = "hud_ui",
            label = "HUD and UI textures",
            minVersion = MinecraftVersion(1, 16, 0),
            requiredFiles = listOf("textures/ui/*.png"),
            limitations = "Simple icon swaps are texture-only; layout/behavior changes require _ui_defs.json and JSON UI tree edits."
        )
    )

    fun feature(id: String): FeatureSpec? = FEATURES.firstOrNull { it.id == id }

    fun check(id: String, version: MinecraftVersion): CompatibilityResult {
        val spec = feature(id) ?: return CompatibilityResult(false, "Unknown feature: $id", emptyList(), true)
        val issues = mutableListOf<String>()
        if (version < spec.minVersion) {
            issues.add("Requires Minecraft Bedrock ${spec.minVersion.semver}+ (target is ${version.semver})")
        }
        if (spec.maxVersion != null && version > spec.maxVersion) {
            issues.add("Deprecated after ${spec.maxVersion.semver}")
        }
        return CompatibilityResult(issues.isEmpty(), spec.limitations, issues, spec.experimental)
    }

    data class CompatibilityResult(
        val supported: Boolean,
        val note: String,
        val issues: List<String>,
        val experimental: Boolean
    )
}
