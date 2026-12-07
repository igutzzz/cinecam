package app.cinecam.camera

enum class Lens(val cameraId: String, val label: String) { MAIN("0", "1x"), ULTRA_WIDE("2", ".5x"), FRONT("1", "Frontal") }

data class LensCaps(
    val manualShutter: Boolean,
    val manualFocus: Boolean,
    val manualWb: Boolean,
    val logCurve: Boolean,
    val max4k: Boolean,
    val fps25: Boolean,
)

// Measured on the A55 with spike/camera-probe. Lenses still marked "pending" get their real values in Task 1.
val LENS_CAPS: Map<Lens, LensCaps> = mapOf(
    // 2026-12-07: preview + 4K recording probes
    Lens.MAIN to LensCaps(manualShutter = true, manualFocus = true, manualWb = true, logCurve = true, max4k = true, fps25 = false),
    // pending
    Lens.ULTRA_WIDE to LensCaps(manualShutter = false, manualFocus = false, manualWb = false, logCurve = false, max4k = false, fps25 = false),
    // pending
    Lens.FRONT to LensCaps(manualShutter = false, manualFocus = false, manualWb = false, logCurve = false, max4k = false, fps25 = false),
)

const val MAX_BITRATE_4K: Int = 80_000_000 // proven 2026-12-07; Task 1 measures the real ceiling
