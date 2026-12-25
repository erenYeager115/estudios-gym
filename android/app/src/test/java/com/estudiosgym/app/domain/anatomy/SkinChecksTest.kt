package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Que las comprobaciones de la piel exterior ([skinProblems]) encuentran lo que tienen que encontrar; los clips los mira `ClipCatalogTest`. */
class SkinChecksTest {
    private val model = MeasuredSkeleton.model
    private val skin = MeasuredSkeleton.skin

    private fun clip(json: String) = parseClips("""[{"id":"x","nameEs":"X","durationS":1,$json}]""", model.skeleton).single()

    /** Una barra pegada al pecho por delante, a `y` mm de su articulación. */
    private fun barAtTheChest(y: Int) = clip(
        """"equipment":[{"id":"barra","kind":"BARBELL","attachTo":"thoracic","position":[0,$y,60]}],"keys":[{"t":0,"root":{"position":[0,0,881]}}]""",
    )

    private fun armAcross(contacts: String = "", abd: Int = -30, rot: Int = 70, flex: Int = 70) = clip(
        """$contacts"mirror":true,"keys":[{"t":0,"angles":{"shoulder_R.abd":$abd,"shoulder_R.rot":$rot,"elbow_R.flex":$flex}},{"t":1}]""",
    )

    @Test fun nothingFailsStandingStill() =
        assertEquals(emptyList<String>(), skinProblems(skin, clip(""""keys":[{"t":0,"root":{"position":[0,0,885]}}]"""), SkinAllowance()))

    /** Al acercar la barra, la piel la toca antes que los músculos: por eso hay que mirarla aparte. */
    @Test fun gearInTheSkinIsFoundEvenIfTheMusclesPass() {
        val only = (-260..-150 step 2).map(::barAtTheChest).filter { c -> skinInGear(model, c, 2).all { it.ok } }
            .firstOrNull { c -> skinInGear(skin, c, 2).any { !it.ok } }
        assertTrue("ninguna barra toca solo la piel", only != null)
        val found = clipProblems(model, only!!)
        assertTrue("$found", found.any { it.startsWith("piel exterior: en el material: ") && "barra" in it })
        assertTrue("$found", found.none { it.startsWith("piel en el material") })
        assertTrue("con null no se mira", clipProblems(model, only, skin = null).none { "piel exterior" in it })
    }

    /** La malla es de una pieza: sin los brazos queda abierta, y aun así tiene que encontrar un brazo dentro del cuerpo. */
    @Test fun anArmInsideTheBodyIsFound() {
        val found = skinProblems(skin, armAcross(), SkinAllowance())
        assertTrue("$found", found.any { it.startsWith("piel exterior: brazo en el cuerpo") })
        // Declarando 5 mm menos de lo que entra, lo que se aprietan las pieles basta para taparlo; sin eso, falla. Cruzado menos, que
        // un roce no se puede declarar de más de 80 mm.
        fun less(contacts: String = "") = armAcross(contacts, abd = -20, rot = 30, flex = 50)
        val inside = armsInBody(skin, less())
        assertTrue("entra ${inside.maxOf { it.mm }} mm", inside.maxOf { it.mm } > 25f)
        val joints = inside.map { it.into }.distinct().joinToString { "\"$it\"" }
        val declared = less(""""contacts":[{"piece":"cuerpo","body":[$joints],"mm":${inside.maxOf { it.mm } - 5}}],""")
        assertEquals(emptyList<String>(), armProblems(skin, declared, SKIN_PRESSED_MM))
        assertTrue(armProblems(skin, declared).isNotEmpty())
    }

    /** Un permiso justo tapa el fallo; uno que no hace falta es otro fallo. */
    @Test fun anAllowanceCoversOnlyWhatItSays() {
        val worst = armsInBody(skin, armAcross()).filter { it.mm > BODY_DEPTH_MM + SKIN_PRESSED_MM }.groupBy { it.into }.mapValues { (_, all) -> all.maxOf { it.mm } }
        assertTrue(worst.isNotEmpty())
        assertEquals(emptyList<String>(), armProblems(skin, armAcross(), SKIN_PRESSED_MM, worst))
        val short = armProblems(skin, armAcross(), SKIN_PRESSED_MM, worst.mapValues { it.value - 1 })
        assertEquals(worst.keys, short.map { it.substringAfter(" mm en ").substringBefore(' ') }.toSet())
        val spare = armProblems(skin, armAcross(), SKIN_PRESSED_MM, worst + ("ankle_L" to 40f))
        assertEquals(listOf("sobra el permiso del brazo en ankle_L: ya no hace falta"), spare)
    }

    /** Un permiso holgado dejaría empeorar la malla sin avisar: hasta 10 mm de más en un brazo y 30 aristas. */
    @Test fun aLooseArmAllowanceIsAFailure() {
        val worst = armsInBody(skin, armAcross()).filter { it.mm > BODY_DEPTH_MM + SKIN_PRESSED_MM }.groupBy { it.into }.mapValues { (_, all) -> all.maxOf { it.mm } }
        assertEquals(emptyList<String>(), armProblems(skin, armAcross(), SKIN_PRESSED_MM, worst.mapValues { it.value + 10 }))
        val loose = armProblems(skin, armAcross(), SKIN_PRESSED_MM, worst.mapValues { it.value + 11 })
        assertEquals(loose.toString(), worst.size, loose.count { "holgado" in it })
    }

    @Test fun aLooseEdgeAllowanceIsAFailure() {
        val up = clip(""""keys":[{"t":0,"angles":{"shoulder_R.flex":180}}]""")
        val edges = stretched(skin, up).values.maxOf { it.edges }
        assertTrue("$edges", edges > SKIN_EDGES)
        fun loose(allowed: Int) = skinProblems(skin, up, SkinAllowance(edges = allowed)).filter { "aristas" in it }
        assertEquals(emptyList<String>(), loose(edges + 30))
        assertTrue("${loose(edges + 31)}", loose(edges + 31).any { "holgado" in it })
    }

    @Test fun tooManyStretchedEdgesAreFound() {
        val up = clip(""""keys":[{"t":0,"angles":{"shoulder_R.flex":180}}]""")
        val found = skinProblems(skin, up, SkinAllowance(edges = 1))
        assertTrue("$found", found.any { it.startsWith("piel exterior: estirada") })
        val still = clip(""""keys":[{"t":0}]""")
        assertTrue(skinProblems(skin, still, SkinAllowance(edges = 500)).any { "sobra el permiso de 500 aristas" in it })
    }
}
