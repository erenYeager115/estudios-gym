package com.estudiosgym.app.ui.progress

import android.graphics.Region
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toSize
import com.estudiosgym.app.data.progress.BodyPart
import com.estudiosgym.app.domain.training.MuscleGroup
import kotlin.math.ceil
import kotlin.math.floor

/** Cabeza, manos, rodillas…: forman la silueta y no dicen nada. */
@Composable
private fun silhouetteColor(): Color = if (isSystemInDarkTheme()) Color(0xFF2E3432) else Color(0xFFDDE2E0)

private class Shape(val group: MuscleGroup?, val path: Path, val region: Region)

private class Drawing(val shapes: List<Shape>, val bounds: Rect) {

    /** Cuánto se agranda y cuánto se mueve el dibujo para caber centrado y sin deformarse. */
    fun fit(size: Size): Pair<Float, Offset> {
        if (bounds.isEmpty) return 1f to Offset.Zero
        val scale = minOf(size.width / bounds.width, size.height / bounds.height)
        return scale to Offset(
            (size.width - bounds.width * scale) / 2 - bounds.left * scale,
            (size.height - bounds.height * scale) / 2 - bounds.top * scale,
        )
    }

    /** El grupo de lo que está encima en ese punto (en coordenadas del dibujo). */
    fun groupAt(x: Float, y: Float): MuscleGroup? =
        shapes.lastOrNull { it.region.contains(x.toInt(), y.toInt()) }?.group
}

private fun drawing(parts: List<BodyPart>): Drawing {
    val paths = parts.flatMap { part -> part.paths.map { part.group to PathParser().parsePathString(it).toPath() } }
    val boxes = paths.map { (_, path) -> path.getBounds() }
    val bounds = if (boxes.isEmpty()) {
        Rect.Zero
    } else {
        Rect(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
    }
    val clip = Region(
        floor(bounds.left).toInt(), floor(bounds.top).toInt(), ceil(bounds.right).toInt(), ceil(bounds.bottom).toInt(),
    )
    val shapes = paths.map { (group, path) ->
        Shape(group, path, Region().apply { setPath(path.asAndroidPath(), clip) })
    }
    return Drawing(shapes, bounds)
}

/** Una vista del cuerpo: cada músculo del color que diga [colorOf] y tocable. */
@Composable
fun BodyMap(parts: List<BodyPart>, colorOf: (MuscleGroup) -> Color, onTap: (MuscleGroup) -> Unit, modifier: Modifier) {
    val drawing = remember(parts) { drawing(parts) }
    val currentOnTap by rememberUpdatedState(onTap)
    val silhouette = silhouetteColor()
    val gap = MaterialTheme.colorScheme.surface

    Canvas(
        modifier.pointerInput(drawing) {
            detectTapGestures { tap ->
                val (scale, offset) = drawing.fit(size.toSize())
                val point = (tap - offset) / scale
                drawing.groupAt(point.x, point.y)?.let(currentOnTap)
            }
        },
    ) {
        val (scale, offset) = drawing.fit(size)
        withTransform({
            translate(offset.x, offset.y)
            scale(scale, scale, pivot = Offset.Zero)
        }) {
            // El borde del color del fondo separa las piezas vecinas del mismo tono.
            val border = Stroke(0.75.dp.toPx() / scale)
            drawing.shapes.forEach { shape ->
                drawPath(shape.path, shape.group?.let(colorOf) ?: silhouette)
                drawPath(shape.path, gap, style = border)
            }
        }
    }
}
