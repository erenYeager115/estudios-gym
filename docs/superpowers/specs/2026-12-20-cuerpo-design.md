# Diseño · Revisión 1, base común: cuerpo nuevo y esqueleto completo

Fecha: 2026-12-20. Estado: **borrador para aprobar** (preguntas del revisor respondidas por el usuario el 2026-12-20).
Rama prevista: `feat/cuerpo` (sale de `feat/mejoras`). Versión prevista: 2.6.

Lo marcado **(usuario)** lo decidió el usuario en la conversación del 2026-12-20; **(propuesta)** lo propone Claude y el usuario puede corregirlo. La petición original está en [`docs/revision-1-peticion.md`](../../revision-1-peticion.md).

---

## 1. Qué se quiere y por qué

La revisión 1 tiene dos bloques pendientes que se pisan:

- **Bloque 2, biblioteca de ejercicios:** cada ejercicio tendrá un **pequeño vídeo animado**. El usuario eligió que ese vídeo sea **el cuerpo 3D de Anatomía haciendo el ejercicio** y que se pueda girar **(usuario)**.
- **Bloque 3, Anatomía:** el cuerpo debe ser **más bonito y atractivo**, los **oblicuos se ven raros**, la **textura del esqueleto es fea y tiene fallos** y se **quita el botón de ocultar el esqueleto** **(usuario)**.

Para no hacer el trabajo dos veces, el usuario aceptó este orden **(usuario)**:
1. **Base común (este diseño):** cuerpo con el estilo nuevo + esqueleto completo capaz de hacer cualquier ejercicio.
2. **Biblioteca de ejercicios** (diseño aparte): buscador, ficha propia sin registrar pesos, descripción extensa, consejos y precauciones, nota personal y la animación de cada ejercicio sobre esta base.
3. **Resto del bloque 3** (diseño aparte): zoom localizado, origen e inserción más estructurados, meterse en las animaciones de los músculos para girarlas.

**Éxito de esta base:** el cuerpo se ve limpio, «tipo muñeco» pero con cada músculo en su sitio y con su forma; no hay huecos ni picos; y la app puede poner ese cuerpo en cualquier postura de gimnasio (de pie, tumbado en un banco, colgado de una barra, inclinado) y moverlo con recorridos completos sin que se rompa, con el material (barra, banco…) a la vista. Lo comprueban unas pocas animaciones de muestra (§7).

## 2. Objetivos, no objetivos y antiobjetivos

**Objetivos**
1. **Estilo «cálido con grupos» (usuario, elegido sobre una prueba en el navegador):** músculos de un solo color coral cálido, sombreado de pocos tonos y una línea oscura **gruesa** que rodea cada **grupo muscular**, una línea **fina** entre los músculos de un mismo grupo y una línea **media** entre músculo y hueso. Sin línea en el centro del cuerpo (los dos lados de un grupo son el mismo grupo). Detalle en §4.1.
2. **Sin huecos:** un cuerpo base liso debajo de los músculos tapa los agujeros (oblicuos, costado, glúteos).
3. **Sin picos:** cráneo, manos y pies suavizados y simplificados; esqueleto liso, de un tono claro, sin la textura actual.
4. **Esqueleto completo:** los dos lados independientes, columna en tramos, cuello, giro del antebrazo, el cuerpo entero colocable en cualquier orientación y posición. Recorridos de libro sin romper la malla.
5. **Herramientas para animar ejercicios:** posturas, fotogramas clave, manos y pies fijados a un punto (cinemática inversa) y material de gimnasio modelado.
6. **Quitar el interruptor «Esqueleto»** de la pantalla de Anatomía; el esqueleto siempre se ve **(usuario)**.
7. **Las animaciones de «Qué hace»** pasan al esqueleto nuevo y recuperan su **recorrido completo** (hoy cinco movimientos se quedan por debajo del 60 %).

**No objetivos (van en otros diseños)**
- La biblioteca de ejercicios y las animaciones de los 148 ejercicios (bloque 2). Aquí solo entran **cuatro animaciones de muestra** para probar la base.
- Zoom localizado, rediseño de origen e inserción, girar dentro de «Qué hace» (resto del bloque 3).
- Modelo femenino, piel, cara, dedos articulados uno a uno.
- Cambios de color de la interfaz fuera del cuerpo 3D (ronda estética final).

