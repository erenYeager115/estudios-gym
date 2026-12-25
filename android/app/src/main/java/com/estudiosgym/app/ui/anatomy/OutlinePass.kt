package com.estudiosgym.app.ui.anatomy

import android.opengl.GLES30
import android.util.Log
import com.estudiosgym.app.domain.anatomy.MuscleGroup
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.Side
import kotlin.math.ceil

/**
 * Lo que la primera pasada guarda por píxel para dibujar las líneas, en RGBA8 (`0xRRGGBBAA`):
 * - **R+G, clave de línea** (16 bits, 1…65 535; 0 = fondo). No es el índice de la pieza: las dos mitades de un mismo
 *   músculo o hueso (`_L` y `_R`) comparten clave, para que no salga una línea en el centro del cuerpo.
 * - **B, grupo:** 0 fondo, 1 hueso, 2 cuerpo base, 3 + `ordinal` el grupo muscular, 255 material de gimnasio.
 * - **A, lado y selección:** `1 + ordinal` del lado en los dos bits bajos y [SELECTED_BIT] si la pieza está elegida. El
 *   lado sirve para saber que un salto de profundidad cruza el centro (no se pinta) y no es un pliegue de una mitad.
 */
internal object OutlineIds {
    const val MAX_KEY = 0xFFFF
    const val BACKGROUND = 0
    const val BONE = 1
    const val BASE = 2
    const val FIRST_MUSCLE_GROUP = 3
    const val SELECTED_BIT = 4
    const val EQUIPMENT = 0xFF
    const val SKIN = 0xFE

    fun encode(lineKey: Int, side: Side, group: MuscleGroup?, kind: PieceKind, selected: Boolean): Int {
        require(lineKey in 1..MAX_KEY) { "clave de línea fuera de rango: $lineKey" }
        val g = when (kind) {
            PieceKind.BONE -> BONE
            PieceKind.BASE -> BASE
            PieceKind.SKIN -> SKIN
            PieceKind.MUSCLE -> FIRST_MUSCLE_GROUP + requireNotNull(group) { "músculo sin grupo" }.ordinal
        }
        val flags = 1 + side.ordinal + if (selected) SELECTED_BIT else 0
        return (lineKey shl 16) or (g shl 8) or flags
    }

    /** La pieza de material número `index` de la escena: contorno grueso contra todo lo demás, también contra otra pieza. */
    fun encodeEquipment(index: Int): Int = ((MAX_KEY - index) shl 16) or (EQUIPMENT shl 8) or (1 + Side.CENTER.ordinal)

    /** Clave de línea, o `null` si es el fondo. */
    fun decodeKey(rgba: Int): Int? = (rgba ushr 16).takeIf { it != 0 }

    fun decodeGroup(rgba: Int): Int = (rgba ushr 8) and 0xFF

    fun decodeSide(rgba: Int): Side? = Side.entries.getOrNull((rgba and 3) - 1)

    fun isSelected(rgba: Int): Boolean = rgba and SELECTED_BIT != 0

    /** La clave de línea de cada pieza, en su orden: la misma para los dos lados (`_L`, `_R`) de una estructura. */
    fun lineKeys(pieces: List<Piece>): IntArray {
        val known = HashMap<String, Int>()
        return IntArray(pieces.size) { i ->
            val id = pieces[i].id
            val name = if (id.endsWith("_L") || id.endsWith("_R") || id.endsWith("_C")) id.dropLast(2) else id
            known.getOrPut(name) { known.size + 1 }
        }
    }
}

/**
 * Las líneas del cuerpo, en pantalla (§4.1.3 del diseño). La primera pasada dibuja en un FBO con el color ya sombreado
 * (`COLOR_ATTACHMENT0`), los [OutlineIds] (`COLOR_ATTACHMENT1`) y la profundidad en una textura. [finish] hace lo demás:
 * una limpieza a otro FBO igual (quita las motas donde una pieza asoma por otra y los pelos de un píxel) y las líneas,
 * que se pintan en la ventana sobre ese color, con el grosor en dp.
 *
 * Todo se llama desde el hilo de OpenGL. Las texturas se rehacen solo si cambia el tamaño. Si algo no se puede crear
 * (FBO incompleto, sin memoria, sombreador que no compila), [begin] devuelve `false` y el dibujador pinta directo en la
 * ventana, sin líneas; el aviso queda una sola vez en el registro.
 */
