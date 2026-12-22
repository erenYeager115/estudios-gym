package com.estudiosgym.app.ui.anatomy

import android.opengl.GLES30
import android.util.Log
import com.estudiosgym.app.domain.anatomy.EquipmentFrame
import com.estudiosgym.app.domain.anatomy.EquipmentKind
import com.estudiosgym.app.domain.anatomy.EquipmentScene
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Dibuja el material de gimnasio (§4.3.4 del diseño) dentro de las pasadas de [AnatomyRenderer]: la de color e
 * identificadores y la de elección, donde tapa lo que tiene detrás pero no se puede tocar (identificador 0).
 *
 * Las mallas de un [EquipmentScene] se suben una vez, todas en un VBO y un IBO, y en cada cuadro solo cambia la matriz de
 * cada una. No se crea nada en la GPU hasta el primer cuadro con material. Si falla, el cuerpo se sigue dibujando solo.
 * Se llama siempre desde el hilo de OpenGL.
 */
internal class EquipmentRenderer(private val fragmentShader: String) {
    private var program = 0
    private var vao = 0
    private var vbo = 0
    private var ibo = 0
    private var uMvp = -1
    private var uView = -1
    private var uModel = -1
    private var uColor = -1
    private var uFlat = -1
    private var uId = -1
    private var uploaded: EquipmentScene? = null
    private var firstIndex = IntArray(0)
    private var indexCount = IntArray(0)
    private var broken = false
    private val transform = FloatArray(16)

    /** Tras crearse un contexto: lo del anterior ya no existe. */
    fun onContextCreated() {
        forget()
        broken = false
    }

    /** Borra todo lo creado; con `contextIsCurrent = false` solo olvida los identificadores. */
    fun release(contextIsCurrent: Boolean) {
        if (contextIsCurrent) {
            deleteMeshes()
            if (program != 0) GLES30.glDeleteProgram(program)
        }
        forget()
    }

