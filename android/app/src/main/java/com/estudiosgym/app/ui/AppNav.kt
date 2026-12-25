package com.estudiosgym.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.estudiosgym.app.App
import com.estudiosgym.app.data.training.toggleClockPause
import com.estudiosgym.app.service.TimerPrefs
import com.estudiosgym.app.ui.components.FloatingTimer
import com.estudiosgym.app.ui.components.fitScale
import com.estudiosgym.app.ui.components.scaled
import com.estudiosgym.app.ui.launchSafely
import com.estudiosgym.app.ui.components.WORKOUT_ROUTE
import com.estudiosgym.app.ui.library.ExerciseInfoScreen
import com.estudiosgym.app.ui.library.LibraryScreen
import com.estudiosgym.app.ui.library.LibraryViewModel
import com.estudiosgym.app.ui.components.floatingTimerVisible
import com.estudiosgym.app.ui.settings.OverlayPermissionScreen
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.ui.anatomy.AnatomyScreen
import com.estudiosgym.app.ui.anatomy.AnatomyViewModel
import com.estudiosgym.app.ui.anatomy.MuscleScreen
import com.estudiosgym.app.ui.routine.RoutineScreen
import com.estudiosgym.app.ui.routine.ExerciseScreen
import com.estudiosgym.app.ui.routine.RoutineViewModel
import com.estudiosgym.app.ui.studies.CategoryStudiesScreen
import com.estudiosgym.app.ui.history.BodyWeightScreen
import com.estudiosgym.app.ui.history.HistoryScreen
import com.estudiosgym.app.ui.history.HistoryViewModel
import com.estudiosgym.app.ui.history.SessionScreen
import com.estudiosgym.app.ui.history.SessionViewModel
import androidx.compose.runtime.CompositionLocalProvider
import com.estudiosgym.app.ui.settings.LocalTrainingSettings
import com.estudiosgym.app.ui.settings.TrainingSettingsViewModel
import com.estudiosgym.app.ui.workout.StaleWorkoutDialog
import com.estudiosgym.app.ui.workout.SummaryScreen
import com.estudiosgym.app.ui.workout.SummaryViewModel
import com.estudiosgym.app.ui.workout.StaleWorkoutViewModel
import com.estudiosgym.app.ui.workout.WorkoutScreen
import com.estudiosgym.app.ui.workout.WorkoutViewModel
import com.estudiosgym.app.ui.settings.SettingsScreen
import com.estudiosgym.app.ui.soon.SoonScreen
import com.estudiosgym.app.ui.studies.StudiesScreen
import com.estudiosgym.app.ui.tools.PercentScreen
import com.estudiosgym.app.ui.tools.PlatesScreen
import com.estudiosgym.app.ui.tools.RecordsScreen
import com.estudiosgym.app.ui.tools.RecordsViewModel
import com.estudiosgym.app.ui.tools.ToolsScreen
import com.estudiosgym.app.ui.train.TrainActions
import com.estudiosgym.app.ui.train.TrainScreen
import com.estudiosgym.app.ui.train.TrainViewModel
import com.estudiosgym.app.ui.profile.QuestionnaireScreen
import com.estudiosgym.app.ui.profile.QuestionnaireViewModel
import com.estudiosgym.app.ui.progress.ProgressScreen
import com.estudiosgym.app.ui.progress.ProgressViewModel
import com.estudiosgym.app.ui.study.StudyScreen
import com.estudiosgym.app.ui.study.StudyViewModel
import com.estudiosgym.app.data.technique.PoseTrackFile
import com.estudiosgym.app.domain.technique.selectPerson
import com.estudiosgym.app.ui.technique.AnalysisCreator
import com.estudiosgym.app.ui.technique.NewAnalysisScreen
import com.estudiosgym.app.ui.technique.NewAnalysisViewModel
import com.estudiosgym.app.ui.technique.ReviewScreen
import com.estudiosgym.app.ui.technique.ReviewViewModel
import com.estudiosgym.app.ui.technique.TechniqueScreen
import android.net.Uri

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val TABS = listOf(
    Tab("train", "Entreno", Icons.Filled.FitnessCenter),
    Tab("anatomy", "Anatomía", Icons.Filled.Accessibility),
    Tab("technique", "Técnica", Icons.Filled.Videocam),
    Tab("studies", "Estudios", Icons.AutoMirrored.Filled.MenuBook),
    Tab("social", "Social", Icons.Filled.Groups),
)

