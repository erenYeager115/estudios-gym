# Modelo 3D del cuerpo (`anatomy.bin`)

Herramientas que convierten las mallas de **BodyParts3D** en el archivo binario que dibuja la pestaña
Anatomía. Solo se usan para generar el archivo; nada de esto va en la app.

## De dónde sale

- Modelo: **BodyParts3D 4.0**, © The Database Center for Life Science, licencia
  [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/).
- Descarga oficial: <https://dbarchive.biosciencedbc.jp/data/bodyparts3d/LATEST/>. Se necesitan tres
  archivos: `isa_BP3D_4.0_obj_99.zip` (las mallas, unos 140 MB), `isa_element_parts.txt` (qué nombre
  tiene cada archivo `FJxxxx.obj`) e `isa_parts_list_e.txt` (lista de conceptos, se usa para
  comprobar los nombres). **No se versionan**: se descargan aparte.
- El modelo es de un hombre. Coordenadas en milímetros: +x hacia la izquierda del cuerpo,
  +y hacia la espalda, +z hacia arriba; el cuerpo mira hacia −y.
- BodyParts3D no tiene dorsal ancho ni recto abdominal (ni oblicuo interno). Los dos primeros los
  genera `faltantes.py` (ver «Músculos generados») y entran por `piezas_generadas` en `convertir.py`.

## Preparar el entorno

```
python -m venv .venv
.venv/Scripts/python -m pip install -r requirements.txt
```

La carpeta `.venv/` está en `.gitignore`. Usar siempre `python -I` (no carga nada de la carpeta actual).

## Regenerar `anatomy.bin`

```
python -I convertir.py <isa_BP3D_4.0_obj_99.zip> <isa_element_parts.txt> <isa_parts_list_e.txt> ../../android/app/src/main/assets/anatomy.bin
```

Lee el zip sin extraerlo, junta las mallas de cada músculo de la app según la tabla `MAPA`
(`NOMBRES` da el nombre en español y `CAPAS` la capa de cada pieza), las simplifica y escribe el
binario. Añade las cuatro piezas generadas (dorsal ancho y recto abdominal, dos lados) y escribe
también `generated_zones.json` junto al script. Al terminar imprime la tabla de cobertura de los
27 `Muscle`; si falta alguno se detiene sin escribir. Si falta en el zip alguno de los `.obj` que
pide la tabla, se para con un error. Las etiquetas y la lista de músculos válidos se leen de
`domain/training/Muscles.kt` (otra ruta con `--muscles`). Tarda unos segundos.

> Desde la v2, lo que escribe `convertir.py` (v1) es un paso intermedio: escríbelo en un temporal y pásalo por
> `cuerpo.py` (sección siguiente). La app lleva la v2.

## Cuerpo nuevo (v2) (`cuerpo.py`)

```
git show aacc621:android/app/src/main/assets/anatomy.bin > <v1.bin>
python -I cuerpo.py <v1.bin> ../../android/app/src/main/assets/anatomy.bin
python -I cuerpo.py --check ../../android/app/src/main/assets/anatomy.bin
python -I test_cuerpo.py
```

Convierte el `anatomy.bin` v1 en v2 sin el zip de BodyParts3D (tarda unos 25 minutos, estimado, con `-X cpu_count=4`; solo numpy; las operaciones
con mallas y vóxeles están en `malla.py`). No escribe nada si un músculo no tiene grupo, si no cabe en el presupuesto o si la comprobación falla.

- **Suavizado**: Taubin solo en la dirección de la normal (en los huesos largos, el normal arrastraba vértices
  decenas de mm), con bordes abiertos fijos y 4 mm de tope por vértice. Las piezas que perderían más del 12 % del
  área (costillas, vértebras) se suavizan menos.
- **Grupos**: tabla `GRUPOS`, 16 grupos de músculos; huesos `bone`, cuerpos base `base`.
- **Piezas rehechas con vóxeles** (mismo id, mallas cerradas): `hand_bones_*` y `foot_bones_*` (huesecillos y
  tendones con 3 mm de «carne», cortados en la muñeca y el tobillo), `skull_C` y `mandible_C` (agujeros pequeños
  cerrados, órbitas abiertas pero con el fondo liso) y `obliques_*` (la malla v1 eran láminas que se atravesaban y salían manchas).
