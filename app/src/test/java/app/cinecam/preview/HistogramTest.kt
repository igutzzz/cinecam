package app.cinecam.preview

import org.junit.Assert.assertEquals
import org.junit.Test

class HistogramTest {
    private fun px(vararg rgb: Int) = rgb.toList().chunked(3).flatMap { (r, g, b) -> listOf(r, g, b, 255) }.map { it.toByte() }.toByteArray()

    @Test fun has64Bins() = assertEquals(64, Histogram.bin(px(0, 0, 0)).size)
    @Test fun blackGoesToFirstBin() = assertEquals(1, Histogram.bin(px(0, 0, 0))[0])
    @Test fun whiteGoesToLastBin() = assertEquals(1, Histogram.bin(px(255, 255, 255))[63])
    @Test fun usesRec709Luma() = assertEquals(1, Histogram.bin(px(0, 255, 0))[(0.7152 * 255).toInt() / 4]) // pure green ≈ 182 → bin 45
    @Test fun countsEveryPixel() = assertEquals(3, Histogram.bin(px(10, 10, 10, 128, 128, 128, 250, 250, 250)).sum())
}
