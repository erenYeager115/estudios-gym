package com.estudiosgym.app.ui.anatomy

import android.app.ActivityManager
import android.content.Context
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES30

/**
 * Comprueba, antes de crear la vista, que el dispositivo puede abrir un contexto OpenGL ES 3.0.
 * `GLSurfaceView` lanza una excepción en su hilo si EGL falla y eso cerraría la app; con esta
 * prueba la pantalla puede avisar y dejar el resto funcionando.
 */
internal object Gles3Probe {

    /** `reason` explica por qué no hay 3D (o `null` si lo hay); `depthBits` es la precisión de profundidad disponible. */
    class Result(val reason: String?, val depthBits: Int)

    @Volatile private var cached: Result? = null

    fun check(context: Context): Result = cached ?: run(context).also { cached = it }

    private fun run(context: Context): Result {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val version = manager?.deviceConfigurationInfo?.reqGlEsVersion ?: 0
        if (version < 0x30000) return Result("Este móvil no admite OpenGL ES 3.0.", 0)
        return try {
            probeEgl()
        } catch (e: Throwable) {
            Result("No se pudo iniciar OpenGL (${e.message ?: e.javaClass.simpleName}).", 0)
        }
    }

    /** Hay una configuración de ventana ES 3.0 con RGB 8/8/8 y esa profundidad (el alfa da igual: 0 u 8). */
    private fun hasWindowConfig(display: android.opengl.EGLDisplay, depth: Int): Boolean {
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        val attributes = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x0040,
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT,
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, depth,
            EGL14.EGL_NONE,
        )
        return EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0
    }

    private fun probeEgl(): Result {
        val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val versions = IntArray(2)
        if (display == EGL14.EGL_NO_DISPLAY || !EGL14.eglInitialize(display, versions, 0, versions, 1)) {
            return Result("No se pudo iniciar EGL.", 0)
        }
        var context = EGL14.EGL_NO_CONTEXT
        var surface = EGL14.EGL_NO_SURFACE
        try {
            for (depth in intArrayOf(24, 16)) {
                val configs = arrayOfNulls<EGLConfig>(1)
                val count = IntArray(1)
                val attributes = intArrayOf(
                    EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT
                    EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                    EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8,
                    EGL14.EGL_DEPTH_SIZE, depth,
                    EGL14.EGL_NONE,
                )
                if (!EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) continue
                val config = configs[0] ?: continue
                context = EGL14.eglCreateContext(
                    display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0,
                )
                if (context == EGL14.EGL_NO_CONTEXT) continue
                surface = EGL14.eglCreatePbufferSurface(
                    display, config, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0,
                )
                if (surface == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(display, surface, surface, context)) {
                    return Result("No se pudo activar el contexto OpenGL.", 0)
                }
                val glVersion = GLES30.glGetString(GLES30.GL_VERSION).orEmpty()
                if (!glVersion.startsWith("OpenGL ES 3")) return Result("Este móvil no admite OpenGL ES 3.0.", 0)
                // La vista dibuja en una ventana, no en un pbuffer: debe haber también una config de ventana equivalente.
                if (!hasWindowConfig(display, depth)) return Result("Este móvil no tiene una configuración gráfica para dibujar en pantalla.", 0)
                return Result(null, depth)
            }
            return Result("Este móvil no admite OpenGL ES 3.0.", 0)
        } finally {
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surface != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, surface)
            if (context != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, context)
        }
    }
}
