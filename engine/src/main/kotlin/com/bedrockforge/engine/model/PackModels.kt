package com.bedrockforge.engine.model

import java.time.Instant
import java.util.UUID

data class MinecraftVersion(
    val major: Int,
    val minor: Int,
    val patch: Int = 0
) : Comparable<MinecraftVersion> {
    val array: List<Int> get() = listOf(major, minor, patch)
    val semver: String get() = "$major.$minor.$patch"

    override fun compareTo(other: MinecraftVersion): Int = compareValuesBy(
        this, other, { it.major }, { it.minor }, { it.patch }
    )

    companion object {
        fun parse(value: String): MinecraftVersion? {
            val parts = value.trim().split(".").mapNotNull { it.toIntOrNull() }
            if (parts.isEmpty() || parts.size > 3 || parts.any { it < 0 }) return null
            return MinecraftVersion(parts[0], parts.getOrElse(1) { 0 }, parts.getOrElse(2) { 0 })
        }

        val CURRENT = MinecraftVersion(1, 21, 0)
        val SUPPORTED = listOf(
            MinecraftVersion(1, 20, 0),
            MinecraftVersion(1, 20, 60),
            MinecraftVersion(1, 21, 0),
            MinecraftVersion(1, 21, 50),
            MinecraftVersion(1, 21, 80)
        )
    }
}

enum class PackType(val manifestModuleType: String) {
    RESOURCE("resources"),
    BEHAVIOR("data"),
    ADDON("resources"),
    SKIN("skin_pack")
}

enum class AssetCategory(val label: String, val defaultDirectory: String) {
    SKY("Sky", "textures/environment/overworld_cubemap"),
    BLOCK("Blocks", "textures/blocks"),
    ITEM("Items", "textures/items"),
    UI("UI & HUD", "textures/ui"),
    SOUND("Sounds", "sounds"),
    ENTITY("Entities", "textures/entity"),
    OTHER("Other", "textures")
}

enum class ExportStatus { DRAFT, VALID, EXPORTED, ERROR }

enum class ConflictPolicy { FAIL, RENAME, REPLACE }

data class ProjectInfo(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val description: String = "",
    val packType: PackType = PackType.RESOURCE,
    val targetVersion: MinecraftVersion = MinecraftVersion.CURRENT,
    val createdAt: Long = Instant.now().epochSecond,
    val modifiedAt: Long = Instant.now().epochSecond,
    val version: List<Int> = listOf(1, 0, 0),
    val headerUuid: String = UUID.randomUUID().toString(),
    val moduleUuid: String = UUID.randomUUID().toString(),
    val behaviorHeaderUuid: String? = null,
    val behaviorModuleUuid: String? = null,
    val iconRelativePath: String? = null,
    val exportStatus: ExportStatus = ExportStatus.DRAFT,
    val accentTheme: String = "cyan",
    val dependencies: List<PackDependency> = emptyList()
) {
    val displayName: String get() = name.ifBlank { "Untitled Pack" }
}

data class PackDependency(
    val uuid: String,
    val version: List<Int> = listOf(1, 0, 0)
)

data class AssetEntry(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val category: AssetCategory,
    val relativePath: String,
    val sourcePath: String,
    val format: String = relativePath.substringAfterLast('.').lowercase(),
    val width: Int = 0,
    val height: Int = 0,
    val sourcePack: String? = null,
    val license: String? = null,
    val attribution: String? = null,
    val addedAt: Long = Instant.now().epochSecond,
    val notes: String? = null
) {
    val textureReference: String
        get() = relativePath.substringBeforeLast('.')
}

enum class Severity { ERROR, WARNING, INFO }

data class ValidationIssue(
    val file: String,
    val line: Int = 0,
    val column: Int = 0,
    val severity: Severity,
    val code: String,
    val description: String,
    val suggestedFix: String? = null,
    val autoRepairable: Boolean = false
)

data class ValidationReport(
    val issues: List<ValidationIssue>,
    val checkedFiles: Int,
    val checkedAt: Long = Instant.now().epochSecond
) {
    val errors: List<ValidationIssue> get() = issues.filter { it.severity == Severity.ERROR }
    val warnings: List<ValidationIssue> get() = issues.filter { it.severity == Severity.WARNING }
    val isValid: Boolean get() = errors.isEmpty()
    val isReadyForExport: Boolean get() = errors.isEmpty()
}
