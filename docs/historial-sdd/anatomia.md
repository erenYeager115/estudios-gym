# SDD ledger — plan: docs/superpowers/plans/2026-12-11-anatomia.md
Spec: docs/superpowers/specs/2026-12-11-anatomia-design.md (aprobado). Rama feat/anatomia (desde feat/progreso, 42838f6). Plan commit: ver git log.

## Pre-flight
| Fila | Qué se comprobó | Hallazgo |
|---|---|---|
| T1↔T2 | convertir.py (T1 lo crea, T2 lo modifica) | T1 menciona `--extra`; T2 integra llamando a faltantes.py. Ruling: T1 NO implementa `--extra`; T2 llama a faltantes.py desde convertir.py — plan ambiguo, coste si mal: un argumento sobrante |
| T1↔T3 | formato binario | iguales; T3 exige los 27 músculos, cierto tras T2 (orden correcto) |
| T2↔T7 | generated_zones.json | T2 lo produce, T7 lo consume: coinciden |
| T3↔T8↔T10 | AnatomyRepository | T3 modelo, T8 contenido y zonas, T10 esqueleto: aditivo |
| T4↔T5↔T8↔T10 | SceneState y MuscleScreen | corregido en el plan: SceneState(styles) → +zones (T8) → +animation (T10); MuscleScreen título (T5) → completa (T8) |
| T6↔T11 | MOVEMENT_IDS (28) vs MOVEMENTS | 28 ids en ambos |
| T7↔T9 | anatomy_zones.json | T9 lo lee para segmentos de origen/inserción: orden correcto |
| T10↔T11 | JointAngle, Mat4 | definidos en T10, usados en T11 |
| T1..T12 | cada tarea consigo misma | sin contradicciones entre sus pruebas, sus ficheros y las tareas posteriores; T3 y T11 leen assets reales (como StandardsTest) |
Ruling: modelos — sonnet para implementadores y revisores de tarea, opus para la revisión final (fable exige créditos) — coste si mal: revisión algo menos fina.
Ruling: se construye en la rama feat/anatomia sin worktree aparte (como en las entregas 1 y 2) — coste si mal: ninguno apreciable.
Task 1: implementada (831ddc2), pendiente de revisión. 25/27 cobertura (faltan LATS y RECTUS_ABDOMINIS), 3,6 MB, 330 801 triángulos.
Ruling: el vértice mide 10 bytes (cabecera vertexStride) en vez de los 8 del plan — el plan sumaba mal (3×int16+3×int8+1) — coste si mal: ninguno, la tarea 3 lee vertexStride.
Ruling: las piezas generadas de la tarea 2 se limitan a 4 500 triángulos cada una (margen de 19 000 hasta 350 000) — coste si mal: dorsal y recto menos detallados.
Minor (T1): el oblicuo externo queda rugoso con rendijas en la línea alba, facetas en el glúteo, manos y pies toscos — para la ronda estética.
Task 1: complete (commits 25dd2c6..831ddc2, review clean)
Minor (T1): pieza de cuádriceps única incluye el vasto intermedio en capa 0 (límite de agrupar); huesos finos pierden ~25 % de volumen al simplificar (área conservada); la lectura en Kotlin no debe suponer alineación a 4 bytes en la zona de índices. Se pasan a la tarea 2 (mismo fichero): error si falta un .obj mapeado, --check de (muscle, side) duplicado / huesos en capa 2 / caja global, vista.py valida --muscle, README con `.venv`.
Task 2: implementada (ed73cd3); revisión: 2 importantes (muros del borde de las 4 piezas generadas con el sentido inverso; --check no lo detecta). Ronda de arreglos 1/5 en curso.
Minor (T2): lámina del dorsal lisa y borde superior casi horizontal; quilla gruesa en el extremo bajo del recto; pliegues en el flanco del dorsal (~4 % del área); espejo L/R aproximado (hasta 15,5 mm) a propósito; el dorsal cruza el coracobraquial en la axila.
- PAUSA pedida por el usuario durante la ronda de arreglos 1/5 de la tarea 2; subagente a64c156e41ee2d2ab detenido (se puede reanudar con SendMessage). Estado del árbol: ver git status.
Task 2: fix round 1/5 implementada (13f2a2a), pendiente de re-revisión. Minor (T2 fix): la prueba de aristas solo cubre las piezas generadas; las simplificadas de BodyParts3D tienen aristas repetidas (falsos positivos). Costilla 12 no añadida (etiqueta cambiada a «10.ª y 11.ª»).
Task 2: complete (commits 1067c2c..13f2a2a, fix round 1/5: 4 addressed, 0 open; review clean)
