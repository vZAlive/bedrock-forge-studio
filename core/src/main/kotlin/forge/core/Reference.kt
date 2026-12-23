package forge.core

import kotlin.math.abs
import kotlin.math.sqrt

/** Measured on the device. No AI and no network. */
data class Style(val palette: List<Int>, val brightness: Double, val saturation: Double, val contrast: Double)

object Reference {
    private fun a(c: Int) = c ushr 24
    private fun r(c: Int) = c shr 16 and 255
    private fun g(c: Int) = c shr 8 and 255
    private fun b(c: Int) = c and 255
    private fun luma(c: Int) = (0.2126 * r(c) + 0.7152 * g(c) + 0.0722 * b(c)) / 255

    fun analyze(image: Pixels, colors: Int = 8): Style {
        val buckets = HashMap<Int, LongArray>() // count, r, g, b
        var n = 0; var sum = 0.0; var squares = 0.0; var sat = 0.0
        for (c in image.data) {
            if (a(c) < 128) continue
            val key = (r(c) shr 4 shl 8) or (g(c) shr 4 shl 4) or (b(c) shr 4)
            val t = buckets.getOrPut(key) { LongArray(4) }
            t[0]++; t[1] += r(c).toLong(); t[2] += g(c).toLong(); t[3] += b(c).toLong()
            val l = luma(c); n++; sum += l; squares += l * l
            val max = maxOf(r(c), g(c), b(c))
            if (max > 0) sat += (max - minOf(r(c), g(c), b(c))).toDouble() / max
        }
        require(n > 0) { "The image is fully transparent" }
        val palette = buckets.values.sortedByDescending { it[0] }.take(colors).map { t ->
            (0xFF shl 24) or ((t[1] / t[0]).toInt() shl 16) or ((t[2] / t[0]).toInt() shl 8) or (t[3] / t[0]).toInt()
        }
        val mean = sum / n
        return Style(palette, mean, sat / n, sqrt(maxOf(0.0, squares / n - mean * mean)))
    }

    /**
     * 0..100 likeness of a screenshot crop to a texture, comparing only the texture's opaque
     * pixels and ignoring an overall brightness difference (game lighting). A high score is a
     * candidate to check by eye, never proof of an exact match.
     */
    fun similarity(crop: Pixels, texture: Pixels): Int {
        val n = 16
        val x = crop.resize(n, n)
        // Animated textures are vertical strips: compare the first frame.
        val frame = if (texture.height > texture.width && texture.height % texture.width == 0)
            texture.crop(0, 0, texture.width - 1, texture.width - 1) else texture
        val y = frame.resize(n, n)
        val used = (0 until n * n).filter { a(y.data[it]) >= 128 }
        if (used.size < 8) return 0
        val shift = used.sumOf { luma(x.data[it]) - luma(y.data[it]) } / used.size * 255
        var error = 0.0
        for (i in used) {
            val p = x.data[i]; val q = y.data[i]
            error += abs(r(p) - shift - r(q)) + abs(g(p) - shift - g(q)) + abs(b(p) - shift - b(q))
        }
        val mean = error / (used.size * 3) / 255
        return ((1 - mean * 3).coerceIn(0.0, 1.0) * 100).toInt()
    }
}
