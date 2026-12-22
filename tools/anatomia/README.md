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

Convierte el `anatomy.bin` v1 en v2 sin el zip de BodyParts3D (tarda unos minutos; solo numpy; las operaciones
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
  es la única capa visible en la que se dibuja). `vertexStride` sigue en 10.
- `visor.html`: abre un `anatomy.bin` v2 en el navegador con el estilo de la app (líneas por grupos, capas, unión de las
  mitades y hundido de `PieceShaping.kt`, copiados a mano).
- `convertir.py --check`, `zonas.py` y `rig.py` siguen pensados para la v1.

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
  "radius": mm, "labelEs": "..."}`, calculadas sobre los mismos puntos de referencia que las mallas.
  Lo lee la tarea de zonas (`zonas.py`).

## Orígenes e inserciones (`zonas.py`)

```
python -I zonas.py [anatomy.bin] [anatomy_zones.json] [--muscles Muscles.kt]
```

Sin argumentos lee y escribe en `android/app/src/main/assets/`. Solo mira las piezas del lado derecho
(`R`) y del centro (`C`). La tabla `ORIGEN_INSERCION` (escrita a mano, anatomía de manual) dice, por
músculo, qué huesos son origen o inserción y la etiqueta en español («Escápula: apófisis coracoides…»).
Para cada zona toma los vértices del músculo a **≤ 8 mm** de la superficie del hueso (superficie muestreada
cada 2 mm; opcionalmente solo un `tramo` de ellos) y calcula `center` (el vértice de contacto del hueso
principal más cercano al centro de todos), `radius` (percentil 90 de la distancia al centro, entre 8 y
40 mm) y `pieceId` (el hueso con más contacto cuando la zona agrupa varios, p. ej. costillas o vértebras).
Lo que no está en la tabla se descarta. Falla (código 1) si algún `Muscle` se queda sin origen o sin
inserción, si un hueso de la tabla no toca al músculo o si falta alguno de los 27. Salida determinista.

- **Dorsal ancho y recto abdominal**: sus zonas son las de `generated_zones.json` (radio hasta 60 mm).
- **Zonas anchas** (aponeurosis, costillas, vértebras, trapecio, glúteos, vastos): la zona es una **muestra
  representativa** del hueso con más contacto y la etiqueta nombra toda la unión.
- **Tendón no modelado** (Aquiles: gemelo y sóleo): la inserción se coloca sobre el calcáneo (radio 12 mm) y
  queda a más de `radius` del músculo; quien pinte debe saber que no tocará ningún vértice del músculo.
- **Formato** de `anatomy_zones.json`: `{"MUSCLE": [{"kind": "ORIGIN"|"INSERTION", "pieceId": "...", "center":
  [x, y, z], "radius": mm, "labelEs": "..."}]}`, claves en el orden del enum `Muscle`. Va todo del **lado
  derecho**; para el izquierdo se refleja: `center.x` con signo cambiado, `pieceId` con `_R` -> `_L` (los `_C`
  se quedan) y la pieza del músculo `<muscle>_L`. (No hay lugar para comentarios en el JSON: esto es lo único
  que lo documenta.)
- Requiere numpy y pillow. Un entorno fuera del repositorio sirve: `python -m venv <ruta>` y
  `<ruta>/Scripts/python -m pip install -r requirements.txt`.

`vista.py <bin> <png> --muscle QUADRICEPS --zones` pinta esas zonas (origen verde, inserción naranja) sobre
el músculo y los huesos, en los dos lados, sin dibujar los demás músculos.

## Esqueleto articulado (`rig.py`)

```
python -I rig.py [anatomy.bin] [anatomy_zones.json] [anatomy_rig.json] [--muscles Muscles.kt] [--info anatomy_es.json]
```

Sin argumentos lee `anatomy.bin`, `anatomy_zones.json` y `anatomy_es.json` y escribe `anatomy_rig.json` en `android/app/src/main/assets/`
(hay que haber pasado antes `convertir.py` y `zonas.py`). Solo mira los huesos `R` y `C`; la app refleja al
lado izquierdo como con las zonas. Imprime la tabla de articulaciones (centro, ejes, de dónde sale cada
centro), los huesos de cada segmento, los 27 músculos con segmento de origen -> inserción y `axisFrom` ->
`axisTo`, y las pruebas de dirección.

- **Formato**: `segments` (`PELVIS` > `TORSO` > `SCAPULA` > `ARM` > `FOREARM` > `HAND`; `PELVIS` > `THIGH` > `SHANK`
  > `FOOT`, con su `joint`), `joints` (`lumbar`, `scapula`, `shoulder`, `elbow`, `wrist`, `hip`, `knee`,
  `ankle`: `center` y `axes` unitarios en coordenadas del modelo, del lado derecho salvo `lumbar`),
  `boneSegments` (huesos R y C -> segmento; para el lado izquierdo se refleja el id) y `muscles`
  (`originSegment`, `insertionSegment`, `axisFrom`, `axisTo`; los dos puntos son la media de los centros de
  las zonas de ese segmento, del lado derecho).
- **Signos**: un ángulo positivo sobre un eje (regla de la mano derecha) es el nombre del eje: flexión (tobillo:
  plantar), abducción, rotación externa (hombro y cadera), elevación, retracción; en el tronco `abd` es flexión
  lateral a la derecha y `rot` giro a la izquierda. Los ejes son fijos respecto al segmento padre, en la pose
  del modelo. El script lo comprueba aplicando Rodrigues a puntos de prueba (17 pruebas) y falla si una no
  se cumple; el texto de la cabecera de `rig.py` explica cada signo.
- **Centros**: esfera ajustada (RANSAC con semilla fija) a la cabeza del húmero y del fémur; punto medio de los
  epicóndilos en codo y rodilla, de los maléolos en el tobillo; muñeca entre el final de radio y cúbito y el
  carpo; lumbar en el cuerpo de L3; escápula en la articulación esternoclavicular.
- **Segmentos**: esqueleto axial hasta L3 (incluida) en `TORSO`; L4, L5, sacro y cadera en `PELVIS`; clavícula y
  escápula en `SCAPULA`; rótula, tibia y peroné en `SHANK`. Un músculo toma el segmento de su zona de origen más
  grande y de su zona de inserción más grande (mayor `radius`; a igualdad, la primera de la lista).
- Falla (código 1, sin escribir) si un hueso queda sin segmento, un eje no es unitario o no es perpendicular
  donde debe (a ≤ 3°), un centro queda lejos de su hueso, un músculo no tiene origen e inserción en segmentos
  válidos, un movimiento de `anatomy_es.json` de algún músculo no tiene pivote (el subárbol del segmento de la
  articulación debe contener exactamente uno de origen/inserción) o falla una prueba de dirección. Salida
  determinista. Un archivo de entrada ausente o ilegible da `ERROR:` y código 1.
- **Excepción `ORIGEN_PROXIMAL`**: `TRICEPS_BRACHII` (origen `SCAPULA`), `QUADRICEPS` y `HAMSTRING_MUSCLES` (origen
  `PELVIS`) fuerzan el segmento de origen, porque su zona grande está en el miembro y no tendrían pivote en
  `shoulder-extension`, `hip-flexion` y `hip-extension`.
- **Aproximaciones**: la rótula va en `SHANK` y gira entera con la tibia. No hay eje de abducción/aducción
  horizontal del hombro: la tarea 11 lo compone (abd 90° y luego flex). Los ejes `flex` y `rot` del hombro están
  inclinados ~10° respecto a x y z porque el brazo del modelo cuelga abducido.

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
