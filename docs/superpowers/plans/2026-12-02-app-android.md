# App Android de estudios de gimnasio — plan de implementación (plan 2 de 2)

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** App Android en Kotlin que descarga el catálogo publicado por el recopilador, lo guarda en local y permite ver novedades, explorar, guardar y leer cada estudio con su resumen, fiabilidad, relaciones, PDF y enlace.

**Architecture:** Un único módulo `app` en la carpeta `android/`. Capa `data` (descarga y verificación del catálogo con OkHttp, base local Room que guarda cada estudio como JSON), capa `domain` en Kotlin puro (etiquetas, antigüedad, filtros, novedades, relaciones), y capa `ui` en Jetpack Compose con un ViewModel por pantalla. Todo el catálogo (unos 4.000 estudios) se carga en memoria tras cada sincronización y se filtra ahí.

**Tech Stack:** Kotlin 2.4.21, AGP 9.5.1 (Kotlin integrado), Gradle 9.8.2, Compose BOM 2026.09.00, Material 3, Navigation Compose 2.10.2, Room 2.8.5 + KSP 2.3.13, kotlinx-serialization-json 1.12.0, OkHttp 5.5.0 (+ mockwebserver3), JUnit 4, kotlinx-coroutines-test.

**Spec:** `docs/superpowers/specs/2026-12-01-app-estudios-gym-design.md` (sección 6) y el contrato de datos `docs/formato-datos.md`. Ejemplo real: `https://erenyeager115.github.io/estudios-gym/manifest.json`.

## Global Constraints

- Android 8.0 o superior: `minSdk = 26`. `compileSdk = 37`, `targetSdk = 37` (SDK instalado: plataformas `android-35` y `android-37.0`).
- Interfaz entera en español.
- Paquete `com.estudiosgym.app`; nombre visible «Estudios Gym». Sin nombres ni correos personales en el código.
- URL del catálogo en `BuildConfig.CATALOG_URL = "https://erenyeager115.github.io/estudios-gym/"`.
- Esquema de datos soportado: `schema == 1`. Si no, mostrar «Hay una versión nueva del formato de datos: actualiza la app».
- Sin claves, cuentas, analítica ni servicios de pago. Solo red a `CATALOG_URL`, `www.ebi.ac.uk` (resumen oficial) y los enlaces PDF/web de cada estudio.
- Versiones de dependencias exactas y con al menos dos semanas de antigüedad; no usar rangos ni `+`. Las que este plan no fija (activity-compose, lifecycle, coroutines, junit, androidx.test) se eligen con la misma regla y se fijan en `gradle/libs.versions.toml`.
- JDK: el del sistema (Microsoft JDK 25, `JAVA_HOME`). Compilar con `jvmTarget`/`compileOptions` 17.
- Todo lo de relaciones se rotula «Interpretación automática»; la nota de fiabilidad es «orientativa». Nunca se presentan como verdades.
- Colores de nota: ≥70 verde, 45–69 ámbar, <45 rojo. Nota provisional: sufijo «provisional».
- Comandos Gradle desde `android/`: `.\gradlew.bat …` en PowerShell.

## Review Focus

1. **Sincronización que falla a medias** (sin red, `sha256` distinto, gzip roto, servidor 404): el catálogo local queda intacto, la app sigue funcionando sin conexión y muestra un aviso discreto, sin bloquear. → Tests en Task 4.
2. **Estudios con campos vacíos o nulos** (`summary` null, `title_es` null, `authors` vacío, `links.pdf` null, `evidence` vacío, `similar` con ids que ya no están en el catálogo): ninguna pantalla falla; lo ausente simplemente no se muestra. → Tests en Task 2 (parseo) y Task 5 (`relatedFor`).
3. **Estudio guardado que llega en `removed`** o desaparece de una instantánea completa: se conserva y se puede abrir. → Tests en Task 3 y Task 4.
4. **Catálogo grande** (instantánea de ~1 MB comprimida, deltas de 1.500 estudios): el parseo y la escritura van fuera del hilo principal y en una sola transacción; la búsqueda responde al escribir. → Test de rendimiento en Task 3 (insertar 5.000 en una transacción en menos de 5 s en el emulador).
5. **PDF que no es PDF** (el enlace devuelve HTML, 403 o una página de login): no se guarda nada y se ofrece «Abrir en la web». → Test en Task 8.

