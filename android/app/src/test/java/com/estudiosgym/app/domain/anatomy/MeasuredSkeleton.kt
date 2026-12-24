package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.mirror
import com.estudiosgym.app.domain.anatomy.SkeletonFixtures.v
import java.io.File
import kotlin.math.sqrt

/**
 * El esqueleto con las medidas y los límites que calcula `tools/anatomia/rig.py` sobre los huesos del modelo (copiados el
 * 2026-12-23): sirve para probar clips y cinemática inversa con medidas y límites de verdad sin depender de `anatomy.bin`.
 */
internal object MeasuredSkeleton {

    private fun joint(id: String, parent: String?, center: Vec3, vararg axes: Triple<String, Vec3, ClosedFloatingPointRange<Float>>) =
        Joint2(id, parent, center, axes.associate { it.first to it.second }, axes.associate { it.first to it.third })

    private fun a(name: String, x: Float, y: Float, z: Float, from: Float, to: Float) = Triple(name, Vec3(x, y, z), from..to)

    private val right = listOf(
        joint("scapula", "thoracic", v(-15.3f, -134f, 1322.5f), a("elev", .4690f, .8832f, 0f, -15f, 30f), a("retr", 0f, 0f, -1f, -25f, 20f), a("uprot", -.5261f, .8504f, 0f, -10f, 60f)),
        joint("shoulder", "scapula", v(-164.4f, -76.1f, 1313.3f), a("flex", -.9859f, 0f, .1675f, -60f, 180f), a("abd", 0f, 1f, 0f, -45f, 180f), a("rot", -.1675f, 0f, -.9859f, -70f, 90f)),
        joint("elbow", "shoulder", v(-209.4f, -66.5f, 1049f), a("flex", -.9845f, .0435f, .1697f, 0f, 150f)),
        joint("forearm", "elbow", v(-230.9f, -72.9f, 1031.2f), a("pron", .0359f, .1869f, .9817f, 0f, 160f)),
        joint("wrist", "forearm", v(-253.6f, -118.8f, 805.4f), a("flex", -.9867f, .0284f, .16f, -90f, 80f), a("abd", -.0248f, .9467f, -.3212f, -30f, 20f)),
        joint("hip", "root", v(-87f, -78.7f, 811.3f), a("flex", -.9993f, 0f, -.0365f, -30f, 135f), a("abd", 0f, 1f, 0f, -30f, 45f), a("rot", .0365f, 0f, -.9993f, -45f, 45f)),
        joint("knee", "hip", v(-71.8f, -74.9f, 395.5f), a("flex", 1f, .0027f, -.0069f, 0f, 150f)),
        joint("ankle", "knee", v(-74.6f, -71.4f, -1.7f), a("flex", .9226f, -.2985f, .2445f, -38f, 50f), a("inv", -.3078f, -.9514f, 0f, -15f, 35f), a("rot", -.0089f, .0029f, -1f, -30f, 15f)),
        joint("toes", "ankle", v(-123.3f, -171.9f, -59.7f), a("flex", .9514f, -.3078f, 0f, -60f, 40f)),
    )

    /** Van al final del archivo, detrás de los dos lados de lo demás. */
    private val digits = listOf(
        joint("fingers", "wrist", v(-257.8f, -139.9f, 726.2f), a("flex", -.9808f, .1948f, .0004f, 0f, 90f)),
        joint("fingertips", "fingers", v(-261.5f, -158.5f, 692.4f), a("flex", -.9802f, .1808f, -.0814f, 0f, 100f)),
        joint("thumb", "wrist", v(-279.1f, -130.3f, 794.1f), a("flex", -.8235f, -.1197f, .5545f, 0f, 60f)),
    )

    private fun spine(flex: ClosedFloatingPointRange<Float>, side: Float, turn: Float) = arrayOf(
        Triple("flex", v(1f, 0f, 0f), flex), a("abd", 0f, -1f, 0f, -side, side), a("rot", 0f, 0f, 1f, -turn, turn),
    )

    private fun side(side: String, joints: List<Joint2> = right) = joints.map { j ->
        val parent = if ((right + digits).any { it.id == j.parent }) "${j.parent}_$side" else j.parent
        if (side == "R") j.copy(id = "${j.id}_R", parent = parent)
        else j.copy(id = "${j.id}_L", parent = parent, center = mirror(j.center), axes = j.axes.mapValues { Vec3(it.value.x, -it.value.y, -it.value.z) })
    }

    val body = Skeleton(
        listOf(
            joint("root", null, v(0f, -78.7f, 811.3f)),
            joint("lumbar", "root", v(-1.1f, -93.9f, 990.8f), *spine(-15f..50f, 20f, 10f)),
            joint("thoracic", "lumbar", v(-1.1f, -87.6f, 1070.5f), *spine(-15f..30f, 20f, 35f)),
            joint("neck", "thoracic", v(-.7f, -72.3f, 1371.7f), *spine(-45f..45f, 45f, 60f)),
        ) + side("L") + side("R") + side("L", digits) + side("R", digits),
    )

    val model: AnatomyModel by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }

    /** La piel de cuerpo entero, con el mismo esqueleto. */
    val skin: AnatomyModel by lazy { parseSkin(File("src/main/assets/skin.bin").readBytes(), model.skeleton) }

    /** El medido y el del archivo. */
    val all: List<Skeleton> by lazy { listOf(body, model.skeleton) }

    fun distance(a: Vec3, b: Vec3) = sqrt((a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y) + (a.z - b.z) * (a.z - b.z))

    /** Dónde queda un punto de contacto con esa postura, calculado con [solve] y no con el código que se prueba. */
    fun contact(skeleton: Skeleton, pose: BodyPose, limb: Limb, contact: String = if (limb.hand) "grip" else "sole", handleMm: Double = 28.0): Vec3 {
        val p = Contacts.rest(skeleton, limb, contact, handleMm)
        return skeleton.solve(pose)[skeleton.indexOf(Contacts.joint(limb, contact))].apply(v(p[0].toFloat(), p[1].toFloat(), p[2].toFloat()))
    }
}
