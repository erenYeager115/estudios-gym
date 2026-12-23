package com.estudiosgym.app.domain.anatomy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Apoyarse en lo gordo sin atravesarlo: el rodillo de una máquina, la bola de una pesa y el disco de una mancuerna, con la piel de verdad. */
class GearContactTest {
    private val model = MeasuredSkeleton.model
    private val s = model.skeleton

    private fun clip(gear: String, keys: String, mirror: Boolean = true) =
        parseClips("""[{"id":"c","nameEs":"C","durationS":1.6,"mirror":$mirror,"equipment":[$gear],"keys":[$keys]}]""", s).single()

    private fun standing(ik: String) = """{"t":0,"root":{"position":[0,0,881]},"ik":[$ik]}"""

    /** Ni avisos de `check` ni piel dentro, mirando solo las articulaciones de `where`. */
    private fun assertRests(what: String, c: Clip, where: Regex) {
        assertEquals(what, emptyList<String>(), c.check(s))
        val through = skinInGear(model, c, 9).filter { !it.ok && where.matches(it.joint) }
        assertTrue("$what: ${through.joinToString("\n")}", through.isEmpty())
    }

    /** El rodillo suelto delante del cuerpo, a la altura `z`, sin el asiento por medio. */
    private fun roller(z: Int, y: Int = -480) = """{"id":"m","kind":"MACHINE","position":[0,${y - 420},${z - 240}],"rotationDeg":[0,0,180],"params":{"leverMm":200}}"""

    private fun seated(leverDeg: Int) =
        """{"id":"m","kind":"MACHINE","position":[0,0,60],"params":{"gripMm":90,"leverMm":323,"pivotYMm":-535,"pivotZMm":525,"leverDeg":$leverDeg}}"""

    private fun seatedLeg(contact: String, point: String) =
        """{"t":0,"root":{"position":[0,-120,625],"rotationDeg":[-10,0,0]},"ik":[{"limb":"foot_R","contact":"$contact","target":"m.$point","pole":[0,-1,1]}]}"""

    @Test fun aPalmRestsOnTheRoller() {
        for (z in listOf(1100, 1250)) assertRests("z = $z", clip(roller(z), standing("""{"limb":"hand_R","target":"m.pad_top_L","fingers":[0,-1,0]}"""), false), HAND)
    }

    @Test fun shinsPushTheRollerAndCalvesPullIt() {
        assertRests("extensión", clip(seated(5), seatedLeg("shin", "pad_back_R") + """,{"t":1.6,"move":{"m":{"leverDeg":70}}}"""), LEG)
        assertRests("curl sentado", clip(seated(75), seatedLeg("calf", "pad_front_R") + """,{"t":1.6,"move":{"m":{"leverDeg":10}}}"""), LEG)
    }

    /** El punto de la espinilla va con la pierna: el tobillo queda libre para el autor. */
    @Test fun theAnkleDoesNotMoveAShinContact() {
        fun at(flex: Int): Vec3 {
            val c = clip(seated(5), seatedLeg("shin", "pad_back_R").replace("\"ik\"", "\"angles\":{\"ankle_R.flex\":$flex},\"ik\""))
            val pose = c.poseAt(0f, s, c.scene())
            assertEquals(flex.toFloat(), pose.angles.first { it.joint == "ankle_R" && it.axis == "flex" }.deg, 0.01f)
            return MeasuredSkeleton.contact(s, pose, Limb.FOOT_R, "shin")
        }
        assertEquals(0.0, MeasuredSkeleton.distance(at(-10), at(30)).toDouble(), 0.5)
    }

    @Test fun palmsCarryABallAndAnUprightDumbbell() {
        for (fingers in listOf("0.2,-1,0", "0.3,-1,0.5")) assertRests("pesa, dedos $fingers", clip("""{"id":"k","kind":"KETTLEBELL","position":[0,-260,1390]}""",
            standing("""{"limb":"hand_R","target":"k.cup_R","fingers":[$fingers],"pole":[-0.5,-0.2,-1]}""")), HAND)
        for (z in listOf(1230, 1290)) for (y in listOf(-220, -280)) assertRests("mancuerna a $y, $z", clip("""{"id":"d","kind":"DUMBBELL","position":[0,$y,$z],"rotationDeg":[0,-90,0]}""",
            standing("""{"limb":"hand_R","target":"d.cup_R","fingers":[0,-1,0],"pole":[-0.5,-0.2,-1]}""")), HAND)
    }

    private fun assertFails(message: String, gear: String, ik: String) {
        val e = runCatching { clip(gear, standing(ik), false) }.exceptionOrNull()
        assertTrue("$e", e is AnatomyFormatException && message in e.message!!)
    }

    @Test fun nobodyRestsOnTheAxisOfTheRoller() {
        for (limb in listOf(""""limb":"hand_R","contact":"palm"""", """"limb":"foot_R","contact":"shin"""")) {
            assertFails("es el eje del rodillo", roller(1100), """{$limb,"target":"m.lever"}""")
        }
        assertFails("lever_R", roller(1100), """{"limb":"hand_R","target":"m.lever_R"}""")
    }

    @Test fun aShinHasNoSole() = assertFails("orient none", roller(500), """{"limb":"foot_R","contact":"shin","orient":"flat","target":"m.pad_back_L"}""")

    /** De pie, la mancuerna sí es simétrica aunque su z mire a un lado; tumbada de través, no. */
    @Test fun anUprightDumbbellMayBeMirrored() {
        fun turned(turn: String) = runCatching { clip("""{"id":"d","kind":"DUMBBELL","position":[0,-250,1250],"rotationDeg":$turn}""", standing("""{"limb":"hand_R","target":"d.cup_R"}""")) }
        for (up in listOf("[0,-90,0]", "[0,90,0]")) assertTrue(up, turned(up).isSuccess)
        assertTrue(turned("[0,-60,0]").exceptionOrNull()?.message.orEmpty().contains("mirror"))
    }

    private companion object {
        val HAND = Regex("(wrist|fingers|fingertips|thumb|forearm|elbow)_.*")
        val LEG = Regex("(knee|ankle|toes|hip)_.*")
    }
}