- **Láminas** (`LAMINAS`): romboides, serratos, erectores, semiespinosos, esplenios, elevador de la escápula,
  escalenos, esternocleidomastoideo, pectoral menor, subclavio, antebrazos, trapecio medio y escápula. En la v1 son
  láminas de dos caras casi pegadas que se cruzan: salían manchas, agujeros y motas. `lamina` rehace con vóxeles
  cada trozo suelto (cada músculo) por separado, engordándolo lo justo (`LAMINA_GROSORES`) y sin cruzar el centro,
  porque la app une ahí las dos mitades. Los romboides menor y mayor se rehacen
  juntos, y erectores y esplenios se apartan un poco de lo que los tapa (`BAJO_OTRA`, `hundir_bajo`).
- **Normales**: las de la malla, salvo en los músculos grandes y planos (`RADIO_NORMALES_MM`: trapecios, dorsal y recto
  abdominal), donde son la media de las de alrededor en la misma cara, sin mover los vértices. Con los tres tonos de la app, los bultos
  pequeños salían como manchas; en el recto el radio es corto para que se sigan leyendo los segmentos.
- **Cuerpos base** `body_base_0_C`, `_1_C`, `_2_C`: el interior del cuerpo que ve cada capa (por partes: tronco,
  brazos y piernas), sin lo que ocupan sus piezas y 2,5 mm hacia dentro. El tórax y,
  en la capa 0, el vientre bajo se rellenan corte a corte (`cavidades`); en las capas 1 y 2 el tórax acaba por debajo
  en una cúpula que sigue el arco costal, como el diafragma (`_torax_con_cupula`), para que no se vea el fondo entre
  las costillas ni un corte recto de frente. La cabeza no lleva.
- **Presupuesto**: ≤ 350 000 triángulos por capa visible (músculos con `layer` ≥ capa + huesos + su cuerpo base) y
  ≤ 12 MB; la herramienta apunta a 343 000 (`OBJETIVO_TRIANGULOS`) para dejar sitio al material de gimnasio.
  Se simplifica por colapso de aristas (`simplificar_aristas`, cuádricas de error): primero lo rehecho con
  vóxeles y los cuerpos base (`TRIANGULOS_REHECHAS`) y, si no basta, los músculos de la capa 2, la 1 y la 0. Ninguna
  pieza que no se rehace baja del 60 % de sus triángulos de la v1; los huesos que no se rehacen no se simplifican.
- **Fidelidad**: cada pieza se compara con su malla v1 en los dos sentidos, con todos los vértices (v1→v2, lo perdido;
  v2→v1, lo movido). Límites: media ≤ 1,5 mm en músculos y 2,5 mm en huesos, máximo 6 mm, y al menos el 85 % del área.
  Si una se pasa, no se escribe nada. Manos, pies, cráneo y mandíbula quedan fuera (se rehacen a propósito) y los
  oblicuos y las láminas tienen límites propios en v1→v2 (media 3 mm, percentil 95 de 6 mm, sin medir el área porque
  las dos caras se funden; la escápula, que es hueso, conserva además el máximo de 6 mm y el 85 % del área) y su caja
  no puede variar más de 6 mm («contorno»). `EXCEPCIONES_FIDELIDAD` está vacía: solo admite defectos de la v1, con
  motivo y tope. `--check` no mide esto, porque no tiene la v1 delante.
- **Regenerar**: tras cambiar la herramienta hay que volver a escribir el `anatomy.bin` de la app; la conversión sale
  igual byte a byte y `test_cuerpo.py` falla si el archivo de la app no es el suyo.
- **Formato**: el de la v1 (más abajo) con `version` 2, `group` en cada pieza y `kind` también `base` (su `layer`
  es la única capa visible en la que se dibuja), más `skeleton` en la cabecera y los pesos en cada vértice
  (`vertexStride` 18; ver «Esqueleto y pesos»).
- `visor.html`: abre un `anatomy.bin` v2 en el navegador con el estilo de la app (líneas por grupos, capas, unión de las
  mitades y hundido de `PieceShaping.kt`, copiados a mano). El panel «Postura» mueve cada articulación dentro de sus límites
  (los dos lados a la vez o uno) y copia o pega la postura en JSON, que es el formato de `pesos.POSTURAS`. Las posturas
  de la lista (`id="posedata"`) son las combinadas de `pesos.POSTURAS`; una prueba comprueba que no se separen.
