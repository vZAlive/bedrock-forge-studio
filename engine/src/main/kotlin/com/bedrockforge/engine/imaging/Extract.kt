package com.bedrockforge.engine.imaging

import kotlin.math.abs

/** A vanilla texture that can be replaced. File names checked against Mojang/bedrock-samples. */
data class PackTarget(val label: String, val path: String, val isItem: Boolean)

object Extract {
    val BLOCKS = listOf(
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
    ).map { PackTarget(it.first, "textures/blocks/${it.second}.png", false) }

    val ITEMS = listOf(
        "Diamond sword" to "diamond_sword", "Netherite sword" to "netherite_sword", "Iron sword" to "iron_sword",
        "Golden sword" to "gold_sword", "Stone sword" to "stone_sword", "Wooden sword" to "wood_sword",
        "Bow" to "bow_standby", "Arrow" to "arrow", "Fishing rod" to "fishing_rod_uncast",
        "Diamond pickaxe" to "diamond_pickaxe", "Diamond axe" to "diamond_axe", "Ender pearl" to "ender_pearl",
        "Golden apple" to "apple_golden", "Apple" to "apple", "Totem" to "totem", "Snowball" to "snowball",
        "Water bucket" to "bucket_water", "Flint and steel" to "flint_and_steel",
        "Splash healing potion" to "potion_bottle_splash_heal"
    ).map { PackTarget(it.first, "textures/items/${it.second}.png", true) }

    /**
     * Straightens a four-sided area of [source] into a [size] square.
     * [corners] are x,y pairs: top left, top right, bottom right, bottom left.
     * Each output pixel is the per-channel median of 25 samples from the middle of its cell,
     * which keeps flat pixel-art colours and ignores bleed from neighbouring cells.
     */
    fun face(source: IntArray, width: Int, height: Int, corners: DoubleArray, size: Int = 16, brightness: Double = 1.0): IntArray {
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

        val out = IntArray(size * size)
        val samples = Array(3) { IntArray(25) }
        for (py in 0 until size) for (px in 0 until size) {
            for (j in 0 until 5) for (i in 0 until 5) {
                val u = (px + 0.2 + i * 0.15) / size
                val v = (py + 0.2 + j * 0.15) / size
                val w = g * u + h * v + 1
                val x = ((a * u + b * v + x0) / w).toInt().coerceIn(0, width - 1)
                val y = ((d * u + e * v + y0) / w).toInt().coerceIn(0, height - 1)
                val c = source[y * width + x]
                samples[0][j * 5 + i] = c shr 16 and 255
                samples[1][j * 5 + i] = c shr 8 and 255
                samples[2][j * 5 + i] = c and 255
            }
            var colour = 255 shl 24
            for (k in 0 until 3) {
                samples[k].sort()
                colour = colour or ((samples[k][12] * brightness).toInt().coerceIn(0, 255) shl (16 - 8 * k))
            }
            out[py * size + px] = colour
        }
        return out
    }

    /**
     * Makes the slot background of an item transparent: flood fills inward from the border
     * through pixels within [tolerance] of the border colour they were reached from.
     */
    fun cutBackground(pixels: IntArray, size: Int, tolerance: Int): IntArray {
        val out = pixels.copyOf()
        val seen = BooleanArray(out.size)
        val queue = ArrayDeque<Pair<Int, Int>>() // index, seed colour
        fun visit(i: Int, seed: Int) {
            if (seen[i]) return
            val c = pixels[i]
            val distance = abs((c shr 16 and 255) - (seed shr 16 and 255)) +
                abs((c shr 8 and 255) - (seed shr 8 and 255)) + abs((c and 255) - (seed and 255))
            if (distance > tolerance) return
            seen[i] = true
            out[i] = 0
            queue.addLast(i to seed)
        }
        for (k in 0 until size) for (i in intArrayOf(k, size * (size - 1) + k, k * size, k * size + size - 1)) visit(i, pixels[i])
        while (queue.isNotEmpty()) {
            val (i, seed) = queue.removeFirst()
            val x = i % size
            if (x > 0) visit(i - 1, seed)
            if (x < size - 1) visit(i + 1, seed)
            if (i >= size) visit(i - size, seed)
            if (i < out.size - size) visit(i + size, seed)
        }
        return out
    }
}
