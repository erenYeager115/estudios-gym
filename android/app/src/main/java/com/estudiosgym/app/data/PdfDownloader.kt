package com.estudiosgym.app.data

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface PdfResult {
    data class Saved(val uri: String) : PdfResult
    data object NotPdf : PdfResult
    data class Failed(val message: String) : PdfResult
}

/** Dónde se escribe el PDF; devuelve la URI del fichero guardado. */
fun interface PdfSink {
    fun save(fileName: String, bytes: ByteArray): String
}

private val UNSAFE = Regex("[^A-Za-z0-9._-]+")

/** Nombre de fichero a partir del DOI o, si no hay, del identificador. */
fun pdfFileName(id: String, doi: String?): String =
    (doi ?: id).replace(UNSAFE, "_").trim('_') + ".pdf"

class PdfDownloader(
    client: OkHttpClient,
    private val sink: PdfSink,
    // Europe PMC tarda hasta un minuto en generar algunos PDF grandes.
    timeout: java.time.Duration = java.time.Duration.ofMinutes(3),
) {
    // Límite para la descarga entera: un servidor que envía muy despacio no puede dejarla colgada.
    private val client = client.newBuilder().callTimeout(timeout).build()

    /** Solo guarda si el contenido es realmente un PDF (empieza por %PDF-). */
    suspend fun download(url: String, fileName: String): PdfResult = withContext(Dispatchers.IO) {
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext PdfResult.Failed("error ${response.code}")
                val bytes = response.body.bytes()
                if (!bytes.startsWith(MAGIC)) return@withContext PdfResult.NotPdf
                PdfResult.Saved(sink.save(fileName, bytes))
            }
        } catch (e: IOException) {
            PdfResult.Failed("sin conexión")
        } catch (e: IllegalArgumentException) {
            PdfResult.Failed("enlace no válido")
        } catch (e: SecurityException) {
            PdfResult.Failed("sin permiso para guardar")
        }
    }

    private fun ByteArray.startsWith(prefix: ByteArray): Boolean =
        size >= prefix.size && prefix.indices.all { this[it] == prefix[it] }

    private companion object {
        val MAGIC = "%PDF-".toByteArray()
    }
}

/**
 * Guarda en la carpeta pública Descargas y devuelve siempre una URI content://, que se puede
 * abrir con otra app y borrar después (un file:// haría fallar la app en Android 8-9).
 */
class MediaStorePdfSink(
    private val context: Context,
    private val useMediaStore: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q,
    @Suppress("DEPRECATION")
    private val legacyDir: () -> File = {
        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    },
) : PdfSink {
    override fun save(fileName: String, bytes: ByteArray): String =
        if (useMediaStore) saveWithMediaStore(fileName, bytes) else saveLegacy(fileName, bytes)

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.Q)
    private fun saveWithMediaStore(fileName: String, bytes: ByteArray): String {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IOException("no se pudo crear el fichero")
        resolver.openOutputStream(uri)?.use { it.write(bytes) } ?: throw IOException("no se pudo escribir")
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return uri.toString()
    }

    private fun saveLegacy(fileName: String, bytes: ByteArray): String {
        val dir = legacyDir().apply { mkdirs() }
        val file = File(dir, fileName)
        file.writeBytes(bytes)
        return FileProvider.getUriForFile(context, context.packageName + ".files", file).toString()
    }
}