---

### Task 1: Proyecto Android que compila

**Files:**
- Create: `android/settings.gradle.kts`, `android/build.gradle.kts`, `android/gradle.properties`, `android/gradle/libs.versions.toml`, `android/gradle/wrapper/*`, `android/gradlew`, `android/gradlew.bat`
- Create: `android/app/build.gradle.kts`, `android/app/src/main/AndroidManifest.xml`, `android/app/src/main/java/com/estudiosgym/app/MainActivity.kt`, `android/app/src/main/res/values/strings.xml`, icono adaptativo sencillo en `res/mipmap-anydpi-v26/`
- Create: `android/app/src/test/java/com/estudiosgym/app/SmokeTest.kt`
- Modify: `.gitignore` (añadir `android/.gradle/`, `android/build/`, `android/app/build/`, `android/local.properties`, `android/.idea/`, `*.apk` fuera de `android/app/build` no se versiona)
- Modify: `.gitattributes` (añadir `gradlew text eol=lf`, `*.bat text eol=crlf`, `*.jar binary`)

**Interfaces:**
- Produces: proyecto con plugins `com.android.application`, `org.jetbrains.kotlin.plugin.compose`, `org.jetbrains.kotlin.plugin.serialization`, `com.google.devtools.ksp`; `BuildConfig.CATALOG_URL`; permiso `INTERNET` y `WRITE_EXTERNAL_STORAGE` con `android:maxSdkVersion="28"`.

- [ ] **Step 1:** Generar el wrapper 9.8.2 con la distribución de Gradle ya presente en `~/.gradle/wrapper/dists/gradle-9.3.1-bin` (`gradle wrapper --gradle-version 9.8.2` desde `android/`).
- [ ] **Step 2:** Escribir catálogo de versiones y scripts de build con las versiones de Tech Stack. Con AGP 9 no se aplica `org.jetbrains.kotlin.android` (Kotlin integrado). Si AGP 9.5.1 exige otra versión mínima de Gradle, usar la mínima que indique su error y anotarlo en el commit.
- [ ] **Step 3:** `MainActivity` con `setContent { Text("Estudios Gym") }` y tema Material 3. `local.properties` con `sdk.dir` apuntando a `%LOCALAPPDATA%\Android\Sdk` (no se versiona).
- [ ] **Step 4:** Test `SmokeTest.catalogUrlEndsWithSlash()` que comprueba `BuildConfig.CATALOG_URL.endsWith("/")`.
- [ ] **Step 5:** Run `.\gradlew.bat testDebugUnitTest assembleDebug` → BUILD SUCCESSFUL y existe `app/build/outputs/apk/debug/app-debug.apk`.
- [ ] **Step 6:** Commit `feat(app): proyecto Android base`.

### Task 2: Modelo de datos y lectura del JSON publicado

**Files:**
- Create: `android/app/src/main/java/com/estudiosgym/app/data/model/Catalog.kt`
- Create: `android/app/src/test/resources/catalog-sample.json` (3 estudios reales copiados de la instantánea publicada: uno con `summary`, `evidence` y `links.pdf`; uno sin resumen; uno con `participants`, `duration_weeks`, `included_studies` y `pdf` null. Envueltos como `{"schema":1,"version":4,"studies":[…],"removed":["doi:10.0/quitado"]}`)
- Test: `android/app/src/test/java/com/estudiosgym/app/data/model/CatalogParsingTest.kt`

