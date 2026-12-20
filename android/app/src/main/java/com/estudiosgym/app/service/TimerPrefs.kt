package com.estudiosgym.app.service

import android.content.Context
import android.content.SharedPreferences
import com.estudiosgym.app.ui.components.DEFAULT_FLOATING_POSITION
import com.estudiosgym.app.ui.components.FloatingPosition
import com.estudiosgym.app.ui.components.sanePosition

/**
 * Pequeñas preferencias del cronómetro flotante: dónde dejó el usuario el botón y la burbuja y si ya se le
 * ofrecieron los permisos. Solo se guardan en el móvil; no son datos de entrenamiento.
 */
class TimerPrefs(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences("timer", Context.MODE_PRIVATE)

    /** Posición del botón dentro de la app. */
    var buttonPosition: FloatingPosition
        get() = read("button")
        set(value) = write("button", value)

    /** Posición de la burbuja sobre otras apps (aparte: no tiene por qué coincidir). */
    var bubblePosition: FloatingPosition
        get() = read("bubble")
        set(value) = write("bubble", value)

    /** Ya se pidió el permiso de notificaciones: no se vuelve a pedir solo (se puede cambiar en Ajustes). */
    var notificationsAsked: Boolean
        get() = prefs.getBoolean("notifications_asked", false)
        set(value) = prefs.edit().putBoolean("notifications_asked", value).apply()

    /** Ya se ofreció la burbuja al empezar un entreno: no se insiste (queda la entrada de Ajustes). */
    var overlayOffered: Boolean
        get() = prefs.getBoolean("overlay_offered", false)
        set(value) = prefs.edit().putBoolean("overlay_offered", value).apply()

    private fun read(key: String): FloatingPosition {
        if (!prefs.contains("${key}_x")) return DEFAULT_FLOATING_POSITION
        return sanePosition(prefs.getFloat("${key}_x", Float.NaN), prefs.getFloat("${key}_y", Float.NaN))
    }

    private fun write(key: String, position: FloatingPosition) {
        prefs.edit().putFloat("${key}_x", position.x).putFloat("${key}_y", position.y).apply()
    }
}
