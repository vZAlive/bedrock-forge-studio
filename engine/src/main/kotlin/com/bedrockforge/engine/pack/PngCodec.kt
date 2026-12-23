package com.bedrockforge.engine.pack

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Lossless, streaming-friendly PNG codec for 8-bit RGBA pixel arrays.
 * Supports decoding common Bedrock PNG variants (RGBA, RGB, grayscale, palette,
 * with all PNG scanline filters) and encoding RGBA with adaptive filtering.
 */
object PngCodec {
    const val MAX_PIXELS = 32_000_000
    private val SIGNATURE = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    data class Image(val width: Int, val height: Int, val pixels: IntArray)

    fun decode(bytes: ByteArray): Image {
        if (bytes.size < 8 || !bytes.copyOfRange(0, 8).contentEquals(SIGNATURE)) {
            throw IllegalArgumentException("Not a PNG file")
        }
        var offset = 8
        var width = 0
        var height = 0
        var bitDepth = 8
        var colorType = 6
        var interlace = 0
        var palette: ByteArray? = null
        var transparency: ByteArray? = null
        val idat = ByteArrayOutputStream()

        while (offset + 8 <= bytes.size) {
            val length = readInt(bytes, offset)
            if (length < 0 || offset + 12 + length > bytes.size) {
                throw IllegalArgumentException("Truncated PNG chunk")
            }
            val type = String(bytes, offset + 4, 4, Charsets.US_ASCII)
            val data = bytes.copyOfRange(offset + 8, offset + 8 + length)
            val crc = readInt(bytes, offset + 8 + length)
            val computed = crc32(bytes, offset + 4, 4 + length)
            if (crc != computed) throw IllegalArgumentException("Invalid CRC in PNG chunk '$type'")
            offset += 12 + length

            when (type) {
                "IHDR" -> {
                    if (length != 13) throw IllegalArgumentException("Invalid IHDR length")
                    width = readInt(data, 0)
                    height = readInt(data, 4)
                    bitDepth = data[8].toInt() and 0xFF
                    colorType = data[9].toInt() and 0xFF
                    interlace = data[12].toInt() and 0xFF
                    if (width <= 0 || height <= 0 || width.toLong() * height > MAX_PIXELS) {
                        throw IllegalArgumentException("PNG dimensions out of safe range")
                    }
                    val validDepth = when (colorType) {
                        0 -> setOf(1, 2, 4, 8, 16)
                        2, 4, 6 -> setOf(8, 16)
                        3 -> setOf(1, 2, 4, 8)
                        else -> emptySet()
                    }
                    if (bitDepth !in validDepth) throw IllegalArgumentException("Unsupported PNG bit depth $bitDepth")
                    if (interlace != 0) throw IllegalArgumentException("Interlaced PNG is not supported")
                }
                "PLTE" -> palette = data
                "tRNS" -> transparency = data
                "IDAT" -> idat.write(data)
                "IEND" -> break
            }
        }
        if (width == 0 || height == 0) throw IllegalArgumentException("PNG missing IHDR")

        val channels = when (colorType) {
            0 -> 1; 2 -> 3; 3 -> 1; 4 -> 2; 6 -> 4
            else -> throw IllegalArgumentException("Unsupported PNG color type $colorType")
        }
        val inflated = inflate(idat.toByteArray())
        val bytesPerPixel = maxOf(1, (channels * bitDepth + 7) / 8)
        val rowBytes = (width * channels * bitDepth + 7) / 8
        val expected = (rowBytes + 1) * height
        if (inflated.size < expected) throw IllegalArgumentException("Truncated PNG pixel data")

        val pixels = IntArray(width * height)
        val prev = ByteArray(rowBytes)
        val current = ByteArray(rowBytes)
        var pos = 0
        for (y in 0 until height) {
            val filter = inflated[pos++].toInt() and 0xFF
            System.arraycopy(inflated, pos, current, 0, rowBytes)
            pos += rowBytes
            unfilter(filter, current, prev, bytesPerPixel)
            for (x in 0 until width) {
                pixels[y * width + x] = readPixel(
                    current, x, bitDepth, colorType, palette, transparency
                )
            }
            System.arraycopy(current, 0, prev, 0, rowBytes)
        }
        return Image(width, height, pixels)
    }