**Interfaces:**
- Produces (todas `@Serializable`, nombres JSON con `@SerialName` en snake_case):
  - `data class Manifest(val schema: Int, val version: Int, val generatedAt: String, val snapshot: FileRef, val deltas: List<FileRef> = emptyList())`
  - `data class FileRef(val path: String, val sha256: String, val bytes: Long, val version: Int? = null, val count: Int? = null)`
  - `data class CatalogFile(val schema: Int, val version: Int, val studies: List<Study>, val removed: List<String> = emptyList())`
  - `data class Study(id, source, sourceId, doi: String?, pmid: String?, pmcid: String?, title, titleEs: String?, authors = "", journal = "", published: String, addedVersion: Int, addedAt: String, categories: List<String>, design: String, participants: Int?, durationWeeks: Double?, includedStudies: Int?, citations: Int = 0, retracted: Boolean = false, score: Score, summary: Summary?, links: Links, similar: List<String> = emptyList(), evidence: List<Evidence> = emptyList())` con propiedad calculada `publishedDate: LocalDate`.
  - `Score(total: Int, provisional: Boolean, parts: List<ScorePart>)`, `ScorePart(factor, label, points: Int, max: Int)`, `Summary(oneLine, why, limitations: List<String>, source, model, generatedAt)`, `Links(web: String, pdf: String?)`, `Evidence(otherId, verdict, explanation, otherIsNewer: Boolean, highlight: Boolean, createdAt: String)`.
  - `object CatalogJson { val json: Json /* ignoreUnknownKeys = true, explicitNulls = false */ }`

- [ ] **Step 1:** Tests: `parsesSampleCatalog()` (3 estudios, `removed == ["doi:10.0/quitado"]`, el primero tiene `summary.oneLine` no vacío y `evidence` no vacío); `missingOptionalFieldsBecomeDefaults()` (estudio sin `authors`, `similar` ni `evidence` → `""` y listas vacías); `unknownFieldsAreIgnored()` (campo extra `"futuro": 1` no falla); `publishedDateParses()` (`"2015-08-01"` → `LocalDate.of(2015, 8, 1)`).
- [ ] **Step 2:** Run `.\gradlew.bat testDebugUnitTest --tests "*CatalogParsingTest*"` → FAIL (clases inexistentes).
- [ ] **Step 3:** Implementar `Catalog.kt`.
- [ ] **Step 4:** Run el mismo comando → PASS.
- [ ] **Step 5:** Commit `feat(app): modelo del catálogo publicado`.

### Task 3: Base de datos local

**Files:**
- Create: `android/app/src/main/java/com/estudiosgym/app/data/db/AppDatabase.kt` (entidades, DAO y base en el mismo paquete, un fichero por clase)
- Create: `android/app/src/main/java/com/estudiosgym/app/data/CatalogStore.kt`
- Test: `android/app/src/androidTest/java/com/estudiosgym/app/data/db/RoomCatalogStoreTest.kt`

**Interfaces:**
- Consumes: `Study`, `CatalogFile`, `CatalogJson` (Task 2).
- Produces:
  - Entidades: `StudyEntity(@PrimaryKey id: String, json: String)`, `SavedEntity(@PrimaryKey id: String, savedAt: Long)`, `MetaEntity(@PrimaryKey key: String, value: String)`, `DownloadEntity(@PrimaryKey uri: String, studyId: String)`.
  - `interface CatalogStore { suspend fun localVersion(): Int?; suspend fun replaceAll(studies: List<Study>, version: Int, generatedAt: String); suspend fun applyDeltas(deltas: List<CatalogFile>, version: Int, generatedAt: String); suspend fun setGeneratedAt(generatedAt: String) }`
  - `class RoomCatalogStore(db: AppDatabase) : CatalogStore` y además: `suspend fun allStudies(): List<Study>`, `fun savedIds(): Flow<Set<String>>`, `suspend fun setSaved(id: String, saved: Boolean)`, `suspend fun meta(key: String): String?`, `suspend fun setMeta(key: String, value: String)`, `suspend fun addDownload(uri: String, studyId: String)`, `suspend fun downloads(): List<String>`, `suspend fun clearDownloads()`.
  - Claves de meta: `META_VERSION = "version"`, `META_GENERATED_AT = "generated_at"`, `META_LAST_VISIT = "last_visit"`, `META_PREVIOUS_VISIT = "previous_visit"`, `META_LAST_SYNC = "last_sync"`.
  - `AppDatabase.create(context): AppDatabase` (fichero `estudios.db`).
- Reglas: `replaceAll` borra todos los estudios **excepto los guardados**, inserta los nuevos y guarda versión y `generated_at`, todo en `withTransaction`. `applyDeltas` aplica cada delta en orden (upsert de `studies`, borrado de `removed` salvo guardados) y guarda la versión al final, en una sola transacción.

