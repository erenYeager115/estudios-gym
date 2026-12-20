package com.estudiosgym.app.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** «Tienes un entreno abierto, sin actividad desde hace N h»: Terminarlo, Seguir o Descartar. Nunca se cierra solo. */
@Composable
fun StaleWorkoutDialog(viewModel: StaleWorkoutViewModel, onContinue: () -> Unit) {
    val stale by viewModel.stale.collectAsStateWithLifecycle()
    var confirmingDiscard by rememberSaveable { mutableStateOf(false) }
    val error by viewModel.error.collectAsStateWithLifecycle()
    error?.let { text ->
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text("Algo ha fallado") },
            text = { Text(text) },
            confirmButton = { TextButton(onClick = viewModel::clearError) { Text("Vale") } },
        )
    }
    val session = stale ?: return

    if (confirmingDiscard) {
        AlertDialog(
            onDismissRequest = { confirmingDiscard = false },
            title = { Text("Descartar entreno") },
            text = { Text("Se perderán las series de este entreno.") },
            confirmButton = {
                TextButton(onClick = { confirmingDiscard = false; viewModel.discard() }) { Text("Descartar") }
            },
            dismissButton = { TextButton(onClick = { confirmingDiscard = false }) { Text("Cancelar") } },
        )
        return
    }
    // Sin pulsar nada el aviso sigue ahí: cerrarlo tocando fuera no decide por el usuario.
    AlertDialog(
        onDismissRequest = {},
        title = { Text("Entreno abierto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Tienes un entreno abierto, sin actividad desde hace ${idleText(session.idleMs)}: ${session.title}.")
                Text(
                    if (session.lastSetAt == null) "No tiene ninguna serie marcada: si lo terminas, no se guarda."
                    else "Si lo terminas, se guarda hasta su última serie marcada.",
                )
                Button(onClick = viewModel::finishIt, modifier = Modifier.fillMaxWidth()) { Text("Terminarlo") }
                OutlinedButton(
                    onClick = { viewModel.keepGoing(); onContinue() },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Seguir") }
                TextButton(onClick = { confirmingDiscard = true }, modifier = Modifier.fillMaxWidth()) { Text("Descartar") }
            }
        },
        confirmButton = {},
    )
}
