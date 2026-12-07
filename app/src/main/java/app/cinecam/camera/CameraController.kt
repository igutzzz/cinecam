package app.cinecam.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Surface
import app.cinecam.color.Gains
import app.cinecam.color.WbPoint
import app.cinecam.color.WhiteBalance
import app.cinecam.settings.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.Executor

/** Owns the camera device and session; every Camera2 callback runs on its own thread, never a blocked one. */
class CameraController(context: Context, private val store: SettingsStore) {
    private val manager = context.getSystemService(CameraManager::class.java)
    private val thread = HandlerThread("cinecam-camera").apply { start() }
    private val handler = Handler(thread.looper)
    private val executor = Executor { handler.post(it) }

    private val _live = MutableStateFlow(LiveValues())
    val live: StateFlow<LiveValues> = _live

    /** Set when the camera drops out on its own (eviction, HAL error, failed session); cleared on the next open. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error

    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var previewSurface: Surface? = null
    private var recorderSurface: Surface? = null
    private var limits: LensLimits? = null
    private var settings = CameraSettings()
    private var lastResult: TotalCaptureResult? = null
    private var previewTexture: SurfaceTexture? = null

    /** Per-lens WB calibration and the AWB colour transform; cached here, persisted in [store]. */
    val wbCalibration = mutableMapOf<Lens, List<WbPoint>>()
    val autoTransform = mutableMapOf<Lens, ColorSpaceTransform>()

    init {
        Lens.entries.forEach { l ->
            store.wbCalibration(l)?.let { wbCalibration[l] = it }
            store.autoTransform(l)?.let { autoTransform[l] = it }
        }
    }

    fun hasWbCalibration(lens: Lens) = (wbCalibration[lens]?.size ?: 0) >= 2

