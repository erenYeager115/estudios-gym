package com.estudiosgym.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.estudiosgym.app.App
import com.estudiosgym.app.MainActivity
import com.estudiosgym.app.R
import com.estudiosgym.app.data.training.ActiveClock
import com.estudiosgym.app.data.training.toggleClockPause
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Servicio en primer plano mientras haya un entreno en curso: la notificación fija «Entreno en curso» (con el
 * cronómetro del sistema, que corre solo) y, si el usuario concedió el permiso, la burbuja sobre otras apps.
 *
 * - Lo arranca `MainActivity` (con la app visible, que es cuando Android lo permite) al empezar un entreno y
 *   cada vez que se abre la app con uno en curso: tras reiniciar el móvil basta con abrir la app.
 * - Se para solo cuando no queda entreno en curso (terminado o descartado).
 * - Sin permiso de notificaciones (Android 13+) el servicio corre igual: Android no enseña la notificación,
 *   pero la burbuja y el botón dentro de la app siguen.
 * - No usa red ni sensores.
 */
class WorkoutTimerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clockState = MutableStateFlow<ActiveClock?>(null)
    private lateinit var app: App
    private lateinit var prefs: TimerPrefs
    private var bubble: TimerBubble? = null
    private var inForeground = false
    private var watching = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        app = application as App
        prefs = TimerPrefs(this)
        createChannel()
        bubble = TimerBubble(
            context = this,
            onPositionChanged = { prefs.bubblePosition = it },
            onToggle = { toggleClock() },
            onOpen = { openWorkout() },
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!inForeground) {
            // Hay que llamar a startForeground enseguida; el contenido real llega con el primer valor del reloj.
            try {
                enterForeground(build(NotificationContent("Entreno en curso", "", false, 0L, "Pausar")))
                inForeground = true
            } catch (e: RuntimeException) {
                // Android no deja arrancarlo ahora (app en segundo plano): sin servicio, se arranca al abrir la app.
                stopSelf()
                return START_NOT_STICKY
            }
        }
        when (intent?.action) {
            ACTION_TOGGLE -> toggleClock()
            // Android 14+ deja descartar la notificación del servicio: se vuelve a publicar.
            ACTION_REPOST -> clockState.value?.let(::notify)
        }
        if (!watching) {
            watching = true
            watch()
        }
        // Si el sistema mata el servicio no se reinicia solo: vuelve a arrancar al abrir la app.
        return START_NOT_STICKY
    }

    private fun watch() {
        scope.launch {
            app.training.activeClock.collect { clock ->
                clockState.value = clock
                if (clock == null) shutDown() else notify(clock)
            }
        }
        scope.launch {
            combine(app.visibility.foreground, clockState) { foreground, clock -> foreground to clock }
                .collectLatest { (foreground, clock) ->
                    // Al volver a la app se vuelve a publicar por si el usuario la había descartado.
                    if (foreground && clock != null) notify(clock)
                    syncBubble(foreground, clock)
                }
        }
    }

    private suspend fun syncBubble(foreground: Boolean, clock: ActiveClock?) {
        val bubble = bubble ?: return
        if (clock == null || !bubbleWanted(foreground, canDrawOverlays(), hasWorkout = true)) {
            bubble.hide()
            return
        }
        if (bubble.isShown) {
            bubble.update(clock)
        } else {
            // Girar el móvil para la actividad un instante: se espera para no parpadear.
            delay(SHOW_DELAY_MS)
            if (canDrawOverlays()) bubble.show(clock, prefs.bubblePosition)
        }
    }

    private fun canDrawOverlays(): Boolean = try {
        Settings.canDrawOverlays(this)
    } catch (e: RuntimeException) {
        false
    }

    private fun toggleClock() {
        scope.launch {
            try {
                app.training.toggleClockPause()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Una pausa que no se guarda no debe cerrar el servicio.
            }
        }
    }

    private fun openWorkout() {
        try {
            startActivity(openWorkoutIntent(this))
        } catch (e: RuntimeException) {
            // Android puede negar abrir pantallas desde segundo plano: la notificación sigue siendo el camino.
        }
    }

    private fun shutDown() {
        // Si empieza otro entreno antes de que llegue onDestroy, onStartCommand tiene que volver a entrar en primer plano.
        inForeground = false
        bubble?.hide()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble?.reposition()
    }

    override fun onDestroy() {
        bubble?.hide()
        scope.cancel()
        super.onDestroy()
    }

    // ── Notificación ─────────────────────────────────────────────────────────

    private fun notify(clock: ActiveClock) {
        val notification = build(notificationContent(clock, System.currentTimeMillis()))
        try {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
        } catch (e: RuntimeException) {
            // Sin permiso o con las notificaciones apagadas no se enseña; el servicio sigue.
        }
    }

    private fun enterForeground(notification: Notification) {
        // specialUse solo existe desde Android 14; antes vale la declaración del manifiesto.
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun build(content: NotificationContent): Notification {
        val open = PendingIntent.getActivity(
            this, 0, openWorkoutIntent(this), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val toggle = PendingIntent.getService(
            this, 1, Intent(this, WorkoutTimerService::class.java).setAction(ACTION_TOGGLE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val repost = PendingIntent.getService(
            this, 2, Intent(this, WorkoutTimerService::class.java).setAction(ACTION_REPOST),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_timer)
            .setContentTitle(content.title)
            .setContentText(content.text.ifEmpty { null })
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            // El cronómetro del sistema cuenta solo: no hay que actualizar la notificación cada segundo.
            .setShowWhen(content.chronometer)
            .setUsesChronometer(content.chronometer)
            .setWhen(content.baseTimeMs)
            .setContentIntent(open)
            .setDeleteIntent(repost)
            .addAction(0, content.toggleLabel, toggle)
            .addAction(0, "Abrir", open)
            .build()
    }

    private fun createChannel() {
        val channel = NotificationChannel(CHANNEL_ID, "Entreno en curso", NotificationManager.IMPORTANCE_LOW).apply {
            description = "Muestra el tiempo del entreno mientras haya uno en curso."
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_TOGGLE = "com.estudiosgym.app.action.TOGGLE_TIMER"
        const val ACTION_REPOST = "com.estudiosgym.app.action.REPOST_NOTIFICATION"
        const val EXTRA_OPEN_WORKOUT = "com.estudiosgym.app.extra.OPEN_WORKOUT"
        private const val CHANNEL_ID = "workout_timer"
        private const val NOTIFICATION_ID = 1001
        private const val SHOW_DELAY_MS = 500L

        /** Arranca el servicio. Solo Android lo permite con la app visible: si no, se ignora sin ruido. */
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(context, Intent(context, WorkoutTimerService::class.java))
            } catch (e: RuntimeException) {
                // Se reintenta la próxima vez que se abra la app.
            }
        }
    }
}

/** Abre la app en el entreno (desde la notificación o la burbuja). */
fun openWorkoutIntent(context: Context): Intent =
    Intent(context, MainActivity::class.java)
        .putExtra(WorkoutTimerService.EXTRA_OPEN_WORKOUT, true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
