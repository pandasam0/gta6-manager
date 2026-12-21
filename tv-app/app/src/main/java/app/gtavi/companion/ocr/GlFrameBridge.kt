package app.gtavi.companion.ocr

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Turns the video decoder's frames into plain RGBA pictures in [target] (an RGBA ImageReader's surface), on any device.
 *
 * Why: a hardware decoder writes frames in its own pixel layout (usually a vendor YUV format). Handed an RGBA ImageReader
 * directly, most TV chips produce frames the reader can't open ("format doesn't match"), so the app saw no picture at all,
 * at every size, although the PS5 was sending one. The emulator's tests fed pictures with a canvas and never hit this.
 * Here the decoder renders into a SurfaceTexture (which takes any decoder format), and the GPU draws each frame onto the
 * RGBA surface: the standard way to read decoded video, supported on every Android device with a GPU.
 *
 * All GL work runs on one thread of its own. [inputSurface] is what the decoder (or the test feeder) draws into.
 */
class GlFrameBridge(private val width: Int, private val height: Int, target: Surface) {
    private val thread = HandlerThread("frames-gl").apply { start() }
    private val handler = Handler(thread.looper)

    private var display: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var context: EGLContext = EGL14.EGL_NO_CONTEXT
    private var eglSurface: EGLSurface = EGL14.EGL_NO_SURFACE
    private var texture = 0
    private var program = 0
    private var aPos = 0
    private var aTex = 0
    private var uTex = 0
    private lateinit var st: SurfaceTexture
    private val matrix = FloatArray(16)
    private val quad: FloatBuffer = ByteBuffer.allocateDirect(QUAD.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(QUAD); position(0) }
    @Volatile private var released = false

    /** Where the decoder renders. */
    lateinit var inputSurface: Surface
        private set
    /** Frames drawn into [target] so far. */
    @Volatile var drawn = 0L
        private set
    /** Last GL error while drawing (null when all is well): shown in the TV's status so a problem can be seen. */
    @Volatile var drawError: String? = null
        private set

    init {
        var failure: Throwable? = null
        val done = CountDownLatch(1)
        handler.post {
            try { setUp(target) } catch (t: Throwable) { failure = t }
            done.countDown()
        }
        if (!done.await(5, TimeUnit.SECONDS)) failure = IllegalStateException("GL setup timed out")
        failure?.let { release(); throw it }
    }

