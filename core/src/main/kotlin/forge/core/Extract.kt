package forge.core

/** A vanilla texture that can be replaced. Names checked against Mojang/bedrock-samples. */
data class BlockTarget(val label: String, val file: String) {
    val path get() = "textures/blocks/$file.png"
}

object Extract {
    val TARGETS = listOf(
        "Stone" to "stone", "Cobblestone" to "cobblestone", "Dirt" to "dirt", "Oak planks" to "planks_oak",
        "Oak log side" to "log_oak", "Oak log top" to "log_oak_top", "Obsidian" to "obsidian", "Sand" to "sand",
        "Gravel" to "gravel", "Glass" to "glass", "Netherrack" to "netherrack", "End stone" to "end_stone",
        "White wool" to "wool_colored_white", "Stone bricks" to "stonebrick", "Bricks" to "brick",
        "Sandstone side" to "sandstone_normal", "Deepslate side" to "deepslate/deepslate", "Bedrock" to "bedrock",
        "Iron ore" to "iron_ore", "Gold ore" to "gold_ore", "Diamond ore" to "diamond_ore",
        "Iron block" to "iron_block", "Gold block" to "gold_block", "Diamond block" to "diamond_block",
        "Emerald block" to "emerald_block", "Glowstone" to "glowstone", "Bookshelf" to "bookshelf",
        "Crafting table front" to "crafting_table_front", "Crafting table top" to "crafting_table_top",
        "TNT side" to "tnt_side"
    ).map { BlockTarget(it.first, it.second) }

    /**
     * Straightens a four-sided area of [source] into a [size] square.
     * [corners] are x,y pairs: top left, top right, bottom right, bottom left.
     * Each output pixel is the per-channel median of 25 samples from the middle of its cell,
     * which keeps flat pixel-art colours and ignores bleed from neighbouring cells.
     */
    fun face(source: Pixels, corners: DoubleArray, size: Int = 16, brightness: Double = 1.0): Pixels {
        require(corners.size == 8) { "Four corners are needed" }
        val (x0, y0, x1, y1) = corners.slice(0..3)
        val (x2, y2, x3, y3) = corners.slice(4..7)
        // Projective map from the unit square to the four corners.
        val dx1 = x1 - x2; val dx2 = x3 - x2; val dx3 = x0 - x1 + x2 - x3
        val dy1 = y1 - y2; val dy2 = y3 - y2; val dy3 = y0 - y1 + y2 - y3
        val det = dx1 * dy2 - dx2 * dy1
        require(Math.abs(det) > 1e-6) { "Those corners do not form a four-sided area" }
        val g = (dx3 * dy2 - dx2 * dy3) / det
        val h = (dx1 * dy3 - dx3 * dy1) / det
        val a = x1 - x0 + g * x1; val b = x3 - x0 + h * x3
        val d = y1 - y0 + g * y1; val e = y3 - y0 + h * y3

        val out = Pixels(size, size)
        val samples = Array(3) { IntArray(25) }
        for (py in 0 until size) for (px in 0 until size) {
            for (j in 0 until 5) for (i in 0 until 5) {
                val u = (px + 0.2 + i * 0.15) / size
                val v = (py + 0.2 + j * 0.15) / size
                val w = g * u + h * v + 1
                val x = ((a * u + b * v + x0) / w).toInt().coerceIn(0, source.width - 1)
                val y = ((d * u + e * v + y0) / w).toInt().coerceIn(0, source.height - 1)
                val c = source[x, y]
                samples[0][j * 5 + i] = c shr 16 and 255
                samples[1][j * 5 + i] = c shr 8 and 255
                samples[2][j * 5 + i] = c and 255
            }
            var colour = 255 shl 24
            for (k in 0 until 3) {
                samples[k].sort()
                colour = colour or ((samples[k][12] * brightness).toInt().coerceIn(0, 255) shl (16 - 8 * k))
            }
            out[px, py] = colour
        }
        return out
    }
}
