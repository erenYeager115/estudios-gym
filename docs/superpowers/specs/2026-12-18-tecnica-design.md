# Diseño · Entrega 4: análisis de la técnica por vídeo (v2.3)

Fecha: 2026-12-18. Estado: **aprobado por el usuario el 2026-12-18.**
Rama prevista: `feat/tecnica` (sale de `feat/anatomia`).

En este documento, «el usuario» es el dueño de la app (quien decide) y «la persona» es quien usa la app (hoy, él mismo). Lo que decidió el usuario va marcado **(usuario)**; lo que propuso Claude y el usuario no ha corregido va marcado **(propuesta)**.

---

## 1. Qué se quiere y por qué

Hoy la pestaña «Técnica» muestra «Próximamente». La idea es que la persona **se grabe cuando quiera** con la cámara normal del móvil, **elija después ese vídeo** en la app y reciba un **repaso de la técnica como el de una partida en chess.com**: puede avanzar y retroceder por los **momentos destacados** y, en cada uno, la app comenta qué está bien y qué está mal. Al final, una **nota de 1 a 10**. **(usuario)**

- **Nada en tiempo real.** Corregir mientras se levanta «no es útil». **(usuario)**
- **Los momentos no son fijos.** La app marca el instante en que pasa algo digno de comentario, esté donde esté del recorrido (p. ej. a mitad de la subida). Si en una repetición no hay nada que decir, no se marca nada. **(usuario)**
- **Los análisis se guardan en el móvil y se pueden borrar**, y el vídeo **se tiene que poder reproducir dentro de la app** (cómo se consiga le da igual). **(usuario)**
- Todo **dentro del móvil**, gratis y sin servidores (regla del proyecto); solo para un **conjunto cerrado de ejercicios** (decidido en el diseño de la entrega 1).

## 2. Objetivos, no objetivos y antiobjetivos

**Objetivos**
1. Analizar un vídeo de una serie de uno de los **9 ejercicios** (§4) grabado de lado, contar las repeticiones y encontrar aciertos y fallos concretos con el instante exacto.
2. Pantalla de repaso: vídeo, esqueleto dibujado encima, línea de tiempo con marcas ✓/✗, saltar de marca en marca, comentario de cada marca y nota final.
3. Guardar cada análisis (con su copia del vídeo) y poder volver a él o borrarlo.

**No objetivos (no entran en esta entrega)**
- Corrección en tiempo real o con la cámara abierta dentro de la app.
- Reconocer solo qué ejercicio es: la persona lo elige.
- Fallos que solo se ven de frente o desde arriba (rodillas hacia dentro, apertura de codos en banca, inclinación lateral). Con un solo vídeo de lado no se ven; quedan para más adelante con un segundo ángulo.
- Comparar dos vídeos lado a lado, gráficas de la nota a lo largo del tiempo, compartir vídeos, contar el peso de la barra o medir la velocidad en m/s.
- Ejercicios fuera de los 9 de §4.

**Antiobjetivos (fracaso aunque «funcione»)**
- **Tranquilizar en falso:** decir que algo está bien cuando la app no lo pudo ver. Si un punto del cuerpo no se ve con fiabilidad en un tramo, la app lo dice y no lo puntúa.
- **Afirmar lo que no puede medir.** Con 33 puntos del cuerpo no hay puntos de la columna: la app **no** dice «la espalda se redondea» como medida; como mucho usa señales indirectas (§4) y las redacta como tales.
- **Dar consejos médicos o animar a cargar más / probar el máximo** (regla del proyecto). Es contenido educativo; ante dolor, consultar a un profesional.
- **Perder los entrenos del usuario** por la migración de la base de datos, o **romper la copia de seguridad de Android** con vídeos grandes (§7).
- **Enviar algo fuera del móvil**: ni vídeo, ni puntos, ni métricas de uso.

## 3. Restricciones

