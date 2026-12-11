package com.estudiosgym.app.domain.anatomy

/**
 * Los movimientos que puede mostrar una ficha. Es el contrato con la animación (tarea 11):
 * cada `movement` de `anatomy_es.json` tiene que estar aquí, y cada uno de estos ids tiene su
 * animación. Las rotaciones se nombran desde el cuerpo (interna = hacia la línea media).
 */
val MOVEMENT_IDS: Set<String> = linkedSetOf(
    "shoulder-flexion",
    "shoulder-extension",
    "shoulder-abduction",
    "shoulder-adduction",
    "shoulder-internal-rotation",
    "shoulder-external-rotation",
    "shoulder-horizontal-adduction",
    "shoulder-horizontal-abduction",
    "scapula-retraction",
    "scapula-protraction",
    "scapula-elevation",
    "scapula-depression",
    "elbow-flexion",
    "elbow-extension",
    "wrist-flexion",
    "wrist-extension",
    "trunk-flexion",
    "trunk-extension",
    "trunk-lateral-flexion",
    "trunk-rotation",
    "hip-flexion",
    "hip-extension",
    "hip-abduction",
    "hip-adduction",
    "hip-external-rotation",
    "knee-flexion",
    "knee-extension",
    "ankle-plantarflexion",
)
