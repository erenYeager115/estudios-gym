package com.estudiosgym.app.domain.anatomy

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * No es una prueba: saca a disco las posturas para la hoja de contactos (`tools/anatomia/clips/hoja.py`), con las mismas
 * cuentas que la app. Solo hace algo cuando ese programa la lanza con la variable de entorno `CLIP_SHEET_IDS` (ids de clip o
 * de ejercicio separados por comas; `*` = todos). No deja nada en disco que haga exportar a una pasada normal de pruebas.
 */
class ClipSheetExport {
    @Test fun export() {
        val request = System.getenv("CLIP_SHEET_IDS").orEmpty()
        assumeTrue(request.isNotEmpty())
        val dir = File("build/clip-sheets")
        val model = MeasuredSkeleton.model
        // Con `CLIPS` (un borrador, como en `ClipAuthorTest`) se dibuja ese archivo en lugar del de la app.
        val file = System.getenv("CLIPS")?.takeIf { it.isNotBlank() } ?: "src/main/assets/exercise_clips.json"
        val text = File(file).readText()
        val library = if (text.trimStart().startsWith("[")) {
            val list = everyAnimation(text, model.skeleton)
            ClipLibrary(list, list.associateBy { it.id })
        } else {
            parseClipLibrary(text, model.skeleton)
        }
        val wanted = request.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != "*" }
        // Sin nombres: cada animación distinta, los clips y las variantes que cambian algo.
        val clips = if (wanted.isEmpty()) {
            (library.clips + library.exerciseIds.map { library.forExercise(it)!! }).distinct()
        } else {
            wanted.map { id -> library.forExercise(id) ?: library.clips.firstOrNull { it.id == id } ?: error("no hay ningún clip ni ejercicio «$id»") }.distinct()
        }
        val data = File(dir, "data").apply { deleteRecursively(); mkdirs() }
        writeBody(model, data)
        for (clip in clips) writeClip(model, clip, data)
        File(data, "clips.txt").writeText(clips.joinToString("\n") { it.id })
        // Con qué dibujo se ve cada nombre: un ejercicio que comparte clip sale con el del clip.
        val drawn = clips.map { it.id to it.id } +
            library.exerciseIds.mapNotNull { id -> library.forExercise(id)!!.takeIf { it in clips }?.let { id to it.id } }
        File(data, "alias.txt").writeText(drawn.joinToString("\n") { (name, clip) -> "$name $clip" })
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

    /**
     * Tres instantes del esfuerzo (ida de un `pingpong`) o los cuatro cuartos de un `loop`, que así enseña los dos lados de un
     * movimiento alterno: el cuerpo ya deformado y los triángulos del material en el mundo (mm).
     */
    private fun writeClip(model: AnatomyModel, clip: Clip, data: File) {
        val times = if (clip.pingpong) listOf(0f, clip.durationS / 2, clip.durationS) else List(4) { clip.durationS * it / 4 }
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