- Gratis y sin costes de funcionamiento: sin servidores, sin servicios de pago, **sin análisis ni red nueva**. Las bibliotecas nuevas tienen que funcionar sin conexión y **no enviar nada**; hay que **comprobarlo** (revisar el código o el tráfico en el emulador) antes de darlas por buenas.
- **Descargas:** las bibliotecas nuevas (MediaPipe Tasks Vision, su modelo, Media3) y cualquier vídeo de prueba se descargan **solo con permiso del usuario** (nombre, origen y tamaño). Los permisos son por archivo y sesión.
- Interfaz en español, identificadores en inglés, comentarios en español; solo kg; decimales con coma.
- **Móvil real conectado:** pruebas con dispositivo solo en `emulator-5554`.
- Room pasa de la versión 2 a la 3 **sin perder datos** (migración probada, como en la entrega 1).
- Licencias de las piezas nuevas en Ajustes › Fuentes y licencias.
- Los cambios estéticos se dejan para la ronda final; esta entrega usa el estilo actual de la app.

## 4. Ejercicios y qué mira la app en cada uno

Los 9 ejercicios y su ángulo de grabación. Los nombres e ids son los del catálogo (`assets/exercises.json`). **(usuario: los 6 primeros; propuesta: los 3 últimos y el ángulo)**

| Ejercicio (id) | Ángulo | Qué puede medir de lado |
|---|---|---|
| Sentadilla con barra (`sentadilla-barra`) | lateral | profundidad (cadera respecto a la rodilla), la cadera sube antes que los hombros al salir del fondo, talones que se levantan, bloqueo arriba, bajada sin control |
| Peso muerto (`peso-muerto`) | lateral | barra (muñecas) separada de las piernas, cadera que sube antes que los hombros al despegar, bloqueo incompleto, echarse hacia atrás arriba, bajada sin control |
| Peso muerto rumano con barra (`peso-muerto-rumano`) | lateral | rodillas que se doblan demasiado (convertirlo en sentadilla), cadera que no va hacia atrás, barra separada de las piernas, rango |
| Press banca con barra (`press-banca-barra`) | lateral | la barra no llega al pecho, bloqueo incompleto, trayectoria de la barra, rebote en el pecho, cadera que se levanta del banco |
| Jalón al pecho (`jalon-pecho`) | lateral | balanceo o inclinación excesiva del torso, la barra no llega a la parte alta del pecho, subida sin control, tirar por detrás de la nuca |
| Extensión de tríceps en polea (`extension-polea-cuerda`, `extension-polea-barra`) | lateral | codos que se mueven hacia delante o atrás, extensión incompleta, balanceo del torso |
| Press militar con barra (`press-militar-barra`) | lateral | echarse hacia atrás (hombros por detrás de la cadera), ayudarse con las piernas, bloqueo incompleto, trayectoria |
| Remo con barra (`remo-barra`) | lateral | torso demasiado erguido, torso que sube en cada repetición (impulso), la barra no llega al abdomen |
| Curl con barra (`curl-barra`) | lateral | balanceo del torso, codos que se adelantan, rango incompleto, bajada sin control |

**Se juzgan fallos, no variantes.** Elegir una variante no es ni buena ni mala técnica, solo cambia el ejercicio (p. ej. en sentadilla, la anchura de los pies o las puntas más o menos abiertas; barra alta o baja; anchura del agarre). La app no comenta ni puntúa esas elecciones, y sus reglas tienen que funcionar con cualquiera de ellas: miran el rango, el control, la secuencia (p. ej. la cadera sube antes que los hombros) y la estabilidad, no si la postura se parece a un «ideal» concreto. **(usuario)**

Las dos extensiones en polea comparten análisis. La lista exacta de comprobaciones, sus umbrales y su redacción las fija el plan a partir de lo que enseñan los entrenadores; cada comprobación lleva una referencia a su fuente en el código o en un documento del catálogo, y el usuario lee los textos antes de publicar (como los de anatomía).

**Primera versión conservadora:** solo se marcan los fallos claros (umbrales prudentes), para no inventar errores ni tranquilizar en falso; los umbrales se afinan después con más vídeos. **(propuesta)**

**Aciertos (✓)** también se marcan, pero solo los que valen la pena (p. ej. la repetición más limpia de la serie, una profundidad muy buena), para que el repaso no sea solo una lista de errores ni se llene de ruido. **(propuesta)**

## 5. Cómo se usa (pantallas)

### 5.1 Pestaña «Técnica»

```
┌──────────────────────────────┐
│ Técnica                      │
│ [ + Analizar un vídeo ]      │
│                              │
│ Sentadilla con barra         │
│   18 dic · 5 reps · 7/10  ›  │
│ Press banca con barra        │
│   15 dic · 8 reps · 8/10  ›  │
│ …                            │
│ Ocupan 312 MB en el móvil    │
└──────────────────────────────┘
```

