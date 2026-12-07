package app.cinecam.color

import kotlin.math.log10
import kotlin.math.pow

/** CineCam Log: y = BLACK + b·log10(c·x + 1) on scene-linear x ∈ [0,1], applied in the ISP via TONEMAP_CURVE. */
object LogCurve {
    const val BLACK = 0.09
    const val WHITE = 0.90
    /**
     * The A55's own video look renders midtones ~0.7 EV above a pure Rec.709 of the HAL's linear signal
     * (wall test 2026-12-07: VIDEO 151, Log decoded to linear 0.237 vs 0.386 implied). Grey sits at 0.18 / this.
     */
    const val CAMERA_GAIN = 1.63
    private const val MID_GREY_IN = 0.18 / CAMERA_GAIN
    private const val MID_GREY_OUT = 0.40

    /** Curve shape; the default puts the camera's mid-grey at 0.40. */
    var c: Double = solveC()
        set(value) { field = value; b = slopeFor(value) }

    private var b: Double = slopeFor(c)

    private fun slopeFor(c: Double) = (WHITE - BLACK) / log10(c + 1)

    private fun solveC(): Double {
        val target = (MID_GREY_OUT - BLACK) / (WHITE - BLACK)
        var lo = 1.0
        var hi = 50.0
        repeat(100) {
            val mid = (lo + hi) / 2
            if (log10(MID_GREY_IN * mid + 1) / log10(mid + 1) < target) lo = mid else hi = mid
        }
        return (lo + hi) / 2
    }

    fun encode(linear: Double): Double = BLACK + b * log10(c * linear + 1)

    fun decode(log: Double): Double = ((10.0.pow((log - BLACK) / b) - 1) / c).coerceIn(0.0, 1.0)

    /** Interleaved (in, out) pairs for Camera2's TonemapCurve; same curve for R, G and B. */
    fun tonemapPoints(n: Int = 128): FloatArray = FloatArray(n * 2).also { p ->
        for (i in 0 until n) {
            val x = i / (n - 1.0)
            p[2 * i] = x.toFloat()
            p[2 * i + 1] = encode(x).toFloat()
        }
    }
}
