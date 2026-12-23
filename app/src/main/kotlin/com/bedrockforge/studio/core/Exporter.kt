package com.bedrockforge.studio.core

import android.content.Context
import android.net.Uri
import com.bedrockforge.engine.model.ConflictPolicy
import com.bedrockforge.engine.model.Severity
import com.bedrockforge.engine.model.ValidationReport
import com.bedrockforge.engine.pack.ArchiveUtil
import com.bedrockforge.engine.pack.ManifestFormat
import com.bedrockforge.engine.pack.PackBuilder
import java.io.File

data class ExportResult(
    val uri: Uri?,
    val fileName: String,
    val bytes: Long,
    val report: ValidationReport,
    val message: String
)

class Exporter(
    private val context: Context,
    private val projects: ProjectRepository
) {
    private val workDir = File(context.cacheDir, "exports").apply { mkdirs() }

    fun buildArchive(
        projectId: String,
        kind: ExportKind,
        manifestFormat: ManifestFormat
    ): Triple<File, String, ValidationReport> {
        val info = projects.load(projectId) ?: throw IllegalArgumentException("Project not found")
        val safeName = PackBuilder.safeFolderName(info.displayName)
        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US).format(java.util.Date())
        val staging = File(workDir, "stage_${projectId}_$stamp").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val built = projects.buildPack(projectId, manifestFormat, ConflictPolicy.REPLACE, staging)
        val report = com.bedrockforge.engine.validation.PackValidator.validate(staging)
        when (kind) {
            ExportKind.MCPACK -> {
                val file = File(workDir, "${safeName}_${stamp}.mcpack")
                ArchiveUtil.writeZip(file, built.outputDirectory)
                return Triple(file, file.name, report)
            }
            ExportKind.MCADDON -> {
                val file = File(workDir, "${safeName}_${stamp}.mcaddon")
                ArchiveUtil.writeZip(file, built.outputDirectory)
                return Triple(file, file.name, report)
            }
            ExportKind.BACKUP_ZIP -> {
                val backup = File(workDir, "${safeName}_backup_${stamp}.zip")
                ArchiveUtil.writeZip(backup, projects.projectDir(projectId), includeRootFolder = true, rootFolderName = safeName)
                return Triple(backup, backup.name, report)
            }
        }
    }

    fun saveToUri(file: File, uri: Uri): Long {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            file.inputStream().use { it.copyTo(out, 8192) }
        } ?: throw IllegalStateException("Cannot write to chosen location")
        return file.length()
    }

    fun saveToDownloads(file: File): Uri? = DocumentPicker.saveToDownloads(context, file.name, file.readBytes())

    fun exportAsset(relativePath: String, bytes: ByteArray, name: String): Uri? =
        DocumentPicker.saveToDownloads(context, name.substringBeforeLast('.') + "." + name.substringAfterLast('.'), bytes)

    enum class ExportKind(val label: String, val extension: String) {
        MCPACK(".mcpack", ".mcpack"),
        MCADDON(".mcaddon", ".mcaddon"),
        BACKUP_ZIP("Project Backup", ".zip")
    }

    companion object {
        fun canExport(report: ValidationReport): Boolean = report.errors.none { it.severity == Severity.ERROR }
    }
}
