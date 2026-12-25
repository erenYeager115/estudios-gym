package com.estudiosgym.app.ui.anatomy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.anatomy.CameraView

/**
 * Un movimiento de «Qué hace» a pantalla completa: se gira, se acerca y se arrastra con los dedos (el doble toque vuelve a
 * la vista inicial), con pausa, cámara lenta y barra de tiempo. Al volver, la tarjeta conserva el ángulo, el momento y la
 * pausa, pero no el acercamiento ni el arrastre: en ella no hay gestos para deshacerlos.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MovementFullScreen(source: MovementSource, playback: PlaybackState, onBack: () -> Unit, onUnavailable: (String) -> Unit) {
    val back = {
        val camera = playback.camera
        val home = camera.homeView()
        camera.moveTo(CameraView(camera.yaw, camera.pitch, home.distance, home.target))
        onBack()
    }
    BackHandler(onBack = back)
    Scaffold(
        // No es la barra de siempre: el título es la función entera y con letra grande ocupa varias líneas.
        topBar = {
            Row(
                Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets).padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
                Text(source.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).semantics { heading() })
            }
        },
    ) { padding ->
        MotionPlayer(
            source, playback, Modifier.padding(padding).fillMaxSize().padding(start = 12.dp, end = 12.dp, bottom = 8.dp),
            embedded = false, onUnavailable = onUnavailable,
        )
    }
}
