package app.cinecam.exposure

import org.junit.Assert.assertEquals
import org.junit.Test

class ShutterTest {
    @Test fun angle180at30fps() = assertEquals(16_666_667.0, Shutter.angleToNanos(180.0, 30).toDouble(), 1.0)
    @Test fun angle180at24fps() = assertEquals(20_833_333.0, Shutter.angleToNanos(180.0, 24).toDouble(), 1.0)
    @Test fun nanosBackToAngle() = assertEquals(180.0, Shutter.nanosToAngle(20_833_333L, 24), 0.01)

    // Review Focus 5: a shutter slower than the frame rate allows is clamped to 1/fps
    @Test fun clampSlowerThanFrame() = assertEquals(33_333_333L, Shutter.clamp(66_666_666L, 30, 34_700L, 100_000_000L))
    @Test fun clampFasterThanSensor() = assertEquals(34_700L, Shutter.clamp(10_000L, 30, 34_700L, 100_000_000L))
    @Test fun clampKeepsValidValue() = assertEquals(10_000_000L, Shutter.clamp(10_000_000L, 30, 34_700L, 100_000_000L))

    @Test fun labels() {
        assertEquals("1/50", Shutter.label(20_000_000L))
        assertEquals("1/1000", Shutter.label(1_000_000L))
        assertEquals("1/48", Shutter.label(20_833_333L))
    }
}