- [ ] **Step 1:** Tests instrumentados con base en memoria: `replaceAllStoresVersionAndStudies()`; `replaceAllKeepsSavedStudies()` (guardado `a`, instantánea sin `a` → `a` sigue en `allStudies()`); `deltaRemovesButKeepsSaved()`; `deltasApplyInOrder()` (delta 5 cambia el título de `x`, delta 6 lo vuelve a cambiar → queda el de 6, versión 6); `failedDeltaLeavesNothing()` (un `CatalogStore` envuelto que lanza tras el primer delta → versión y estudios sin cambios); `insertsFiveThousandQuickly()` (5.000 estudios en `replaceAll` < 5.000 ms).
- [ ] **Step 2:** Arrancar el emulador `Medium_Phone_API_37.0` (`emulator -avd Medium_Phone_API_37.0 -no-snapshot-save` en segundo plano) y `adb wait-for-device`. Run `.\gradlew.bat connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.estudiosgym.app.data.db.RoomCatalogStoreTest` → FAIL.
- [ ] **Step 3:** Implementar entidades, DAO, `AppDatabase` (versión 1, `exportSchema = false`) y `RoomCatalogStore`.
- [ ] **Step 4:** Run el mismo comando → PASS.
- [ ] **Step 5:** Commit `feat(app): base de datos local del catálogo`.

### Task 4: Descarga y sincronización

**Files:**
- Create: `android/app/src/main/java/com/estudiosgym/app/data/remote/CatalogApi.kt`, `android/app/src/main/java/com/estudiosgym/app/data/SyncEngine.kt`
- Test: `android/app/src/test/java/com/estudiosgym/app/data/SyncEngineTest.kt` (con `MockWebServer` y un `FakeCatalogStore` en memoria dentro del test)

**Interfaces:**
- Consumes: `Manifest`, `FileRef`, `CatalogFile`, `CatalogStore` (Tasks 2–3).
- Produces:
  - `class CatalogApi(client: OkHttpClient, baseUrl: HttpUrl) { suspend fun manifest(): Manifest; suspend fun file(ref: FileRef): CatalogFile }` — `file` descarga, comprueba `bytes` y `sha256` del contenido comprimido, descomprime con `GZIPInputStream` y decodifica. Peticiones con `Cache-Control: no-cache`. Error de red, HTTP o verificación → `CatalogException(message: String)`.
  - `sealed interface SyncResult { data object UpToDate; data class Updated(val version: Int); data object NeedsAppUpdate; data class Failed(val message: String) }`
  - `class SyncEngine(api: CatalogApi, store: CatalogStore) { suspend fun sync(): SyncResult }` — sigue al pie de la letra los pasos 1–6 de «Cómo sincroniza la app» en `docs/formato-datos.md`. Si un delta falla la verificación, cae a la instantánea; si la instantánea falla, `Failed` sin tocar nada. Con `UpToDate` también guarda `generated_at`. Nunca lanza: todo error es `Failed`.

