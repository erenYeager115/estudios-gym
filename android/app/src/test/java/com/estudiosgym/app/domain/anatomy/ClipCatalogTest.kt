package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.Equipment
import com.estudiosgym.app.domain.training.realCatalog
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** El archivo de clips que se publica: la tabla ejercicio → clip y todo lo que sale de ella. */
class ClipCatalogTest {
    private val text = File("src/main/assets/exercise_clips.json").readText()
    private val catalogue = realCatalog().all.map { it.id }.toSet()
    private val model = MeasuredSkeleton.model
    private val library by lazy { parseClipLibrary(text, model.skeleton) }

    /** Cada animación distinta: los clips base y las variantes que cambian material o ángulos. */
    private val everyClip by lazy { everyAnimation(text, model.skeleton) }

    /** Clips de `clips` que ningún ejercicio usa: se prepararían al abrir sin verse nunca. */
    private fun orphanClips(json: String): List<String> {
        val file = Json.parseToJsonElement(json).jsonObject
        val used = (file.getValue("exercises") as JsonObject).values.map { it.jsonObject.getValue("clip").jsonPrimitive.content }.toSet()
        return (file.getValue("clips") as JsonArray).map { it.jsonObject.getValue("id").jsonPrimitive.content }.filterNot { it in used }
    }

    private fun table() = Json.parseToJsonElement(text).jsonObject.getValue("exercises") as JsonObject

    @Test fun everyExerciseOfTheTableIsInTheCatalogue() = assertEquals(emptySet<String>(), table().keys - catalogue)

    @Test fun everyClipOfTheTableExists() {
        val file = Json.parseToJsonElement(text).jsonObject
        val clips = (file.getValue("clips") as JsonArray).map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(emptyList<String>(), table().values.map { it.jsonObject.getValue("clip").jsonPrimitive.content }.filter { it !in clips })
    }

    @Test fun noClipIsLeftWithoutAnExercise() = assertEquals(emptyList<String>(), orphanClips(text))

    @Test fun anOrphanClipIsFound() = assertEquals(
        listOf("suelto"),
        orphanClips("""{"clips":[{"id":"curl"},{"id":"suelto"}],"exercises":{"a":{"clip":"curl"}}}"""),
    )

    @Test fun theExercisesWithoutClipAreExactlyTheListedOnes() {
        assertEquals(148, catalogue.size)
        assertEquals(WITHOUT_CLIP, catalogue - parseClipIds(text))
        for (id in catalogue) assertEquals(id, id !in WITHOUT_CLIP, library.forExercise(id) != null)
    }

    /** Las comprobaciones de [clipProblems] (check, piel en el material y piel estirada) en cada clip y variante. */
    @Test fun everyClipPassesItsChecks() {
        assertTrue(everyClip.isNotEmpty())
        assertEquals(emptySet<String>(), STRETCH_ALLOWED.keys - everyClip.map { it.id }.toSet())
        assertEquals(emptySet<String>(), PIVOTS_ON_PURPOSE.keys - everyClip.map { it.id }.toSet())
        assertEquals(emptySet<String>(), FEET_THAT_PIVOT.keys - everyClip.map { it.id }.toSet())
        assertEquals(emptySet<String>(), SKIN_ALLOWED.keys - everyClip.map { it.id }.toSet())
        val bad = everyClip.flatMap { clip ->
            clipProblems(
                model, clip, STRETCH_ALLOWED[clip.id].orEmpty(), PIVOTS_ON_PURPOSE[clip.id].orEmpty(), FEET_THAT_PIVOT[clip.id].orEmpty(),
            ).map { "${clip.id}: $it" }
        }
        assertTrue(bad.joinToString("\n"), bad.isEmpty())
    }

    @Test fun everyClipDrawsTheGearOfItsExercise() {
        val bad = realCatalog().all.mapNotNull { exercise ->
            val clip = library.forExercise(exercise.id) ?: return@mapNotNull null
            missingGear(exercise.equipment, clip.equipment.map { it.kind }).takeIf { it.isNotEmpty() }?.let { "${exercise.id}: falta $it" }
        }
        assertEquals(emptyList<String>(), bad)
    }

