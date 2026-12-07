package app.cinecam.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WhiteBalanceTest {
    // calibration measured by the spike on camera 0: daylight r=1.89 b=1.61, incandescent r=1.17 b=2.86
    private val cal = listOf(WbPoint(5500, 1.89f, 1.61f), WbPoint(2850, 1.17f, 2.86f))

    @Test fun exactAtCalibrationPoint() {
        val g = WhiteBalance.gains(5500, 0, cal)
        assertEquals(1.89f, g.r, 1e-4f)
        assertEquals(1.61f, g.b, 1e-4f)
        assertEquals(1f, g.gEven, 1e-6f)
    }

    @Test fun warmerNeedsMoreBlue() = assertTrue(WhiteBalance.gains(3500, 0, cal).b > WhiteBalance.gains(5000, 0, cal).b)

    @Test fun extrapolatesToEnds() {
        assertTrue(WhiteBalance.gains(10000, 0, cal).r > 1.89f)
        assertTrue(WhiteBalance.gains(2300, 0, cal).b > 2.86f)
    }

    @Test fun tintScalesGreen() {
        val g = WhiteBalance.gains(5500, 50, cal)
        assertEquals(1.25f, g.gEven, 1e-4f)
        assertEquals(1.25f, g.gOdd, 1e-4f)
    }

    @Test fun kelvinIsClampedToRange() =
        assertEquals(WhiteBalance.gains(10000, 0, cal), WhiteBalance.gains(20000, 0, cal))

    @Test fun estimateInvertsGains() {
        val g = WhiteBalance.gains(4200, 0, cal)
        assertEquals(4200.0, WhiteBalance.estimateKelvin(g.r, g.b, cal).toDouble(), 50.0)
    }
}