**Antiobjetivos (fallaría aunque «funcione»)**
- Perder **fidelidad anatómica**: músculos que cambian de forma o de sitio al estilizar, o que desaparecen.
- Que un músculo deje de poderse **tocar** o abrir (desde el 3D o la lista).
- Que el 3D vaya **a tirones** o que el móvil se caliente más que hoy.
- Que una postura o un movimiento **deforme el cuerpo de forma absurda** (brazos «de caramelo» retorcidos, rodillas que se aplastan, huesos que se doblan).
- Engordar mucho la app (presupuesto en §5).
- Necesitar red, servidores o descargas en el móvil.

## 3. Restricciones

Las del proyecto (`CLAUDE.md`): español, kg, coma decimal; gratis, sin red nueva ni servicios; solo emulador para pruebas con dispositivo (`ANDROID_SERIAL=emulator-5554`); sin `git push` ni fusiones sin preguntar; descargas solo con permiso.

Específicas:
- **Sin descargas.** El archivo de BodyParts3D original (`isa_BP3D_4.0_obj_99.zip`) ya no está en el ordenador. Todo se genera **a partir del `anatomy.bin` actual** (ya simplificado). Si para el cráneo, las manos o los pies hiciera falta el original, se pide permiso al usuario (136 MB, `dbarchive.biosciencedbc.jp`) antes de bajarlo.
- **Licencia BodyParts3D (CC BY 4.0):** la atribución se mantiene y la nota «Modificado…» se amplía para decir que las mallas se han suavizado y que se ha añadido un cuerpo base generado.
- **Sin bibliotecas nuevas en la app:** sigue el dibujador propio de OpenGL ES 3.0. Las herramientas de desarrollo siguen en Python con `numpy` (ya en `requirements.txt`), sin paquetes nuevos que descargar.
- **Room no cambia** (sigue en 5); la copia de seguridad tampoco.

## 4. Diseño

### 4.1 Estilo del cuerpo

Referencia aprobada: estilo 5 de la prueba `prueba-estilos-cuerpo.html` (desechable, no versionada; el código de los sombreadores está en §4.1.3 como descripción).

**4.1.1 Color y luz (usuario, valores finos propuesta)**
- Músculos de la capa superficial: coral cálido (~`#E2786A`); capas de debajo: el mismo tono algo más apagado (~`#C99088`). Huesos: marfil claro liso (~`#F4EFE4`). Cuerpo base: tono de músculo oscurecido (solo se ve por los huecos).
- Sombreado de **tres tonos** (luz, media, sombra) con una luz fija a la vista, más un **borde iluminado** suave. Sin brillo especular (en la prueba salía como manchas).
- Las caras traseras se pintan igual que las delanteras (en la prueba las manchas oscuras de los oblicuos eran caras traseras).
- Los colores exactos se afinan en la ronda estética final.

**4.1.2 Grupos para la línea gruesa (usuario)**

| Grupo | Piezas (ids de `anatomy.bin`) |
|---|---|
| Pecho | `chest_*`, `pectoralis_minor`, `subclavius` |
| Hombro | `delt_*`, `rotator_cuff` |
| Cuello | `sternocleidomastoid`, `scalenus_*` |
| Retractores escapulares | `traps_*` (las tres partes), `rhomboids`, `levator_scapulae` |
| Dorsal | `lats`, `teres_major` |
| Erectores | `erectors`, `splenius_*`, `semispinalis_*`, `serratus_posterior_*` |
| Flexores del codo | `biceps_brachii`, `brachialis`, `coracobrachialis` |
| Extensores del codo | `triceps_brachii` |
| Antebrazo | `forearm_*` |
| Abdomen | `rectus_abdominis`, `obliques`, `serratus` (anterior) |
| Glúteos | `glute_*`, `piriformis`, `gemelli`, `obturator_*`, `quadratus_femoris`, `tensor_fasciae_latae` |
| Cuádriceps | `quadriceps`, `sartorius`, `iliacus`, `psoas_major` |
| Isquios | `hamstring_muscles` |
| Aductores | `adductors`, `pectineus` |
| Espinilla | `tibialis_anterior`, `extensor_*` de la pierna, `fibularis_*` |
| Gemelos | `gastrocnemius`, `soleus`, `plantaris`, `popliteus`, `flexor_*` de la pierna, `tibialis_posterior` |

