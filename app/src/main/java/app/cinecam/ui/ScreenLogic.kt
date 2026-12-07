package app.cinecam.ui

import app.cinecam.camera.CameraSettings
import app.cinecam.camera.ExposureSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.LensCaps
import app.cinecam.camera.MAX_BITRATE_4K
import app.cinecam.camera.Profile
import app.cinecam.camera.WbSettings

fun bitrateOptions(width: Int): List<Int> =
    if (width >= 3840) listOf(50_000_000, 80_000_000, MAX_BITRATE_4K) else listOf(20_000_000, 35_000_000, 50_000_000)

/** New resolution with that resolution's default bitrate (the middle option). */
fun withResolution(s: CameraSettings, w: Int, h: Int) = s.copy(width = w, height = h, bitrate = bitrateOptions(w)[1])

/** Drops whatever the lens can't do (measured in LENS_CAPS), so a lens switch never asks for an ignored control. */
/** Recording time left at [bitrate] (+192 kb/s audio) once the recorder's reserve is kept free. */
fun secondsLeft(freeBytes: Long, bitrate: Int): Long =
    (freeBytes - app.cinecam.record.Recorder.RESERVE_BYTES).coerceAtLeast(0L) * 8 / (bitrate + 192_000L)

fun fitToLens(s: CameraSettings, caps: LensCaps): CameraSettings {
    var f = s
    if (!caps.max4k && f.width >= 3840) f = withResolution(f, 1920, 1080)
    if (f.bitrate !in bitrateOptions(f.width)) f = f.copy(bitrate = bitrateOptions(f.width)[1])
    if (!caps.fps25 && f.fps == 25) f = f.copy(fps = 30)
    if (!caps.manualShutter && f.exposure is ExposureSettings.ManualShutter) f = f.copy(exposure = ExposureSettings.Auto())
    if (!caps.manualFocus && f.focus is FocusSettings.Manual) f = f.copy(focus = FocusSettings.Continuous)
    if (!caps.manualWb && f.wb is WbSettings.Kelvin) f = f.copy(wb = WbSettings.Auto())
    if (!caps.logCurve && f.profile == Profile.LOG) f = f.copy(profile = Profile.VIDEO)
    return f
}

/** Lens, size, fps, codec and bitrate need a re-prepared recorder and a new session; the rest is a request change. */
fun needsNewSession(a: CameraSettings, b: CameraSettings) =
    a.lens != b.lens || a.width != b.width || a.height != b.height || a.fps != b.fps || a.codec != b.codec || a.bitrate != b.bitrate
