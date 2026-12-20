package com.estudiosgym.app.ui.workout

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.training.MAX_NOTE_LENGTH

/**
 * Una nota de texto con su botón: enseña la nota si la hay (con sus saltos de línea) y abre el editor.
 * [what] dice a qué pertenece («del entreno», «del ejercicio»). Guardar con el texto vacío quita la nota.
 */
@Composable
fun NoteSection(what: String, note: String?, onSave: (String) -> Unit, modifier: Modifier = Modifier) {
    var editing by rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        note?.let { Text("Nota $what: $it", style = MaterialTheme.typography.bodyMedium) }
        TextButton(onClick = { editing = true }) { Text(if (note == null) "Añadir nota $what" else "Editar nota $what") }
    }
    if (editing) NoteDialog(what, note.orEmpty(), onSave = { editing = false; onSave(it) }, onDismiss = { editing = false })
}

/** Texto libre, varias líneas, hasta [MAX_NOTE_LENGTH] caracteres. */
@Composable
private fun NoteDialog(what: String, initial: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nota $what") },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it.take(MAX_NOTE_LENGTH) },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 8,
                supportingText = { Text("${text.length} / $MAX_NOTE_LENGTH") },
            )
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
