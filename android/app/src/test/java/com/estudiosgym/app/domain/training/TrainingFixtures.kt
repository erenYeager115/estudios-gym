package com.estudiosgym.app.domain.training

import com.estudiosgym.app.data.training.ExerciseCatalog
import java.io.File

/** El catálogo que va dentro de la app. Las pruebas se ejecutan desde el directorio del módulo. */
fun realCatalog(): ExerciseCatalog = ExerciseCatalog.parse(File("src/main/assets/exercises.json").readText())
