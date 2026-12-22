package com.estudiosgym.app.domain.anatomy

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * No es una prueba: saca a disco las posturas para la hoja de contactos (`tools/anatomia/clips/hoja.py`), con las mismas
 * cuentas que la app. Solo hace algo si ese programa ha dejado `build/clip-sheets/request.txt` (ids de clip o de ejercicio,
 * uno por línea; vacío = todos).
 */
class ClipSheetExport {
    @Test fun export() {
        val dir = File("build/clip-sheets")
        val request = File(dir, "request.txt")
        assumeTrue(request.isFile)
        val model = MeasuredSkeleton.model
        val library = parseClipLibrary(File("src/main/assets/exercise_clips.json").readText(), model.skeleton)
        val wanted = request.readLines().map { it.trim() }.filter { it.isNotEmpty() }
        // Sin nombres: cada animación distinta, los clips y las variantes que cambian algo.
        val clips = if (wanted.isEmpty()) {
            (library.clips + library.exerciseIds.map { library.forExercise(it)!! }).distinct()
        } else {
            wanted.map { id -> library.forExercise(id) ?: library.clips.firstOrNull { it.id == id } ?: error("no hay ningún clip ni ejercicio «$id»") }
        }
        val data = File(dir, "data").apply { deleteRecursively(); mkdirs() }
        writeBody(model, data)
        for (clip in clips) writeClip(model, clip, data)
        File(data, "clips.txt").writeText(clips.joinToString("\n") { it.id })
    }

    /** Lo que no cambia: los triángulos de todo el cuerpo (índices a la lista de vértices) y de qué es cada uno. */
    private fun writeBody(model: AnatomyModel, data: File) {
        var first = 0
        val triangles = ArrayList<Int>()
        val kinds = ArrayList<Byte>()
        for (piece in model.pieces) {
            val local = model.indices(piece)
            for (i in local) triangles += first + i
            repeat(local.size / 3) { kinds += piece.kind.ordinal.toByte() }
            first += piece.vertexCount
        }
        val bytes = buffer(4 * triangles.size)
        for (i in triangles) bytes.putInt(i)
        File(data, "body.idx").writeBytes(bytes.array())
        File(data, "body.kind").writeBytes(kinds.toByteArray())
    }

    /** Tres instantes del esfuerzo: el cuerpo ya deformado y los triángulos del material en el mundo (mm). */
    private fun writeClip(model: AnatomyModel, clip: Clip, data: File) {
        val times = if (clip.pingpong) listOf(0f, clip.durationS / 2, clip.durationS) else listOf(0f, clip.durationS / 3, 2 * clip.durationS / 3)
        val gear = clip.scene()
        val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)
        times.forEachIndexed { k, t ->
            model.skeleton.solveInto(clip.poseAt(t, model.skeleton, gear), bones)
            val body = model.pieces.map { skinAll(model.positions(it), model.segmentIndices(it), model.segmentWeights(it), bones) }
            write(File(data, "${clip.id}.$k.body"), body)
            // El suelo ya lo pinta el programa como una línea; uno girado o levantado (una pared) sí se dibuja.
            val pieces = gear.pieces.filterNot { it.isGround() }.flatMap { it.parts }
            write(File(data, "${clip.id}.$k.gear"), pieces.map(::triangles))
        }
    }

    private fun EquipmentPiece.isGround() = kind == EquipmentKind.FLOOR && dto.position[2] == 0f && dto.rotationDeg.all { it == 0f }

    private fun triangles(part: EquipmentPart): FloatArray {
        val m = part.transform
        val mesh = part.mesh
        val out = FloatArray(3 * mesh.indices.size)
        mesh.indices.forEachIndexed { i, index ->
            val v = 3 * (index.toInt() and 0xFFFF)
            val x = mesh.positions[v]; val y = mesh.positions[v + 1]; val z = mesh.positions[v + 2]
            for (c in 0..2) out[3 * i + c] = m[c] * x + m[4 + c] * y + m[8 + c] * z + m[12 + c]
        }
        return out
    }

    private fun buffer(size: Int) = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)

    private fun write(file: File, parts: List<FloatArray>) {
        val bytes = buffer(4 * parts.sumOf { it.size })
        for (part in parts) for (x in part) bytes.putFloat(x)
        file.writeBytes(bytes.array())
    }
}
