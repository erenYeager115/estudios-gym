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
import com.estudiosgym.app.domain.anatomy.pickId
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
 * Estilo: la primera pasada pinta el cuerpo en el FBO de [OutlinePass] (color e identificadores) y la segunda lo lleva
 * a la ventana con las líneas. Si ese FBO no está disponible (o `linesEnabled` es falso, solo en depuración) se pinta
 * directamente en la ventana, sin líneas. `density` son los píxeles por dp: el grosor de las líneas va en dp.
 *
 * Todo lo público salvo [scene], [rig] y [background] se llama desde el hilo de OpenGL.
 */
internal class AnatomyRenderer(
    private val model: AnatomyModel,
    private val camera: OrbitCamera,
    density: Float,
    private val linesEnabled: Boolean = true,
    private val onFailure: (String) -> Unit,
) : GLSurfaceView.Renderer {

    /** Hasta que la vista pone la suya no se ve nada (con todo a la vista saldrían los tres cuerpos base a la vez). */
    @Volatile var scene: SceneState = SceneState(Array(model.pieces.size) { PieceStyle.HIDDEN })

    /** El esqueleto, para dibujar `scene.animation`; mientras sea `null` la animación se ignora. */
    @Volatile var rig: Rig? = null

    /** Color de fondo RGB (0 a 1); la vista lo toma del tema para que el cuerpo parezca sobre la pantalla. */
    @Volatile var background: FloatArray = floatArrayOf(1f, 1f, 1f)

    private val colors = PieceColorCache(model.pieces)
    private val outlineKeys = OutlineIds.lineKeys(model.pieces)
    private val outline = OutlinePass(density)
    private val outlineMargin = OutlinePass.reachPixels(density)
    private val area = ScreenBounds()

    // Retoques por pieza que hace el sombreador de vértices (ver `uWeld` y `uSink`).
    private val weldSides = FloatArray(model.pieces.size) { PieceShaping.weldSide(model.pieces[it]) }
    private val weldNormals = FloatArray(model.pieces.size) { PieceShaping.weldNormal(model.pieces[it]) }
    private val sinks = FloatArray(model.pieces.size) { PieceShaping.sinkMm(model.pieces[it]) }
    private val createdAt = SystemClock.elapsedRealtime()
    private var firstFrameLogged = false

    private var program = 0
    private var vbo = 0
    private var ibo = 0
    private var uMvp = -1
    private var uView = -1
    private var uMin = -1
    private var uSize = -1
    private var uColor = -1
    private var uFlat = -1
    private var uId = -1
    private var uZone = -1
    private var uZoneColor = -1
    private var uZoneMask = -1
    private var uModel = -1
    private var uQuant = -1
    private var uWeld = -1
    private var uSink = -1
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
            program = GlPrograms.build(VERTEX_SHADER, FRAGMENT_SHADER)
            uMvp = GLES30.glGetUniformLocation(program, "uMvp")
            uView = GLES30.glGetUniformLocation(program, "uView")
            uMin = GLES30.glGetUniformLocation(program, "uMin")
            uSize = GLES30.glGetUniformLocation(program, "uSize")
            uColor = GLES30.glGetUniformLocation(program, "uColor")
            uFlat = GLES30.glGetUniformLocation(program, "uFlat")
            uId = GLES30.glGetUniformLocation(program, "uId")
            uZone = GLES30.glGetUniformLocation(program, "uZone")
            uZoneColor = GLES30.glGetUniformLocation(program, "uZoneColor")
            uZoneMask = GLES30.glGetUniformLocation(program, "uZoneMask")
            uModel = GLES30.glGetUniformLocation(program, "uModel")
            uQuant = GLES30.glGetUniformLocation(program, "uQuant")
            uWeld = GLES30.glGetUniformLocation(program, "uWeld")
            uSink = GLES30.glGetUniformLocation(program, "uSink")
            upload()
            outline.onContextCreated()
            GLES30.glDisable(GLES30.GL_DITHER) // con dither los colores planos del pase de elección no serían exactos
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_CULL_FACE) // las láminas finas se ven por los dos lados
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

        camera.matrices(width.toFloat() / height, view, viewProjection)
        val animation = prepareAnimation(current)
        val lines = linesEnabled && outline.begin(width, height, bg)
        GLES30.glUseProgram(program)
        drawPieces(current, viewProjection, flat = false, animation)
        if (lines) {
            measureArea(current, animation)
            outline.finish(view, viewProjection, area)
        }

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
        // Se borra todo lo que este dibujador creó (modelo, VBO dinámico, programa, FBO de líneas y de elección): si el contexto
        // sigue siendo el actual, así la memoria de la GPU y del controlador se libera ya y no cuando se destruya el contexto.
        val current = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        releaseAnimation(deleteBuffer = current)
        outline.release(contextIsCurrent = current)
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
     * Pase de identificadores: pinta cada pieza visible de un color plano ([pickId]) en un FBO de 1×1
     * con la matriz desplazada para que ocupe solo el píxel tocado, y lee ese único píxel.
     * `x` e `y` son píxeles de la vista, con el origen arriba a la izquierda. Devuelve `null` si cae en el fondo o en el cuerpo base.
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

    /** Si la pieza se dibuja en esta escena (en modo animado, solo huesos y protagonista del lado derecho y el centro). */
    private fun isDrawn(piece: Piece, current: SceneState, animation: DynamicMuscle?): Boolean {
        if (piece.indexCount == 0 || current.styles.getOrNull(piece.index) == PieceStyle.HIDDEN) return false
        if (animation == null) return true
        return piece.side != Side.LEFT && (piece.kind == PieceKind.BONE || animation.deformed.slotOf(piece.index) >= 0)
    }

    /** La matriz de un hueso en modo animado; el músculo deformado ya viene colocado. */
    private fun poseOf(piece: Piece, current: SceneState): FloatArray {
        val segment = if (piece.kind == PieceKind.BONE) boneSegments[piece.index] else null
        val matrix = if (segment != null) current.animation?.transforms?.get(segment) else null
        return if (matrix != null) matrix.m else identity
    }

    /** Deja en [area] el trozo de ventana que ocupa lo que se acaba de dibujar, con el margen de las líneas. */
    private fun measureArea(current: SceneState, animation: DynamicMuscle?) {
        area.reset()
        val pieces = model.pieces
        for (i in 0 until pieces.size) {
            val piece = pieces[i]
            if (!isDrawn(piece, current, animation)) continue
            if (animation != null && piece.kind != PieceKind.BONE) continue // va con la caja del músculo deformado
            val a = piece.min
            val b = piece.max
            area.add(
                viewProjection, if (animation != null) poseOf(piece, current) else identity,
                a.x - BOX_PAD_MM, a.y - BOX_PAD_MM, a.z - BOX_PAD_MM, b.x + BOX_PAD_MM, b.y + BOX_PAD_MM, b.z + BOX_PAD_MM,
            )
        }
        if (animation != null && animation.deformed.floatCount > 0) {
            val box = animation.deformed.bounds
            area.add(viewProjection, identity, box[0], box[1], box[2], box[3], box[4], box[5])
        }
        area.finish(width, height, outlineMargin)
    }

    /**
     * Pinta todas las piezas no ocultas; `flat` usa el color de identificador en vez de color y luz. Con `animation`
     * (ya preparada, ver [prepareAnimation]) solo van los huesos de la derecha y el centro con la matriz de su segmento y
     * las piezas deformadas del protagonista.
     */
    private fun drawPieces(current: SceneState, mvp: FloatArray, flat: Boolean, animation: DynamicMuscle?) {
        val styles = current.styles
        prepareZones(current.zones)
        val paint = paintsZones && !flat
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(uView, 1, false, view, 0)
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
            if (!isDrawn(piece, current, animation)) continue
            val style = styles.getOrNull(piece.index) ?: PieceStyle.NORMAL
            var slot = -1
            if (animation != null) {
                GLES30.glUniformMatrix4fv(uModel, 1, false, poseOf(piece, current), 0)
                if (piece.kind != PieceKind.BONE) slot = animation.deformed.slotOf(piece.index)
            }

            GLES30.glUniform3f(uMin, piece.min.x, piece.min.y, piece.min.z)
            GLES30.glUniform3f(uSize, piece.max.x - piece.min.x, piece.max.y - piece.min.y, piece.max.z - piece.min.z)
            GLES30.glUniform2f(uWeld, weldSides[piece.index], weldNormals[piece.index])
            // Un hueso con zonas teñidas no se hunde: el origen y la inserción tienen que verse enteros.
            GLES30.glUniform1f(uSink, if (paintsZones && pieceZoneMasks[piece.index] != 0) 0f else sinks[piece.index])
            GLES30.glUniform1i(uZoneMask, if (paint) pieceZoneMasks[piece.index] else 0)
            if (flat) {
                val id = pickId(piece) // 0 en el cuerpo base: tapa, pero no se elige
                GLES30.glUniform3f(
                    uColor, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f,
                )
            } else {
                val c = colors.color(piece, style)
                GLES30.glUniform3f(uColor, c[0], c[1], c[2])
                val id = OutlineIds.encode(outlineKeys[piece.index], piece.side, piece.group, piece.kind, style == PieceStyle.SELECTED)
                GLES30.glUniform4f(
                    uId, (id ushr 24) / 255f, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f,
                )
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

    private companion object {
        const val TAG = "AnatomyGL"

        /** La unión de mitades saca algún vértice unas décimas fuera de la caja de su pieza. */
        const val BOX_PAD_MM = 0.5f

        // Posición: int16 normalizado (q / 32767) → (q + 32768) / 65535 dentro de la caja de la pieza.
        const val VERTEX_SHADER = """#version 300 es
uniform mat4 uMvp;
uniform mat4 uView;
uniform mat4 uModel;
uniform vec3 uMin;
uniform vec3 uSize;
uniform int uQuant;
uniform vec2 uWeld;
uniform float uSink;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
out vec3 vNormal;
out vec3 vPos;
out vec3 vEye;
const float WELD_REACH_MM = 5.5;
const float WELD_OVERLAP_MM = 0.3;
const float WELD_SHADE_MM = 45.0;
void main() {
    // uQuant = 1: vértice cuantizado del modelo; 0: ya en milímetros (músculo deformado en la CPU).
    vec3 p = (uQuant == 1) ? uMin + (aPos * 32767.0 + 32768.0) / 65535.0 * uSize : aPos;
    // Entre las mitades izquierda y derecha de un músculo queda una rendija de 1 a 5 mm por la que asomaba lo de detrás
    // como una línea en el centro del cuerpo. uWeld.x (+1 izquierda, -1 derecha, 0 nada) lleva ese borde al plano x = 0,
    // pasándose un poco para que se solapen. Es la misma malla en el dibujo y en el pase de elección.
    if (uWeld.x != 0.0 && uQuant == 1) {
        float side = p.x * uWeld.x;
        if (side > -WELD_OVERLAP_MM && side < WELD_REACH_MM) p.x = -WELD_OVERLAP_MM * uWeld.x;
    }
    vec3 n = aNormal;
    // Solo en reposo, como la unión. En los músculos del tronco (uWeld.y: -1 los de delante, +1 los de detrás) la normal
    // pasa a mirar de frente al llegar al centro: así las dos mitades tienen el mismo tono y no se marca un escalón.
    if (uWeld.y != 0.0 && uQuant == 1) n = mix(vec3(0.0, uWeld.y, 0.5 * n.z), n, smoothstep(0.0, WELD_SHADE_MM, abs(p.x)));
    vPos = p; // el reposo: las zonas teñidas siguen al hueso
    vec4 world = uModel * vec4(p, 1.0);
    vNormal = mat3(uView) * (mat3(uModel) * n); // la vista solo gira y desplaza
    vEye = (uView * world).xyz;
    gl_Position = uMvp * world;
    if (uSink > 0.0) {
        // La profundidad que tendría el mismo punto uSink mm más lejos de la cámara, en su mismo píxel.
        vec4 away = uMvp * (world + vec4(-uView[0][2], -uView[1][2], -uView[2][2], 0.0) * uSink);
        gl_Position.z = away.z / away.w * gl_Position.w;
    }
}
"""

        // Tres tonos de luz (fija a la vista) más un borde iluminado suave, sin brillos; las caras traseras se pintan como
        // las delanteras. La segunda salida son los `OutlineIds`; al dibujar en la ventana o al elegir, OpenGL la ignora.
        const val FRAGMENT_SHADER = """#version 300 es
precision highp float;
precision highp int;
uniform vec3 uColor;
uniform vec4 uId;
uniform int uFlat;
uniform vec4 uZone[$MAX_PAINTED_ZONES];
uniform vec3 uZoneColor[$MAX_PAINTED_ZONES];
uniform int uZoneMask;
in vec3 vNormal;
in vec3 vPos;
in vec3 vEye;
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outId;
void main() {
    outId = uId;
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
    vec3 toEye = normalize(-vEye);
    vec3 n = normalize(vNormal);
    if (dot(n, toEye) < 0.0) n = -n; // cara trasera
    float d = dot(n, normalize(vec3(-0.4, 0.6, 0.7)));
    float soft = max(fwidth(d), 0.03); // el paso de un tono a otro, sin dientes de sierra
    float tone = 0.66 + 0.16 * smoothstep(0.18 - soft, 0.18 + soft, d) + 0.18 * smoothstep(0.55 - soft, 0.55 + soft, d);
    float rim = pow(1.0 - clamp(dot(n, toEye), 0.0, 1.0), 3.0) * 0.25;
    outColor = vec4(base * tone + rim, 1.0);
}
"""
    }
}
