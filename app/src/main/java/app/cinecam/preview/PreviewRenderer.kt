package app.cinecam.preview

import android.content.Context
import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.util.Log
import app.cinecam.color.CubeLut
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Draws the camera preview with zebra, peaking and the monitoring LUT. None of it reaches the file:
 * the recorder gets ISP output on its own surface.
 */
class PreviewRenderer(private val context: Context, private val view: GLSurfaceView) : GLSurfaceView.Renderer {
    /** Called on the GL thread once the camera texture exists (again if the GL context is recreated). */
    var onTextureReady: ((SurfaceTexture) -> Unit)? = null

    @Volatile var monitorLut = false
    /** Zebra threshold in percent, or null for off. */
    @Volatile var zebraPercent: Int? = 95
    @Volatile var peaking = false

    private val _histogram = MutableStateFlow(IntArray(64))
    val histogram: StateFlow<IntArray> = _histogram

    lateinit var cameraTexture: SurfaceTexture
        private set

    private var program = 0
    private var oesTex = 0
    private var lutTex = 0
    private var fbo = 0
    private var fboTex = 0
    private var viewW = 0
    private var viewH = 0
    private var frame = 0
    private val texMatrix = FloatArray(16)
    private val pixels = ByteBuffer.allocateDirect(HIST_W * HIST_H * 4).order(ByteOrder.nativeOrder())

    // Full-screen quad: x, y, s, t
    private val quad = ByteBuffer.allocateDirect(16 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        .put(floatArrayOf(-1f, -1f, 0f, 0f, 1f, -1f, 1f, 0f, -1f, 1f, 0f, 1f, 1f, 1f, 1f, 1f)).apply { position(0) }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        program = link(asset("preview.vert"), asset("preview.frag"))
        oesTex = genTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES)
        lutTex = makeLut()
        fboTex = genTexture(GLES30.GL_TEXTURE_2D)
        GLES30.glTexImage2D(GLES30.GL_TEXTURE_2D, 0, GLES30.GL_RGBA8, HIST_W, HIST_H, 0, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, null)
        fbo = IntArray(1).also { GLES30.glGenFramebuffers(1, it, 0) }[0]
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_TEXTURE_2D, fboTex, 0)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        cameraTexture = SurfaceTexture(oesTex).apply { setOnFrameAvailableListener { view.requestRender() } }
        onTextureReady?.invoke(cameraTexture)
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) { viewW = width; viewH = height }

    override fun onDrawFrame(gl: GL10?) {
        cameraTexture.updateTexImage()
        cameraTexture.getTransformMatrix(texMatrix)
        GLES30.glUseProgram(program)
        bindCommon()

        if (frame++ % 6 == 0) histogramPass()

        // Letterbox the 16:9 picture inside the view.
        val w = minOf(viewW, viewH * 16 / 9)
        val h = w * 9 / 16
        GLES30.glViewport((viewW - w) / 2, (viewH - h) / 2, w, h)
        GLES30.glClearColor(0f, 0f, 0f, 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT)
        set1i("uPlain", 0)
        set1i("uMonitorLut", if (monitorLut) 1 else 0)
        GLES30.glUniform1f(loc("uZebra"), zebraPercent?.div(100f) ?: 2f)
        set1i("uPeaking", if (peaking) 1 else 0)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
    }

    /** The plain camera colour (the recorded signal), small, read back and binned. */
    private fun histogramPass() {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glViewport(0, 0, HIST_W, HIST_H)
        set1i("uPlain", 1)
        GLES30.glDrawArrays(GLES30.GL_TRIANGLE_STRIP, 0, 4)
        pixels.position(0)
        GLES30.glReadPixels(0, 0, HIST_W, HIST_H, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixels)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        val bytes = ByteArray(pixels.capacity()).also { pixels.position(0); pixels.get(it) }
        _histogram.value = Histogram.bin(bytes)
    }

    private fun bindCommon() {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        set1i("uCam", 0)
        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)
        set1i("uLut", 1)
        GLES30.glUniformMatrix4fv(loc("uTexMatrix"), 1, false, texMatrix, 0)
        // Landscape-locked: the buffers carry a transform for the portrait natural orientation; turn it back 90°.
        GLES30.glUniformMatrix2fv(loc("uRot"), 1, false, floatArrayOf(0f, -1f, 1f, 0f), 0)
        GLES30.glUniform2f(loc("uTexel"), 1f / 1920f, 1f / 1080f)
        for ((name, size, offset) in listOf(Triple("aPos", 2, 0), Triple("aTex", 2, 2))) {
            val a = GLES30.glGetAttribLocation(program, name)
            quad.position(offset)
            GLES30.glVertexAttribPointer(a, size, GLES30.GL_FLOAT, false, 16, quad)
            GLES30.glEnableVertexAttribArray(a)
        }
    }

    /** 33³ RGB8 3D texture of the same Log→Rec.709 transform as the exported .cube. */
    private fun makeLut(): Int {
        val n = 33
        val v = ByteArray(n) { (CubeLut.toRec709(it / (n - 1.0)) * 255 + 0.5).toInt().toByte() }
        val data = ByteBuffer.allocateDirect(n * n * n * 3)
        for (b in 0 until n) for (g in 0 until n) for (r in 0 until n) data.put(v[r]).put(v[g]).put(v[b])
        data.position(0)
        val t = genTexture(GLES30.GL_TEXTURE_3D)
        GLES30.glPixelStorei(GLES30.GL_UNPACK_ALIGNMENT, 1)
        GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, GLES30.GL_RGB8, n, n, n, 0, GLES30.GL_RGB, GLES30.GL_UNSIGNED_BYTE, data)
        return t
    }

    private fun genTexture(target: Int): Int {
        val t = IntArray(1).also { GLES30.glGenTextures(1, it, 0) }[0]
        GLES30.glBindTexture(target, t)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(target, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        return t
    }

    private fun loc(name: String) = GLES30.glGetUniformLocation(program, name)
    private fun set1i(name: String, v: Int) = GLES30.glUniform1i(loc(name), v)
    private fun asset(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String) = GLES30.glCreateShader(type).also {
            GLES30.glShaderSource(it, src); GLES30.glCompileShader(it)
            val ok = IntArray(1); GLES30.glGetShaderiv(it, GLES30.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0) error("shader: ${GLES30.glGetShaderInfoLog(it)}")
        }
        return GLES30.glCreateProgram().also {
            GLES30.glAttachShader(it, compile(GLES30.GL_VERTEX_SHADER, vs))
            GLES30.glAttachShader(it, compile(GLES30.GL_FRAGMENT_SHADER, fs))
            GLES30.glLinkProgram(it)
            val ok = IntArray(1); GLES30.glGetProgramiv(it, GLES30.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0) error("link: ${GLES30.glGetProgramInfoLog(it)}").also { Log.e("CineCam", "GL link failed") }
        }
    }

    private companion object { const val HIST_W = 128; const val HIST_H = 72 }
}
