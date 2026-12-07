package app.cinecam.ui

import android.opengl.GLSurfaceView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.cinecam.camera.CameraController
import app.cinecam.camera.CameraSettings
import app.cinecam.camera.FocusSettings
import app.cinecam.camera.LENS_CAPS
import app.cinecam.camera.WbSettings
import app.cinecam.preview.PreviewRenderer
import app.cinecam.record.AudioMeter
import app.cinecam.record.RecState
import app.cinecam.record.Recorder
import app.cinecam.sensors.HorizonLevel
import app.cinecam.settings.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

@Composable
fun CameraScreen(controller: CameraController, recorder: Recorder, meter: AudioMeter, store: SettingsStore, level: HorizonLevel) {
    val live by controller.live.collectAsState()
    val rec by recorder.state.collectAsState()
    val db by meter.levelDb.collectAsState()
    val roll by level.rollDeg.collectAsState()
    val camError by controller.error.collectAsState()
    val recording = rec is RecState.Recording
    val scope = rememberCoroutineScope()

    var settings by remember { mutableStateOf(store.load().let { fitToLens(it, LENS_CAPS.getValue(it.lens)) }) }
    var aids by remember {
        mutableStateOf(Aids(store.zebraOn, store.zebraPercent, store.showGrid, store.guide, store.showLevel, store.peaking, store.monitorLut))
    }
    var renderer by remember { mutableStateOf<PreviewRenderer?>(null) }
    var sheet by remember { mutableStateOf(Sheet.NONE) }
    var calibrating by remember { mutableStateOf(false) }
    var elapsed by remember { mutableLongStateOf(0L) }
    var banner by remember { mutableStateOf<String?>(null) }
    var free by remember { mutableLongStateOf(recorder.freeBytes()) }
    val histogram by (renderer?.histogram ?: remember { MutableStateFlow(IntArray(64)) }).collectAsState()
    val caps = LENS_CAPS.getValue(settings.lens)
    val zoom = remember(settings.lens) { controller.zoomRange(settings.lens).let { it.lower..it.upper } }

    // Kelvin needs this lens's AWB preset gains first (~6 s, once per lens, then persisted).
    fun calibrateIfNeeded(s: CameraSettings, afterOpen: Boolean) {
        if (s.wb !is WbSettings.Kelvin || controller.hasWbCalibration(s.lens) || calibrating) return
        calibrating = true
        scope.launch {
            if (afterOpen) delay(1500)
            controller.calibrateWb()
            calibrating = false
            controller.update(settings)
        }
    }

    fun apply(raw: CameraSettings) {
        val s = fitToLens(raw, LENS_CAPS.getValue(raw.lens))
        val reopen = needsNewSession(settings, s)
        if (recording && reopen) return // Review Focus 4: format and lens are locked during REC
        settings = s
        store.save(s)
        if (reopen) {
            recorder.prepare(s)
            renderer?.let { controller.open(s, it.cameraTexture, recorder.inputSurface) }
        } else controller.update(s)
        calibrateIfNeeded(s, afterOpen = reopen)
    }

    fun setAids(a: Aids) {
        aids = a
        store.zebraOn = a.zebra; store.zebraPercent = a.zebraPercent; store.showGrid = a.grid; store.guide = a.guide
        store.showLevel = a.level; store.peaking = a.peaking; store.monitorLut = a.monitorLut
        renderer?.apply { zebraPercent = a.zebraPercent.takeIf { a.zebra }; peaking = a.peaking; monitorLut = a.monitorLut }
    }

    LaunchedEffect(rec) {
        when (val r = rec) {
            is RecState.Recording -> while (true) {
                elapsed = System.currentTimeMillis() - r.startedAtMs
                meter.pollRecorder(recorder.maxAmplitude())
                delay(100)
            }
            is RecState.Error -> banner = r.message // stays until dismissed or the next REC
            RecState.Idle -> {}
        }
    }

    LaunchedEffect(Unit) { while (true) { free = recorder.freeBytes(); delay(2000) } }

    // The camera dropped out mid-take: end the clip now rather than record audio over a frozen picture.
    LaunchedEffect(camError) {
        val e = camError ?: return@LaunchedEffect
        if (recorder.state.value is RecState.Recording) recorder.interrupt(e) else banner = "Câmera interrompida: $e"
    }
    val left = secondsLeft(free, settings.bitrate)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { ctx ->
            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                preserveEGLContextOnPause = true
                val r = PreviewRenderer(ctx, this)
                r.zebraPercent = aids.zebraPercent.takeIf { aids.zebra }
                r.peaking = aids.peaking
                r.monitorLut = aids.monitorLut
                r.onTextureReady = { st ->
                    post {
                        recorder.prepare(settings)
                        controller.open(settings, st, recorder.inputSurface)
                        calibrateIfNeeded(settings, afterOpen = true)
                    }
                }
                setRenderer(r)
                renderMode = GLSurfaceView.RENDERMODE_WHEN_DIRTY
                renderer = r
            }
        }, modifier = Modifier.fillMaxSize())

        Box(Modifier.fillMaxSize().pointerInput(caps.manualFocus) {
            detectTapGestures { p ->
                if (!caps.manualFocus) return@detectTapGestures
                val img = imageRect(size.width.toFloat(), size.height.toFloat())
                if (img.contains(p)) apply(settings.copy(focus = FocusSettings.Tap((p.x - img.left) / img.width, (p.y - img.top) / img.height)))
            }
        }) { Overlays(aids, roll) }

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            TopBar(settings, live, caps, recording, sheet, aids, { sheet = it }, ::apply, ::setAids)
            if (calibrating) Text("Calibrando balanço de branco…", color = Accent, modifier = Modifier.padding(8.dp))
            banner?.let { Text("$it  ✕", color = Color.White, modifier = Modifier.background(Color(0xCCB00020)).clickable { banner = null }.padding(8.dp)) }
            Spacer(Modifier.weight(1f))
            BottomBar(settings, live, caps, recording, if (recording) elapsed else 0L, left, histogram, db, zoom, ::apply) {
                banner = null
                if (recording) { recorder.stop(); meter.startIdle() }
                else if (left < 30) banner = "Pouco espaço livre: libere armazenamento para gravar."
                else { meter.stopIdle(); recorder.start() }
            }
        }
    }
}
