package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.Piece
import com.estudiosgym.app.domain.anatomy.PieceKind
import com.estudiosgym.app.domain.anatomy.PieceStyle
import com.estudiosgym.app.domain.anatomy.Joint2
import com.estudiosgym.app.domain.anatomy.Side
import com.estudiosgym.app.domain.anatomy.Skeleton
import com.estudiosgym.app.domain.anatomy.poseAt
import com.estudiosgym.app.domain.anatomy.solve
import com.estudiosgym.app.domain.anatomy.Vec3
import com.estudiosgym.app.domain.anatomy.ZoneKind
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseMuscleInfo
import com.estudiosgym.app.domain.anatomy.parseZones
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.anatomy.wrapAngle
import kotlin.math.PI
import kotlin.math.abs
import com.estudiosgym.app.domain.anatomy.MIN_ZONE_SIGHT
import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MuscleSceneTest {

    private fun piece(
        index: Int, id: String, kind: PieceKind, muscle: Muscle?, side: Side,
        min: Vec3 = Vec3(0f, 0f, 0f), max: Vec3 = Vec3(1f, 1f, 1f),
    ) = Piece(index, id, "Pieza $id", kind, muscle, side, 0, false, min, max, 0, 0, 0, 0)

    private val pieces = listOf(
        piece(0, "biceps_brachii_L", PieceKind.MUSCLE, Muscle.BICEPS_BRACHII, Side.LEFT),
        piece(1, "biceps_brachii_R", PieceKind.MUSCLE, Muscle.BICEPS_BRACHII, Side.RIGHT, Vec3(-10f, 0f, 5f), Vec3(-2f, 4f, 20f)),
        piece(2, "serratus_anterior_R", PieceKind.MUSCLE, Muscle.SERRATUS, Side.RIGHT),
        piece(3, "brachialis_R", PieceKind.MUSCLE, Muscle.BRACHIALIS, Side.RIGHT),
        piece(4, "brachialis_L", PieceKind.MUSCLE, Muscle.BRACHIALIS, Side.LEFT),
        piece(5, "pectoralis_minor_R", PieceKind.MUSCLE, null, Side.RIGHT),
        piece(6, "triceps_brachii_R", PieceKind.MUSCLE, Muscle.TRICEPS_BRACHII, Side.RIGHT),
        piece(7, "skull_C", PieceKind.BONE, null, Side.CENTER),
        piece(8, "humerus_R", PieceKind.BONE, null, Side.RIGHT),
        piece(9, "humerus_L", PieceKind.BONE, null, Side.LEFT),
        // Un músculo central (como el recto abdominal en algunos modelos): sus piezas `C` también cuentan.
        piece(10, "deltoid_C", PieceKind.MUSCLE, Muscle.DELT_FRONT, Side.CENTER),
    )
    private val tiny = AnatomyModel(
        pieces, Vec3(0f, 0f, 0f), Vec3(1f, 1f, 1f), ByteBuffer.allocate(0), ByteBuffer.allocate(0), 18, Skeleton(listOf(Joint2("root", null, Vec3(0f, 0f, 0f), emptyMap(), emptyMap()))),
    )

    private fun info(synergists: List<Muscle> = emptyList(), antagonists: List<Muscle> = emptyList()) =
        MuscleInfo("Resumen", emptyList(), synergists, antagonists, null)

    private fun styles(
        muscle: Muscle, tab: MuscleTab, info: MuscleInfo = info(),
    ) = muscleSheetStyles(tiny, muscle, tab, info).toList()

    // --- Músculo y Qué hace ---

    @Test fun muscleTabSelectsTheMuscleAndDimsBones() {
        val s = styles(Muscle.BICEPS_BRACHII, MuscleTab.MUSCLE)
        assertEquals(PieceStyle.SELECTED, s[1])
        assertEquals(PieceStyle.DIMMED, s[7]) // hueso central
        assertEquals(PieceStyle.DIMMED, s[8]) // hueso del lado derecho
    }

    @Test fun leftSideIsHiddenEvenForTheSelectedMuscleAndBones() {
        val s = styles(Muscle.BICEPS_BRACHII, MuscleTab.MUSCLE)
        assertEquals(PieceStyle.HIDDEN, s[0])
        assertEquals(PieceStyle.HIDDEN, s[4])
        assertEquals(PieceStyle.HIDDEN, s[9])
    }

    @Test fun otherMusclesAndUnlistedMusclesAreHiddenInTheMuscleTab() {
        val s = styles(Muscle.BICEPS_BRACHII, MuscleTab.MUSCLE, info(synergists = listOf(Muscle.BRACHIALIS)))
        for (i in listOf(2, 3, 5, 6, 10)) assertEquals("pieza $i", PieceStyle.HIDDEN, s[i])
    }

    @Test fun centralPiecesOfTheMuscleAreSelected() {
        assertEquals(PieceStyle.SELECTED, styles(Muscle.DELT_FRONT, MuscleTab.MUSCLE)[10])
    }

    @Test fun doesAndExercisesLookLikeMuscle() {
        val base = styles(Muscle.BICEPS_BRACHII, MuscleTab.MUSCLE, info(listOf(Muscle.BRACHIALIS), listOf(Muscle.TRICEPS_BRACHII)))
        for (tab in listOf(MuscleTab.DOES, MuscleTab.EXERCISES)) {
            assertEquals(tab.name, base, styles(Muscle.BICEPS_BRACHII, tab, info(listOf(Muscle.BRACHIALIS), listOf(Muscle.TRICEPS_BRACHII))))
        }
    }

    @Test fun theBaseBodyIsHiddenInEveryTab() {
        val base = real.pieces.filter { it.kind == PieceKind.BASE }
        assertEquals(3, base.size)
        for (muscle in Muscle.entries) for (tab in MuscleTab.entries) {
            val s = muscleSheetStyles(real, muscle, tab, infos.getValue(muscle))
            assertTrue("$muscle $tab", base.all { s[it.index] == PieceStyle.HIDDEN })
        }
    }

    // --- Trabaja con ---

    @Test fun worksWithColoursSynergistsAndAntagonists() {
        val s = styles(Muscle.BICEPS_BRACHII, MuscleTab.WORKS_WITH, info(listOf(Muscle.BRACHIALIS), listOf(Muscle.TRICEPS_BRACHII)))
        assertEquals(PieceStyle.SELECTED, s[1])
        assertEquals(PieceStyle.SYNERGIST, s[3])
        assertEquals(PieceStyle.ANTAGONIST, s[6])
        assertEquals(PieceStyle.DIMMED, s[8])
        assertEquals(PieceStyle.DIMMED, s[7])
    }

    @Test fun worksWithHidesTheLeftSideAndUnrelatedMuscles() {
        val s = styles(Muscle.BICEPS_BRACHII, MuscleTab.WORKS_WITH, info(listOf(Muscle.BRACHIALIS), listOf(Muscle.TRICEPS_BRACHII)))
        assertEquals(PieceStyle.HIDDEN, s[0])
        assertEquals(PieceStyle.HIDDEN, s[4]) // sinergista del lado izquierdo
        assertEquals(PieceStyle.HIDDEN, s[2]) // serrato: no está relacionado
        assertEquals(PieceStyle.HIDDEN, s[5]) // músculo no listado
        assertEquals(PieceStyle.HIDDEN, s[9])
    }

    @Test fun emptyListsAreFine() {
        val s = styles(Muscle.SERRATUS, MuscleTab.WORKS_WITH, info())
        assertEquals(PieceStyle.SELECTED, s[2])
        assertEquals(1, s.count { it == PieceStyle.SELECTED })
        assertTrue(s.none { it == PieceStyle.SYNERGIST || it == PieceStyle.ANTAGONIST })
    }

    @Test fun aMuscleListedTwiceKeepsTheSynergistStyleAndNeverOverridesItself() {
        val s = styles(
            Muscle.BICEPS_BRACHII, MuscleTab.WORKS_WITH,
            info(listOf(Muscle.BRACHIALIS, Muscle.BICEPS_BRACHII), listOf(Muscle.BRACHIALIS)),
        )
        assertEquals(PieceStyle.SELECTED, s[1])
        assertEquals(PieceStyle.SYNERGIST, s[3])
    }

    @Test fun oneStylePerPiece() {
        assertEquals(pieces.size, muscleSheetStyles(tiny, Muscle.BICEPS_BRACHII, MuscleTab.MUSCLE, info()).size)
    }

    // --- Encuadre ---

    @Test fun frameBoxIsTheRightAndCentreBoxOfTheMuscle() {
        val (min, max) = sheetFrameBox(tiny, Muscle.BICEPS_BRACHII, emptyList())!!
        assertEquals(Vec3(-10f, 0f, 5f), min) // solo la pieza R; la L (0..1) se ignora
        assertEquals(Vec3(-2f, 4f, 20f), max)
    }

    @Test fun frameBoxGrowsToIncludeZonesFarFromTheMuscle() {
        val far = MuscleZone(ZoneKind.INSERTION, "humerus_R", Vec3(-5f, 2f, -40f), 12f, "Lejos", "p")
        val (min, max) = sheetFrameBox(tiny, Muscle.BICEPS_BRACHII, listOf(far))!!
        assertEquals(-52f, min.z, 0.001f)
        assertEquals(20f, max.z, 0.001f)
        assertEquals(-17f, min.x, 0.001f) // el centro menos el radio
    }

    @Test fun frameBoxIsNullWhenThereAreNoPiecesOnTheRight() {
        assertEquals(null, sheetFrameBox(tiny, Muscle.QUADRICEPS, emptyList()))
    }

    // --- Con el modelo real ---

    private val real = parseAnatomy(File("src/main/assets/anatomy.bin").readBytes())
    private val infos = parseMuscleInfo(File("src/main/assets/anatomy_es.json").readText(Charsets.UTF_8))
    private val zones = parseZones(File("src/main/assets/anatomy_zones.json").readText(Charsets.UTF_8))

    @Test fun everyMuscleHasASelectedPieceOnTheRightOrCentreInEveryTab() {
        for (muscle in Muscle.entries) for (tab in MuscleTab.entries) {
            val s = muscleSheetStyles(real, muscle, tab, infos.getValue(muscle))
            val selected = real.pieces.filter { s[it.index] == PieceStyle.SELECTED }
            assertTrue("$muscle $tab sin pieza resaltada", selected.isNotEmpty())
            assertTrue("$muscle $tab resalta algo que no es suyo", selected.all { it.muscle == muscle })
            assertTrue("$muscle $tab resalta el lado izquierdo", selected.none { it.side == Side.LEFT })
        }
    }

    @Test fun realSheetNeverShowsTheLeftSideOrMusclesOutsideTheMuscleAndItsRelatives() {
        for (muscle in Muscle.entries) for (tab in MuscleTab.entries) {
            val info = infos.getValue(muscle)
            val s = muscleSheetStyles(real, muscle, tab, info)
            val allowed = if (tab == MuscleTab.WORKS_WITH) setOf(muscle) + info.synergists + info.antagonists else setOf(muscle)
            for (p in real.pieces) {
                if (s[p.index] == PieceStyle.HIDDEN) continue
                assertTrue("$muscle $tab muestra ${p.id} del lado izquierdo", p.side != Side.LEFT)
                if (p.kind == PieceKind.MUSCLE) assertTrue("$muscle $tab muestra ${p.id}", p.muscle in allowed)
                else assertEquals("${p.id}", PieceStyle.DIMMED, s[p.index])
            }
        }
    }

    @Test fun realSheetColoursEverySynergistAndAntagonistThatHasARightOrCentrePiece() {
        for (muscle in Muscle.entries) {
            val info = infos.getValue(muscle)
            val s = muscleSheetStyles(real, muscle, MuscleTab.WORKS_WITH, info)
            for (other in info.synergists) {
                val has = real.piecesOf(other).any { it.side != Side.LEFT }
                assertEquals("$muscle sinergista $other", has, real.piecesOf(other).any { s[it.index] == PieceStyle.SYNERGIST })
            }
            for (other in info.antagonists) {
                val has = real.piecesOf(other).any { it.side != Side.LEFT }
                assertEquals("$muscle antagonista $other", has, real.piecesOf(other).any { s[it.index] == PieceStyle.ANTAGONIST })
            }
        }
    }

    @Test fun realFrameBoxContainsTheMuscleAndEveryZoneSphere() {
        for (muscle in Muscle.entries) {
            val list = zones[muscle].orEmpty()
            val (min, max) = sheetFrameBox(real, muscle, list)!!
            for (p in real.piecesOf(muscle).filter { it.side != Side.LEFT }) {
                assertTrue("$muscle ${p.id}", p.min.x >= min.x && p.min.y >= min.y && p.min.z >= min.z)
                assertTrue("$muscle ${p.id}", p.max.x <= max.x && p.max.y <= max.y && p.max.z <= max.z)
            }
            for (z in list) {
                assertTrue("$muscle ${z.boneEs}", z.center.x - z.radius >= min.x - 0.01f && z.center.x + z.radius <= max.x + 0.01f)
                assertTrue("$muscle ${z.boneEs}", z.center.z - z.radius >= min.z - 0.01f && z.center.z + z.radius <= max.z + 0.01f)
            }
            assertTrue("$muscle caja sin volumen", max.x > min.x && max.y > min.y && max.z > min.z)
        }
    }

    // --- Encuadre de las animaciones y tarjetas vivas ---

    private val realModel by lazy { parseAnatomy(File("src/main/assets/anatomy.bin").readBytes()) }
    private val realZones by lazy { parseZones(File("src/main/assets/anatomy_zones.json").readText()) }

    private fun FloatArray.has(p: Vec3, tolerance: Float = 0.5f) = (indices step 3).any {
        kotlin.math.abs(this[it] - p.x) < tolerance && kotlin.math.abs(this[it + 1] - p.y) < tolerance && kotlin.math.abs(this[it + 2] - p.z) < tolerance
    }

    @Test fun movementFramePointsFollowTheMuscleItsTendonsAndTheMovingBone() {
        val m = com.estudiosgym.app.domain.anatomy.MOVEMENTS.getValue("elbow-flexion")
        val zones = realZones.getValue(Muscle.BICEPS_BRACHII)
        val points = movementFramePoints(realModel, Muscle.BICEPS_BRACHII, m, zones)!!
        val s = realModel.skeleton
        val wrist = s.joints[s.indexOf("wrist_R")].center
        for (t in listOf(0f, 0.5f, 1f)) {
            val moved = s.solve(poseAt(m, t))
            val radius = zones.first { it.pieceId.startsWith("radius") }
            // El tendón va con el radio (codo o antebrazo, según a qué segmento siga esa parte del hueso).
            assertTrue("t=$t", points.has(moved[s.indexOf("elbow_R")].apply(radius.center)) || points.has(moved[s.indexOf("forearm_R")].apply(radius.center)))
            val from = s.joints[s.indexOf("forearm_R")].center
            // El 60 % del antebrazo, tanto colgando como con el codo doblado.
            val end = Vec3(from.x + (wrist.x - from.x) * 0.6f, from.y + (wrist.y - from.y) * 0.6f, from.z + (wrist.z - from.z) * 0.6f)
            assertTrue("t=$t", points.has(moved[s.indexOf("forearm_R")].apply(end)))
        }
    }

    /** Una postura con una articulación que no existe no cierra la app: se encuadra el reposo, que es lo que dibuja la vista. */
    @Test fun anUnknownJointFramesTheBodyAtRest() {
        val bad = com.estudiosgym.app.domain.anatomy.Movement("x", emptyList(), listOf(com.estudiosgym.app.domain.anatomy.JointRotation("ala", "flex", 0f, 90f)))
        val points = movementFramePoints(realModel, Muscle.QUADRICEPS, bad, emptyList())!!
        val (min, max) = sheetFrameBox(realModel, Muscle.QUADRICEPS, emptyList())!!
        for (i in points.indices step 3) assertTrue(points[i] in min.x - 1f..max.x + 1f && points[i + 2] in min.z - 1f..max.z + 1f)
    }

    /** Todas las tarjetas: lo que hay que ver cabe, está centrado y llena la vista de 932×630 del móvil de prueba. */
    @Test fun everyCardFillsItsView() {
        val aspect = 932f / 630f
        val info = com.estudiosgym.app.domain.anatomy.parseMuscleInfo(File("src/main/assets/anatomy_es.json").readText())
        for ((muscle, i) in info) for (f in i.functions) {
            val m = com.estudiosgym.app.domain.anatomy.MOVEMENTS.getValue(f.movement)
            val points = movementFramePoints(realModel, muscle, m, realZones[muscle].orEmpty())!!
            val camera = movementCamera(realModel, muscle, m).also { it.frame(points, aspect) }
            val vp = FloatArray(16).also { camera.viewProjection(aspect, it) }
            var x0 = 9f; var x1 = -9f; var y0 = 9f; var y1 = -9f
            for (k in points.indices step 3) {
                fun row(r: Int) = vp[r] * points[k] + vp[4 + r] * points[k + 1] + vp[8 + r] * points[k + 2] + vp[12 + r]
                x0 = minOf(x0, row(0) / row(3)); x1 = maxOf(x1, row(0) / row(3)); y0 = minOf(y0, row(1) / row(3)); y1 = maxOf(y1, row(1) / row(3))
            }
            val what = "$muscle ${f.movement}: x $x0..$x1, y $y0..$y1"
            assertTrue(what, x0 >= -1f && x1 <= 1f && y0 >= -1f && y1 <= 1f)
            assertTrue("descentrado: $what", kotlin.math.abs(x0 + x1) < 0.05f && kotlin.math.abs(y0 + y1) < 0.05f)
            if (camera.distance > camera.minDistance) assertTrue("pequeño: $what", maxOf(x1 - x0, y1 - y0) > 1.7f)
        }
    }

    @Test fun framePointsAreNullForAMuscleWithoutPieces() {
        val m = com.estudiosgym.app.domain.anatomy.MOVEMENTS.getValue("elbow-flexion")
        assertEquals(null, movementFramePoints(tiny, Muscle.QUADRICEPS, m, emptyList()))
    }

    // --- Zonas tocables ---

    @Test fun withoutAHighlightedZoneEveryZoneKeepsItsColour() {
        val zones = realZones.getValue(Muscle.BICEPS_BRACHII)
        val tints = zoneTints(zones, null)
        assertEquals(zones, tints.zones)
        for ((i, zone) in zones.withIndex()) {
            assertArrayEquals(ZoneColors.of(zone.kind), tints.colors.copyOfRange(3 * i, 3 * i + 3), 0f)
            assertArrayEquals(floatArrayOf(zone.center.x, zone.center.y, zone.center.z, zone.radius), tints.centers.copyOfRange(4 * i, 4 * i + 4), 0f)
        }
    }

    /** Las demás se mezclan al 65 % con el hueso, y la destacada se pinta la última para que ninguna la tape. */
    @Test fun theHighlightedZoneKeepsItsColourAndGoesLast() {
        val zones = realZones.getValue(Muscle.TRICEPS_BRACHII)
        val tints = zoneTints(zones, 0)
        assertEquals(listOf(zones[1], zones[2], zones[0]), tints.zones)
        assertArrayEquals(ZoneColors.of(zones[0].kind), tints.colors.copyOfRange(6, 9), 0f)
        val faded = ZoneColors.of(zones[1].kind)
        for (k in 0..2) assertEquals(faded[k] + (PieceColors.SHEET_BONE[k] - faded[k]) * 0.65f, tints.colors[k], 1e-6f)
        assertEquals(zones[0].radius, tints.centers[4 * 2 + 3], 0f)
        // Un índice que no existe no destaca ni apaga nada.
        assertEquals(zones, zoneTints(zones, 9).zones)
        assertArrayEquals(zoneTints(zones, null).colors, zoneTints(zones, 9).colors, 0f)
    }

    @Test fun aimingAtAZoneFramesACubeAroundItAndNeverShrinksBelow160Mm() {
        for ((muscle, list) in realZones) for (zone in list) {
            val aim = aimAtZone(realModel, muscle, zone)
            val side = maxOf(4 * zone.radius, 160f)
            assertEquals(side, aim.max.x - aim.min.x, 0.01f)
            assertEquals(side, aim.max.y - aim.min.y, 0.01f)
            assertEquals(side, aim.max.z - aim.min.z, 0.01f)
            assertEquals(zone.center.x, (aim.max.x + aim.min.x) / 2, 0.01f)
            assertEquals(zone.center.z, (aim.max.z + aim.min.z) / 2, 0.01f)
        }
    }

    /** Las zonas con las que hay que quitar el músculo para verlas desde su lado. */
    private val hidingTheMuscle = listOf(
        "CHEST_MID 0", "CHEST_MID 1", "CHEST_MID 2", "SERRATUS 0", "SERRATUS 1", "TERES_MAJOR 0",
        "TRAPS_UPPER 0", "TRAPS_UPPER 1", "TRAPS_UPPER 2", "TRAPS_MID 1", "TRAPS_MID 2", "ERECTORS 0",
        "ERECTORS 2", "ERECTORS 3", "DELT_FRONT 0", "DELT_SIDE 0", "DELT_REAR 0", "ROTATOR_CUFF 0",
        "ROTATOR_CUFF 1", "BRACHIALIS 0", "BRACHIALIS 1", "TRICEPS_BRACHII 1", "FOREARM_FLEXORS 0", "FOREARM_FLEXORS 1",
        "FOREARM_EXTENSORS 0", "FOREARM_EXTENSORS 1", "RECTUS_ABDOMINIS 1", "RECTUS_ABDOMINIS 2", "OBLIQUES 0", "OBLIQUES 1",
        "GLUTE_MAX 0", "GLUTE_MAX 1", "GLUTE_MAX 2", "GLUTE_MED 0", "GLUTE_MED 1", "QUADRICEPS 1",
        "QUADRICEPS 2", "ADDUCTORS 0", "ADDUCTORS 1", "HAMSTRING_MUSCLES 0", "HAMSTRING_MUSCLES 1", "GASTROCNEMIUS 0",
        "SOLEUS 1",
    )

    /** Cuánto se aparta un giro del lado hacia el que mira el músculo. */
    private fun turnFrom(muscle: Muscle, yaw: Float) = abs(wrapAngle(yaw - facingYaw(realModel, muscle)))

    @Test fun everyZoneIsSeenFromTheSideOfItsMuscleWhenThatIsPossible() {
        val started = System.currentTimeMillis()
        val aims = realZones.flatMap { (muscle, list) -> list.mapIndexed { i, zone -> Triple(muscle, i, aimAtZone(realModel, muscle, zone)) } }
        val elapsed = System.currentTimeMillis() - started
        println(aims.joinToString("\n") { (muscle, i, aim) ->
            "$muscle $i ${realZones.getValue(muscle)[i].pieceId} giro=${(turnFrom(muscle, aim.yaw) * 180 / PI).toInt()} visible=${aim.visible} oculto=${aim.hideMuscle}"
        })
        println("73 consultas en $elapsed ms")
        assertEquals(73, aims.size)
        assertEquals(hidingTheMuscle, aims.filter { it.third.hideMuscle }.map { "${it.first} ${it.second}" })
        // Las que no llegan al umbral ni así se quedan con la mejor vista sin el músculo, desde su lado.
        for ((muscle, i, aim) in aims.filter { it.third.visible < MIN_ZONE_SIGHT }) {
            assertTrue("$muscle $i", aim.hideMuscle && turnFrom(muscle, aim.yaw) <= PI / 2 + 0.001)
        }
        assertTrue("tardan $elapsed ms", elapsed < 10_000)
    }

    /** El esternón se mira desde delante, el sacro desde detrás y el ilion por fuera, aunque haya que quitar el músculo. */
    @Test fun aZoneOnTheNearSideIsNotSeenThroughTheBodyFromBehind() {
        // Los cartílagos costales del pectoral no llegan al 45 % desde su lado, pero sí al 25 %; redondo mayor 1 y dorsal 3 se ven a 90°.
        for ((muscle, i) in listOf(
            Muscle.CHEST_MID to 0, Muscle.CHEST_MID to 1, Muscle.CHEST_MID to 2, Muscle.TERES_MAJOR to 1, Muscle.LATS to 3,
            Muscle.GLUTE_MAX to 0, Muscle.GLUTE_MED to 0, Muscle.DELT_FRONT to 0,
        )) {
            val aim = aimAtZone(realModel, muscle, realZones.getValue(muscle)[i])
            assertTrue("$muscle $i: ${turnFrom(muscle, aim.yaw)}", turnFrom(muscle, aim.yaw) <= PI / 2 + 0.001)
        }
    }

    @Test fun touchingAChosenRowDropsItOnlyIfTheCameraWentToIt() {
        assertEquals(RowTouch.CHOOSE, rowTouch(1, chosen = null, aimed = null, flownTo = null))
        assertEquals(RowTouch.CHOOSE, rowTouch(1, chosen = 0, aimed = 0, flownTo = 0))
        assertEquals(RowTouch.DROP, rowTouch(1, chosen = 1, aimed = 1, flownTo = 1))
        // Todavía calculando desde dónde mirarla: la cámara va a ir.
        assertEquals(RowTouch.DROP, rowTouch(1, chosen = 1, aimed = null, flownTo = null))
        // Marcada tocando el 3D, o un toque que anuló el acercamiento.
        assertEquals(RowTouch.APPROACH, rowTouch(1, chosen = 1, aimed = 1, flownTo = null))
    }

    /** Desde su lado y sin el músculo no vale si se ve mucho menos que desde el otro. */
    @Test fun theNearSideDoesNotWinWhenItShowsMuchLessThanTheOtherOne() {
        for ((muscle, i) in listOf(Muscle.LATS to 4, Muscle.BRACHIALIS to 1, Muscle.ROTATOR_CUFF to 0, Muscle.TRICEPS_BRACHII to 0)) {
            val aim = aimAtZone(realModel, muscle, realZones.getValue(muscle)[i])
            assertTrue("$muscle $i: ${turnFrom(muscle, aim.yaw)}", turnFrom(muscle, aim.yaw) > PI / 2)
            assertTrue("$muscle $i: ${aim.visible}", aim.visible >= MIN_ZONE_SIGHT)
        }
    }

    @Test fun hidingTheMuscleLeavesTheRestOfTheSheetAlone() {
        val normal = styles(Muscle.BICEPS_BRACHII, MuscleTab.MUSCLE).toTypedArray()
        val bare = withoutMuscle(tiny, Muscle.BICEPS_BRACHII, normal).toList()
        assertEquals(PieceStyle.HIDDEN, bare[1])
        assertEquals(normal.toList().filterIndexed { i, _ -> i != 1 }, bare.filterIndexed { i, _ -> i != 1 })
        assertEquals(PieceStyle.SELECTED, normal[1]) // no cambia el original
    }

    @Test fun liveCardsAreTheOnesMostlyInView() {
        // Tres tarjetas de 400 px en una zona visible de 0 a 700: la primera entera, la segunda en un 75 % y la tercera fuera.
        val items = listOf(Triple(0, 0, 400), Triple(1, 400, 400), Triple(2, 800, 400))
        assertEquals(setOf(0, 1), liveCardIndexes(items, 0, 700))
        // Desplazada: la primera casi fuera (20 % visible), la segunda entera y la tercera al 50 %.
        assertEquals(setOf(1, 2), liveCardIndexes(listOf(Triple(0, -320, 400), Triple(1, 80, 400), Triple(2, 480, 400)), 0, 680))
        // Ninguna llega al 40 %: se queda la que más se ve.
        assertEquals(setOf(1), liveCardIndexes(listOf(Triple(0, -300, 400), Triple(1, 500, 400)), 0, 620)) // 25 % y 30 %... 
        assertEquals(emptySet<Int>(), liveCardIndexes(emptyList(), 0, 700))
        assertEquals(emptySet<Int>(), liveCardIndexes(listOf(Triple(0, 900, 400)), 0, 700))
        // Como mucho dos aunque se vean tres enteras.
        assertEquals(2, liveCardIndexes(listOf(Triple(0, 0, 100), Triple(1, 100, 100), Triple(2, 200, 100)), 0, 300).size)
    }
}
