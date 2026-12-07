package app.cinecam

import android.os.Bundle
import android.util.Log
import android.opengl.GLSurfaceView
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.viewinterop.AndroidView
import app.cinecam.camera.CameraController
import app.cinecam.camera.CameraSettings
import app.cinecam.camera.ExposureSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.Profile
import app.cinecam.camera.WbSettings
import app.cinecam.color.LogCurve
import app.cinecam.record.AudioMeter
import app.cinecam.record.LutExport
import app.cinecam.record.RecState
import app.cinecam.record.Recorder
import app.cinecam.settings.SettingsStore
import app.cinecam.preview.PreviewRenderer
import app.cinecam.sensors.HorizonLevel
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    lateinit var controller: CameraController
    lateinit var recorder: Recorder
    lateinit var store: SettingsStore
    val meter = AudioMeter()
    lateinit var level: HorizonLevel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent.getStringExtra("logc")?.toDoubleOrNull()?.let { LogCurve.c = it } // debug: Log tuning on device
        store = SettingsStore(this)
        level = HorizonLevel(this)
        controller = CameraController(this, store)
        recorder = Recorder(this)
        Thread { LutExport.ensureExported(this) }.start()
        val bitrate = intent.getIntExtra("bitrate", 0) // debug: small clips for tuning over a slow adb link
        intent.getIntExtra("zebra", 0).takeIf { it > 0 }?.let { store.zebraPercent = it } // debug: zebra threshold
        val saved = store.load()
        setContent { CineCamApp(controller, recorder, meter, store, level, if (bitrate > 0) saved.copy(bitrate = bitrate) else saved) }
    }

    // Another app can take the camera while we're in the background; reopen on every return.
    override fun onResume() { super.onResume(); controller.reopen(); meter.startIdle(); level.start() }

    // Review Focus 1: a clip is always finalized before the camera goes away.
    override fun onPause() {
        if (recorder.state.value is RecState.Recording) recorder.stop()
        meter.stopIdle()
        level.stop()
        controller.close()
        super.onPause()
    }

    override fun onDestroy() { recorder.release(); super.onDestroy() }
}

// Temporary debug screen for Task 4; Task 9 replaces it.
@Composable
fun CineCamApp(controller: CameraController, recorder: Recorder, meter: AudioMeter, store: SettingsStore, level: HorizonLevel, initial: CameraSettings) {
    val live by controller.live.collectAsState()
    val rec by recorder.state.collectAsState()
    val db by meter.levelDb.collectAsState()
    LaunchedEffect(rec) {
        if (rec is RecState.Recording) while (true) { meter.pollRecorder(recorder.maxAmplitude()); delay(100) }
    }
    val settings = remember { mutableStateOf(initial) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { while (true) { delay(1000); Log.i("CineCamDebug", "live=${controller.live.value} roll=${"%.1f".format(level.rollDeg.value)}") } }
    var calibrating by remember { mutableStateOf(false) }
    val renderer = remember { mutableStateOf<PreviewRenderer?>(null) }
    val aids = remember { mutableStateOf(Aids(zebra = true, peaking = store.peaking, monitorLut = store.monitorLut)) }
    val hist by (renderer.value?.histogram ?: kotlinx.coroutines.flow.MutableStateFlow(IntArray(64))).collectAsState()
    fun setAids(a: Aids) {
        aids.value = a; store.peaking = a.peaking; store.monitorLut = a.monitorLut
        renderer.value?.apply { zebraPercent = store.zebraPercent.takeIf { a.zebra }; peaking = a.peaking; monitorLut = a.monitorLut }
    }
    fun set(s: CameraSettings) { settings.value = s; controller.update(s); store.save(s); Log.i("CineCamDebug", "settings=$s") }
    // First Kelvin pick on an uncalibrated lens measures the AWB presets (~6 s), then applies.
    fun setKelvin(k: Int) {
        val s = settings.value.copy(wb = WbSettings.Kelvin(k))
        if (controller.hasWbCalibration(s.lens)) return set(s)
        calibrating = true
        scope.launch { Log.i("CineCamDebug", "cal=${controller.calibrateWb()}"); calibrating = false; set(s) }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                preserveEGLContextOnPause = true
                renderer.value = PreviewRenderer(ctx, this).also { r ->
                    r.zebraPercent = store.zebraPercent.takeIf { aids.value.zebra }
                    r.peaking = aids.value.peaking
                    r.monitorLut = aids.value.monitorLut
                    r.onTextureReady = { st -> post { recorder.prepare(settings.value); controller.open(settings.value, st, recorder.inputSurface) } }
                    setRenderer(r)
                }
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
            }
        }, modifier = Modifier.fillMaxSize())
        Column {
            if (calibrating) Text("Calibrando balanço de branco…", color = Color.Yellow)
            Text("rec=$rec audio=${"%.0f".format(db)} dBFS", color = Color.Yellow)
            Text("hist peak bin=${hist.indices.maxByOrNull { hist[it] }} clipped=${hist[63]} aids=${aids.value}", color = Color.Yellow)
            Text("exp=${live.exposureNs} focus=${live.focusDiopters} K=${live.kelvinEstimate} gains=${live.gains} af=${live.afState}", color = Color.Yellow)
            Row {
                Button({ set(settings.value.copy(exposure = ExposureSettings.ManualShutter(10.8))) }) { Text("1/1000") }
                Button({ set(settings.value.copy(exposure = ExposureSettings.Auto())) }) { Text("AE") }
                Button({ scope.launch { Log.i("CineCamDebug", "cal=${controller.calibrateWb()}") } }) { Text("Cal") }
                Button({ setKelvin(3000) }) { Text("3000K") }
                Button({ setKelvin(5500) }) { Text("5500K") }
                Button({ setKelvin(7000) }) { Text("7000K") }
            }
            Row {
                Button({
                    if (rec is RecState.Recording) { recorder.stop(); meter.startIdle() }
                    else { meter.stopIdle(); recorder.start() }
                }) { Text(if (rec is RecState.Recording) "STOP" else "REC") }
                Button({ set(settings.value.copy(profile = Profile.LOG)) }) { Text("LOG") }
                Button({ set(settings.value.copy(profile = Profile.VIDEO)) }) { Text("VIDEO") }
                Button({ set(settings.value.copy(focus = FocusSettings.Manual(0f))) }) { Text("F∞") }
                Button({ set(settings.value.copy(focus = FocusSettings.Manual(10f))) }) { Text("F10") }
                Button({ set(settings.value.copy(focus = FocusSettings.Continuous)) }) { Text("AF") }
            }
            Row {
                Button({ setAids(aids.value.copy(zebra = !aids.value.zebra)) }) { Text("ZEB") }
                Button({ setAids(aids.value.copy(peaking = !aids.value.peaking)) }) { Text("PEAK") }
                Button({ setAids(aids.value.copy(monitorLut = !aids.value.monitorLut)) }) { Text("MLUT") }
            }
        }
    }
}

/** Debug-screen toggles for the preview aids; Task 9 replaces this screen. */
data class Aids(val zebra: Boolean, val peaking: Boolean, val monitorLut: Boolean)
