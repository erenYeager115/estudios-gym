package com.estudiosgym.app.data.db

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Los esquemas exportados: 5 → 6 solo puede añadir `exercise_rating` (así la migración automática no
 * toca ningún dato). La migración de verdad se prueba en el móvil virtual (`MigrationTest`).
 */
class SchemaTest {

    private fun tables(version: Int): Map<String, JsonElement> {
        val file = File("schemas/com.estudiosgym.app.data.db.AppDatabase/$version.json")
        return Json.parseToJsonElement(file.readText()).jsonObject.getValue("database").jsonObject
            .getValue("entities").jsonArray.associateBy { it.jsonObject.getValue("tableName").jsonPrimitive.content }
    }

    @Test fun version6OnlyAddsTheRatingTable() {
        val before = tables(5)
        val after = tables(6)
        assertEquals(setOf("exercise_rating"), after.keys - before.keys)
        assertEquals(before, after - "exercise_rating")
        val columns = after.getValue("exercise_rating").jsonObject.getValue("fields").jsonArray
            .map { it.jsonObject.getValue("columnName").jsonPrimitive.content }
        assertEquals(listOf("exerciseId", "stars", "updatedAt"), columns)
    }
}
