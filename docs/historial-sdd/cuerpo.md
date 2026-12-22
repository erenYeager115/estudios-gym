# SDD ledger — plan: docs/superpowers/plans/2026-12-20-cuerpo.md

Spec: docs/superpowers/specs/2026-12-20-cuerpo-design.md (aprobado 2026-12-20). Rama feat/cuerpo desde feat/mejoras (9996892 + docs 4606dd5, 63defc0, d47a3be, aacc621).
Entrega 1 = tareas 1–4 (parada obligatoria tras la 4). Entrega 2 = tareas 5–11, solo tras el visto bueno del usuario.

## Pre-flight

| Tareas | Comparten | Hallazgo |
|---|---|---|
| T1 → T2 | anatomy.bin v2 (group, kind base, 3 bases, stride 10) | Coherente: T2 consume exactamente lo que T1 produce. |
| T2 → T3 | isVisible(piece, layer), PieceKind.BASE, Piece.group | Coherente. T2 deja compilar sin chip; T3 lo quita. |
| T1 ↔ zonas | hand_bones_*/foot_bones_* conservan id | Coherente con anatomy_zones.json (usa esos ids). |
| T1 ↔ T5 | cuerpo.py, test_cuerpo.py, anatomy.bin | T5 amplía la misma v2 (skeleton opcional, stride 18). Coherente con §4.4 + §4.6. |
| T5 ↔ T7 | rig.py / anatomy_rig.json | T5 modifica rig.py (que hoy escribe anatomy_rig.json); T7 borra anatomy_rig.json. Ruling abajo. |
| T6 → T7, T8, T10 | Skeleton.solve, DualQuat, BodyPose, skinVertex | Coherente. |
| T8 ↔ T9 | EquipmentScene.point (IK a agarres) | T8 consume EquipmentScene de T9, que va después. Ruling abajo. |
| T1 | propia | Las pruebas leen el v1 desde `git show feat/mejoras:…/anatomy.bin`; coherente mientras feat/mejoras no cambie. |
| T2 | propia | Coherente (pruebas y código). |
| T3 | propia | Coherente; la «bandera interna de depuración» para forzar el modo sin líneas la define el implementador. |
| T4 | propia | Coherente. |
| T5–T11 | propias | Coherentes; se revisan de nuevo al empezar la entrega 2. |

Ruling (pre-flight): en T5, rig.py pasa a ser módulo usado por cuerpo.py y deja de escribir anatomy_rig.json; T7 borra el json si nada lo lee — evita dos fuentes del esqueleto — coste si mal: rehacer la escritura del json (minutos).
Ruling (pre-flight): T8 define una interfaz mínima `EquipmentScene.point(name): Vec3` (o un equivalente simulado en sus pruebas) que T9 completa — el orden del plan es el del diseño — coste si mal: ajustar firmas en T9.