- El trapecio superior va con los retractores para no partir el trapecio **(propuesta, avisado al usuario)**.
- Una pieza que no encaje en ninguna fila es un error de la herramienta (no se publica un grupo «otros»).
- El grupo de cada pieza se guarda en `anatomy.bin` (§4.4), no se deduce en la app.

**4.1.3 Líneas (usuario: «que la línea se vea mejor, falla en algunos planos»)**
- Se dibujan **en pantalla**, no con geometría: una pasada guarda por píxel el color, el identificador de pieza, el grupo y la profundidad; una segunda pasada pinta las líneas:
  - **gruesa** (≈ 2 dp): contorno del cuerpo contra el fondo y frontera entre dos píxeles de músculo de **grupos distintos**;
  - **media** (≈ 1,2 dp, más clara): músculo contra hueso;
  - **fina** (≈ 0,6 dp, suave): entre piezas distintas del mismo grupo y en pliegues (salto de profundidad).
- Grosor en **dp** (igual en todos los móviles y al acercar), con borde suavizado (sin dientes de sierra). Todas las capas cuentan para el grupo: así la línea no desaparece al girar cuando entre dos grupos asoma un músculo profundo (era el fallo de la prueba).
- **Seleccionar un músculo (propuesta):** el seleccionado se pinta en un tono más intenso y con su propio contorno grueso; el resto no se atenúa (el diseño de la fase 3 decía atenuar y no se hizo; se decide en la revisión del bloque 3).
- Material de gimnasio: gris neutro con el mismo sombreado y su contorno grueso; no se puede tocar.

### 4.2 Geometría nueva (herramienta, fuera de la app)

Nueva herramienta `tools/anatomia/cuerpo.py` que lee el `anatomy.bin` v1 actual y escribe el **v2** (§4.4).

1. **Suavizado** de todas las piezas (Taubin: no encoge) con los bordes abiertos fijos, más fuerte en huesos. Las piezas no se mueven de sitio: la distancia media de cada vértice a su posición original queda por debajo de un umbral que la herramienta comprueba (p. ej. 1,5 mm en músculos).
2. **Cuerpo base**: unión de todas las piezas convertida en volumen (vóxeles de ~3–4 mm; ~2 mm en manos y pies), cerrada, convertida en malla, suavizada y **metida hacia dentro** 1,5–3 mm para quedar bajo los músculos. Se generan **tres** cuerpos base, uno por capa visible (todo; sin la capa superficial; solo la profunda), para que al cambiar de capa no tape lo que se quiere ver. No se puede tocar (un toque en él no elige nada).
3. **Manos y pies**: los huesecillos de dedos y pies (los «picos») se sustituyen por la parte del cuerpo base de esa zona, pintada de hueso **(propuesta)**. Se intenta que se distingan los dedos; **si no salen bien con el modelo actual, se acepta una mano tipo manopla con el pulgar separado y un pie liso de una pieza (usuario)**, sin descargar el original. Es lo **primero** que se prueba en la entrega 1. Criterio mínimo: sin aristas finas ni picos.
4. **Cráneo**: suavizado fuerte y agujeros pequeños cerrados; se conservan órbitas y mandíbula.
5. **Esqueleto completo y pesos** (§4.3): la herramienta calcula articulaciones y pesos de cada vértice.

La herramienta imprime un informe (triángulos por tipo, desplazamiento medio y máximo del suavizado, huecos cerrados) y se niega a escribir si se pasa del presupuesto (§5).

### 4.3 Esqueleto y movimiento (enfoque elegido por el usuario: A)

