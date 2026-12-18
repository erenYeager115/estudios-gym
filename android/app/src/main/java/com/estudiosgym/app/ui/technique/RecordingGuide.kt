package com.estudiosgym.app.ui.technique

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * Esquema de cómo colocar el móvil: la persona de perfil y el móvil
 * a la altura de la cadera, a unos 2-4 m, apuntando a todo el cuerpo.
 */
@Composable
fun RecordingGuide(modifier: Modifier = Modifier) {
    val body = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val soft = MaterialTheme.colorScheme.outline
    Box(
        modifier
            .fillMaxWidth()
            .height(150.dp)
            .semantics { contentDescription = "Esquema: el móvil de lado, a la altura de la cadera, con todo el cuerpo en el encuadre" },
    ) {
        Canvas(Modifier.fillMaxWidth().height(150.dp)) {
            val w = size.width
            val h = size.height
            val stroke = 3.dp.toPx()
            val floor = h - 14.dp.toPx()
            drawLine(soft, Offset(0f, floor), Offset(w, floor), stroke)

            // Persona de perfil, mirando a la derecha (a la derecha del dibujo).
            val px = w * 0.72f
            val head = Offset(px, floor - 112.dp.toPx())
            val neck = Offset(px, floor - 98.dp.toPx())
            val hip = Offset(px - 4.dp.toPx(), floor - 54.dp.toPx())
            val knee = Offset(px + 6.dp.toPx(), floor - 28.dp.toPx())
            val foot = Offset(px + 2.dp.toPx(), floor)
            drawCircle(body, 9.dp.toPx(), head, style = Stroke(stroke))
            drawLine(body, neck, hip, stroke, StrokeCap.Round)
            drawLine(body, hip, knee, stroke, StrokeCap.Round)
            drawLine(body, knee, foot, stroke, StrokeCap.Round)
            drawLine(body, foot, Offset(foot.x + 14.dp.toPx(), foot.y), stroke, StrokeCap.Round)
            drawLine(body, Offset(px, floor - 90.dp.toPx()), Offset(px + 18.dp.toPx(), floor - 74.dp.toPx()), stroke, StrokeCap.Round)

            // Móvil en trípode, a la altura de la cadera.
            val phoneX = w * 0.12f
            val phoneTop = hip.y - 18.dp.toPx()
            drawRoundRect(
                accent, Offset(phoneX, phoneTop), Size(14.dp.toPx(), 26.dp.toPx()),
                CornerRadius(3.dp.toPx()), style = Stroke(stroke),
            )
            drawLine(soft, Offset(phoneX + 7.dp.toPx(), phoneTop + 26.dp.toPx()), Offset(phoneX + 7.dp.toPx(), floor), stroke)

            // Línea de visión hacia el cuerpo y distancia.
            val dash = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            drawLine(accent, Offset(phoneX + 18.dp.toPx(), hip.y), Offset(px - 22.dp.toPx(), hip.y), 2.dp.toPx(), pathEffect = dash)
            val dy = floor + 8.dp.toPx()
            drawLine(soft, Offset(phoneX + 7.dp.toPx(), dy), Offset(px, dy), 2.dp.toPx())
            drawLine(soft, Offset(phoneX + 7.dp.toPx(), dy - 4.dp.toPx()), Offset(phoneX + 7.dp.toPx(), dy + 4.dp.toPx()), 2.dp.toPx())
            drawLine(soft, Offset(px, dy - 4.dp.toPx()), Offset(px, dy + 4.dp.toPx()), 2.dp.toPx())
        }
    }
}
