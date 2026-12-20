package com.estudiosgym.app

import android.app.Activity
import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import com.estudiosgym.app.service.AppVisibility
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.data.MediaStorePdfSink
import com.estudiosgym.app.data.PdfDownloader
import com.estudiosgym.app.data.remote.AbstractApi
import com.estudiosgym.app.data.RoomCatalogStore
import com.estudiosgym.app.data.SyncEngine
import com.estudiosgym.app.data.db.AppDatabase
import com.estudiosgym.app.data.remote.CatalogApi
import com.estudiosgym.app.data.anatomy.AnatomyRepository
import com.estudiosgym.app.data.technique.PoseExtractor
import com.estudiosgym.app.data.technique.TechniqueRepository
import com.estudiosgym.app.domain.technique.ANALYZERS
import com.estudiosgym.app.domain.technique.TechniqueTexts
import com.estudiosgym.app.domain.technique.parseTechniqueTexts
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.SettingsStore
import com.estudiosgym.app.data.training.SharedPrefsSettingsStore
import com.estudiosgym.app.data.training.TrainingRepository
import com.estudiosgym.app.domain.progress.Standards
import com.estudiosgym.app.domain.progress.parseStandards
import android.os.VibrationEffect
import android.os.Vibrator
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

    /** El catálogo de ejercicios se lee la primera vez que se usa. */
    val exercises: ExerciseCatalog by lazy { ExerciseCatalog.fromAssets(this) }
    lateinit var training: TrainingRepository
        private set

    /** Las preferencias de entreno (descanso, avisos, sugerencias…). */
    val settings: SettingsStore by lazy { SharedPrefsSettingsStore(this) }

    /** La tabla con la que se comparan las marcas, que también va dentro de la app. */
    val standards: Standards by lazy {
        parseStandards(assets.open("rank_standards.json").bufferedReader().use { it.readText() })
    }

    /** El modelo 3D del cuerpo: se lee de los recursos la primera vez que se pide. */
    val anatomy: AnatomyRepository by lazy { AnatomyRepository(assets) }

    private val database: AppDatabase by lazy { AppDatabase.create(this) }

    /** Análisis de técnica con vídeo: se crea al pedirlo, pero la limpieza de restos corre al arrancar. */
    val technique: TechniqueRepository by lazy {
        TechniqueRepository(this, database.technique(), PoseExtractor(this), ANALYZERS)
    }

    /** Nombres, guías de grabación y textos de fallos de la técnica: del archivo de recursos, al pedirlos. */
    val techniqueTexts: TechniqueTexts by lazy {
        parseTechniqueTexts(assets.open("technique_es.json").bufferedReader().use { it.readText() })
    }

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Si hay alguna pantalla de la app visible; el servicio del cronómetro dibuja la burbuja solo cuando no. */
    val visibility = AppVisibility()

    /** Aviso del fin del descanso o del cronómetro. */
    fun vibrate() {
        getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(600, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    /** Tono de notificación del sistema al acabar el descanso: sin archivos propios; con uso de notificación, así que respeta el modo silencio. */
    fun playRestSound() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) ?: return
            // Se guarda para que no lo recoja el recolector a mitad del tono.
            restRingtone = RingtoneManager.getRingtone(this, uri)?.also { ringtone ->
                // Como una notificación: sigue su volumen y el modo silencio. Hasta la API 27 `streamType` hace lo mismo.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    ringtone.audioAttributes = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_NOTIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                } else {
                    @Suppress("DEPRECATION")
                    ringtone.streamType = AudioManager.STREAM_NOTIFICATION
                }
                ringtone.play()
            }
        }
    }
    private var restRingtone: android.media.Ringtone? = null

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) = visibility.onActivityStarted()
            override fun onActivityStopped(activity: Activity) = visibility.onActivityStopped()
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
        httpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
        val store = RoomCatalogStore(database)
        training = TrainingRepository(database, exercises, settings = settings)
        val api = CatalogApi(httpClient, BuildConfig.CATALOG_URL.toHttpUrl())
        repository = CatalogRepository(store, SyncEngine(api, store), scope)
        abstractApi = AbstractApi(httpClient)
        pdfDownloader = PdfDownloader(httpClient, MediaStorePdfSink(this))
        // Restos de un análisis cortado por el sistema: carpetas temporales y carpetas sin fila.
        scope.launch(Dispatchers.IO) { runCatching { technique.cleanUpOrphans() } }
        scope.launch {
            repository.load()
            repository.syncInBackground()
        }
    }
}