/**
 * La barra inferior. Las cinco etiquetas comparten tamaño de letra: el que necesita la más ancha para caber entera
 * (con la letra normal del sistema, el de siempre).
 */
@Composable
private fun TabBar(route: String?, onTab: (String) -> Unit) {
    val style = MaterialTheme.typography.labelMedium
    val measurer = rememberTextMeasurer()
    BoxWithConstraints {
        val widest = TABS.maxOf { measurer.measure(it.label, style).size.width }
        val available = constraints.maxWidth.toFloat() / TABS.size - with(LocalDensity.current) { 8.dp.toPx() }
        val labelStyle = style.scaled(fitScale(widest.toFloat(), available))
        NavigationBar {
            TABS.forEach { tab ->
                NavigationBarItem(
                    selected = route == tab.route,
                    onClick = { onTab(tab.route) },
                    icon = { Icon(tab.icon, contentDescription = null) },
                    label = { Text(tab.label, maxLines = 1, softWrap = false, style = labelStyle) },
                )
            }
        }
    }
}

fun NavHostController.openStudy(id: String) = navigate("study/" + android.net.Uri.encode(id))

/** Lleva al entreno en curso: si ya está en la pila vuelve a él (sin duplicarlo), si no lo abre. */
private fun NavHostController.showWorkout() {
    if (!popBackStack(WORKOUT_ROUTE, inclusive = false)) navigate(WORKOUT_ROUTE) { launchSingleTop = true }
}

