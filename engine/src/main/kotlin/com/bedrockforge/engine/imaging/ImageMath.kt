package com.bedrockforge.engine.imaging

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object ImageMath {
    fun clamp(v: Int, lo: Int = 0, hi: Int = 255): Int = v.coerceIn(lo, hi)

    fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    fun alpha(p: Int): Int = (p ushr 24) and 0xFF
    fun red(p: Int): Int = (p ushr 16) and 0xFF
    fun green(p: Int): Int = (p ushr 8) and 0xFF
    fun blue(p: Int): Int = p and 0xFF

    fun blend(dst: Int, src: Int): Int {
        val sa = alpha(src)
        if (sa == 0) return dst
        if (sa == 255) return src
        val da = alpha(dst)
        val outA = sa + (da * (255 - sa)) / 255
        if (outA == 0) return 0
        fun mix(d: Int, s: Int) = (s * sa + d * da * (255 - sa) / 255) / outA
        return argb(outA, clamp(mix(red(dst), red(src))), clamp(mix(green(dst), green(src))), clamp(mix(blue(dst), blue(src))))
    }

    fun drawBrush(
        pixels: IntArray, width: Int, height: Int,
        cx: Int, cy: Int, radius: Int, color: Int, erase: Boolean = false
    ): Boolean {
        var changed = false
        val r2 = radius * radius
        for (y in max(0, cy - radius)..min(height - 1, cy + radius)) {
            for (x in max(0, cx - radius)..min(width - 1, cx + radius)) {
                if ((x - cx) * (x - cx) + (y - cy) * (y - cy) <= r2) {
                    val idx = y * width + x
                    val next = if (erase) 0 else blend(pixels[idx], color)
                    if (pixels[idx] != next) { pixels[idx] = next; changed = true }
                }
            }
        }
        return changed
    }

    fun drawLine(
        pixels: IntArray, width: Int, height: Int,
        x0: Int, y0: Int, x1: Int, y1: Int, radius: Int, color: Int, erase: Boolean
    ): Boolean {
        var changed = false
        val steps = max(abs(x1 - x0), abs(y1 - y0))
        if (steps == 0) return drawBrush(pixels, width, height, x0, y0, radius, color, erase)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val x = (x0 + (x1 - x0) * t).roundToInt()
            val y = (y0 + (y1 - y0) * t).roundToInt()
            changed = drawBrush(pixels, width, height, x, y, radius, color, erase) || changed
        }
        return changed
    }

    fun floodFill(pixels: IntArray, width: Int, height: Int, startX: Int, startY: Int, color: Int): Boolean {
        if (startX !in 0 until width || startY !in 0 until height) return false
        val target = pixels[startY * width + startX]
        if (target == color) return false
        val visited = BooleanArray(width * height)
        val stack = ArrayDeque<Int>()
        stack.add(startY * width + startX)
        var changed = false
        while (stack.isNotEmpty()) {
            val idx = stack.removeLast()
            if (visited[idx] || pixels[idx] != target) continue
            visited[idx] = true
            pixels[idx] = color
            changed = true
            val x = idx % width
            val y = idx / width
            if (x > 0) stack.add(idx - 1)
            if (x < width - 1) stack.add(idx + 1)
            if (y > 0) stack.add(idx - width)
            if (y < height - 1) stack.add(idx + width)
        }
        return changed
    }

    fun copy(pixels: IntArray, width: Int, height: Int): Triple<IntArray, Int, Int> =
        Triple(pixels.copyOf(), width, height)

    fun crop(pixels: IntArray, width: Int, height: Int, left: Int, top: Int, right: Int, bottom: Int): Triple<IntArray, Int, Int> {
        val l = left.coerceIn(0, width - 1)
        val t = top.coerceIn(0, height - 1)
        val r = right.coerceIn(l + 1, width)
        val b = bottom.coerceIn(t + 1, height)
        val nw = r - l
        val nh = b - t
        val out = IntArray(nw * nh)
        for (y in 0 until nh) System.arraycopy(pixels, (t + y) * width + l, out, y * nw, nw)
        return Triple(out, nw, nh)
    }

    fun resizeNearest(pixels: IntArray, width: Int, height: Int, newWidth: Int, newHeight: Int): IntArray {
        require(newWidth > 0 && newHeight > 0)
        val out = IntArray(newWidth * newHeight)
        for (y in 0 until newHeight) {
            val sy = min(height - 1, y * height / newHeight)
            for (x in 0 until newWidth) {
                val sx = min(width - 1, x * width / newWidth)
                out[y * newWidth + x] = pixels[sy * width + sx]
            }
        }
        return out
    }

    fun rotate90(pixels: IntArray, width: Int, height: Int, clockwise: Boolean): Triple<IntArray, Int, Int> {
        val nw = height
        val nh = width
        val out = IntArray(nw * nh)
        for (y in 0 until height) for (x in 0 until width) {
            val nx = if (clockwise) height - 1 - y else y
            val ny = if (clockwise) x else width - 1 - x
            out[ny * nw + nx] = pixels[y * width + x]
        }
        return Triple(out, nw, nh)
    }

    fun flip(pixels: IntArray, width: Int, height: Int, horizontal: Boolean): IntArray {
        val out = IntArray(pixels.size)
        for (y in 0 until height) for (x in 0 until width) {
            val nx = if (horizontal) width - 1 - x else x
            val ny = if (!horizontal) height - 1 - y else y
            out[ny * width + nx] = pixels[y * width + x]
        }
        return out
    }

    data class ColorStats(
        val averageRgb: Int,
        val brightness: Float,
        val contrast: Float,
        val saturation: Float,
        val palette: List<Int>,
        val dominant: Int
    )

    fun analyzeColors(pixels: IntArray, sampleStep: Int = 1, paletteSize: Int = 12): ColorStats {
        var rSum = 0L; var gSum = 0L; var bSum = 0L; var count = 0L
        var lumSum = 0.0; var lumSq = 0.0; var satSum = 0.0
        val buckets = HashMap<Int, Int>()
        for (i in pixels.indices step max(1, sampleStep)) {
            val p = pixels[i]
            if (alpha(p) < 32) continue
            val r = red(p); val g = green(p); val b = blue(p)
            rSum += r; gSum += g; bSum += b; count++
            val lum = 0.2126 * r + 0.7152 * g + 0.0722 * b
            lumSum += lum; lumSq += lum * lum
            val mx = maxOf(r, g, b); val mn = minOf(r, g, b)
            satSum += if (mx == 0) 0.0 else (mx - mn).toDouble() / mx
            val key = ((r ushr 4) shl 8) or ((g ushr 4) shl 4) or (b ushr 4)
            buckets[key] = (buckets[key] ?: 0) + 1
        }
        if (count == 0L) return ColorStats(0, 0f, 0f, 0f, emptyList(), 0)
        val avgLum = lumSum / count
        val variance = max(0.0, lumSq / count - avgLum * avgLum)
        val palette = buckets.entries.sortedByDescending { it.value }.take(paletteSize).map { (k, _) ->
            argb(255, ((k ushr 8) and 0xF) * 17, ((k ushr 4) and 0xF) * 17, (k and 0xF) * 17)
        }
        val avg = argb(255, (rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
        return ColorStats(
            averageRgb = avg,
            brightness = (avgLum / 255.0).toFloat(),
            contrast = (sqrt(variance) / 128.0).toFloat(),
            saturation = (satSum / count).toFloat(),
            palette = palette,
            dominant = palette.firstOrNull() ?: avg
        )
    }

    /** Perceptual distance in [0, 1]; 1 means identical average color and palette. */
    fun colorSimilarity(a: ColorStats, b: ColorStats): Float {
        val dr = (red(a.averageRgb) - red(b.averageRgb)) / 255.0
        val dg = (green(a.averageRgb) - green(b.averageRgb)) / 255.0
        val db = (blue(a.averageRgb) - blue(b.averageRgb)) / 255.0
        val dist = sqrt((dr * dr + dg * dg + db * db) / 3.0)
        val brightDiff = abs(a.brightness - b.brightness)
        val satDiff = abs(a.saturation - b.saturation)
        val score = 1.0 - (0.55 * dist + 0.25 * brightDiff + 0.20 * satDiff)
        return score.coerceIn(0.0, 1.0).toFloat()
    }

    /** Estimates the fraction of the top of the image that looks like unobstructed sky. */
    fun estimateSkyRegion(pixels: IntArray, width: Int, height: Int): Int {
        if (height < 4 || width < 4) return height / 2
        val rowColors = (0 until height).map { y ->
            val step = max(1, width / 64)
            var r = 0L; var g = 0L; var b = 0L; var n = 0
            for (x in 0 until width step step) {
                val p = pixels[y * width + x]
                r += red(p); g += green(p); b += blue(p); n++
            }
            Triple(r.toDouble() / n, g.toDouble() / n, b.toDouble() / n)
        }
        var lastSkyRow = 0
        for (y in 1 until height) {
            val prev = rowColors[y - 1]
            val cur = rowColors[y]
            val delta = sqrt((cur.first - prev.first).pow2() + (cur.second - prev.second).pow2() + (cur.third - prev.third).pow2())
            if (delta > 48.0) break
            lastSkyRow = y
        }
        return max(8, min(height / 2, lastSkyRow + (height / 20)))
    }

    private fun Double.pow2(): Double = this * this

    /**
     * Extends a sky strip into a full square using edge-clamped gradient extrapolation.
     * This produces a plausible approximation from a screenshot, not a real 360 panorama.
     */
    fun extendSkyStrip(
        pixels: IntArray, width: Int, height: Int, targetSize: Int
    ): IntArray {
        val out = IntArray(targetSize * targetSize)
        val srcH = max(1, height)
        for (y in 0 until targetSize) {
            val sy = (y.toFloat() / targetSize * srcH).toInt().coerceIn(0, srcH - 1)
            val fade = (y.toFloat() / targetSize)
            for (x in 0 until targetSize) {
                val sx = (x.toFloat() / targetSize * width).toInt().coerceIn(0, width - 1)
                val base = pixels[sy * width + sx]
                val bottomRow = pixels[(srcH - 1) * width + sx]
                val r = clamp((red(base) * (1 - fade * 0.35) + red(bottomRow) * fade * 0.35).roundToInt())
                val g = clamp((green(base) * (1 - fade * 0.35) + green(bottomRow) * fade * 0.35).roundToInt())
                val b = clamp((blue(base) * (1 - fade * 0.35) + blue(bottomRow) * fade * 0.35).roundToInt())
                out[y * targetSize + x] = argb(255, r, g, b)
            }
        }
        return out
    }

    /**
     * Converts an equirectangular (2:1) panorama into six square cubemap faces.
     * Face order matches Bedrock's overworld_cubemap:
     * 0 = South (+Z), 1 = East (+X), 2 = North (-Z), 3 = West (-X), 4 = Up (+Y), 5 = Down (-Y).
     */
    fun equirectToCubemap(
        src: IntArray, srcW: Int, srcH: Int, faceSize: Int
    ): List<IntArray> = (0..5).map { face -> cubemapFaceFromEquirect(src, srcW, srcH, faceSize, face) }

    fun cubemapFaceFromEquirect(
        src: IntArray, srcW: Int, srcH: Int, size: Int, face: Int
    ): IntArray {
        require(face in 0..5)
        val out = IntArray(size * size)
        for (y in 0 until size) {
            val v = 2.0 * (y + 0.5) / size - 1.0
            for (x in 0 until size) {
                val u = 2.0 * (x + 0.5) / size - 1.0
                val d = faceDirection(face, u, v)
                val len = sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2])
                val dx = d[0] / len; val dy = d[1] / len; val dz = d[2] / len
                val lon = atan2(dz, dx)
                val lat = asin(dy.coerceIn(-1.0, 1.0))
                val eqU = ((lon / (2.0 * Math.PI) + 0.5) % 1.0 + 1.0) % 1.0
                val eqV = (0.5 - lat / Math.PI).coerceIn(0.0, 1.0)
                out[y * size + x] = sampleBilinear(src, srcW, srcH, eqU * (srcW - 1), eqV * (srcH - 1))
            }
        }
        return out
    }

    private fun faceDirection(face: Int, u: Double, v: Double): DoubleArray = when (face) {
        0 -> doubleArrayOf(u, -v, 1.0)
        1 -> doubleArrayOf(1.0, -v, -u)
        2 -> doubleArrayOf(-u, -v, -1.0)
        3 -> doubleArrayOf(-1.0, -v, u)
        4 -> doubleArrayOf(u, 1.0, v)
        5 -> doubleArrayOf(u, -1.0, -v)
        else -> doubleArrayOf(0.0, 0.0, 1.0)
    }

    private fun sampleBilinear(src: IntArray, w: Int, h: Int, fx: Double, fy: Double): Int {
        val x0 = fx.toInt().coerceIn(0, w - 1)
        val y0 = fy.toInt().coerceIn(0, h - 1)
        val x1 = min(w - 1, x0 + 1)
        val y1 = min(h - 1, y0 + 1)
        val tx = (fx - x0).coerceIn(0.0, 1.0)
        val ty = (fy - y0).coerceIn(0.0, 1.0)
        val p00 = src[y0 * w + x0]; val p10 = src[y0 * w + x1]
        val p01 = src[y1 * w + x0]; val p11 = src[y1 * w + x1]
        fun ch(f: (Int) -> Int) = (
            f(p00) * (1 - tx) * (1 - ty) + f(p10) * tx * (1 - ty) +
                f(p01) * (1 - tx) * ty + f(p11) * tx * ty
            ).roundToInt().coerceIn(0, 255)
        return argb(ch(::alpha), ch(::red), ch(::green), ch(::blue))
    }

    /** Builds an approximate cubemap from a single rectangular sky screenshot. */
    fun screenshotToApproxCubemap(
        pixels: IntArray, width: Int, height: Int, faceSize: Int
    ): List<IntArray> {
        val skyRows = estimateSkyRegion(pixels, width, height)
        val strip = crop(pixels, width, height, 0, 0, width, max(2, skyRows)).first
        val stripHeight = max(2, skyRows)
        val side = extendSkyStrip(strip, width, stripHeight, faceSize)
        val topRowStats = analyzeColors(strip, max(1, width / 64), 4)
        val zenith = IntArray(faceSize * faceSize) { topRowStats.averageRgb or (0xFF shl 24) }
        val nadir = IntArray(faceSize * faceSize) {
            argb(255, (red(topRowStats.averageRgb) * 0.45).roundToInt(),
                (green(topRowStats.averageRgb) * 0.48).roundToInt(),
                (blue(topRowStats.averageRgb) * 0.55).roundToInt())
        }
        return listOf(side, side, side, side, zenith, nadir)
    }
}
