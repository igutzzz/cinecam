package app.cinecam.settings

import app.cinecam.camera.CameraSettings
import app.cinecam.camera.Codec
import app.cinecam.camera.ExposureSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.Lens
import app.cinecam.camera.Profile
import app.cinecam.camera.WbSettings
import app.cinecam.color.WbPoint

/** CameraSettings as flat string keys (no JSON dependency); unknown or missing values fall back to defaults. */
object SettingsCodec {
    fun encode(s: CameraSettings): Map<String, String> = buildMap {
        put("lens", s.lens.name); put("width", "${s.width}"); put("height", "${s.height}"); put("fps", "${s.fps}")
        put("codec", s.codec.name); put("bitrate", "${s.bitrate}"); put("profile", s.profile.name); put("zoom", "${s.zoom}")
        when (val e = s.exposure) {
            is ExposureSettings.Auto -> { put("exp", "auto"); put("expComp", "${e.compensationTenths}"); put("expLock", "${e.locked}") }
            is ExposureSettings.ManualShutter -> { put("exp", "shutter"); put("expAngle", "${e.angleDeg}") }
        }
        when (val f = s.focus) {
            FocusSettings.Continuous -> put("focus", "continuous")
            is FocusSettings.Tap -> { put("focus", "tap"); put("focusX", "${f.x}"); put("focusY", "${f.y}") }
            is FocusSettings.Manual -> { put("focus", "manual"); put("focusD", "${f.diopters}") }
        }
        when (val w = s.wb) {
            is WbSettings.Auto -> { put("wb", "auto"); put("wbLock", "${w.locked}") }
            is WbSettings.Kelvin -> { put("wb", "kelvin"); put("wbK", "${w.k}"); put("wbTint", "${w.tint}") }
        }
    }

    fun decode(get: (String) -> String?): CameraSettings {
        val d = CameraSettings()
        fun int(k: String, def: Int) = get(k)?.toIntOrNull() ?: def
        fun float(k: String, def: Float) = get(k)?.toFloatOrNull() ?: def
        fun bool(k: String) = get(k).toBoolean()
        return CameraSettings(
            lens = Lens.entries.firstOrNull { it.name == get("lens") } ?: d.lens,
            width = int("width", d.width), height = int("height", d.height), fps = int("fps", d.fps),
            codec = Codec.entries.firstOrNull { it.name == get("codec") } ?: d.codec,
            bitrate = int("bitrate", d.bitrate),
            profile = Profile.entries.firstOrNull { it.name == get("profile") } ?: d.profile,
            exposure = when (get("exp")) {
                "shutter" -> ExposureSettings.ManualShutter(get("expAngle")?.toDoubleOrNull() ?: 180.0)
                "auto" -> ExposureSettings.Auto(int("expComp", 0), bool("expLock"))
                else -> d.exposure
            },
            focus = when (get("focus")) {
                "tap" -> FocusSettings.Tap(float("focusX", 0.5f), float("focusY", 0.5f))
                "manual" -> FocusSettings.Manual(float("focusD", 0f))
                else -> d.focus
            },
            wb = when (get("wb")) {
                "kelvin" -> WbSettings.Kelvin(int("wbK", 5500), int("wbTint", 0))
                "auto" -> WbSettings.Auto(bool("wbLock"))
                else -> d.wb
            },
            zoom = float("zoom", d.zoom),
        )
    }

    /** "2850:1.17:2.86;5500:1.89:1.61" */
    fun encodeWb(cal: List<WbPoint>) = cal.joinToString(";") { "${it.kelvin}:${it.r}:${it.b}" }

    fun decodeWb(s: String): List<WbPoint>? = runCatching {
        s.split(";").map { p -> p.split(":").let { WbPoint(it[0].toInt(), it[1].toFloat(), it[2].toFloat()) } }
    }.getOrNull()
}
