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
  añade `faltantes.py` (tarea posterior) a través de `piezas_generadas` en `convertir.py`.

## Preparar el entorno

```
python -m venv venv
venv/Scripts/python -m pip install -r requirements.txt
```

## Regenerar `anatomy.bin`

```
python -I convertir.py <isa_BP3D_4.0_obj_99.zip> <isa_element_parts.txt> <isa_parts_list_e.txt> ../../android/app/src/main/assets/anatomy.bin
```

Lee el zip sin extraerlo, junta las mallas de cada músculo de la app según la tabla `MAPA`
(`NOMBRES` da el nombre en español y `CAPAS` la capa de cada pieza), las simplifica y escribe el
binario. Al terminar imprime la tabla de cobertura de los 27 `Muscle`; si faltan más que
`LATS` y `RECTUS_ABDOMINIS` se detiene sin escribir. Las etiquetas y la lista de músculos válidos se
leen de `domain/training/Muscles.kt` (otra ruta con `--muscles`). Tarda unos segundos.

## Comprobar

```
python -I convertir.py --check ../../android/app/src/main/assets/anatomy.bin
```

Falla (código 1) si: pesa más de 12 MB, tiene más de 350 000 triángulos, una pieza pasa de 65 535
vértices, algún índice se sale de rango, la longitud de las zonas no cuadra con el archivo, las piezas
no van seguidas, `side` no cuadra con el signo de la x del centro de la pieza (`C`: a menos de 30 mm
del plano x = 0), falta algún `nameEs`, un `muscle` no es un `Muscle` válido, hay ids repetidos o
datos no finitos. Avisa (sin fallar) si una pieza tiene triángulos sin área o parece estar al revés.

## Ver el resultado

```
python -I vista.py <anatomy.bin> <salida.png> [--view front|back|left] [--muscle QUADRICEPS]
```

Dibuja por salpicado de puntos con z-buffer, solo los triángulos que miran a la cámara (una pieza
con los triángulos al revés se ve hueca). Huesos en hueso, músculos de la app en rojo, otros
músculos en rojo apagado; con `--muscle` se resalta ese músculo y el resto se apaga.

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
Modificado: mallas simplificadas y dos músculos añadidos por el autor de la app.
