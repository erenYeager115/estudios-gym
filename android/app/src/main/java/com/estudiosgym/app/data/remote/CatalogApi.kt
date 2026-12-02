package com.estudiosgym.app.data.remote

import com.estudiosgym.app.data.model.CatalogFile
import com.estudiosgym.app.data.model.CatalogJson
import com.estudiosgym.app.data.model.FileRef
import com.estudiosgym.app.data.model.Manifest
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import okhttp3.CacheControl
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class CatalogException(message: String) : Exception(message)

/** Descarga los ficheros publicados y comprueba que llegan íntegros. */
class CatalogApi(private val client: OkHttpClient, private val baseUrl: HttpUrl) {

    suspend fun manifest(): Manifest = withContext(Dispatchers.IO) {
        val text = get("manifest.json").decodeToString()
        decode { CatalogJson.json.decodeFromString<Manifest>(text) }
    }

    suspend fun file(ref: FileRef): CatalogFile = withContext(Dispatchers.IO) {
        val bytes = get(ref.path)
        if (bytes.size.toLong() != ref.bytes) throw CatalogException("${ref.path}: tamaño distinto")
        if (!sha256(bytes).equals(ref.sha256, ignoreCase = true)) {
            throw CatalogException("${ref.path}: el contenido no coincide")
        }
        val text = try {
            GZIPInputStream(bytes.inputStream()).use { it.readBytes().decodeToString() }
        } catch (e: IOException) {
            throw CatalogException("${ref.path}: fichero dañado")
        }
        decode { CatalogJson.json.decodeFromString<CatalogFile>(text) }
    }

    private fun get(path: String): ByteArray {
        val url = baseUrl.resolve(path) ?: throw CatalogException("ruta no válida: $path")
        val request = Request.Builder().url(url).cacheControl(CacheControl.FORCE_NETWORK).build()
        try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw CatalogException("$path: error ${response.code}")
                return response.body.bytes()
            }
        } catch (e: IOException) {
            throw CatalogException("sin conexión")
        }
    }

    private inline fun <T> decode(block: () -> T): T = try {
        block()
    } catch (e: SerializationException) {
        throw CatalogException("formato no reconocido")
    } catch (e: IllegalArgumentException) {
        throw CatalogException("formato no reconocido")
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
