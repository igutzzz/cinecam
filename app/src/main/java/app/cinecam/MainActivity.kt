package app.cinecam

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import app.cinecam.camera.CameraController
import app.cinecam.record.AudioMeter
import app.cinecam.record.LutExport
import app.cinecam.record.RecState
import app.cinecam.record.Recorder
import app.cinecam.sensors.HorizonLevel
import app.cinecam.settings.SettingsStore
import app.cinecam.ui.CameraScreen
import app.cinecam.ui.PermissionGate

class MainActivity : ComponentActivity() {
    private lateinit var store: SettingsStore
    private lateinit var controller: CameraController
    private lateinit var recorder: Recorder
    private lateinit var level: HorizonLevel
    private val meter = AudioMeter()
    private val resumes = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A screen timeout would pause the activity and end an unattended take.
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        store = SettingsStore(this)
        controller = CameraController(this, store)
        recorder = Recorder(this)
        level = HorizonLevel(this)
        Thread { LutExport.ensureExported(this) }.start()
        setContent { PermissionGate(resumes.intValue) { CameraScreen(controller, recorder, meter, store, level) } }
    }

    // Another app can take the camera while we're in the background; reopen on every return.
    override fun onResume() {
        super.onResume()
        resumes.intValue++
        controller.reopen()
        meter.startIdle()
        level.start()
    }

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
