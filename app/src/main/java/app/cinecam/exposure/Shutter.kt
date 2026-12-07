package app.cinecam.exposure

import kotlin.math.roundToLong

object Shutter {
    private const val NS_PER_S = 1_000_000_000.0

    fun angleToNanos(angleDeg: Double, fps: Int): Long = (angleDeg / 360.0 / fps * NS_PER_S).roundToLong()

    fun nanosToAngle(ns: Long, fps: Int): Double = ns * fps * 360.0 / NS_PER_S

    /** Exposure can't exceed one frame (1/fps) nor leave the lens's exposure range. */
    fun clamp(ns: Long, fps: Int, minNs: Long, maxNs: Long): Long =
        ns.coerceAtMost((NS_PER_S / fps).toLong()).coerceIn(minNs, maxNs)

    fun label(ns: Long): String = "1/" + (NS_PER_S / ns).roundToLong()
}