- [ ] **Step 1:** Tests: `firstSyncDownloadsSnapshot()`; `sameVersionIsUpToDateAndUpdatesGeneratedAt()`; `appliesConsecutiveDeltas()` (local 2, manifiesto 4 con deltas 3 y 4); `missingDeltaFallsBackToSnapshot()` (local 1, deltas solo 3–4); `localNewerThanRemoteReloadsSnapshot()`; `wrongShaOnDeltaFallsBackToSnapshot()`; `wrongShaOnSnapshotFailsWithoutChanges()`; `schemaTwoNeedsAppUpdate()`; `serverErrorFails()` (manifiesto 500 → `Failed`, store sin llamadas de escritura); `corruptGzipFails()`.
- [ ] **Step 2:** Run `.\gradlew.bat testDebugUnitTest --tests "*SyncEngineTest*"` → FAIL.
- [ ] **Step 3:** Implementar `CatalogApi`, `CatalogException` y `SyncEngine`.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(app): sincronización con verificación y deltas`.

### Task 5: Lógica de dominio

**Files:**
- Create en `android/app/src/main/java/com/estudiosgym/app/domain/`: `Labels.kt`, `Age.kt`, `Explore.kt`, `News.kt`, `Related.kt`, `Text.kt`
- Test: un fichero `*Test.kt` por cada uno en `android/app/src/test/java/com/estudiosgym/app/domain/`

**Interfaces:**
- Consumes: `Study`, `Evidence` (Task 2).
- Produces:
  - `Labels.kt`: `val MUSCLES: List<String>` (los 12 códigos musculares en el orden del contrato), `val NUTRITION: List<String>` (los 5), `fun categoryLabel(code: String): String` (pecho → «Pecho», biceps → «Bíceps», triceps → «Tríceps», gluteos → «Glúteos», cuadriceps → «Cuádriceps», isquiotibiales → «Isquiotibiales», abdomen → «Abdomen», antebrazo → «Antebrazo», gemelos → «Gemelos», espalda → «Espalda», hombros → «Hombros», general → «General», proteina → «Proteína», creatina → «Creatina», cafeina → «Cafeína», otros_suplementos → «Otros suplementos», dieta_energia → «Dieta y energía»; desconocido → el propio código), `fun designLabel(code: String): String` (meta_analysis «Metaanálisis», systematic_review «Revisión sistemática», rct «Ensayo aleatorizado», trial «Ensayo», observational «Observacional», narrative_review «Revisión narrativa», case_opinion «Caso u opinión», unknown «Tipo desconocido»), `fun verdictLabel(code: String): String` (confirma «Confirma», amplia «Amplía», contradice «Contradice»), `enum class ScoreBand { GREEN, AMBER, RED }`, `fun scoreBand(total: Int): ScoreBand`.
  - `Age.kt`: `fun relativeAge(published: LocalDate, today: LocalDate): String` («hoy», «hace 1 día», «hace N días» < 30, «hace 1 mes», «hace N meses» < 12, «hace 1 año», «hace N años»); `enum class AgeFilter(val label: String) { M6("6 meses"), Y1("1 año"), Y3("3 años"), Y5("5 años"), ALL("Todo"); fun cutoff(today: LocalDate): LocalDate? }`; `fun isStale(generatedAt: Instant?, now: Instant): Boolean` (más de 7 días, o null).
  - `Explore.kt`: `enum class Sort { DATE, SCORE }`; `data class ExploreQuery(val category: String? = null, val text: String = "", val age: AgeFilter = AgeFilter.ALL, val minScore: Int = 0, val sort: Sort = Sort.DATE)`; `fun applyQuery(studies: List<Study>, query: ExploreQuery, today: LocalDate): List<Study>` — texto sin distinguir mayúsculas ni tildes sobre `title`, `titleEs`, `authors`, `journal`; retractados siempre al final.
  - `News.kt`: `data class EvidenceAlert(val older: Study, val newer: Study, val evidence: Evidence, val affectsSaved: Boolean)`; `data class News(val alerts: List<EvidenceAlert>, val studies: List<Study>, val isFallback: Boolean)`; `fun buildNews(studies: List<Study>, saved: Set<String>, previousVisit: Instant?, today: LocalDate): News` — nuevos: `addedAt > previousVisit` y publicados en los últimos 90 días, más recientes primero; si `previousVisit` es null o no hay nuevos, `isFallback = true` y los 20 últimos publicados. Avisos: entradas con `highlight && otherIsNewer && createdAt > previousVisit` (todas si `previousVisit` es null, como mucho 10), con `newer` presente en el catálogo; los de estudios guardados primero.
  - `Related.kt`: `data class RelatedView(val newerEvidence: List<Pair<Evidence, Study>>, val updates: List<Pair<Evidence, Study>>, val comparisons: List<Pair<Evidence, Study>>, val similar: List<Study>)`; `fun relatedFor(study: Study, byId: Map<String, Study>): RelatedView` — `newerEvidence`: `highlight && otherIsNewer`; `updates` (este estudio es el nuevo): `highlight && !otherIsNewer`; `comparisons`: el resto salvo `sin_relacion`; se omiten ids ausentes de `byId`.
  - `Text.kt`: `fun stripTags(html: String): String` (quita etiquetas, decodifica `&amp; &lt; &gt; &quot; &#39;`, compacta espacios); `fun normalize(text: String): String` (minúsculas y sin tildes, para la búsqueda).

