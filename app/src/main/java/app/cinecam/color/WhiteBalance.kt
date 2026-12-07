package app.cinecam.color

import android.hardware.camera2.CameraMetadata
import kotlin.math.abs

/** Gains (G = 1) the HAL chose under one AWB preset of known temperature. */
data class WbPoint(val kelvin: Int, val r: Float, val b: Float)

data class Gains(val r: Float, val gEven: Float, val gOdd: Float, val b: Float)

/** Kelvin white balance built from per-lens preset calibration; the HAL ignores Samsung's Kelvin tag. */
object WhiteBalance {
    const val MIN_K = 2300
    const val MAX_K = 10000

    val PRESET_KELVIN: Map<Int, Int> = mapOf(
        CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT to 2850,
        CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT to 4000,
        CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT to 5500,
        CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT to 6500,
    )

    private fun mired(k: Int) = 1e6 / k

    /** Linear in mired between calibration points; end segments extrapolate. Tint ∈ [-50,50] scales G. */
    fun gains(kelvin: Int, tint: Int, cal: List<WbPoint>): Gains {
        require(cal.size >= 2) { "need at least two calibration points" }
        val pts = cal.sortedBy { mired(it.kelvin) }
        val m = mired(kelvin.coerceIn(MIN_K, MAX_K))
        val i = (1 until pts.size - 1).firstOrNull { m < mired(pts[it].kelvin) } ?: (pts.size - 1)
        val a = pts[i - 1]
        val z = pts[i]
        val t = (m - mired(a.kelvin)) / (mired(z.kelvin) - mired(a.kelvin))
        val g = 1f + tint.coerceIn(-50, 50) / 200f
        return Gains(
            r = (a.r + t * (z.r - a.r)).toFloat(),
            gEven = g, gOdd = g,
            b = (a.b + t * (z.b - a.b)).toFloat(),
        )
    }

    /** Nearest Kelvin (step 10) whose calibrated R/B ratio matches the given gains. */
    fun estimateKelvin(r: Float, b: Float, cal: List<WbPoint>): Int {
        val target = r / b
        return (MIN_K..MAX_K step 10).minBy { k -> gains(k, 0, cal).let { abs(it.r / it.b - target) } }
    }
}
