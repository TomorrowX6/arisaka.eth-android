package eth.arisaka.writer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageSizingTest {
    @Test
    fun largeImagesShrinkToTheLongestEdgeKeepingTheirShape() {
        assertEquals(2048 to 1536, ImageSizing.fit(4032, 3024))
        assertEquals(1152 to 2048, ImageSizing.fit(3024, 5376))
        assertEquals(800 to 600, ImageSizing.fit(800, 600))
        assertEquals(2048 to 1, ImageSizing.fit(10000, 2))
    }

    @Test
    fun subsamplingNeverDecodesBelowTheTarget() {
        assertEquals(1, ImageSizing.sampleSize(4000, 3000))
        assertEquals(4, ImageSizing.sampleSize(8192, 6144))
        assertEquals(8, ImageSizing.sampleSize(16384, 100))
        assertEquals(2, ImageSizing.sampleSize(4096, 4000))
    }
}