internal class OutlinePass(private val density: Float) {
    private var program = 0
    private var emptyVao = 0
    private var cleanProgram = 0
    private var uReach = -1
    private val fbos = IntArray(2) // primera pasada y limpieza
    private val textures = IntArray(5) // de la primera: color, identificadores, profundidad; de la limpieza: color, identificadores
    private var width = 0
    private var height = 0
    private var broken = false

    private var uDensity = -1
    private var uDepth = -1

    private val clearColor = floatArrayOf(0f, 0f, 0f, 1f)
    private val clearIds = FloatArray(4)
    private val clearDepth = floatArrayOf(1f)
    private val depthScratch = FloatArray(2)

    /** Tras crearse un contexto: lo del anterior ya no existe. */
    fun onContextCreated() {
        forget()
        broken = false
        try {
            program = GlPrograms.build(VERTEX_SHADER, FRAGMENT_SHADER)
            uDensity = GLES30.glGetUniformLocation(program, "uDensity")
            uDepth = GLES30.glGetUniformLocation(program, "uDepth")
            cleanProgram = GlPrograms.build(VERTEX_SHADER, CLEAN_SHADER)
            uReach = GLES30.glGetUniformLocation(cleanProgram, "uReach")
            for (p in intArrayOf(cleanProgram, program)) {
                GLES30.glUseProgram(p)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(p, "uColorTex"), 0)
                GLES30.glUniform1i(GLES30.glGetUniformLocation(p, "uIdTex"), 1)
            }
            GLES30.glUniform1i(GLES30.glGetUniformLocation(program, "uDepthTex"), 2)
            GLES30.glUseProgram(0)
            // Un VAO sin atributos: el triángulo de pantalla no debe leer los punteros que dejó el cuerpo.
            val ids = IntArray(1)
            GLES30.glGenVertexArrays(1, ids, 0)
            emptyVao = ids[0]
        } catch (e: IllegalStateException) {
            giveUp(e.message ?: "no se pudo crear el programa")
        }
    }

    /** Prepara el FBO (con el fondo `background`) para la primera pasada. `false` = no hay líneas: dibuja en la ventana. */
    fun begin(width: Int, height: Int, background: FloatArray): Boolean {
        if (broken || program == 0 || !ensureTarget(width, height)) return false
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbos[0])
        GLES30.glViewport(0, 0, width, height)
        for (i in 0..2) clearColor[i] = background[i]
        GLES30.glClearBufferfv(GLES30.GL_COLOR, 0, clearColor, 0)
        GLES30.glClearBufferfv(GLES30.GL_COLOR, 1, clearIds, 0)
        GLES30.glClearBufferfv(GLES30.GL_DEPTH, 0, clearDepth, 0)
        return true
    }

    /**
     * Limpieza y líneas: de las texturas a la ventana. `view` y `viewProjection` son las matrices de la primera pasada.
     * Las dos pasadas se recortan a `area`, el rectángulo del cuerpo con el margen [reachPixels]; fuera queda el fondo con
     * el que ya se borró la ventana en este cuadro (y el FBO de limpieza, aquí), así que no quedan restos del anterior.
     */
    fun finish(view: FloatArray, viewProjection: FloatArray, area: ScreenBounds) {
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbos[1])
        GLES30.glClearBufferfv(GLES30.GL_COLOR, 0, clearColor, 0)
        GLES30.glClearBufferfv(GLES30.GL_COLOR, 1, clearIds, 0)
        if (area.isEmpty) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
            return
        }
        GLES30.glDisable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_SCISSOR_TEST)
        GLES30.glScissor(area.x, area.y, area.width, area.height)
        GLES30.glBindVertexArray(emptyVao)

        GLES30.glUseProgram(cleanProgram)
        GLES30.glUniform1i(uReach, maxOf(1, Math.round(density)))
        bindTexture(0, textures[0])
        bindTexture(1, textures[1])
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        GLES30.glViewport(0, 0, width, height)
        GLES30.glUseProgram(program)
        depthCoefficients(view, viewProjection, depthScratch)
        GLES30.glUniform1f(uDensity, density)
        GLES30.glUniform2f(uDepth, depthScratch[0], depthScratch[1])
        bindTexture(0, textures[3])
        bindTexture(1, textures[4])
        bindTexture(2, textures[2])
        GLES30.glDrawArrays(GLES30.GL_TRIANGLES, 0, 3)
        GLES30.glBindVertexArray(0)
        GLES30.glDisable(GLES30.GL_SCISSOR_TEST) // los borrados y el pase de elección van sin recorte
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        // Sin texturas enlazadas: la primera pasada del cuadro siguiente escribe en ellas.
        for (unit in 0..2) bindTexture(unit, 0)
    }

    private fun bindTexture(unit: Int, texture: Int) {
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0 + unit)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texture)
    }

    /** Borra todo lo creado; con `contextIsCurrent = false` solo olvida los identificadores. */
    fun release(contextIsCurrent: Boolean) {
        if (contextIsCurrent) {
            deleteTarget()
            if (program != 0) GLES30.glDeleteProgram(program)
            if (cleanProgram != 0) GLES30.glDeleteProgram(cleanProgram)
            if (emptyVao != 0) GLES30.glDeleteVertexArrays(1, intArrayOf(emptyVao), 0)
        }
        forget()
    }

    private fun forget() {
        program = 0; cleanProgram = 0; emptyVao = 0; width = 0; height = 0
        fbos.fill(0)
        textures.fill(0)
    }

    private fun deleteTarget() {
        GLES30.glDeleteFramebuffers(fbos.size, fbos, 0) // los ceros se ignoran
        GLES30.glDeleteTextures(textures.size, textures, 0)
        width = 0; height = 0
        fbos.fill(0)
        textures.fill(0)
    }

    private fun ensureTarget(width: Int, height: Int): Boolean {
        if (fbos[0] != 0 && width == this.width && height == this.height) return true
        deleteTarget()
        repeat(8) { GLES30.glGetError() } // errores anteriores, que no son de este FBO (sin bucle: un contexto roto no deja de darlos)
        GLES30.glGenTextures(textures.size, textures, 0)
        for (i in textures.indices) {
            GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, textures[i])
            GLES30.glTexStorage2D(
                GLES30.GL_TEXTURE_2D, 1, if (i == 2) GLES30.GL_DEPTH_COMPONENT24 else GLES30.GL_RGBA8, width, height,
            )
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_NEAREST)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
            GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        }
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        GLES30.glGenFramebuffers(fbos.size, fbos, 0)
        val attachments = intArrayOf(GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_COLOR_ATTACHMENT1, GLES30.GL_DEPTH_ATTACHMENT)
        var status = GLES30.GL_FRAMEBUFFER_COMPLETE
        for (target in fbos.indices) {
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbos[target])
            for (i in 0 until 3 - target) { // la limpieza no lleva profundidad
                GLES30.glFramebufferTexture2D(GLES30.GL_FRAMEBUFFER, attachments[i], GLES30.GL_TEXTURE_2D, textures[target * 3 + i], 0)
            }
            GLES30.glDrawBuffers(2, attachments, 0)
            if (status == GLES30.GL_FRAMEBUFFER_COMPLETE) status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
        }
        val error = GLES30.glGetError()
        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, 0)
        if (status != GLES30.GL_FRAMEBUFFER_COMPLETE || error != GLES30.GL_NO_ERROR) {
            deleteTarget()
            giveUp("FBO de $width×$height no disponible (estado $status, error $error)")
            return false
        }
        this.width = width
        this.height = height
        return true
    }

    private fun giveUp(reason: String) {
        broken = true // hasta el siguiente contexto: no se reintenta (ni se avisa) en cada cuadro
        Log.w(TAG, "el cuerpo se dibuja sin líneas: $reason")
    }

    companion object {
        private const val TAG = "AnatomyGL"
        private const val THICK_DP = 2.0f
        private const val SOFT_PX = 0.75f

        /** Cuántos píxeles puede salirse una línea del cuerpo que rodea (con uno de sobra por el redondeo). */
        fun reachPixels(density: Float): Int = ceil(THICK_DP * density / 2 + SOFT_PX + 0.5f).toInt() + 1

        /**
         * Los dos números (`out[0]`, `out[1]`) con los que la profundidad de ventana `d` (0 a 1) vuelve a ser distancia a la
         * cámara en milímetros: `out[1] / (2·d − 1 + out[0])`. Salen de las propias matrices de la cámara, así que valen
         * para cualquier plano cercano y lejano.
         */
        fun depthCoefficients(view: FloatArray, viewProjection: FloatArray, out: FloatArray) {
            // Fila z de proyección·vista = a · (fila z de la vista) + (0, 0, 0, b); la fila z de la vista es unitaria.
            val a = viewProjection[2] * view[2] + viewProjection[6] * view[6] + viewProjection[10] * view[10]
            out[0] = a
            out[1] = viewProjection[14] - a * view[14]
        }

        // Un triángulo que cubre la pantalla, sin búfer de vértices.
        private const val VERTEX_SHADER = """#version 300 es
void main() {
    vec2 p = vec2(gl_VertexID == 1 ? 3.0 : -1.0, gl_VertexID == 2 ? 3.0 : -1.0);
    gl_Position = vec4(p, 0.0, 1.0);
}
"""

        // Limpieza. Identificadores: un píxel rodeado por otra pieza (la misma a los dos lados en 3 de 4 direcciones, a uReach
        // píxeles) es una mota o una tira de menos de 2·uReach de ancho y pasa a ser de ella. Color: mediana de 3×3, que quita
        // pelos de un píxel y respeta los bordes. Un píxel de fondo solo cambia si está rodeado del todo (un agujerito): así la
        // silueta no se toca.
        private const val CLEAN_SHADER = """#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
uniform sampler2D uColorTex;
uniform sampler2D uIdTex;
uniform int uReach;
layout(location = 0) out vec4 outColor;
layout(location = 1) out vec4 outId;

#define SORT(a, b) t = a; a = min(t, b); b = max(t, b);

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(uIdTex, 0) - 1;
    outId = texelFetch(uIdTex, at, 0);
    // Un cable o una barra lejos de la cámara miden menos que una mota: el material no se limpia.
    bool equipment = outId.b == 1.0;
    ivec2 axes[4] = ivec2[4](ivec2(1, 0), ivec2(0, 1), ivec2(1, 1), ivec2(1, -1));
    vec4 around = vec4(0.0);
    ivec2 from = at;
    int votes = 0;
    for (int i = 0; i < 4; i++) {
        // En diagonal, los mismos píxeles de distancia más o menos.
        ivec2 d = i < 2 ? axes[i] * uReach : axes[i] * max(1, (uReach * 5 + 3) / 7);
        ivec2 pa = clamp(at + d, ivec2(0), last);
        vec4 a = texelFetch(uIdTex, pa, 0);
        vec4 b = texelFetch(uIdTex, clamp(at - d, ivec2(0), last), 0);
        // Mismas clave y grupo a los dos lados (el lado del cuerpo puede cambiar) y distintas de las de este píxel.
        if (a.a == 0.0 || a.rgb != b.rgb || a.rgb == outId.rgb) continue;
        if (votes > 0 && a.rgb != around.rgb) continue;
        around = a;
        from = pa;
        votes++;
    }
    bool background = outId.a == 0.0;
    if (!equipment && votes >= (background ? 4 : 3)) {
        outId = around;
        outColor = texelFetch(uColorTex, from, 0);
        return;
    }
    vec4 center = texelFetch(uColorTex, at, 0);
    if (background) {
        outColor = center;
        return;
    }
    vec3 v[9];
    for (int i = 0; i < 9; i++) {
        v[i] = center.rgb;
        if (i == 4) continue;
        ivec2 p = clamp(at + ivec2(i % 3 - 1, i / 3 - 1), ivec2(0), last);
        // Lo que no es de esta pieza no entra en la mediana.
        if (texelFetch(uIdTex, p, 0).rgb == outId.rgb) v[i] = texelFetch(uColorTex, p, 0).rgb;
    }
    vec3 t;
    SORT(v[1], v[2]) SORT(v[4], v[5]) SORT(v[7], v[8])
    SORT(v[0], v[1]) SORT(v[3], v[4]) SORT(v[6], v[7])
    SORT(v[1], v[2]) SORT(v[4], v[5]) SORT(v[7], v[8])
    SORT(v[0], v[3]) SORT(v[5], v[8]) SORT(v[4], v[7])
    SORT(v[3], v[6]) SORT(v[1], v[4]) SORT(v[2], v[5])
    SORT(v[4], v[7]) SORT(v[4], v[2]) SORT(v[6], v[4])
    SORT(v[4], v[2])
    outColor = vec4(v[4], 1.0);
}
"""

        // Para cada píxel busca alrededor el píxel distinto más cercano de cada clase y pinta la línea según la distancia.
        private const val FRAGMENT_SHADER = """#version 300 es
precision highp float;
precision highp int;
precision highp sampler2D;
uniform sampler2D uColorTex;
uniform sampler2D uIdTex;
uniform sampler2D uDepthTex;
uniform float uDensity;
uniform vec2 uDepth;
out vec4 outColor;

const float THICK_DP = $THICK_DP;
const float MEDIUM_DP = 1.2;
const float THIN_DP = 0.6;
const float SOFT = $SOFT_PX;        // medio ancho del borde suavizado, en píxeles
const int EQUIPMENT = ${OutlineIds.EQUIPMENT};
const int SKIN = ${OutlineIds.SKIN};     // la piel solo lleva el contorno de fuera: sin líneas en sus pliegues
const float FOLD_MM = 12.0;     // salto de profundidad que se dibuja como pliegue
const float LIMB_MM = 60.0;     // salto entre las dos mitades: una pierna delante de la otra, no el centro del cuerpo
const vec3 INK = vec3(0.23, 0.17, 0.17);

// Cobertura de una línea de ancho w (px) centrada en una frontera que queda a distancia r.
float cover(float r, float w) { return 1.0 - smoothstep(w * 0.5 - SOFT, w * 0.5 + SOFT, r); }

ivec4 idAt(ivec2 p) { return ivec4(texelFetch(uIdTex, p, 0) * 255.0 + 0.5); }

// Suma la línea que toca entre este píxel y otro a distancia b. Devuelve true si son de la misma estructura (misma clave).
bool look(ivec4 me, ivec4 other, float b, float wThick, float wMedium, float wThin,
          inout float thick, inout float medium, inout float thin) {
    bool meEmpty = me.a == 0, otherEmpty = other.a == 0;
    if (meEmpty && otherEmpty) return false;
    if (meEmpty || otherEmpty) thick = max(thick, cover(b, wThick));                             // contorno del cuerpo
    else if (((me.a ^ other.a) & 4) != 0) thick = max(thick, cover(b, wThick));                  // contorno de lo elegido
    else if ((me.b == EQUIPMENT || other.b == EQUIPMENT) && me.rgb != other.rgb) thick = max(thick, cover(b, wThick)); // material
    else if (me.b >= 3 && other.b >= 3 && me.b != other.b) thick = max(thick, cover(b, wThick)); // grupos distintos
    else if (me.b != other.b && (me.b == 1 || other.b == 1)) medium = max(medium, cover(b, wMedium)); // hueso
    else if (me.rg != other.rg) thin = max(thin, cover(b, wThin));                               // otra pieza del mismo grupo
    else return true;
    return false;
}

void main() {
    ivec2 at = ivec2(gl_FragCoord.xy);
    ivec2 last = textureSize(uIdTex, 0) - 1;
    ivec4 me = idAt(at);
    float myDepth = texelFetch(uDepthTex, at, 0).r;
    float myDistance = uDepth.y / (2.0 * myDepth - 1.0 + uDepth.x);
    // Variación de la profundidad de ventana → milímetros, cerca de este píxel.
    float toMm = -2.0 * myDistance * myDistance / uDepth.y;

    float wThick = THICK_DP * uDensity;
    float wMedium = MEDIUM_DP * uDensity;
    float wThin = max(THIN_DP * uDensity, 1.0);
    float thick = 0.0, medium = 0.0, thin = 0.0;
    float fold = 0.0;
    bool edge = false;
    bool seam = false; // cerca del borde entre las dos mitades de un músculo
    float reach = wThick * 0.5 + SOFT + 0.5;
    int R = int(ceil(reach));
    // Por parejas de píxeles opuestos (p y q): media vuelta basta, y el salto de profundidad es el mismo para los dos.
    for (int dy = 0; dy <= R; dy++) for (int dx = (dy == 0 ? 1 : -R); dx <= R; dx++) {
        ivec2 step = ivec2(dx, dy);
        float r = length(vec2(step));
        if (r > reach) continue;
        ivec2 p = clamp(at + step, ivec2(0), last);
        ivec2 q = clamp(at - step, ivec2(0), last);
        ivec4 idP = idAt(p);
        ivec4 idQ = idAt(q);
        if (r < 1.5 && (idP != me || idQ != me)) edge = true;
        float b = r - 0.5; // la frontera está entre los dos píxeles
        bool sameP = look(me, idP, b, wThick, wMedium, wThin, thick, medium, thin);
        bool sameQ = look(me, idQ, b, wThick, wMedium, wThin, thick, medium, thin);
        if (b >= wThin + SOFT || !(sameP || sameQ) || idP.a == 0 || idQ.a == 0) continue;
        // Misma estructura: solo línea si hay un salto de profundidad, del lado que tapa. La pendiente de la superficie
        // se descuenta con el píxel opuesto (en una cara plana la profundidad de ventana es lineal).
        float jump = (texelFetch(uDepthTex, p, 0).r + texelFetch(uDepthTex, q, 0).r - 2.0 * myDepth) * toMm;
        bool across = (sameP && idP.a != me.a) || (sameQ && idQ.a != me.a); // alguno es de la otra mitad
        bool within = (sameP && idP.a == me.a) || (sameQ && idQ.a == me.a); // alguno es de esta
        if (across) {
            // Entre las dos mitades de un músculo no hay línea (el centro del cuerpo), salvo que sean dos miembros.
            if (abs(jump) <= LIMB_MM) seam = true;
            else if (jump > 0.0) thin = max(thin, cover(b, 2.0 * wThin));
        }
        if (within && jump > FOLD_MM && me.b != SKIN) fold = max(fold, cover(b, 2.0 * wThin));
    }
    if (!seam) thin = max(thin, fold);
    vec3 color = texelFetch(uColorTex, at, 0).rgb;
    if (edge) {
        // Media de 3×3 con más peso en el centro, solo en las fronteras, contra los dientes de sierra.
        color *= 4.0;
        for (int i = 0; i < 9; i++) {
            if (i == 4) continue;
            ivec2 p = clamp(at + ivec2(i % 3 - 1, i / 3 - 1), ivec2(0), last);
            color += texelFetch(uColorTex, p, 0).rgb * (i % 2 == 1 ? 2.0 : 1.0);
        }
        color /= 16.0;
    }
    color = mix(color, INK, thin * 0.35);
    color = mix(color, INK, medium * 0.55);
    color = mix(color, INK, thick * 0.85);
    outColor = vec4(color, 1.0);
}
"""
    }
}

/** Compila y enlaza programas de OpenGL; un fallo es una `IllegalStateException` con el mensaje del controlador. */
internal object GlPrograms {
    fun build(vertexSource: String, fragmentSource: String): Int {
        val vertex = compile(GLES30.GL_VERTEX_SHADER, vertexSource)
        val fragment = compile(GLES30.GL_FRAGMENT_SHADER, fragmentSource)
        val program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vertex)
        GLES30.glAttachShader(program, fragment)
        GLES30.glLinkProgram(program)
        GLES30.glDeleteShader(vertex)
        GLES30.glDeleteShader(fragment)
        val status = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, status, 0)
        if (status[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetProgramInfoLog(program)
            GLES30.glDeleteProgram(program)
            error("no se pudo enlazar el programa: $log")
        }
        return program
    }

    private fun compile(type: Int, source: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, source)
        GLES30.glCompileShader(shader)
        val status = IntArray(1)
        GLES30.glGetShaderiv(shader, GLES30.GL_COMPILE_STATUS, status, 0)
        if (status[0] != GLES30.GL_TRUE) {
            val log = GLES30.glGetShaderInfoLog(shader)
            GLES30.glDeleteShader(shader)
            error("no se pudo compilar un sombreador: $log")
        }
        return shader
    }
}
