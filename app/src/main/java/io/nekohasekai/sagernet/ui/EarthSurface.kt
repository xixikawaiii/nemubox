package io.nekohasekai.sagernet.ui

import android.content.Context
import android.content.res.AssetManager
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.GLES20.*
import android.opengl.GLUtils
import android.os.Handler
import android.os.HandlerThread
import android.view.TextureView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/** Transparent GPU layer. Only camera changes redraw the texture, not network samples. */
internal class EarthSurface(context: Context) : TextureView(context), TextureView.SurfaceTextureListener {
    private data class Frame(val center: GeoPoint, val radius: Float, val width: Int, val height: Int)
    private var last: Frame? = null
    private var worker: HandlerThread? = null
    private var queue: Handler? = null
    private var renderer: EarthGL? = null
    var unavailable = false
        private set
    init {
        isOpaque = false
        surfaceTextureListener = this
    }
    fun camera(center: GeoPoint, radius: Float) {
        val frame = Frame(center, radius, width, height)
        if (last == frame) return
        last = frame
        submit(frame)
    }
    private fun submit(frame: Frame) {
        val target = renderer ?: return
        if (frame.radius <= 0 || frame.width < 1 || frame.height < 1) return
        queue?.removeMessages(1)
        queue?.obtainMessage(1, Runnable {
            if (target.ready) target.render(frame)
        })?.sendToTarget()
    }
    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        val engine = EarthGL()
        renderer = engine
        val thread = HandlerThread("nemubox-globe").also { it.start() }
        worker = thread
        val handler = Handler(thread.looper) { msg ->
            (msg.obj as? Runnable)?.run()
            true
        }
        queue = handler
        val assets = context.applicationContext.assets
        handler.post {
            try { engine.start(st, assets) } catch (e: Throwable) {
                    if (e !is Exception && e !is OutOfMemoryError) throw e
                android.util.Log.w("nemubox", "Globe renderer unavailable", e)
                post {
                    if (renderer === engine) {
                        unavailable = true
                        (parent as? android.view.View)?.invalidate()
                    }
                }
            }
        }
        unavailable = false
        onSurfaceTextureSizeChanged(st, w, h)
    }
    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
        val current = last?.copy(width = w, height = h) ?: return
        last = current
        submit(current)
    }
    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val handler = queue ?: return true
        val thread = worker
        val engine = renderer
        worker = null
        renderer = null
        queue = null
        handler.removeMessages(1)
        handler.post {
            try { engine?.release() } finally { st.release(); thread?.quitSafely() }
        }
        return false
    }
    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    private class EarthGL {
        private var display = EGL14.EGL_NO_DISPLAY
        private var context = EGL14.EGL_NO_CONTEXT
        private var surface = EGL14.EGL_NO_SURFACE
        private var program = 0
        var ready = false
            private set
        private val quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
            position(0)
        }
        fun start(st: SurfaceTexture, assets: AssetManager) {
            display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            check(EGL14.eglInitialize(display, null, 0, null, 0))
            val options = intArrayOf(
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_ALPHA_SIZE, 8, EGL14.EGL_NONE
            )
            val configs = arrayOfNulls<android.opengl.EGLConfig>(1)
            val count = IntArray(1)
            check(EGL14.eglChooseConfig(display, options, 0, configs, 0, 1, count, 0) && count[0] > 0)
            context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT,
                intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
            surface = EGL14.eglCreateWindowSurface(display, configs[0], st, intArrayOf(EGL14.EGL_NONE), 0)
            check(EGL14.eglMakeCurrent(display, surface, surface, context))
            val status = IntArray(1)
            program = glCreateProgram()
            fun shader(type: Int, text: String) {
                val id = glCreateShader(type)
                glShaderSource(id, text)
                glCompileShader(id)
                glGetShaderiv(id, GL_COMPILE_STATUS, status, 0)
                check(status[0] != 0) { glGetShaderInfoLog(id) }
                glAttachShader(program, id)
                glDeleteShader(id)
            }
            shader(GL_VERTEX_SHADER, "attribute vec2 pos; void main(){gl_Position=vec4(pos,0.,1.);}")
            shader(GL_FRAGMENT_SHADER, assets.open("globe/earth.frag").bufferedReader().use { it.readText() })
            glBindAttribLocation(program, 0, "pos")
            glLinkProgram(program)
            glGetProgramiv(program, GL_LINK_STATUS, status, 0)
            check(status[0] != 0) { glGetProgramInfoLog(program) }
            glUseProgram(program)
            glVertexAttribPointer(0, 2, GL_FLOAT, false, 0, quad)
            glEnableVertexAttribArray(0)
            val id = IntArray(1)
            glGenTextures(1, id, 0)
            glBindTexture(GL_TEXTURE_2D, id[0])
            // ES 2.0 can use non-power-of-two textures with clamp and no mipmaps.
            glGetIntegerv(GL_MAX_TEXTURE_SIZE, status, 0)
            val map = PlanetAtlas.texture(assets, status[0])
            val mipmaps = glGetString(GL_EXTENSIONS)?.split(' ')?.contains("GL_OES_texture_npot") == true
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER,
                if (mipmaps) GL_LINEAR_MIPMAP_LINEAR else GL_LINEAR)
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
            try { GLUtils.texImage2D(GL_TEXTURE_2D, 0, map, 0) } finally { map.recycle() }
            if (mipmaps) glGenerateMipmap(GL_TEXTURE_2D)
            glUniform1i(glGetUniformLocation(program, "atlas"), 0)
            check(glGetError() == GL_NO_ERROR)
            ready = true
        }
        fun render(f: Frame) {
            val lat = Math.toRadians(f.center.lat)
            glViewport(0, 0, f.width, f.height)
            glUniform2f(glGetUniformLocation(program, "viewport"), f.width.toFloat(), f.height.toFloat())
            glUniform1f(glGetUniformLocation(program, "radius"), f.radius)
            glUniform3f(glGetUniformLocation(program, "pose"), sin(lat).toFloat(), cos(lat).toFloat(),
                Math.toRadians(f.center.lon).toFloat())
            glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)
            EGL14.eglSwapBuffers(display, surface)
        }
        fun release() {
            if (display == EGL14.EGL_NO_DISPLAY) return
            if (program != 0) glDeleteProgram(program)
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
            EGL14.eglTerminate(display)
        }
    }
}
