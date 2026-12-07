package app.cinecam.color

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CubeLutTest {
    private val text = CubeLut.logToRec709()
    private val rows = text.lines().filter { it.matches(Regex("""[\d.]+ [\d.]+ [\d.]+""")) }
        .map { r -> r.split(' ').map(String::toDouble) }

    @Test fun header() {
        assertTrue(text.contains("TITLE \"CineCam Log to Rec709\""))
        assertTrue(text.contains("LUT_3D_SIZE 33"))
    }

    @Test fun has33CubedRows() = assertEquals(35937, rows.size)

    @Test fun neutralMidGreyGoesToRec709MidGrey() {
        val i = 13 // grid value 13/32 ≈ 0.406, the grid point nearest Log mid-grey 0.40
        val row = rows[i + i * 33 + i * 33 * 33]
        val expected = CubeLut.toRec709(i / 32.0)
        row.forEach { assertEquals(expected, it, 0.01) }
    }

    // tuned on device 2026-12-07: Log grey must come back where the camera's own Rec.709 puts grey
    @Test fun cameraGreyComesBackAsRec709Grey() =
        assertEquals(0.409, CubeLut.toRec709(LogCurve.encode(0.18 / LogCurve.CAMERA_GAIN)), 0.002)

    @Test fun redVariesFastest() {
        val r = rows[10] // index (10,0,0): red 10/32 is above Log black, green/blue are not
        assertTrue(r[0] > 0.0)
        assertEquals(0.0, r[1], 0.0)
        assertEquals(0.0, r[2], 0.0)
    }

    @Test fun oetfKnownValues() {
        assertEquals(0.0, CubeLut.rec709Oetf(0.0), 1e-12)
        assertEquals(1.0, CubeLut.rec709Oetf(1.0), 1e-9)
        assertEquals(0.409, CubeLut.rec709Oetf(0.18), 0.001)
    }
}
