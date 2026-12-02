package com.estudiosgym.app.data.remote

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AbstractApiTest {
    private val server = MockWebServer().apply { start() }
    private val api = AbstractApi(OkHttpClient(), server.url("/"))

    @After
    fun tearDown() = server.close()

    @Test
    fun returnsPlainTextAbstract() = runTest {
        server.enqueue(MockResponse.Builder().body(
            """{"resultList":{"result":[{"abstractText":"<h4>Aim</h4><p>Strength &amp; power.</p>"}]}}""",
        ).build())
        assertEquals("Aim Strength & power.", api.fetch("MED", "123"))
    }

    @Test
    fun returnsNullWhenNoResults() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"resultList":{"result":[]}}""").build())
        assertNull(api.fetch("MED", "123"))
    }

    @Test
    fun returnsNullOnServerError() = runTest {
        server.enqueue(MockResponse.Builder().code(500).build())
        assertNull(api.fetch("MED", "123"))
    }

    @Test
    fun requestsContractUrl() = runTest {
        server.enqueue(MockResponse.Builder().body("""{"resultList":{"result":[]}}""").build())
        api.fetch("PMC", "PMC42")
        val url = server.takeRequest().url
        assertEquals("/europepmc/webservices/rest/search", url.encodedPath)
        assertEquals("EXT_ID:PMC42 AND SRC:PMC", url.queryParameter("query"))
        assertEquals("core", url.queryParameter("resultType"))
        assertEquals("json", url.queryParameter("format"))
    }
}
