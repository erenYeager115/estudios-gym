# Entrega 3 · Anatomía en 3D

Fecha: 2026-12-11 · Estado: **borrador para aprobar** · Parte de: [entreno-design](2026-12-11-entreno-design.md) (fase 3) y [progreso-design](2026-12-11-progreso-design.md)

## 1. Para qué

El usuario quiere una app de gimnasio completa. Pidió una sección de información con un cuerpo humano **sin piel, solo músculos**, que se pueda **girar** (frente y espalda), con **todos los músculos tocables** y sus **inserciones**. Al tocar uno se abre su ficha: el músculo **solo**, una **animación** de qué hace (p. ej. las dos funciones del dorsal), los músculos con los que **interactúa** y los **ejercicios recomendados**.

La app se publicará en Google Play, es **gratuita y sin costes de funcionamiento**: todo ocurre en el móvil, sin servidor.

**Éxito:** alguien que acaba de hacer un press de banca toca el pecho, ve de dónde a dónde va el pectoral, entiende qué mueve y qué músculos le ayudan, y salta a sus ejercicios.

## 2. Alcance

**Entra**
- Pestaña Anatomía con el cuerpo en 3D: girar con el dedo, ampliar, volver a la vista inicial, botones Frente / Espalda.
- Capas para ver los músculos profundos: Superficial, Intermedia y Profunda, más un interruptor para mostrar u ocultar el esqueleto.
- Tocar un músculo lo resalta y muestra su nombre con un botón «Ver ficha». También hay una **lista** de los 27 músculos, con buscador: es la vía accesible y la que sirve si un músculo queda tapado.
- Ficha de cada uno de los 27 músculos de la app (los de `Muscle`), con cuatro pestañas: **Músculo**, **Qué hace**, **Trabaja con** y **Ejercicios**.
- Origen e inserción marcados sobre los huesos, con nombre.
- Animaciones de 1 a 3 funciones por músculo, con pausa y repetición.
- Desde la pantalla de un ejercicio, un enlace «Ver músculo» a la ficha.

**No entra:** modelo femenino, mapa de colores en 3D (el mapa plano de la entrega 2 se queda), músculos de la cara, la cabeza y el detalle de manos y pies, nervios, venas y órganos, modo estudio o test, fotos o vídeos de ejercicios, realidad aumentada, voz.

**Antiobjetivos (fallaría aunque «funcione»):** que el 3D vaya a tirones; que la app engorde decenas de MB; que un músculo quede imposible de abrir; que las animaciones deformen los músculos de forma absurda; que el texto parezca consejo médico.

## 3. Restricciones

- Interfaz en español; identificadores en inglés; comentarios en español. Solo kg.
- Sin servidor, sin servicios de pago, sin análisis, sin red nueva. Nada sale del móvil.
- Sin tablas nuevas en Room ni migración.
- Tamaño: el modelo en la app **no pasa de 12 MB**, y el APK de release crece **menos de 15 MB**.
- Las pruebas con dispositivo van **solo en el emulador** (`ANDROID_SERIAL=emulator-5554`); hay un móvil real conectado y no se toca.
- Licencia: el modelo es **BodyParts3D**, © The Database Center for Life Science, licenciado bajo **CC BY 4.0** (uso comercial permitido, sin obligación de compartir igual). La atribución exacta «BodyParts3D, © The Database Center for Life Science licensed under CC Attribution 4.0 International» va en «Fuentes y licencias» de Ajustes y en la pantalla de Anatomía, seguida de la nota de cambios que exige la licencia: «Modificado: mallas simplificadas y dos músculos añadidos por el autor de la app». El archivo original y sus derivados sin procesar **no se versionan**.
- Es contenido **educativo**: cada ficha lo dice y no da consejos médicos ni de lesiones.

## 4. Aproximaciones consideradas

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. 3D real con dibujo propio (elegida)** | Mallas simplificadas en la app y un dibujador propio con OpenGL ES 3.0 | Giro libre, ampliar, ver cada músculo solo, animar; sin librerías; app más ligera | Hay que escribir el dibujador (unas cientos de líneas) y se verá con luz sencilla |
| B. Imágenes ya dibujadas | Fotogramas desde 24 ángulos | Muy predecible y sin GPU | Gira a saltos, no se amplía bien, no se anima ni se aísla un músculo |
| C. 3D con una librería (Filament) | Motor de terceros | Mejor luz y menos código | Una dependencia nueva que añade peso al APK y que mantener |