**Aproximaciones consideradas**

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Esqueleto completo con piel (elegida, usuario)** | ~25 articulaciones; cada vértice sigue a los huesos cercanos con pesos; mezcla con cuaterniones duales en la tarjeta gráfica | Recorridos completos, cualquier postura, fluido, sirve también para «Qué hace» | Hay que calcular pesos y reescribir la parte de animación |
| B. Ampliar el sistema actual | Deformar cada músculo entre su origen y su inserción, ahora con dos lados | Menos trabajo inmediato | Ya se rompe a partir de ~75°; los huesos no siguen a los músculos de varias articulaciones |
| C. Animaciones grabadas | Posiciones de todos los vértices por fotograma | Sin cálculo en el móvil | Cientos de MB para 148 ejercicios |

**4.3.1 Articulaciones (propuesta; nombres en inglés en el código)**

| Articulación | Grados de libertad |
|---|---|
| `root` (pelvis) | posición y orientación libres en el mundo |
| `lumbar`, `thoracic` | flexión, flexión lateral, giro |
| `neck` (cabeza y cuello) | flexión, flexión lateral, giro |
| `scapula_L/R` | elevación, retracción, rotación hacia arriba (la clavícula va en el mismo segmento y gira con él alrededor de la articulación esternoclavicular, como hoy) |
| `shoulder_L/R` | flexión, abducción, rotación |
| `elbow_L/R` | flexión |
| `forearm_L/R` | pronación/supinación |
| `wrist_L/R` | flexión, desviación |
| `hip_L/R` | flexión, abducción, rotación |
| `knee_L/R` | flexión |
| `ankle_L/R` | flexión, inversión |
| `toes_L/R` | flexión (todos los dedos juntos) |

- Los centros y ejes salen de los huesos como hoy (`tools/anatomia/rig.py`, ampliado a ambos lados, columna en dos tramos y cuello). Se mantienen las convenciones de signo actuales para el lado derecho; el izquierdo es su espejo, de modo que el mismo ángulo hace el mismo movimiento anatómico en los dos lados.
- **Límites de cada eje** (de libro de goniometría) en una tabla: una postura fuera de límites es un error en las pruebas, no se recorta en silencio.

**4.3.2 Pesos**
- **Huesos:** peso 1 a su propio segmento (un hueso nunca se dobla).
- **Músculos y cuerpo base:** hasta 4 segmentos por vértice. Se calculan en la herramienta: cercanía a cada segmento (cápsulas a lo largo del hueso) con transición suave cerca de cada articulación, y suavizado de los pesos sobre la malla. Un músculo que cruza dos articulaciones (bíceps, isquios, gemelo) se reparte de forma natural.
- **Mezcla en la tarjeta gráfica** con cuaterniones duales (evita el «brazo de caramelo» al girar el antebrazo). El dibujo para elegir pieza al tocar usa la misma transformación.
- Criterio automático (como hoy): en todos los movimientos de prueba y en las cuatro animaciones de muestra, ninguna arista se estira o encoge fuera de 0,2–3 veces su longitud en reposo, en ninguno de los fotogramas comprobados. **Excepción documentada:** en las aristas con algún vértice a menos de 40 mm del centro del hombro o de la cadera (axila e ingle) el margen es 0,1–5; cada excepción la lista una prueba, no se ignora en silencio.
- **Lados:** el modelo ya tiene una pieza por lado para cada músculo y hueso (`_L`, `_R`) y solo unas pocas de centro (`_C`, p. ej. columna y esternón). Las de centro se pesan a la columna; las de cada lado, a su lado.

**4.3.3 Posturas, animaciones y cinemática inversa (base para la biblioteca)**
- **Postura:** posición y orientación de `root` + ángulos de articulación (los que falten valen 0).
- **Animación:** lista de fotogramas clave (tiempo, postura parcial, suavizado entre ellos), en bucle o ida y vuelta. Formato JSON en `assets/` (`exercise_clips.json`), validado por pruebas.
- **Fijar manos y pies:** cada fotograma puede decir «la mano derecha está en este punto» (en el mundo o en un punto del material, p. ej. la barra) y la app coloca hombro-codo-muñeca (o cadera-rodilla-tobillo) con cinemática inversa de dos huesos y una dirección de codo/rodilla. Así, en una flexión las manos no resbalan y en un press de banca las dos manos siguen la barra.
- **Suelo:** plano en z = 0; la herramienta de pruebas avisa si un pie atraviesa el suelo.
- **Encuadre:** la cámara se coloca para que quepa todo el recorrido de la animación (cuerpo + material), no solo el primer fotograma.
- Las animaciones de «Qué hace» se traducen a este formato (mismo catálogo de movimientos, ahora con recorrido de libro). Desaparece la deformación por músculo actual (`Deform.kt`, `MuscleRig`) y la lista de movimientos recortados.

