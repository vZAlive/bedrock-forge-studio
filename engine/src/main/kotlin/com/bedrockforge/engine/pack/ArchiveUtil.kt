package com.bedrockforge.engine.pack

import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

data class ArchiveEntry(val path: String, val size: Long, val isDirectory: Boolean)

object ArchiveUtil {
    const val MAX_UNCOMPRESSED_ENTRY = 64L * 1024 * 1024
    const val MAX_TOTAL_UNCOMPRESSED = 512L * 1024 * 1024

    fun sanitizePath(raw: String): String? {
        val normalized = raw.replace('\\', '/').trim()
        if (normalized.isBlank()) return null
        val parts = normalized.split('/').filter { it.isNotEmpty() && it != "." }
        if (parts.isEmpty()) return null
        if (parts.any { it == ".." }) return null
        if (normalized.startsWith("/")) return null
        if (normalized.contains(':') && normalized.indexOf(':') < 3) return null
        return parts.joinToString("/")
    }

    fun list(file: File): List<ArchiveEntry> = ZipFile(file).use { zip ->
        zip.entries().asSequence().mapNotNull { e ->
            val safe = sanitizePath(e.name) ?: return@mapNotNull null
            ArchiveEntry(safe, e.size, e.isDirectory)
        }.toList()
    }

    fun readText(file: File, entryPath: String, maxBytes: Int = 4 * 1024 * 1024): String? =
        readBytes(file, entryPath, maxBytes)?.toString(Charsets.UTF_8)

    fun readBytes(file: File, entryPath: String, maxBytes: Int = Int.MAX_VALUE): ByteArray? =
        ZipFile(file).use { zip ->
            val target = sanitizePath(entryPath) ?: return null
            val entry = zip.getEntry(target) ?: zip.getEntry("$target/") ?: return null
            if (entry.size > MAX_UNCOMPRESSED_ENTRY) return null
            zip.getInputStream(entry).use { it.readBytesLimited(minOf(maxBytes.toLong(), MAX_UNCOMPRESSED_ENTRY).toInt()) }
        }

    fun extractAll(archive: File, destination: File, maxTotalBytes: Long = MAX_TOTAL_UNCOMPRESSED): List<String> {
        val root = destination.canonicalFile
        val written = mutableListOf<String>()
        var total = 0L
        ZipFile(archive).use { zip ->
            val entries = zip.entries().asSequence().toList().sortedBy { it.name.length }
            for (entry in entries) {
                val safe = sanitizePath(entry.name) ?: continue
                val out = File(root, safe)
                if (!out.canonicalPath.startsWith(root.path + File.separator) && out.canonicalPath != root.path) {
                    throw SecurityException("Unsafe archive entry: ${entry.name}")
                }
                if (entry.isDirectory) {
                    out.mkdirs()
                    continue
                }
                if (entry.size > MAX_UNCOMPRESSED_ENTRY || total + entry.size > maxTotalBytes) {
                    throw IllegalArgumentException("Archive exceeds safe size limits")
                }
                out.parentFile?.mkdirs()
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(out).use { output ->
                        val buf = ByteArray(8192)
                        var read: Int
                        while (input.read(buf).also { read = it } != -1) {
                            total += read
                            if (total > maxTotalBytes) throw IllegalArgumentException("Archive exceeds safe size limits")
                            output.write(buf, 0, read)
                        }
                    }
                }
                written += safe
            }
        }
        return written
    }

    fun writeZip(output: File, sourceRoot: File, includeRootFolder: Boolean = false, rootFolderName: String = "") {
        output.parentFile?.mkdirs()
        val base = sourceRoot.canonicalFile
        ZipOutputStream(FileOutputStream(output)).use { zos ->
            sourceRoot.walkTopDown().sortedBy { it.path }.forEach { file ->
                if (file.isDirectory) return@forEach
                val rel = file.relativeTo(base).path.replace('\\', '/')
                val entryName = if (includeRootFolder) "$rootFolderName/$rel" else rel
                val safe = sanitizePath(entryName) ?: return@forEach
                val entry = ZipEntry(safe).apply { size = file.length() }
                zos.putNextEntry(entry)
                file.inputStream().use { it.copyTo(zos, 8192) }
                zos.closeEntry()
            }
        }
    }

    fun writeZipFromEntries(output: File, entries: Map<String, ByteArray>) {
        output.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(output)).use { zos ->
            entries.forEach { (path, bytes) ->
                val safe = sanitizePath(path) ?: return@forEach
                zos.putNextEntry(ZipEntry(safe))
                zos.write(bytes)
                zos.closeEntry()
            }
        }
    }

    private fun InputStream.readBytesLimited(limit: Int): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (total < limit) {
            val n = read(buf, 0, minOf(buf.size, limit - total))
            if (n == -1) break
            out.write(buf, 0, n)
            total += n
        }
        return out.toByteArray()
    }
}
