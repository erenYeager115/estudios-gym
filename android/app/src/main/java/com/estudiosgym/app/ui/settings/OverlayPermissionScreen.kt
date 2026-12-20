package com.estudiosgym.app.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.SectionHeader

/**
 * Explicación previa a abrir el ajuste del sistema «Mostrar sobre otras aplicaciones» (y, de paso, el estado
 * de las notificaciones). Android obliga a que el usuario conceda este permiso a mano; aquí se cuenta para qué
 * sirve, qué no hace y qué pasa si no se concede. Al volver de los ajustes se refresca el estado.
 */
@Composable
fun OverlayPermissionScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) refresh++ }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    // Se vuelve a leer cada vez que la pantalla vuelve a primer plano.
    val overlayGranted = refresh.let { Settings.canDrawOverlays(context) }
    val notificationsOn = refresh.let { NotificationManagerCompat.from(context).areNotificationsEnabled() }

    Scaffold(topBar = { BackTopBar("Cronómetro sobre otras apps", onBack) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionHeader("Burbuja sobre otras apps")
            Text(
                "Mientras entrenas, el tiempo puede verse en una burbuja redonda encima de las demás apps " +
                    "(el reproductor de música, por ejemplo). Puedes moverla y, al tocarla, pausar el cronómetro " +
                    "o volver al entreno.",
            )
            Text(
                "Android no deja que una app lo active sola: tienes que hacerlo tú en sus ajustes. Al pulsar el " +
                    "botón se abrirá «Mostrar sobre otras aplicaciones» con Estudios Gym; activa el interruptor y vuelve atrás.",
            )
            Text(
                "No usa internet ni envía nada: solo dibuja el tiempo del entreno y desaparece al terminarlo.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "Si no lo activas, todo funciona igual: el tiempo sigue en la notificación y en el botón flotante " +
                    "dentro de la app.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (overlayGranted) "Estado: activado." else "Estado: desactivado.",
                style = MaterialTheme.typography.titleSmall,
            )
            if (overlayGranted) {
                OutlinedButton(onClick = { message = open(context, overlayIntent(context)) }) {
                    Text("Abrir los ajustes de Android (para quitarlo)")
                }
            } else {
                Button(onClick = { message = open(context, overlayIntent(context)) }) {
                    Text("Abrir los ajustes de Android")
                }
            }

            SectionHeader("Notificación del entreno")
            Text(
                "Mientras hay un entreno en curso, una notificación fija enseña el tiempo con el móvil bloqueado " +
                    "o en otra app, con los botones Pausar y Abrir. Desaparece al terminar o descartar el entreno.",
            )
            Text(
                "Si la desactivas, el cronómetro sigue funcionando: solo no verás la notificación.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                if (notificationsOn) "Estado: activadas." else "Estado: desactivadas.",
                style = MaterialTheme.typography.titleSmall,
            )
            OutlinedButton(onClick = { message = open(context, notificationIntent(context)) }) {
                Text("Abrir los ajustes de notificaciones")
            }
            message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun overlayIntent(context: Context) =
    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))

private fun notificationIntent(context: Context) =
    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

/** Abre una pantalla de ajustes; devuelve un aviso si el móvil no la tiene (algunos fabricantes). */
private fun open(context: Context, intent: Intent): String? = try {
    context.startActivity(intent)
    null
} catch (e: ActivityNotFoundException) {
    "Este móvil no tiene esa pantalla de ajustes. Búscalo a mano en Ajustes › Aplicaciones › Estudios Gym."
}