    /** Los pesos muertos y los rumanos declaran que su peso va pegado a las piernas; sin eso [clipProblems] no lo mide. */
    @Test fun theDeadliftsDeclareThatTheWeightStaysByTheLegs() {
        for (id in listOf("peso-muerto", "peso-muerto-sumo", "peso-muerto-rumano", "peso-muerto-rumano-mancuernas", "peso-muerto-piernas-rigidas")) {
            val clip = library.forExercise(id)!!
            val weights = clip.equipment.filter { it.kind == "BARBELL" || it.kind == "DUMBBELL" }.map { it.id }
            assertEquals(id, weights, clip.closeToLegs)
        }
    }

    /** De pie, una barra contra los muslos pasa; la misma 100 mm por delante, no. */
    @Test fun aBarAwayFromTheLegsIsFound() {
        fun bar(y: Int): Clip {
            return parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"closeToLegs":["barra"],
                    "equipment":[{"id":"barra","kind":"BARBELL","position":[0,$y,800]}],"keys":[{"t":0},{"t":1}]}]}""",
                model.skeleton,
            ).single()
        }
        fun gap(y: Int) = gapToLegs(model, bar(y), "barra", 2).maxOf { it.second }
        fun reported(y: Int) = clipProblems(model, bar(y)).any { "se separa de las piernas" in it }
        val touching = (-60 downTo -250 step 5).first { gap(it) >= 0f }
        assertTrue("${gap(touching)}", gap(touching) <= LEG_GAP_MM)
        assertTrue("${gap(touching - 100)}", gap(touching - 100) > LEG_GAP_MM)
        assertFalse(reported(touching))
        assertTrue(reported(touching - 100))
    }

    /** Un antebrazo metido en el cuerpo sale en `clipProblems`; declarado como roce con `cuerpo`, no. */
    @Test fun anArmInsideTheBodyIsFoundUnlessDeclared() {
        fun problems(contacts: String): List<String> {
            val clip = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"mirror":true,$contacts
                    "keys":[{"t":0,"angles":{"shoulder_R.abd":-30,"shoulder_R.rot":70,"elbow_R.flex":70}},{"t":1}]}]}""",
                model.skeleton,
            ).single()
            return armProblems(model, clip)
        }
        assertTrue(problems("").toString(), problems("").isNotEmpty())
        val all = listOf("root", "lumbar", "thoracic", "hip_R", "hip_L").joinToString { "\"$it\"" }
        assertEquals(emptyList<String>(), problems(""""contacts":[{"piece":"cuerpo","body":[$all],"mm":80}],"""))
        // Declarar un roce sin `mm` (o con uno pequeño) no es más estricto que no declarar nada.
        assertEquals(problems("").size, problems(""""contacts":[{"piece":"cuerpo","body":[$all],"mm":1}],""").size)
    }

    /** También se miran las espinillas y la piel de fuera del pecho, que se mueve con la escápula. */
    @Test fun anArmInsideTheShinOrTheOuterChestIsFound() {
        fun into(key: String): List<String> {
            val clip = parseClips("""{"clips":[{"id":"x","nameEs":"X","durationS":1,"mirror":true,"keys":[{"t":0,$key},{"t":1}]}]}""", model.skeleton).single()
            return armsInBody(model, clip).filter { it.mm > BODY_DEPTH_MM }.map { it.into }
        }
        val shin = into(""""angles":{"hip_R.flex":100,"knee_R.flex":100,"lumbar.flex":30,"shoulder_R.flex":40,"shoulder_R.abd":-10,"elbow_R.flex":10}""")
        assertTrue(shin.toString(), "knee_R" in shin)
        val chest = into(""""ik":[{"limb":"hand_R","target":"world:-130,-40,1320","contact":"wrist","orient":"none","pole":[-1,0,-0.3]}]""")
        assertTrue(chest.toString(), "scapula_R" in chest)
    }

    /** El mismo recorrido en dos tramos: con los tiempos según lo andado pasa; con uno el doble de rápido que el otro, no. */
    @Test fun aSuddenChangeOfSpeedIsFound() {
        fun bursts(middle: String, ease: String): List<String> {
            val clip = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"keys":[
                    {"t":0,"ease":"$ease","root":{"position":[0,0,900]}},
                    {"t":$middle,"ease":"${if (ease == "in") "out" else ease}","root":{"position":[0,200,900]}},
                    {"t":1,"root":{"position":[0,400,900]}}]}]}""",
                model.skeleton,
            ).single()
            return speedBursts(model, clip)
        }
        assertEquals(emptyList<String>(), bursts("0.5", "in"))
        assertTrue("arrancar de golpe", bursts("0.5", "linear").isNotEmpty())
        assertTrue("un tramo más rápido que el otro", bursts("0.8", "in").isNotEmpty())
    }

    /** A 400 mm/s con un trozo más lento en medio: a menos de la mitad es un fallo; frenar un poco o pararse del todo, no. */
    @Test fun aNearStopInsideAPhaseIsFound() {
        fun found(middleMmS: Int): List<String> {
            val y = middleMmS * 3 / 10
            val clip = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1.3,"keys":[
                    {"t":0,"ease":"in","root":{"position":[0,0,900]}},
                    {"t":0.5,"ease":"linear","root":{"position":[0,100,900]}},
                    {"t":0.8,"ease":"out","root":{"position":[0,${100 + y},900]}},
                    {"t":1.3,"root":{"position":[0,${200 + y},900]}}]}]}""",
                model.skeleton,
            ).single()
            return nearStops(model, clip)
        }
        assertEquals("casi parada: cuello, raíz y muñecas", 4, found(120).size)
        assertEquals("frenar un poco", emptyList<String>(), found(300))
        assertEquals("parada de verdad", emptyList<String>(), found(0))
    }

    /** Lo mismo moviendo solo un brazo: ni el cuello ni la raíz se mueven, así que solo lo puede ver la muñeca. */
    @Test fun aNearStopOfOnlyAWristIsFound() {
        val clip = parseClips(
            """{"clips":[{"id":"x","nameEs":"X","durationS":1.3,"keys":[
                {"t":0,"ease":"in","angles":{"shoulder_R.flex":0}},
                {"t":0.5,"ease":"linear","angles":{"shoulder_R.flex":10.3}},
                {"t":0.8,"ease":"out","angles":{"shoulder_R.flex":14}},
                {"t":1.3,"angles":{"shoulder_R.flex":24.3}}]}]}""",
            model.skeleton,
        ).single()
        val found = nearStops(model, clip)
        assertEquals(found.toString(), 1, found.size)
        assertTrue(found.single(), "wrist_R" in found.single())
    }

    /** De pie, el cuerpo entero gira sobre sí mismo y arrastra los pies; levantar el talón no es girar. */
    @Test fun aPlantedFootThatTurnsIsFound() {
        fun found(turnDeg: Int, heelDeg: Int): List<String> {
            val clip = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"keys":[
                    {"t":0,"root":{"position":[0,0,880],"rotationDeg":[0,0,0]},"angles":{"ankle_R.flex":0,"toes_R.flex":0}},
                    {"t":1,"root":{"position":[0,0,880],"rotationDeg":[0,0,$turnDeg]},"angles":{"ankle_R.flex":$heelDeg,"toes_R.flex":${-heelDeg}}}]}]}""",
                model.skeleton,
            ).single()
            return turnedSupports(model, clip)
        }
        assertEquals("quietos", emptyList<String>(), found(0, 0))
        assertEquals("talón arriba", emptyList<String>(), found(0, 25).filter { "foot_R" in it })
        assertEquals("los dos pies giran", 2, found(12, 0).size)
    }

    /** En posición de flexión, los dedos de las manos apoyadas pasan a apuntar 12° más hacia fuera. */
    @Test fun aFlatHandThatTurnsOnTheFloorIsFound() {
        fun found(fingersX: String, fingersY: String): Supports {
            fun key(t: Int, x: String, y: String) =
                """{"t":$t,"ease":"linear","ik":[{"limb":"foot_R","target":"world:-110,679.5,168","contact":"ankle","orient":"none","pole":[0,0,-1]},
                {"limb":"hand_R","target":"world:-285,-568.7,17","contact":"palm","orient":"flat","dir":[0,0,1],"fingers":[$x,$y,0],"pole":[-0.6,1,0.8]}],
                "angles":{"ankle_R.flex":-18.7,"toes_R.flex":-31.3,"neck.flex":-12,"ankle_R.rot":-18,"scapula_R.retr":-8,"scapula_R.uprot":-9,"scapula_R.elev":-7},
                "root":{"position":[0,-91.3,413.6],"rotationDeg":[72.3,0,0]}}"""
            val clip = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"mirror":true,"equipment":[{"id":"suelo","kind":"FLOOR"}],
                "keys":[${key(0, "-0.27", "-1")},${key(1, fingersX, fingersY)}]}]}""",
                model.skeleton,
            ).single()
            return supports(model, clip)
        }
        val still = found("-0.27", "-1")
        assertEquals("quietas", emptyList<String>(), still.problems)
        val turning = found("-0.51", "-1")
        for (hand in listOf("hand_R", "hand_L")) {
            assertTrue("$hand se mira poco: ${turning.instants[hand]}", turning.instants.getValue(hand) > 90)
            assertTrue(turning.problems.toString(), turning.problems.any { hand in it })
        }
    }

    /**
     * El cuerpo entero cabecea sobre un eje horizontal, el de los dedos del pie derecho, con los dedos quietos en el suelo:
     * los talones suben 20° o 40° y eso no es girar. Si además da la vuelta sobre la vertical, sí.
     */
    @Test fun aFootThatPitchesOverTheToeAxisOnlyTurnsIfItReallyTurns() {
        val sk = model.skeleton
        val toes = sk.requireJoint("toes_R")
        val axis = sk.joints[toes].axes.getValue("flex")
        assertEquals("el eje de los dedos es horizontal", 0f, axis.z, 0.01f)
        val beta = -atan2(axis.y.toDouble(), axis.x.toDouble())
        fun found(pitchDeg: Double, yawDeg: Double): Supports {
            // Rx(pitch)·Rz(beta) escrito como Rz·Ry·Rx, que es lo que lee el clip.
            val p = Math.toRadians(pitchDeg)
            val x = Math.toDegrees(atan2(sin(p) * cos(beta), cos(p)))
            val y = Math.toDegrees(asin(-sin(p) * sin(beta)))
            val z = Math.toDegrees(atan2(cos(p) * sin(beta), cos(beta))) + yawDeg
            fun clip(end: Vec3) = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"equipment":[{"id":"suelo","kind":"FLOOR"}],"keys":[
                    {"t":0,"ease":"linear","root":{"position":[0,0,880],"rotationDeg":[0,0,${Math.toDegrees(beta)}]},"angles":{"toes_R.flex":0,"toes_L.flex":0}},
                    {"t":1,"root":{"position":[${end.x},${end.y},${end.z}],"rotationDeg":[$x,$y,$z]},"angles":{"toes_R.flex":${-pitchDeg},"toes_L.flex":${-pitchDeg}}}]}]}""",
                sk,
            ).single()
            // La raíz se lleva lo que haga falta, instante a instante, para que los dedos derechos no se muevan.
            val base = Vec3(0f, 0f, 880f)
            val raw = clip(base)
            fun toeAt(c: Clip, t: Float) = sk.solve(c.poseAt(t, sk, c.scene()))[toes].apply(sk.joints[toes].center)
            val from = toeAt(raw, 0f)
            val to = toeAt(raw, 1f)
            return supports(model, clip(Vec3(base.x + from.x - to.x, base.y + from.y - to.y, base.z + from.z - to.z)))
        }
        for (pitch in listOf(40.0, 20.0)) {
            val still = found(pitch, 0.0)
            assertTrue("se mira poco: ${still.instants}", still.instants.getValue("foot_R") > 90)
            assertEquals("cabeceo de $pitch°", emptyList<String>(), still.problems.filter { "foot_R" in it })
        }
        for (pitch in listOf(40.0, 20.0)) for (yaw in listOf(8.0, -8.0)) {
            val turning = found(pitch, yaw)
            assertTrue("se mira poco: ${turning.instants}", turning.instants.getValue("foot_R") > 90)
            assertTrue("cabeceo de $pitch° con giro de $yaw°: ${turning.problems}", turning.problems.any { "foot_R" in it })
        }
    }

    /** Si un apoyo de una flexión flota, `supports` deja de mirarlo: aquí se ve. En las de rodillas los pies van en el aire. */
    @Test fun pushUpsKeepTheirHandsAndFeetDown() {
        val hands = listOf("hand_R", "hand_L")
        val all = hands + listOf("foot_R", "foot_L")
        val planted = mapOf(
            "flexiones" to all, "flexiones-inclinadas" to all, "flexiones-declinadas" to all, "flexiones-arqueras" to all,
            "flexiones-rodillas" to hands, "flexiones-cerradas-rodillas" to hands,
        )
        val problems = planted.flatMap { (id, limbs) ->
            val seen = supports(model, everyClip.single { it.id == id }).instants
            limbs.filter { seen.getValue(it) < 95 }.map { "$id: $it apoyado solo en ${seen[it]} de 101 instantes" }
        }
        assertEquals(emptyList<String>(), problems)
    }

    /**
     * Lo que hace arquera a esta flexión (su ficha: «baja hacia una mano», «el otro brazo se queda estirado hacia el lado»): en el
     * fondo de cada lado, un brazo doblado, el otro casi recto y los hombros idos hacia la mano que trabaja.
     */
    @Test fun theArcherPushUpGoesToOneHandWithTheOtherArmStraight() {
        val clip = everyClip.single { it.id == "flexiones-arqueras" }
        val sk = model.skeleton
        val gear = clip.scene()
        fun shoulders(t: Float): Vec3 {
            val world = sk.solve(clip.poseAt(t, sk, gear))
            val (r, l) = listOf("shoulder_R", "shoulder_L").map { id -> sk.requireJoint(id).let { world[it].apply(sk.joints[it].center) } }
            return Vec3((r.x + l.x) / 2, (r.y + l.y) / 2, (r.z + l.z) / 2)
        }
        val centre = shoulders(0f)
        val half = clip.durationS / 2
        for ((from, works, straight, way) in listOf(Side(0f, "R", "L", -1), Side(half, "L", "R", 1))) {
            val bottom = (0..100).map { from + half * it / 100 }.minBy { shoulders(it).z }
            val pose = clip.poseAt(bottom, sk, gear)
            fun elbow(side: String) = pose.angles.filter { it.joint == "elbow_$side" && it.axis == "flex" }.sumOf { it.deg.toDouble() }
            val moved = way * (shoulders(bottom).x - centre.x)
            val seen = "t=%.2f, trabaja $works: codo $works %.0f°, codo $straight %.0f°, hombros %.0f mm hacia esa mano".format(bottom, elbow(works), elbow(straight), moved)
            assertTrue(seen, elbow(straight) <= 20)
            assertTrue(seen, elbow(works) >= 100)
            assertTrue(seen, moved >= 180)
        }
    }

    private data class Side(val from: Float, val works: String, val straight: String, val way: Int)

    /** El permiso de pivotar es solo de los pies de las arqueras y tiene tope: con él se pasa de 5° y no de 10. */
    @Test fun onlyTheArcherFeetMayPivotAndOnlyUpToTheirLimit() {
        val feet = mapOf("foot_R" to 10.0, "foot_L" to 10.0)
        assertEquals(mapOf("flexiones-arqueras" to feet), FEET_THAT_PIVOT)
        val archer = everyClip.single { it.id == "flexiones-arqueras" }
        val hands = PIVOTS_ON_PURPOSE.getValue(archer.id)
        assertEquals("sin permiso", listOf("foot_L", "foot_R"), turnedSupports(model, archer, hands).map { it.substringAfter(": ").substringBefore(' ') }.sorted())
        assertEquals("con permiso", emptyList<String>(), turnedSupports(model, archer, hands, feet))

        fun turning(deg: Int, max: Map<String, Double>): Int {
            val clip = parseClips(
                """{"clips":[{"id":"x","nameEs":"X","durationS":1,"keys":[
                    {"t":0,"root":{"position":[0,0,880],"rotationDeg":[0,0,0]}},{"t":1,"root":{"position":[0,0,880],"rotationDeg":[0,0,$deg]}}]}]}""",
                model.skeleton,
            ).single()
            return turnedSupports(model, clip, turnMax = max).size
        }
        assertEquals("8° sin permiso", 2, turning(8, emptyMap()))
        assertEquals("8° con permiso", 0, turning(8, feet))
        assertEquals("8° con permiso solo para un pie", 1, turning(8, feet - "foot_L"))
        assertEquals("12° con permiso", 2, turning(12, feet))
        assertEquals("permiso que sobra", 2, turning(2, feet))
    }

    /**
     * El pie de atrás de una zancada, desde que se apoya hasta que despega: se mira en todos los instantes, los dedos pisan, la planta no
     * se ladea y no gira sobre el suelo. El giro se cuenta desde el principio del apoyo, también si el pie se desliza (caminando).
     */
    @Test fun theBackFootOfALungeRestsOnItsToesWithoutTilting() {
        val sk = model.skeleton
        // Clip, pie y desde cuándo hasta cuándo es el de atrás y está en el suelo; en un bucle puede pasar del final.
        val back = listOf(
            BackFoot("zancada-mancuernas", "foot_L", 0f, 2f),
            BackFoot("zancada-inversa", "foot_L", 0.9f, 3.1f), BackFoot("zancada-inversa", "foot_R", 4.9f, 7.1f),
            BackFoot("zancada-caminando", "foot_L", 6f, 8.6f), BackFoot("zancada-caminando", "foot_R", 2f, 4.6f),
        )
        val problems = back.flatMap { (id, foot, from, to) ->
            val clip = everyClip.single { it.id == id }
            val gear = clip.scene()
            val limb = Limb.entries.single { it.id == foot }
            val side = foot.substringAfter('_')
            val outward = EndFrame(sk, limb).first
            val looked = supports(model, clip).times.getValue(foot)
            var start: List<Vec3>? = null
            (0..100).map { clip.durationS * it / 100 }.flatMap { listOf(it, it + clip.durationS) }.filter { it in from..to }.distinct().sorted().flatMap { t ->
                val at = if (t > clip.durationS) t - clip.durationS else t
                val pose = clip.poseAt(at, sk, gear)
                val world = sk.solve(pose)
                val toes = boneAxes(world[sk.requireJoint("toes_$side")])
                val turn = twistAboutVertical(start ?: toes.also { start = it }, toes)
                val foot3 = boneAxes(world[sk.requireJoint("ankle_$side")])
                val tilt = Math.toDegrees(asin((0..2).sumOf { outward[it] * foot3[it].z }.coerceIn(-1.0, 1.0)))
                val low = lowestSkin(model, limb, pose)
                listOfNotNull(
                    "no se mira".takeIf { looked.none { kotlin.math.abs(it - at) < 1e-3f } },
                    "los dedos quedan a %.0f mm del suelo".format(low).takeIf { low > 5 },
                    "el pie se ladea %.0f°".format(tilt).takeIf { kotlin.math.abs(tilt) > 10 },
                    "el pie gira %.0f°".format(turn).takeIf { kotlin.math.abs(turn) > 5 },
                ).map { "$id $foot t=%.2f: $it".format(at) }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private data class BackFoot(val clip: String, val foot: String, val from: Float, val to: Float)

    /** El material de `needed` sin ninguna pieza en `drawn`. Las máquinas y el soporte se montan como se puede: no se miran. */
    private fun missingGear(needed: List<Equipment>, drawn: List<String>): List<Equipment> =
        needed.filter { gear -> PIECES[gear]?.none { it in drawn } == true }

    @Test fun edgesOverTheAllowanceAndUnneededAllowancesFail() {
        assertEquals(emptyList<String>(), stretchProblems(mapOf("lats_L" to 3), mapOf("lats_L" to 3)))
        assertEquals(listOf("piel estirada: lats_L: 4 aristas (se admiten 3)"), stretchProblems(mapOf("lats_L" to 4), mapOf("lats_L" to 3)))
        assertEquals(listOf("piel estirada: lats_L: 1 aristas (se admiten 0)"), stretchProblems(mapOf("lats_L" to 1), emptyMap()))
        assertEquals(listOf("sobra el permiso de lats_L: ya no se estira ninguna arista"), stretchProblems(emptyMap(), mapOf("lats_L" to 3)))
    }

    // --- El formato de la tabla, con clips de prueba ---

    private fun lib(exercises: String) = parseClipLibrary(
        """{"clips":[{"id":"curl","nameEs":"Curl","durationS":1,"mirror":true,
            "equipment":[{"id":"barra","kind":"BARBELL","position":[0,-900,400]}],
            "keys":[{"t":0,"angles":{"forearm_R.pron":10}},{"t":1,"angles":{"elbow_R.flex":90,"forearm_R.pron":20}}]}],
            "exercises":{$exercises}}""",
        MeasuredSkeleton.body,
    )

    private fun angle(clip: Clip, name: String, at: Float): Float =
        clip.poseAt(at, MeasuredSkeleton.body, clip.scene()).angles.firstOrNull { "${it.joint}.${it.axis}" == name }?.deg ?: 0f

    @Test fun aPlainEntrySharesTheClip() {
        val l = lib(""""a":{"clip":"curl"},"b":{"clip":"curl"}""")
        assertSame(l.clips.single(), l.forExercise("a"))
        assertSame(l.forExercise("a"), l.forExercise("b"))
        assertNull(l.forExercise("curl"))
        assertEquals(setOf("a", "b"), l.exerciseIds)
    }

    @Test fun aVariantReplacesAndAddsEquipment() {
        val clip = lib(""""v":{"clip":"curl","equipment":[{"id":"barra","kind":"EZ_BAR","position":[0,-900,500]},{"id":"banco","kind":"FLAT_BENCH","position":[0,900,0]}]}""")
            .forExercise("v")!!
        assertEquals(listOf("barra" to "EZ_BAR", "banco" to "FLAT_BENCH"), clip.equipment.map { it.id to it.kind })
        assertEquals("v", clip.id)
        assertNotNull(clip.scene().point("banco.top"))
    }

    /** Un ángulo de `params` vale en todo el clip y en los dos lados si el clip es de espejo. */
    @Test fun aVariantFixesAnglesForTheWholeClip() {
        val l = lib(""""v":{"clip":"curl","params":{"angles":{"forearm_R.pron":80}}}""")
        val clip = l.forExercise("v")!!
        for (t in listOf(0f, 0.5f, 1f)) for (side in listOf("R", "L")) assertEquals(80f, angle(clip, "forearm_$side.pron", t), 0.01f)
        assertEquals(90f, angle(clip, "elbow_L.flex", 1f), 0.01f)
        assertEquals("el clip base no cambia", 10f, angle(l.clips.single(), "forearm_R.pron", 0f), 0.01f)
    }

    @Test fun aWrongTableIsRejectedNamingTheExercise() {
        for ((wrong, word) in listOf(
            """"v":{"clip":"nada"}""" to "nada",
            """"v":{"clip":"curl","grip":1}""" to "grip",
            """"v":{"clip":"curl","params":{"tempo":2}}""" to "tempo",
            """"v":{"clip":"curl","params":{"angles":{"forearm_R.pron":400}}}""" to "forearm_R.pron",
            """"v":{"clip":"curl","equipment":[{"id":"barra","kind":"NADA"}]}""" to "NADA",
        )) {
            val message = assertThrows(wrong, AnatomyFormatException::class.java) { lib(wrong) }.message!!
            assertTrue(message, word in message && "v" in message)
        }
    }

    companion object {
        /** Con qué piezas se dibuja cada material del catálogo. */
        private val PIECES: Map<Equipment, Set<String>> = mapOf(
            Equipment.BARBELL to setOf("BARBELL", "EZ_BAR"),
            Equipment.DUMBBELL to setOf("DUMBBELL"),
            Equipment.CABLE to setOf("CABLE"),
            Equipment.BENCH to setOf("FLAT_BENCH", "INCLINE_BENCH"),
            Equipment.PULLUP_BAR to setOf("PULLUP_BAR"),
        )

        /**
         * Aristas de piel que se admiten fuera de margen, clip → pieza → cuántas como mucho: un clip correcto que deja unas pocas
         * no se deforma fuera de técnica. **Tiene que quedar vacía tras el reajuste final de los pesos.**
         */
        val STRETCH_ALLOWED: Map<String, Map<String, Int>> = mapOf("sentadilla-frontal" to mapOf("chest_mid_R" to 1))

        /**
         * Manos apoyadas que giran porque lo manda la ficha, clip → manos: solo se les descuenta el giro que piden sus `fingers`.
         * Arqueras: «Deja que la mano del brazo estirado gire en el suelo para que el brazo no se retuerza».
         */
        val PIVOTS_ON_PURPOSE: Map<String, Set<String>> = mapOf("flexiones-arqueras" to setOf("hand_R", "hand_L"))

        /**
         * Pies que pivotan sobre la punta porque lo pide el ejercicio, clip → pie → grados como mucho. En las arqueras el cuerpo entero se
         * va hacia una mano y los pies acompañan; sin eso deja de ser una arquera.
         */
        val FEET_THAT_PIVOT: Map<String, Map<String, Double>> = mapOf("flexiones-arqueras" to mapOf("foot_R" to 10.0, "foot_L" to 10.0))

        /** Ejercicios que todavía no tienen animación. Cada tarea de familia quita los suyos. */
        private val WITHOUT_CLIP = setOf(
        "aperturas-mancuernas", "aperturas-polea", "contractora-pecho", "cruce-polea-baja",
        "remo-barra", "remo-t",
        "remo-mancuernas-inclinado", "remo-banco-inclinado", "remo-polea-sentado", "remo-maquina", "jalon-pecho", "jalon-agarre-cerrado",
        "jalon-brazos-rectos", "dominada-supinacion", "dominada-negativa", "dominada-asistida", "remo-invertido", "face-pull",
        "elevaciones-y-t", "pullover-mancuerna", "encogimientos-barra", "encogimientos-mancuernas", "superman",
        "press-militar-barra", "press-hombro-mancuernas-sentado", "press-hombro-mancuernas-pie", "press-arnold", "press-hombro-maquina",
        "flexiones-pica", "elevaciones-laterales", "elevaciones-laterales-polea", "elevaciones-laterales-maquina", "pajaros-mancuernas",
        "pajaros-banco", "contractora-inversa", "pajaros-polea", "elevaciones-frontales", "rotacion-externa-polea", "remo-menton", "curl-barra",
        "curl-mancuernas", "curl-martillo", "curl-inclinado", "curl-concentrado", "curl-predicador-maquina", "curl-predicador-barra", "curl-polea",
        "curl-martillo-cuerda", "extension-polea-barra", "extension-polea-cuerda", "extension-sobre-cabeza-polea",
        "extension-sobre-cabeza-mancuerna", "patada-triceps", "press-frances", "maquina-triceps", "fondos-asistidos",
        "fondos-triceps", "fondos-banco", "flexiones-diamante",
        "extension-cuadriceps", "sentadilla-pared", "sentadilla-pared-una-pierna",
        "curl-femoral-tumbado", "curl-femoral-sentado", "curl-femoral-pie", "curl-femoral-mancuerna",
        "curl-femoral-deslizante", "curl-nordico",
        "puente-mantenido", "patada-gluteo-polea", "patada-gluteo-suelo",
        "maquina-abductora", "abduccion-polea", "abduccion-tumbado", "maquina-aductora", "gemelos-pie-maquina", "gemelos-sentado-maquina",
        "gemelos-prensa", "gemelos-mancuernas", "gemelos-barra", "gemelos-sentado-mancuerna", "gemelos-peso-corporal", "gemelos-una-pierna",
        "crunch", "crunch-polea", "crunch-maquina", "elevacion-piernas-suelo", "elevacion-rodillas-colgado", "elevacion-piernas-colgado",
        "bicicleta", "giro-ruso", "dead-bug", "press-pallof", "lenador-polea", "plancha", "plancha-lateral", "hollow", "plancha-copenhague", "l-sit",
        "curl-muneca", "curl-muneca-inverso", "colgarse-barra", "paseo-granjero",
        )
    }
}
