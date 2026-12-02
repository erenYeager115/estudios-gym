package com.estudiosgym.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.estudiosgym.app.ui.AppNav
import com.estudiosgym.app.ui.theme.EstudiosTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val repository get() = (application as App).repository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Una apertura nueva es una visita nueva; una pantalla restaurada sigue la misma.
        lifecycleScope.launch {
            if (savedInstanceState == null) repository.startVisit() else repository.restoreVisit()
        }
        enableEdgeToEdge()
        setContent {
            EstudiosTheme { AppNav() }
        }
    }

    override fun onStop() {
        super.onStop()
        // En el ámbito de la app: tiene que terminar aunque la actividad se destruya.
        (application as App).scope.launch { repository.rememberSeen() }
    }
}