Lista de análisis guardados (más reciente arriba) con ejercicio, fecha, repeticiones y nota; al pie, cuánto ocupan. Pulsación larga o menú: **Borrar** (con confirmación; borra la copia del vídeo y el análisis, **nunca el vídeo original** de la galería). Sin análisis: una explicación corta de cómo funciona. **(propuesta)**

### 5.2 Nuevo análisis

1. **Elegir ejercicio** (los 9).
2. **Cómo grabar** ese ejercicio: dibujo o esquema del móvil de lado a la altura de la cadera, todo el cuerpo y la barra dentro del encuadre, buena luz, una sola serie, vídeo de como mucho ~90 s **(propuesta: límite de duración)**.
3. **Elegir el vídeo** con el selector de fotos de Android (no pide permisos).
4. **Analizando…** con barra de progreso y botón Cancelar. Se copia el vídeo, se buscan los puntos del cuerpo fotograma a fotograma y se aplican las reglas.
   - **Vídeo de más de ~90 s:** no se analiza; el mensaje explica que hay que recortarlo (la galería de Android suele permitirlo) y dejar una sola serie. **(propuesta)**
   - **Ángulo:** de lado o casi de lado se analiza; algo en diagonal (3/4) se analiza con aviso de que la nota es menos fiable; de frente o de espaldas se rechaza. Se usa el lado del cuerpo más visible. **(propuesta)**
   - **Dos series en un vídeo:** se analizan como una sola serie larga; la pantalla de cómo grabar pide una serie por vídeo. **(propuesta)**
5. Al terminar se abre el repaso. Si no se pudo analizar (no hay una persona, se grabó de frente, el cuerpo sale cortado, otro ejercicio, ninguna repetición), un mensaje claro dice por qué y cómo repetir la grabación; **no** se guarda nada.

### 5.3 Repaso (como chess.com)

```
┌──────────────────────────────┐
│ ←  Sentadilla con barra  7/10│
│ ┌──────────────────────────┐ │
│ │   vídeo + esqueleto      │ │
│ └──────────────────────────┘ │
│  ⏮  ◀ marca   ▶/⏸   marca ▶  │
│ ─────●─────────●───●───────● │
│ rep1 │  rep2   ✗   ✓  rep3 ✗ │
│ Rep 2 · subiendo             │
│ ✗ La cadera sube antes que   │
│   los hombros al salir del   │
│   fondo. También en 4 y 5.   │
│   Qué hacer: …               │
└──────────────────────────────┘
```

- Vídeo con el **esqueleto dibujado encima** (se puede ocultar) y reproducción normal, pausa y avance **fotograma a fotograma**.
- **Línea de tiempo** con las repeticiones y las **marcas ✓/✗** en el instante exacto; tocar una marca o las flechas salta a ella y pausa el vídeo.
- Debajo, el **comentario** de la marca actual: qué pasa, por qué importa y qué hacer.
- **Fallos repetidos agrupados:** se marca la repetición donde es más claro y el comentario dice «también en las repeticiones…». **(propuesta)**
- **Resumen:** nota de 1 a 10, número de repeticiones, lo mejor y lo que más conviene corregir; y tramos «no se vio bien» si los hubo.
- Pie fijo: «Estimación educativa a partir del vídeo; no es consejo médico».

La disposición exacta (en vertical y en horizontal) la cierra el plan; si cambia algo visible respecto a estos esquemas, se le dice al usuario pronto (regla del proyecto).

## 6. Cómo funciona por dentro

### 6.1 Enfoques considerados (el usuario eligió el A)

- **A. MediaPipe Pose Landmarker (Google, gratuito, licencia libre).** 33 puntos por fotograma, con talones y puntas de los pies, coordenadas en la imagen y «del mundo» aproximadas, y visibilidad de cada punto; sin conexión; modo vídeo que procesa todos los fotogramas en orden. Hay modelos *lite*, *full* y *heavy*. **Elegido.** Coste: tamaño de la app.
- **B. MoveNet con LiteRT.** Más ligero, pero solo 17 puntos (sin pies ni manos) y más trabajo propio. Se queda corto para sentadilla, peso muerto y remo.
- **C. ML Kit Pose Detection.** Lo más sencillo, pero **envía métricas de uso a Google** (modelo del móvil, tiempos, errores): rompe la regla de que nada salga del móvil. Descartado.

