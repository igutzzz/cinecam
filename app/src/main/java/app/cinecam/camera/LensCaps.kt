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

// Measured on the A55 with spike/camera-probe (preview probe + recording probe), 2026-12-07.
val LENS_CAPS: Map<Lens, LensCaps> = mapOf(
    // 2026-12-07: all manual controls honored; 4K30 and 25 fps (AE range [25,25]) record cleanly
    Lens.MAIN to LensCaps(manualShutter = true, manualFocus = true, manualWb = true, logCurve = true, max4k = true, fps25 = true),
    // 2026-12-07: shutter, WB gains, Log honored, 4K records; fixed focus; 25 fps not measured
    Lens.ULTRA_WIDE to LensCaps(manualShutter = true, manualFocus = false, manualWb = true, logCurve = true, max4k = true, fps25 = false),
    // 2026-12-07: WB gains and Log honored; AE off drops to near-black; fixed focus; 4K session fails, 1080p works
    Lens.FRONT to LensCaps(manualShutter = false, manualFocus = false, manualWb = true, logCurve = true, max4k = false, fps25 = false),
)

const val MAX_BITRATE_4K: Int = 150_000_000 // 2026-12-07: 60 s 4K30 HEVC at 150 Mbps → 1797 frames, 149.9 Mbps; higher not tried
