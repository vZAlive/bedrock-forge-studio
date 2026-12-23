package com.bedrockforge.engine.validation

import com.bedrockforge.engine.json.JsonHelpers
import com.bedrockforge.engine.json.StrictJson
import com.bedrockforge.engine.model.MinecraftVersion
import com.bedrockforge.engine.model.Severity
import com.bedrockforge.engine.model.ValidationIssue
import com.bedrockforge.engine.model.ValidationReport
import com.bedrockforge.engine.pack.DefinitionStore
import com.bedrockforge.engine.pack.ManifestGenerator
import com.bedrockforge.engine.pack.PngCodec
import com.bedrockforge.engine.version.VersionCompatibility
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.util.UUID

object PackValidator {
    private val VALID_IMAGE_EXT = setOf("png")
    private val VALID_AUDIO_EXT = setOf("ogg", "wav")
    private val KNOWN_ROOT_ENTRIES = setOf(
        "manifest.json", "pack_icon.png", "textures", "sounds", "blocks.json",
        "items", "attachables", "models", "animations", "animation_controllers",
        "particles", "entity", "texts", "ui", "render_controllers", "font",
        "shaders", "lighting", "subpacks", "data", "functions", "structures"
    )

    fun validate(root: File): ValidationReport {
        val issues = mutableListOf<ValidationIssue>()
        if (!root.isDirectory) {
            issues += issue("", Severity.ERROR, "MISSING_ROOT", "Pack directory does not exist", "Create or open a valid pack project")
            return ValidationReport(issues, 0)
        }
        val allFiles = root.walkTopDown().filter { it.isFile }.toList()
        val relative = allFiles.associateBy { it.relativeTo(root).path.replace('\\', '/') }
        val manifests = relative.filterKeys { it == "manifest.json" || it.endsWith("/manifest.json") }
        val uuids = mutableMapOf<String, String>()

        if (manifests.isEmpty()) {
            issues += issue("manifest.json", Severity.ERROR, "MISSING_MANIFEST", "No manifest.json found", "Generate a manifest from the Pack Builder")
        }
        manifests.forEach { (path, file) -> validateManifest(path, file, issues, uuids) }

        if (relative.containsKey("pack_icon.png")) {
            val icon = relative.getValue("pack_icon.png")
            if (!isPngValid(icon)) {
                issues += issue("pack_icon.png", Severity.ERROR, "INVALID_IMAGE", "pack_icon.png is corrupt or not a valid PNG", "Replace with a square PNG, ideally 256x256")
            } else {
                val img = runCatching { PngCodec.decode(icon.readBytes()) }.getOrNull()
                if (img != null && img.width != img.height) {
                    issues += issue("pack_icon.png", Severity.WARNING, "ICON_NOT_SQUARE", "Pack icon is ${img.width}x${img.height}; Minecraft expects a square image", "Resize to 256x256")
                }
            }
        } else {
            issues += issue("pack_icon.png", Severity.WARNING, "MISSING_ICON", "pack_icon.png is missing", "Add a square PNG icon for the pack", autoRepairable = false)
        }

        relative.keys.forEach { path ->
            val top = path.substringBefore('/')
            if (top !in KNOWN_ROOT_ENTRIES) {
                issues += issue(path, Severity.WARNING, "UNKNOWN_ROOT", "Unrecognized root entry '$top'", "Check that this directory belongs in a Bedrock resource/behavior pack")
            }
        }

        val jsonPaths = relative.keys.filter { it.endsWith(".json", ignoreCase = true) }
        val parsedJson = mutableMapOf<String, JsonObject>()
        jsonPaths.forEach { path ->
            val text = relative.getValue(path).readText(Charsets.UTF_8)
            val error = StrictJson.check(text)
            if (error != null) {
                issues += ValidationIssue(
                    file = path, line = error.line, column = error.column, severity = Severity.ERROR,
                    code = "INVALID_JSON", description = "Invalid JSON: ${error.message}",
                    suggestedFix = "Fix the syntax error at line ${error.line}, column ${error.column}"
                )
            } else {
                val elem = runCatching { JsonParser.parseString(text) }.getOrNull()
                if (elem != null && elem.isJsonObject) parsedJson[path] = elem.asJsonObject
                else issues += issue(path, Severity.WARNING, "JSON_NOT_OBJECT", "Expected a JSON object at top level", "Wrap content in { ... }")
            }
        }

        checkImages(relative, issues)
        checkAudio(relative, issues)
        checkSky(relative, issues)
        checkAtlases(relative, parsedJson, issues)
        checkSoundDefinitions(relative, parsedJson, issues)
        checkBlocks(relative, parsedJson, issues)
        checkVersionFeatures(manifests, parsedJson, relative, issues)

        return ValidationReport(issues, allFiles.size)
    }