- `convertir.py --check` sirve para las dos versiones (con la v2 llama a `cuerpo.comprobar_v2`). `zonas.py` lee las dos, pero
  `anatomy_zones.json` está hecho con la v1 y con la v2 cambian un poco algunas zonas: no lo regeneres sin querer.

## Músculos generados (`faltantes.py`)

BodyParts3D no trae el dorsal ancho ni el recto abdominal; `faltantes.py` los modela con forma
aproximada (la app lo indica con «forma aproximada») sobre las mallas ya simplificadas. Piezas
`lats_L/R` y `rectus_abdominis_L/R`, `generated: true`, capa 0, **≤ 4 500 triángulos cada una**.
Se construye siempre el lado derecho; para el izquierdo se reflejan las mallas de entrada y luego el
resultado, así cada lado se apoya sobre sus propios huesos.

- **Dorsal ancho** (`make_lats`): rejilla de 44 × 24 puntos entre una curva de origen (puntas de las
  apófisis espinosas de D7 a L5, sacro, tercio posterior de la cresta ilíaca y costillas 10.ª y 11.ª) y
  una línea de inserción corta en la cara anteromedial del húmero, justo por delante de la inserción
  del redondo mayor (surco intertubercular). Cada fila va del origen (columna 0) a la inserción
  (última columna), así que los vértices están ordenados a lo largo de las fibras. Cada punto se
  proyecta hacia fuera desde un eje vertical del tronco hasta lo que hay debajo (erectores, serratos,
  oblicuo externo, redondo mayor, costillas, escápula…) y queda 6,5 mm por encima, con un suavizado
  que nunca baja de esa superficie; bajo el trapecio inferior queda por debajo de su cara profunda.
  En el último 45 % la lámina se despega del tronco y acaba recta en el húmero. Grosor 4–6 mm.
- **Recto abdominal** (`make_rectus_abdominis`): banda de 13 × 76 puntos a cada lado de la línea alba,
  de la cresta del pubis a la xifoides y los cartílagos 5.º–7.º, ≈ 70 mm de ancho (más estrecha en el
  pubis), apoyada sobre la cara de delante del oblicuo externo (sin usar la piel), 12 mm de grosor
  en el centro (lente a lo ancho), con tres intersecciones tendinosas como surcos (ombligo y dos por
  encima). El borde de arriba se corta donde empieza a taparlo el pectoral; abajo la cara profunda
  baja hasta el pubis.
- `generated_zones.json`: por músculo (`LATS`, `RECTUS_ABDOMINIS`), sus zonas de origen e inserción
  del lado derecho, `{"kind": "origin"|"insertion", "pieceId": hueso, "center": [x, y, z],
  "radius": mm, "boneEs": "...", "partEs": "..."}`, calculadas sobre los mismos puntos de referencia que las mallas.
  Lo lee la tarea de zonas (`zonas.py`).

## Orígenes e inserciones (`zonas.py`)

```
python -I zonas.py [anatomy.bin] [anatomy_zones.json] [--muscles Muscles.kt]
```

Sin argumentos lee y escribe en `android/app/src/main/assets/`. Solo mira las piezas del lado derecho
(`R`) y del centro (`C`). La tabla `ORIGEN_INSERCION` (escrita a mano, anatomía de manual) dice, por
músculo, qué huesos son origen o inserción y sus textos en español: hueso («Escápula»), parte («Apófisis
coracoides…») y, si la zona es de una sola porción del músculo, `porcion=` («Cabeza larga»).
Para cada zona toma los vértices del músculo a **≤ 8 mm** de la superficie del hueso (superficie muestreada
cada 2 mm; opcionalmente solo un `tramo` de ellos) y calcula `center` (el vértice de contacto del hueso
principal más cercano al centro de todos), `radius` (percentil 90 de la distancia al centro, entre 8 y
40 mm) y `pieceId` (el hueso con más contacto cuando la zona agrupa varios, p. ej. costillas o vértebras).
Lo que no está en la tabla se descarta. Falla (código 1) si algún `Muscle` se queda sin origen o sin
inserción, si un hueso de la tabla no toca al músculo o si falta alguno de los 27. Salida determinista.