- [ ] **Step 1:** Tests con los valores de arriba, incluidos: `scoreBand(70) == GREEN`, `scoreBand(69) == AMBER`, `scoreBand(45) == AMBER`, `scoreBand(44) == RED`; `relativeAge` en 0, 1, 29, 31, 400 días; `isStale` con 8 días → true, 6 → false, null → true; `applyQuery` con texto «cafeina» encuentra un estudio cuyo `titleEs` contiene «Cafeína» (sin tilde ni mayúsculas) y no uno que solo dice «Caffeine»; filtros combinados; `buildNews` sin visita previa → fallback; aviso de guardado delante; `relatedFor` omite `sin_relacion` e ids que faltan.
- [ ] **Step 2:** Run `.\gradlew.bat testDebugUnitTest --tests "com.estudiosgym.app.domain.*"` → FAIL.
- [ ] **Step 3:** Implementar los seis ficheros.
- [ ] **Step 4:** Run → PASS.
- [ ] **Step 5:** Commit `feat(app): lógica de etiquetas, filtros, novedades y relaciones`.

### Task 6: Estructura de la app, repositorio y Novedades

**Files:**
- Create: `android/app/src/main/java/com/estudiosgym/app/data/CatalogRepository.kt`, `android/app/src/main/java/com/estudiosgym/app/App.kt` (Application con contenedor manual de dependencias)
- Create en `ui/`: `AppNav.kt` (barra inferior con Novedades, Explorar, Guardados, Ajustes y ruta `study/{id}`), `theme/Theme.kt`, `components/StudyRow.kt` (nota con color y «provisional», título en español o el original, categorías, antigüedad, icono de retractado), `news/NewsScreen.kt`, `news/NewsViewModel.kt`
- Modify: `MainActivity.kt`, `AndroidManifest.xml` (`android:name=".App"`)

**Interfaces:**
- Consumes: `RoomCatalogStore`, `SyncEngine`, `CatalogApi` (Tasks 3–4); `buildNews`, `isStale`, `relativeAge`, `scoreBand` (Task 5).
- Produces: `class CatalogRepository(store: RoomCatalogStore, sync: SyncEngine, clock: Clock)` con `val studies: StateFlow<List<Study>>`, `val byId: StateFlow<Map<String, Study>>`, `val saved: StateFlow<Set<String>>`, `val syncState: StateFlow<SyncUiState>` (`Idle`, `Running`, `Done(result: SyncResult)`), `val generatedAt: StateFlow<Instant?>`, `suspend fun load()`, `fun syncInBackground()`, `suspend fun toggleSaved(id: String)`, `suspend fun markVisit(): Instant?` (guarda la visita anterior en `META_PREVIOUS_VISIT`, la actual en `META_LAST_VISIT` y devuelve la anterior; se llama una vez por arranque de la app). Las pantallas posteriores lo reciben por el contenedor de `App`.
- Comportamiento: al abrir, carga lo local, pinta y lanza la sincronización en segundo plano (`Dispatchers.IO`); al terminar con `Updated`, recarga. Barra superior de Novedades con indicador de progreso fino mientras sincroniza. Avisos (tarjeta, no diálogo): sin datos y sin conexión → «No se ha podido descargar el catálogo. Comprueba la conexión.» con botón «Reintentar»; `isStale` → «El catálogo lleva más de 7 días sin actualizarse.»; `NeedsAppUpdate` → texto de Global Constraints.
- Novedades: sección «CAMBIOS EN LA EVIDENCIA» (texto: «Un estudio nuevo {confirma|amplía|contradice} uno{ que guardaste}» y el título del antiguo; toca → abre el antiguo) y sección «N NUEVOS DESDE TU ÚLTIMA VISITA» o, en fallback, «ÚLTIMAS PUBLICACIONES».

- [ ] **Step 1:** Test JVM `CatalogRepositoryTest.markVisitReturnsPrevious()` y `syncUpdatedReloadsStudies()` con `SyncEngine` sobre `MockWebServer` y un store falso que implemente lo necesario (extraer de `RoomCatalogStore` una interfaz `LocalCatalog` si hace falta para el test; anotar el nombre en el commit).
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implementar. **Step 4:** Run → PASS.
- [ ] **Step 5:** Instalar en el emulador (`.\gradlew.bat installDebug`), abrir, y comprobar con captura (`adb exec-out screencap -p > novedades.png`, fuera del repositorio) que aparecen estudios reales del catálogo publicado. Probar en modo avión tras la primera carga: la lista sigue y no hay bloqueo.
- [ ] **Step 6:** Commit `feat(app): navegación, sincronización al abrir y Novedades`.