    private fun validateManifest(
        path: String,
        file: File,
        issues: MutableList<ValidationIssue>,
        uuids: MutableMap<String, String>
    ) {
        val text = file.readText(Charsets.UTF_8)
        val syntax = StrictJson.check(text)
        if (syntax != null) {
            issues += ValidationIssue(path, syntax.line, syntax.column, Severity.ERROR, "INVALID_MANIFEST",
                "Manifest is not valid JSON: ${syntax.message}", "Repair the syntax error")
            return
        }
        val root = JsonParser.parseString(text).asJsonObject
        val format = JsonHelpers.formatVersion(root.get("format_version"))
        if (format != 2 && format != 3) {
            issues += issue(path, Severity.ERROR, "UNSUPPORTED_MANIFEST_FORMAT",
                "Unsupported manifest format_version $format", "Use format_version 2 (stable) or 3 (preview, SemVer only)")
        }
        val header = JsonHelpers.obj(root, "header")
        if (header == null) {
            issues += issue(path, Severity.ERROR, "MISSING_HEADER", "Manifest is missing 'header'", "Add a header object with name, description, uuid, version and min_engine_version")
            return
        }
        if (JsonHelpers.string(header, "name").isNullOrBlank()) {
            issues += issue(path, Severity.ERROR, "MISSING_NAME", "Header is missing 'name'", "Add a non-empty pack name", autoRepairable = true)
        }
        val headerUuid = JsonHelpers.string(header, "uuid")
        if (headerUuid == null || !ManifestGenerator.isValidUuid(headerUuid)) {
            issues += issue(path, Severity.ERROR, "INVALID_UUID", "Header uuid is missing or invalid", "Generate a valid v4 UUID")
        } else registerUuid(headerUuid, path, issues, uuids)
        if (headerUuid != null && headerUuid.equals("00000000-0000-0000-0000-000000000000", ignoreCase = true)) {
            issues += issue(path, Severity.ERROR, "ZERO_UUID", "Header uuid is the all-zero placeholder", "Generate a unique UUID")
        }
        val headerVersion = parseVersion(header.get("version"), format, path, "header.version", issues)
        val minEngine = parseVersion(header.get("min_engine_version"), format, path, "header.min_engine_version", issues)
        if (format == 3 && (headerVersion == null || minEngine == null)) {
            issues += issue(path, Severity.ERROR, "FORMAT3_SEMVER", "Manifest format 3 requires SemVer strings (e.g. \"1.21.0\")", "Switch to format_version 2 or use SemVer strings")
        }
        if (format == 3) {
            issues += issue(path, Severity.WARNING, "EXPERIMENTAL_MANIFEST",
                "Manifest format 3 is still labeled preview in Creator docs", "Use format_version 2 for widest compatibility")
        }

        val modules = JsonHelpers.array(root, "modules")
        if (modules == null || modules.size() == 0) {
            issues += issue(path, Severity.ERROR, "MISSING_MODULES", "Manifest has no modules", "Add at least one resources or data module", autoRepairable = true)
        } else {
            modules.forEachIndexed { idx, element ->
                if (!element.isJsonObject) {
                    issues += issue(path, Severity.ERROR, "INVALID_MODULE", "Module $idx is not an object", "Use a JSON object")
                    return@forEachIndexed
                }
                val module = element.asJsonObject
                val type = JsonHelpers.string(module, "type")
                if (type !in setOf("resources", "data", "script", "skin_pack", "world_template")) {
                    issues += issue(path, Severity.ERROR, "INVALID_MODULE_TYPE", "Unknown module type '$type'", "Use 'resources' for resource packs or 'data' for behavior packs")
                }
                val moduleUuid = JsonHelpers.string(module, "uuid")
                if (moduleUuid == null || !ManifestGenerator.isValidUuid(moduleUuid)) {
                    issues += issue(path, Severity.ERROR, "INVALID_UUID", "Module $idx has an invalid uuid", "Generate a valid v4 UUID")
                } else {
                    registerUuid(moduleUuid, path, issues, uuids)
                    if (moduleUuid.equals(headerUuid, ignoreCase = true)) {
                        issues += issue(path, Severity.ERROR, "DUPLICATE_UUID", "Module uuid equals header uuid", "Give the module a distinct UUID")
                    }
                }
                parseVersion(module.get("version"), format, path, "modules[$idx].version", issues)
            }
        }
        JsonHelpers.array(root, "dependencies")?.forEachIndexed { idx, element ->
            val dep = element.takeIf { it.isJsonObject }?.asJsonObject
            val depUuid = JsonHelpers.string(dep, "uuid")
            if (depUuid == null || !ManifestGenerator.isValidUuid(depUuid)) {
                issues += issue(path, Severity.ERROR, "INVALID_DEPENDENCY", "Dependency $idx has an invalid uuid", "Provide the required pack's UUID")
            }
            parseVersion(dep?.get("version"), format, path, "dependencies[$idx].version", issues)
        }
    }

