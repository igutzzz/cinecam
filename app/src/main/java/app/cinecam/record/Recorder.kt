package app.cinecam.record

import android.content.Context
import android.media.MediaCodec
import android.media.MediaRecorder
import android.net.Uri
import android.media.MediaScannerConnection
import android.os.Environment
import android.util.Log
import android.view.Surface
import app.cinecam.camera.CameraSettings
import app.cinecam.camera.Codec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

sealed interface RecState {
    data object Idle : RecState
    data class Recording(val startedAtMs: Long, val uri: Uri) : RecState
    data class Error(val message: String) : RecState
}

/**
 * MediaRecorder fed by a persistent surface, so the camera session survives between clips.
 * Clips are written by path into Movies/CineCam/ and indexed by the media scanner when they end: through a
 * MediaStore fd the writer's final ftruncate fails with EIO on the A55 and stop() throws. Call on the main thread.
 */
class Recorder(private val context: Context) {
    val inputSurface: Surface = MediaCodec.createPersistentInputSurface()

    private val _state = MutableStateFlow<RecState>(RecState.Idle)
    val state: StateFlow<RecState> = _state

    private var mr: MediaRecorder? = null
    private var file: File? = null
    private var settings = CameraSettings()
    private val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "CineCam")

    /** Readies the next clip with [s]. Never while recording; controls are locked during REC. */
    fun prepare(s: CameraSettings) {
        if (_state.value is RecState.Recording) return
        discard()
        settings = s
        try {
            dir.mkdirs()
            // A kill between prepare and start leaves an empty hidden file; sweep only those, never footage.
            dir.listFiles { f -> f.name.startsWith(".next_") && f.length() == 0L }?.forEach { it.delete() }
            // Hidden until it starts, so an unused prepared clip never shows in the gallery.
            val f = File(dir, ".next_${System.nanoTime()}.mp4").also { file = it }
            mr = MediaRecorder(context).apply {
                setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
                setVideoSource(MediaRecorder.VideoSource.SURFACE)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setOutputFile(f)
                // A clean MAX_FILESIZE stop before the disk is full, instead of an ENOSPC writer error.
                setMaxFileSize((freeBytes() - RESERVE_BYTES).coerceAtLeast(1L))
                setVideoEncoder(if (s.codec == Codec.HEVC) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264)
                setVideoSize(s.width, s.height)
                setVideoFrameRate(s.fps)
                setVideoEncodingBitRate(s.bitrate)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioChannels(2)
                setAudioSamplingRate(48_000)
                setAudioEncodingBitRate(192_000)
                setInputSurface(inputSurface)
                setOnErrorListener { _, what, extra -> fail(if (freeBytes() < 2 * RESERVE_BYTES) "armazenamento cheio" else "erro do gravador $what/$extra") }
                setOnInfoListener { _, what, _ ->
                    when (what) {
                        MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED ->
                            fail(if (freeBytes() < 2 * RESERVE_BYTES) "armazenamento cheio" else "limite de tamanho do arquivo")
                        MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED -> fail("duração máxima atingida")
                    }
                }
                prepare()
            }
        } catch (e: Exception) {
            Log.e(TAG, "prepare", e)
            discard()
            _state.value = RecState.Error("Não foi possível preparar a gravação: ${e.message}")
        }
    }

    fun start() {
        val r = mr ?: return
        val f = file ?: return
        // The clip is named when it starts, not when it was prepared.
        val named = File(dir, uniqueName(LocalDateTime.now()) { File(dir, it).exists() })
        if (f.renameTo(named)) file = named
        try {
            r.start()
            _state.value = RecState.Recording(System.currentTimeMillis(), Uri.fromFile(file))
        } catch (e: Exception) {
            Log.e(TAG, "start", e)
            _state.value = RecState.Error("Não foi possível iniciar a gravação: ${e.message}")
            prepare(settings)
        }
    }

    /** Finalizes the clip (safe to call from onPause) and readies the next one. */
    fun stop() = end(null)

    /** Stops the take because something outside the recorder failed (e.g. the camera dropped out). */
    fun interrupt(reason: String) = fail(reason)

    fun freeBytes(): Long = dir.also { it.mkdirs() }.usableSpace

    fun maxAmplitude(): Int = if (_state.value is RecState.Recording) mr?.maxAmplitude ?: 0 else 0

    /** Drops the prepared, never-started clip; for onDestroy. */
    fun release() { if (_state.value !is RecState.Recording) discard() }

    private fun fail(reason: String) = end("Gravação interrompida: $reason")

    private fun end(error: String?) {
        if (_state.value !is RecState.Recording) return
        val r = mr ?: return
        val finished = try { r.stop(); true } catch (e: RuntimeException) { Log.e(TAG, "stop", e); false }
        r.release(); mr = null
        file?.let { f ->
            // Keep whatever was written, even after an error: a partial clip beats no clip.
            if (finished || error != null) {
                // The start-time rename failed: give the clip a visible name now so it is never swept.
                val kept = if (!f.name.startsWith(".next_")) f
                    else File(dir, uniqueName(LocalDateTime.now()) { File(dir, it).exists() }).takeIf { f.renameTo(it) } ?: f
                MediaScannerConnection.scanFile(context, arrayOf(kept.path), arrayOf("video/mp4"), null)
            }
            else f.delete()
        }
        file = null
        _state.value = if (error != null) RecState.Error(error) else RecState.Idle
        prepare(settings)
    }

    private fun discard() {
        mr?.release(); mr = null
        file?.delete(); file = null
    }

    companion object {
        private const val TAG = "CineCam"
        /** Left free on the disk; the recorder stops before it. */
        const val RESERVE_BYTES = 100_000_000L
        private val NAME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
        fun fileName(t: LocalDateTime) = "CINE_${t.format(NAME)}.mp4"

        /** [fileName], with _2, _3… when a clip already took that second. */
        fun uniqueName(t: LocalDateTime, exists: (String) -> Boolean): String {
            val base = fileName(t).removeSuffix(".mp4")
            return generateSequence(1) { it + 1 }.map { if (it == 1) "$base.mp4" else "${base}_$it.mp4" }.first { !exists(it) }
        }
    }
}
