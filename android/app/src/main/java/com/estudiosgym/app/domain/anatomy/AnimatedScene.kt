package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Muscle
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer

/**
 * La pose que el dibujador debe mostrar: la transformación de cada segmento (ver [segmentTransforms]) y el
 * músculo protagonista, que se deforma. Es inmutable: el dibujador solo vuelve a deformar cuando le llega una
 * instancia distinta, así que para cambiar de pose hay que crear otra (no modificar las matrices).
 */
class AnimatedScene(val transforms: Map<String, Mat4>, val protagonist: Muscle)

/**
 * El músculo protagonista listo para dibujar deformado: una ranura por cada pieza suya del lado derecho o del
 * centro (`pieces`). Las posiciones y normales del reposo se leen **una sola vez** al crearlo; `update` deforma
 * (con [MuscleDeformer]) y deja el resultado en `buffer` sin asignar memoria, para subirlo tal cual a un VBO.
 *
 * Disposición de `buffer` (en floats, memoria directa en el orden nativo): por cada ranura, primero las
 * posiciones (`x, y, z` de cada vértice, en mm) y justo después las normales; las ranuras una tras otra.
 */
class DeformedMuscle(model: AnatomyModel, rig: Rig, val muscle: Muscle) {
    val pieces: List<Piece> = model.piecesOf(muscle).filter { it.side != Side.LEFT }

    private val deformer = MuscleDeformer(rig.muscleRig(muscle))
    private val sourcePositions = Array(pieces.size) { model.positions(pieces[it]) }
    private val sourceNormals = Array(pieces.size) { model.normals(pieces[it]) }
    private val outPositions = Array(pieces.size) { FloatArray(sourcePositions[it].size) }
    private val outNormals = Array(pieces.size) { FloatArray(sourcePositions[it].size) }
    private val slotByPiece = IntArray(model.pieces.size) { -1 }.also { table -> pieces.forEachIndexed { slot, p -> table[p.index] = slot } }
    private val positionOffsets = IntArray(pieces.size)

    /** Cuántos floats ocupa `buffer` (6 por vértice). */
    val floatCount: Int

    val buffer: FloatBuffer

    /** Caja de todos los vértices deformados en el último [update] (mínimo x, y, z y máximo x, y, z). No se debe modificar. */
    val bounds = FloatArray(6)

    init {
        var at = 0
        for (slot in pieces.indices) {
            positionOffsets[slot] = at
            at += 6 * pieces[slot].vertexCount
        }
        floatCount = at
        buffer = ByteBuffer.allocateDirect(maxOf(floatCount, 1) * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
    }

    /** Índice (en floats) de las posiciones de la ranura dentro de `buffer`. */
    fun positionOffset(slot: Int): Int = positionOffsets[slot]

    /** Índice (en floats) de las normales de la ranura dentro de `buffer`. */
    fun normalOffset(slot: Int): Int = positionOffsets[slot] + 3 * pieces[slot].vertexCount

    /** Ranura de la pieza con ese índice del modelo, o -1 si no es del protagonista (o no está en el lado derecho ni el centro). */
    fun slotOf(pieceIndex: Int): Int = if (pieceIndex in slotByPiece.indices) slotByPiece[pieceIndex] else -1

    /** Deforma todas las piezas con las matrices dadas y rellena `buffer` (su posición queda en 0). No asigna memoria. */
    fun update(transforms: Map<String, Mat4>) {
        for (slot in pieces.indices) {
            deformer.deform(sourcePositions[slot], sourceNormals[slot], transforms, outPositions[slot], outNormals[slot])
            buffer.position(positionOffsets[slot])
            buffer.put(outPositions[slot])
            buffer.put(outNormals[slot])
        }
        buffer.position(0)
        updateBounds()
    }

    private fun updateBounds() {
        bounds.fill(Float.POSITIVE_INFINITY, 0, 3)
        bounds.fill(Float.NEGATIVE_INFINITY, 3, 6)
        for (slot in outPositions.indices) {
            val positions = outPositions[slot]
            for (i in positions.indices) {
                val axis = i % 3
                val v = positions[i]
                if (v < bounds[axis]) bounds[axis] = v
                if (v > bounds[axis + 3]) bounds[axis + 3] = v
            }
        }
    }
}