**4.3.4 Material de gimnasio (propuesta)**
Generado en código a partir de piezas simples (cilindros, cajas, discos), con medidas reales: barra olímpica (2,2 m, discos), barra EZ, mancuerna, kettlebell, banco plano e inclinable, soporte/rack con barra a la altura que se pida, barra de dominadas, paralelas, polea con cable y agarre (el cable une la polea y la mano), máquina genérica (asiento, respaldo y palanca o almohadilla) y suelo. Cada pieza tiene **puntos de agarre** con nombre (p. ej. `bar.grip_L`) para fijar manos y pies, y puede ir **pegada a una mano** (la mancuerna sigue a la mano) o fija en el mundo.

### 4.4 Formato `anatomy.bin` versión 2

Igual que la v1 (cabecera JSON + zonas de vértices e índices) con estos cambios:
- `"version": 2`.
- Cada pieza añade `"group"` (fila de la tabla de §4.1.2; huesos y cuerpo base tienen su propio valor) y `"kind"` admite `"base"` (cuerpo base, con `"layer"` = capa a la que acompaña).
- La cabecera añade `"skeleton"`: articulaciones (id, padre, centro, ejes, límites) y segmentos.
- Vértice con **4 índices de segmento (u8) y 4 pesos (u8, suman 255)** además de posición y normal. La cabecera manda `vertexStride`.
- La app lee **solo** la v2 (el archivo va dentro de la app; no hay v1 que conservar). `anatomy_rig.json` desaparece o queda solo para las zonas de origen e inserción **(a decidir por el constructor)**.

### 4.5 Pantallas que cambian en este bloque

- **Anatomía:** sin el interruptor «Esqueleto»; el resto igual (Frente/Espalda, Capas, Lista, tocar un músculo). Nota de atribución ampliada.
- **Ficha del músculo › Qué hace:** las mismas tarjetas, ahora con el esqueleto nuevo y recorrido completo.
- **Pantalla de prueba de animaciones (propuesta):** lista de las animaciones de muestra con el cuerpo, el material, pausa, cámara libre y un deslizador de tiempo. Está también en la versión de release, en **Ajustes › Animaciones de prueba**, para que el usuario la vea en su móvil; el bloque 2 la usará para crear y revisar las 148 animaciones y la quitará de Ajustes cuando exista la biblioteca.

## 4.6 Entregas (usuario)

El trabajo va en **dos entregas en la misma rama**, con **parada para que el usuario apruebe** entre ellas:

1. **Entrega 1, aspecto:** formato v2 con grupos (aún sin pesos), suavizado, cuerpo base por capa, manos, pies y cráneo, estilo y líneas (§4.1), quitar «Esqueleto», atribución ampliada. Las animaciones de «Qué hace» siguen con el sistema actual (adaptado a las mallas suavizadas). Se entregan capturas del emulador (frente, espalda, lado, las tres capas, una ficha) y un APK de release para que el usuario lo pruebe en su móvil. **Se para aquí** hasta que el usuario dé el visto bueno o pida cambios.
2. **Entrega 2, movimiento:** esqueleto completo, pesos y cuaterniones duales, «Qué hace» con recorrido de libro, posturas, animaciones y cinemática inversa, material de gimnasio, pantalla de prueba y las cuatro animaciones de muestra. Versión 2.6.

## 5. Presupuesto y rendimiento

- **Comprobación en el móvil real:** solo la hace el usuario, instalando él el APK (o con su permiso expreso en el momento). El plan no toca el móvil.

