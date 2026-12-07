package app.cinecam.color

import java.util.Locale
import kotlin.math.pow

/** Generates the DaVinci .cube that turns CineCam Log back into Rec.709. */
object CubeLut {
    fun rec709Oetf(l: Double): Double = if (l < 0.018) 4.5 * l else 1.099 * l.pow(0.45) - 0.099

    /** One Log code value back to Rec.709, matching the brightness of the camera's normal video. */
    fun toRec709(log: Double): Double = rec709Oetf((LogCurve.decode(log) * LogCurve.CAMERA_GAIN).coerceAtMost(1.0)).coerceIn(0.0, 1.0)

    fun logToRec709(size: Int = 33): String = buildString {
        append("TITLE \"CineCam Log to Rec709\"\n")
        append("LUT_3D_SIZE ").append(size).append('\n')
        append("DOMAIN_MIN 0.0 0.0 0.0\nDOMAIN_MAX 1.0 1.0 1.0\n")
        val v = DoubleArray(size) { toRec709(it / (size - 1.0)) }
        for (bi in 0 until size) for (gi in 0 until size) for (ri in 0 until size) {
            append(String.format(Locale.US, "%.6f %.6f %.6f\n", v[ri], v[gi], v[bi]))
        }
    }
}