### Task 7: Explorar y Guardados

**Files:**
- Create en `ui/`: `explore/ExploreScreen.kt`, `explore/ExploreViewModel.kt`, `saved/SavedScreen.kt`

**Interfaces:**
- Consumes: `CatalogRepository` (Task 6), `ExploreQuery`, `applyQuery`, `MUSCLES`, `NUTRITION`, `categoryLabel`, `AgeFilter`, `Sort` (Task 5), `StudyRow` (Task 6).
- Explorar: cuadrícula con dos bloques, «Músculos» y «Nutrición», más «Todos». Al tocar uno, lista con buscador arriba, chips de antigüedad, filtro de nota mínima (0, 45, 70: «Todas», «45+», «70+»), orden «Recientes» / «Mejor nota», y contador «N estudios». El filtrado se hace en `Dispatchers.Default` con `debounce` de 200 ms sobre el texto.
- Guardados: lista de los estudios con estrella, más recientes guardados primero; vacío → «Aún no has guardado ningún estudio. Toca la estrella en un estudio para guardarlo aquí.»

- [ ] **Step 1:** Test JVM `ExploreViewModelTest.filtersByCategoryAndText()` (usa `runTest` y `StandardTestDispatcher`, avanza el `debounce`).
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implementar. **Step 4:** Run → PASS.
- [ ] **Step 5:** En el emulador: Explorar → Isquiotibiales → buscar «curl» → la lista se reduce; Guardados aparece vacío con su texto (guardar se prueba en Task 8).
- [ ] **Step 6:** Commit `feat(app): Explorar con filtros y Guardados`.

### Task 8: Pantalla de un estudio, PDF y resumen oficial

**Files:**
- Create en `ui/study/`: `StudyScreen.kt`, `StudyViewModel.kt`
- Create: `android/app/src/main/java/com/estudiosgym/app/data/remote/AbstractApi.kt`, `android/app/src/main/java/com/estudiosgym/app/data/PdfDownloader.kt`
- Test: `android/app/src/test/java/com/estudiosgym/app/data/remote/AbstractApiTest.kt`, `android/app/src/test/java/com/estudiosgym/app/data/PdfDownloaderTest.kt`

**Interfaces:**
- Consumes: `CatalogRepository`, `relatedFor`, `designLabel`, `verdictLabel`, `stripTags`, `relativeAge`, `scoreBand`.
- Produces:
  - `class AbstractApi(client: OkHttpClient, baseUrl: HttpUrl = "https://www.ebi.ac.uk/".toHttpUrl()) { suspend fun fetch(source: String, sourceId: String): String? }` — URL exacta del contrato; devuelve `stripTags(abstractText)` o null si no hay resultado o falla.
  - `sealed interface PdfResult { data class Saved(val uri: String); data object NotPdf; data class Failed(val message: String) }`
  - `class PdfDownloader(client: OkHttpClient, sink: PdfSink) { suspend fun download(url: String, fileName: String): PdfResult }` — descarga y comprueba que el cuerpo empieza por `%PDF-` antes de escribir nada; `interface PdfSink { fun save(fileName: String, bytes: ByteArray): String }` con implementación `MediaStorePdfSink(context)` (API 29+: `MediaStore.Downloads`; API 26–28: carpeta pública Descargas, pidiendo `WRITE_EXTERNAL_STORAGE` en tiempo de ejecución). Nombre de fichero: DOI o id con caracteres no alfanuméricos sustituidos por `_`, más `.pdf`. Cada guardado se registra con `addDownload`.
