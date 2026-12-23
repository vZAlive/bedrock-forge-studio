package forge.core

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class ArchiveException(message: String) : IOException(message)

data class Limits(
    val maxEntries: Int = 20_000,
    val maxFileBytes: Long = 64L * 1024 * 1024,
    val maxTotalBytes: Long = 768L * 1024 * 1024
)

data class Extracted(val path: String, val file: File, val size: Long)

/** A pack found inside an archive. [root] is the folder prefix that held manifest.json. */
data class FoundPack(val root: String, val files: List<Extracted>, val info: PackInfo?)

object Archive {
    fun write(files: List<PackFile>, out: OutputStream) {
        val seen = HashSet<String>()
        ZipOutputStream(out.buffered()).use { zip ->
            for (f in files) {
                val path = PackPaths.normalize(f.path) ?: throw ArchiveException("Unsafe path: ${f.path}")
                if (!seen.add(path.lowercase())) throw ArchiveException("Duplicate entry: $path")
                zip.putNextEntry(ZipEntry(path))
                f.open().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
    }

    /**
     * Streams an archive into [dir] using generated file names, so entry names never
     * reach the file system. Size limits are enforced on the bytes actually inflated.
     */
    fun extract(input: InputStream, dir: File, limits: Limits = Limits()): List<Extracted> {
        if (!dir.isDirectory && !dir.mkdirs()) throw ArchiveException("Cannot create working folder")
        val result = mutableListOf<Extracted>()
        val seen = HashSet<String>()
        var total = 0L
        var count = 0
        ZipInputStream(input.buffered()).use { zip ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val entry = zip.nextEntry ?: break
                if (++count > limits.maxEntries) throw ArchiveException("Archive has too many entries")
                val path = PackPaths.normalize(entry.name)
                    ?: throw ArchiveException("Unsafe entry name in archive: ${entry.name}")
                if (entry.isDirectory) continue
                if (!seen.add(path.lowercase())) throw ArchiveException("Archive contains $path twice")
                val target = File(dir, "f$count")
                var size = 0L
                target.outputStream().use { out ->
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        size += n
                        total += n
                        if (size > limits.maxFileBytes) throw ArchiveException("$path is too large")
                        if (total > limits.maxTotalBytes) throw ArchiveException("Archive is too large when unpacked")
                        out.write(buffer, 0, n)
                    }
                }
                result.add(Extracted(path, target, size))
            }
        }
        if (count == 0) throw ArchiveException("Not a ZIP, .mcpack or .mcaddon file, or it is empty")
        return result
    }

    /**
     * Splits extracted files into resource packs. Handles a manifest at the root or in a
     * folder, and .mcaddon files holding folders. Behavior packs are not returned.
     * An archive without any manifest is returned as one loose group.
     */
    fun findPacks(files: List<Extracted>): List<FoundPack> {
        val manifests = files.filter { it.path.substringAfterLast('/') == "manifest.json" }
        if (manifests.isEmpty()) return listOf(FoundPack("", files, null))
        return manifests.mapNotNull { m ->
            val root = m.path.removeSuffix("manifest.json")
            val info = if (m.size > 1_000_000) null else Manifests.read(m.file.readText())
            if (info == null) return@mapNotNull null
            val inside = files.filter { it.path.startsWith(root) }
                .map { it.copy(path = it.path.removePrefix(root)) }
            FoundPack(root, inside, info)
        }
    }
}
