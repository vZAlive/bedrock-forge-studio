package forge.core

enum class AssetCategory(val label: String, val defaultDir: String) {
    SKY("Sky", "textures/environment/overworld_cubemap"),
    ITEM("Items", "textures/items"),
    BLOCK("Blocks", "textures/blocks"),
    UI("UI / HUD", "textures/ui"),
    TEXTURE("Other textures", "textures"),
    SOUND("Sounds", "sounds"),
    JSON("JSON", ""),
    DOCUMENT("Licence / text", ""),
    OTHER("Other", "")
}

object PackPaths {
    val IMAGE_EXTENSIONS = setOf("png", "jpg", "jpeg", "tga")
    val SOUND_EXTENSIONS = setOf("ogg", "wav", "fsb")

    /** Returns a clean relative path, or null if the name could escape the pack folder. */
    fun normalize(raw: String): String? {
        val p = raw.replace('\\', '/')
        if (p.startsWith("/") || p.any { it < ' ' } || Regex("^[A-Za-z]:").containsMatchIn(p)) return null
        val parts = p.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty() || parts.any { it == ".." }) return null
        return parts.joinToString("/")
    }

    fun extension(path: String) = path.substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun baseName(path: String) = path.substringAfterLast('/').substringBeforeLast('.')

    fun categorize(path: String): AssetCategory {
        val p = path.lowercase()
        val ext = extension(p)
        val name = p.substringAfterLast('/')
        return when {
            ext == "json" -> AssetCategory.JSON
            name.startsWith("license") || name.startsWith("licence") || name.startsWith("credits") ||
                ext == "txt" || ext == "md" -> AssetCategory.DOCUMENT
            ext in SOUND_EXTENSIONS || ext == "mp3" -> AssetCategory.SOUND
            ext !in IMAGE_EXTENSIONS && ext != "webp" -> AssetCategory.OTHER
            "cubemap" in p || "environment/sky" in p || name.startsWith("sky") -> AssetCategory.SKY
            "textures/items/" in p -> AssetCategory.ITEM
            "textures/blocks/" in p -> AssetCategory.BLOCK
            "textures/ui/" in p || "textures/gui/" in p -> AssetCategory.UI
            else -> AssetCategory.TEXTURE
        }
    }

    fun suggestedPath(fileName: String, category: AssetCategory): String {
        val safe = fileName.substringAfterLast('/').replace(Regex("[^A-Za-z0-9._-]"), "_").lowercase()
        return if (category.defaultDir.isEmpty()) safe else "${category.defaultDir}/$safe"
    }

    /** First free "name_2.ext", "name_3.ext"... Comparison ignores case. */
    fun uniquePath(path: String, taken: Collection<String>): String {
        val used = taken.mapTo(HashSet()) { it.lowercase() }
        if (path.lowercase() !in used) return path
        val dir = if ('/' in path) path.substringBeforeLast('/') + "/" else ""
        val name = path.substringAfterLast('/')
        val dot = name.lastIndexOf('.').let { if (it <= 0) name.length else it }
        var n = 2
        while (true) {
            val candidate = dir + name.substring(0, dot) + "_$n" + name.substring(dot)
            if (candidate.lowercase() !in used) return candidate
            n++
        }
    }
}