- **Dorsal ancho y recto abdominal**: sus zonas son las de `generated_zones.json` (radio hasta 60 mm).
- **Zonas anchas** (aponeurosis, costillas, vértebras, trapecio, glúteos, vastos): la zona es una **muestra
  representativa** del hueso con más contacto y los textos nombran toda la unión.
- **Tendón no modelado** (Aquiles: gemelo y sóleo): la inserción se coloca sobre el calcáneo (radio 12 mm) y
  queda a más de `radius` del músculo; quien pinte debe saber que no tocará ningún vértice del músculo.
- **Formato** de `anatomy_zones.json`: `{"MUSCLE": [{"kind": "ORIGIN"|"INSERTION", "pieceId": "...", "center":
  [x, y, z], "radius": mm, "boneEs": "...", "partEs": "...", "headEs": "..."}]}` (`headEs` solo si hay porción), claves en el orden del enum `Muscle`. Va todo del **lado
  derecho**; para el izquierdo se refleja: `center.x` con signo cambiado, `pieceId` con `_R` -> `_L` (los `_C`
  se quedan) y la pieza del músculo `<muscle>_L`. (No hay lugar para comentarios en el JSON: esto es lo único
  que lo documenta.)
- Requiere numpy y pillow. Un entorno fuera del repositorio sirve: `python -m venv <ruta>` y
  `<ruta>/Scripts/python -m pip install -r requirements.txt`.

`vista.py <bin> <png> --muscle QUADRICEPS --zones` pinta esas zonas (origen verde, inserción naranja) sobre
el músculo y los huesos, en los dos lados, sin dibujar los demás músculos.

## Esqueleto y pesos (`rig.py`, `pesos.py`)

Los usa `cuerpo.py`; van dentro de `anatomy.bin`.

```
python -I rig.py <anatomy.bin>                                       tabla de articulaciones y pruebas de dirección
python -I cuerpo.py --pesos <v1.bin> <v2.bin> <salida.bin>           rehace esqueleto y pesos sin tocar la malla (unos 22 minutos con `-X cpu_count=4`)
```

`--pesos` da el mismo archivo que la conversión entera: es la forma rápida de ajustar pesos.

- **Cabecera**: `skeleton: {"joints": [{"id", "parent", "center", "axes": {eje: [x, y, z]}, "limits": {eje: [mín, máx]}}],
  "segments": [{"id", "joint"}]}`. Un segmento por articulación, con el mismo id y orden: `root` > `lumbar` > `thoracic` >
  `neck`; `thoracic` > `scapula` > `shoulder` > `elbow` > `forearm` > `wrist`; `root` > `hip` > `knee` > `ankle` > `toes`
  y, al final de la lista, `wrist` > `fingers` > `fingertips` y `wrist` > `thumb` (de `scapula` en adelante, con `_L` y `_R`).
- **Vértice**: a los 10 bytes de la v1 les siguen 4 × `u8` índice de segmento (posición en `joints`) y 4 × `u8` peso, de mayor
  a menor y con suma 255; los huecos llevan índice 0 y peso 0.
- **Centros y ejes**: se miden en los huesos derechos de la **v1** (en la v2 manos y pies son de una pieza); el lado izquierdo
  es el espejo (centro `(−x, y, z)`, eje `(x, −y, −z)`), así que el mismo ángulo es el mismo movimiento. Medido en los
  huesos izquierdos sale a menos de 3 mm. Cabezas del húmero y del fémur: esfera ajustada; codo, rodilla y tobillo: punto
  medio de epicóndilos y maléolos; escápula: articulación esternoclavicular.
- **Signos** (positivo): `flex` flexión (tobillo: plantar), `abd` abducción (muñeca: hacia el pulgar; tronco y cuello: hacia la
  derecha), `rot` rotación externa (tronco y cuello: hacia la izquierda), `elev` elevación, `retr` retracción, `uprot` rotación
  de la escápula hacia arriba, `pron` pronación, `inv` inversión, `ankle.rot` puntas de los pies hacia fuera;
  en `fingers`, `fingertips` y `thumb`, `flex` cierra la mano (0 = abierta, como en el modelo). `rig.py` lo comprueba en los dos lados.
