package com.estudiosgym.app.ui.library

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.training.RATING_STARS
import com.estudiosgym.app.domain.training.tappedRating

private fun icon(filled: Boolean) = if (filled) Icons.Filled.Star else Icons.Filled.StarBorder

/** Las cinco estrellas para poner la nota; [onRate] recibe null al tocar la que ya estaba. */
@Composable
fun StarRating(stars: Int?, onRate: (Int?) -> Unit) {
    Row {
        // Sin papel de botón de opción a propósito: a los servicios de accesibilidad Compose no les deja tocar el ya
        // marcado (con el dedo sí se puede), y tocarlo quita la nota.
        RATING_STARS.forEach { n ->
            IconButton(
                onClick = { onRate(tappedRating(stars, n)) },
                modifier = Modifier.semantics {
                    contentDescription = "$n de 5 estrellas"
                    selected = n == stars
                },
            ) {
                Icon(icon(n <= (stars ?: 0)), contentDescription = null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** La nota puesta, en pequeño y sin poder tocarla (para las listas). */
@Composable
fun SmallStars(stars: Int) {
    Row(Modifier.clearAndSetSemantics { contentDescription = "Mi nota: $stars de 5 estrellas" }) {
        RATING_STARS.forEach {
            Icon(icon(it <= stars), contentDescription = null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
        }
    }
}