    fun encode(pixels: IntArray, width: Int, height: Int): ByteArray {
        require(pixels.size == width * height) { "Pixel buffer size mismatch" }
        require(width > 0 && height > 0 && width.toLong() * height <= MAX_PIXELS) { "Image too large" }
        val out = ByteArrayOutputStream()
        out.write(SIGNATURE)

        val ihdr = ByteArray(13)
        writeInt(ihdr, 0, width)
        writeInt(ihdr, 4, height)
        ihdr[8] = 8
        ihdr[9] = 6
        writeChunk(out, "IHDR", ihdr)

        val raw = ByteArrayOutputStream((width * 4 + 1) * height)
        val prev = ByteArray(width * 4)
        val row = ByteArray(width * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val p = pixels[y * width + x]
                val i = x * 4
                row[i] = ((p ushr 16) and 0xFF).toByte()
                row[i + 1] = ((p ushr 8) and 0xFF).toByte()
                row[i + 2] = (p and 0xFF).toByte()
                row[i + 3] = ((p ushr 24) and 0xFF).toByte()
            }
            val filter = chooseFilter(row, prev)
            raw.write(filter)
            for (i in row.indices) {
                val left = if (i >= 4) row[i - 4].toInt() and 0xFF else 0
                val up = prev[i].toInt() and 0xFF
                val upLeft = if (i >= 4) prev[i - 4].toInt() and 0xFF else 0
                raw.write(filterByte(filter, row[i].toInt() and 0xFF, left, up, upLeft))
            }
            System.arraycopy(row, 0, prev, 0, row.size)
        }
        writeChunk(out, "IDAT", deflate(raw.toByteArray()))
        writeChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun chooseFilter(row: ByteArray, prev: ByteArray): Int {
        var bestScore = Long.MAX_VALUE
        var best = 0
        for (filter in 0..4) {
            var score = 0L
            for (i in row.indices) {
                val left = if (i >= 4) row[i - 4].toInt() and 0xFF else 0
                val up = prev[i].toInt() and 0xFF
                val upLeft = if (i >= 4) prev[i - 4].toInt() and 0xFF else 0
                val v = filterByte(filter, row[i].toInt() and 0xFF, left, up, upLeft)
                score += kotlin.math.abs(128 - v)
            }
            if (score < bestScore) { bestScore = score; best = filter }
        }
        return best
    }

