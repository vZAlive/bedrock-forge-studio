package forge.studio

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import forge.core.Pixels
import java.io.File
import java.io.OutputStream

object Bitmaps {
    /** Reads straight (non premultiplied) colours. Refuses or downsamples beyond [max] pixels a side. */
    fun load(file: File, max: Int, downsample: Boolean): Pixels {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        require(bounds.outWidth > 0) { "Not a readable image (TGA is not supported here)" }
        val side = maxOf(bounds.outWidth, bounds.outHeight)
        require(downsample || side <= max) { "Image is ${bounds.outWidth}x${bounds.outHeight}; the limit here is $max" }
        var sample = 1
        while (side / sample > max) sample *= 2
        val bitmap = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample; inPremultiplied = false })
            ?: error("Could not decode the image")
        val p = Pixels(bitmap.width, bitmap.height)
        bitmap.getPixels(p.data, 0, p.width, 0, 0, p.width, p.height)
        bitmap.recycle()
        return p
    }

    fun toBitmap(p: Pixels): Bitmap = Bitmap.createBitmap(p.data, p.width, p.height, Bitmap.Config.ARGB_8888)
    fun toImage(p: Pixels): ImageBitmap = toBitmap(p).asImageBitmap()

    fun write(p: Pixels, format: Bitmap.CompressFormat, out: OutputStream) {
        val bitmap = Bitmap.createBitmap(p.width, p.height, Bitmap.Config.ARGB_8888)
        bitmap.isPremultiplied = false
        bitmap.setPixels(p.data, 0, p.width, 0, 0, p.width, p.height)
        try {
            check(bitmap.compress(format, 95, out)) { "Could not encode the image" }
        } finally {
            bitmap.recycle()
        }
    }
}
