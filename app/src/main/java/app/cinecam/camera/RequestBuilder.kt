package app.cinecam.camera

import android.graphics.Rect
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.MeteringRectangle
import android.hardware.camera2.params.RggbChannelVector
import android.hardware.camera2.params.TonemapCurve
import android.util.Range
import app.cinecam.color.LogCurve
import app.cinecam.color.WbPoint
import app.cinecam.color.WhiteBalance
import app.cinecam.exposure.Shutter

/** Lens facts read from CameraCharacteristics that requests depend on. */
data class LensLimits(val exposureRange: Range<Long>, val activeArray: Rect, val zoomRange: Range<Float>)

/** Writes [s] into a TEMPLATE_RECORD builder, skipping controls this lens ignores. */
fun applySettings(
    b: CaptureRequest.Builder,
    s: CameraSettings,
    caps: LensCaps,
    limits: LensLimits,
    cal: List<WbPoint>,
    lastAutoTransform: ColorSpaceTransform?,
) {
    b.set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
    b.set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(s.fps, s.fps))
    b.set(CaptureRequest.CONTROL_ZOOM_RATIO, limits.zoomRange.clamp(s.zoom))

    when (val e = s.exposure) {
        is ExposureSettings.ManualShutter if caps.manualShutter -> {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            b.set(CaptureRequest.SENSOR_EXPOSURE_TIME,
                Shutter.clamp(Shutter.angleToNanos(e.angleDeg, s.fps), s.fps, limits.exposureRange.lower, limits.exposureRange.upper))
            b.set(CaptureRequest.SENSOR_FRAME_DURATION, 1_000_000_000L / s.fps)
        }
        is ExposureSettings.Auto -> {
            b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            b.set(CaptureRequest.CONTROL_AE_EXPOSURE_COMPENSATION, e.compensationTenths)
            b.set(CaptureRequest.CONTROL_AE_LOCK, e.locked)
        }
        else -> b.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
    }

    when (val f = s.focus) {
        is FocusSettings.Manual if caps.manualFocus -> {
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            b.set(CaptureRequest.LENS_FOCUS_DISTANCE, f.diopters)
        }
        is FocusSettings.Tap -> {
            val region = arrayOf(tapRegion(f, limits.activeArray))
            b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_AUTO)
            b.set(CaptureRequest.CONTROL_AF_REGIONS, region)
            b.set(CaptureRequest.CONTROL_AE_REGIONS, region)
        }
        else -> b.set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
    }

    when (val w = s.wb) {
        is WbSettings.Kelvin if caps.manualWb && cal.size >= 2 -> {
            val g = WhiteBalance.gains(w.k, w.tint, cal)
            b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_OFF)
            b.set(CaptureRequest.COLOR_CORRECTION_MODE, CaptureRequest.COLOR_CORRECTION_MODE_TRANSFORM_MATRIX)
            b.set(CaptureRequest.COLOR_CORRECTION_GAINS, RggbChannelVector(g.r, g.gEven, g.gOdd, g.b))
            // spec: reuse the transform AWB picked; identity gave wrong colors in the spike
            lastAutoTransform?.let { b.set(CaptureRequest.COLOR_CORRECTION_TRANSFORM, it) }
        }
        is WbSettings.Auto -> {
            b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
            b.set(CaptureRequest.CONTROL_AWB_LOCK, w.locked)
        }
        else -> b.set(CaptureRequest.CONTROL_AWB_MODE, CaptureRequest.CONTROL_AWB_MODE_AUTO)
    }

    if (s.profile == Profile.LOG && caps.logCurve) {
        val p = LogCurve.tonemapPoints()
        b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_CONTRAST_CURVE)
        b.set(CaptureRequest.TONEMAP_CURVE, TonemapCurve(p, p, p))
    } else {
        b.set(CaptureRequest.TONEMAP_MODE, CaptureRequest.TONEMAP_MODE_HIGH_QUALITY)
    }
}

private fun tapRegion(t: FocusSettings.Tap, a: Rect): MeteringRectangle {
    val w = a.width() / 10
    val h = a.height() / 10
    val cx = a.left + (t.x.coerceIn(0f, 1f) * a.width()).toInt()
    val cy = a.top + (t.y.coerceIn(0f, 1f) * a.height()).toInt()
    val x = (cx - w / 2).coerceIn(a.left, a.right - w)
    val y = (cy - h / 2).coerceIn(a.top, a.bottom - h)
    return MeteringRectangle(x, y, w, h, MeteringRectangle.METERING_WEIGHT_MAX)
}
