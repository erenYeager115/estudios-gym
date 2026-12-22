package com.estudiosgym.app.domain.anatomy

/**
 * El material en un instante: una copia de las matrices de [scene] al crearla (16 números por malla, columna a columna, en el
 * orden de `scene.pieces` y sus `parts`). [EquipmentScene] cambia en cada cuadro desde el hilo que reproduce el clip; esta foto
 * no, y por eso la puede leer el hilo de OpenGL. De `scene` solo se leen las mallas, que no cambian nunca.
 */
class EquipmentFrame(val scene: EquipmentScene) {
    /** No se debe modificar. */
    val transforms = FloatArray(16 * scene.pieces.sumOf { it.parts.size })

    init {
        var at = 0
        for (piece in scene.pieces) for (part in piece.parts) {
            part.transform.copyInto(transforms, at)
            at += 16
        }
    }
}

/**
 * El cuerpo y el material de este clip en ese segundo (ver [Clip.poseAt]), listos para dibujar. `equipment` es el de
 * [Clip.scene]: uno por vista, el mismo en todos los cuadros (así las mallas se suben una vez) y usado siempre desde un solo
 * hilo. Se puede publicar un `SceneState` detrás de otro sin esperar a que se dibuje el anterior.
 */
fun Clip.sceneAt(seconds: Float, skeleton: Skeleton, equipment: EquipmentScene, styles: Array<PieceStyle>): SceneState {
    val pose = poseAt(seconds, skeleton, equipment)
    return SceneState(styles, animation = pose, equipment = if (equipment.pieces.isEmpty()) null else EquipmentFrame(equipment))
}
