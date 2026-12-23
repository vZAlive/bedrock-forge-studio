package forge.core

import kotlin.math.*

/**
 * Cubemap maths. World axes: +X east, +Y up, +Z south.
 * The face order (0 south, 1 east, 2 north, 3 west, 4 up, 5 down) comes from a third-party
 * guide, not from official documentation. Check it in game with [calibrationFace].
 */
object Sky {
    private class V(val x: Double, val y: Double, val z: Double) {
        fun dot(o: V) = x * o.x + y * o.y + z * o.z
    }
    private class Face(val forward: V, val right: V, val up: V)

    private val Y = V(0.0, 1.0, 0.0)
    private val faces = listOf(
        Face(V(0.0, 0.0, 1.0), V(-1.0, 0.0, 0.0), Y),
        Face(V(1.0, 0.0, 0.0), V(0.0, 0.0, 1.0), Y),
        Face(V(0.0, 0.0, -1.0), V(1.0, 0.0, 0.0), Y),
        Face(V(-1.0, 0.0, 0.0), V(0.0, 0.0, -1.0), Y),
        Face(Y, V(-1.0, 0.0, 0.0), V(0.0, 0.0, -1.0)),
        Face(V(0.0, -1.0, 0.0), V(-1.0, 0.0, 0.0), V(0.0, 0.0, 1.0))
    )

    fun facePath(i: Int) = "textures/environment/overworld_cubemap/cubemap_$i.png"

    /** One face of an equirectangular (2:1) panorama. The panorama centre lands on face 0. */
    fun faceFromPanorama(pano: Pixels, index: Int, size: Int): Pixels {
        val f = faces[index]
        val out = Pixels(size, size)
        for (py in 0 until size) {
            val v = 1.0 - 2.0 * (py + 0.5) / size
            for (px in 0 until size) {
                val u = 2.0 * (px + 0.5) / size - 1.0
                val x = f.forward.x + u * f.right.x + v * f.up.x
                val y = f.forward.y + u * f.right.y + v * f.up.y
                val z = f.forward.z + u * f.right.z + v * f.up.z
                val lon = atan2(-x, z)
                val lat = atan2(y, sqrt(x * x + z * z))
                out.data[py * size + px] = bilinear(pano,
                    (lon / (2 * PI) + 0.5) * pano.width - 0.5, (0.5 - lat / PI) * pano.height - 0.5)
            }
        }
        return out
    }

    private fun bilinear(p: Pixels, x: Double, y: Double): Int {
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
        val fx = x - x0; val fy = y - y0
        fun at(i: Int, j: Int) = p[Math.floorMod(i, p.width), j.coerceIn(0, p.height - 1)]
        val a = at(x0, y0); val b = at(x0 + 1, y0); val c = at(x0, y0 + 1); val d = at(x0 + 1, y0 + 1)
        var result = 0
        for (shift in 0..24 step 8) {
            val top = (a ushr shift and 255) * (1 - fx) + (b ushr shift and 255) * fx
            val bottom = (c ushr shift and 255) * (1 - fx) + (d ushr shift and 255) * fx
            result = result or ((top * (1 - fy) + bottom * fy).roundToInt() shl shift)
        }
        return result
    }

    /** Perspective view from inside the cube. Yaw turns right, pitch looks up. Radians. */
    fun render(cube: List<Pixels>, yaw: Double, pitch: Double, fov: Double, out: Pixels) {
        require(cube.size == 6) { "A sky needs six faces" }
        val fwd = V(-sin(yaw) * cos(pitch), sin(pitch), cos(yaw) * cos(pitch))
        val right = V(-cos(yaw), 0.0, -sin(yaw))
        val up = V(sin(yaw) * sin(pitch), cos(pitch), -cos(yaw) * sin(pitch))
        val scale = tan(fov / 2)
        for (py in 0 until out.height) {
            val v = (1 - 2 * (py + 0.5) / out.height) * scale * out.height / out.width
            for (px in 0 until out.width) {
                val u = (2 * (px + 0.5) / out.width - 1) * scale
                val d = V(fwd.x + u * right.x + v * up.x, fwd.y + u * right.y + v * up.y, fwd.z + u * right.z + v * up.z)
                var best = 0
                var depth = -1e9
                for (i in 0 until 6) { val k = d.dot(faces[i].forward); if (k > depth) { depth = k; best = i } }
                val img = cube[best]
                val s = ((d.dot(faces[best].right) / depth + 1) / 2 * img.width).toInt().coerceIn(0, img.width - 1)
                val t = ((1 - d.dot(faces[best].up) / depth) / 2 * img.height).toInt().coerceIn(0, img.height - 1)
                out.data[py * out.width + px] = img[s, t]
            }
        }
    }

    private val DIGITS = listOf("111101101101111", "010110010010111", "111001111100111",
        "111001111001111", "101101111001001", "111100111001111")
    val CALIBRATION_COLORS = intArrayOf(0xFFC62828.toInt(), 0xFF2E7D32.toInt(), 0xFF1565C0.toInt(),
        0xFF6A1B9A.toInt(), 0xFF00838F.toInt(), 0xFF5D4037.toInt())

    /** Coloured face with its number and a white bar along the image's top edge. */
    fun calibrationFace(index: Int, size: Int = 128): Pixels {
        val p = Pixels(size, size, IntArray(size * size) { CALIBRATION_COLORS[index] })
        val white = -1
        for (y in 0 until size / 16) for (x in 0 until size) p[x, y] = white
        val cell = size / 10
        DIGITS[index].forEachIndexed { i, c ->
            if (c == '1') for (y in 0 until cell) for (x in 0 until cell)
                p[size / 2 - cell * 3 / 2 + i % 3 * cell + x, size / 2 - cell * 5 / 2 + i / 3 * cell + y] = white
        }
        return p
    }
}
