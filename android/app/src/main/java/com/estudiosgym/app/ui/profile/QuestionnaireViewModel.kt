package com.estudiosgym.app.ui.profile

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.data.training.QuestionnaireStore
import com.estudiosgym.app.domain.training.Answers
import com.estudiosgym.app.domain.training.Routine
import com.estudiosgym.app.domain.training.RoutineWarning
import com.estudiosgym.app.domain.training.Step
import com.estudiosgym.app.domain.training.UserProfile
import com.estudiosgym.app.domain.training.answersFrom
import com.estudiosgym.app.domain.training.generateRoutine
import com.estudiosgym.app.domain.training.routineWarnings
import com.estudiosgym.app.domain.training.steps
import com.estudiosgym.app.domain.training.toProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Preview(val profile: UserProfile, val routine: Routine, val warnings: List<RoutineWarning>)

data class QuestionnaireState(
    val answers: Answers = Answers(),
    val index: Int = 0,
    val preview: Preview? = null,
) {
    /** null cuando ya se han contestado todas y toca ver la rutina. */
    val step: Step? get() = steps(answers).getOrNull(index)

    /** El aviso inicial no cuenta como pregunta. */
    val total: Int get() = steps(answers).size - 1
}

class QuestionnaireViewModel(
    private val repository: QuestionnaireStore,
    private val catalog: ExerciseCatalog,
    /** true si se abre para corregir las respuestas: al final se puede guardar solo ellas. */
    val editingAnswers: Boolean = false,
) : ViewModel() {

    private val _state = MutableStateFlow(QuestionnaireState())
    val state: StateFlow<QuestionnaireState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val saved = repository.profile.first()
            val weight = repository.bodyWeights.first().firstOrNull()?.kg
            _state.update {
                it.copy(
                    answers = if (saved != null && it.index == 0) answersFrom(saved, weight) else it.answers,
                )
            }
        }
    }

    fun answer(change: (Answers) -> Answers) = _state.update { it.copy(answers = change(it.answers)) }

    fun next() = _state.update { current ->
        val index = current.index + 1
        val preview = if (index >= steps(current.answers).size) {
            toProfile(current.answers)?.let { profile ->
                val routine = generateRoutine(profile, catalog)
                Preview(profile, routine, routineWarnings(routine, profile, catalog))
            }
        } else null
        current.copy(index = index, preview = preview)
    }

    /** false si ya estaba en la primera pantalla. */
    fun back(): Boolean {
        if (_state.value.index == 0) return false
        _state.update { it.copy(index = it.index - 1, preview = null) }
        return true
    }

    private var saving = false

    /** «Guardar y añadir rutinas nuevas» / «Proponme una rutina»: las rutinas propuestas se añaden a las que ya hay. */
    fun save(onSaved: () -> Unit) {
        val preview = _state.value.preview ?: return
        if (preview.routine.isEmpty || saving) return
        saving = true
        viewModelScope.launch {
            repository.saveProfileAndAppendRoutines(preview.profile, preview.routine.days)
            onSaved()
        }
    }

    /** «Guardar solo mis respuestas»: perfil y peso corporal, sin tocar las rutinas. */
    fun saveAnswersOnly(onSaved: () -> Unit) {
        val preview = _state.value.preview ?: return
        if (saving) return
        saving = true
        viewModelScope.launch {
            repository.saveProfileOnly(preview.profile)
            onSaved()
        }
    }
}