    private fun filterByte(filter: Int, x: Int, a: Int, b: Int, c: Int): Int = when (filter) {
        0 -> x
        1 -> (x - a) and 0xFF
        2 -> (x - b) and 0xFF
        3 -> (x - ((a + b) / 2)) and 0xFF
        4 -> (x - paeth(a, b, c)) and 0xFF
        else -> x
    }

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = kotlin.math.abs(p - a)
        val pb = kotlin.math.abs(p - b)
        val pc = kotlin.math.abs(p - c)
        return when {
            pa <= pb && pa <= pc -> a
            pb <= pc -> b
            else -> c
        }
    }

    private fun unfilter(filter: Int, cur: ByteArray, prev: ByteArray, bpp: Int) {
        for (i in cur.indices) {
            val x = cur[i].toInt() and 0xFF
            val a = if (i >= bpp) cur[i - bpp].toInt() and 0xFF else 0
            val b = prev[i].toInt() and 0xFF
            val c = if (i >= bpp) prev[i - bpp].toInt() and 0xFF else 0
            val value = when (filter) {
                0 -> x
                1 -> (x + a) and 0xFF
                2 -> (x + b) and 0xFF
                3 -> (x + ((a + b) / 2)) and 0xFF
                4 -> (x + paeth(a, b, c)) and 0xFF
                else -> throw IllegalArgumentException("Unknown PNG filter $filter")
            }
            cur[i] = value.toByte()
        }
    }

    private fun readPixel(
        row: ByteArray,
        x: Int,
        bitDepth: Int,
        colorType: Int,
        palette: ByteArray?,
        transparency: ByteArray?
    ): Int {
        fun sample(index: Int): Int {
            if (bitDepth == 8) return row[index].toInt() and 0xFF
            if (bitDepth == 16) return row[index * 2].toInt() and 0xFF
            val bitPos = index * bitDepth
            val byte = row[bitPos / 8].toInt() and 0xFF
            val shift = 8 - bitDepth - (bitPos % 8)
            return (byte ushr shift) and ((1 shl bitDepth) - 1)
        }

        fun scale(v: Int): Int = when (bitDepth) {
            8 -> v
            16 -> v
            1 -> if (v == 1) 255 else 0
            2 -> v * 85
            4 -> v * 17
            else -> v
        }

        return when (colorType) {
            0 -> {
                val g = scale(sample(x))
                val a = when {
                    bitDepth == 16 -> row[x * 2 + 1].toInt() and 0xFF
                    transparency != null && transparency.size >= 2 -> {
                        val t = (transparency[0].toInt() shl 8) or (transparency[1].toInt() and 0xFF)
                        if (g == t) 0 else 255
                    }
                    else -> 255
                }
                packArgb(a, g, g, g)
            }
            2 -> {
                val base = x * 3 * (bitDepth / 8)
                val r = if (bitDepth == 16) row[base].toInt() and 0xFF else row[x * 3].toInt() and 0xFF
                val g = if (bitDepth == 16) row[base + 2].toInt() and 0xFF else row[x * 3 + 1].toInt() and 0xFF
                val b = if (bitDepth == 16) row[base + 4].toInt() and 0xFF else row[x * 3 + 2].toInt() and 0xFF
                val a = if (transparency != null && transparency.size >= 6 &&
                    r == (transparency[0].toInt() and 0xFF) &&
                    g == (transparency[2].toInt() and 0xFF) &&
                    b == (transparency[4].toInt() and 0xFF)) 0 else 255
                packArgb(a, r, g, b)
            }
            3 -> {
                val idx = sample(x)
                val p = palette ?: throw IllegalArgumentException("PNG palette missing")
                val o = idx * 3
                if (o + 2 >= p.size) throw IllegalArgumentException("Invalid palette index")
                val a = if (transparency != null && idx < transparency.size) transparency[idx].toInt() and 0xFF else 255
                packArgb(a, p[o].toInt() and 0xFF, p[o + 1].toInt() and 0xFF, p[o + 2].toInt() and 0xFF)
            }
            4 -> {
                val g = row[x * 2].toInt() and 0xFF
                val a = row[x * 2 + 1].toInt() and 0xFF
                packArgb(a, g, g, g)
            }
            6 -> {
                val o = x * 4
                packArgb(
                    row[o + 3].toInt() and 0xFF,
                    row[o].toInt() and 0xFF,
                    row[o + 1].toInt() and 0xFF,
                    row[o + 2].toInt() and 0xFF
                )
            }
            else -> throw IllegalArgumentException("Unsupported color type")
        }
    }

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val len = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(data.size).array()
        out.write(len)
        out.write(type.toByteArray(Charsets.US_ASCII))
        out.write(data)
        val crcInput = type.toByteArray(Charsets.US_ASCII) + data
        out.write(ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(crc32(crcInput, 0, crcInput.size)).array())
    }

    private fun crc32(bytes: ByteArray, offset: Int, length: Int): Int {
        val crc = CRC32()
        crc.update(bytes, offset, length)
        return crc.value.toInt()
    }

    private fun readInt(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun writeInt(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = ((value ushr 24) and 0xFF).toByte()
        bytes[offset + 1] = ((value ushr 16) and 0xFF).toByte()
        bytes[offset + 2] = ((value ushr 8) and 0xFF).toByte()
        bytes[offset + 3] = (value and 0xFF).toByte()
    }

    private fun deflate(data: ByteArray): ByteArray {
        val deflater = Deflater(6)
        deflater.setInput(data)
        deflater.finish()
        val out = ByteArrayOutputStream(data.size)
        val buf = ByteArray(8192)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n <= 0) break
            out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun inflate(data: ByteArray): ByteArray {
        val inflater = Inflater()
        inflater.setInput(data)
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        try {
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n <= 0) {
                    if (inflater.needsDictionary() || inflater.needsInput()) break
                }
                out.write(buf, 0, n)
            }
        } finally {
            inflater.end()
        }
        return out.toByteArray()
    }
}
