package app.cinecam

import android.graphics.SurfaceTexture
import android.media.MediaCodec
import android.media.MediaRecorder
import android.os.Bundle
import android.util.Log
import android.view.TextureView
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
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    lateinit var controller: CameraController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        controller = CameraController(this)
        setContent { CineCamApp(controller) }
    }

    // Another app can take the camera while we're in the background; reopen on every return.
    override fun onResume() { super.onResume(); controller.reopen() }
    override fun onPause() { controller.close(); super.onPause() }
}

// Temporary debug screen for Task 4; Task 9 replaces it.
@Composable
fun CineCamApp(controller: CameraController) {
    val live by controller.live.collectAsState()
    val settings = remember { mutableStateOf(CameraSettings()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { while (true) { delay(1000); Log.i("CineCamDebug", "live=${controller.live.value}") } }
    fun set(s: CameraSettings) { settings.value = s; controller.update(s); Log.i("CineCamDebug", "settings=$s") }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { ctx ->
            TextureView(ctx).apply {
                surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                        val persistent = MediaCodec.createPersistentInputSurface()
                        MediaRecorder(ctx).apply {
                            setVideoSource(MediaRecorder.VideoSource.SURFACE)
                            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                            setOutputFile(File(ctx.cacheDir, "dummy.mp4"))
                            setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                            setVideoSize(3840, 2160)
                            setVideoFrameRate(30)
                            setInputSurface(persistent)
                            prepare()
                        }
                        controller.open(settings.value, st, persistent)
                    }
                    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}
                    override fun onSurfaceTextureDestroyed(st: SurfaceTexture) = true
                    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}
                }
            }
        }, modifier = Modifier.fillMaxSize())
        Column {
            Text("exp=${live.exposureNs} focus=${live.focusDiopters} K=${live.kelvinEstimate} gains=${live.gains} af=${live.afState}", color = Color.Yellow)
            Row {
                Button({ set(settings.value.copy(exposure = ExposureSettings.ManualShutter(10.8))) }) { Text("1/1000") }
                Button({ set(settings.value.copy(exposure = ExposureSettings.Auto())) }) { Text("AE") }
                Button({ scope.launch { Log.i("CineCamDebug", "cal=${controller.calibrateWb()}") } }) { Text("Cal") }
                Button({ set(settings.value.copy(wb = WbSettings.Kelvin(3000))) }) { Text("3000K") }
                Button({ set(settings.value.copy(wb = WbSettings.Kelvin(7000))) }) { Text("7000K") }
            }
            Row {
                Button({ set(settings.value.copy(profile = Profile.LOG)) }) { Text("LOG") }
                Button({ set(settings.value.copy(profile = Profile.VIDEO)) }) { Text("VIDEO") }
                Button({ set(settings.value.copy(focus = FocusSettings.Manual(0f))) }) { Text("F∞") }
                Button({ set(settings.value.copy(focus = FocusSettings.Manual(10f))) }) { Text("F10") }
                Button({ set(settings.value.copy(focus = FocusSettings.Continuous)) }) { Text("AF") }
            }
        }
    }
}