    private fun setUp(target: Surface) {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        check(display != EGL14.EGL_NO_DISPLAY) { "no EGL display" }
        val ver = IntArray(2)
        check(EGL14.eglInitialize(display, ver, 0, ver, 1)) { "eglInitialize failed" }
        // 8 bits for each of R, G, B and A: the ImageReader is RGBA_8888 and takes only buffers of that exact format.
        val attrs = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT, EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(16)
        val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, attrs, 0, configs, 0, configs.size, n, 0) && n[0] > 0) { "no RGBA8888 EGL config" }
        val config = (0 until n[0]).mapNotNull { configs[it] }.firstOrNull { c ->
            listOf(EGL14.EGL_RED_SIZE, EGL14.EGL_GREEN_SIZE, EGL14.EGL_BLUE_SIZE, EGL14.EGL_ALPHA_SIZE).all { a ->
                val v = IntArray(1); EGL14.eglGetConfigAttrib(display, c, a, v, 0) && v[0] == 8
            }
        } ?: configs[0]!!
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed: 0x${Integer.toHexString(EGL14.eglGetError())}" }
        eglSurface = EGL14.eglCreateWindowSurface(display, config, target, intArrayOf(EGL14.EGL_NONE), 0)
        check(eglSurface != EGL14.EGL_NO_SURFACE) { "eglCreateWindowSurface failed: 0x${Integer.toHexString(EGL14.eglGetError())}" }
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) { "eglMakeCurrent failed" }

        program = link(VERTEX, FRAGMENT)
        aPos = GLES20.glGetAttribLocation(program, "aPos")
        aTex = GLES20.glGetAttribLocation(program, "aTex")
        uTex = GLES20.glGetUniformLocation(program, "uTex")

        val t = IntArray(1)
        GLES20.glGenTextures(1, t, 0)
        texture = t[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
        // Drawn 1:1, so nearest keeps thin subtitle letters sharp (half-float texture coordinates would blur them).
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_NEAREST)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        st = SurfaceTexture(texture)
        st.setDefaultBufferSize(width, height)
        st.setOnFrameAvailableListener({ draw() }, handler)
        inputSurface = Surface(st)
    }

    /** On the GL thread: takes the newest decoded frame and draws it, upright and full size, into the RGBA surface. */
    private fun draw() {
        if (released) return
        try {
            st.updateTexImage()
            st.getTransformMatrix(matrix)   // also crops the decoder's padding (e.g. 540 lines decoded as 544)
            GLES20.glViewport(0, 0, width, height)
            GLES20.glUseProgram(program)
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
            GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, texture)
            quad.position(0)
            GLES20.glVertexAttribPointer(aPos, 2, GLES20.GL_FLOAT, false, 16, quad)
            GLES20.glEnableVertexAttribArray(aPos)
            quad.position(2)
            GLES20.glVertexAttribPointer(aTex, 2, GLES20.GL_FLOAT, false, 16, quad)
            GLES20.glEnableVertexAttribArray(aTex)
            GLES20.glUniformMatrix4fv(uTex, 1, false, matrix, 0)
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            if (!EGL14.eglSwapBuffers(display, eglSurface)) {
                drawError = "eglSwapBuffers 0x${Integer.toHexString(EGL14.eglGetError())}"
                return
            }
            drawn++
            drawError = null
        } catch (t: Throwable) {
            drawError = "${t.javaClass.simpleName}: ${t.message}".take(120)
        }
    }

    /** Frees the GL objects and stops the thread. Call after the decoder stopped drawing into [inputSurface]. */
    fun release() {
        if (released) return
        released = true
        val done = CountDownLatch(1)
        handler.post {
            runCatching { if (::st.isInitialized) { st.setOnFrameAvailableListener(null); st.release() } }
            runCatching { if (::inputSurface.isInitialized) inputSurface.release() }
            if (display != EGL14.EGL_NO_DISPLAY) {
                runCatching {
                    if (program != 0) GLES20.glDeleteProgram(program)
                    if (texture != 0) GLES20.glDeleteTextures(1, intArrayOf(texture), 0)
                }
                EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                if (eglSurface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurface)
                if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
                // No eglTerminate: the display is shared with the rest of the app (text recognition may use it too).
                EGL14.eglReleaseThread()
            }
            done.countDown()
        }
        done.await(3, TimeUnit.SECONDS)
        thread.quitSafely()
    }

    private fun link(vs: String, fs: String): Int {
        fun compile(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: ${GLES20.glGetShaderInfoLog(s)}" }
            return s
        }
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, compile(GLES20.GL_VERTEX_SHADER, vs))
        GLES20.glAttachShader(p, compile(GLES20.GL_FRAGMENT_SHADER, fs))
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "link: ${GLES20.glGetProgramInfoLog(p)}" }
        return p
    }

    private companion object {
        // x, y, s, t for a full-screen strip. GL's y goes up and so does the texture's t, so the picture lands upright.
        val QUAD = floatArrayOf(
            -1f, -1f, 0f, 0f,
            1f, -1f, 1f, 0f,
            -1f, 1f, 0f, 1f,
            1f, 1f, 1f, 1f,
        )
        val VERTEX = """
            attribute vec4 aPos;
            attribute vec4 aTex;
            uniform mat4 uTex;
            varying vec2 vTex;
            void main() { gl_Position = aPos; vTex = (uTex * aTex).xy; }
        """.trimIndent()
        val FRAGMENT = """
            #extension GL_OES_EGL_image_external : require
            #ifdef GL_FRAGMENT_PRECISION_HIGH
            precision highp float;
            #else
            precision mediump float;
            #endif
            varying vec2 vTex;
            uniform samplerExternalOES sTex;
            void main() { gl_FragColor = texture2D(sTex, vTex); }
        """.trimIndent()   // the #extension line must come first
    }
}
