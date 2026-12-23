package forge.core

/** ARGB image with the editing operations. Pure Kotlin so every tool is unit tested. */
class Pixels(val width: Int, val height: Int, val data: IntArray = IntArray(width * height)) {
    init { require(width > 0 && height > 0 && data.size == width * height) { "Invalid image size" } }

    fun copy() = Pixels(width, height, data.copyOf())
    fun inside(x: Int, y: Int) = x in 0 until width && y in 0 until height
    operator fun get(x: Int, y: Int) = data[y * width + x]
    operator fun set(x: Int, y: Int, c: Int) { if (inside(x, y)) data[y * width + x] = c }

    /** Square brush along a line. Colour 0 erases. */
    fun stroke(x0: Int, y0: Int, x1: Int, y1: Int, color: Int, size: Int = 1) {
        val dx = Math.abs(x1 - x0); val dy = -Math.abs(y1 - y0)
        val sx = if (x0 < x1) 1 else -1; val sy = if (y0 < y1) 1 else -1
        var x = x0; var y = y0; var err = dx + dy
        while (true) {
            val o = (size - 1) / 2
            for (j in 0 until size) for (i in 0 until size) set(x - o + i, y - o + j, color)
            if (x == x1 && y == y1) return
            val e = 2 * err
            if (e >= dy) { err += dy; x += sx }
            if (e <= dx) { err += dx; y += sy }
        }
    }

    fun fill(x: Int, y: Int, color: Int) {
        if (!inside(x, y)) return
        val from = this[x, y]
        if (from == color) return
        val stack = ArrayDeque<Int>()
        fun push(i: Int) { if (data[i] == from) { data[i] = color; stack.addLast(i) } }
        push(y * width + x)
        while (stack.isNotEmpty()) {
            val i = stack.removeLast()
            val px = i % width
            if (px > 0) push(i - 1)
            if (px < width - 1) push(i + 1)
            if (i >= width) push(i - width)
            if (i < data.size - width) push(i + width)
        }
    }

    private fun remap(w: Int, h: Int, source: (Int, Int) -> Int) =
        Pixels(w, h, IntArray(w * h) { source(it % w, it / w) })

    fun flipHorizontal() = remap(width, height) { x, y -> this[width - 1 - x, y] }
    fun flipVertical() = remap(width, height) { x, y -> this[x, height - 1 - y] }
    fun rotateClockwise() = remap(height, width) { x, y -> this[y, height - 1 - x] }

    /** Nearest neighbour, so pixel art stays sharp. */
    fun resize(w: Int, h: Int) = remap(w, h) { x, y -> this[x * width / w, y * height / h] }

    /** Corners in either order, clamped to the image. */
    fun crop(ax: Int, ay: Int, bx: Int, by: Int): Pixels {
        val l = minOf(ax, bx).coerceIn(0, width - 1); val r = maxOf(ax, bx).coerceIn(0, width - 1)
        val t = minOf(ay, by).coerceIn(0, height - 1); val b = maxOf(ay, by).coerceIn(0, height - 1)
        return remap(r - l + 1, b - t + 1) { x, y -> this[l + x, t + y] }
    }
}

/** Undo/redo snapshots, bounded by total pixels held. */
class History(private val maxPixels: Int = 4_000_000) {
    private val undo = ArrayDeque<Pixels>()
    private val redo = ArrayDeque<Pixels>()
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    /** Call with the image as it was before a change. */
    fun record(before: Pixels) {
        undo.addLast(before.copy())
        redo.clear()
        var held = undo.sumOf { it.data.size }
        while (held > maxPixels && undo.size > 1) held -= undo.removeFirst().data.size
    }

    fun undo(current: Pixels): Pixels = undo.removeLastOrNull()?.also { redo.addLast(current.copy()) } ?: current
    fun redo(current: Pixels): Pixels = redo.removeLastOrNull()?.also { undo.addLast(current.copy()) } ?: current
}
