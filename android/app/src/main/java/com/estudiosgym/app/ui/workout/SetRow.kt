package com.estudiosgym.app.ui.workout

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.training.SessionSet
import com.estudiosgym.app.domain.training.MAX_REPS
import com.estudiosgym.app.domain.training.MAX_SECONDS
import com.estudiosgym.app.domain.training.MAX_WEIGHT_KG
import com.estudiosgym.app.domain.training.Measure
import com.estudiosgym.app.domain.training.formatKg
import com.estudiosgym.app.domain.training.parseReps
import com.estudiosgym.app.domain.training.parseSeconds
import com.estudiosgym.app.domain.training.parseWeight

/** Cómo va el cronómetro de una serie por tiempo. */
data class HoldDisplay(val label: String, val running: Boolean)

/**
 * Una serie. El texto escrito manda mientras el campo tiene el foco; lo que no se puede leer
 * como número se marca en rojo y no se guarda.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SetRow(
    number: String,
    set: SessionSet,
    measure: Measure,
    weightStep: Double,
    hold: HoldDisplay?,
    onSave: (weightKg: Double?, reps: Int, warmup: Boolean, done: Boolean) -> Unit,
    onRemove: () -> Unit,
    onStartHold: (target: Int) -> Unit,
    onStopHold: () -> Int,
    /** false al corregir un entreno pasado: sus series ya están hechas. */
    showDone: Boolean = true,
) {
    val timed = measure == Measure.SECONDS
    var weightText by rememberSaveable(set.id) { mutableStateOf(set.weightKg?.let(::formatKg).orEmpty()) }
    var repsText by rememberSaveable(set.id) { mutableStateOf("${set.reps}") }
    var weightFocused by remember { mutableStateOf(false) }
    var repsFocused by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    // Lo guardado al empezar a editar: si se acaba escribiendo algo inválido, se vuelve a ello.
    var weightBefore by remember { mutableStateOf(set.weightKg) }
    var repsBefore by remember { mutableStateOf(set.reps) }

    val parse = if (timed) ::parseSeconds else ::parseReps
    val weight = parseWeight(weightText)
    val reps = parse(repsText)
    val weightBad = weightText.isNotBlank() && weight == null
    val complete = weight != null && reps != null

    // Lo guardado puede cambiar desde fuera (se copia el peso a las siguientes series).
    LaunchedEffect(set.weightKg) {
        if (!weightFocused && !weightBad && weight != set.weightKg) weightText = set.weightKg?.let(::formatKg).orEmpty()
    }
    LaunchedEffect(set.reps) {
        if (!repsFocused && reps != null && reps != set.reps) repsText = "${set.reps}"
    }

    fun store(newWeight: String = weightText, newReps: String = repsText, warmup: Boolean = set.warmup, done: Boolean = set.done) {
        val w = parseWeight(newWeight)
        val r = parse(newReps) ?: return
        if (w == null && (newWeight.isNotBlank() || done)) return
        onSave(w, r, warmup, done)
    }

    // Al teclear «999999» no debe quedar guardado el «99» del camino.
    fun typeWeight(text: String) {
        weightText = text
        if (text.isBlank() || parseWeight(text) != null) return store(newWeight = text)
        val before = weightBefore
        if (before != set.weightKg && (before != null || !set.done)) onSave(before, set.reps, set.warmup, set.done)
    }

    fun typeReps(text: String) {
        repsText = text
        if (parse(text) != null) return store(newReps = text)
        if (repsBefore != set.reps) onSave(set.weightKg, repsBefore, set.warmup, set.done)
    }

    fun stepWeight(direction: Int) {
        val next = ((weight ?: 0.0) + direction * weightStep).coerceIn(0.0, MAX_WEIGHT_KG)
        weightText = formatKg(next)
        store(newWeight = weightText)
    }

    fun stepReps(direction: Int) {
        val step = if (timed) 5 else 1
        val next = ((reps ?: set.reps) + direction * step).coerceIn(0, if (timed) MAX_SECONDS else MAX_REPS)
        repsText = "$next"
        store(newReps = repsText)
    }

    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.width(36.dp).height(44.dp)
                    .combinedClickable(onClick = { menu = true }, onLongClick = { menu = true })
                    .semantics { contentDescription = "Opciones de la serie $number" },
                contentAlignment = Alignment.Center,
            ) {
                Text(number, style = MaterialTheme.typography.titleMedium)
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(
                        text = { Text(if (set.warmup) "No es calentamiento" else "Marcar como calentamiento") },
                        onClick = { menu = false; store(warmup = !set.warmup) },
                    )
                    DropdownMenuItem(text = { Text("Borrar serie") }, onClick = { menu = false; onRemove() })
                }
            }
            StepButton("Menos peso, serie $number", false) { stepWeight(-1) }
            NumberField(
                weightText, "Peso de la serie $number", weightBad, KeyboardType.Decimal,
                Modifier.weight(1f).onFocusChanged {
                    if (it.isFocused && !weightFocused) weightBefore = set.weightKg
                    weightFocused = it.isFocused
                },
            ) { typeWeight(it) }
            StepButton("Más peso, serie $number", true) { stepWeight(1) }
            StepButton(if (timed) "Menos segundos, serie $number" else "Menos reps, serie $number", false) { stepReps(-1) }
            NumberField(
                repsText, if (timed) "Segundos de la serie $number" else "Reps de la serie $number", reps == null,
                KeyboardType.Number,
                Modifier.weight(0.8f).onFocusChanged {
                    if (it.isFocused && !repsFocused) repsBefore = set.reps
                    repsFocused = it.isFocused
                },
            ) { typeReps(it) }
            StepButton(if (timed) "Más segundos, serie $number" else "Más reps, serie $number", true) { stepReps(1) }
            if (showDone) {
                Checkbox(
                    checked = set.done,
                    onCheckedChange = { store(done = it) },
                    enabled = complete,
                    modifier = Modifier.semantics { contentDescription = "Serie $number hecha" },
                )
            }
        }
        if (timed && hold != null) {
            Row(Modifier.padding(start = 36.dp), verticalAlignment = Alignment.CenterVertically) {
                if (hold.running) {
                    Text(hold.label, style = MaterialTheme.typography.titleLarge)
                    TextButton(onClick = {
                        val held = onStopHold()
                        if (held > 0) {
                            repsText = "$held"
                            // Sin peso escrito se apuntan los segundos, pero la serie no se marca.
                            store(newReps = repsText, done = parseWeight(weightText) != null)
                        }
                    }) { Text("Parar") }
                } else {
                    TextButton(onClick = { onStartHold(reps ?: set.reps) }) { Text("Iniciar") }
                }
            }
        }
    }
}

@Composable
private fun StepButton(description: String, plus: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(
            if (plus) Icons.Filled.Add else Icons.Filled.Remove,
            contentDescription = description,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun NumberField(
    value: String,
    description: String,
    error: Boolean,
    keyboard: KeyboardType,
    modifier: Modifier,
    onChange: (String) -> Unit,
) {
    val color = if (error) MaterialTheme.colorScheme.error else LocalContentColor.current
    BasicTextField(
        value = value,
        onValueChange = { if (it.length <= 7) onChange(it) },
        modifier = modifier.semantics { contentDescription = description },
        textStyle = MaterialTheme.typography.titleMedium.copy(color = color, textAlign = TextAlign.Center),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        singleLine = true,
        decorationBox = { field ->
            Box(
                Modifier.height(44.dp).border(
                    width = if (error) 2.dp else 1.dp,
                    color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
                    shape = RoundedCornerShape(8.dp),
                ).padding(horizontal = 2.dp),
                contentAlignment = Alignment.Center,
            ) { field() }
        },
    )
}
