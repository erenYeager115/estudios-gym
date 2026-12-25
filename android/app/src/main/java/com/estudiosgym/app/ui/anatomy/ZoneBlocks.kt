package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.background
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.anatomy.ZoneGroup
import com.estudiosgym.app.domain.anatomy.ZoneKind

/**
 * Bloque de origen o de inserción: título con el color de sus zonas en el 3D, qué quiere decir la palabra
 * y una fila por zona (hueso y parte del hueso), agrupadas por porción del músculo. Las filas solo se
 * pueden tocar si hay `onZone`, que recibe el índice de la zona en la lista del músculo; `selected` es el
 * de la que se destaca, que se trae a la vista al elegirla y cada vez que cambia `reveals`.
 */
@Composable
fun ZoneBlock(kind: ZoneKind, groups: List<ZoneGroup>, selected: Int?, onZone: ((Int) -> Unit)?, reveals: Int = 0) {
    val (title, hint) = when (kind) {
        ZoneKind.ORIGIN -> "Origen" to "El extremo que suele quedarse quieto"
        ZoneKind.INSERTION -> "Inserción" to "El extremo que suele moverse"
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 12.dp)) {
            Column(Modifier.padding(horizontal = 12.dp).semantics(mergeDescendants = true) { heading() }) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Dot(ZoneColors.of(kind).toColor())
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            for (group in groups) {
                group.headEs?.let { head ->
                    Text(
                        head,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, top = 8.dp).semantics { heading() },
                    )
                }
                for ((index, zone) in group.zones) key(index) {
                    val chosen = index == selected
                    val touch = if (onZone == null) {
                        Modifier
                    } else {
                        Modifier.selectable(selected = chosen, role = Role.Button, onClick = { onZone(index) })
                    }
                    val highlight = if (chosen) Modifier.background(MaterialTheme.colorScheme.secondaryContainer) else Modifier
                    // La elegida tocando el 3D puede estar fuera de la vista: se desplaza hasta ella.
                    val reveal = remember { BringIntoViewRequester() }
                    if (chosen) LaunchedEffect(reveals) { reveal.bringIntoView() }
                    // El lector de pantalla lee hueso y parte de una vez.
                    Column(
                        Modifier.fillMaxWidth().bringIntoViewRequester(reveal).then(highlight).then(touch).semantics(mergeDescendants = true) {}
                            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.Center,
                    ) {
                        val on = if (chosen) MaterialTheme.colorScheme.onSecondaryContainer else Color.Unspecified
                        Text(zone.boneEs, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = on)
                        Text(zone.partEs, style = MaterialTheme.typography.bodyMedium, color = on)
                    }
                }
            }
        }
    }
}
