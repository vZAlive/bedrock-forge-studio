package com.bedrockforge.studio.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.bedrockforge.engine.pack.PngCodec
import java.io.ByteArrayOutputStream

object ImageCodec {
    private const val MAX_DIMENSION = 2048

    fun toPixels(bitmap: Bitmap): PngCodec.Image {
        val w = bitmap.width
        val h = bitmap.height
        val pixels = IntArray(w * h)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        return PngCodec.Image(w, h, pixels)
    }

    fun toBitmap(image: PngCodec.Image): Bitmap {
        val bitmap = Bitmap.createBitmap(image.width, image.height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(image.pixels, 0, image.width, 0, 0, image.width, image.height)
        return bitmap
    }

    fun decode(bytes: ByteArray, maxDimension: Int = MAX_DIMENSION): PngCodec.Image {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val w = opts.outWidth
        val h = opts.outHeight
        if (w <= 0 || h <= 0) throw IllegalArgumentException("Unsupported or empty image")
        var sample = 1
        while (maxOf(w / sample, h / sample) > maxDimension) sample *= 2
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
            ?: throw IllegalArgumentException("Could not decode image data")
        return try {
            toPixels(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun decodeUri(context: Context, uri: Uri, maxDimension: Int = MAX_DIMENSION): PngCodec.Image {
        context.contentResolver.openInputStream(uri).use { input ->
            val bytes = input?.readBytes() ?: throw IllegalArgumentException("Cannot read selected image")
            return decode(bytes, maxDimension)
        }
    }

    fun encodePng(image: PngCodec.Image): ByteArray = PngCodec.encode(image.pixels, image.width, image.height)

    fun compress(image: PngCodec.Image, format: Bitmap.CompressFormat, quality: Int = 95): ByteArray {
        if (format == Bitmap.CompressFormat.PNG) return encodePng(image)
        val bitmap = toBitmap(image)
        val out = ByteArrayOutputStream()
        val ok = bitmap.compress(format, quality, out)
        bitmap.recycle()
        if (!ok) throw IllegalArgumentException("Failed to encode image")
        return out.toByteArray()
    }

    fun formatForExtension(ext: String): Bitmap.CompressFormat = when (ext.lowercase()) {
        "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG
        "webp" -> Bitmap.CompressFormat.WEBP
        else -> Bitmap.CompressFormat.PNG
    }
}