- **Límites**: tabla `LIMITES` de `rig.py`, con sus fuentes. El tobillo flexiona hasta −38, que es con carga (sin ella, 20), y la
  cadera hasta 135, que es lo que pide el peso muerto desde el suelo (la fuente llega a 125). Son por articulación: **180° de hombro ya es el brazo arriba del
  todo**. Si la escápula ayuda (lo natural, un tercio: `pesos.elevar`), al hombro se le quita lo que pone ella. Los
  dos al máximo suman 240° y rompen el dorsal y el pectoral (aristas estiradas hasta 10 veces).
- **Orden**: los ejes se encadenan en el orden de la cabecera (`ORDEN_EJES`, igual que `AXIS_ORDER` de `Pose.kt`):
  `hijo = padre · R(primero) · R(segundo) · R(tercero)`.
- **Mezcla**: cuaterniones duales, suma ponderada y normalizada, **sin corregir el signo en cada vértice**: lleva el signo que
  sale de encadenar los giros (parte real `cos(ángulo/2)`). Entre el tórax y un brazo levantado puede haber más de
  180° y el camino corto sería el contrario.
- **Pesos**: el principio de `pesos.py` explica cómo salen. Los huesos van enteros con su segmento, menos el pie, que
  se reparte entre `ankle` y `toes`, y la mano (`campo_mano`), entre `wrist`, `fingers`, `fingertips` y `thumb`; los tendones del antebrazo
  llevan el mismo reparto que la mano por la que pasan. En el centro del cuerpo las dos mitades llevan los mismos pesos.
- **Mano cerrada**: `pesos.AGARRE` da los ángulos para una barra de 28 y de 35 mm cruzada en la palma, con el centro en
  (0, 11 + radio, 66) mm desde la muñeca: hacia el pulgar (`flex` de `wrist`), hacia fuera de la palma (−`abd`) y hacia los dedos.
- **Inserciones**: lo que en reposo toca un hueso se queda en él. El pectoral, el dorsal y el redondo mayor pasan del brazo a la
  escápula y de ella al tórax en abanico desde la inserción (`abanico`, tabla `ABANICO`), para que con el brazo arriba no se
  abran como alas. Hay prueba de inserciones por músculo y ejercicio (`AGARRES`) y de silueta (`SILUETA_MM`).
- **Posturas**: `pesos.POSTURAS` (cada articulación en sus límites, ejercicios y sus variaciones, en cuatro instantes) y
  `pesos.SUELTAS` (`movimientos.json` = los 28 movimientos de «Qué hace» de `Movements.kt` y los clips de `exercise_clips.json`,
  más lo que hay alrededor). `movimientos.json` se queda viejo si cambian `Movements.kt`, los clips que ya tiene o la IK: lo vigila
  `FittedPosesTest` (pruebas de la app). Un clip **nuevo** no lo invalida: la prueba lo lista como «sin ajustar». Para rehacerlo
  con todos los clips (el reajuste final), desde `android/`:
  `FIT_ALL=1 ./gradlew testDebugUnitTest --tests '*FittedPosesTest*' --rerun`; si falla, copia `app/build/movimientos.json` a `tools/anatomia/`,
  pasa `cuerpo.py --pesos` y guarda juntos el JSON y el `anatomy.bin`. Las de
  `APARTE`, en `test_cuerpo.py`, son otras a propósito: miden ejercicios que `arreglar` no ha visto. No las copies a `pesos.py`.
- **Estirado**: en todas ellas ninguna arista puede quedar por debajo de 0,2 ni por encima de 3 veces su largo (0,1 y 5 a menos de 40 mm del centro del hombro
  o la cadera). `arreglar` iguala los pesos donde no se cumple y `test_cuerpo.py` lo mide en el archivo.
- **Aproximaciones**: la rótula gira entera con la tibia; un solo giro para toda la zona lumbar, otro para la torácica y otro para el
  cuello; los cuatro dedos largos se doblan juntos y con dos bisagras, y el pulgar con una; el giro del pie (`ankle.rot`), que en realidad es de la
  tibia y del retropié, se hace en el tobillo.

## Comprobar

```
python -I convertir.py --check ../../android/app/src/main/assets/anatomy.bin
```

