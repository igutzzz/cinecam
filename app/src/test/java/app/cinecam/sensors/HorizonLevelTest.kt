package app.cinecam.sensors

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class HorizonLevelTest {
    private fun up(deg: Double) = Math.toRadians(deg).let { floatArrayOf(cos(it).toFloat(), sin(it).toFloat()) }

    // Landscape (top of the phone to the left): "up" in device coordinates is +x when level.
    @Test fun levelIsZero() = assertEquals(0f, HorizonLevel.rollDeg(1f, 0f), 1e-4f)
    @Test fun tiltOneWayIsPositive() = assertEquals(10f, up(10.0).let { HorizonLevel.rollDeg(it[0], it[1]) }, 1e-3f)
    @Test fun tiltOtherWayIsNegative() = assertEquals(-10f, up(-10.0).let { HorizonLevel.rollDeg(it[0], it[1]) }, 1e-3f)
}
