package forge.core

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI

class StudioTest {
    private val red = 0xFFFF0000.toInt()
    private val blue = 0xFF0000FF.toInt()

    @Test fun drawingTools() {
        val p = Pixels(5, 5)
        p.stroke(2, 0, 2, 4, red)
        p.fill(0, 0, blue)
        assertEquals(blue, p[1, 4]); assertEquals(red, p[2, 2]); assertEquals(0, p[3, 0])
        p.stroke(2, 0, 2, 0, 0)
        assertEquals(0, p[2, 0])
        p.stroke(-3, -3, 9, 9, red, 3) // out of bounds must not throw
    }

    @Test fun transforms() {
        val p = Pixels(2, 1, intArrayOf(red, blue))
        assertArrayEquals(intArrayOf(blue, red), p.flipHorizontal().data)
        val turned = p.rotateClockwise()
        assertEquals(1, turned.width); assertEquals(red, turned[0, 0])
        assertArrayEquals(p.data, turned.rotateClockwise().rotateClockwise().rotateClockwise().data)
        assertArrayEquals(intArrayOf(red, red, blue, blue), p.resize(4, 1).data)
        assertEquals(blue, p.crop(9, 9, 1, 0)[0, 0])
    }

    @Test fun undoRedo() {
        val h = History()
        var p = Pixels(1, 1)
        h.record(p); p[0, 0] = red
        p = h.undo(p); assertEquals(0, p[0, 0])
        p = h.redo(p); assertEquals(red, p[0, 0])
        assertFalse(h.canRedo)
    }

    private val calibration = (0..5).map { Sky.calibrationFace(it, 64) }

    /** The colour seen below the centre of the view identifies the face looked at. */
    private fun seen(yaw: Double, pitch: Double): Int {
        val view = Pixels(41, 41)
        Sky.render(calibration, yaw, pitch, PI / 3, view)
        return Sky.CALIBRATION_COLORS.indexOf(view[4, 36])
    }

    @Test fun viewerFacesTheRightWay() {
        assertEquals(0, seen(0.0, 0.0))
        assertEquals(3, seen(PI / 2, 0.0))   // turning right from south faces west
        assertEquals(2, seen(PI, 0.0))
        assertEquals(1, seen(-PI / 2, 0.0))
        assertEquals(4, seen(0.0, PI / 2 - 0.01))
        assertEquals(5, seen(0.0, -PI / 2 + 0.01))
    }

    @Test fun panoramaRoundTripKeepsDirectionsAndSeams() {
        // Red encodes longitude smoothly (no jump at the wrap), green encodes height.
        val pano = Pixels(360, 180)
        for (y in 0 until 180) for (x in 0 until 360) {
            val lon = (x + 0.5) / 360 * 2 * PI
            pano[x, y] = (255 shl 24) or (((Math.cos(lon) + 1) * 127).toInt() shl 16) or (y shl 8)
        }
        val cube = (0..5).map { Sky.faceFromPanorama(pano, it, 64) }
        fun channel(c: Int, s: Int) = c shr s and 255
        assertTrue(channel(cube[0][32, 32], 16) < 4)    // panorama centre on face 0
        assertTrue(channel(cube[2][32, 32], 16) > 250)  // panorama edge behind
        assertTrue(channel(cube[4][32, 32], 8) < 5)     // zenith
        assertTrue(channel(cube[5][32, 32], 8) > 174)   // nadir
        fun close(a: Int, b: Int) =
            Math.abs(channel(a, 16) - channel(b, 16)) <= 12 && Math.abs(channel(a, 8) - channel(b, 8)) <= 6
        for (i in 0 until 64) {
            // right edge of each side face meets the left edge of the face to the viewer's right
            for ((l, r) in listOf(0 to 3, 3 to 2, 2 to 1, 1 to 0))
                assertTrue("seam $l-$r row $i", close(cube[l][63, i], cube[r][0, i]))
            assertTrue("top seam $i", close(cube[4][i, 63], cube[0][i, 0]))
            assertTrue("bottom seam $i", close(cube[5][i, 0], cube[0][i, 63]))
        }
    }

    @Test fun matchingPrefersTheSameArtUnderDifferentLight() {
        val art = Pixels(16, 16, IntArray(256) { if (it % 16 < 8) 0xFF806040.toInt() else 0xFF40A060.toInt() })
        val dim = Pixels(64, 64, art.resize(64, 64).data.map { it - 0x00202020 }.toIntArray())
        val other = art.flipHorizontal()
        assertTrue(Reference.similarity(dim, art) > 95)
        assertTrue(Reference.similarity(dim, art) > Reference.similarity(dim, other))
        assertEquals(0, Reference.similarity(dim, Pixels(16, 16)))
    }

    @Test fun styleAnalysis() {
        val s = Reference.analyze(Pixels(3, 1, intArrayOf(red, red, blue)))
        assertEquals(listOf(red, blue), s.palette)
        assertEquals(1.0, s.saturation, 1e-9)
    }
}
