package com.estudiosgym.app.data.remote

import com.estudiosgym.app.domain.stripTags
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/** Pide el resumen oficial a Europe PMC cuando el estudio aún no tiene resumen propio. */
class AbstractApi(
    private val client: OkHttpClient,
    private val baseUrl: HttpUrl = "https://www.ebi.ac.uk/".toHttpUrl(),
) {
    suspend fun fetch(source: String, sourceId: String): String? = withContext(Dispatchers.IO) {
        val url = baseUrl.newBuilder()
            .addPathSegments("europepmc/webservices/rest/search")
            .addQueryParameter("query", "EXT_ID:$sourceId AND SRC:$source")
            .addQueryParameter("resultType", "core")
            .addQueryParameter("format", "json")
            .build()
        try {
            client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                val root = Json.parseToJsonElement(response.body.string()).jsonObject
                val result = root["resultList"]?.jsonObject?.get("result")?.jsonArray?.firstOrNull() as? JsonObject
                result?.get("abstractText")?.jsonPrimitive?.contentOrNull
                    ?.let(::stripTags)?.takeIf { it.isNotBlank() }
            }
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }
}
