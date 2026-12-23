package forge.core

import org.junit.Assert.*
import org.junit.Test

class ExtractTest {
    private val art = Pixels(4, 4, IntArray(16) { (255 shl 24) or (it * 16 shl 16) or (255 - it * 16) })

    @Test fun straightSquareRecoversTheArtExactly() {
        val shot = art.resize(64, 64)
        val got = Extract.face(shot, doubleArrayOf(0.0, 0.0, 64.0, 0.0, 64.0, 64.0, 0.0, 64.0), 4)
        assertArrayEquals(art.data, got.data)
    }

    @Test fun slantedFaceIsStraightened() {
        // Draw the art into a skewed parallelogram, then recover it.
        val shot = Pixels(200, 200)
        for (y in 0 until 200) for (x in 0 until 200) {
            val v = (y - 20) / 120.0
            val u = (x - 20 - v * 40) / 100.0
            if (u >= 0 && u < 1 && v >= 0 && v < 1) shot[x, y] = art[(u * 4).toInt(), (v * 4).toInt()]
        }
        val got = Extract.face(shot, doubleArrayOf(20.0, 20.0, 120.0, 20.0, 160.0, 140.0, 60.0, 140.0), 4)
        assertArrayEquals(art.data, got.data)
    }

    @Test fun badCornersAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { Extract.face(art, DoubleArray(8)) }
    }

    @Test fun targetsAreUnique() {
        assertEquals(Extract.TARGETS.size, Extract.TARGETS.map { it.path }.toSet().size)
    }
}
