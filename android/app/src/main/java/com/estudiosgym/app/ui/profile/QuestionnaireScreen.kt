package com.estudiosgym.app.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.AGES
import com.estudiosgym.app.domain.training.Answers
import com.estudiosgym.app.domain.training.BODY_RATIO_NOTICE
import com.estudiosgym.app.domain.training.Gear
import com.estudiosgym.app.domain.training.Goal
import com.estudiosgym.app.domain.training.HEIGHTS_CM
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.MAX_BODY_KG
import com.estudiosgym.app.domain.training.MIN_WEIGHT_KG
import com.estudiosgym.app.domain.training.PainLevel
import com.estudiosgym.app.domain.training.PainZone
import com.estudiosgym.app.domain.training.Sex
import com.estudiosgym.app.domain.training.Step
import com.estudiosgym.app.domain.training.TARGET_GROUPS
import com.estudiosgym.app.domain.training.canAdvance
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.unusualBodyRatio
import com.estudiosgym.app.domain.training.togglePain
import com.estudiosgym.app.domain.training.togglePriority
import com.estudiosgym.app.domain.training.withPainLevel
import com.estudiosgym.app.domain.training.withoutPains
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.components.NumberWheel

private const val NOTICE_TEXT = "Esta app no sustituye a un médico ni a un entrenador. Si tienes una enfermedad, " +
    "una lesión o cualquier duda médica, consulta antes de entrenar."

/** De [min] a [max] de medio en medio kilo. */
private fun halfKilos(min: Double, max: Double = MAX_BODY_KG): List<Double> =
    (Math.round(min * 2)..Math.round(max * 2)).map { it / 2.0 }

