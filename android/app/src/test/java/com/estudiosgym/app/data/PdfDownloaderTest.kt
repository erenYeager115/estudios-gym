package com.estudiosgym.app.data

import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfDownloaderTest {
    private val server = MockWebServer().apply { start() }
    private val saved = mutableListOf<Pair<String, Int>>()
    private val sink = object : PdfSink {
        override fun save(fileName: String, bytes: ByteArray): String {
            saved += fileName to bytes.size
            return "content://descargas/$fileName"
        }
    }
    private val downloader = PdfDownloader(OkHttpClient(), sink)

    @After
    fun tearDown() = server.close()

    @Test
    fun savesRealPdf() = runTest {
        server.enqueue(MockResponse.Builder().body(Buffer().writeUtf8("%PDF-1.7\nresto")).build())
        val result = downloader.download(server.url("/a.pdf").toString(), "estudio.pdf")
        assertEquals(PdfResult.Saved("content://descargas/estudio.pdf"), result)
        assertEquals(listOf("estudio.pdf" to 14), saved)
    }

    @Test
    fun htmlIsNotPdf() = runTest {
        server.enqueue(MockResponse.Builder().body("<html>Inicia sesión</html>").build())
        assertEquals(PdfResult.NotPdf, downloader.download(server.url("/a.pdf").toString(), "x.pdf"))
        assertTrue(saved.isEmpty())
    }

    @Test
    fun http403Fails() = runTest {
        server.enqueue(MockResponse.Builder().code(403).build())
        assertTrue(downloader.download(server.url("/a.pdf").toString(), "x.pdf") is PdfResult.Failed)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun slowServerFailsWithinTotalTimeout() = runTest {
        server.enqueue(
            MockResponse.Builder().body(Buffer().writeUtf8("%PDF-" + "x".repeat(100)))
                .throttleBody(1, 1, java.util.concurrent.TimeUnit.SECONDS).build(),
        )
        val slow = PdfDownloader(OkHttpClient(), sink, timeout = java.time.Duration.ofSeconds(2))
        val start = System.nanoTime()
        assertTrue(slow.download(server.url("/a.pdf").toString(), "x.pdf") is PdfResult.Failed)
        assertTrue((System.nanoTime() - start) / 1_000_000 < 10_000)
        assertTrue(saved.isEmpty())
    }

    @Test
    fun fileNameIsSanitized() {
        assertEquals("10.1002_jcsm.70390.pdf", pdfFileName("doi:10.1002/jcsm.70390", "10.1002/jcsm.70390"))
        assertEquals("pmid_123.pdf", pdfFileName("pmid:123", null))
    }
}
