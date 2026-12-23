package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Lo que [Clip.check] dice de rodillas y pies, con posturas de ejercicios de verdad: las bien hechas no pueden dar aviso y las mismas con
 * la rodilla metida, sí.
 */
class KneeCheckTest {
    private val s = MeasuredSkeleton.model.skeleton

    private fun clip(keys: String, mirror: Boolean = true) =
        parseClips("""[{"id":"c","nameEs":"C","durationS":1.6,"mirror":$mirror,"equipment":[],"keys":[$keys]}]""", s).single()

    private fun foot(at: String, pole: String, toes: String? = null, more: String = "") =
        """{"limb":"foot_R","target":"world:$at","pole":[$pole]${toes?.let { ""","toes":[$it]""" } ?: ""}$more}"""

    private fun root(y: Int, z: Int, turn: Int) = """"root":{"position":[0,$y,$z],"rotationDeg":[$turn,0,0]}"""

    private fun squat(x: Int, toes: String?, pole: String, bottom: Int = 485) = clip(
        """{"t":0,"ease":"in",${root(-60, 860, 9)},"ik":[${foot("-$x,0,0", pole, toes)}]},{"t":0.8,"ease":"out",${root(175, maxOf(695, bottom), 35)}}""" +
            if (bottom < 695) """,{"t":1.6,${root(240, bottom, 38)}}""" else "",
    )

    private fun sumo(x: Int, pole: String = "-0.85,-1,0") =
        clip("""{"t":0,${root(60, 560, 40)},"ik":[${foot("-$x,0,0", pole, "-0.65,-1,0")}]},{"t":1.6,${root(0, if (x > 350) 720 else 750, 0)}}""")

    /** Zancada y sentadilla búlgara: la pierna de delante; la de atrás no va plana. */
    private fun lunge(pole: String, x: Int = 110) =
        clip("""{"t":0,${root(0, 760, 0)},"ik":[${foot("-$x,-330,0", pole, "-0.15,-1,0")}]},{"t":1.6,${root(0, 520, 5)}}""", mirror = false)

    private fun stepUp(pole: String) =
        clip("""{"t":0,${root(100, 860, 20)},"ik":[${foot("-110,-250,400", pole, "-0.15,-1,0")}]},{"t":1.6,${root(-215, 1265, 0)}}""", mirror = false)

    private fun hipThrust(pole: String) =
        clip("""{"t":0,${root(0, 230, -50)},"ik":[${foot("-150,-480,0", pole, "-0.25,-1,0")}]},{"t":1.6,${root(-60, 450, -88)}}""")

    private fun legPress(pole: String) = clip(
        """{"t":0,${root(0, 400, -40)},"ik":[${foot("-150,-690,560", pole, "-0.27,0,1", ""","dir":[0,1,0]""")}]},
           {"t":1.6,"ik":[${foot("-150,-520,560", pole)}]}""",
    )

    private fun legs(c: Clip) = c.check(s).filter { "la rodilla de foot" in it || "la punta de foot" in it }

    private fun caves(c: Clip) = c.check(s).any { "la rodilla de foot_R se mete" in it }

    private val good = linkedMapOf(
        "sentadilla ±120" to { squat(120, "-0.3,-1,0", "-0.35,-1,0") },
        "sentadilla ±180" to { squat(180, "-0.4,-1,0", "-0.45,-1,0") },
        "sentadilla ±240" to { squat(240, "-0.55,-1,0", "-0.65,-1,0", 540) },
        "media ±180" to { squat(180, "-0.3,-1,0", "-0.4,-1,0", 695) },
        "sumo ±300" to { sumo(300) }, "sumo ±350" to { sumo(350) }, "sumo ±400" to { sumo(400) },
        "zancada" to { lunge("-0.15,-1,0") }, "zancada estrecha y búlgara" to { lunge("-0.1,-1,0", 87) },
        "subida al cajón" to { stepUp("-0.15,-1,0") },
        "hip thrust" to { hipThrust("-0.05,-0.3,1") }, "prensa" to { legPress("-0.27,0,1") },
    )

    private val bad = linkedMapOf(
        "sentadilla ±120" to { squat(120, "-0.3,-1,0", "0.3,-1,0") },
        "sentadilla ±180" to { squat(180, "-0.4,-1,0", "0.2,-1,0") },
        "sentadilla ±240" to { squat(240, "-0.55,-1,0", "0.1,-1,0", 540) },
        "media ±180" to { squat(180, "-0.3,-1,0", "0.3,-1,0", 695) },
        "media ±230 sin toes" to { squat(230, null, "0.3,-1,0", 695) },
        "sumo ±350" to { sumo(350, "0.2,-1,0") },
        "zancada" to { lunge("0.35,-1,0") }, "subida al cajón" to { stepUp("0.35,-1,0") },
        "hip thrust" to { hipThrust("0.4,-0.3,1") }, "prensa" to { legPress("0.35,0,1") },
    )

    @Test fun wellDoneLegsPass() {
        val found = good.mapValues { (_, c) -> legs(c()) }.filterValues { it.isNotEmpty() }
        assertTrue(found.entries.joinToString("\n"), found.isEmpty())
    }

    @Test fun kneesThatCaveInAreReportedAtAnyFlexion() {
        assertEquals("sin aviso", emptySet<String>(), bad.filterValues { !caves(it()) }.keys)
    }