/** Aviso que informa sin bloquear: no impide seguir. */
@Composable
private fun BodyRatioNotice(answers: Answers, withTarget: Boolean) {
    if (unusualBodyRatio(answers.weightKg, if (withTarget) answers.target() else null, answers.heightCm)) {
        Text(
            BODY_RATIO_NOTICE,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

@Composable
fun QuestionnaireScreen(viewModel: QuestionnaireViewModel, catalog: ExerciseCatalog, onSaved: () -> Unit, onExit: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val goBack = { if (!viewModel.back()) onExit() }
    BackHandler { goBack() }

    Scaffold(topBar = { BackTopBar(if (state.step == null) "Tu rutina" else "Crear rutina", goBack) }) { padding ->
        val step = state.step
        if (step == null) {
            state.preview?.let { preview ->
                RoutinePreview(
                    preview, catalog, Modifier.padding(padding),
                    onSave = { viewModel.save(onSaved) },
                    onSaveAnswersOnly = if (viewModel.editingAnswers) ({ viewModel.saveAnswersOnly(onSaved) }) else null,
                )
            }
            return@Scaffold
        }
        Column(Modifier.padding(padding).fillMaxSize().padding(16.dp)) {
            if (step != Step.NOTICE) {
                LinearProgressIndicator(
                    progress = { state.index.toFloat() / state.total },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("${state.index} de ${state.total}", style = MaterialTheme.typography.labelMedium)
            }
            Column(
                Modifier.weight(1f).fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // `key` evita que una pregunta herede la posición de la anterior.
                key(step) {
                    Column(
                        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) { Question(step, state.answers, viewModel::answer) }
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                if (step == Step.NOTICE) {
                    Button(onClick = { viewModel.answer { it.copy(accepted = true) }; viewModel.next() }) { Text("Acepto") }
                } else {
                    OutlinedButton(onClick = { goBack() }) { Text("Atrás") }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = { viewModel.next() }, enabled = canAdvance(step, state.answers)) { Text("Siguiente") }
                }
            }
        }
    }
}

@Composable
private fun Question(step: Step, answers: Answers, answer: ((Answers) -> Answers) -> Unit) {
    val title = when (step) {
        Step.NOTICE -> "Antes de empezar"
        Step.SEX -> "Sexo"
        Step.AGE -> "¿Cuántos años tienes?"
        Step.HEIGHT -> "¿Cuánto mides?"
        Step.WEIGHT -> "¿Cuánto pesas?"
        Step.GOAL -> "¿Cuál es tu objetivo principal?"
        Step.TARGET_WEIGHT -> "¿Qué peso quieres tener?"
        Step.LEVEL -> "¿Qué experiencia tienes?"
        Step.DAYS -> "¿Cuántos días puedes entrenar a la semana?"
        Step.MINUTES -> "¿Cuánto tiempo tienes por sesión?"
        Step.GEAR -> "¿Con qué material entrenas?"
        Step.PULLUP_BAR -> "¿Tienes barra de dominadas?"
        Step.PRIORITIES -> "¿Qué músculos quieres priorizar? (hasta 3)"
        Step.PAINS -> "¿Tienes molestias en alguna zona?"
    }
    Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth())
    Spacer(Modifier.height(16.dp))
    when (step) {
        Step.NOTICE -> Text(NOTICE_TEXT, style = MaterialTheme.typography.bodyLarge)
        Step.SEX -> Choices(Sex.entries, answers.sex, { it.label }) { v -> answer { it.copy(sex = v) } }
        Step.AGE -> NumberWheel(AGES.toList(), answers.age, { "$it años" }) { v -> answer { it.copy(age = v) } }
        Step.HEIGHT -> {
            NumberWheel(HEIGHTS_CM.toList(), answers.heightCm, { "$it cm" }) { v -> answer { it.copy(heightCm = v) } }
            BodyRatioNotice(answers, withTarget = false)
        }
        Step.WEIGHT -> {
            NumberWheel(halfKilos(MIN_WEIGHT_KG), answers.weightKg, { "${formatKg(it)} kg" }) { v ->
                answer { it.copy(weightKg = v) }
            }
            BodyRatioNotice(answers, withTarget = false)
        }
        Step.GOAL -> Choices(Goal.entries, answers.goal, { it.label }) { v -> answer { it.copy(goal = v) } }
        Step.TARGET_WEIGHT -> {
            val range = answers.targetRange
            NumberWheel(halfKilos(range.start, range.endInclusive), answers.target(), { "${formatKg(it)} kg" }) { v ->
                answer { it.copy(targetWeightKg = v) }
            }
            BodyRatioNotice(answers, withTarget = true)
            Text("No cambia los ejercicios: sirve para seguir tu evolución.", style = MaterialTheme.typography.bodySmall)
        }
        Step.LEVEL -> Choices(
            Level.entries, answers.level,
            {
                when (it) {
                    Level.BEGINNER -> "Principiante (menos de 6 meses)"
                    Level.INTERMEDIATE -> "Intermedio (de 6 meses a 2 años)"
                    Level.ADVANCED -> "Avanzado (más de 2 años)"
                }
            },
        ) { v -> answer { it.copy(level = v) } }
        Step.DAYS -> Choices((2..6).toList(), answers.days, { "$it días" }) { v -> answer { it.copy(days = v) } }
        Step.MINUTES -> Choices(listOf(30, 45, 60, 75, 90), answers.minutes, { "$it minutos" }) { v ->
            answer { it.copy(minutes = v) }
        }
        Step.GEAR -> Choices(Gear.entries, answers.gear, { it.label }) { v -> answer { it.copy(gear = v) } }
        Step.PULLUP_BAR -> Choices(listOf(true, false), answers.pullupBar, { if (it) "Sí" else "No" }) { v ->
            answer { it.copy(pullupBar = v) }
        }
        Step.PRIORITIES -> {
            Check("Equilibrado", answers.priorities?.isEmpty() == true) { answer { it.copy(priorities = emptySet()) } }
            TARGET_GROUPS.forEach { group ->
                Check(group.label, answers.priorities?.contains(group) == true) {
                    answer { it.copy(priorities = togglePriority(it.priorities.orEmpty(), group)) }
                }
            }
        }
        Step.PAINS -> {
            Check("Ninguna", answers.pains?.isEmpty() == true) { answer { it.withoutPains() } }
            PainZone.entries.forEach { zone ->
                val name = zone.label.replaceFirstChar(Char::uppercase)
                val marked = answers.pains?.contains(zone) == true
                Check(name, marked) { answer { it.togglePain(zone) } }
                if (marked) {
                    Column(Modifier.padding(start = 32.dp).selectableGroup()) {
                        Choices(
                            PainLevel.entries, answers.painLevels[zone], { it.label },
                            // TalkBack tiene que decir de qué zona es cada opción.
                            description = { "$name: ${it.label}" },
                        ) { level -> answer { it.withPainLevel(zone, level) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun <T> Choices(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    description: ((T) -> String)? = null,
    onSelect: (T) -> Unit,
) {
    options.forEach { option ->
        Row(
            Modifier.fillMaxWidth()
                .selectable(selected = option == selected, role = Role.RadioButton) { onSelect(option) }
                .then(description?.let { Modifier.semantics { contentDescription = it(option) } } ?: Modifier)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = option == selected, onClick = null)
            Text(
                label(option),
                // Con descripción propia, el texto no se lee otra vez.
                Modifier.padding(start = 12.dp)
                    .then(if (description != null) Modifier.clearAndSetSemantics {} else Modifier),
                style = MaterialTheme.typography.bodyLarge,
            )
        }
    }
}

@Composable
private fun Check(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox) { onToggle() }.padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
}
