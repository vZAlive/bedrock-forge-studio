package forge.core

import java.util.UUID

enum class Severity { ERROR, WARNING, INFO }

data class Issue(val severity: Severity, val file: String, val message: String, val suggestion: String)

object Validator {
    private val PNG = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    fun validate(files: List<PackFile>): List<Issue> {
        val issues = mutableListOf<Issue>()
        fun add(s: Severity, f: String, m: String, fix: String) = issues.add(Issue(s, f, m, fix))

        val byPath = HashMap<String, PackFile>()
        for (f in files) {
            if (byPath.put(f.path.lowercase(), f) != null)
                add(Severity.ERROR, f.path, "Two files differ only by letter case or share a path", "Rename one of them")
            if (PackPaths.normalize(f.path) != f.path)
                add(Severity.ERROR, f.path, "Unsafe or malformed path", "Use a relative path with forward slashes")
        }

        val parsed = HashMap<String, Any?>()
        for (f in files) {
            val ext = PackPaths.extension(f.path)
            if (f.size == 0L) add(Severity.ERROR, f.path, "File is empty", "Replace or remove it")
            when (ext) {
                "json" -> try {
                    parsed[f.path.lowercase()] = Json.parse(f.text())
                } catch (e: Exception) {
                    add(Severity.ERROR, f.path, "Invalid JSON: ${e.message}", "Fix the syntax at the reported position")
                }
                "png" -> if (f.size > 0 && !header(f, PNG.size).contentEquals(PNG))
                    add(Severity.ERROR, f.path, "Not a real PNG file", "Convert the image to PNG")
                "jpg", "jpeg" -> if (f.size > 0 && !header(f, 2).contentEquals(byteArrayOf(0xFF.toByte(), 0xD8.toByte())))
                    add(Severity.ERROR, f.path, "Not a real JPEG file", "Convert the image")
                "ogg" -> if (f.size > 0 && !header(f, 4).contentEquals("OggS".toByteArray()))
                    add(Severity.ERROR, f.path, "Not a real Ogg file", "Convert the audio to Ogg Vorbis")
                "webp", "mp3" -> add(Severity.ERROR, f.path, "Minecraft Bedrock does not load .$ext", "Convert to PNG or Ogg")
            }
        }

        checkManifest(byPath["manifest.json"], parsed["manifest.json"], issues)
        if ("pack_icon.png" !in byPath)
            add(Severity.WARNING, "pack_icon.png", "Pack has no icon", "Set a project icon")
        checkTextureRefs(byPath, parsed, issues)
        return issues.sortedBy { it.severity }
    }

    private fun header(f: PackFile, n: Int): ByteArray = f.open().use { s ->
        val b = ByteArray(n)
        var read = 0
        while (read < n) {
            val r = s.read(b, read, n - read)
            if (r < 0) break
            read += r
        }
        b.copyOf(read)
    }

    private fun checkManifest(file: PackFile?, json: Any?, issues: MutableList<Issue>) {
        fun error(m: String, fix: String) = issues.add(Issue(Severity.ERROR, "manifest.json", m, fix))
        if (file == null) { error("manifest.json is missing from the pack root", "Export through the app, which generates it"); return }
        val root = Json.asObject(json) ?: return // syntax error already reported
        val format = root["format_version"]
        if (format != 2L && format != 3L) error("format_version must be 2 (or 3, preview only)", "Use 2")
        if (format == 3L) issues.add(Issue(Severity.WARNING, "manifest.json", "format_version 3 is a preview format", "Use 2 for release Minecraft"))
        val header = Json.asObject(root["header"])
        if (header == null) { error("header is missing", "Add a header object"); return }
        if ((header["name"] as? String).isNullOrBlank()) error("Pack name is empty", "Set a project name")
        if (Version.from(header["min_engine_version"]) == null) error("min_engine_version is missing or invalid", "Use three numbers, e.g. 1.26.0")
        if (Version.from(header["version"]) == null) error("header version is invalid", "Use three numbers")
        val modules = Json.asList(root["modules"])?.mapNotNull { Json.asObject(it) }.orEmpty()
        if (modules.none { it["type"] == "resources" }) error("No resources module", "Add a module of type resources")
        val uuids = (listOf(header) + modules).map { it["uuid"] as? String }
        for (u in uuids) if (u == null || runCatching { UUID.fromString(u).toString().equals(u, true) }.getOrDefault(false).not())
            error("Missing or malformed UUID: $u", "Generate a new UUID")
        val present = uuids.filterNotNull().map { it.lowercase() }
        if (present.size != present.toSet().size) error("Header and module UUIDs must be different", "Generate a new module UUID")
    }

    private fun checkTextureRefs(byPath: Map<String, PackFile>, parsed: Map<String, Any?>, issues: MutableList<Issue>) {
        for (kind in Registration.Kind.values()) {
            val data = Json.asObject(Json.asObject(parsed[kind.file])?.get("texture_data")) ?: continue
            for ((key, value) in data) {
                val refs = mutableListOf<String>()
                collect(Json.asObject(value)?.get("textures"), refs)
                for (ref in refs) {
                    val base = ref.lowercase()
                    if (PackPaths.IMAGE_EXTENSIONS.none { "$base.$it" in byPath })
                        issues.add(Issue(Severity.WARNING, kind.file,
                            "\"$key\" points to $ref, which is not in this pack",
                            "Add the image, unless it is a built-in Minecraft texture"))
                }
            }
        }
    }

    private fun collect(v: Any?, out: MutableList<String>) {
        when (v) {
            is String -> out.add(v)
            is List<*> -> v.forEach { collect(it, out) }
            is Map<*, *> -> { collect(v["path"], out); collect(v["variations"], out) }
        }
    }
}
