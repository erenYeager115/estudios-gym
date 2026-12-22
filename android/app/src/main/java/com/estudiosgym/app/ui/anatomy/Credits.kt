package com.estudiosgym.app.ui.anatomy

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** Atribución exacta que pide la licencia CC BY 4.0 del modelo del cuerpo. */
const val BODYPARTS3D_ATTRIBUTION =
    "BodyParts3D, © The Database Center for Life Science licensed under CC Attribution 4.0 International"

/** Nota de cambios que exige la misma licencia. */
const val BODYPARTS3D_MODIFIED =
    "Modificado: mallas simplificadas y suavizadas, un cuerpo base generado y dos músculos (dorsal ancho y recto abdominal) " +
        "añadidos por el autor de la app"

/** Atribución y nota de modificado, juntas (pantalla de Anatomía y Ajustes › Fuentes y licencias). */
const val BODYPARTS3D_CREDIT = BODYPARTS3D_ATTRIBUTION + "\n" + BODYPARTS3D_MODIFIED

/** El texto de créditos, pequeño y discreto. */
@Composable
fun BodyCredits(modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(
            BODYPARTS3D_CREDIT,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
