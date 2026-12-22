package com.estudiosgym.app.ui.anatomy

import android.opengl.EGL14
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.AnimatedScene
import com.estudiosgym.app.domain.anatomy.DeformedMuscle
import com.estudiosgym.app.domain.anatomy.MAX_PAINTED_ZONES
import com.estudiosgym.app.domain.anatomy.Mat4
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PickIds
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Rig
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.isPickable
import com.estudiosgym.app.domain.anatomy.zoneMasks
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

/**
 * Dibuja el cuerpo con OpenGL ES 3.0. El modelo se sube una sola vez a la GPU (un VBO con todos los
 * vértices y un IBO con todos los índices, tal cual vienen del archivo) y se vuelve a subir si el
 * contexto se pierde. Los vértices llegan cuantizados: el sombreador de vértices los devuelve a
 * milímetros con la caja de cada pieza, así que la CPU no toca ningún vértice.
 *
 * Sin `glDrawElementsBaseVertex` (es de ES 3.2): por pieza se fijan los punteros de atributos con su
 * desplazamiento en el VBO y se pinta con el desplazamiento de sus índices.
 *
 * Zonas de origen e inserción: el fragmento tiñe (verde / naranja, con borde suave en el último cuarto del
 * radio) la superficie de la pieza de hueso de cada zona que quede a menos de su radio del centro. Una zona
 * solo tiñe su propia pieza (`MuscleZone.pieceId`), no los huesos vecinos. Las zonas (hasta
 * [MAX_PAINTED_ZONES]) viajan como una matriz de uniformes que se prepara solo cuando cambian y se sube
 * sin asignar memoria; cada pieza lleva su máscara de zonas.
 *
 * Animación: si `scene.animation` existe (y hay [rig]) solo se dibujan los huesos del lado derecho y del centro,
 * cada uno con la matriz de su segmento (uniforme `uModel`), y las piezas del lado derecho y del centro del músculo
 * protagonista, que se deforman en la CPU con `DeformedMuscle` y se suben con `glBufferSubData` a un VBO dinámico
 * (flotantes, posiciones y luego normales de cada pieza; los índices son los del IBO del modelo). La deformación
 * se rehace solo cuando llega otra instancia de `AnimatedScene` (girar la cámara no la repite). Sin animación el
 * dibujo es el de siempre. La elección al tocar sigue funcionando en modo animado: pinta las mismas piezas con
 * las mismas matrices. El bucle de dibujo no reserva memoria (matrices y tablas ya hechas, búsquedas por clave).
 *
 * Todo lo público salvo [scene], [rig] y [background] se llama desde el hilo de OpenGL.
 */