**Decisión de animación (propuesta, el usuario la puede cambiar):** el esqueleto se mueve en 3D y el músculo se **acorta o alarga entre sus dos extremos**; los demás músculos siguen a su hueso. Enseña exactamente qué hace el músculo, pero es **esquemático**, no una película de anatomía. La alternativa, dibujos planos, es más barata y menos clara.

## 5. Lo que ya se comprobó (prueba desechable, 2026-12-11)

Con el archivo oficial `isa_BP3D_4.0_obj_99.zip` se dibujaron los músculos y huesos sin tocar nada del producto:
- Los músculos se ven con buena forma, de frente y de espalda. Hay agujeros pequeños en algunos glúteos.
- Hay mallas **separadas** para: deltoides (tres porciones), pectoral mayor (clavicular, esternocostal, abdominal), trapecio (descendente, transversa, ascendente), tríceps (tres cabezas), bíceps (dos), gemelo (dos), cuádriceps (recto femoral y tres vastos), isquiotibiales (bíceps femoral, semitendinoso, semimembranoso), aductores, glúteos, manguito rotador, romboides, serrato, erectores (iliocostal, longísimo y espinoso), antebrazo, sóleo.
- **Faltan** el **dorsal ancho** y el **recto abdominal**; tampoco está el oblicuo interno. Son músculos de la lista de la app y el dorsal era el ejemplo del propio usuario.
- El modelo es **de un hombre**.
- Sin simplificar, los músculos son ~970 000 triángulos y los huesos ~475 000: hay que reducirlos.

**Cobertura de los 27 músculos de la app** (nombres de BodyParts3D, cada uno con versión derecha e izquierda). Los 25 primeros tienen malla propia; los dos últimos no:

| Músculo de la app | Mallas de BodyParts3D |
|---|---|
| `CHEST_UPPER` | pectoral mayor, porción clavicular |
| `CHEST_MID` | pectoral mayor, porciones esternocostal y abdominal |
| `SERRATUS` | serrato anterior |
| `TERES_MAJOR` | redondo mayor |
| `TRAPS_UPPER` | trapecio, porción descendente |
| `TRAPS_MID` | trapecio, porciones transversa y ascendente |
| `RHOMBOIDS` | romboides mayor y menor |
| `ERECTORS` | iliocostal (cervical, torácico, lumbar), longísimo (capitis, cervical, torácico) y espinoso torácico |
| `DELT_FRONT` / `DELT_SIDE` / `DELT_REAR` | deltoides, porciones clavicular / acromial / espinal |
| `ROTATOR_CUFF` | supraespinoso, infraespinoso, subescapular, redondo menor |
| `BICEPS_BRACHII` | bíceps, cabezas corta y larga |
| `BRACHIALIS` | braquial |
| `TRICEPS_BRACHII` | tríceps, cabezas larga, medial y lateral |
| `FOREARM_FLEXORS` | flexores del carpo y los dedos, palmar largo, pronador |
| `FOREARM_EXTENSORS` | extensores del carpo y los dedos, supinador, braquiorradial, ancóneo |
| `OBLIQUES` | oblicuo externo (la malla incluye la pared abdominal) |
| `GLUTE_MAX` / `GLUTE_MED` | glúteo mayor / glúteo medio (y mínimo) |
| `QUADRICEPS` | recto femoral y vastos lateral, medial e intermedio |
| `ADDUCTORS` | aductor mayor, largo, corto y mínimo, grácil |
| `HAMSTRING_MUSCLES` | bíceps femoral (cabezas larga y corta), semitendinoso, semimembranoso |
| `GASTROCNEMIUS` / `SOLEUS` | gemelo, cabezas medial y lateral / sóleo |
| **`LATS`** | **sin malla: la genera el script** |
| **`RECTUS_ABDOMINIS`** | **sin malla: la genera el script** |

Quedan además otros músculos del modelo que no son de la lista (tibial anterior, sartorio, psoas, ilíaco, peroneos, tensor de la fascia lata, elevador de la escápula, cuello…).

## 6. Diseño

