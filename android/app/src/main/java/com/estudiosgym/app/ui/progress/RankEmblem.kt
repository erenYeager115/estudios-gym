package com.estudiosgym.app.ui.progress

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.estudiosgym.app.domain.progress.Tier

private val UNRANKED = Color(0xFF8A8F8D)

/** Tonos medios: se distinguen tanto sobre fondo claro como oscuro. También los usa el mapa del cuerpo. */
internal fun Tier.color(): Color = when (this) {
    Tier.IRON -> Color(0xFF6E6A66)
    Tier.BRONZE -> Color(0xFFA5673F)
    Tier.SILVER -> Color(0xFF8D9AA8)
    Tier.GOLD -> Color(0xFFC9971C)
    Tier.PLATINUM -> Color(0xFF2F9E9A)
    Tier.EMERALD -> Color(0xFF2E9455)
    Tier.DIAMOND -> Color(0xFF4A7FD6)
    Tier.MASTER -> Color(0xFF8B55C9)
    Tier.GRANDMASTER -> Color(0xFFC0393F)
    Tier.ELITE -> Color(0xFFD9701E)
}

/**
 * Escudo propio: el color dice el tramo, las barras de abajo cuánto de alto está dentro de su
 * grupo y la corona marca los tres de arriba. Sin tramo, gris y con una raya.
 */
@Composable
fun RankEmblem(tier: Tier?, modifier: Modifier) {
    val description = tier?.let { "Emblema ${it.label}" } ?: "Emblema sin clasificar"
    Canvas(modifier.semantics { contentDescription = description }) {
        val base = tier?.color() ?: UNRANKED
        val shield = shield(inset = 0f)
        drawPath(shield, Brush.verticalGradient(listOf(lerp(base, Color.White, 0.35f), lerp(base, Color.Black, 0.3f))))
        drawPath(shield, lerp(base, Color.Black, 0.45f), style = Stroke(size.minDimension * 0.035f))
        drawPath(shield(inset = 0.09f), Color.White.copy(alpha = 0.55f), style = Stroke(size.minDimension * 0.02f))
        if (tier == null) {
            drawLine(
                Color.White,
                at(0.36f, 0.5f),
                at(0.64f, 0.5f),
                strokeWidth = size.minDimension * 0.07f,
                cap = StrokeCap.Round,
            )
        } else {
            if (tier >= Tier.MASTER) crown()
            gem(base)
            chevrons(count = if (tier == Tier.ELITE) 3 else tier.ordinal % 3 + 1)
        }
    }
}

/** Un punto en fracciones del lado, centrado en el hueco disponible. */
private fun DrawScope.at(x: Float, y: Float): Offset {
    val side = size.minDimension
    return Offset((size.width - side) / 2 + x * side, (size.height - side) / 2 + y * side)
}

private fun DrawScope.polygon(vararg points: Pair<Float, Float>): Path = Path().apply {
    points.forEachIndexed { i, (x, y) ->
        val p = at(x, y)
        if (i == 0) moveTo(p.x, p.y) else lineTo(p.x, p.y)
    }
    close()
}

private fun DrawScope.shield(inset: Float): Path = polygon(
    0.5f to 0.04f + inset,
    0.9f - inset to 0.18f + inset * 0.5f,
    0.86f - inset to 0.6f,
    0.5f to 0.97f - inset,
    0.14f + inset to 0.6f,
    0.1f + inset to 0.18f + inset * 0.5f,
)

private fun DrawScope.gem(base: Color) {
    drawPath(polygon(0.5f to 0.28f, 0.68f to 0.46f, 0.5f to 0.64f, 0.32f to 0.46f), Color.White)
    drawPath(polygon(0.5f to 0.28f, 0.68f to 0.46f, 0.5f to 0.46f), lerp(base, Color.White, 0.55f))
    drawPath(polygon(0.5f to 0.46f, 0.5f to 0.64f, 0.32f to 0.46f), lerp(base, Color.White, 0.75f))
}

private fun DrawScope.crown() {
    drawPath(
        polygon(0.37f to 0.24f, 0.37f to 0.13f, 0.44f to 0.18f, 0.5f to 0.1f, 0.56f to 0.18f, 0.63f to 0.13f, 0.63f to 0.24f),
        Color.White,
    )
}

private fun DrawScope.chevrons(count: Int) {
    repeat(count) { i ->
        val y = 0.69f + i * 0.07f
        // Se estrechan hacia abajo para no salirse de la punta del escudo.
        val half = 0.17f - i * 0.045f
        drawLine(Color.White, at(0.5f - half, y), at(0.5f, y + 0.05f), size.minDimension * 0.03f, StrokeCap.Round)
        drawLine(Color.White, at(0.5f, y + 0.05f), at(0.5f + half, y), size.minDimension * 0.03f, StrokeCap.Round)
    }
}