Para juzgar la técnica no hay alternativa realista a **reglas escritas a mano por ejercicio** (ángulos, posiciones relativas, trayectorias y velocidades): aprenderlo de ejemplos exigiría muchos vídeos ya evaluados, y no los hay.

### 6.2 Cadena de análisis

1. **Copiar** el vídeo elegido al almacenamiento de la app (§7) y leer su orientación, duración y fotogramas por segundo.
2. **Decodificar** fotogramas en un hilo de fondo y pasarlos a MediaPipe en modo vídeo con marca de tiempo. Si el vídeo va a más de 30 fps, se puede saltar fotogramas para no pasar de ~30 analizados por segundo **(propuesta)**.
3. **Elegir a la persona:** si aparecen varias (gimnasio), la que sigue siendo la misma y ocupa más durante el vídeo.
4. **Suavizar** los puntos en el tiempo y marcar como «no fiables» los de baja visibilidad.
5. **Comprobar el ángulo** (que esté de lado) y el encuadre; si no, mensaje de §5.2.
6. **Detectar repeticiones** por la señal propia del ejercicio (p. ej. altura de la cadera en sentadilla, muñecas en press) y sus fases (bajada, fondo, subida, bloqueo).
7. **Evaluar las reglas** del ejercicio en cada repetición y fotograma → eventos `{instante, repetición, ✓/✗, gravedad, texto}`; cada fallo se coloca en el fotograma donde es más claro.
8. **Agrupar** fallos repetidos y **calcular la nota**.
9. **Guardar** el análisis y los puntos (para dibujar el esqueleto sin repetir el análisis).

La lógica de los pasos 3 a 8 va en Kotlin puro (`domain/technique`), sin Android, para probarla con secuencias de puntos.

### 6.3 Nota de 1 a 10

Parte de 10 y resta según la gravedad y la frecuencia de cada fallo, con mínimo 1; los tramos no vistos no restan ni suman, pero si son muchos la nota se marca como «poco fiable». La fórmula exacta la fija el plan, documentada y con pruebas; la pantalla puede explicar «por qué esta nota». Es siempre una **estimación**. **(propuesta)**

### 6.4 Modelo y tamaño

Se usa el **modelo *heavy*** (el más preciso) **(usuario)**; el análisis puede tardar unos minutos en un móvil de gama media, con barra de progreso y botón Cancelar. El plan mide cuánto crece el APK (biblioteca con código nativo + modelo) y fija el presupuesto; para el APK instalado a mano se pueden incluir solo las arquitecturas de móvil reales (arm64-v8a y armeabi-v7a; x86_64 solo en depuración para el emulador). **(propuesta)**

## 7. Datos y almacenamiento

- **Base de datos (Room 2 → 3):** tablas nuevas para el análisis (ejercicio, fecha, duración, repeticiones, nota, ruta del vídeo, tamaño, versión de las reglas) y sus marcas. Migración automática o escrita a mano, **probada con una base de la v2.2 con datos** (como `MigrationTest`).
- **Archivos por análisis:** la copia del vídeo y un archivo con los puntos de cada fotograma.
- **Fuera de la copia de seguridad de Android:** la app tiene `allowBackup=true` y la copia automática de Android se limita a ~25 MB por app; los vídeos van en una carpeta excluida (p. ej. `noBackupFilesDir`, o reglas de copia de seguridad) para no romper la copia de los entrenos. **(propuesta, obligatoria por el límite)**
- **Exportar / importar** (Ajustes › Mis datos): la exportación incluye los análisis (ejercicio, fecha, nota, marcas y comentarios) **sin vídeos ni puntos**; el formato sube de versión y la importación sigue aceptando las copias antiguas. Un análisis importado sin vídeo se ve como resumen, sin reproducción. Al cambiar de móvil o reinstalar se pierden los vídeos de los análisis; el usuario lo acepta. **(usuario)**
- **Borrar:** un análisis concreto desde su lista, o todos con un botón aparte en Ajustes › Mis datos («Borrar análisis de técnica», con confirmación que dice cuánto espacio se libera). «Borrar datos de entreno» **no** toca los análisis, para no borrar cientos de MB de vídeos sin que se espere. **(propuesta)**
- **Espacio:** la lista muestra cuánto ocupan. Si falta espacio al copiar, se avisa y no se analiza.