    private fun registerUuid(
        uuid: String,
        path: String,
        issues: MutableList<ValidationIssue>,
        uuids: MutableMap<String, String>
    ) {
        val key = uuid.lowercase()
        val existing = uuids[key]
        if (existing != null && existing != path) {
            issues += issue(path, Severity.ERROR, "DUPLICATE_UUID",
                "UUID $uuid is also used in $existing", "Generate a new unique UUID for this module or pack")
        } else uuids[key] = path
    }

    private fun parseVersion(
        element: com.google.gson.JsonElement?,
        format: Int?,
        path: String,
        field: String,
        issues: MutableList<ValidationIssue>
    ): List<Int>? {
        val array = JsonHelpers.versionArray(element)
        val semver = JsonHelpers.versionString(element)
        val result = if (format == 3) semver else array
        if (result == null) {
            val expected = if (format == 3) "SemVer string \"1.21.0\"" else "array [1, 21, 0]"
            issues += issue(path, Severity.ERROR, "INVALID_VERSION", "$field is missing or not a valid $expected", "Set $field to $expected")
        } else if (result.any { it < 0 || it > 99 }) {
            issues += issue(path, Severity.WARNING, "UNUSUAL_VERSION", "$field has out-of-range components", "Use standard Minecraft version numbers")
        }
        return result
    }

    private fun checkImages(relative: Map<String, File>, issues: MutableList<ValidationIssue>) {
        relative.forEach { (path, file) ->
            if (path.endsWith(".png", ignoreCase = true)) {
                if (!isPngValid(file)) {
                    issues += issue(path, Severity.ERROR, "CORRUPT_IMAGE", "PNG is corrupt or has an invalid signature/CRC", "Re-export the image as a valid 8-bit PNG")
                } else {
                    runCatching { PngCodec.decode(file.readBytes()) }.onFailure { e ->
                        issues += issue(path, Severity.ERROR, "CORRUPT_IMAGE", "PNG could not be decoded: ${e.message}", "Replace with a valid PNG")
                    }
                }
            } else if (path.startsWith("textures/") && path.substringAfterLast('.').lowercase() in setOf("jpg", "jpeg", "bmp", "gif", "tga", "webp")) {
                issues += issue(path, Severity.WARNING, "UNSUPPORTED_TEXTURE_FORMAT",
                    "Bedrock resource packs expect PNG textures; found .${file.extension}",
                    "Convert to PNG with alpha channel")
            }
        }
    }

