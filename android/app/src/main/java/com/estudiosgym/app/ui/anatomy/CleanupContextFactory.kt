package com.estudiosgym.app.ui.anatomy

import android.opengl.GLSurfaceView
import android.util.Log
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLContext
import javax.microedition.khronos.egl.EGLDisplay
import javax.microedition.khronos.egl.EGLSurface

/**
 * Crea contextos de OpenGL ES 3.0 como el de serie de `GLSurfaceView` y, justo antes de destruir uno, lo vuelve a
 * hacer actual y llama a `beforeDestroy` (en el hilo de OpenGL) para que el dibujador borre sus búferes, programa y FBO.
 *
 * Por qué: `GLSurfaceView` destruye el contexto al pausar y al salir la vista de la ventana; en este segundo caso el
 * hilo termina sin ejecutar los eventos en cola, así que pedir el borrado con `queueEvent` no sirve. Y hay controladores
 * (el del emulador, medido) que no liberan los búferes al destruir el contexto: cada vista que salía dejaba ~3,8 MB
 * (el modelo entero) en la memoria nativa del proceso.
 *
 * Cuando se llama a `destroyContext`, `GLSurfaceView` ya ha soltado la superficie de la ventana; el contexto se hace
 * actual sin superficie (`EGL_KHR_surfaceless_context`) o, si no se puede, con una superficie fuera de pantalla de 1×1.
 * Si nada de eso funciona se llama igual a `beforeDestroy` sin contexto actual (el dibujador solo olvida sus ids) y se
 * destruye el contexto: los controladores normales liberan entonces sus objetos.
 */
internal class CleanupContextFactory(private val beforeDestroy: () -> Unit) : GLSurfaceView.EGLContextFactory {
    @Volatile private var config: EGLConfig? = null

    /**
     * Límite conocido: si `eglCreateContext` devuelve `EGL_NO_CONTEXT` (p. ej. `EGL_BAD_ALLOC` con poca memoria) o no hay
     * configuración, `GLSurfaceView` lanza una excepción en su hilo de OpenGL y no hay forma limpia de evitarlo con esta
     * vista (habría que pasar a `TextureView` con un hilo EGL propio). La sonda `Gles3Probe` lo hace improbable.
     */
    override fun createContext(egl: EGL10, display: EGLDisplay, config: EGLConfig?): EGLContext {
        if (config == null) return EGL10.EGL_NO_CONTEXT
        this.config = config
        return egl.eglCreateContext(display, config, EGL10.EGL_NO_CONTEXT, intArrayOf(EGL_CONTEXT_CLIENT_VERSION, 3, EGL10.EGL_NONE))
    }

    override fun destroyContext(egl: EGL10, display: EGLDisplay, context: EGLContext) {
        var pbuffer: EGLSurface? = null
        var current = egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, context)
        if (!current) {
            val chosen = config
            if (chosen != null) {
                pbuffer = egl.eglCreatePbufferSurface(display, chosen, intArrayOf(EGL10.EGL_WIDTH, 1, EGL10.EGL_HEIGHT, 1, EGL10.EGL_NONE))
                    ?.takeIf { it != EGL10.EGL_NO_SURFACE }
                current = pbuffer != null && egl.eglMakeCurrent(display, pbuffer, pbuffer, context)
            }
        }
        try {
            beforeDestroy()
        } catch (e: RuntimeException) {
            Log.w(TAG, "no se pudieron borrar los recursos de OpenGL antes de destruir el contexto", e)
        } finally {
            if (current) egl.eglMakeCurrent(display, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_SURFACE, EGL10.EGL_NO_CONTEXT)
            pbuffer?.let { egl.eglDestroySurface(display, it) }
        }
        if (!egl.eglDestroyContext(display, context)) {
            Log.w(TAG, "eglDestroyContext falló (error 0x${Integer.toHexString(egl.eglGetError())})")
        }
    }

    private companion object {
        const val TAG = "AnatomyGl"
        const val EGL_CONTEXT_CLIENT_VERSION = 0x3098
    }
}
