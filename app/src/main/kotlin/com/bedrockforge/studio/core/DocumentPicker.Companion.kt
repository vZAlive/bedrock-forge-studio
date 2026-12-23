package com.bedrockforge.studio.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class DocumentPicker(activity: ComponentActivity) {
    private var singleCallback: ((Uri) -> Unit)? = null
    private var multiCallback: ((List<Uri>) -> Unit)? = null
    private var createCallback: ((Uri) -> Unit)? = null

    private val openSingle: ActivityResultLauncher<Array<String>> =
        activity.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                persist(activity, uri)
                singleCallback?.invoke(uri)
            }
        }

    private val openMultiple: ActivityResultLauncher<Array<String>> =
        activity.registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                uris.forEach { persist(activity, it) }
                multiCallback?.invoke(uris)
            }
        }

    private val createDocument: ActivityResultLauncher<String> =
        activity.registerForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
            if (uri != null) createCallback?.invoke(uri)
        }

    fun pickOne(types: Array<String>, onResult: (Uri) -> Unit) {
        singleCallback = onResult
        openSingle.launch(types)
    }

    fun pickMany(types: Array<String>, onResult: (List<Uri>) -> Unit) {
        multiCallback = onResult
        openMultiple.launch(types)
    }

    fun createExport(name: String, onResult: (Uri) -> Unit) {
        createCallback = onResult
        createDocument.launch(name)
    }

    companion object {
        val IMAGE_TYPES = arrayOf("image/png", "image/jpeg", "image/webp")
        val AUDIO_TYPES = arrayOf("audio/ogg", "audio/wav", "audio/mpeg", "audio/*")
        val ARCHIVE_TYPES = arrayOf("application/zip", "application/octet-stream", "*/*")

        fun persist(context: Context, uri: Uri) {
            runCatching {
                val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, flags)
            }
        }

        fun saveToDownloads(context: Context, name: String, bytes: ByteArray): Uri? {
            val values = android.content.ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, "application/zip")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
            return runCatching {
                resolver.openOutputStream(uri)?.use { it.write(bytes) }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            }.getOrNull()
        }

        fun openExported(context: Context, uri: Uri, mime: String = "application/octet-stream"): Boolean {
            return runCatching {
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, mime)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ContextCompat.startActivity(context, intent, null)
                true
            }.getOrDefault(false)
        }

        fun fileName(context: Context, uri: Uri): String {
            val name = context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
            return name ?: uri.lastPathSegment ?: "asset"
        }
    }
}
