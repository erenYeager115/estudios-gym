package com.estudiosgym.app.data.technique

import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.fail
import org.junit.Test

/**
 * MediaPipe (tasks-core) trae métricas de uso que envía a Google con datatransport (destino «cct»).
 * La app no envía nada fuera del móvil: el manifiesto quita el servicio que registra ese destino.
 * Si una actualización de MediaPipe lo vuelve a meter, esta prueba falla.
 */
class NoTelemetryTest {
    @Test
    fun transportBackendDiscoveryIsNotDeclared() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(
            context.packageName,
            "com.google.android.datatransport.runtime.backends.TransportBackendDiscovery",
        )
        try {
            context.packageManager.getServiceInfo(component, PackageManager.GET_META_DATA)
            fail("El servicio de envío de métricas de datatransport sigue declarado en el manifiesto")
        } catch (_: PackageManager.NameNotFoundException) {
            // Correcto: sin ese servicio no hay destino para enviar nada.
        }
    }
}