## 8. Fallos y casos límite

- El móvil no puede ejecutar el modelo o se queda sin memoria: aviso claro; el resto de la app sigue funcionando.
- La persona sale de la pantalla durante el análisis: el plan decide si se cancela o sigue en segundo plano; nunca queda un análisis a medias guardado.
- Vídeo dañado, formato no soportado, girado, muy oscuro, varias personas, cuerpo cortado, grabado de frente, otro ejercicio, cero repeticiones: mensaje concreto y nada guardado.
- Vídeo original borrado después: no afecta, la app tiene su copia.
- Actualizar de la 2.2 a la 2.3 conserva todos los datos.

## 9. Pruebas

- Reglas, detección de repeticiones, agrupación y nota: **pruebas unitarias** con secuencias de puntos sintéticas y con puntos grabados de vídeos reales (guardados como archivos de prueba, sin el vídeo).
- Migración 2 → 3 con datos (instrumentada, solo emulador).
- Cadena completa en el emulador con vídeos de prueba de cada ejercicio, con buena y mala técnica, y comprobación de que **no hay tráfico de red** durante el análisis.
- **Vídeos de prueba:** vídeos reales de los 9 ejercicios, buscados con licencia libre (p. ej. bancos de vídeo gratuitos o Wikimedia Commons), **solo para uso interno**: no se muestran en la app ni se versionan; en el repositorio solo se guardan los puntos extraídos como archivos de prueba. Cada descarga, con permiso del usuario (nombre, origen y tamaño). Sirven para comprobar que el modelo ve bien a una persona de lado en un gimnasio, que las repeticiones se cuentan bien y que las reglas no marcan fallos falsos; no para definir una técnica «ideal». **(usuario)** Si faltan ejemplos de algún fallo, se usan secuencias de puntos sintéticas.

## 10. Lo que queda para quien construya

Lista exacta de comprobaciones y umbrales por ejercicio (con fuentes), redacción de los comentarios, fórmula de la nota, formato del archivo de puntos, esquema de las tablas, decodificación de vídeo y reproducción con Media3, disposición en horizontal, orden de construcción y reparto en tareas, presupuesto de tamaño una vez medido.

## 11. Pendiente de decidir

Nada. (Revisión del constructor hecha el 2026-12-18; sus preguntas quedaron resueltas arriba.)

## Fuentes

- MediaPipe Pose Landmarker: https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker
- Guía para Android: https://developers.google.com/edge/mediapipe/solutions/vision/pose_landmarker/android
- ML Kit, datos que recoge en Android: https://developers.google.com/ml-kit/android-data-disclosure

## Anexo (2026-12-19, aprobado por el usuario): vídeos con cortes y vista de frente o de espaldas

- **Cortes o cambios de plano** **(usuario)**: un vídeo editado no se analiza. Si entre dos fotogramas analizados seguidos la persona salta más de medio torso o su tamaño (torso) cambia más de un 35 %, el vídeo se rechaza con el motivo nuevo «tiene cortes o cambios de plano: graba una sola toma continua»; no se guarda nada. **(propuesta: detección solo con los puntos del cuerpo, calibrada con los 11 vídeos de prueba: 0 saltos en los 9 continuos; un corte entre tomas casi idénticas no se detecta y tampoco estropea el análisis)**.
- **De frente o de espaldas** **(propuesta)**: además de la proporción hombros/torso, se usan pistas de la cara y de la simetría (de espaldas: cara no visible y las dos orejas o los dos hombros con visibilidad parecida; de frente: los dos hombros y la cara visibles por igual). El vídeo «Common Lat Pulldown Mistakes» (de espaldas) se rechaza; los demás vídeos de prueba dan el mismo resultado que antes. **(Implementado de otra forma, 2026-12-19: la visibilidad de MediaPipe no separa las vistas —vale 0,99–1,00 en todos los vídeos—, así que «de espaldas» se detecta con la profundidad: hombro izquierdo a la izquierda del derecho y nariz más lejos que las orejas en más de la mitad de los fotogramas. Calibrado con un solo vídeo de espaldas.)**
