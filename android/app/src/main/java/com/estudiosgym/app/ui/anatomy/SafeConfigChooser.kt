package com.estudiosgym.app.ui.anatomy

import android.opengl.GLSurfaceView
import javax.microedition.khronos.egl.EGL10
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.egl.EGLDisplay

/** Atributos de una configuración EGL que importan para elegir (los lee `SafeConfigChooser`; la elección es pura). */
internal class EglConfigInfo(
    val renderableType: Int,
    val surfaceType: Int,
    val red: Int,
    val green: Int,
    val blue: Int,
    val alpha: Int,
    val depth: Int,
)

internal object EglConfigChoice {
    const val OPENGL_ES3_BIT = 0x0040
    const val WINDOW_BIT = 0x0004

    /**
     * Índice de la mejor configuración: ES 3.0 + ventana + RGB 8/8/8 + profundidad ≥ `depthBits`; entre ellas, la de alfa 0
     * (alfa 8 se acepta), y a igualdad la de menos profundidad. `null` si ninguna sirve.
     */
    fun best(configs: List<EglConfigInfo>, depthBits: Int): Int? {
        var best: Int? = null
        for ((i, c) in configs.withIndex()) {
            if (!isSuitable(c, depthBits)) continue
            val current = best?.let { configs[it] }
            if (current == null || rank(c) < rank(current)) best = i
        }
        return best
    }

    /** Índice de la primera configuración ES 3.0 (da igual la superficie); `null` si no hay ninguna. */
    fun firstEs3(configs: List<EglConfigInfo>): Int? =
        configs.indexOfFirst { it.renderableType and OPENGL_ES3_BIT != 0 }.takeIf { it >= 0 }

    private fun isSuitable(c: EglConfigInfo, depthBits: Int) =
        c.renderableType and OPENGL_ES3_BIT != 0 && c.surfaceType and WINDOW_BIT != 0 &&
            c.red == 8 && c.green == 8 && c.blue == 8 && (c.alpha == 0 || c.alpha == 8) && c.depth >= depthBits

    // Menor es mejor: primero alfa 0, luego la profundidad más ajustada.
    private fun rank(c: EglConfigInfo) = (if (c.alpha == 0) 0 else 1000) + c.depth
}

/**
 * Elige la configuración de la ventana sin lanzar nunca una excepción (el selector de serie, `ComponentSizeChooser`,
 * lanza `IllegalArgumentException` en el hilo de OpenGL si no hay alfa exactamente 0, y eso cierra la app).
 * Si no hay ninguna configuración adecuada llama a `onNoSuitableConfig` (desde el hilo de OpenGL) y devuelve la primera
 * con ES 3.0 para que `GLSurfaceView` no lance. Si ni eso existe devuelve `null`: `CleanupContextFactory` lo traduce en
 * «sin contexto» y `GLSurfaceView` acaba lanzando (límite conocido; la sonda `Gles3Probe` lo descarta antes en la práctica).
 */
internal class SafeConfigChooser(
    private val depthBits: Int,
    private val onNoSuitableConfig: () -> Unit,
) : GLSurfaceView.EGLConfigChooser {

    override fun chooseConfig(egl: EGL10, display: EGLDisplay): EGLConfig? {
        val count = IntArray(1)
        if (!egl.eglGetConfigs(display, null, 0, count) || count[0] <= 0) {
            onNoSuitableConfig()
            return null
        }
        val all = arrayOfNulls<EGLConfig>(count[0])
        if (!egl.eglGetConfigs(display, all, count[0], count)) {
            onNoSuitableConfig()
            return null
        }
        val configs = all.filterNotNull()
        val infos = configs.map { c ->
            EglConfigInfo(
                renderableType = attribute(egl, display, c, EGL_RENDERABLE_TYPE),
                surfaceType = attribute(egl, display, c, EGL10.EGL_SURFACE_TYPE),
                red = attribute(egl, display, c, EGL10.EGL_RED_SIZE),
                green = attribute(egl, display, c, EGL10.EGL_GREEN_SIZE),
                blue = attribute(egl, display, c, EGL10.EGL_BLUE_SIZE),
                alpha = attribute(egl, display, c, EGL10.EGL_ALPHA_SIZE),
                depth = attribute(egl, display, c, EGL10.EGL_DEPTH_SIZE),
            )
        }
        EglConfigChoice.best(infos, depthBits)?.let { return configs[it] }
        onNoSuitableConfig()
        return EglConfigChoice.firstEs3(infos)?.let { configs[it] }
    }

    private fun attribute(egl: EGL10, display: EGLDisplay, config: EGLConfig, name: Int): Int {
        val value = IntArray(1)
        return if (egl.eglGetConfigAttrib(display, config, name, value)) value[0] else 0
    }

    private companion object {
        const val EGL_RENDERABLE_TYPE = 0x3040
    }
}
