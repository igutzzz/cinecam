package app.cinecam.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogCurveTest {
    // tuned on device 2026-12-07: the A55's own grey is 0.18 / CAMERA_GAIN in the HAL's linear
    @Test fun midGreyMapsToForty() = assertEquals(0.40, LogCurve.encode(0.18 / LogCurve.CAMERA_GAIN), 0.005)

    @Test fun blackAndWhitePoints() {
        assertEquals(0.09, LogCurve.encode(0.0), 1e-9)
        assertEquals(0.90, LogCurve.encode(1.0), 1e-9)
    }

    @Test fun monotonic() = (0 until 1000).forEach {
        assertTrue(LogCurve.encode((it + 1) / 1000.0) > LogCurve.encode(it / 1000.0))
    }

    @Test fun roundTrip() = listOf(0.0, 0.01, 0.18, 0.5, 1.0).forEach {
        assertEquals(it, LogCurve.decode(LogCurve.encode(it)), 1e-9)
    }

    @Test fun decodeClampsOutsideCurveRange() {
        assertEquals(0.0, LogCurve.decode(0.0), 0.0)
        assertEquals(1.0, LogCurve.decode(1.0), 0.0)
    }

    @Test fun tonemapHas128PairsSpanningUnit() {
        val p = LogCurve.tonemapPoints()
        assertEquals(256, p.size)
        assertEquals(0f, p[0])
        assertEquals(1f, p[254])
        assertEquals(0.90f, p[255], 1e-6f)
    }
}
