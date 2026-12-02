package com.estudiosgym.app

import android.app.Application
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.MediaStorePdfSink
import com.estudiosgym.app.data.PdfDownloader
import com.estudiosgym.app.data.remote.AbstractApi
import com.estudiosgym.app.data.RoomCatalogStore
import com.estudiosgym.app.data.SyncEngine
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.remote.CatalogApi
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient

/** Contenedor manual de dependencias: una instancia de cada pieza para toda la app. */
class App : Application() {

    lateinit var repository: CatalogRepository
        private set
    lateinit var httpClient: OkHttpClient
        private set
    lateinit var abstractApi: AbstractApi
        private set
    lateinit var pdfDownloader: PdfDownloader
        private set

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        httpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        val store = RoomCatalogStore(AppDatabase.create(this))
        val api = CatalogApi(httpClient, BuildConfig.CATALOG_URL.toHttpUrl())
        repository = CatalogRepository(store, SyncEngine(api, store), scope)
        abstractApi = AbstractApi(httpClient)
        pdfDownloader = PdfDownloader(httpClient, MediaStorePdfSink(this))
        scope.launch {
            repository.markVisit()
            repository.load()
            repository.syncInBackground()
        }
    }
}
