package forge.core

import java.util.UUID

data class Version(val major: Int, val minor: Int, val patch: Int) {
    fun toList(): MutableList<Any?> = mutableListOf(major, minor, patch)
    fun nextPatch() = copy(patch = patch + 1)
    override fun toString() = "$major.$minor.$patch"

    companion object {
        fun parse(text: String): Version? {
            val n = text.trim().split('.').map { it.toIntOrNull() }
            return if (n.size == 3 && n.all { it != null && it >= 0 }) Version(n[0]!!, n[1]!!, n[2]!!) else null
        }

        /** Accepts [1,2,3] or "1.2.3". */
        fun from(value: Any?): Version? = when (value) {
            is String -> parse(value)
            is List<*> -> if (value.size == 3 && value.all { it is Long || it is Int })
                parse(value.joinToString(".")) else null
            else -> null
        }
    }
}

data class PackInfo(
    val name: String,
    val description: String,
    val headerUuid: String = UUID.randomUUID().toString(),
    val moduleUuid: String = UUID.randomUUID().toString(),
    val version: Version = Version(1, 0, 0),
    val minEngine: Version = Version(1, 26, 0),
    /** Manifest of an opened pack. Fields not edited here (subpacks, capabilities...) survive. */
    val baseManifest: String? = null
)

object Manifests {
    /** Engine targets offered in the app. 1.26.70 is Bedrock 26.70 (December 2026). */
    val ENGINE_TARGETS = listOf(Version(1, 21, 0), Version(1, 26, 0), Version(1, 26, 70))

    fun resource(info: PackInfo): String {
        val root = info.baseManifest?.let { runCatching { Json.parseObject(it) }.getOrNull() }
            ?: LinkedHashMap()
        val oldFormat = root["format_version"] as? Long
        val format = if (oldFormat == 3L) 3 else 2
        fun v(x: Version): Any = if (format == 3) x.toString() else x.toList()

        root["format_version"] = format
        val header = Json.asObject(root["header"]) ?: LinkedHashMap()
        header["name"] = info.name
        header["description"] = info.description
        header["uuid"] = info.headerUuid
        header["version"] = v(info.version)
        header["min_engine_version"] = v(info.minEngine)
        root["header"] = header

        val modules = Json.asList(root["modules"]) ?: mutableListOf()
        val module = modules.mapNotNull { Json.asObject(it) }.firstOrNull { it["type"] == "resources" }
            ?: LinkedHashMap<String, Any?>().also { modules.add(it) }
        module["type"] = "resources"
        module["uuid"] = info.moduleUuid
        module["version"] = v(info.version)
        root["modules"] = modules
        return Json.write(root)
    }

    /** Reads an existing resource pack manifest into editable fields. */
    fun read(text: String): PackInfo? {
        val root = runCatching { Json.parseObject(text) }.getOrNull() ?: return null
        val header = Json.asObject(root["header"]) ?: return null
        val module = Json.asList(root["modules"])?.mapNotNull { Json.asObject(it) }
            ?.firstOrNull { it["type"] == "resources" } ?: return null
        return PackInfo(
            name = header["name"] as? String ?: return null,
            description = header["description"] as? String ?: "",
            headerUuid = header["uuid"] as? String ?: return null,
            moduleUuid = module["uuid"] as? String ?: return null,
            version = Version.from(header["version"]) ?: return null,
            minEngine = Version.from(header["min_engine_version"]) ?: Version(1, 21, 0),
            baseManifest = text
        )
    }
}