Falla (código 1) si: pesa más de 12 MB, tiene más de 350 000 triángulos, una pieza pasa de 65 535
vértices, algún índice se sale de rango, la longitud de las zonas no cuadra con el archivo, las piezas
no van seguidas, `side` no cuadra con el signo de la x del centro de la pieza (`C`: a menos de 30 mm
del plano x = 0), falta algún `nameEs`, un `muscle` no es un `Muscle` válido, hay ids repetidos o
datos no finitos, hay dos piezas con el mismo músculo y lado, un hueso no está en la capa 2, la caja
de una pieza se sale del `min`/`max` global, falta alguno de los 27 músculos, `LATS` o
`RECTUS_ABDOMINIS` no tienen una pieza por lado con `generated: true`, una pieza generada pasa de
4 500 triángulos o no es cerrada y coherente (cada arista dirigida una sola vez y con su inversa). Avisa (sin fallar) si una pieza tiene triángulos sin área o parece estar al revés.

## Ver el resultado

```
python -I vista.py <anatomy.bin> <salida.png> [--view VISTA] [--muscle QUADRICEPS] [--zones]
                   [--zoom ZMIN,ZMAX[,CENTRO]] [--hide prefijo,prefijo]
```

Dibuja por salpicado de puntos con z-buffer, solo los triángulos que miran a la cámara (una pieza
con los triángulos al revés se ve hueca). Huesos en hueso, músculos de la app en rojo, los generados
en naranja, otros músculos en rojo apagado; con `--muscle` se resalta ese músculo y el resto se
apaga (el nombre tiene que existir en el binario o da error). Vistas: `front`, `back`, `left`,
`right`, `back_right`, `back_left`, `front_right`, `front_left`. `--zoom` encuadra una franja de
alturas en mm (y, si se da, centra en CENTRO mm en horizontal); `--hide` no dibuja las piezas cuyo
id empieza por esos prefijos (p. ej. para ver la axila sin el brazo).

## Hoja de contactos de los clips

Un PNG por animación para mirarla sin móvil: principio, mitad y final del esfuerzo (cuatro cuartos en un `loop`), de frente y de lado.

```
python -I clips/hoja.py [id de clip o de ejercicio...] [--out CARPETA]
```

Solo necesita numpy (y el entorno de Android ya preparado: lanza Gradle sin red). Las posturas salen de las
mismas cuentas que la app; los PNG quedan en `android/app/build/clip-sheets/png/`, que no se versiona.
Guía para escribir clips y reparto de los 148 ejercicios: [`docs/clips-ejercicios.md`](../../docs/clips-ejercicios.md).

## Formato

Todo en little-endian.

```
0   "ANAT"
4   u32 H = longitud de la cabecera JSON
8   cabecera JSON UTF-8 (H bytes), y ceros hasta múltiplo de 4 (no cuentan en H)
..  zona de vértices (todas las piezas seguidas) y después zona de índices
```

Cabecera: `version`, `vertexStride`, `min`/`max`, `vertexBytes`, `indexBytes` y `pieces`. Cada pieza:
`id`, `nameEn`, `nameEs`, `kind` (`muscle`|`bone`), `muscle` (`Muscle` o `null`), `side` (`L`, `R`, `C`),
`layer` (0, 1, 2), `generated`, `min`/`max` (caja de la pieza, en mm), `vertexOffset`/`indexOffset`
(en **bytes** dentro de su zona) y `vertexCount`/`indexCount`.

- **Vértice de `vertexStride` = 10 bytes**: `int16 x, y, z`, `int8 nx, ny, nz` y 1 byte de relleno. La
  posición es `min + (q + 32768) / 65535 · (max − min)` con el `min`/`max` de **la pieza**; la normal es
  el `int8` ÷ 127.
- **Índice `u16`**, relativo al primer vértice de su pieza (sin `BaseVertex`), triángulos en sentido
  antihorario vistos desde fuera.
- Ids: `<clave>_<L|R|C>`; para los músculos de la app la clave es el nombre del `Muscle` en minúsculas
  (`quadriceps_L`).
- Cada músculo de la app es **una pieza por lado** que junta todas sus mallas (p. ej. el cuádriceps son
  el recto femoral y los tres vastos). Los demás músculos son una pieza por músculo y lado; los huesos,
  una pieza por hueso (manos y pies, cráneo y cartílagos costales agrupados).
- Capas: 0 = lo que se ve al quitar la piel; 1 = lo que queda al quitar eso; 2 = el resto (huesos
  siempre 2). Están a mano en `CAPAS`.

## Piel (`skin.bin`) (`piel/`)