@Composable
fun AppNav(
    /** Peticiones de «Volver al entreno» que llegan de la notificación o de la burbuja. */
    openWorkoutRequests: Flow<Unit> = emptyFlow(),
    /** Se emite al empezar el primer entreno si aún no se ofreció la burbuja sobre otras apps. */
    overlayOffers: Flow<Unit> = emptyFlow(),
) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val timerPrefs = remember { TimerPrefs(context) }
    val clock by app.training.activeClock.collectAsStateWithLifecycle(initialValue = null)
    var finishRequested by remember { mutableStateOf(false) }
    var offeringOverlay by remember { mutableStateOf(false) }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    LaunchedEffect(openWorkoutRequests) { openWorkoutRequests.collect { nav.showWorkout() } }
    LaunchedEffect(overlayOffers) { overlayOffers.collect { offeringOverlay = true } }
    // Se mira al abrir la app y cada vez que vuelve a primer plano (el servicio mantiene viva la app, así que no basta al crearla);
    // «Seguir» abre el entreno y no se vuelve a preguntar hasta pasado otro umbral.
    val staleViewModel = viewModel { StaleWorkoutViewModel(app.training, settings = app.settings) }
    val trainingSettings by app.settings.training.collectAsStateWithLifecycle(initialValue = app.settings.current)
    LifecycleEventEffect(Lifecycle.Event.ON_START) { staleViewModel.check() }
    val stale by staleViewModel.stale.collectAsStateWithLifecycle()
    StaleWorkoutDialog(staleViewModel, onContinue = { nav.showWorkout() })
    if (offeringOverlay) {
        AlertDialog(
            onDismissRequest = { offeringOverlay = false },
            title = { Text("Cronómetro sobre otras apps") },
            text = {
                Text(
                    "Si quieres, el tiempo del entreno puede verse en una burbuja encima de las demás apps. " +
                        "Es opcional: sin ella, el tiempo sigue en la notificación y en el botón de esta app. " +
                        "Puedes cambiarlo cuando quieras en Ajustes.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    offeringOverlay = false
                    nav.navigate("overlay") { launchSingleTop = true }
                }) { Text("Ver cómo") }
            },
            dismissButton = { TextButton(onClick = { offeringOverlay = false }) { Text("Ahora no") } },
        )
    }
    Scaffold(
        bottomBar = {
            if (TABS.any { it.route == route }) {
                TabBar(route) { tab ->
                    nav.navigate(tab) {
                        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        },
    ) { padding ->
        // Se marca como consumido para que las pantallas interiores no vuelvan a sumar el margen.
        val bottom = PaddingValues(bottom = padding.calculateBottomPadding())
        Box(Modifier.padding(bottom).consumeWindowInsets(bottom)) {
        // Los ajustes de entreno vigentes para las pantallas que los necesitan (pantalla encendida, primer día de la semana…).
        CompositionLocalProvider(LocalTrainingSettings provides trainingSettings) {
        NavHost(nav, startDestination = "train", modifier = Modifier.fillMaxSize()) {
            val openSettings = { nav.navigate("settings") { launchSingleTop = true } }
            val openWorkout: () -> Unit = { nav.navigate("workout") { launchSingleTop = true } }
            composable("train") {
                TrainScreen(
                    viewModel { TrainViewModel(app.training, app.standards, app.exercises) },
                    app.exercises,
                    TrainActions(
                        settings = openSettings,
                        questionnaire = { nav.navigate("questionnaire") { launchSingleTop = true } },
                        answers = { nav.navigate("questionnaire/answers") { launchSingleTop = true } },
                        workout = openWorkout,
                        routine = { nav.navigate("routine/$it") { launchSingleTop = true } },
                        history = { nav.navigate("history") { launchSingleTop = true } },
                        bodyWeight = { nav.navigate("bodyweight") { launchSingleTop = true } },
                        progress = { nav.navigate("progress") { launchSingleTop = true } },
                        tools = { nav.navigate("tools") { launchSingleTop = true } },
                        library = { nav.navigate("library") { launchSingleTop = true } },
                    ),
                )
            }
            composable("questionnaire") {
                QuestionnaireScreen(
                    viewModel { QuestionnaireViewModel(app.training, app.exercises) },
                    app.exercises,
                    onSaved = { nav.popBackStack("train", inclusive = false) },
                    onExit = { nav.popBackStack() },
                )
            }
            composable("questionnaire/answers") {
                QuestionnaireScreen(
                    viewModel { QuestionnaireViewModel(app.training, app.exercises, editingAnswers = true) },
                    app.exercises,
                    onSaved = { nav.popBackStack("train", inclusive = false) },
                    onExit = { nav.popBackStack() },
                )
            }
            composable("routine/{id}") { entry ->
                val routineId = entry.arguments?.getString("id")?.toLongOrNull() ?: 0L
                RoutineScreen(
                    viewModel { RoutineViewModel(app.training, app.exercises) },
                    routineId,
                    app.exercises,
                    onBack = { nav.popBackStack() },
                    onExercise = { nav.navigate("exercise/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                    onStarted = openWorkout,
                    // Duplicar abre la copia en lugar de la original.
                    onOpenRoutine = { id ->
                        nav.navigate("routine/$id") {
                            popUpTo("routine/{id}") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable("library") {
                LibraryScreen(
                    viewModel { LibraryViewModel(app.training.ratings, createSavedStateHandle()) },
                    app.exercises,
                    onBack = { nav.popBackStack() },
                    onExercise = { nav.navigate("library/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                )
            }
            composable("library/{id}") { entry ->
                ExerciseInfoScreen(
                    entry.arguments?.getString("id").orEmpty(),
                    app,
                    onBack = { nav.popBackStack() },
                    onMuscle = { nav.navigate("anatomy/${it.name}") { launchSingleTop = true } },
                    // De ficha a ficha no vale launchSingleTop (sustituiría la actual): solo navega la que está delante.
                    onExercise = {
                        if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                            nav.navigate("library/" + android.net.Uri.encode(it))
                        }
                    },
                )
            }
            composable("exercise/{id}") { entry ->
                val exerciseId = entry.arguments?.getString("id").orEmpty()
                ExerciseScreen(
                    exerciseId,
                    app.exercises,
                    app.training,
                    onBack = { nav.popBackStack() },
                    onStudies = { nav.navigate("category/$it") { launchSingleTop = true } },
                    onMuscle = { nav.navigate("anatomy/${it.name}") },
                    onHowTo = { nav.navigate("library/" + android.net.Uri.encode(exerciseId)) { launchSingleTop = true } },
                )
            }
            composable("category/{code}") { entry ->
                CategoryStudiesScreen(
                    app.repository,
                    entry.arguments?.getString("code").orEmpty(),
                    onBack = { nav.popBackStack() },
                    onOpenStudy = nav::openStudy,
                )
            }
            composable(WORKOUT_ROUTE) {
                WorkoutScreen(
                    viewModel { WorkoutViewModel(app.training, app::vibrate, app.settings, app::playRestSound) },
                    app.exercises,
                    onExit = { nav.popBackStack("train", inclusive = false) },
                    onSummary = { id, weightsNotSaved ->
                        // El resumen sustituye al entreno: «Listo» o atrás llevan a Entreno.
                        nav.navigate("summary/$id?fresh=true&weightsNotSaved=$weightsNotSaved") {
                            popUpTo(WORKOUT_ROUTE) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                    onExercise = { nav.navigate("exercise/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                    finishRequested = finishRequested,
                    onFinishRequestHandled = { finishRequested = false },
                )
            }
            composable(
                "summary/{id}?fresh={fresh}&weightsNotSaved={weightsNotSaved}",
                arguments = listOf(
                    navArgument("id") { type = NavType.LongType },
                    navArgument("fresh") { type = NavType.BoolType; defaultValue = false },
                    navArgument("weightsNotSaved") { type = NavType.BoolType; defaultValue = false },
                ),
            ) { entry ->
                val id = entry.arguments?.getLong("id") ?: 0L
                val fresh = entry.arguments?.getBoolean("fresh") ?: false
                val summary = viewModel(key = "summary-$id-$fresh") {
                    SummaryViewModel(id, app.training, app.standards, app.exercises, fresh)
                }
                val summaryState by summary.state.collectAsStateWithLifecycle()
                SummaryScreen(
                    state = summaryState,
                    catalog = app.exercises,
                    // Recién terminado se vuelve a Entreno; desde el historial, a donde se estaba.
                    onDone = { if (fresh) nav.popBackStack("train", inclusive = false) else nav.popBackStack() },
                    weightsNotSaved = entry.arguments?.getBoolean("weightsNotSaved") ?: false,
                )
            }
            composable("history") {
                HistoryScreen(
                    viewModel { HistoryViewModel(app.training) },
                    onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate("session/$it") { launchSingleTop = true } },
                )
            }
            composable("session/{id}") { entry ->
                val id = entry.arguments?.getString("id")?.toLongOrNull() ?: 0L
                SessionScreen(
                    viewModel { SessionViewModel(id, app.training) },
                    app.exercises,
                    // Solo si sigue delante: el aviso de «borrado» puede llegar con otra pantalla encima.
                    onBack = { nav.popBackStack("session/{id}", inclusive = true) },
                    onExercise = { nav.navigate("exercise/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                    onSummary = { nav.navigate("summary/$id") { launchSingleTop = true } },
                )
            }
            composable("bodyweight") { BodyWeightScreen(app.training, onBack = { nav.popBackStack() }) }
            composable("progress") {
                ProgressScreen(
                    viewModel { ProgressViewModel(app.training, app.standards, app.exercises) },
                    app.exercises,
                    onBack = { nav.popBackStack() },
                    onQuestionnaire = { nav.navigate("questionnaire/answers") { launchSingleTop = true } },
                    onExercise = { nav.navigate("exercise/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                    onStudies = { nav.navigate("category/$it") { launchSingleTop = true } },
                    onBodyWeight = { nav.navigate("bodyweight") { launchSingleTop = true } },
                )
            }
            composable("tools") {
                ToolsScreen(
                    onBack = { nav.popBackStack() },
                    onPlates = { nav.navigate("tools/plates") { launchSingleTop = true } },
                    onPercent = { nav.navigate("tools/percent") { launchSingleTop = true } },
                    onRecords = { nav.navigate("tools/records") { launchSingleTop = true } },
                )
            }
            composable("tools/plates") {
                PlatesScreen(viewModel { TrainingSettingsViewModel(app.settings) }, onBack = { nav.popBackStack() })
            }
            composable("tools/percent") {
                PercentScreen(
                    viewModel { TrainingSettingsViewModel(app.settings) },
                    viewModel { RecordsViewModel(app.training.trainingLog, app.exercises) },
                    onBack = { nav.popBackStack() },
                )
            }
            composable("tools/records") {
                RecordsScreen(
                    viewModel { RecordsViewModel(app.training.trainingLog, app.exercises) },
                    onBack = { nav.popBackStack() },
                    onExercise = { nav.navigate("exercise/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                )
            }
            composable("anatomy") {
                AnatomyScreen(
                    viewModel { AnatomyViewModel() },
                    onOpenMuscle = { nav.navigate("anatomy/${it.name}") { launchSingleTop = true } },
                    onExercises = { nav.navigate("library") { launchSingleTop = true } },
                )
            }
            // Puente para quien actualiza desde la 2.6 con «Animaciones de prueba» abierta: la pila guardada nombra esta ruta y,
            // sin ella, la app se cierra al restaurarla. Tiene que ir antes de «anatomy/{muscle}». Se puede quitar en un par de versiones.
            composable("anatomy/clips") { LaunchedEffect(Unit) { nav.popBackStack() } }
            composable("anatomy/{muscle}") { entry ->
                val muscle = Muscle.entries.firstOrNull { it.name == entry.arguments?.getString("muscle") }
                if (muscle == null) {
                    // Nombre desconocido (un enlace viejo, por ejemplo): se vuelve atrás sin cerrar la app.
                    LaunchedEffect(Unit) { nav.popBackStack() }
                } else {
                    MuscleScreen(
                        muscle,
                        app,
                        onBack = { nav.popBackStack() },
                        // Sin launchSingleTop: de una ficha se puede ir a la de otro músculo (misma ruta, otro argumento).
                        onMuscle = {
                            if (entry.lifecycle.currentState == Lifecycle.State.RESUMED) nav.navigate("anatomy/${it.name}")
                        },
                        onExercise = { nav.navigate("library/" + android.net.Uri.encode(it)) { launchSingleTop = true } },
                    )
                }
            }
            composable("technique") {
                TechniqueScreen(
                    app.technique,
                    app.techniqueTexts,
                    app.scope,
                    onNew = { nav.navigate("technique/new") { launchSingleTop = true } },
                    onOpen = { nav.navigate("technique/$it") { launchSingleTop = true } },
                )
            }
            composable("technique/new") {
                NewAnalysisScreen(
                    viewModel { NewAnalysisViewModel<Uri>(AnalysisCreator(app.technique::create)) },
                    app.techniqueTexts,
                    onExit = { nav.popBackStack() },
                    // El nuevo análisis sale de la pila: «atrás» desde el repaso vuelve a la lista.
                    onDone = { id ->
                        nav.navigate("technique/$id") {
                            popUpTo("technique/new") { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable("technique/{id}") { entry ->
                val id = entry.arguments?.getString("id")?.toLongOrNull()
                if (id == null) {
                    LaunchedEffect(Unit) { nav.popBackStack() }
                } else {
                    ReviewScreen(
                        viewModel(key = "review-$id") {
                            ReviewViewModel(
                                id,
                                load = app.technique::get,
                                readTrack = { file -> selectPerson(PoseTrackFile.read(file)) },
                            )
                        },
                        app.techniqueTexts,
                        onBack = { nav.popBackStack() },
                    )
                }
            }
            composable("studies") { StudiesScreen(app.repository, nav::openStudy, openSettings) }
            composable("social") { SoonScreen("Social") }
            composable("settings") {
                SettingsScreen(
                    app.repository, app.training, app.technique,
                    viewModel { TrainingSettingsViewModel(app.settings) },
                    onBack = { nav.popBackStack() },
                    onOverlay = { nav.navigate("overlay") { launchSingleTop = true } },
                )
            }
            composable("overlay") { OverlayPermissionScreen(onBack = { nav.popBackStack() }) }
            composable("study/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                StudyScreen(
                    viewModel(key = id) { StudyViewModel(id, app.repository, app.abstractApi, app.pdfDownloader) },
                    onBack = { nav.popBackStack() },
                    onOpenStudy = nav::openStudy,
                )
            }
        }
        }
        val visible = floatingTimerVisible(route, clock != null, keyboardOpen, dialogOpen = stale != null || offeringOverlay)
        clock?.takeIf { visible }?.let { current ->
            FloatingTimer(
                clock = current,
                // Con la app a pantalla completa el botón no puede quedar bajo la barra de estado.
                modifier = Modifier.statusBarsPadding(),
                initial = timerPrefs.buttonPosition,
                onPositionChanged = { timerPrefs.buttonPosition = it },
                onTogglePause = {
                    app.scope.launchSafely(onError = { /* Sin aviso: el botón sigue como estaba y se puede volver a pulsar. */ }) {
                        app.training.toggleClockPause()
                    }
                },
                onOpenWorkout = { nav.showWorkout() },
                onFinish = {
                    // El flujo de terminar es el de la pantalla del entreno: se abre y se pide allí.
                    finishRequested = true
                    nav.showWorkout()
                },
            )
        }
        }
    }
}
