package app.cinecam.record

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max

/** Peak audio level in dBFS: from its own AudioRecord while idle, from the MediaRecorder while recording. */
class AudioMeter {
    private val _level = MutableStateFlow(FLOOR_DB)
    val levelDb: StateFlow<Float> = _level

    @Volatile private var running = false
    private var thread: Thread? = null

    @SuppressLint("MissingPermission") // PermissionGate guarantees RECORD_AUDIO before this runs
    fun startIdle() {
        if (running) return
        running = true
        thread = Thread {
            val min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val ar = try {
                AudioRecord(MediaRecorder.AudioSource.CAMCORDER, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(min, RATE / 5))
            } catch (e: Exception) { Log.e("CineCam", "audio meter", e); running = false; return@Thread }
            val buf = ShortArray(RATE / 10) // 100 ms
            try {
                ar.startRecording()
                while (running) {
                    val n = ar.read(buf, 0, buf.size)
                    var peak = 0
                    for (i in 0 until n) peak = max(peak, abs(buf[i].toInt()))
                    if (n > 0) _level.value = toDbfs(peak)
                }
            } finally { ar.stop(); ar.release() }
        }.apply { name = "cinecam-meter"; start() }
    }

    /** Must run before the recorder starts: the mic can't feed both. */
    fun stopIdle() {
        running = false
        thread?.join(500)
        thread = null
    }

    /** While recording: feed MediaRecorder.getMaxAmplitude() every ~100 ms. */
    fun pollRecorder(amplitude: Int) { _level.value = toDbfs(amplitude) }

    companion object {
        const val FLOOR_DB = -60f
        private const val RATE = 48_000
        fun toDbfs(amp: Int): Float = if (amp <= 0) FLOOR_DB else max(FLOOR_DB, 20 * log10(amp / 32767f))
    }
}