internal class AnatomyRenderer(
    private val model: AnatomyModel,
    private val camera: OrbitCamera,
    private val onFailure: (String) -> Unit,
) : GLSurfaceView.Renderer {

    @Volatile var scene: SceneState = SceneState(Array(model.pieces.size) { PieceStyle.NORMAL })

    /** El esqueleto, para dibujar `scene.animation`; mientras sea `null` la animación se ignora. */
    @Volatile var rig: Rig? = null

    /** Color de fondo RGB (0 a 1); la vista lo toma del tema para que el cuerpo parezca sobre la pantalla. */
    @Volatile var background: FloatArray = floatArrayOf(1f, 1f, 1f)

    private val colors = PieceColorCache(model.pieces)
    private val createdAt = SystemClock.elapsedRealtime()
    private var firstFrameLogged = false

    private var program = 0
    private var vbo = 0
    private var ibo = 0
    private var uMvp = -1
    private var uNormal = -1
    private var uMin = -1
    private var uSize = -1
    private var uColor = -1
    private var uFlat = -1
    private var uZone = -1
    private var uZoneColor = -1
    private var uZoneMask = -1
    private var uModel = -1
    private var uQuant = -1
    private var width = 0
    private var height = 0
    private var ready = false
    private var failed = false

    // FBO de 1×1 para el pase de identificadores.
    private var pickFbo = 0
    private var pickColor = 0
    private var pickDepth = 0

    private val view = FloatArray(16)
    private val viewProjection = FloatArray(16)
    private val normalMat = FloatArray(9)
    private val pickWindow = FloatArray(16)
    private val pickMvp = FloatArray(16)
    private val pickPixel = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder())

    // Zonas preparadas para la GPU: se recalculan solo cuando la lista de la escena es otra (por identidad).
    private var preparedZones: List<MuscleZone>? = null
    private var pieceZoneMasks = IntArray(0)
    private val zoneCenters = FloatArray(MAX_PAINTED_ZONES * 4) // xyz del centro en mm y radio
    private val zoneColors = FloatArray(MAX_PAINTED_ZONES * 3)
    private var paintsZones = false

    // Animación: el músculo deformado y su VBO dinámico, y el segmento de cada hueso (por índice de pieza).
    private class DynamicMuscle(val deformed: DeformedMuscle, val rig: Rig, val vbo: Int) {
        var uploaded: AnimatedScene? = null
    }
    private var dynamic: DynamicMuscle? = null
    private val failedAnimation = AnimationFailureMemo()
    private var boneSegments: Array<String?> = emptyArray()
    private var boneSegmentsRig: Rig? = null
    private val identity = Mat4.identity().m

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // El contexto anterior (si lo hubo) ya no existe: todos los identificadores valen de nuevo desde cero.
        program = 0; vbo = 0; ibo = 0; pickFbo = 0; pickColor = 0; pickDepth = 0
        dynamic = null; failedAnimation.clear() // el VBO dinámico murió con el contexto; se rehace en el primer cuadro
        ready = false
        Log.i(TAG, "contexto nuevo: se sube el modelo (${model.pieces.size} piezas)")
        try {
            program = buildProgram()
            uMvp = GLES30.glGetUniformLocation(program, "uMvp")
            uNormal = GLES30.glGetUniformLocation(program, "uNormalMat")
            uMin = GLES30.glGetUniformLocation(program, "uMin")
            uSize = GLES30.glGetUniformLocation(program, "uSize")
            uColor = GLES30.glGetUniformLocation(program, "uColor")
            uFlat = GLES30.glGetUniformLocation(program, "uFlat")
            uZone = GLES30.glGetUniformLocation(program, "uZone")
            uZoneColor = GLES30.glGetUniformLocation(program, "uZoneColor")
            uZoneMask = GLES30.glGetUniformLocation(program, "uZoneMask")
            uModel = GLES30.glGetUniformLocation(program, "uModel")
            uQuant = GLES30.glGetUniformLocation(program, "uQuant")
            upload()
            GLES30.glDisable(GLES30.GL_DITHER) // con dither los colores planos del pase de elección no serían exactos
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glEnable(GLES30.GL_CULL_FACE)
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glEnableVertexAttribArray(1)
            ready = true
            Log.i(TAG, "modelo subido: ${SystemClock.elapsedRealtime() - createdAt} ms desde crear el dibujador")
        } catch (e: Exception) {
            fail(e.message ?: "no se pudo preparar OpenGL")
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        this.width = width
        this.height = height
        GLES30.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val bg = background
        GLES30.glClearColor(bg[0], bg[1], bg[2], 1f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        val current = scene // una sola lectura por cuadro: la vista puede escribirla desde el hilo principal en cualquier momento
        if (!ready || width == 0 || height == 0) return

        GLES30.glUseProgram(program)
        camera.matrices(width.toFloat() / height, view, viewProjection)
        drawPieces(current, viewProjection, flat = false, prepareAnimation(current))

        if (!firstFrameLogged) {
            firstFrameLogged = true
            GLES30.glFinish()
            Log.i(TAG, "primer cuadro ${SystemClock.elapsedRealtime() - createdAt} ms después de crear el dibujador")
        }
    }

    /**
     * El contexto de OpenGL va a destruirse (la vista pasa a segundo plano o sale de la ventana): a partir de aquí
     * ni el dibujo ni la elección hacen llamadas GL hasta el siguiente `onSurfaceCreated`. Lo llama
     * [CleanupContextFactory] en el hilo de OpenGL, con el contexto que se va a destruir hecho actual.
     */
    fun onContextLost() {
        // Se borra todo lo que este dibujador creó (modelo, VBO dinámico, programa, FBO de elección): si el contexto
        // sigue siendo el actual, así la memoria de la GPU y del controlador se libera ya y no cuando se destruya el contexto.
        val current = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        releaseAnimation(deleteBuffer = current)
        if (current) {
            if (vbo != 0 || ibo != 0) GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
            if (program != 0) GLES30.glDeleteProgram(program)
            if (pickFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(pickFbo), 0)
            if (pickColor != 0 || pickDepth != 0) GLES30.glDeleteRenderbuffers(2, intArrayOf(pickColor, pickDepth), 0)
        }
        program = 0; vbo = 0; ibo = 0; pickFbo = 0; pickColor = 0; pickDepth = 0
        dynamic = null
        ready = false
    }

    /**
     * Pase de identificadores: pinta cada pieza visible y elegible de un color plano `índice + 1` en un FBO de 1×1
     * con la matriz desplazada para que ocupe solo el píxel tocado, y lee ese único píxel.
     * `x` e `y` son píxeles de la vista, con el origen arriba a la izquierda. Devuelve `null` si cae en el fondo.
     */
    fun pick(x: Int, y: Int): Piece? {
        if (!ready || width == 0 || height == 0 || x !in 0 until width || y !in 0 until height) return null
        if (!ensurePickTarget()) return null

        camera.matrices(width.toFloat() / height, view, viewProjection)
        val current = scene // una sola lectura por elección (ver onDrawFrame)
        val animation = prepareAnimation(current)
        val ndcX = 2f * (x + 0.5f) / width - 1f
        val ndcY = 1f - 2f * (y + 0.5f) / height
        val window = pickWindow
        Matrix.setIdentityM(window, 0)
        window[0] = width.toFloat()
        window[5] = height.toFloat()
        window[12] = -ndcX * width
        window[13] = -ndcY * height
        val mvp = pickMvp
        Matrix.multiplyMM(mvp, 0, window, 0, viewProjection, 0)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pickFbo)
        GLES30.glViewport(0, 0, 1, 1)
        GLES30.glClearColor(0f, 0f, 0f, 0f)
        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        GLES30.glUseProgram(program)
        drawPieces(current, mvp, flat = true, animation)
        val pixel = pickPixel
        GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)

        val rgb = ((pixel.get(0).toInt() and 0xFF) shl 16) or
            ((pixel.get(1).toInt() and 0xFF) shl 8) or (pixel.get(2).toInt() and 0xFF)
        return PickIds.decode(rgb)?.let { model.pieces.getOrNull(it) }
    }

    /**
     * Pinta todas las piezas no ocultas; `flat` usa el color de identificador en vez de color y luz. Con `animation`
     * (ya preparada, ver [prepareAnimation]) solo van los huesos de la derecha y el centro con la matriz de su segmento y
     * las piezas deformadas del protagonista.
     */
    private fun drawPieces(current: SceneState, mvp: FloatArray, flat: Boolean, animation: DynamicMuscle?) {
        val styles = current.styles
        val transforms = current.animation?.transforms
        val bones = boneSegments
        prepareZones(current.zones)
        val paint = paintsZones && !flat
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        // La vista solo gira, así que su parte 3×3 sirve para las normales.
        for (col in 0..2) for (row in 0..2) normalMat[col * 3 + row] = view[col * 4 + row]
        GLES30.glUniformMatrix3fv(uNormal, 1, false, normalMat, 0)
        GLES30.glUniform1i(uFlat, if (flat) 1 else 0)
        GLES30.glUniformMatrix4fv(uModel, 1, false, identity, 0)
        if (paint) {
            GLES30.glUniform4fv(uZone, MAX_PAINTED_ZONES, zoneCenters, 0)
            GLES30.glUniform3fv(uZoneColor, MAX_PAINTED_ZONES, zoneColors, 0)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        var dynamicBound = false
        val stride = model.vertexStride
        val pieces = model.pieces
        for (i in 0 until pieces.size) { // por índice: un iterador asignaría memoria en cada cuadro
            val piece = pieces[i]
            val style = styles.getOrNull(piece.index) ?: PieceStyle.NORMAL
            if (style == PieceStyle.HIDDEN || piece.indexCount == 0) continue
            if (flat && !piece.isPickable()) continue // el cuerpo base se ve pero no se elige

            var slot = -1
            if (animation != null) {
                if (piece.side == Side.LEFT) continue
                if (piece.kind == PieceKind.BONE) {
                    val segment = bones[piece.index]
                    val matrix = if (segment != null && transforms != null) transforms[segment] else null
                    GLES30.glUniformMatrix4fv(uModel, 1, false, if (matrix != null) matrix.m else identity, 0)
                } else {
                    slot = animation.deformed.slotOf(piece.index)
                    if (slot < 0) continue
                    GLES30.glUniformMatrix4fv(uModel, 1, false, identity, 0)
                }
            }

            GLES30.glUniform3f(uMin, piece.min.x, piece.min.y, piece.min.z)
            GLES30.glUniform3f(uSize, piece.max.x - piece.min.x, piece.max.y - piece.min.y, piece.max.z - piece.min.z)
            GLES30.glUniform1i(uZoneMask, if (paint) pieceZoneMasks[piece.index] else 0)
            if (flat) {
                val id = PickIds.encode(piece.index)
                GLES30.glUniform3f(
                    uColor, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f,
                )
            } else {
                val c = colors.color(piece, style)
                GLES30.glUniform3f(uColor, c[0], c[1], c[2])
            }
            if (slot >= 0) {
                // Pieza deformada: flotantes en el VBO dinámico (posiciones y, tras ellas, normales de la pieza).
                val deformed = animation!!.deformed
                if (!dynamicBound) {
                    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, animation.vbo)
                    dynamicBound = true
                }
                GLES30.glUniform1i(uQuant, 0)
                GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, 12, deformed.positionOffset(slot) * 4)
                GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, 12, deformed.normalOffset(slot) * 4)
            } else {
                if (dynamicBound) {
                    GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
                    dynamicBound = false
                }
                GLES30.glUniform1i(uQuant, 1)
                // Posición: int16 ×3 normalizados al inicio del vértice; normal: int8 ×3 normalizados a los 6 bytes.
                GLES30.glVertexAttribPointer(0, 3, GLES30.GL_SHORT, true, stride, piece.vertexOffset)
                GLES30.glVertexAttribPointer(1, 3, GLES30.GL_BYTE, true, stride, piece.vertexOffset + 6)
            }
            GLES30.glDrawElements(GLES30.GL_TRIANGLES, piece.indexCount, GLES30.GL_UNSIGNED_SHORT, piece.indexOffset)
        }
        if (dynamicBound) GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
    }

    /**
     * Si la escena trae una animación (y hay esqueleto) deja listo el músculo protagonista: la primera vez crea
     * `DeformedMuscle` (lee los vértices del reposo una vez) y el VBO dinámico, y cada vez que llega otra
     * `AnimatedScene` deforma y sube el resultado. Devuelve `null` si no hay animación o no se pudo preparar
     * (entonces se dibuja el cuerpo en reposo y el fallo queda en el registro, una sola vez).
     */
    private fun prepareAnimation(state: SceneState): DynamicMuscle? {
        val animation = state.animation
        val rig = rig
        if (animation == null || rig == null || !ready || failedAnimation.matches(animation.protagonist, rig)) {
            if (animation == null || rig == null) releaseAnimation(deleteBuffer = true)
            if (animation == null) failedAnimation.clear() // sin animación se olvida el fallo: una animación posterior del mismo músculo lo reintenta
            return null
        }
        try {
            var current = dynamic
            if (current == null || current.deformed.muscle != animation.protagonist || current.rig !== rig) {
                releaseAnimation(deleteBuffer = true)
                val deformed = DeformedMuscle(model, rig, animation.protagonist)
                val ids = IntArray(1)
                GLES30.glGenBuffers(1, ids, 0)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, ids[0])
                GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, maxOf(deformed.floatCount, 1) * 4, null, GLES30.GL_DYNAMIC_DRAW)
                current = DynamicMuscle(deformed, rig, ids[0])
                dynamic = current
            }
            if (boneSegmentsRig !== rig) {
                boneSegments = Array(model.pieces.size) { i ->
                    val piece = model.pieces[i]
                    if (piece.kind == PieceKind.BONE) rig.segmentOfBone(piece.id) else null
                }
                boneSegmentsRig = rig
            }
            if (current.uploaded !== animation) {
                current.deformed.update(animation.transforms)
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, current.vbo)
                if (current.deformed.floatCount > 0) {
                    GLES30.glBufferSubData(GLES30.GL_ARRAY_BUFFER, 0, current.deformed.floatCount * 4, current.deformed.buffer)
                }
                GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
                current.uploaded = animation
            }
            return current
        } catch (e: Exception) {
            Log.e(TAG, "no se pudo preparar la animación de ${animation.protagonist}: ${e.message}")
            failedAnimation.remember(animation.protagonist, rig) // por (músculo, esqueleto): una escena nueva por cuadro no repite el intento
            releaseAnimation(deleteBuffer = true)
            return null
        }
    }

    /** Suelta el VBO dinámico y la memoria del músculo deformado (al acabar la animación, cambiar de músculo o perder el contexto). */
    private fun releaseAnimation(deleteBuffer: Boolean) {
        val current = dynamic ?: return
        dynamic = null
        if (deleteBuffer && current.vbo != 0) GLES30.glDeleteBuffers(1, intArrayOf(current.vbo), 0)
    }

    /** Deja listas las matrices de zonas y la máscara de cada pieza; no hace nada si la lista es la misma de antes. */
    private fun prepareZones(zones: List<MuscleZone>) {
        if (zones === preparedZones) return
        preparedZones = zones
        pieceZoneMasks = zoneMasks(model.pieces, zones)
        zoneCenters.fill(0f)
        zoneColors.fill(0f)
        val count = minOf(zones.size, MAX_PAINTED_ZONES)
        for (i in 0 until count) {
            val zone = zones[i]
            zoneCenters[i * 4] = zone.center.x
            zoneCenters[i * 4 + 1] = zone.center.y
            zoneCenters[i * 4 + 2] = zone.center.z
            zoneCenters[i * 4 + 3] = zone.radius
            val color = ZoneColors.of(zone.kind)
            zoneColors[i * 3] = color[0]
            zoneColors[i * 3 + 1] = color[1]
            zoneColors[i * 3 + 2] = color[2]
        }
        paintsZones = count > 0
    }

    private fun upload() {
        val buffers = IntArray(2)
        GLES30.glGenBuffers(2, buffers, 0)
        vbo = buffers[0]
        ibo = buffers[1]
        // `duplicate().clear()`: así la subida no depende de la posición del búfer del modelo.
        val vertices = model.vertexData.duplicate().apply { clear() }
        val indices = model.indexData.duplicate().apply { clear() }
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, vertices.capacity(), vertices, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.capacity(), indices, GLES30.GL_STATIC_DRAW)
        val error = GLES30.glGetError()
        check(error == GLES30.GL_NO_ERROR) { "la GPU no pudo guardar el modelo (error $error)" }
    }

    private fun ensurePickTarget(): Boolean {
        if (pickFbo != 0) return true
        val ids = IntArray(3)
        GLES30.glGenFramebuffers(1, ids, 0)
        GLES30.glGenRenderbuffers(2, ids, 1)
        pickFbo = ids[0]; pickColor = ids[1]; pickDepth = ids[2]
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, pickColor)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_RGBA8, 1, 1)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, pickDepth)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, 1, 1)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, pickFbo)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, pickColor)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, pickDepth)
        val complete = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) == GLES30.GL_FRAMEBUFFER_COMPLETE
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (!complete) {
            Log.w(TAG, "el FBO de elección no está completo; no se podrán tocar piezas")
            GLES30.glDeleteFramebuffers(1, ids, 0)
            GLES30.glDeleteRenderbuffers(2, ids, 1)
            pickFbo = 0
            return false
        }
        return true
    }

    private fun fail(reason: String) {
        if (failed) return
        failed = true
        ready = false
        Log.e(TAG, reason)
        onFailure(reason)
    }

    private fun buildProgram(): Int {
        val vertex = compile(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fragment = compile(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vertex)
        GLES30.glAttachShader(program, fragment)
        GLES30.glLinkProgram(program)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES30.GL_TRUE) { "no se pudo enlazar el programa: ${GLES30.glGetProgramInfoLog(program)}" }
        GLES30.glDeleteShader(vertex)
        GLES30.glDeleteShader(fragment)
        return program
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        check(status[0] == GLES30.GL_TRUE) { "no se pudo compilar un sombreador: ${GLES30.glGetShaderInfoLog(shader)}" }
        return shader
    }

    private companion object {
        const val TAG = "AnatomyGL"

        // Posición: int16 normalizado (q / 32767) → (q + 32768) / 65535 dentro de la caja de la pieza.
        const val VERTEX_SHADER = """#version 300 es
uniform mat4 uMvp;
uniform mat3 uNormalMat;
uniform mat4 uModel;
uniform vec3 uMin;
uniform vec3 uSize;
uniform int uQuant;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
out vec3 vNormal;
out vec3 vPos;
void main() {
    // uQuant = 1: vértice cuantizado del modelo; 0: ya en milímetros (músculo deformado en la CPU).
    vec3 p = (uQuant == 1) ? uMin + (aPos * 32767.0 + 32768.0) / 65535.0 * uSize : aPos;
    vPos = p; // el reposo: las zonas teñidas siguen al hueso
    vNormal = uNormalMat * (mat3(uModel) * aNormal);
    gl_Position = uMvp * (uModel * vec4(p, 1.0));
}
"""

        // Luz suave desde arriba a la izquierda y delante de la cámara, sin brillos ni sombras.
        const val FRAGMENT_SHADER = """#version 300 es
precision highp float;
uniform vec3 uColor;
uniform int uFlat;
uniform vec4 uZone[$MAX_PAINTED_ZONES];
uniform vec3 uZoneColor[$MAX_PAINTED_ZONES];
uniform int uZoneMask;
in vec3 vNormal;
in vec3 vPos;
out vec4 outColor;
void main() {
    if (uFlat == 1) {
        outColor = vec4(uColor, 1.0);
        return;
    }
    vec3 base = uColor;
    if (uZoneMask != 0) {
        for (int i = 0; i < $MAX_PAINTED_ZONES; i++) {
            if (((uZoneMask >> i) & 1) == 0) continue;
            float radius = uZone[i].w;
            float t = 1.0 - smoothstep(radius * 0.75, radius, distance(vPos, uZone[i].xyz));
            base = mix(base, uZoneColor[i], t);
        }
    }
    vec3 light = normalize(vec3(-0.35, 0.55, 0.80));
    float d = dot(normalize(vNormal), light) * 0.5 + 0.5;
    outColor = vec4(base * (0.40 + 0.70 * d * d), 1.0);
}
"""
    }
}
