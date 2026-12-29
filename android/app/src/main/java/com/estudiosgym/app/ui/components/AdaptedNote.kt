package com.estudiosgym.app.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.adaptedLabel
import com.estudiosgym.app.domain.training.adaptedTip

/** Etiqueta «Adaptado: …» y la frase de cómo hacerlo. No dibuja nada si el ejercicio no va adaptado. */
@Composable
fun AdaptedNote(exercise: Exercise?, zones: Set<PainZone>, modifier: Modifier = Modifier) {
    if (zones.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
            Text(
                adaptedLabel(zones),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        val tip = adaptedTip(exercise, zones)
        if (tip.isNotEmpty()) Text(tip, style = MaterialTheme.typography.bodySmall)
    }
}
