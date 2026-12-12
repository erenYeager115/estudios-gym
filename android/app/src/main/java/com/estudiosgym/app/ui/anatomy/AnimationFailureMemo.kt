package com.estudiosgym.app.ui.anatomy

import com.estudiosgym.app.domain.anatomy.Rig
import com.estudiosgym.app.domain.training.Muscle

/**
 * Recuerda el último protagonista que no se pudo preparar, por (músculo, esqueleto) y no por cada `AnimatedScene`:
 * si la animación crea una escena nueva en cada cuadro, el dibujador no vuelve a construir, reservar memoria ni
 * registrar el mismo error cada vez. Solo se usa desde el hilo de OpenGL.
 */
internal class AnimationFailureMemo {
    private var muscle: Muscle? = null
    private var rig: Rig? = null

    fun remember(muscle: Muscle, rig: Rig) {
        this.muscle = muscle
        this.rig = rig
    }

    fun matches(muscle: Muscle, rig: Rig): Boolean = this.muscle == muscle && this.rig === rig

    fun clear() {
        muscle = null
        rig = null
    }
}