- **Triángulos a la vez:** ≤ 350 000 (como hoy), contando cuerpo base y material. Si el cuerpo base no cabe, se simplifican más los músculos profundos antes que los superficiales.
- **`anatomy.bin`:** ≤ 12 MB (hoy 3,8 MB). **APK de release:** crece menos de **3 MB** sobre la 2.5 (79 300 859 B).
- **Fluidez:** el dibujo en dos pasadas (color e identificadores, luego líneas) no debe bajar de 30 fotogramas por segundo en un móvil de gama media; el emulador solo comprueba que el primer cuadro sale en < 3 s y que no se cuelga. Si en el móvil del usuario va justo, el constructor puede bajar la resolución de la primera pasada antes que quitar las líneas.
- **Memoria:** se mantiene el arreglo de la fuga de las vistas 3D (`CleanupContextFactory`) y el máximo de dos vistas 3D vivas en «Qué hace».

## 6. Lo que queda igual

Elegir músculo tocando (y que izquierda y derecha abran la misma ficha), la lista de músculos, capas, fichas, textos de `anatomy_es.json`, origen e inserción (se recalculan sobre las mallas suavizadas si hace falta, con los mismos nombres de zona), «Trabaja con», «Ejercicios», el mapa plano de Progreso, Técnica y todo Entreno.

## 7. Criterios de éxito

1. Capturas del emulador de frente, espalda y lado, en las tres capas: sin huecos ni manchas en oblicuos, costado ni glúteos; sin picos en cráneo, manos y pies; líneas gruesas continuas entre los 16 grupos y sin línea en el centro.
2. Tocar cada uno de los 27 músculos desde el 3D (o la lista) abre **su** ficha (la prueba actual sigue pasando).
3. Las animaciones de «Qué hace» llegan al **recorrido de libro** (desaparece la lista de movimientos recortados) y pasan el criterio de aristas de §4.3.2.
4. **Cuatro animaciones de muestra** que cubren posturas distintas, con su material, fluidas y sin deformaciones absurdas: **sentadilla con barra** (de pie, barra a la espalda, manos fijadas a la barra), **press de banca** (tumbado, manos fijadas a la barra), **dominada** (colgado, manos fijadas a la barra fija) y **remo con mancuerna a una mano** (inclinado, apoyado en el banco, lados distintos). El usuario las ve en la pantalla de prueba.
5. Presupuestos de §5 cumplidos (la herramienta y una prueba lo comprueban).
6. Todas las pruebas unitarias e instrumentadas en verde; sin red.

## 8. Foco de revisión

1. Las convenciones de signo de las articulaciones del lado izquierdo (espejo): un mismo ángulo debe dar el mismo movimiento anatómico en los dos lados.
2. Cuaterniones duales con pesos que no suman 1 por el redondeo a u8; antípodas al mezclar (signo del cuaternión).
3. La pasada de elegir pieza al tocar usa exactamente la misma deformación que el dibujo.
4. Girar la pantalla, pasar a segundo plano y volver con el 3D abierto (como en la fase 3).
5. El cuerpo base de cada capa no tapa los músculos que esa capa quiere enseñar.

## 9. Lo que se deja al constructor

Resolución de vóxeles, método de convertir el volumen en malla, intensidad del suavizado, cómo se calculan y suavizan los pesos, formato exacto de los datos nuevos dentro de la v2, cómo se guardan los identificadores en la primera pasada, curva de suavizado entre fotogramas clave, medidas exactas del material, y los ángulos de las cuatro animaciones de muestra.

## 10. Decisiones de Claude, a revisar por el usuario

- Generarlo todo desde el `anatomy.bin` actual, sin volver a descargar BodyParts3D (para manos y pies el usuario ya aceptó la manopla si hace falta; si fuera el cráneo el que no queda bien, habría que pedir permiso para descargar 136 MB).
- Tres cuerpos base, uno por capa.
- Manos y pies hechos con el cuerpo base pintado de hueso, en vez de los huesecillos.
- Trapecio superior en el grupo de retractores escapulares.
- El seleccionado se resalta sin atenuar el resto.
- 25 articulaciones con la lista de §4.3.1 (sin dedos de la mano articulados).
- Material de gimnasio generado en código y gris neutro.
- Una pantalla de prueba de animaciones solo en depuración.
- Cuatro animaciones de muestra (sentadilla, press de banca, dominada, remo a una mano).
- Versión 2.6 y rama `feat/cuerpo` desde `feat/mejoras`.
