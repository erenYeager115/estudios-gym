package com.estudiosgym.app.domain.anatomy

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject

/*
 * Lo que tiene que pasar un clip, en un solo sitio: lo usan `ClipCatalogTest` (los de la app) y `ClipAuthorTest` (también un
 * borrador). Son [Clip.check], la piel fuera del material ([skinInGear]) y sin estirarse ([edgeStretch]).
 */

private const val STRETCH_INSTANTS = 31

/** Cada animación distinta de un archivo de clips: los de la lista y, si trae la tabla, las variantes que cambian algo. */
internal fun everyAnimation(json: String, skeleton: Skeleton): List<Clip> {
    if (Json.parseToJsonElement(json) !is JsonObject) return parseClips(json, skeleton)
    val library = parseClipLibrary(json, skeleton)
    return (library.clips + library.exerciseIds.map { library.forExercise(it)!! }).distinct()
}

/** De cada pieza de piel con aristas fuera de margen: cuántas en el peor de los 31 instantes, y cuál es ese instante. */
private class Stretched(val edges: Int, val at: Float, val what: String)

private fun stretched(model: AnatomyModel, clip: Clip): Map<String, Stretched> {
    val gear = clip.scene()
    val worst = LinkedHashMap<String, Stretched>()
    for (i in 0 until STRETCH_INSTANTS) {
        val t = clip.durationS * i / (STRETCH_INSTANTS - 1)
        for (what in edgeStretch(model, clip.poseAt(t, model.skeleton, gear)).violations) {
            val piece = what.substringBefore(':')
            val edges = what.substringAfter(": ").substringBefore(' ').toInt()
            if (edges > (worst[piece]?.edges ?: 0)) worst[piece] = Stretched(edges, t, what)
        }
    }
    return worst
}

/** `found` (pieza → aristas fuera) contra lo que se le admite: falla lo que pasa y el permiso que ya no hace falta. */
internal fun stretchProblems(found: Map<String, Int>, allowed: Map<String, Int>, detail: (String) -> String = { "" }): List<String> =
    found.filter { (piece, edges) -> edges > (allowed[piece] ?: 0) }
        .map { (piece, edges) -> "piel estirada: $piece: $edges aristas (se admiten ${allowed[piece] ?: 0})${detail(piece)}" } +
        allowed.keys.filter { it !in found }.map { "sobra el permiso de $it: ya no se estira ninguna arista" }

/** Todo lo que falla en un clip; vacía = bien. `allowed` son las aristas que se le admiten fuera de margen, por pieza. */
internal fun clipProblems(model: AnatomyModel, clip: Clip, allowed: Map<String, Int> = emptyMap()): List<String> {
    val stretch = stretched(model, clip)
    return clip.check(model.skeleton) +
        skinInGear(model, clip).filterNot { it.ok }.map { "piel en el material: $it" } +
        stretchProblems(stretch.mapValues { it.value.edges }, allowed) { piece ->
            stretch.getValue(piece).let { " en t=%.2f (${it.what})".format(it.at) }
        }
}
