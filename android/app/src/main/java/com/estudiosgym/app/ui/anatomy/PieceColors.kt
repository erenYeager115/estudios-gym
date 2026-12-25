package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.EquipmentKind
import com.estudiosgym.app.domain.anatomy.MAX_PAINTED_ZONES
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.ZoneKind

/**
 * Colores de las piezas (RGB de 0 a 1), iguales con tema claro u oscuro (§4.1.1 del diseño). Músculo coral cálido en la
 * capa superficial y algo más apagado en las de debajo; hueso marfil claro; el cuerpo base, un tono de músculo oscurecido.
 */
internal object PieceColors {
    private val BONE = rgb(0xF4EFE4)
    private val MUSCLE = rgb(0xE2786A)
    private val DEEP_MUSCLE = rgb(0xC99088)
    private val BASE_BODY = rgb(0x9A5249)
    private val SKIN = rgb(0xF3712B)
    val SELECTED = floatArrayOf(1.00f, 0.60f, 0.00f)
    val SYNERGIST = floatArrayOf(0.26f, 0.52f, 0.96f)
    val ANTAGONIST = floatArrayOf(0.62f, 0.36f, 0.84f)

    /** El hueso tal como sale en la ficha de un músculo (apagado). No se debe modificar. */
    val SHEET_BONE: FloatArray get() = dimmed(BONE)

    /** Color de la pieza sin estilo: depende del tipo y, en los músculos, de la capa. */
    fun base(piece: Piece): FloatArray = when (piece.kind) {
        PieceKind.BONE -> BONE
        PieceKind.BASE -> BASE_BODY
        PieceKind.SKIN -> SKIN
        PieceKind.MUSCLE -> if (piece.layer == 0) MUSCLE else DEEP_MUSCLE
    }.copyOf()

    /** Color final según el estilo. `HIDDEN` no llega a pedirse: no se dibuja. */
    fun styled(piece: Piece, style: PieceStyle, base: FloatArray): FloatArray = when (style) {
        PieceStyle.NORMAL, PieceStyle.HIDDEN -> base
        PieceStyle.SELECTED -> SELECTED
        PieceStyle.SYNERGIST -> SYNERGIST
        PieceStyle.ANTAGONIST -> ANTAGONIST
        // Desaturado y algo más claro: se distingue de lo vivo sin hacerse transparente.
        PieceStyle.DIMMED -> dimmed(base)
        // El tono suave de los músculos secundarios: entre apagado y resaltado.
        PieceStyle.SECONDARY -> mix(dimmed(base), SELECTED, 0.5f)
    }

    private fun dimmed(base: FloatArray) = mix(mix(base, gray(base), 0.85f), floatArrayOf(0.75f, 0.75f, 0.75f), 0.35f)

    private val EQUIPMENT = rgb(0x8A8D91)
    private val FLOOR = rgb(0xD0D2D4)

    /** Gris neutro para el material; el suelo, más claro, para que no pese más que lo que hay encima. No se debe modificar. */
    fun equipment(kind: EquipmentKind): FloatArray = if (kind == EquipmentKind.FLOOR) FLOOR else EQUIPMENT

    private fun rgb(hex: Int) = floatArrayOf(((hex shr 16) and 0xFF) / 255f, ((hex shr 8) and 0xFF) / 255f, (hex and 0xFF) / 255f)

    private fun gray(c: FloatArray): FloatArray {
        val l = 0.299f * c[0] + 0.587f * c[1] + 0.114f * c[2]
        return floatArrayOf(l, l, l)
    }

    private fun mix(a: FloatArray, b: FloatArray, t: Float) = FloatArray(3) { a[it] + (b[it] - a[it]) * t }
}

/** Colores fijos de las zonas de unión sobre el hueso (los mismos en el dibujo y en la leyenda). */
internal object ZoneColors {
    val ORIGIN = floatArrayOf(0.10f, 0.72f, 0.28f)
    val INSERTION = floatArrayOf(0.96f, 0.36f, 0.04f)

    /** No se debe modificar el arreglo devuelto. */
    fun of(kind: ZoneKind): FloatArray = if (kind == ZoneKind.ORIGIN) ORIGIN else INSERTION
}

/** Cuánto se acercan al color del hueso las zonas que no son la destacada. */
private const val FADED_ZONE = 0.65f

/**
 * Lo que sube a la GPU para teñir las zonas: en qué orden (`zones`), el centro y el radio de cada una (`centers`, de cuatro
 * en cuatro) y su color (`colors`, de tres en tres). Solo las primeras [MAX_PAINTED_ZONES].
 */
internal class ZoneTints(val zones: List<MuscleZone>, val centers: FloatArray, val colors: FloatArray)

/**
 * Los colores de las zonas: con `highlighted` (índice en `zones`) esa conserva su color y va la última, para que ninguna
 * que la solape la tape, y las demás se apagan hacia el hueso. Con `null` o un índice que no existe, todas como siempre.
 */
internal fun zoneTints(zones: List<MuscleZone>, highlighted: Int?): ZoneTints {
    val painted = zones.take(MAX_PAINTED_ZONES)
    val chosen = highlighted?.let { painted.getOrNull(it) }
    val ordered = if (chosen == null) painted else painted.filterIndexed { i, _ -> i != highlighted } + chosen
    val centers = FloatArray(MAX_PAINTED_ZONES * 4)
    val colors = FloatArray(MAX_PAINTED_ZONES * 3)
    val bone = PieceColors.SHEET_BONE
    for ((i, zone) in ordered.withIndex()) {
        centers[i * 4] = zone.center.x
        centers[i * 4 + 1] = zone.center.y
        centers[i * 4 + 2] = zone.center.z
        centers[i * 4 + 3] = zone.radius
        val color = ZoneColors.of(zone.kind)
        val faded = if (chosen != null && i != ordered.lastIndex) FADED_ZONE else 0f
        for (k in 0..2) colors[i * 3 + k] = color[k] + (bone[k] - color[k]) * faded
    }
    return ZoneTints(ordered, centers, colors)
}

/**
 * Color final de cada pieza y estilo, calculado una sola vez y guardado: `color` devuelve siempre la
 * misma instancia, así que el bucle de dibujo no asigna memoria (se llama por pieza y por cuadro).
 * Solo se usa desde el hilo de OpenGL.
 */
internal class PieceColorCache(private val pieces: List<Piece>) {
    private val base = Array(pieces.size) { PieceColors.base(pieces[it]) }
    private val styled = Array(PieceStyle.entries.size) { arrayOfNulls<FloatArray>(pieces.size) }

    /** No se debe modificar el arreglo devuelto: es compartido. */
    fun color(piece: Piece, style: PieceStyle): FloatArray {
        val slot = styled[style.ordinal]
        return slot[piece.index] ?: PieceColors.styled(piece, style, base[piece.index]).also { slot[piece.index] = it }
    }
}
