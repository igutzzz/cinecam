package app.cinecam.camera

import app.cinecam.color.Gains

enum class Profile { VIDEO, LOG }
enum class Codec { HEVC, H264 }

/** All exposure state in one place, so a real ISO control can be added next version. */
sealed interface ExposureSettings {
    data class Auto(val compensationTenths: Int = 0, val locked: Boolean = false) : ExposureSettings
    data class ManualShutter(val angleDeg: Double = 180.0) : ExposureSettings
}

sealed interface FocusSettings {
    data object Continuous : FocusSettings
    /** x, y normalized 0..1 over the preview. */
    data class Tap(val x: Float, val y: Float) : FocusSettings
    data class Manual(val diopters: Float) : FocusSettings
}

sealed interface WbSettings {
    data class Auto(val locked: Boolean = false) : WbSettings
    data class Kelvin(val k: Int, val tint: Int = 0) : WbSettings
}

data class CameraSettings(
    val lens: Lens = Lens.MAIN,
    val width: Int = 3840,
    val height: Int = 2160,
    val fps: Int = 30,
    val codec: Codec = Codec.HEVC,
    val bitrate: Int = 80_000_000,
    val profile: Profile = Profile.VIDEO,
    val exposure: ExposureSettings = ExposureSettings.Auto(),
    val focus: FocusSettings = FocusSettings.Continuous,
    val wb: WbSettings = WbSettings.Auto(),
    val zoom: Float = 1f,
)

/** What the camera is really doing, read from CaptureResult. */
data class LiveValues(
    val exposureNs: Long? = null,
    val focusDiopters: Float? = null,
    val kelvinEstimate: Int? = null,
    val gains: Gains? = null,
    val afState: Int? = null,
)