## Registro
Task 1: dispatched (BASE aacc621, implementer opus)
Task 1: PAUSADA por el usuario (2026-12-20). Implementador detenido a mitad; revisar git status y reanudar con el mismo agente (SendMessage) o redespachar.
Task 1: REANUDADA (2026-12-22) con el mismo implementador; BASE sigue siendo aacc621
Task 1: sesión anterior cortada con el bin ya regenerado y sin commit; REANUDADO el mismo implementador (2026-12-22) para comprobar, informe y commit. BASE aacc621
Task 1: DONE_WITH_CONCERNS (aacc621..bbaa6c5); paquete review-aacc621..bbaa6c5.diff; en revisión.
Ruling (T1): se aceptan los oblicuos rehechos, fuera del encargo — el objetivo 2 del diseño exige oblicuos sin manchas y el suavizado no bastaba — coste si mal: volver a la malla v1 de esas dos piezas.
Ruling (T1): se acepta el cuerpo base como interior menos piezas en vez de unión metida hacia dentro — lo exige la prueba del 98 % y cumple §4.2 (tapar huecos sin tapar músculos) — coste si mal: rehacer cuerpo_base.
Ruling (T1): la orden de pruebas es `python -I test_cuerpo.py -v` (con -I no se importa desde la carpeta actual) — coste si mal: ninguno.
Nota para T2: cada pieza BASE se dibuja solo si layer == capa visible.
Nota para T3: la línea del centro (abdomen y espalda) sale por salto de profundidad entre las piezas L y R del mismo grupo; el usuario pidió quitarla: el sombreador no debe pintar línea fina entre las dos mitades de un mismo músculo.
Minor (T1): cuello fino y tendones de la muñeca algo irregulares; las pruebas leen la v1 de la rama feat/mejoras (no borrarla); convertir --check, zonas.py y rig.py siguen pensados para la v1.
Task 1: revisión 1 (sonnet): Needs fixes. 1 crítico (la simplificación por celdas se come superficie de 36 músculos y las costillas; solo se medía en un sentido), 2 importantes (mínimo del 50 % no se cumple; prueba floja en oblicuos).
Ruling (T1): fidelidad medida en los dos sentidos con los límites del encargo (músculos 1,5/6 mm; huesos 2,5/6 mm) y área ≥ 85 %; oblicuos v1→v2 media ≤ 3 y p95 ≤ 6 (láminas solapadas que se funden); manos, pies, cráneo y mandíbula exentos v1→v2 — coste si mal: ajustar umbrales.
Ruling (T1): el presupuesto de 350 000 no se sube; se recorta antes en piezas rehechas y cuerpo base, con un simplificador mejor — coste si mal: rehacer el reparto.
Task 1: minor (deferred): colapsar_cortas puede salir con aristas cortas sin avisar; comprobar_v2 lanza KeyError si falta un campo; test_v2_ida_y_vuelta no detecta campos perdidos en la conversión; corte plano con tendones a la vista en muñecas y tobillos.
Task 1: fix round 1/5 despachada (FIX_BASE bbaa6c5)
Task 1: arreglos ronda 1 entregados (799b4b8), 13/13; en re-revisión.
Nota para T9: la capa 0 queda a 1 004 triángulos del límite; el material (≤ 6 000) no cabe. Resolver en la entrega 2 (p. ej. no dibujar músculos profundos tapados en los clips, o recortar manos/pies/base).
Task 1: minor (deferred): músculos finos de cuello y espalda alta manchados en la capa 1 (láminas cruzadas de la v1); costillas bajas transparentes en la capa 2.
Task 1: fix round 1/5 (3 addressed, 0 open; commits bbaa6c5..799b4b8)
Ruling (T1): manos, pies, cráneo y mandíbula exentos en los dos sentidos (son envolturas rehechas alrededor de huesos y tendones) — coste si mal: volver a medir v2→v1 en cráneo y mandíbula.
Task 1: minor (deferred): la mandíbula cumpliría v2→v1 y podría volver a medirse; asoma hueso claro bajo el borde inferior del abdomen.
Task 1: complete (commits aacc621..799b4b8, review clean)
Task 2: dispatched (BASE 799b4b8, implementer sonnet)
Task 2: DONE_WITH_CONCERNS (269aee3), 999 unitarias en verde.
Ruling (T2): tocar cuerpo base a la vista no elige nada (se dibuja con id 0 en el pase de elegir y tapa lo de detrás), como dice §4.2; corrige mi encargo, que decía saltarlo — también corrige el texto de la tarea 3 del plan («salta las piezas BASE») — coste si mal: una línea.
Ruling (T2): el chip «Esqueleto» de Anatomía se quita en T2, no en T3; el de Técnica se queda (otra función) — coste si mal: volver a ponerlo o quitar el otro.
Task 2: toque en el cuerpo base corregido (a875cb0), 1001 unitarias; en revisión (799b4b8..a875cb0)
Task 2: en revisión (799b4b8..a875cb0, revisor sonnet).
AUTORIZACIÓN DEL USUARIO (2026-12-22): «me voy a dormir, si acabas sigue con los siguientes bloques». Se anula la parada obligatoria tras la tarea 4: seguir con la entrega 2 y después con la biblioteca de ejercicios (bloque 2) y el resto del bloque 3 (Anatomía).
Ruling: la entrega 1 se cierra igualmente con su commit, capturas y APK propios (2.6-prueba) para que el usuario pueda revisar el aspecto aparte y revertir la entrega 2 sin perder la 1. Los diseños de los bloques siguientes se escriben sin aprobación previa, con cada decisión suya marcada como propuesta, en ramas propias encadenadas (como en las mejoras nocturnas) — coste si mal: rehacer o quitar un bloque.
Siguen vigentes: nada de push ni fusiones, nada de descargas, nada en el móvil real, nada de pago.
Task 2: minor (deferred): escena inicial del dibujador marca las tres bases como NORMAL; falta prueba de una pieza base con músculo.
Task 2: complete (commits 799b4b8..a875cb0, review clean)
Ruling (T3): OutlineIds guarda en R+G una clave de línea común a las dos mitades de un mismo músculo (no el índice de pieza), y no se pinta línea fina ni por profundidad entre esas mitades — el usuario pidió quitar la línea del centro — coste si mal: ajustar el sombreador. El pase de elegir pieza sigue aparte.
Task 3: dispatched (BASE a875cb0, implementer opus: dibujador OpenGL)
Perfil de prueba del emulador guardado en perfil-prueba/ (con instrucciones). Emulador encendido por esta sesión.
Task 3: DONE_WITH_CONCERNS (c1c2d26), 1010 JVM, 94 instrumentadas (1 saltada); en revisión (a875cb0..c1c2d26).
Nota: restaurar el perfil de prueba ANTES (RoutinesFlowTest falla en instalación limpia) y después de las instrumentadas.
Nota para T7: conservar en el sombreador de vértices la unión de mitades y el aplanado de normales cerca de la línea media (sin línea central).
Ruling (T3): el músculo elegido sigue en ámbar, como la leyenda de las fichas — coste si mal: un color.
Pendiente de decir al usuario: velocidad del pase de líneas (~45 muestras/píxel) sin medir en un móvil real.
Ruling: tarea 1b (nueva, antes de cerrar la entrega 1): rehacer como los oblicuos las láminas finas de la espalda en la capa 1 (manchas y agujeros negros, incumple §7.1) y las motas del antebrazo. Solo toca tools/anatomia y anatomy.bin; corre a la vez que la revisión de T3 (solo lectura, archivos distintos). BASE c1c2d26, implementador de T1 (opus) — coste si mal: revertir un commit.
Task 3: revisión (opus): Needs fixes. Important: el pase de líneas hace mucho más trabajo del necesario (~100 M lecturas/fotograma; §5 pide 30 fps). Ronda 1/5: recorte (scissor) a la caja del cuerpo + mitad de vecinos en los pliegues; y de los menores entran ya: clamp del pow, soldadura solo en grupos del tronco sin pecho, aplanado de normales solo en reposo, prueba de PieceShaping independiente. FIX_BASE c1c2d26.
Task 3: minor (deferred): ids limpiados con profundidad sin limpiar; franja de BASE entre dos grupos da línea fina; en horizontal el contorno casi se come los dedos (decírselo al usuario); rama real de FBO incompleto sin ejercitar.
Las rondas de T3 (Kotlin) y T1b (tools + bin) corren a la vez: cada una confirma solo sus rutas; el emulador es de T3.
Task 1b: DONE_WITH_CONCERNS (3f0e7c1), 16/16 Python; capa 0 342 865 (7 135 libres). En revisión.
Task 1b: revisión aprobada (c1c2d26..3f0e7c1). Seguimiento pedido al mismo implementador: fondo oscuro tras las costillas bajas y límites de hueso para la escápula.
Task 1b: minor (deferred): sin tope de v1→v2 máximo en láminas; visor.html copia a mano PieceShaping.kt (actualizar tras T3).
Task 3: ronda 1 entregada (1a320f7), 1022 JVM; en re-revisión. Vigilar en T4: un cuelgue de SurfaceFlinger del emulador durante las instrumentadas, no repetido.
Task 3: fix round 1/5 (6 addressed, 0 open; commits c1c2d26..1a320f7, sin contar 3f0e7c1)
Task 3: minor (deferred): BOX_PAD_MM (0,5 mm) menor que la soldadura (hasta 5,5 mm), inocuo mientras se vean los huesos.
Task 3: complete (commits a875cb0..1a320f7, review clean)
Siguiente: T4 en cuanto T1b entregue el retoque del fondo.
Entrega 1: revisión final (opus) lanzada sobre aacc621..1a320f7, a la vez que el retoque del fondo de T1b.
Entrega 1: revisión final (opus) sobre aacc621..1a320f7: lista tras arreglos. Tanda única: Kotlin (a4658, FIX_BASE 1a320f7): manchas del trapecio por transición de tonos demasiado dura, sink 0 del músculo elegido con zonas, prueba JVM de triángulos por capa, prueba instrumentada de «sin línea central». Python (ad312): commit v1 fijo aacc621, prueba que ata el bin a la herramienta, garabato de la cuenca del ojo, normales suaves en trapecio/dorsal/recto si hace falta.
Triaje de menores: resto a T5/T7/T9 o descartado según el informe (zonas/rig v1 → T5; BOX_PAD y visor → T7; margen de triángulos → T9).
Decir al usuario con el APK: fluidez sin medir en móvil real; contorno grueso en horizontal; músculo elegido en ámbar.
Arreglos finales, parte del modelo: hechos (19c5a9d), 21/21 Python. Parche blanco de la nuca en capa 1: se queda (hueso C2-C3 real por un hueco del modelo original). Falta la parte Kotlin; luego re-revisión única de 1a320f7..HEAD y T4.
Emulador (mío) colgado a las 05:43 (qemu congelado); parado y arrancado en frío. Registro en emulador-cuelgue.log: glReadPixels 0x506 ×8, glPixelStorei 0x501 ×19, glTexImage2D 0x502 ×46 (gfxstream), por investigar.
Arreglos finales, parte Kotlin: hechos (878643c), 1024 JVM, instrumentadas de anatomía 5/5 con el modelo final. Cuelgue: sin causa demostrada; la app no llama a glTexImage2D ni glPixelStorei, y el primer cuelgue fue en una prueba sin 3D. Arrancar el emulador en frío antes de cada pasada completa.
Nota para T7: en Qué hace, a flexión completa de muñeca, los extremos de los flexores se separan de la mano (deformación actual). El esqueleto nuevo debe resolverlo; comprobarlo.
T4 lanzada; re-revisión única de la tanda 1a320f7..878643c en paralelo.
Arreglos finales de la entrega 1: re-revisión aprobada (9/9). Minor (deferred): visor.html corta los tonos en duro (→ T7).
== ENTREGA 2 (autorizada por el usuario sin parada, 2026-12-22) ==
Task 5: dispatched (BASE = commit de cierre de T4; implementador opus nuevo). Trabaja en tools/anatomia con salida a scratch; no escribe assets/anatomy.bin hasta que exista el commit de T4 (versionCode 8).
Ruling (T5): los pesos no pueden mezclar segmentos izquierdos y derechos salvo cerca de la línea media, y los vértices de las dos mitades que se tocan en el centro llevan los mismos pesos (si no, se abriría la línea central al moverse) — coste si mal: ajustar los pesos.
