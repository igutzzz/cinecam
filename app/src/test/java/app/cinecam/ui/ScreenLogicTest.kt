package app.cinecam.ui

import app.cinecam.camera.CameraSettings
import app.cinecam.camera.ExposureSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.LENS_CAPS
import app.cinecam.camera.Lens
import app.cinecam.camera.MAX_BITRATE_4K
import app.cinecam.camera.Profile
import app.cinecam.camera.WbSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLogicTest {
    private val manual4k25 = CameraSettings(fps = 25, profile = Profile.LOG, exposure = ExposureSettings.ManualShutter(),
        focus = FocusSettings.Manual(3f), wb = WbSettings.Kelvin(4000))

    @Test fun mainKeepsEverything() = assertEquals(manual4k25, fitToLens(manual4k25, LENS_CAPS.getValue(Lens.MAIN)))

    @Test fun frontDropsWhatItCannotDo() {
        val f = fitToLens(manual4k25.copy(lens = Lens.FRONT), LENS_CAPS.getValue(Lens.FRONT))
        assertEquals(1920, f.width); assertEquals(1080, f.height)
        assertEquals(30, f.fps)
        assertEquals(ExposureSettings.Auto(), f.exposure)
        assertEquals(FocusSettings.Continuous, f.focus)
        assertTrue(f.bitrate in bitrateOptions(1920))
        assertEquals(Profile.LOG, f.profile)          // front honors Log
        assertEquals(WbSettings.Kelvin(4000), f.wb)   // and manual WB
    }

    @Test fun ultraWideLosesOnlyFocusAnd25() {
        val f = fitToLens(manual4k25.copy(lens = Lens.ULTRA_WIDE), LENS_CAPS.getValue(Lens.ULTRA_WIDE))
        assertEquals(3840, f.width); assertEquals(30, f.fps); assertEquals(FocusSettings.Continuous, f.focus)
        assertEquals(ExposureSettings.ManualShutter(), f.exposure)
    }

    @Test fun bitrateMenus() {
        assertEquals(listOf(50_000_000, 80_000_000, MAX_BITRATE_4K), bitrateOptions(3840))
        assertEquals(listOf(20_000_000, 35_000_000, 50_000_000), bitrateOptions(1920))
    }

    @Test fun offMenuBitrateFallsBackToDefault() =
        assertEquals(80_000_000, fitToLens(CameraSettings(bitrate = 4_000_000), LENS_CAPS.getValue(Lens.MAIN)).bitrate)

    @Test fun resolutionChangeResetsBitrate() = assertEquals(35_000_000, withResolution(CameraSettings(), 1920, 1080).bitrate)

    @Test fun manualControlsDoNotReopenTheCamera() {
        val s = CameraSettings()
        assertFalse(needsNewSession(s, s.copy(exposure = ExposureSettings.ManualShutter(), wb = WbSettings.Kelvin(3000), zoom = 2f, profile = Profile.LOG)))
        assertTrue(needsNewSession(s, s.copy(lens = Lens.ULTRA_WIDE)))
        assertTrue(needsNewSession(s, s.copy(width = 1920, height = 1080)))
        assertTrue(needsNewSession(s, s.copy(fps = 24)))
        assertTrue(needsNewSession(s, s.copy(bitrate = 50_000_000)))
    }

    // 150 Mb/s video + 192 kb/s audio, minus the 100 MB the recorder keeps in reserve.
    @Test fun secondsLeftAt150() = assertEquals(60L, secondsLeft(100_000_000L + 60L * 150_192_000 / 8, 150_000_000))
    @Test fun noSpaceIsZero() = assertEquals(0L, secondsLeft(50_000_000L, 80_000_000))
}
