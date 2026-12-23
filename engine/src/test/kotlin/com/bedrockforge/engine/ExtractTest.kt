package com.bedrockforge.engine

import com.bedrockforge.engine.imaging.Extract
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class ExtractTest {
    private val art = IntArray(16) { (255 shl 24) or (it * 16 shl 16) or (255 - it * 16) }

    @Test fun straightSquareRecoversTheArt() {
        val shot = IntArray(64 * 64) { art[(it / 64) / 16 * 4 + (it % 64) / 16] }
        val got = Extract.face(shot, 64, 64, doubleArrayOf(0.0, 0.0, 64.0, 0.0, 64.0, 64.0, 0.0, 64.0), 4)
        assertArrayEquals(art, got)
    }

    @Test(expected = IllegalArgumentException::class) fun badCornersAreRejected() {
        Extract.face(art, 4, 4, DoubleArray(8))
    }

    @Test fun backgroundIsCutButEnclosedPixelsStay() {
        val bg = 0xFF404040.toInt()
        val ink = 0xFFFF0000.toInt()
        // A red ring on grey with a grey centre.
        val img = IntArray(25) { val x = it % 5; val y = it / 5
            if (x in 1..3 && y in 1..3 && !(x == 2 && y == 2)) ink else bg }
        val out = Extract.cutBackground(img, 5, 30)
        assertEquals(0, out[0]); assertEquals(ink, out[6]); assertEquals(bg, out[12])
    }

    @Test fun targetsAreUnique() {
        val all = Extract.BLOCKS + Extract.ITEMS
        assertEquals(all.size, all.map { it.path }.toSet().size)
    }
}