    private fun isPngValid(file: File): Boolean = runCatching {
        val head = ByteArray(8)
        file.inputStream().use { it.read(head) == 8 && head.contentEquals(byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)) }
    }.getOrDefault(false)

    private fun checkAudio(relative: Map<String, File>, issues: MutableList<ValidationIssue>) {
        relative.filterKeys { it.startsWith("sounds/") && !it.endsWith(".json", ignoreCase = true) }
            .forEach { (path, _) ->
                val ext = path.substringAfterLast('.').lowercase()
                if (ext !in VALID_AUDIO_EXT) {
                    issues += issue(path, Severity.ERROR, "UNSUPPORTED_AUDIO_FORMAT",
                        "Bedrock supports .ogg and .wav sound files; found .$ext", "Convert to OGG Vorbis or WAV")
                }
            }
    }

    private fun checkSky(relative: Map<String, File>, issues: MutableList<ValidationIssue>) {
        val faceKeys = (0..5).map { "textures/environment/overworld_cubemap/cubemap_$it.png" }
        val presentFaces = faceKeys.filter { relative.containsKey(it) }
        if (presentFaces.isNotEmpty()) {
            if (presentFaces.size != 6) {
                val missing = faceKeys.filterNot { relative.containsKey(it) }.joinToString(", ")
                issues += issue("textures/environment/overworld_cubemap", Severity.ERROR, "INCOMPLETE_SKY_CUBEMAP",
                    "Overworld cubemap has ${presentFaces.size}/6 faces; missing: $missing",
                    "Import all six faces cubemap_0..5.png (0 S, 1 E, 2 N, 3 W, 4 Up, 5 Down)")
            }
            val sizes = presentFaces.mapNotNull { runCatching { PngCodec.decode(relative.getValue(it).readBytes()) }.getOrNull() }
                .map { "${it.width}x${it.height}" }.distinct()
            if (sizes.size > 1) {
                issues += issue("textures/environment/overworld_cubemap", Severity.ERROR, "MISMATCHED_SKY_FACES",
                    "Cubemap faces have different resolutions: ${sizes.joinToString(", ")}", "Resize all six faces to the same square resolution")
            }
            sizes.firstOrNull()?.let { dim ->
                val w = dim.substringBefore('x').toIntOrNull()
                val h = dim.substringAfter('x').toIntOrNull()
                if (w != h) {
                    issues += issue("textures/environment/overworld_cubemap", Severity.ERROR, "NON_SQUARE_SKY_FACE",
                        "Cubemap faces must be square (found $dim)", "Resize faces to square, e.g. 128x128 or 512x512")
                }
            }
        }
    }

    private fun checkAtlases(
        relative: Map<String, File>,
        parsedJson: Map<String, JsonObject>,
        issues: MutableList<ValidationIssue>
    ) {
        listOf("textures/item_texture.json", "textures/terrain_texture.json").forEach { path ->
            val root = parsedJson[path] ?: return@forEach
            if (path.endsWith("item_texture.json") && JsonHelpers.string(root, "texture_name") != "atlas.items") {
                issues += issue(path, Severity.WARNING, "UNUSUAL_ATLAS_NAME", "Item atlas texture_name should be 'atlas.items'", "Set texture_name to atlas.items")
            }
            if (path.endsWith("terrain_texture.json") && JsonHelpers.string(root, "texture_name") != "atlas.terrain") {
                issues += issue(path, Severity.WARNING, "UNUSUAL_ATLAS_NAME", "Terrain atlas texture_name should be 'atlas.terrain'", "Set texture_name to atlas.terrain")
            }
            val table = JsonHelpers.obj(root, "texture_data")
            if (table == null) {
                issues += issue(path, Severity.ERROR, "MISSING_TEXTURE_DATA", "Missing 'texture_data' object", "Add \"texture_data\": {}", autoRepairable = true)
                return@forEach
            }
            table.entrySet().forEach { (name, value) ->
                if (!value.isJsonObject) {
                    issues += issue(path, Severity.ERROR, "INVALID_TEXTURE_ENTRY", "Entry '$name' is not an object", "Use {\"textures\": \"textures/...\"}")
                    return@forEach
                }
                val refs = DefinitionStore.listAtlasReferences("{\"texture_data\": {" +
                    "\"$name\": ${value}\n}}")
                if (refs.isEmpty()) {
                    issues += issue(path, Severity.WARNING, "EMPTY_TEXTURE_ENTRY", "Entry '$name' has no texture path", "Add a 'textures' string or array")
                }
                refs.forEach { ref ->
                    val candidates = listOf("$ref.png", ref, "$ref.tga")
                    if (candidates.none { relative.containsKey(it) }) {
                        issues += issue(path, Severity.WARNING, "BROKEN_TEXTURE_REFERENCE",
                            "Texture '$name' references '$ref' which does not exist in this pack",
                            "Import the texture or remove the mapping (vanilla references may still resolve at runtime)", autoRepairable = false)
                    }
                }
            }
        }
    }

    private fun checkSoundDefinitions(
        relative: Map<String, File>,
        parsedJson: Map<String, JsonObject>,
        issues: MutableList<ValidationIssue>
    ) {
        val path = "sounds/sound_definitions.json"
        val root = parsedJson[path] ?: return
        val defs = JsonHelpers.obj(root, "sound_definitions") ?: run {
            issues += issue(path, Severity.ERROR, "MISSING_SOUND_DEFINITIONS", "Missing 'sound_definitions' object", "Add \"sound_definitions\": {}", autoRepairable = true)
            return
        }
        defs.entrySet().forEach { (name, value) ->
            val obj = value.takeIf { it.isJsonObject }?.asJsonObject
            val sounds = JsonHelpers.array(obj, "sounds")
            if (sounds == null || sounds.size() == 0) {
                issues += issue(path, Severity.ERROR, "EMPTY_SOUND_DEFINITION", "Sound '$name' has no sound files", "Add at least one entry under 'sounds'")
                return@forEach
            }
            sounds.forEach { entry ->
                val soundPath = when {
                    entry.isJsonPrimitive && entry.asJsonPrimitive.isString -> entry.asString
                    entry.isJsonObject -> JsonHelpers.string(entry.asJsonObject, "name")
                    else -> null
                }
                if (soundPath != null && !soundPath.startsWith("sounds/") &&
                    listOf("$soundPath.ogg", "$soundPath.wav").none { relative.containsKey(it) }) {
                    issues += issue(path, Severity.WARNING, "BROKEN_SOUND_REFERENCE",
                        "Sound '$name' references '$soundPath' not found in this pack", "Import the .ogg or .wav file")
                }
            }
        }
    }

    private fun checkBlocks(
        relative: Map<String, File>,
        parsedJson: Map<String, JsonObject>,
        issues: MutableList<ValidationIssue>
    ) {
        val path = "blocks.json"
        val root = parsedJson[path] ?: return
        val terrain = parsedJson["textures/terrain_texture.json"]
        val terrainKeys = JsonHelpers.obj(terrain, "texture_data")?.keySet().orEmpty()
        val version = JsonHelpers.string(root, "format_version")
        if (version == null) {
            issues += issue(path, Severity.WARNING, "MISSING_FORMAT_VERSION", "blocks.json is missing format_version", "Add \"format_version\": \"1.21.0\"")
        }
        root.entrySet().filter { it.key != "format_version" }.forEach { (key, value) ->
            if (!key.contains(":")) {
                issues += issue(path, Severity.WARNING, "UNNAMESPACED_BLOCK", "Block '$key' has no namespace prefix", "Use namespace:block_name for custom blocks")
            }
            if (!value.isJsonObject) {
                issues += issue(path, Severity.ERROR, "INVALID_BLOCK_ENTRY", "Block '$key' is not an object", "Use a block definition object")
                return@forEach
            }
            val tex = value.asJsonObject.get("textures")
            val names = when {
                tex == null -> emptyList()
                tex.isJsonPrimitive && tex.asJsonPrimitive.isString -> listOf(tex.asString)
                tex.isJsonObject -> tex.asJsonObject.entrySet().mapNotNull {
                    if (it.value.isJsonPrimitive) it.value.asString else null
                }
                else -> emptyList()
            }
            names.forEach { name ->
                if (name.startsWith("textures/")) {
                    if (listOf("$name.png", name).none { relative.containsKey(it) }) {
                        issues += issue(path, Severity.WARNING, "BROKEN_BLOCK_TEXTURE", "Block '$key' references missing '$name'", "Import the texture")
                    }
                } else if (terrainKeys.isNotEmpty() && name !in terrainKeys) {
                    issues += issue(path, Severity.INFO, "EXTERNAL_BLOCK_TEXTURE_SET",
                        "Block '$key' uses texture set '$name' which is not defined in terrain_texture.json",
                        "Vanilla texture sets resolve at runtime; define it locally if overriding")
                }
            }
        }
    }

    private fun checkVersionFeatures(
        manifests: Map<String, File>,
        parsedJson: Map<String, JsonObject>,
        relative: Map<String, File>,
        issues: MutableList<ValidationIssue>
    ) {
        val first = manifests.values.firstOrNull() ?: return
        val root = runCatching { JsonParser.parseString(first.readText()).asJsonObject }.getOrNull() ?: return
        val minEngine = JsonHelpers.versionArray(JsonHelpers.obj(root, "header")?.get("min_engine_version"))
        if (minEngine == null || minEngine.size != 3) return
        val version = MinecraftVersion(minEngine[0], minEngine[1], minEngine[2])
        val features = mutableListOf<String>()
        if (relative.keys.any { it.startsWith("textures/environment/overworld_cubemap/") }) features += "overworld_cubemap"
        if (relative.containsKey("textures/item_texture.json")) features += "item_texture_atlas"
        if (relative.containsKey("textures/terrain_texture.json")) features += "terrain_texture_atlas"
        if (relative.containsKey("blocks.json")) features += "blocks_json"
        if (relative.containsKey("sounds/sound_definitions.json")) features += "sound_definitions"
        if (relative.keys.any { it.startsWith("textures/ui/") }) features += "hud_ui"
        if (relative.keys.any { it.startsWith("attachables/") }) features += "custom_items_attachables"
        features.forEach { id ->
            val result = VersionCompatibility.check(id, version)
            if (!result.supported) {
                result.issues.forEach { issues += issue("manifest.json", Severity.ERROR, "VERSION_INCOMPATIBLE", "$id: $it", result.note) }
            }
            if (result.experimental) {
                issues += issue("manifest.json", Severity.WARNING, "EXPERIMENTAL_FEATURE", "$id requires experimental/additional setup", result.note)
            }
        }
    }

    /**
     * Performs only provably safe repairs (creating empty valid JSON skeletons or
     * regenerating duplicate UUIDs). Never touches user-authored asset files.
     */
    fun autoRepair(root: File, issue: ValidationIssue): Boolean {
        val projectName = root.name.ifBlank { "BedrockForgePack" }
        return when (issue.code) {
            "MISSING_NAME" -> {
                val manifest = File(root, issue.file)
                if (!manifest.isFile) return false
                val obj = runCatching { JsonParser.parseString(manifest.readText()).asJsonObject }.getOrNull() ?: return false
                val header = JsonHelpers.obj(obj, "header") ?: return false
                header.addProperty("name", projectName)
                manifest.writeText(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj) + "\n")
                true
            }
            "DUPLICATE_UUID", "ZERO_UUID", "INVALID_UUID" -> {
                val manifest = File(root, issue.file)
                if (!manifest.isFile) return false
                val text = manifest.readText()
                val marker = if (issue.code == "DUPLICATE_UUID") {
                    issue.description.substringAfter("UUID ").substringBefore(" ").trim()
                } else ""
                if (marker.isEmpty()) return false
                manifest.writeText(text.replace(marker, UUID.randomUUID().toString(), ignoreCase = true))
                true
            }
            "MISSING_TEXTURE_DATA" -> {
                val path = File(root, issue.file)
                val obj = runCatching { JsonParser.parseString(path.readText()).asJsonObject }.getOrNull() ?: return false
                obj.add("texture_data", JsonObject())
                path.writeText(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj) + "\n")
                true
            }
            "MISSING_SOUND_DEFINITIONS" -> {
                val path = File(root, issue.file)
                val obj = runCatching { JsonParser.parseString(path.readText()).asJsonObject }.getOrNull() ?: return false
                obj.add("sound_definitions", JsonObject())
                path.writeText(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj) + "\n")
                true
            }
            "MISSING_MODULES" -> {
                val path = File(root, issue.file)
                val obj = runCatching { JsonParser.parseString(path.readText()).asJsonObject }.getOrNull() ?: return false
                val modules = com.google.gson.JsonArray()
                modules.add(JsonObject().apply {
                    addProperty("type", "resources")
                    addProperty("uuid", UUID.randomUUID().toString())
                    add("version", com.google.gson.JsonArray().apply { add(1); add(0); add(0) })
                })
                obj.add("modules", modules)
                path.writeText(com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(obj) + "\n")
                true
            }
            else -> false
        }
    }

    private fun issue(
        file: String, severity: Severity, code: String, description: String,
        suggestedFix: String? = null, autoRepairable: Boolean = false
    ) = ValidationIssue(file, 0, 0, severity, code, description, suggestedFix, autoRepairable)
}