- Pantalla: cabecera (título en español o el original, categorías, «hace …», nota con color), estrella en la barra superior, aviso rojo destacado si `retracted` («Este estudio se ha retractado: sus resultados no son fiables.»). Pestañas:
  - **Resumen:** si hay `newerEvidence`, tarjeta «Hay evidencia más reciente» con su veredicto y enlace; conclusión, «Por qué», «Limitaciones» (oculta si vacía), origen («Resumido del texto completo» / «Resumido del resumen oficial») y «Interpretación automática: puede contener errores». Sin resumen: «Resumen pendiente» y el resumen oficial en inglés cargado con `AbstractApi` (o «No se ha podido cargar el resumen oficial» con «Reintentar»).
  - **Fiabilidad:** nota total, «provisional» si aplica, cada `ScorePart` con `label` y `points/max`, y la frase «Orientativa: resume el tipo de estudio, su tamaño y sus citas, no su calidad completa.»
  - **Relacionados:** `updates` («Este estudio actualiza a…»), `newerEvidence`, `comparisons` con `verdictLabel` y explicación, todo bajo «Interpretación automática»; «Estudios parecidos» (`similar`); y al final título original, autores, revista y diseño.
- Botones: «Descargar PDF» solo si `links.pdf` no es null; con `NotPdf` o `Failed` → snackbar «No se ha podido descargar el PDF» con acción «Abrir en la web». «Abrir en la web» siempre (`Intent.ACTION_VIEW` con `links.web`). Con `Saved` → snackbar «PDF guardado en Descargas» con acción «Abrir».

- [ ] **Step 1:** Tests: `AbstractApiTest.returnsPlainTextAbstract()` (respuesta con `<p>` y `&amp;`), `returnsNullWhenNoResults()`, `requestsContractUrl()` (comprueba path y query `EXT_ID:… AND SRC:…`, `resultType=core`, `format=json`); `PdfDownloaderTest.savesRealPdf()`, `htmlIsNotPdf()` (sink no llamado), `http403Fails()` (sink no llamado), `fileNameIsSanitized()`.
- [ ] **Step 2:** Run → FAIL. **Step 3:** Implementar. **Step 4:** Run → PASS.
- [ ] **Step 5:** En el emulador: abrir un estudio con resumen y PDF, revisar las tres pestañas, descargar el PDF (aparece en Descargas), guardar con la estrella y verlo en Guardados; abrir uno sin resumen y ver el resumen oficial en inglés.
- [ ] **Step 6:** Commit `feat(app): pantalla de estudio con pestañas, PDF y resumen oficial`.

### Task 9: Ajustes, APK final e instrucciones

**Files:**
- Create: `android/app/src/main/java/com/estudiosgym/app/ui/settings/SettingsScreen.kt`
- Create: `docs/instalar-app.md`
- Modify: `docs/puesta-en-marcha.md` (enlace a `instalar-app.md` al final)

**Interfaces:**
- Consumes: `CatalogRepository` (`generatedAt`, `syncInBackground`, `syncState`), `RoomCatalogStore.downloads/clearDownloads`.
- Ajustes: «Catálogo actualizado: {fecha local dd/MM/yyyy HH:mm}» y número de estudios; botón «Actualizar ahora» (deshabilitado mientras sincroniza, muestra el resultado: «Ya estaba al día», «Catálogo actualizado», o el error); «Borrar PDF descargados» (confirma con diálogo «¿Borrar los N PDF descargados por la app?», borra solo los registrados y vacía la tabla); sección «Cómo se calcula la nota» con la tabla de puntos de la sección 5.4 de la especificación (copiada literal) y los colores.
- `docs/instalar-app.md`: cómo instalar `app-debug.apk` en el móvil (activar «Instalar apps desconocidas» para el explorador de archivos, copiar el APK por cable o desde Drive), cómo actualizar (instalar encima; los datos y guardados se conservan mientras se compile en este mismo ordenador, porque la firma de depuración es local), y cómo volver a generarlo (`.\gradlew.bat assembleDebug`).

- [ ] **Step 1:** Implementar Ajustes.
- [ ] **Step 2:** Run `.\gradlew.bat testDebugUnitTest assembleDebug` → todos PASS y APK generado; y `.\gradlew.bat connectedDebugAndroidTest` en el emulador → PASS.
- [ ] **Step 3:** Recorrido completo en el emulador contra el catálogo real, con capturas fuera del repositorio: primer arranque, Novedades, Explorar con filtros, estudio con PDF, Guardados, Ajustes → Actualizar ahora, y modo avión. Cualquier fallo se corrige antes de seguir.
- [ ] **Step 4:** Escribir `docs/instalar-app.md`.
- [ ] **Step 5:** Commit `feat(app): ajustes e instrucciones de instalación`.