### 6.1 Datos
`tools/anatomia/convertir.py` (Python, solo con lo necesario) lee el archivo oficial **sin extraerlo** y genera **un solo archivo binario** en `assets/` con: piezas (nombre, músculo de la app al que pertenece, lado, capa), vértices cuantizados, normales y triángulos. Una **tabla de correspondencias** (en el propio script) une cada `Muscle` con los nombres de BodyParts3D: p. ej. `DELT_FRONT` = porción clavicular del deltoides, `QUADRICEPS` = recto femoral + vastos, `ERECTORS` = iliocostal + longísimo + espinoso.
- Se simplifica la malla hasta el presupuesto de tamaño (método a elección del constructor) manteniendo la silueta.
- Cada pieza lleva su **capa** (superficial / intermedia / profunda), asignada a mano en la tabla.
- **Herramientas del script:** Python con **numpy** (solo para desarrollar, no va en la app), en un entorno virtual; el script entra en el repositorio con un `requirements.txt`. El archivo oficial se descarga de https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/isa_BP3D_4.0_obj_99.zip junto con `isa_element_parts.txt`, y la ruta se pasa por línea de comandos como en las otras herramientas.
- **Dorsal ancho y recto abdominal:** los **genera el script** como mallas de forma sencilla, hechas uniendo una curva de origen y otra de inserción sobre el esqueleto y apoyadas encima de los músculos que quedan debajo (no se usa la piel). Basta con que se vean verosímiles al girar el cuerpo; la ficha lo indica con «forma aproximada». Si el resultado no convence, se publica igualmente con esa etiqueta y el usuario decide al verlo en el emulador. El dorsal **sí** necesita sus dos animaciones. No se toman de Z-Anatomy porque su licencia (CC BY-SA) obligaría a compartir igual todo el modelo.
- **El resto de músculos del modelo** (los que no son de la lista de 27) se dibujan también, en un tono más apagado, y al tocarlos muestran **solo su nombre** en español, sin ficha. Esto exige una tabla pequeña de nombres y capas. Las mallas del antebrazo y los vastos se agrupan en sus músculos de la app.
- **Origen e inserción:** se calculan donde el músculo toca cada hueso y se afinan a mano en una tabla revisable (`origenes.json`), con el nombre de la zona ósea en español.
- **Esqueleto articulado:** el script da el **centro y el eje** de cada articulación que se anima (hombro, codo, muñeca, cadera, rodilla, tobillo, escápula, columna), calculados sobre los huesos.

### 6.2 Dibujo
Un componente `AnatomyView` con OpenGL ES 3.0 dentro de Compose. Una sola luz con relleno suave, color por músculo, resalte del seleccionado y atenuado del resto. Las piezas se eligen **tocando**: se dibuja una vez por identificador y se lee el píxel. Gestos: arrastre para girar, pellizco para ampliar, doble toque para volver. Si el móvil no admite OpenGL ES 3.0 o el contexto falla, aparece un aviso y **la lista de músculos y las fichas (sin 3D) siguen funcionando**. El contexto se recupera al volver de segundo plano o girar la pantalla.

### 6.3 Pantallas
- **Anatomía:** el cuerpo ocupa la pantalla, con Frente/Espalda, Capas, Esqueleto sí/no y «Lista». Al tocar un músculo se muestra su nombre y «Ver ficha».
- **Ficha del músculo** (ruta `anatomy/{muscle}`), cuatro pestañas:
  1. **Músculo:** solo, sobre los huesos de contexto, girable; origen en un color e inserción en otro, con su nombre; el aviso «forma aproximada» cuando toque.
  2. **Qué hace:** una tarjeta por función (1 a 3) con el esqueleto animado en bucle, pausa y una frase.
  3. **Trabaja con:** sinergistas y antagonistas como chips que abren su ficha, y se ven resaltados en el cuerpo.
  4. **Ejercicios:** los del catálogo que lo trabajan (principal o secundario), primero los principales; al tocar uno se abre.
- **Contenido** (`assets/anatomy_es.json`): origen, inserción, funciones, sinergistas y antagonistas de los 27 músculos, escrito por el constructor desde anatomía estándar y **marcado para revisión del usuario** antes de publicar.