    /** El pie no llega a la dirección pedida y la rodilla lo arrastra: 0° arriba y 15° abajo. */
    @Test fun aPlantedFootThatSwivelsIsReported() {
        val c = clip("""{"t":0,${root(0, 860, 0)},"ik":[${foot("-180,0,0", "-0.1,-1,0", "0,-1,0")}]},{"t":1.6,${root(200, 600, 30)},"ik":[${foot("-180,0,0", "-0.4,-1,0")}]}""")
        val found = c.check(s)
        assertTrue("$found", found.any { "la punta de foot_R" in it && "gira" in it })
        assertTrue("$found", found.any { "la punta de foot_R" in it && "de lo pedido" in it })
    }

    /** Sin `toes`, el pie apoyado se queda como empezó aunque la rodilla se abra después. */
    @Test fun withoutToesAPlantedFootKeepsItsDirection() {
        val c = clip("""{"t":0,${root(-60, 860, 9)},"ik":[${foot("-180,0,0", "-0.35,-1,0")}]},{"t":1.6,${root(175, 695, 35)},"ik":[${foot("-180,0,0", "-0.5,-1,0")}]}""")
        val turns = (0..20).map { k -> c.scene().let { c.poseAt(0.08f * k, s, it); it.stage!!.footTurns().first { t -> t.limb == Limb.FOOT_R }.toesDeg } }
        assertEquals("$turns", 0f, turns.max() - turns.min(), 1f)
        assertEquals("hacia la rodilla del principio", 19.3f, turns.first(), 1.5f)
    }

    // --- A cada lado de cada umbral: el valor medido, y si hay aviso ---

    private fun half(pole: String, toes: String, last: String = pole) =
        clip("""{"t":0,${root(-60, 860, 9)},"ik":[${foot("-180,0,0", pole, toes)}]},{"t":1.6,${root(175, 695, 35)},"ik":[${foot("-180,0,0", last)}]}""")

    private fun turns(c: Clip) = (0..32).flatMap { k -> c.scene().let { c.poseAt(0.05f * k, s, it); it.stage!!.footTurns().filter { t -> t.limb == Limb.FOOT_R } } }

    private fun assertEdge(words: String, limit: Double, passes: Clip, fails: Clip, measure: (List<FootTurn>) -> Float) {
        val under = measure(turns(passes)); val over = measure(turns(fails))
        println("$words: $under vale y $over no")
        assertTrue("$words: $under y $over no están pegados a $limit", under < limit && over > limit && over - under < limit / 4)
        assertTrue("$under: ${passes.check(s)}", passes.check(s).none { words in it })
        assertTrue("$over: ${fails.check(s)}", fails.check(s).any { "foot_R" in it && words in it })
    }

    @Test fun edgeOfTheKneeThatCavesIn() =
        assertEdge("se mete", 15.0, half("-0.02,-1,0", "0,-1,0"), half("-0.01,-1,0", "0,-1,0")) { t -> -t.minOf { it.kneeOutMm } }

    @Test fun edgeOfTheKneeOffTheFoot() =
        assertEdge("por dentro del pie", 45.0, half("-0.26,-1,0", "-0.4,-1,0"), half("-0.25,-1,0", "-0.4,-1,0")) { t -> -t.minOf { it.kneeOffFootMm } }

    /** Sumo muy ancho y hondo, con la punta a 45°: la rodilla cae a más de 45 mm de la línea del pie, y solo es malo si además mira a otro lado. */
    @Test fun edgeOfTheKneeThatPointsAwayFromTheFoot() {
        fun wide(pole: String) = clip("""{"t":0,${root(60, 520, 40)},"ik":[${foot("-400,0,0", pole, "-1,-1,0")}]},{"t":1.6,${root(0, 680, 0)}}""")
        assertEdge("por dentro del pie", 4.0, wide("-0.86,-1,0"), wide("-0.85,-1,0")) { t ->
            t.filter { kotlin.math.abs(it.kneeOffFootMm) > 45 }.maxOf { kotlin.math.abs(it.outsideKneeDeg) }
        }
    }

    @Test fun edgeOfTheFootOffWhatWasAsked() =
        assertEdge("de lo pedido", 4.0, half("-0.66,-1,0", "-0.4,-1,0"), half("-0.67,-1,0", "-0.4,-1,0")) { t -> t.maxOf { it.offAskedDeg } }

    @Test fun edgeOfTheFootThatTurns() =
        assertEdge("gira", 4.0, half("-0.4,-1,0", "-0.4,-1,0", "-0.66,-1,0"), half("-0.4,-1,0", "-0.4,-1,0", "-0.67,-1,0")) { t -> t.maxOf { it.offAskedDeg } - t.minOf { it.offAskedDeg } }

    /** Los pies abiertos y la rodilla recta al frente, doblada solo 53°: se mete sin llegar a ningún ángulo de corte. */
    @Test fun wideFeetWithTheKneesStraightAheadCaveInBeforeSixtyDegrees() {
        for (toes in listOf(null, "0,-1,0")) assertTrue("toes $toes", caves(squat(230, toes, "0,-1,0", 740)))
    }

    /** Los clips de la app: la sentadilla y el press apoyan los pies como es debido. */
    @Test fun shippedClipsPass() {
        val shipped = parseClips(java.io.File("src/main/assets/exercise_clips.json").readText(), s)
        for (id in listOf("sentadilla-barra", "press-banca-barra", "remo-mancuerna-una-mano")) assertEquals(id, emptyList<String>(), legs(shipped.first { it.id == id }))
    }
}