La piel de cuerpo entero que se puede ver en lugar de los músculos: una sola malla cerrada con las proporciones y el esqueleto de
`anatomy.bin`, así que sirven las mismas posturas y animaciones. Para rehacerla (unos 10 minutos, solo numpy):

```
python -I piel/hacer_piel.py
```

Lee el `anatomy.bin` de la app y escribe `android/app/src/main/assets/skin.bin`; con el mismo `anatomy.bin` sale igual byte a byte. **Hay que
repetirlo si cambia `anatomy.bin`**, y después `./gradlew testDebugUnitTest`. Otra salida: `piel/hacer_piel.py otra.bin`.

- **Volumen del brazo:** un solo número, `BRAZOS` en `hacer_piel.py` (o `--brazos` para probar): 0 = A, 1 = B y **1.8 = C, el elegido**.
- `construir.py`: un campo de distancias con los músculos y huesos de cada zona (unión, huecos cerrados, difuminado y unos mm hacia fuera) más
  formas sencillas para cabeza, cuello, manos, pies y pantalón; de ahí, la superficie de media figura, simplificada y reflejada. Los
  `REBAJE_*` y `planta()` son lo que se quita donde el cuerpo se apoya en el material: sin eso la piel entraba en él más que los músculos.
  `rellenar_hoyos()` suaviza la base del cuello, y `alisar()` quita de la malla los bultos pequeños de las
  zonas que se pliegan (con el brazo o la pierna doblados salían como dientes). La tabla `RETOQUES` mete o corre unos mm la piel en
  los puntos donde se hundía en el material o los dedos en ella.
- `pesar.py`: los pesos, copiados de los músculos de debajo y suavizados. `ajustar.py` los retoca para que la piel estire lo mínimo en unas
  cuantas posturas sencillas y en las de `posturas.json` (la más exigente de 8 ejercicios), y al final (`acabado()`) ensancha la transición del codo y la de detrás
  de la rodilla y suaviza los pesos del hombro, que es donde más se notan los pellizcos. Después, `apoyos()` quita parte de la escápula
  (`APOYO_BRAZO`) a la cara de atrás del brazo cerca del codo, para que no se hunda en los apoyos (banco Scott).
- **¿Siguen haciendo falta `RETOQUES` y `APOYO_BRAZO`?** Son parches medidos sobre el `anatomy.bin` y los clips de cuando se pusieron. Para
  comprobarlo: poner a 0 `APOYO_BRAZO` (`ajustar.py`) y los desplazamientos de `RETOQUES` (`construir.py`), regenerar con `hacer_piel.py` y
  pasar `ClipCatalogTest` (desde `android/`: `./gradlew testDebugUnitTest --tests '*ClipCatalogTest*'`). Si pasa, sobran; si no, se restauran.
- **Formato:** el de `anatomy.bin` v2, con una pieza `skin_C` de `kind` `skin` y un bloque más en la cabecera, `paint`, con los colores (RGB de 0 a
  1). Se decide por la posición **en reposo**, en mm y con |x|:
  - ojo (`eye`): `y < eyeMaxY` y `((|x| − cx)/rx)² + ((z − cz)/rz)² < 1`, con `eyeCenterXZ` y `eyeRadiiXZ`;
  - pantalón (`shorts`): `(p − hemOrigin) · hemAxis < hemMm`, `z < waistZ + waistSlopeY · (y − waistY0)`, `z > 560` y
    `|x| < 176 + 0,15 · (936 − z)` (esto último deja fuera la mano, que en reposo cuelga al lado del muslo);
  - lo demás, piel (`skin`, #F3712B).

## Simplificación

Agrupación de vértices en una rejilla (una por malla de origen, con el lado de celda buscado por
bisección para alcanzar los triángulos que le tocan a cada pieza, repartidos por superficie) y
posición de cada vértice nuevo por mínimos cuadrados de los planos de sus triángulos (cuádricas),
sujeta a su celda. Las normales se recalculan al final. Presupuesto: ≤ 350 000 triángulos en total,
huesos ≈ 60 000, ≤ 65 535 vértices por pieza; el script deja un hueco para los músculos generados.

## Atribución

BodyParts3D, © The Database Center for Life Science licensed under CC Attribution 4.0 International.
Modificado: mallas simplificadas y suavizadas (manos, pies, cráneo, oblicuos y láminas finas rehechos), dos músculos añadidos y
un cuerpo base generado por el autor de la app.