    /** Pinta el material con la matriz `mvp` (proyección · vista, o la del píxel tocado si `flat`). */
    fun draw(frame: EquipmentFrame, view: FloatArray, mvp: FloatArray, flat: Boolean) {
        if (broken || !prepare(frame.scene)) return
        GLES30.glUseProgram(program)
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(uView, 1, false, view, 0)
        GLES30.glUniform1i(uFlat, if (flat) 1 else 0)
        if (flat) GLES30.glUniform3f(uColor, 0f, 0f, 0f)
        GLES30.glBindVertexArray(vao)
        var k = 0
        val pieces = frame.scene.pieces
        for (i in 0 until pieces.size) { // por índice: un iterador asignaría memoria en cada cuadro
            val piece = pieces[i]
            if (!flat) {
                val c = PieceColors.equipment(piece.kind)
                GLES30.glUniform3f(uColor, c[0], c[1], c[2])
                val id = OutlineIds.encodeEquipment(i)
                GLES30.glUniform4f(uId, (id ushr 24) / 255f, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f)
            }
            // El suelo es una lámina: desde abajo no se dibuja, para que no tape el cuerpo.
            val oneSided = piece.kind == EquipmentKind.FLOOR
            if (oneSided) GLES30.glEnable(GLES30.GL_CULL_FACE)
            for (p in 0 until piece.parts.size) {
                GLES30.glUniformMatrix4fv(uModel, 1, false, frame.transforms, 16 * k)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, indexCount[k], GLES30.GL_UNSIGNED_INT, firstIndex[k] * Int.SIZE_BYTES)
                k++
            }
            if (oneSided) GLES30.glDisable(GLES30.GL_CULL_FACE)
        }
        GLES30.glBindVertexArray(0) // los atributos del cuerpo van en el VAO por defecto
    }

    /** Añade a `area` la caja de cada malla, si se está dibujando. */
    fun addBounds(frame: EquipmentFrame, area: ScreenBounds, view: FloatArray, viewProjection: FloatArray) {
        if (!broken) addBounds(frame, area, view, viewProjection, transform)
    }

    private fun prepare(scene: EquipmentScene): Boolean {
        if (scene === uploaded) return true
        return try {
            if (program == 0) build()
            deleteMeshes()
            upload(scene)
            true
        } catch (e: IllegalStateException) {
            broken = true // hasta el siguiente contexto: no se reintenta (ni se avisa) en cada cuadro
            deleteMeshes()
            Log.w(TAG, "el cuerpo se dibuja sin el material: ${e.message}")
            false
        }
    }

    private fun build() {
        program = GlPrograms.build(VERTEX_SHADER, fragmentShader)
        uMvp = GLES30.glGetUniformLocation(program, "uMvp")
        uView = GLES30.glGetUniformLocation(program, "uView")
        uModel = GLES30.glGetUniformLocation(program, "uModel")
        uColor = GLES30.glGetUniformLocation(program, "uColor")
        uFlat = GLES30.glGetUniformLocation(program, "uFlat")
        uId = GLES30.glGetUniformLocation(program, "uId")
    }

    private fun upload(scene: EquipmentScene) {
        val data = pack(scene)
        repeat(8) { GLES30.glGetError() } // errores anteriores, que no son de esta subida
        val ids = IntArray(3)
        GLES30.glGenBuffers(2, ids, 0)
        GLES30.glGenVertexArrays(1, ids, 2)
        vbo = ids[0]; ibo = ids[1]; vao = ids[2]
        GLES30.glBindVertexArray(vao)
        val vertices = ByteBuffer.allocateDirect(data.vertices.size * Float.SIZE_BYTES).order(ByteOrder.nativeOrder())
        vertices.asFloatBuffer().put(data.vertices)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.capacity(), vertices, GLES30.GL_STATIC_DRAW)
        val indices = ByteBuffer.allocateDirect(data.indices.size * Int.SIZE_BYTES).order(ByteOrder.nativeOrder())
        indices.asIntBuffer().put(data.indices)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.capacity(), indices, GLES30.GL_STATIC_DRAW)
        val stride = FLOATS_PER_VERTEX * Float.SIZE_BYTES
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 3 * Float.SIZE_BYTES)
        GLES30.glBindVertexArray(0)
        val error = GLES30.glGetError()
        check(error == GLES30.GL_NO_ERROR) { "la GPU no pudo guardarlo (error $error)" }
        firstIndex = data.firstIndex
        indexCount = data.indexCount
        uploaded = scene
    }

    private fun deleteMeshes() {
        if (vbo != 0 || ibo != 0) GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
        if (vao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(vao), 0)
        vbo = 0; ibo = 0; vao = 0
        uploaded = null
    }

    private fun forget() {
        program = 0; vbo = 0; ibo = 0; vao = 0
        uploaded = null
    }

    /** Todas las mallas seguidas: posición y normal por vértice, y el trozo de índices de cada una, en el orden de las matrices. */
    class Packed(val vertices: FloatArray, val indices: IntArray, val firstIndex: IntArray, val indexCount: IntArray)

    companion object {
        private const val TAG = "AnatomyGL"
        private const val FLOATS_PER_VERTEX = 6

        fun pack(scene: EquipmentScene): Packed {
            val meshes = scene.pieces.flatMap { it.parts }.map { it.mesh }
            val vertices = FloatArray(meshes.sumOf { it.positions.size } * 2)
            val indices = IntArray(meshes.sumOf { it.indices.size })
            val firstIndex = IntArray(meshes.size)
            var vertex = 0
            var index = 0
            meshes.forEachIndexed { k, mesh ->
                firstIndex[k] = index
                for (i in mesh.indices) indices[index++] = vertex + (i.toInt() and 0xFFFF)
                for (v in 0 until mesh.positions.size / 3) {
                    mesh.positions.copyInto(vertices, vertex * FLOATS_PER_VERTEX, 3 * v, 3 * v + 3)
                    mesh.normals.copyInto(vertices, vertex * FLOATS_PER_VERTEX + 3, 3 * v, 3 * v + 3)
                    vertex++
                }
            }
            return Packed(vertices, indices, firstIndex, IntArray(meshes.size) { meshes[it].indices.size })
        }

        /** `scratch`: 16 números de trabajo, para no reservar memoria en cada cuadro. */
        fun addBounds(frame: EquipmentFrame, area: ScreenBounds, view: FloatArray, viewProjection: FloatArray, scratch: FloatArray) {
            var k = 0
            val pieces = frame.scene.pieces
            for (i in 0 until pieces.size) {
                val parts = pieces[i].parts
                for (p in 0 until parts.size) {
                    val part = parts[p]
                    System.arraycopy(frame.transforms, 16 * k++, scratch, 0, 16)
                    if (pieces[i].kind == EquipmentKind.FLOOR && !facesEye(view, scratch)) continue // desde abajo no se dibuja
                    area.add(
                        viewProjection, scratch,
                        part.corner(0, 0), part.corner(0, 1), part.corner(0, 2), part.corner(1, 0), part.corner(1, 1), part.corner(1, 2),
                    )
                }
            }
        }

        /** Si la cara de arriba (+z) de una lámina colocada con `model` mira hacia el ojo de `view`. */
        private fun facesEye(view: FloatArray, model: FloatArray): Boolean {
            // El ojo en el mundo es −Rᵀ·t.
            var toward = 0f
            for (k in 0..2) {
                val eye = -(view[4 * k] * view[12] + view[4 * k + 1] * view[13] + view[4 * k + 2] * view[14])
                toward += model[8 + k] * (eye - model[12 + k])
            }
            return toward > 0
        }

        // Las mismas salidas que el sombreador del cuerpo: comparten el de fragmentos. La malla del cable se estira a lo largo de
        // su eje, y con ella las normales de las tapas: por eso se normalizan aquí, antes de interpolar.
        private const val VERTEX_SHADER = """#version 300 es
uniform mat4 uMvp;
uniform mat4 uView;
uniform mat4 uModel;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
out vec3 vNormal;
out vec3 vPos;
out vec3 vEye;
void main() {
    vec4 world = uModel * vec4(aPos, 1.0);
    vNormal = normalize(mat3(uView) * (mat3(uModel) * aNormal));
    vPos = world.xyz;
    vEye = (uView * world).xyz;
    gl_Position = uMvp * world;
}
"""
    }
}
