package com.estudiosgym.app.data

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PdfSinkTest {

    /** Android 8-9 no tiene MediaStore.Downloads: el fichero debe salir como content://, nunca file://. */
    @Test
    fun legacyPathReturnsShareableContentUri() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(context.getExternalFilesDir(null), "Download").apply { mkdirs() }
        val sink = MediaStorePdfSink(context, useMediaStore = false, legacyDir = { dir })
        val bytes = "%PDF-1.7 prueba".toByteArray()

        val uri = Uri.parse(sink.save("prueba.pdf", bytes))

        assertEquals("content", uri.scheme)
        val read = context.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
        assertArrayEquals(bytes, read)
        assertTrue(context.contentResolver.delete(uri, null, null) > 0)
        assertFalse(File(dir, "prueba.pdf").exists())
    }
}