    fun zoomRange(lens: Lens): android.util.Range<Float> =
        manager.getCameraCharacteristics(lens.cameraId).get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)!!

    @SuppressLint("MissingPermission") // PermissionGate guarantees CAMERA before this runs
    fun open(settings: CameraSettings, preview: SurfaceTexture, recorderSurface: Surface) {
        previewTexture = preview
        handler.post { try { openOnThread(settings, preview, recorderSurface) } catch (e: Exception) {
            // Camera disabled, or the preview surface went away while we were opening (app leaving): don't crash.
            Log.e(TAG, "open", e); closeOnThread(); _error.value = "não foi possível abrir a câmera"
        } }
    }

    @SuppressLint("MissingPermission")
    private fun openOnThread(settings: CameraSettings, preview: SurfaceTexture, recorderSurface: Surface) {
            closeOnThread()
            this.settings = settings
            this.recorderSurface = recorderSurface
            val ch = manager.getCameraCharacteristics(settings.lens.cameraId)
            limits = LensLimits(
                exposureRange = ch.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)!!,
                activeArray = ch.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)!!,
                zoomRange = ch.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)!!,
            )
            preview.setDefaultBufferSize(1920, 1080)
            val ps = Surface(preview).also { previewSurface = it }
            manager.openCamera(settings.lens.cameraId, executor, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) = try {
                    device = d
                    _error.value = null
                    val outputs = listOf(OutputConfiguration(ps), OutputConfiguration(recorderSurface))
                    d.createCaptureSession(SessionConfiguration(SessionConfiguration.SESSION_REGULAR, outputs, executor,
                        object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) { session = s; repeat() }
                            override fun onConfigureFailed(s: CameraCaptureSession) { Log.e(TAG, "session configure failed"); _error.value = "falha ao configurar a câmera" }
                        }))
                } catch (e: IllegalArgumentException) {
                    // "Surface was abandoned": the preview went away mid-open (app leaving); onResume reopens.
                    Log.w(TAG, "open aborted", e); d.close(); device = null
                }
                override fun onDisconnected(d: CameraDevice) { d.close(); device = null; _error.value = "câmera desconectada" }
                override fun onError(d: CameraDevice, error: Int) { Log.e(TAG, "camera error $error"); d.close(); device = null; _error.value = "erro da câmera $error" }
            })
    }

    /** New settings that don't need a new session: only the repeating request changes. */
    fun update(settings: CameraSettings) {
        handler.post {
            val tapChanged = settings.focus is FocusSettings.Tap && settings.focus != this.settings.focus
            // Kelvin reuses the last AWB matrix; keep it for the next launch.
            if (settings.wb is WbSettings.Kelvin && this.settings.wb !is WbSettings.Kelvin) autoTransform[settings.lens]?.let { store.saveAutoTransform(settings.lens, it) }
            this.settings = settings
            repeat()
            if (tapChanged) triggerAf()
        }
    }

    private fun request(mutate: (CaptureRequest.Builder) -> Unit = {}): CaptureRequest? {
        val d = device ?: return null
        val l = limits ?: return null
        val b = d.createCaptureRequest(CameraDevice.TEMPLATE_RECORD)
        previewSurface?.let(b::addTarget)
        recorderSurface?.let(b::addTarget)
        val lens = settings.lens
        applySettings(b, settings, LENS_CAPS.getValue(lens), l, wbCalibration[lens].orEmpty(), autoTransform[lens])
        mutate(b)
        return b.build()
    }

    private val resultCallback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
            lastResult = result
            val lens = settings.lens
            if (result.get(CaptureResult.CONTROL_AWB_MODE) == CaptureResult.CONTROL_AWB_MODE_AUTO) {
                result.get(CaptureResult.COLOR_CORRECTION_TRANSFORM)?.let { autoTransform[lens] = it }
            }
            val g = result.get(CaptureResult.COLOR_CORRECTION_GAINS)?.let { Gains(it.red, it.greenEven, it.greenOdd, it.blue) }
            val cal = wbCalibration[lens]
            _live.value = LiveValues(
                exposureNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME),
                focusDiopters = result.get(CaptureResult.LENS_FOCUS_DISTANCE),
                kelvinEstimate = if (g != null && cal != null && cal.size >= 2) WhiteBalance.estimateKelvin(g.r, g.b, cal) else null,
                gains = g,
                afState = result.get(CaptureResult.CONTROL_AF_STATE),
            )
        }
    }

    private fun repeat() {
        val s = session ?: return
        val r = request() ?: return
        s.setRepeatingRequest(r, resultCallback, handler)
    }

    private fun triggerAf() {
        val s = session ?: return
        val r = request { it.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START) } ?: return
        s.capture(r, resultCallback, handler)
    }

    /** Cycles the AWB presets with known temperatures and records the gains the HAL picks for each. */
    suspend fun calibrateWb(): List<WbPoint> {
        val points = mutableListOf<WbPoint>()
        for ((mode, kelvin) in WhiteBalance.PRESET_KELVIN) {
            handler.post {
                val r = request { it.set(CaptureRequest.CONTROL_AWB_MODE, mode) } ?: return@post
                session?.setRepeatingRequest(r, resultCallback, handler)
            }
            delay(1500)
            lastResult?.get(CaptureResult.COLOR_CORRECTION_GAINS)?.let { points += WbPoint(kelvin, it.red, it.blue) }
        }
        val lens = settings.lens
        wbCalibration[lens] = points
        if (points.size >= 2) store.saveWbCalibration(lens, points)
        autoTransform[lens]?.let { store.saveAutoTransform(lens, it) }
        handler.post { repeat() }
        return points
    }

    /** Opens again with the last surfaces and settings, after onPause or an eviction; no-op before the first open. */
    fun reopen() {
        val t = previewTexture ?: return
        val r = recorderSurface ?: return
        handler.post { open(settings, t, r) }
    }

    fun close() = handler.post { closeOnThread() }

    private fun closeOnThread() {
        session?.close(); session = null
        device?.close(); device = null
        previewSurface?.release(); previewSurface = null
    }

    private companion object { const val TAG = "CineCam" }
}
