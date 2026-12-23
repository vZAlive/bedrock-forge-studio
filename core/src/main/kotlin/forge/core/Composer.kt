package forge.core

import java.io.ByteArrayInputStream
import java.io.InputStream

/** One file of a pack. [open] is called lazily so large packs never sit in memory. */
class PackFile(val path: String, val size: Long, val open: () -> InputStream) {
    fun text(limit: Long = 4L * 1024 * 1024): String {
        require(size <= limit) { "$path is too large to read as text" }
        return open().use { it.readBytes().toString(Charsets.UTF_8) }
    }

    companion object {
        fun ofText(path: String, text: String): PackFile {
            val bytes = text.toByteArray(Charsets.UTF_8)
            return PackFile(path, bytes.size.toLong()) { ByteArrayInputStream(bytes) }
        }
    }
}

/** A custom texture short name to add to item_texture.json or terrain_texture.json. */
data class Registration(val kind: Kind, val shortName: String, val texturePath: String) {
    enum class Kind(val file: String, val atlas: String) {
        ITEM("textures/item_texture.json", "atlas.items"),
        BLOCK("textures/terrain_texture.json", "atlas.terrain")
    }
}

class ConflictException(message: String) : Exception(message)

object Composer {
    fun compose(info: PackInfo, assets: List<PackFile>, registrations: List<Registration> = emptyList()): List<PackFile> {
        val files = LinkedHashMap<String, PackFile>()
        for (a in assets) {
            val path = PackPaths.normalize(a.path) ?: throw ConflictException("Unsafe path: ${a.path}")
            if (path.equals("manifest.json", true)) continue // always generated
            if (files.put(path.lowercase(), PackFile(path, a.size, a.open)) != null)
                throw ConflictException("Two files use the path $path")
        }
        for ((kind, list) in registrations.groupBy { it.kind }) {
            files[kind.file] = PackFile.ofText(kind.file, register(files[kind.file], info.name, kind, list))
        }
        val manifest = PackFile.ofText("manifest.json", Manifests.resource(info))
        return listOf(manifest) + files.values
    }

    private fun register(existing: PackFile?, packName: String, kind: Registration.Kind, list: List<Registration>): String {
        val root = if (existing != null) Json.parseObject(existing.text()) else
            linkedMapOf<String, Any?>("resource_pack_name" to packName, "texture_name" to kind.atlas)
        val data = if ("texture_data" !in root) LinkedHashMap() else
            Json.asObject(root["texture_data"]) ?: throw ConflictException("${kind.file}: texture_data is not an object")
        for (r in list) {
            require(r.shortName.matches(Regex("[A-Za-z0-9_.:-]+"))) { "Invalid short name: ${r.shortName}" }
            val ref = r.texturePath.substringBeforeLast('.')
            val old = data[r.shortName]
            if (old == null) data[r.shortName] = linkedMapOf<String, Any?>("textures" to ref)
            else if (Json.asObject(old)?.get("textures") != ref)
                throw ConflictException("${kind.file} already maps \"${r.shortName}\" to something else")
        }
        root["texture_data"] = data
        return Json.write(root)
    }
}