### 6.4 Animación
- Cada función es una lista de rotaciones de articulaciones (articulación, eje, ángulo inicial y final, duración). Hay un catálogo de unos 25 movimientos que se comparte entre músculos (flexión de codo, abducción del hombro, extensión de cadera, etc.).
- Los huesos giran como piezas rígidas. Los músculos de cada segmento los siguen y el músculo protagonista se **deforma por pesos** a lo largo del eje origen→inserción, de modo que se acorta o alarga de verdad. El músculo se resalta; los demás se atenúan.
- Para columna y escápula (abdominales, erectores, romboides) se mueven bloques rígidos (caja torácica, pelvis, escápula).
- **Límite aceptado:** es una animación esquemática; el constructor comprueba que ningún vértice se desplaza una distancia absurda.

### 6.5 Integración
- La pestaña Anatomía deja de ser «Próximamente».
- La pantalla de un ejercicio añade «Ver músculo» hacia la ficha del principal.
- El mapa del cuerpo plano de Progreso se queda como está.
- Versión 2.2.

## 7. Orden de construcción
1. **Datos y dibujador:** script, archivo binario y `AnatomyView` con giro, ampliación, capas y elección por toque, más la lista. Es utilizable por sí solo.
2. **Fichas:** pestañas Músculo, Trabaja con y Ejercicios, y origen/inserción sobre el hueso.
3. **Animaciones:** esqueleto articulado, deformación y pestaña «Qué hace». Es lo más laborioso; las fases 1 y 2 valen sin ella.

Las tres se construyen **en la misma rama**, cada una funcionando y probada antes de pasar a la siguiente. Mientras falte la tercera, la pestaña «Qué hace» muestra «Próximamente». Los datos de articulaciones del script y la prueba de desplazamiento de vértices se hacen en la fase 3. La versión **2.2** se pone al terminar las tres; los criterios de éxito (§8) valen para el final. Antes de construir nada, la primera tarea comprueba esta cobertura de mallas y, si faltan más de dos músculos de los 27, se detiene y lo cuenta.

## 8. Criterios de éxito
- Tocar cada uno de los 27 músculos desde el 3D (o la lista) abre **su** ficha; hay una prueba que lo recorre.
- Los 27 tienen origen, inserción y al menos una función con animación.
- El modelo ocupa ≤ 12 MB y el APK de release crece < 15 MB.
- Sin red; en modo avión funciona igual.
- Se dibujan como máximo **350 000 triángulos** a la vez; el objetivo es 30 fotogramas por segundo o más en un móvil de gama media. El emulador solo sirve para comprobar que no se cuelga (el primer cuadro sale en menos de 3 s); la fluidez real la prueba el usuario en su móvil al final. La elección al tocar dibuja una vez por identificador y lee **un solo píxel, solo al tocar**, nunca en cada cuadro.
- Si falla OpenGL, la lista y las fichas siguen abriendo.
- La atribución de BodyParts3D aparece en la pantalla de Anatomía y en Fuentes y licencias.
- Ninguna animación deja un músculo con vértices fuera de una distancia razonable (prueba automática por animación).

## 9. Foco de revisión
1. Girar la pantalla o pasar a segundo plano y volver con el 3D abierto: no se pierde el cuerpo ni se cierra la app.
2. Un músculo tapado por otro: se puede abrir desde la lista y quitando capas.
3. Tocar el lado izquierdo o derecho del mismo músculo abre la misma ficha.
4. Móvil sin OpenGL ES 3.0, o poca memoria: aviso claro y la lista sigue funcionando.
5. Ejercicios retirados del catálogo o sin músculo principal no rompen la pestaña Ejercicios.

## 10. Lo que dejo al constructor
Colores, luz, suavizado de cámara, algoritmo de simplificación, formato binario exacto, redacción de los textos y reparto de los músculos en capas.

## 11. Decisiones mías, a revisar
- Dibujador propio en lugar de una librería (menos peso, sin dependencia).
- Dorsal ancho y recto abdominal modelados por el script con forma aproximada.
- Un solo cuerpo (masculino) también para quien eligió tabla femenina; los músculos son los mismos.
- Animación esquemática con deformación entre origen e inserción.
- Orden en tres fases, con las animaciones al final.
- Textos de anatomía escritos por mí y pendientes de tu lectura.
- Los músculos del modelo que no están en tu lista se dibujan y se pueden tocar, pero solo muestran su nombre.
- Python con numpy para el script (solo desarrollo), en vez de solo la biblioteca estándar.
- Nota de «modificado» junto a la atribución, porque la licencia la exige.
- Un solo número de versión, 2.2, al terminar las tres fases.
