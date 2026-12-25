package com.estudiosgym.app.ui.anatomy

import android.opengl.EGL14
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.BodyLook
import com.estudiosgym.app.domain.anatomy.BodyPose
import com.estudiosgym.app.domain.anatomy.FLOATS_PER_JOINT
import com.estudiosgym.app.domain.anatomy.INFLUENCES
import com.estudiosgym.app.domain.anatomy.MAX_JOINTS
import com.estudiosgym.app.domain.anatomy.MAX_PAINTED_ZONES
import com.estudiosgym.app.domain.anatomy.Mat4
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.OrbitCamera
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PickIds
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.SEGMENT_INDEX_OFFSET
import com.estudiosgym.app.domain.anatomy.SEGMENT_WEIGHT_OFFSET
import com.estudiosgym.app.domain.anatomy.SceneState
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.SkinPaint
import com.estudiosgym.app.domain.anatomy.boneMatrices
import com.estudiosgym.app.domain.anatomy.pickId
import com.estudiosgym.app.domain.anatomy.shownLook
import com.estudiosgym.app.domain.anatomy.solveInto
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
 * Postura: con `scene.animation` el sombreador mueve cada vértice con la mezcla de cuaterniones duales de sus segmentos
 * (`uBones`, ver `solveInto`: el signo viene de la cadena del esqueleto y no se corrige). La CPU solo recalcula esos 22
 * movimientos cuando llega otra postura, y las cajas de las piezas para el recorte de la pasada de líneas ([SkinBoxes]). La
 * unión de las mitades y las zonas se calculan en el reposo, antes de mover, así que siguen al cuerpo. La elección al tocar
 * pinta lo mismo con el mismo sombreador. El bucle de dibujo no reserva memoria.
 *
 * Piel: con [look] en `SKIN` (el aspecto «Animación») y [skin] puesta, en lugar de los músculos y los huesos se dibuja su
 * única malla, que sigue las mismas posturas y se pinta por la posición en reposo ([SkinPaint]). La elección al tocar sigue
 * siendo sobre los músculos de debajo.
 *
 * Cabeza: en el aspecto Anatomía, con [head] puesta se dibuja en lugar del cráneo y la mandíbula, en tono hueso y con los
 * ojos de la piel; para el estilo, las líneas y el toque es el cráneo. Salvo que haya zonas teñidas en esos huesos.
 *
 * Material: con `scene.equipment`, [EquipmentRenderer] lo pinta después del cuerpo, en las mismas pasadas y con la misma profundidad.
 *
 * Estilo: la primera pasada pinta el cuerpo en el FBO de [OutlinePass] (color e identificadores) y la segunda lo lleva
 * a la ventana con las líneas. Si ese FBO no está disponible (o `linesEnabled` es falso, solo en depuración) se pinta
 * directamente en la ventana, sin líneas. `density` son los píxeles por dp: el grosor de las líneas va en dp.
 *
 * Todo lo público salvo [scene], [look], [skin], [head] y [background] se llama desde el hilo de OpenGL.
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

    /** Color de fondo RGB (0 a 1); la vista lo toma del tema para que el cuerpo parezca sobre la pantalla. */
    @Volatile var background: FloatArray = floatArrayOf(1f, 1f, 1f)

    /** El aspecto elegido; sin [skin] se dibuja siempre el de músculos. */
    @Volatile var look: BodyLook = BodyLook.MUSCLES

    /** La piel de `skin.bin`; se sube a la GPU la primera vez que se dibuja. */
    @Volatile var skin: AnatomyModel? = null

    private var skinMesh: GpuMesh? = null

    /** La cabeza de dibujo animado (`cartoonHead`), o `null` para el cráneo y la mandíbula del modelo. */
    @Volatile var head: AnatomyModel? = null

    private var headMesh: GpuMesh? = null
    private val skull = model.byId("skull_C")

    private val colors = PieceColorCache(model.pieces)
    private val outlineKeys = OutlineIds.lineKeys(model.pieces)
    private val outline = OutlinePass(density)
    private val equipment = EquipmentRenderer(FRAGMENT_SHADER)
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
    private var uBones = -1
    private var uSkinned = -1
    private var uWeld = -1
    private var uSink = -1
    private var uPaint = -1
    private var uShorts = -1
    private var uEye = -1
    private var uEyeShape = -1
    private var uEyeMaxY = -1
    private var uHemOrigin = -1
    private var uHemAxis = -1
    private var uHemWaist = -1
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

    // Postura: el movimiento de cada segmento para el sombreador y, para las cajas, el mismo como matriz.
    private val bones = FloatArray(model.skeleton.joints.size * FLOATS_PER_JOINT)
    private val boneBoxes = Array(model.skeleton.joints.size) { FloatArray(16) }
    private var solvedPose: BodyPose? = null
    private var poseIsValid = false
    private var badPoseLogged = false
    private val identity = Mat4.identity().m

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        // El contexto anterior (si lo hubo) ya no existe: todos los identificadores valen de nuevo desde cero.
        program = 0; vbo = 0; ibo = 0; pickFbo = 0; pickColor = 0; pickDepth = 0
        skinMesh = null
        headMesh = null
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
            uBones = GLES30.glGetUniformLocation(program, "uBones")
            uSkinned = GLES30.glGetUniformLocation(program, "uSkinned")
            uWeld = GLES30.glGetUniformLocation(program, "uWeld")
            uSink = GLES30.glGetUniformLocation(program, "uSink")
            uPaint = GLES30.glGetUniformLocation(program, "uPaint")
            uShorts = GLES30.glGetUniformLocation(program, "uShorts")
            uEye = GLES30.glGetUniformLocation(program, "uEye")
            uEyeShape = GLES30.glGetUniformLocation(program, "uEyeShape")
            uEyeMaxY = GLES30.glGetUniformLocation(program, "uEyeMaxY")
            uHemOrigin = GLES30.glGetUniformLocation(program, "uHemOrigin")
            uHemAxis = GLES30.glGetUniformLocation(program, "uHemAxis")
            uHemWaist = GLES30.glGetUniformLocation(program, "uHemWaist")
            upload()
            outline.onContextCreated()
            equipment.onContextCreated()
            GLES30.glDisable(GLES30.GL_DITHER) // con dither los colores planos del pase de elección no serían exactos
            GLES30.glEnable(GLES30.GL_DEPTH_TEST)
            GLES30.glDisable(GLES30.GL_CULL_FACE) // las láminas finas se ven por los dos lados
            GLES30.glEnableVertexAttribArray(0)
            GLES30.glEnableVertexAttribArray(1)
            GLES30.glEnableVertexAttribArray(2)
            GLES30.glEnableVertexAttribArray(3)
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
        val posed = preparePose(current.animation)
        val lines = linesEnabled && outline.begin(width, height, bg)
        GLES30.glUseProgram(program)
        val dressed = skinToDraw()
        val cartoon = if (dressed == null) headToDraw(current) else null
        if (dressed != null) drawSkin(dressed, viewProjection, posed) else drawPieces(current, viewProjection, flat = false, posed, cartoon)
        current.equipment?.let { equipment.draw(it, view, viewProjection, flat = false) }
        if (lines) {
            measureArea(current, posed, dressed, cartoon)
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
        // Se borra todo lo que este dibujador creó (modelo, programa, FBO de líneas y de elección): si el contexto
        // sigue siendo el actual, así la memoria de la GPU y del controlador se libera ya y no cuando se destruya el contexto.
        val current = EGL14.eglGetCurrentContext() != EGL14.EGL_NO_CONTEXT
        outline.release(contextIsCurrent = current)
        equipment.release(contextIsCurrent = current)
        if (current) {
            if (vbo != 0 || ibo != 0) GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
            if (program != 0) GLES30.glDeleteProgram(program)
            if (pickFbo != 0) GLES30.glDeleteFramebuffers(1, intArrayOf(pickFbo), 0)
            if (pickColor != 0 || pickDepth != 0) GLES30.glDeleteRenderbuffers(2, intArrayOf(pickColor, pickDepth), 0)
            skinMesh?.delete()
            headMesh?.delete()
        }
        skinMesh = null
        headMesh = null
        program = 0; vbo = 0; ibo = 0; pickFbo = 0; pickColor = 0; pickDepth = 0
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
        val posed = preparePose(current.animation)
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
        drawPieces(current, mvp, flat = true, posed, headToDraw(current))
        current.equipment?.let { equipment.draw(it, view, mvp, flat = true) }
        val pixel = pickPixel
        GLES30.glReadPixels(0, 0, 1, 1, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, pixel)
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)

        val rgb = ((pixel.get(0).toInt() and 0xFF) shl 16) or
            ((pixel.get(1).toInt() and 0xFF) shl 8) or (pixel.get(2).toInt() and 0xFF)
        return PickIds.decode(rgb)?.let { model.pieces.getOrNull(it) }
    }

    private fun isDrawn(piece: Piece, current: SceneState): Boolean =
        piece.indexCount != 0 && current.styles.getOrNull(piece.index) != PieceStyle.HIDDEN

    /** Deja en [area] el trozo de ventana que ocupa lo que se acaba de dibujar, con el margen de las líneas. */
    private fun measureArea(current: SceneState, posed: Boolean, dressed: GpuMesh?, cartoon: GpuMesh?) {
        area.reset()
        if (dressed != null) {
            addBounds(dressed.model, 0, posed, extraPad = 0f)
        } else {
            val pieces = model.pieces
            for (i in 0 until pieces.size) {
                if (isDrawn(pieces[i], current) && !(cartoon != null && isUnderHead(pieces[i]))) addBounds(model, i, posed, if (weldSides[i] != 0f) PieceShaping.WELD_REACH_MM else 0f)
            }
            if (cartoon != null) addBounds(cartoon.model, 0, posed, extraPad = 0f)
        }
        current.equipment?.let { equipment.addBounds(it, area, view, viewProjection) }
        area.finish(width, height, outlineMargin)
    }

    /** Añade a [area] la pieza `i` de `mesh`, en reposo o movida con los [bones]. */
    private fun addBounds(mesh: AnatomyModel, i: Int, posed: Boolean, extraPad: Float) {
        if (!posed) {
            val a = mesh.pieces[i].min
            val b = mesh.pieces[i].max
            area.add(viewProjection, identity, a.x - BOX_PAD_MM, a.y - BOX_PAD_MM, a.z - BOX_PAD_MM, b.x + BOX_PAD_MM, b.y + BOX_PAD_MM, b.z + BOX_PAD_MM)
            return
        }
        val boxes = mesh.skinBoxes
        // La caja de un segmento no tiene por qué llegar al centro: la unión puede sacar un vértice todo lo que alcanza.
        val pad = BOX_PAD_MM + boxes.bulge(i, bones) + extraPad
        for (k in 0 until boxes.count(i)) {
            area.add(
                viewProjection, boneBoxes[boxes.segment(i, k)],
                boxes.edge(i, k, 0) - pad, boxes.edge(i, k, 1) - pad, boxes.edge(i, k, 2) - pad,
                boxes.edge(i, k, 3) + pad, boxes.edge(i, k, 4) + pad, boxes.edge(i, k, 5) + pad,
            )
        }
    }

    /** La malla de piel lista para dibujar, o `null` si toca dibujar los músculos. */
    private fun skinToDraw(): GpuMesh? {
        val wanted = skin
        if (shownLook(look, wanted) != BodyLook.SKIN || wanted == null) return null
        val mesh = skinMesh?.takeIf { it.model === wanted } ?: GpuMesh(wanted).also { skinMesh?.delete(); skinMesh = it }
        return mesh.takeIf { it.upload() }
    }

    /** La cabeza lista para dibujar, o `null` si toca el cráneo (no la hay, o la ficha tiñe una zona en esos huesos). */
    private fun headToDraw(current: SceneState): GpuMesh? {
        val wanted = head
        if (wanted == null || skull == null || !isDrawn(skull, current)) return null
        val zones = current.zones
        for (i in 0 until zones.size) if (zones[i].pieceId in HEAD_BONES) return null
        val mesh = headMesh?.takeIf { it.model === wanted } ?: GpuMesh(wanted).also { headMesh?.delete(); headMesh = it }
        return mesh.takeIf { it.upload() }
    }

    private fun isUnderHead(piece: Piece) = piece.id in HEAD_BONES

    /** La cabeza de dibujo, con el estilo, el color, el identificador y las líneas del cráneo. */
    private fun drawHead(mesh: GpuMesh, current: SceneState, flat: Boolean) {
        val bone = skull ?: return
        val paint = mesh.model.paint ?: return
        val style = current.styles.getOrNull(bone.index) ?: PieceStyle.NORMAL
        if (!flat) setPaint(PAINT_HEAD, paint)
        setPieceColor(bone, style, flat)
        GLES30.glUniform1i(uZoneMask, 0)
        GLES30.glUniform2f(uWeld, 0f, 0f)
        GLES30.glUniform1f(uSink, 0f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.ibo)
        drawMesh(mesh.model.pieces[0], mesh.model.vertexStride)
        GLES30.glUniform1i(uPaint, PAINT_PLAIN)
    }

    /** El color y los `OutlineIds` de una pieza; en el pase de elección, solo su identificador como color. */
    private fun setPieceColor(piece: Piece, style: PieceStyle, flat: Boolean) {
        if (flat) {
            val id = pickId(piece) // 0 en el cuerpo base: tapa, pero no se elige
            GLES30.glUniform3f(uColor, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f)
        } else {
            val c = colors.color(piece, style)
            GLES30.glUniform3f(uColor, c[0], c[1], c[2])
            val id = OutlineIds.encode(outlineKeys[piece.index], piece.side, piece.group, piece.kind, style == PieceStyle.SELECTED)
            GLES30.glUniform4f(uId, (id ushr 24) / 255f, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f)
        }
    }

    /** La piel: una sola pieza, sin zonas ni resaltados, pintada por la posición en reposo. */
    private fun drawSkin(mesh: GpuMesh, mvp: FloatArray, posed: Boolean) {
        val piece = mesh.model.pieces[0]
        val paint = mesh.model.paint ?: return
        setFrame(mvp, flat = false, posed)
        setPaint(PAINT_SKIN, paint)
        GLES30.glUniform3f(uColor, paint.skin[0], paint.skin[1], paint.skin[2])
        val id = OutlineIds.encode(1, Side.CENTER, null, piece.kind, selected = false)
        GLES30.glUniform4f(uId, (id ushr 24) / 255f, ((id shr 16) and 0xFF) / 255f, ((id shr 8) and 0xFF) / 255f, (id and 0xFF) / 255f)
        GLES30.glUniform1i(uZoneMask, 0)
        GLES30.glUniform2f(uWeld, 0f, 0f)
        GLES30.glUniform1f(uSink, 0f)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, mesh.vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.ibo)
        drawMesh(piece, mesh.model.vertexStride)
        GLES30.glUniform1i(uPaint, PAINT_PLAIN)
    }

    private fun setPaint(mode: Int, paint: SkinPaint) {
        GLES30.glUniform1i(uPaint, mode)
        GLES30.glUniform3f(uShorts, paint.shorts[0], paint.shorts[1], paint.shorts[2])
        GLES30.glUniform3f(uEye, paint.eye[0], paint.eye[1], paint.eye[2])
        GLES30.glUniform4f(uEyeShape, paint.eyeCenterXZ[0], paint.eyeCenterXZ[1], paint.eyeRadiiXZ[0], paint.eyeRadiiXZ[1])
        GLES30.glUniform1f(uEyeMaxY, paint.eyeMaxY)
        GLES30.glUniform3f(uHemOrigin, paint.hemOrigin[0], paint.hemOrigin[1], paint.hemOrigin[2])
        GLES30.glUniform3f(uHemAxis, paint.hemAxis[0], paint.hemAxis[1], paint.hemAxis[2])
        GLES30.glUniform4f(uHemWaist, paint.hemMm, paint.waistZ, paint.waistSlopeY, paint.waistY0)
    }

    /** Lo que vale para todo lo que se dibuja en una pasada: las matrices y la postura. */
    private fun setFrame(mvp: FloatArray, flat: Boolean, posed: Boolean) {
        GLES30.glUniformMatrix4fv(uMvp, 1, false, mvp, 0)
        GLES30.glUniformMatrix4fv(uView, 1, false, view, 0)
        GLES30.glUniform1i(uFlat, if (flat) 1 else 0)
        GLES30.glUniform1i(uSkinned, if (posed) 1 else 0)
        if (posed) GLES30.glUniform4fv(uBones, bones.size / 4, bones, 0)
    }

    /** Los punteros de atributos y los triángulos de una pieza, con sus búferes ya puestos. */
    private fun drawMesh(piece: Piece, stride: Int) {
        // Posición: int16 ×3 normalizados al inicio del vértice; normal: int8 ×3 normalizados a los 6 bytes; después, los
        // segmentos que lo mueven (enteros) y sus pesos (0 a 255 → 0 a 1).
        val at = piece.vertexOffset
        GLES30.glUniform3f(uMin, piece.min.x, piece.min.y, piece.min.z)
        GLES30.glUniform3f(uSize, piece.max.x - piece.min.x, piece.max.y - piece.min.y, piece.max.z - piece.min.z)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_SHORT, true, stride, at)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_BYTE, true, stride, at + 6)
        GLES30.glVertexAttribIPointer(2, INFLUENCES, GLES30.GL_UNSIGNED_BYTE, stride, at + SEGMENT_INDEX_OFFSET)
        GLES30.glVertexAttribPointer(3, INFLUENCES, GLES30.GL_UNSIGNED_BYTE, true, stride, at + SEGMENT_WEIGHT_OFFSET)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, piece.indexCount, GLES30.GL_UNSIGNED_SHORT, piece.indexOffset)
    }

    /**
     * Deja [bones] listos para `pose` (solo si es otra: girar la cámara no los recalcula). `false` = se dibuja en reposo, porque
     * no hay postura o porque nombra una articulación que el esqueleto no tiene (queda en el registro una vez).
     */
    private fun preparePose(pose: BodyPose?): Boolean {
        if (pose == null) return false
        if (pose === solvedPose) return poseIsValid
        solvedPose = pose
        poseIsValid = try {
            model.skeleton.solveInto(pose, bones)
            boneMatrices(bones, boneBoxes)
            true
        } catch (e: IllegalArgumentException) {
            if (!badPoseLogged) Log.e(TAG, "postura que no se puede dibujar: ${e.message}")
            badPoseLogged = true
            false
        }
        return poseIsValid
    }

    /** Pinta todas las piezas no ocultas; `flat` usa el color de identificador en vez de color y luz, y `posed`, los [bones]. */
    private fun drawPieces(current: SceneState, mvp: FloatArray, flat: Boolean, posed: Boolean, cartoon: GpuMesh?) {
        val styles = current.styles
        prepareZones(current.zones)
        val paint = paintsZones && !flat
        setFrame(mvp, flat, posed)
        GLES30.glUniform1i(uPaint, PAINT_PLAIN)
        if (paint) {
            GLES30.glUniform4fv(uZone, MAX_PAINTED_ZONES, zoneCenters, 0)
            GLES30.glUniform3fv(uZoneColor, MAX_PAINTED_ZONES, zoneColors, 0)
        }

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        val stride = model.vertexStride
        val pieces = model.pieces
        for (i in 0 until pieces.size) { // por índice: un iterador asignaría memoria en cada cuadro
            val piece = pieces[i]
            if (!isDrawn(piece, current) || (cartoon != null && isUnderHead(piece))) continue
            val style = styles.getOrNull(piece.index) ?: PieceStyle.NORMAL
            GLES30.glUniform2f(uWeld, weldSides[piece.index], weldNormals[piece.index])
            val sink = PieceShaping.drawnSinkMm(sinks[piece.index], style, paintsZones, pieceZoneMasks[piece.index] != 0)
            GLES30.glUniform1f(uSink, sink)
            GLES30.glUniform1i(uZoneMask, if (paint) pieceZoneMasks[piece.index] else 0)
            setPieceColor(piece, style, flat)
            drawMesh(piece, stride)
        }
        if (cartoon != null) drawHead(cartoon, current, flat)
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
        val mesh = GpuMesh(model)
        val stored = mesh.upload()
        vbo = mesh.vbo
        ibo = mesh.ibo
        check(stored) { "la GPU no pudo guardar el modelo" }
    }

    /** Los búferes de un modelo en la GPU; valen mientras viva el contexto en el que se subieron. */
    private class GpuMesh(val model: AnatomyModel) {
        var vbo = 0
            private set
        var ibo = 0
            private set
        private var broken = false

        /** Sube los vértices y los índices si aún no están. `false` = no hubo sitio (no se reintenta en este contexto). */
        fun upload(): Boolean {
            if (broken) return false
            if (vbo != 0) return true
            repeat(8) { GLES30.glGetError() } // errores anteriores, que no son de esta subida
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
            if (error != GLES30.GL_NO_ERROR) {
                Log.e(TAG, "la GPU no pudo guardar un modelo (error $error)")
                broken = true
            }
            return !broken
        }

        fun delete() {
            if (vbo != 0) GLES30.glDeleteBuffers(2, intArrayOf(vbo, ibo), 0)
            vbo = 0; ibo = 0
        }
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

        /** Qué pinta el sombreador de fragmentos (`uPaint`): el color de la pieza o la piel. */
        const val PAINT_PLAIN = 0
        const val PAINT_SKIN = 1
        const val PAINT_HEAD = 2

        /** Los huesos que tapa la cabeza de dibujo animado. */
        val HEAD_BONES = setOf("skull_C", "mandible_C")

        /** La unión de mitades saca algún vértice unas décimas fuera de la caja de su pieza. */
        const val BOX_PAD_MM = 0.5f

        // Posición: int16 normalizado (q / 32767) → (q + 32768) / 65535 dentro de la caja de la pieza.
        const val VERTEX_SHADER = """#version 300 es
uniform mat4 uMvp;
uniform mat4 uView;
uniform vec3 uMin;
uniform vec3 uSize;
uniform vec2 uWeld;
uniform float uSink;
uniform int uSkinned;
uniform vec4 uBones[${2 * MAX_JOINTS}];
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in uvec4 aSegments;
layout(location = 3) in vec4 aWeights;
out vec3 vNormal;
out vec3 vPos;
out vec3 vEye;
const float WELD_REACH_MM = ${PieceShaping.WELD_REACH_MM};
const float WELD_OVERLAP_MM = ${PieceShaping.WELD_OVERLAP_MM};
const float WELD_SHADE_MM = ${PieceShaping.WELD_SHADE_MM};
void main() {
    vec3 p = uMin + (aPos * 32767.0 + 32768.0) / 65535.0 * uSize;
    // Entre las mitades izquierda y derecha de un músculo queda una rendija de 1 a 5 mm por la que asomaba lo de detrás
    // como una línea en el centro del cuerpo. uWeld.x (+1 izquierda, -1 derecha, 0 nada) lleva ese borde al plano x = 0,
    // pasándose un poco para que se solapen. Es la misma malla en el dibujo y en el pase de elección.
    if (uWeld.x != 0.0) {
        float side = p.x * uWeld.x;
        if (side > -WELD_OVERLAP_MM && side < WELD_REACH_MM) p.x = -WELD_OVERLAP_MM * uWeld.x;
    }
    vec3 n = aNormal;
    // En los músculos del tronco (uWeld.y: -1 los de delante, +1 los de detrás) la normal pasa a mirar de frente al llegar al
    // centro: así las dos mitades tienen el mismo tono y no se marca un escalón. Las dos cosas van en el reposo, antes de mover.
    if (uWeld.y != 0.0) n = mix(vec3(0.0, uWeld.y, 0.5 * n.z), n, smoothstep(0.0, WELD_SHADE_MM, abs(p.x)));
    vPos = p; // el reposo: las zonas teñidas siguen al hueso
    if (uSkinned == 1) {
        // Mezcla de cuaterniones duales, como skinVertex: se suman tal cual, sin corregir el signo (lo trae la cadena).
        vec4 real = vec4(0.0);
        vec4 dual = vec4(0.0);
        for (int k = 0; k < 4; k++) {
            int at = 2 * int(aSegments[k]);
            real += aWeights[k] * uBones[at];
            dual += aWeights[k] * uBones[at + 1];
        }
        float size = length(real);
        if (size < 1e-4) {
            // Se anulan entre sí (dos segmentos girados 360° uno respecto a otro): manda el de más peso, como en `blend`.
            int top = 0;
            for (int k = 1; k < 4; k++) if (aWeights[k] > aWeights[top]) top = k;
            real = uBones[2 * int(aSegments[top])];
            dual = uBones[2 * int(aSegments[top]) + 1];
            size = 1.0;
        }
        real /= size;
        dual /= size;
        p += 2.0 * (cross(real.xyz, cross(real.xyz, p) + real.w * p) + real.w * dual.xyz - dual.w * real.xyz + cross(real.xyz, dual.xyz));
        n += 2.0 * cross(real.xyz, cross(real.xyz, n) + real.w * n);
    }
    vec4 world = vec4(p, 1.0);
    vNormal = mat3(uView) * n; // la vista solo gira y desplaza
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
uniform int uPaint;
uniform vec3 uShorts;
uniform vec3 uEye;
uniform vec4 uEyeShape; // centro |x|, z y radios
uniform float uEyeMaxY;
uniform vec3 uHemOrigin;
uniform vec3 uHemAxis;
uniform vec4 uHemWaist; // bajo del pantalón (mm a lo largo del muslo), cintura z, su pendiente con y, y de referencia
in vec3 vNormal;
in vec3 vPos;
in vec3 vEye;
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outId;

// 1 dentro (d < 0) y 0 fuera, con el borde de un píxel.
float within(float d) {
    float w = max(fwidth(d), 1e-4);
    return 1.0 - smoothstep(-w, w, d);
}

// La piel: colores por la posición EN REPOSO (ver SkinPaint) y luz suave, sin tonos planos.
vec3 skinColor() {
    vec3 n = normalize(vNormal), v = normalize(-vEye), l = normalize(vec3(-0.45, 0.65, 0.65));
    vec3 p = vec3(abs(vPos.x), vPos.yz);
    float eye = within(length((p.xz - uEyeShape.xy) / uEyeShape.zw) - 1.0) * step(p.y, uEyeMaxY);
    float hem = dot(p - uHemOrigin, uHemAxis) - uHemWaist.x;
    float waist = p.z - (uHemWaist.y + uHemWaist.z * (p.y - uHemWaist.w));
    float shorts = within(max(hem, waist));
    // La mano en reposo cuelga al lado del muslo: el pantalón no llega tan afuera, ni más abajo de la rodilla.
    if (p.z <= 560.0 || p.x >= 176.0 + 0.15 * (936.0 - p.z)) shorts = 0.0;
    vec3 base = mix(uColor, uShorts, shorts);
    float wrapped = clamp((dot(n, l) + 0.45) / 1.45, 0.0, 1.0);
    float sky = 0.5 + 0.5 * n.y;
    float t = smoothstep(0.0, 0.95, wrapped);
    float nv = dot(n, v);
    float fresnel = (1.0 - max(nv, 0.0)) * (1.0 - smoothstep(0.0, 0.25, -nv));
    vec3 c = base * mix(vec3(0.56, 0.42, 0.46), vec3(1.04, 1.03, 1.02), t) * (0.90 + 0.14 * sky);
    c += pow(fresnel, 3.0) * (0.10 + 0.16 * sky) * vec3(1.0, 0.86, 0.76);
    c += pow(max(dot(n, normalize(l + v)), 0.0), 24.0) * (0.07 - 0.03 * shorts);
    return mix(c, uEye * (0.90 + 0.10 * t), eye); // los ojos casi no cogen sombra
}

void main() {
    outId = uId;
    if (uFlat == 1) {
        outColor = vec4(uColor, 1.0);
        return;
    }
    if (uPaint == $PAINT_SKIN) {
        outColor = vec4(skinColor(), 1.0);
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
    float soft = max(fwidth(d), 0.12); // paso suave: con un corte duro, cualquier bulto pequeño salía como una mancha
    float tone = 0.66 + 0.16 * smoothstep(0.18 - soft, 0.18 + soft, d) + 0.18 * smoothstep(0.55 - soft, 0.55 + soft, d);
    float rim = pow(1.0 - clamp(dot(n, toEye), 0.0, 1.0), 3.0) * 0.25;
    vec3 color = base * tone + rim;
    if (uPaint == $PAINT_HEAD) {
        // Los ojos de la piel, con un borde de tinta: el blanco sobre el hueso casi no se distingue.
        vec3 p = vec3(abs(vPos.x), vPos.yz);
        float d = length((p.xz - uEyeShape.xy) / uEyeShape.zw) - 1.0;
        float front = step(p.y, uEyeMaxY);
        color = mix(color, vec3(0.23, 0.17, 0.17), within(d - 0.14) * front);
        color = mix(color, uEye, within(d) * front);
    }
    outColor = vec4(color, 1.0);
}
"""
    }
}
