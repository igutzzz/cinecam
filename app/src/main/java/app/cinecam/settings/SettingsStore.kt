package app.cinecam.settings

import android.content.Context
import android.hardware.camera2.params.ColorSpaceTransform
import app.cinecam.camera.CameraSettings
import app.cinecam.camera.Lens
import app.cinecam.color.WbPoint

/** Everything the app remembers between launches, in SharedPreferences "cinecam". */
class SettingsStore(context: Context) {
    private val p = context.getSharedPreferences("cinecam", Context.MODE_PRIVATE)

    fun load(): CameraSettings = SettingsCodec.decode { p.getString("s.$it", null) }

    fun save(s: CameraSettings) = p.edit().apply { SettingsCodec.encode(s).forEach { (k, v) -> putString("s.$k", v) } }.apply()

    fun wbCalibration(lens: Lens): List<WbPoint>? = p.getString("wb.${lens.name}", null)?.let(SettingsCodec::decodeWb)

    fun saveWbCalibration(lens: Lens, cal: List<WbPoint>) = p.edit().putString("wb.${lens.name}", SettingsCodec.encodeWb(cal)).apply()

    /** The AWB colour matrix as 9 rationals (18 ints), reused under Kelvin. */
    fun autoTransform(lens: Lens): ColorSpaceTransform? = p.getString("ct.${lens.name}", null)
        ?.split(",")?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 18 }?.let { ColorSpaceTransform(it.toIntArray()) }

    fun saveAutoTransform(lens: Lens, t: ColorSpaceTransform) {
        val a = IntArray(18).also { t.copyElements(it, 0) }
        p.edit().putString("ct.${lens.name}", a.joinToString(",")).apply()
    }

    var zebraPercent: Int
        get() = p.getInt("zebra", 95)
        set(v) = p.edit().putInt("zebra", v).apply()

    var zebraOn: Boolean
        get() = p.getBoolean("zebraOn", true)
        set(v) = p.edit().putBoolean("zebraOn", v).apply()

    /** null | "2.39" | "1.85" | "9:16" | "4:5" */
    var guide: String?
        get() = p.getString("guide", null)
        set(v) = p.edit().putString("guide", v).apply()

    var showGrid: Boolean
        get() = p.getBoolean("grid", false)
        set(v) = p.edit().putBoolean("grid", v).apply()

    var showLevel: Boolean
        get() = p.getBoolean("level", true)
        set(v) = p.edit().putBoolean("level", v).apply()

    var monitorLut: Boolean
        get() = p.getBoolean("monitorLut", false)
        set(v) = p.edit().putBoolean("monitorLut", v).apply()

    var peaking: Boolean
        get() = p.getBoolean("peaking", false)
        set(v) = p.edit().putBoolean("peaking", v).apply()
}
