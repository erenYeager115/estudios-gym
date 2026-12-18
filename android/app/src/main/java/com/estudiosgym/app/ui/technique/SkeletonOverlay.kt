package com.estudiosgym.app.ui.technique

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.domain.technique.Point
import com.estudiosgym.app.domain.technique.Side

/** Un segmento del esqueleto entre dos puntos de MediaPipe, con el lado al que pertenece (`null` = centro). */
private class Bone(val a: Int, val b: Int, val side: Side?)

private val BONES = listOf(
    Bone(11, 12, null), Bone(23, 24, null),
    Bone(11, 13, Side.LEFT), Bone(13, 15, Side.LEFT), Bone(11, 23, Side.LEFT),
    Bone(23, 25, Side.LEFT), Bone(25, 27, Side.LEFT),
    Bone(27, 29, Side.LEFT), Bone(29, 31, Side.LEFT), Bone(27, 31, Side.LEFT),
    Bone(12, 14, Side.RIGHT), Bone(14, 16, Side.RIGHT), Bone(12, 24, Side.RIGHT),
    Bone(24, 26, Side.RIGHT), Bone(26, 28, Side.RIGHT),
    Bone(28, 30, Side.RIGHT), Bone(30, 32, Side.RIGHT), Bone(28, 32, Side.RIGHT),
)

/** Visibilidad mínima para dibujar un punto; por debajo de la fiable se dibuja más tenue. */
private const val DRAW_VISIBILITY = 0.3f

/**
 * Rectángulo que ocupa el vídeo dentro de un área de [width]×[height] píxeles cuando se ajusta sin
 * recortar y centrado (letterboxing), para un vídeo de [videoAspect] (ancho/alto de la imagen ya girada).
 */
fun fittedVideoRect(width: Float, height: Float, videoAspect: Float): Rect {
    if (width <= 0f || height <= 0f || videoAspect <= 0f) return Rect(0f, 0f, width, height)
    val boxAspect = width / height
    return if (boxAspect > videoAspect) {
        val w = height * videoAspect
        Rect((width - w) / 2f, 0f, (width + w) / 2f, height)
    } else {
        val h = width / videoAspect
        Rect(0f, (height - h) / 2f, width, (height + h) / 2f)
    }
}

/**
 * Dibuja encima del vídeo los segmentos del cuerpo: el lado elegido en trazo sólido, el otro y el
 * centro con menos opacidad. [points] son los 33 puntos del fotograma (normalizados a la imagen ya
 * girada) o `null` si en ese fotograma no se vio a la persona.
 */
@Composable
fun SkeletonOverlay(points: Array<Point>?, side: Side, videoAspect: Float, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxSize()) {
        if (points == null) return@Canvas
        val rect = fittedVideoRect(size.width, size.height, videoAspect)
        for (bone in BONES) drawBone(points, bone, side, rect)
    }
}

private fun DrawScope.drawBone(points: Array<Point>, bone: Bone, chosen: Side, rect: Rect) {
    val p = points[bone.a]
    val q = points[bone.b]
    val weakest = minOf(p.visibility, q.visibility)
    if (weakest < DRAW_VISIBILITY) return
    val base = when (bone.side) {
        chosen -> 1f
        null -> 0.6f
        else -> 0.35f
    }
    // Los puntos poco fiables se dibujan aún más tenues.
    val alpha = if (weakest >= 0.6f) base else base * 0.5f
    val color = if (bone.side == chosen) Color(0xFF00E5A0) else Color(0xFFFFD54F)
    val a = Offset(rect.left + p.x * rect.width, rect.top + p.y * rect.height)
    val b = Offset(rect.left + q.x * rect.width, rect.top + q.y * rect.height)
    // El grosor sigue al tamaño del vídeo en pantalla, para que no tape el cuerpo si se ve pequeño.
    val stroke = (rect.height * 0.008f).coerceIn(1.5.dp.toPx(), 4.dp.toPx())
    drawLine(color.copy(alpha = alpha), a, b, strokeWidth = stroke, cap = StrokeCap.Round)
    drawCircle(color.copy(alpha = alpha), radius = stroke * 1.15f, center = a)
    drawCircle(color.copy(alpha = alpha), radius = stroke * 1.15f, center = b)
}
