package app.cinecam.settings

import app.cinecam.camera.CameraSettings
import app.cinecam.camera.Codec
import app.cinecam.camera.ExposureSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.Lens
import app.cinecam.camera.Profile
import app.cinecam.camera.WbSettings
import app.cinecam.color.WbPoint
import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsCodecTest {
    private fun roundTrip(s: CameraSettings) = SettingsCodec.decode(SettingsCodec.encode(s)::get)

    @Test fun emptyStoreGivesDefaults() = assertEquals(CameraSettings(), SettingsCodec.decode { null })

    @Test fun everyFieldSurvives() {
        val s = CameraSettings(Lens.ULTRA_WIDE, 1920, 1080, 25, Codec.H264, 120_000_000, Profile.LOG,
            ExposureSettings.ManualShutter(172.8), FocusSettings.Manual(2.5f), WbSettings.Kelvin(4300, -12), 1.7f)
        assertEquals(s, roundTrip(s))
    }

    @Test fun autoVariantsSurvive() {
        val s = CameraSettings(exposure = ExposureSettings.Auto(-7, true), wb = WbSettings.Auto(true), focus = FocusSettings.Tap(0.25f, 0.75f))
        assertEquals(s, roundTrip(s))
    }

    @Test fun unknownEnumFallsBackToDefault() =
        assertEquals(Lens.MAIN, SettingsCodec.decode { if (it == "lens") "TELE" else null }.lens)

    @Test fun wbPointsSurvive() {
        val cal = listOf(WbPoint(2850, 1.1728516f, 2.8623047f), WbPoint(5500, 1.89f, 1.61f))
        assertEquals(cal, SettingsCodec.decodeWb(SettingsCodec.encodeWb(cal)))
    }

    @Test fun badWbStringIsNull() = assertEquals(null, SettingsCodec.decodeWb("garbage"))
}
