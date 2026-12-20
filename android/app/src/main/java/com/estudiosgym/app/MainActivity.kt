package com.estudiosgym.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.estudiosgym.app.service.TimerPrefs
import com.estudiosgym.app.service.WorkoutTimerService
import com.estudiosgym.app.ui.AppNav
import com.estudiosgym.app.ui.theme.EstudiosTheme
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repository get() = (application as App).repository
    private val timerPrefs by lazy { TimerPrefs(this) }

    /** «Volver al entreno» desde la notificación o la burbuja: la navegación lo recoge y abre el entreno. */
    private val openWorkout = Channel<Unit>(Channel.CONFLATED)

    /** Al empezar un entreno, una sola vez en la vida de la app: ofrecer la burbuja sobre otras apps. */
    private val overlayOffers = Channel<Unit>(Channel.CONFLATED)

    private val askNotifications =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            // Concedido o no, el servicio arranca: sin permiso solo se oculta la notificación.
            timerStarted()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Una apertura nueva es una visita nueva; una pantalla restaurada sigue la misma.
        lifecycleScope.launch {
            if (savedInstanceState == null) repository.startVisit() else repository.restoreVisit()
        }
        if (savedInstanceState == null) handleIntent(intent)
        watchWorkout()
        enableEdgeToEdge()
        val openRequests = openWorkout.receiveAsFlow()
        val offers = overlayOffers.receiveAsFlow()
        setContent {
            EstudiosTheme { AppNav(openRequests, offers) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getBooleanExtra(WorkoutTimerService.EXTRA_OPEN_WORKOUT, false) == true) {
            intent.removeExtra(WorkoutTimerService.EXTRA_OPEN_WORKOUT)
            openWorkout.trySend(Unit)
        }
    }

    /**
     * Mientras la app se ve y hay un entreno en curso, el servicio del cronómetro tiene que estar en marcha:
     * al abrir la app con un entreno (también tras reiniciar el móvil) se arranca, y al empezar uno nuevo se
     * pide antes el permiso de notificaciones (Android 13+).
     */
    private fun watchWorkout() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                var previous: Boolean? = null
                (application as App).training.activeClock.map { it != null }.distinctUntilChanged().collect { active ->
                    val justStarted = previous == false && active
                    previous = active
                    if (active) {
                        if (justStarted) askNotificationsThenStart() else WorkoutTimerService.start(this@MainActivity)
                    }
                }
            }
        }
    }

    private fun askNotificationsThenStart() {
        val needsAsking = Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !timerPrefs.notificationsAsked
        if (needsAsking) {
            // Se pregunta una sola vez; si se niega, se puede cambiar en Ajustes › Cronómetro sobre otras apps.
            timerPrefs.notificationsAsked = true
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            timerStarted()
        }
    }

    private fun timerStarted() {
        WorkoutTimerService.start(this)
        if (!Settings.canDrawOverlays(this) && !timerPrefs.overlayOffered) {
            timerPrefs.overlayOffered = true
            overlayOffers.trySend(Unit)
        }
    }

    override fun onStop() {
        super.onStop()
        // En el ámbito de la app: tiene que terminar aunque la actividad se destruya.
        (application as App).scope.launch { repository.rememberSeen() }
    }
}
