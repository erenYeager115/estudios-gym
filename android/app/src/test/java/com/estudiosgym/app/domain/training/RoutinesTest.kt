package com.estudiosgym.app.domain.training

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutinesTest {

    private val entry = RoutineExercise("press-banca-barra", 3, 5, 8, 120)
    private fun day(name: String, id: Long = 0, vararg e: RoutineExercise) = RoutineDay(name, e.toList(), id)

    @Test fun oldRoutineGetsIdsByDayIndex() {
        val routine = Routine(listOf(day("A"), day("B"), day("C"))).withIds()
        assertEquals(listOf(1L, 2L, 3L), routine.days.map { it.id })
    }

    @Test fun withIdsKeepsExistingIds() {
        val routine = Routine(listOf(day("A", 7), day("B"), day("C", 2), day("D"))).withIds()
        assertEquals(7L, routine.days[0].id)
        assertEquals(2L, routine.days[2].id)
        assertEquals(4, routine.days.map { it.id }.toSet().size)
        assertTrue(routine.days.all { it.id != 0L })
        assertEquals(routine, routine.withIds())
    }

    @Test fun addRenameDuplicateDeleteMove() {
        var r = Routine(emptyList()).addRoutine("Pecho").addRoutine("Espalda").addRoutine("Pierna")
        assertEquals(listOf(1L, 2L, 3L), r.days.map { it.id })
        r = r.renameRoutine(2, "Dorsal")
        assertEquals("Dorsal", r.find(2)?.name)
        r = r.moveRoutine(3, 0)
        assertEquals(listOf("Pierna", "Pecho", "Dorsal"), r.days.map { it.name })
        assertEquals(1, r.indexOf(1))
        assertEquals(r, r.moveRoutine(3, 9))
        assertEquals(r, r.moveRoutine(99, 0))
        r = r.deleteRoutine(1)
        assertEquals(listOf("Pierna", "Dorsal"), r.days.map { it.name })
        assertNull(r.find(1))
        assertEquals(-1, r.indexOf(1))
        // Un id borrado no se reutiliza si hay otros mayores.
        assertEquals(4L, r.nextId())
        assertEquals(r, r.deleteRoutine(99))
    }

    @Test fun duplicateKeepsExercisesAndGetsNewId() {
        val r = Routine(listOf(day("A", 1, entry), day("B", 2)))
        val d = r.duplicateRoutine(1, "A bis")
        assertEquals(listOf("A", "A bis", "B"), d.days.map { it.name })
        assertEquals(entry, d.days[1].exercises.single())
        assertEquals(3L, d.days[1].id)
        assertEquals(3, d.days.map { it.id }.toSet().size)
        assertEquals(r, r.duplicateRoutine(99, "x"))
    }

    @Test fun appendRoutinesGivesFreshIds() {
        val r = Routine(listOf(day("A", 5)))
        val out = r.appendRoutines(listOf(day("X", 1), day("Y", 5)))
        assertEquals(listOf(5L, 6L, 7L), out.days.map { it.id })
        assertEquals(listOf("A", "X", "Y"), out.days.map { it.name })
    }

    @Test fun appendRoutinesDisambiguatesRepeatedNames() {
        val r = Routine(listOf(day("Torso A", 1), day("Pierna A", 2)), lastId = 2)
        val out = r.appendRoutines(listOf(day("Torso A", 0), day("Torso A", 0), day("Torso B", 0)))
        assertEquals(listOf("Torso A", "Pierna A", "Torso A (2)", "Torso A (3)", "Torso B"), out.days.map { it.name })
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), out.days.map { it.id })
    }

    @Test fun plannedEmptyMeansSetsTimesRepMax() {
        assertEquals(List(3) { PlannedSet(8) }, entry.plannedSets())
        val set = PlannedSet(5, 60.0)
        assertEquals(listOf(set), entry.copy(planned = listOf(set)).plannedSets())
    }

    @Test fun editingPlannedSetsKeepsSetsInSync() {
        val r = Routine(listOf(day("A", 1, entry)))
        val added = r.addPlannedSet(1, 0).days[0].exercises.single()
        assertEquals(4, added.sets)
        assertEquals(4, added.planned.size)
        val set = r.setPlanned(1, 0, listOf(PlannedSet(10, 20.0), PlannedSet(8, 22.5))).days[0].exercises.single()
        assertEquals(2, set.sets)
        assertEquals(PlannedSet(8, 22.5), set.planned.last())
        val removed = r.setPlanned(1, 0, listOf(PlannedSet(10), PlannedSet(9), PlannedSet(8)))
            .removePlannedSet(1, 0, 1).days[0].exercises.single()
        assertEquals(listOf(PlannedSet(10), PlannedSet(8)), removed.planned)
        assertEquals(2, removed.sets)
        // Siempre queda una serie y nunca pasa de 10.
        val one = r.setPlanned(1, 0, listOf(PlannedSet(5))).removePlannedSet(1, 0, 0)
        assertEquals(1, one.days[0].exercises.single().sets)
        var many = r
        repeat(15) { many = many.addPlannedSet(1, 0) }
        assertEquals(10, many.days[0].exercises.single().sets)
        assertEquals(r, r.addPlannedSet(9, 0))
        assertEquals(r, r.addPlannedSet(1, 5))
        assertEquals(r, r.removePlannedSet(1, 0, 8))
        // Cambiar las series desde el editor ajusta las previstas.
        val catalog = realCatalog()
        val withPlanned = r.setPlanned(1, 0, listOf(PlannedSet(8, 40.0), PlannedSet(7, 42.5)))
        val more = withPlanned.updateExercise(1, 0, withPlanned.days[0].exercises[0].copy(sets = 4), catalog)
            .days[0].exercises.single()
        assertEquals(4, more.planned.size)
        assertEquals(PlannedSet(7, 42.5), more.planned.last())
    }

    @Test fun oldJsonWithoutIdOrPlannedDecodes() {
        val text = """{"days":[{"name":"Día A","exercises":[{"exerciseId":"x","sets":3,"repMin":5,"repMax":8,"restSeconds":90}]},""" +
            """{"name":"Día B","exercises":[]}]}"""
        val routine = Json { ignoreUnknownKeys = true }.decodeFromString<Routine>(text).withIds()
        assertEquals(listOf(1L, 2L), routine.days.map { it.id })
        assertTrue(routine.days[0].exercises.single().planned.isEmpty())
    }

    @Test fun withIdsFixesDuplicatesAndNonPositiveIds() {
        val routine = Routine(listOf(day("A", 2), day("B", 2), day("C", -4), day("D", 0))).withIds()
        val ids = routine.days.map { it.id }
        assertEquals(4, ids.toSet().size)
        assertTrue(ids.all { it > 0 })
        assertEquals(2L, ids[0])
        assertEquals(routine, routine.withIds())
    }

    @Test fun deleteLastThenAddGetsNewId() {
        val r = Routine(emptyList()).addRoutine("A").addRoutine("B").deleteRoutine(2).addRoutine("C")
        assertEquals(3L, r.find(3)?.id)
        assertNull(r.find(2))
        // Tras guardar y leer (JSON) el contador sigue.
        val json = Json { ignoreUnknownKeys = true }
        val again = json.decodeFromString<Routine>(json.encodeToString(Routine.serializer(), Routine(emptyList()).addRoutine("A").addRoutine("B").deleteRoutine(2)))
        assertEquals(3L, again.addRoutine("C").days.last().id)
        // JSON antiguo sin lastId: se calcula del mayor id.
        assertEquals(3L, Routine(listOf(day("X", 2))).withIds().addRoutine("Y").days.last().id)
    }

    @Test fun dayWithoutIdNeverGetsTheIdOfADeletedRoutine() {
        // Rutinas 1, 2 y 3; se borra la 3 (lastId = 3). Un día sin id que entra en la posición 3 no puede
        // recibir el 3, que fue de la rutina borrada.
        val afterDelete = Routine(emptyList()).addRoutine("A").addRoutine("B").addRoutine("C").deleteRoutine(3)
        val withNew = afterDelete.copy(days = afterDelete.days + day("Importada", 0)).withIds()
        assertEquals(listOf(1L, 2L, 4L), withNew.days.map { it.id })
    }

    @Test fun replaceClearsPlannedWeightsButKeepsReps() {
        val catalog = realCatalog()
        val bench = catalog.find("press-banca-barra")!!
        val dumbbells = catalog.find("press-banca-mancuernas")!!
        val r = Routine(listOf(day("A", 1, entry))).setPlanned(1, 0, listOf(PlannedSet(8, 60.0), PlannedSet(6, 62.5)))
        val out = r.replaceExercise(1, 0, dumbbells, Goal.MUSCLE, catalog).days[0].exercises.single()
        assertEquals(listOf(PlannedSet(8), PlannedSet(6)), out.planned)
        assertEquals(dumbbells.id, out.exerciseId)
        assertNotEquals(bench.id, out.exerciseId)
    }
}
