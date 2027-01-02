package app.smradio.clip

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLUtils
import android.view.Surface
import app.smradio.debug.DebugLog

/** The graphics processor, for one thread; it draws into the encoder and onto the screen. */
internal class Gl {
    private val display: EGLDisplay = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val config: EGLConfig
    private val context: EGLContext
    /** something has to be current while there is no surface yet */
    private val nowhere: EGLSurface

    init {
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "egl" }
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT,
            RECORDABLE, 1, EGL14.EGL_NONE,
        )
        val found = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        check(EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, n, 0) && n[0] > 0) { "no egl config" }
        config = found[0]!!
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        check(context != EGL14.EGL_NO_CONTEXT) { "no egl context" }
        nowhere = EGL14.eglCreatePbufferSurface(display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        current(nowhere)
        if (!told) {
            told = true
            val most = IntArray(1)
            GLES20.glGetIntegerv(GLES20.GL_MAX_TEXTURE_SIZE, most, 0)
            DebugLog.i("Clip", "GL: ${GLES20.glGetString(GLES20.GL_VENDOR)} · ${GLES20.glGetString(GLES20.GL_RENDERER)} · ${GLES20.glGetString(GLES20.GL_VERSION)}, картинка до ${most[0]}")
        }
    }

    fun surface(of: Surface): EGLSurface = EGL14.eglCreateWindowSurface(display, config, of, intArrayOf(EGL14.EGL_NONE), 0).also { check(it != EGL14.EGL_NO_SURFACE) { "no egl surface ${EGL14.eglGetError()}" } }

    fun current(s: EGLSurface?) { check(EGL14.eglMakeCurrent(display, s ?: nowhere, s ?: nowhere, context)) { "egl current ${EGL14.eglGetError()}" } }

    fun time(s: EGLSurface, ns: Long) { EGLExt.eglPresentationTimeANDROID(display, s, ns) }
    /** False: the surface is gone. */
    fun show(s: EGLSurface): Boolean = EGL14.eglSwapBuffers(display, s)
    /** Does not wait for the screen: the encoder must not be held up by it. */
    fun hurry() { EGL14.eglSwapInterval(display, 0) }
    fun drop(s: EGLSurface) { current(null); EGL14.eglDestroySurface(display, s) }

    fun release() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, nowhere)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }

    companion object {
        private const val RECORDABLE = 0x3142
        /** the processor is named in the log once */
        @Volatile private var told = false
        /** a picture of a decoder or of the camera */
        const val OUTSIDE = GLES11Ext.GL_TEXTURE_EXTERNAL_OES

        fun texture(kind: Int = GLES20.GL_TEXTURE_2D): Int {
            val id = IntArray(1)
            GLES20.glGenTextures(1, id, 0)
            GLES20.glBindTexture(kind, id[0])
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(kind, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            return id[0]
        }

        fun texture(of: Bitmap): Int = texture().also { GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, of, 0) }

        /**
         * [attributes]: all of [vertex], in the order of their numbers. They are given before the linking: otherwise the driver
         * numbers them as it likes, and a colour is read where a place is written (D-267).
         */
        fun program(vertex: String, fragment: String, attributes: List<String> = listOf("at")): Int {
            fun shader(kind: Int, text: String) = GLES20.glCreateShader(kind).also {
                GLES20.glShaderSource(it, text)
                GLES20.glCompileShader(it)
                val ok = IntArray(1)
                GLES20.glGetShaderiv(it, GLES20.GL_COMPILE_STATUS, ok, 0)
                check(ok[0] != 0) { "shader: ${GLES20.glGetShaderInfoLog(it)}" }
            }
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, vertex))
            GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fragment))
            attributes.forEachIndexed { i, name -> GLES20.glBindAttribLocation(p, i, name) }
            GLES20.glLinkProgram(p)
            val ok = IntArray(1)
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            check(ok[0] != 0) { "program: ${GLES20.glGetProgramInfoLog(p)}" }
            return p
        }
    }
}
