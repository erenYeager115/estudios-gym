package com.estudiosgym.app.domain.anatomy

import java.io.File
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.hypot
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Todo lo que tiene que pasar un clip ([clipProblems]). Mira los de la app y, si la variable `CLIPS` da la ruta de un archivo con
 * el mismo formato (o una lista suelta de clips), los de ese archivo en su lugar.
 *
 *     CLIPS="C:/ruta/borrador.json" ./gradlew testDebugUnitTest --rerun --tests '*ClipAuthorTest*'
 */
class ClipAuthorTest {
    private val model = MeasuredSkeleton.model
    private val skeleton = model.skeleton

    @Test fun everyClipIsRight() {
        val file = System.getenv("CLIPS")?.takeIf { it.isNotBlank() } ?: "src/main/assets/exercise_clips.json"
        val clips = everyAnimation(File(file).readText(), skeleton)
        assertTrue("$file está vacío", clips.isNotEmpty())
        // La piel exterior de los clips de la app ya la mira `ClipCatalogTest`, y no es rápido.
        val skin = MeasuredSkeleton.skin.takeIf { !System.getenv("CLIPS").isNullOrBlank() }
        val bad = clips.flatMap { clip ->
            val pivots = ClipCatalogTest.PIVOTS_ON_PURPOSE[clip.id].orEmpty()
            val turnMax = ClipCatalogTest.FEET_THAT_PIVOT[clip.id].orEmpty()
            clipProblems(model, clip, ClipCatalogTest.STRETCH_ALLOWED[clip.id].orEmpty(), pivots, turnMax, skin).map { "${clip.id}: $it" }
        }
        println("$file: ${clips.size} clips, ${bad.size} fallos")
        // Dónde queda cada cosa en cada fotograma: ahorra tantear a ciegas. Solo al escribir un borrador.
        if (!System.getenv("CLIPS").isNullOrBlank()) {
            val report = clips.joinToString("\n") { positions(it) }
            println(report)
            File("build/clip-author.txt").apply { parentFile.mkdirs() }.writeText(report)
        }
        assertTrue("$file:\n${bad.joinToString("\n")}", bad.isEmpty())
    }

    /**
     * Por fotograma, en mm (x, y, z): cadera, rodilla, tobillo, articulación de los dedos, muñeca y barra; altura de talón y bola;
     * y en grados la flexión de cadera y rodilla, el tronco (raíz → cuello, desde la vertical) y el muslo (sobre la horizontal).
     */
    private fun positions(clip: Clip): String {
        val gear = clip.scene()
        val out = StringBuilder("== ${clip.id}")
        for (t in clip.timeline.times) {
            val pose = clip.poseAt(t, skeleton, gear)
            val world = skeleton.solve(pose)
            fun at(joint: String) = skeleton.requireJoint(joint).let { world[it].apply(skeleton.joints[it].center) }
            fun sole(limb: Limb, contact: String): Vec3 {
                val p = Contacts.rest(skeleton, limb, contact)
                val joint = skeleton.requireJoint(Contacts.joint(limb, contact))
                return world[joint].apply(Vec3(p[0].toFloat(), p[1].toFloat(), p[2].toFloat()))
            }
            fun Vec3.mm() = "(%.0f, %.0f, %.0f)".format(Locale.ROOT, x, y, z)
            fun degrees(a: Double, b: Double) = Math.toDegrees(atan2(a, b))
            val root = at("root"); val neck = at("neck")
            val trunk = degrees(hypot((neck.x - root.x).toDouble(), (neck.y - root.y).toDouble()), (neck.z - root.z).toDouble())
            out.append("\n t=%.2f tronco %.0f° raíz %s".format(Locale.ROOT, t, trunk, root.mm()))
            for (limb in Limb.entries) {
                val side = limb.id.substringAfter('_')
                if (limb.hand) {
                    out.append(" | $side hombro ${at("shoulder_$side").mm()} codo ${at("elbow_$side").mm()} muñeca ${at("wrist_$side").mm()}")
                } else {
                    val hip = at("hip_$side"); val knee = at("knee_$side"); val ankle = at("ankle_$side")
                    val thigh = degrees((hip.z - knee.z).toDouble(), hypot((hip.x - knee.x).toDouble(), (hip.y - knee.y).toDouble()))
                    val flex = pose.angles.filter { it.joint == "knee_$side" && it.axis == "flex" }.sumOf { it.deg.toDouble() }
                    val ankleFlex = pose.angles.filter { it.joint == "ankle_$side" && it.axis == "flex" }.sumOf { it.deg.toDouble() }
                    out.append("\n    pie $side: cadera ${hip.mm()} rodilla ${knee.mm()} tobillo ${ankle.mm()} dedos ${at("toes_$side").mm()}")
                    out.append(" talón z %.0f bola z %.0f | rodilla %.0f° tobillo %.0f° muslo %.0f°".format(Locale.ROOT, sole(limb, "heel").z, sole(limb, "ball").z, flex, ankleFlex, thigh))
                }
            }
            fun elbow(side: String) = pose.angles.filter { it.joint == "elbow_$side" && it.axis == "flex" }.sumOf { it.deg.toDouble() }
            out.append("\n    codo flex R %.0f° L %.0f°".format(Locale.ROOT, elbow("R"), elbow("L")))
            val heel = sole(Limb.entries.first { !it.hand }, "heel").y
            val toe = at("toes_R").y
            for (piece in gear.pieces) if (piece.kind == EquipmentKind.BARBELL) out.append(" | ${piece.id} y %.0f (talón %.0f, dedos %.0f)".format(Locale.ROOT, gear.point("${piece.id}.center").y, heel, toe))
            for (piece in gear.pieces) if (piece.kind == EquipmentKind.BARBELL && "plates" !in piece.dto.params) {
                out.append(" | ${piece.id} ${gear.point("${piece.id}.center").mm()}")
            }
        }
        val elbows = (0 until 121).map { clip.poseAt(clip.durationS * it / 120, skeleton, gear) }.flatMap { p -> p.angles.filter { it.joint.startsWith("elbow_") && it.axis == "flex" } }
        if (elbows.isNotEmpty()) out.append("\n codo flex en todo el clip: %.0f..%.0f°".format(Locale.ROOT, elbows.minOf { it.deg }, elbows.maxOf { it.deg }))
        out.append("\n el tronco se para en t = " + trunkStops(model, clip).joinToString(" ") { "%.2f".format(Locale.ROOT, it) })
        for (b in armsInBody(model, clip).filter { it.mm > 5f }) out.append("\n ${b.what} dentro de ${b.into}: %.0f mm en t=%.2f".format(Locale.ROOT, b.mm, b.at))
        for (id in clip.closeToLegs) {
            val gaps = gapToLegs(model, clip, id, LEG_GAP_INSTANTS)
            out.append("\n hueco $id-piernas mm: mín %.0f máx %.0f | ".format(Locale.ROOT, gaps.minOf { it.second }, gaps.maxOf { it.second }))
            out.append(gaps.joinToString(" ") { "%.0f".format(Locale.ROOT, it.second) })
        }
        return out.toString()
    }
}
