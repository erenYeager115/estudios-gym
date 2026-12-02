package com.estudiosgym.app.data.model

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogParsingTest {

    private fun sample(): String =
        javaClass.classLoader!!.getResource("catalog-sample.json")!!.readText()

    @Test
    fun parsesSampleCatalog() {
        val catalog = CatalogJson.json.decodeFromString<CatalogFile>(sample())
        assertEquals(1, catalog.schema)
        assertEquals(4, catalog.version)
        assertEquals(3, catalog.studies.size)
        assertEquals(listOf("doi:10.0/quitado"), catalog.removed)
        val first = catalog.studies[0]
        assertTrue(first.summary!!.oneLine.isNotBlank())
        assertTrue(first.evidence.isNotEmpty())
        assertTrue(first.links.pdf != null)
        assertNull(catalog.studies[1].summary)
        assertNull(catalog.studies[1].titleEs)
        val third = catalog.studies[2]
        assertEquals(51, third.participants)
        assertEquals(10.0, third.durationWeeks!!, 0.0)
        assertNull(third.includedStudies)
        assertNull(third.links.pdf)
    }

    @Test
    fun missingOptionalFieldsBecomeDefaults() {
        val study = CatalogJson.json.decodeFromString<Study>(MINIMAL)
        assertEquals("", study.authors)
        assertEquals("", study.journal)
        assertTrue(study.similar.isEmpty())
        assertTrue(study.evidence.isEmpty())
        assertNull(study.summary)
        assertEquals(0, study.citations)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val study = CatalogJson.json.decodeFromString<Study>(MINIMAL.replace("{", "{\"futuro\": 1, "))
        assertEquals("pmid:1", study.id)
    }

    @Test
    fun publishedDateParses() {
        val study = CatalogJson.json.decodeFromString<Study>(MINIMAL)
        assertEquals(LocalDate.of(2015, 8, 1), study.publishedDate)
    }

    @Test
    fun manifestParses() {
        val manifest = CatalogJson.json.decodeFromString<Manifest>(
            """{"schema":1,"version":4,"generated_at":"2026-12-02T17:38:24+00:00",
               "snapshot":{"path":"snapshot-4.json.gz","sha256":"ab","bytes":10,"count":3},
               "deltas":[{"version":4,"path":"delta-4.json.gz","sha256":"cd","bytes":5}]}"""
        )
        assertEquals("snapshot-4.json.gz", manifest.snapshot.path)
        assertEquals(4, manifest.deltas.single().version)
        assertEquals("2026-12-02T17:38:24+00:00", manifest.generatedAt)
    }

    private companion object {
        const val MINIMAL = """{"id":"pmid:1","source":"MED","source_id":"1","title":"T",
            "published":"2015-08-01","added_version":1,"added_at":"2026-12-01T00:00:00+00:00",
            "categories":["general"],"design":"rct",
            "score":{"total":40,"provisional":true,"parts":[]},
            "links":{"web":"https://example.org"}}"""
    }
}
